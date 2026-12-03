package com.example.ai

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class VoiceAccountingContext(
    val parties: List<String> = emptyList(),
    val cashBoxes: List<String> = emptyList(),
    val categories: List<String> = emptyList(),
    val products: List<String> = emptyList(),
    val warehouses: List<String> = emptyList(),
    val defaultCashBoxName: String = "الصندوق الرئيسي",
    val defaultCurrency: String = "ر.ي"
)

/**
 * Real-time Android Speech-to-Text API streaming controller built on SpeechRecognizer + RecognitionListener.
 * Streams live partial & final transcription frames directly through VoiceStreamSemanticProcessor
 * so dictated Arabic & English accounting terms ('سند قبض', 'فائدة', 'فاتورة', etc.) resolve instantaneously.
 */
class AndroidSpeechStreamManager(
    private val context: Context,
    initialLanguageTag: String = "ar-SA"
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var isDestroyed = false

    private var accountingContext = VoiceAccountingContext()

    private val _streamState = MutableStateFlow(
        VoiceStreamState(
            isSpeechApiAvailable = SpeechRecognizer.isRecognitionAvailable(appContext),
            languageTag = initialLanguageTag
        )
    )
    val streamState: StateFlow<VoiceStreamState> = _streamState.asStateFlow()

    fun updateAccountingContext(newContext: VoiceAccountingContext) {
        accountingContext = newContext
        val currentText = _streamState.value.combinedTranscript
        if (currentText.isNotBlank()) {
            applyAnalysisToState(
                status = _streamState.value.status,
                committed = _streamState.value.committedTranscript,
                partial = _streamState.value.partialTranscript
            )
        }
    }

    fun setLanguageTag(tag: String) {
        _streamState.update { it.copy(languageTag = tag, errorMessage = null) }
    }

    fun startListening(isEnglishUi: Boolean = false) {
        if (isDestroyed) return
        val available = SpeechRecognizer.isRecognitionAvailable(appContext)
        if (!available) {
            _streamState.update {
                it.copy(
                    isSpeechApiAvailable = false,
                    status = VoiceRecognitionStatus.ERROR,
                    errorMessage = if (isEnglishUi) {
                        "Android Speech Recognition service is unavailable on this device. Switch to Audio Memo mode."
                    } else {
                        "خدمة التعرف الفوري على الكلام غير متوفرة على هذا الجهاز؛ يمكنك استخدام وضع التسجيل الصوتي."
                    }
                )
            }
            return
        }

        mainHandler.post {
            if (isDestroyed) return@post
            try {
                if (speechRecognizer == null) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                        setRecognitionListener(createListener(isEnglishUi))
                    }
                } else {
                    speechRecognizer?.setRecognitionListener(createListener(isEnglishUi))
                }

                val lang = _streamState.value.languageTag
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
                    putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3500L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                }

                _streamState.update {
                    it.copy(
                        isSpeechApiAvailable = true,
                        status = VoiceRecognitionStatus.LISTENING,
                        partialTranscript = "",
                        errorMessage = null
                    )
                }
                speechRecognizer?.startListening(intent)
            } catch (t: Throwable) {
                _streamState.update {
                    it.copy(
                        status = VoiceRecognitionStatus.ERROR,
                        errorMessage = t.localizedMessage ?: "Failed to initialize speech recognizer"
                    )
                }
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
            } catch (_: Throwable) {
            }
            val current = _streamState.value
            if (current.status == VoiceRecognitionStatus.LISTENING ||
                current.status == VoiceRecognitionStatus.PARTIAL_STREAMING
            ) {
                val merged = combineSegments(current.committedTranscript, current.partialTranscript)
                applyAnalysisToState(
                    status = if (merged.isNotBlank()) VoiceRecognitionStatus.FINALIZED else VoiceRecognitionStatus.IDLE,
                    committed = merged,
                    partial = ""
                )
            }
        }
    }

    fun cancelListening() {
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
            } catch (_: Throwable) {
            }
            _streamState.update {
                it.copy(
                    status = if (it.committedTranscript.isNotBlank()) VoiceRecognitionStatus.FINALIZED else VoiceRecognitionStatus.IDLE,
                    partialTranscript = "",
                    rmsNormalized = 0.15f
                )
            }
        }
    }

    fun updateTextManually(newText: String) {
        val status = if (newText.isBlank()) VoiceRecognitionStatus.IDLE else VoiceRecognitionStatus.FINALIZED
        applyAnalysisToState(
            status = status,
            committed = newText,
            partial = ""
        )
    }

    fun clearTranscript() {
        applyAnalysisToState(
            status = VoiceRecognitionStatus.IDLE,
            committed = "",
            partial = ""
        )
    }

    fun destroy() {
        isDestroyed = true
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            } catch (_: Throwable) {
            }
            speechRecognizer = null
        }
    }

    private fun createListener(isEnglishUi: Boolean): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _streamState.update {
                it.copy(status = VoiceRecognitionStatus.LISTENING, errorMessage = null)
            }
        }

        override fun onBeginningOfSpeech() {
            _streamState.update {
                if (it.status == VoiceRecognitionStatus.LISTENING) {
                    it.copy(status = VoiceRecognitionStatus.PARTIAL_STREAMING)
                } else it
            }
        }

        override fun onRmsChanged(rmsdB: Float) {
            val norm = ((rmsdB + 2f) / 12f).coerceIn(0.15f, 1.0f)
            _streamState.update { it.copy(rmsNormalized = norm) }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _streamState.update { it.copy(rmsNormalized = 0.15f) }
        }

        override fun onError(error: Int) {
            val current = _streamState.value
            val hasUsefulText = current.combinedTranscript.isNotBlank()
            // Preserve partial transcript if user spoke something before silence timeout/no-match
            if ((error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) && hasUsefulText) {
                val merged = combineSegments(current.committedTranscript, current.partialTranscript)
                applyAnalysisToState(
                    status = VoiceRecognitionStatus.FINALIZED,
                    committed = merged,
                    partial = ""
                )
                return
            }
            val msg = mapSpeechErrorMessage(error, isEnglishUi)
            _streamState.update {
                it.copy(
                    status = VoiceRecognitionStatus.ERROR,
                    rmsNormalized = 0.15f,
                    errorMessage = msg
                )
            }
        }

        override fun onResults(results: Bundle?) {
            val topResult = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            val committed = combineSegments(_streamState.value.committedTranscript, topResult)
            applyAnalysisToState(
                status = if (committed.isNotBlank()) VoiceRecognitionStatus.FINALIZED else VoiceRecognitionStatus.IDLE,
                committed = committed,
                partial = ""
            )
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isBlank()) return
            applyAnalysisToState(
                status = VoiceRecognitionStatus.PARTIAL_STREAMING,
                committed = _streamState.value.committedTranscript,
                partial = partial
            )
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun applyAnalysisToState(
        status: VoiceRecognitionStatus,
        committed: String,
        partial: String
    ) {
        val combined = combineSegments(committed, partial)
        val analysis = VoiceStreamSemanticProcessor.analyzeStream(
            rawTranscript = combined,
            availableParties = accountingContext.parties,
            availableCashBoxes = accountingContext.cashBoxes,
            availableCategories = accountingContext.categories,
            availableProducts = accountingContext.products,
            availableWarehouses = accountingContext.warehouses,
            defaultCashBoxName = accountingContext.defaultCashBoxName,
            defaultCurrency = accountingContext.defaultCurrency
        )
        _streamState.update {
            it.copy(
                status = status,
                committedTranscript = committed,
                partialTranscript = partial,
                combinedTranscript = combined,
                detectedOperation = analysis.primaryOperation,
                matchedTerms = analysis.matchedTerms,
                previewIntent = analysis.previewIntent,
                extractedAmount = analysis.extractedAmount,
                extractedParty = analysis.extractedParty,
                extractedProduct = analysis.extractedProduct,
                extractedCashBox = analysis.extractedCashBox,
                errorMessage = null
            )
        }
    }

    private fun combineSegments(committed: String, partial: String): String {
        val c = committed.trim()
        val p = partial.trim()
        return when {
            c.isBlank() -> p
            p.isBlank() -> c
            c.endsWith(p) -> c
            else -> "$c $p"
        }
    }

    private fun mapSpeechErrorMessage(error: Int, isEnglish: Boolean): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO ->
            if (isEnglish) "Audio recording error on microphone." else "تعذر التقاط الصوت من الميكروفون."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            if (isEnglish) "Microphone permission is required." else "يرجى منح إذن الميكروفون للمتابعة."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            if (isEnglish) "Network error during speech recognition; try offline pack or Audio Memo." else "خطأ في الاتصال أثناء التفريغ الصوتي؛ يمكنك المحاولة مجدداً أو التبديل لوضع التسجيل الصوتي."
        SpeechRecognizer.ERROR_NO_MATCH ->
            if (isEnglish) "No clear speech recognized. Tap mic and speak clearly." else "لم يتم التقاط كلام واضح، اضغط الميكروفون وتحدث بوضوح."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            if (isEnglish) "Listening timed out due to silence." else "انتهى وقت الاستماع لعدم وجود صوت."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            if (isEnglish) "Speech recognizer is busy, please try again." else "خدمة التعرف على الصوت مشغولة حالياً، حاول بعد لحظة."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            if (isEnglish) "Selected speech language pack is unavailable; switch language or use Audio Memo." else "حزمة اللغة المختارة غير متوفرة حالياً؛ بدّل اللغة أو استخدم التسجيل الصوتي."
        else ->
            if (isEnglish) "Speech recognition interrupted (code $error)." else "توقف التعرف الصوتي (رمز $error)، يمكنك التحدث مجدداً أو التعديل يدوياً."
    }
}
