package com.example.ui.components

import android.media.MediaRecorder
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.AndroidSpeechStreamManager
import com.example.ai.SemanticOperationType
import com.example.ai.VoiceAccountingContext
import com.example.ai.VoiceRecognitionStatus
import com.example.ai.VoiceStreamState
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.InfoCyan
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyGold
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.AccountingViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.DecimalFormat
import java.util.Locale

private enum class VoiceCaptureMode {
    LIVE_SPEECH_STREAM,
    AUDIO_MEMO_FALLBACK
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceTransactionDialog(
    viewModel: AccountingViewModel,
    onDismiss: () -> Unit,
    onSuccess: (String) -> Unit = {}
) {
    val isEnglish = LocalIsEnglish.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val cashBoxes by viewModel.cashBoxes.collectAsStateWithLifecycle()
    val expenseCategories by viewModel.expenseCategories.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val warehouses by viewModel.warehouses.collectAsStateWithLifecycle()
    val defaultCurrency by viewModel.defaultCurrency.collectAsStateWithLifecycle()
    val defaultCashBox by viewModel.defaultCashBox.collectAsStateWithLifecycle()
    val currencySymbol = defaultCurrency?.symbol?.ifBlank { if (isEnglish) "YER" else "ر.ي" }
        ?: if (isEnglish) "YER" else "ر.ي"

    val speechManager = remember(context) {
        AndroidSpeechStreamManager(
            context = context,
            initialLanguageTag = if (isEnglish) "en-US" else "ar-SA"
        )
    }
    val streamState by speechManager.streamState.collectAsStateWithLifecycle()

    LaunchedEffect(parties, cashBoxes, expenseCategories, products, warehouses, currencySymbol, defaultCashBox) {
        speechManager.updateAccountingContext(
            VoiceAccountingContext(
                parties = parties.map { it.name },
                cashBoxes = cashBoxes.map { it.name },
                categories = expenseCategories.map { it.name },
                products = products.map { it.name },
                warehouses = warehouses.map { it.name },
                defaultCashBoxName = defaultCashBox?.name ?: "الصندوق الرئيسي",
                defaultCurrency = currencySymbol
            )
        )
    }

    var captureMode by remember(streamState.isSpeechApiAvailable) {
        mutableStateOf(
            if (streamState.isSpeechApiAvailable) VoiceCaptureMode.LIVE_SPEECH_STREAM
            else VoiceCaptureMode.AUDIO_MEMO_FALLBACK
        )
    }

    var isProcessingMemo by remember { mutableStateOf(false) }
    var isRecordingAudioMemo by remember { mutableStateOf(false) }
    var mediaRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }
    var memoAmplitude by remember { mutableFloatStateOf(0.15f) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var memoError by remember { mutableStateOf<String?>(null) }

    var pendingStartAfterPermission by remember { mutableStateOf(false) }
    var showMicPermissionPrompt by remember {
        mutableStateOf(!hasMicrophonePermission(context))
    }

    val isLiveListening = captureMode == VoiceCaptureMode.LIVE_SPEECH_STREAM &&
        (streamState.status == VoiceRecognitionStatus.LISTENING ||
            streamState.status == VoiceRecognitionStatus.PARTIAL_STREAMING)
    val isAnyRecordingActive = isLiveListening || isRecordingAudioMemo

    fun submitCommandAndClose(command: String) {
        val raw = command.trim()
        if (raw.isBlank()) return
        val normalizedCommand = if (!raw.contains(Regex("[0-9٠-٩]"))) {
            com.example.ai.VoiceStreamSemanticProcessor.normalizeSpokenArabicNumbers(raw)
        } else {
            raw
        }
        if (isLiveListening) {
            speechManager.stopListening()
        }
        viewModel.processVoiceCommand(normalizedCommand)
        onSuccess(normalizedCommand)
        onDismiss()
    }

    fun startAudioMemoRecording() {
        try {
            val file = File(context.cacheDir, "recorded_voice_tx.m4a")
            if (file.exists()) file.delete()
            recordingFile = file

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setOutputFile(file.absolutePath)
            recorder.prepare()
            recorder.start()

            mediaRecorder = recorder
            isRecordingAudioMemo = true
            recordingSeconds = 0
            memoError = null
        } catch (e: Throwable) {
            isRecordingAudioMemo = false
            memoError = AppStrings.tr(
                isEnglish,
                "تعذر تشغيل الميكروفون: ${e.localizedMessage ?: ""}",
                "Could not start microphone: ${e.localizedMessage ?: ""}"
            )
        }
    }

    fun stopAudioMemoAndTranscribe() {
        if (!isRecordingAudioMemo) return
        isRecordingAudioMemo = false
        isProcessingMemo = true
        memoError = null

        try {
            mediaRecorder?.apply {
                stop()
                release()
            }
        } catch (_: Throwable) {
        }
        mediaRecorder = null

        val file = recordingFile
        if (file == null || !file.exists() || file.length() <= 0) {
            isProcessingMemo = false
            memoError = AppStrings.tr(
                isEnglish,
                "لم يتم التقاط صوت واضح، اضغط للتحدث مجدداً.",
                "No clear audio was captured. Tap to try again."
            )
            return
        }

        scope.launch {
            try {
                val text = viewModel.transcribeAudioFile(file, "audio/mp4")
                isProcessingMemo = false
                if (!text.isNullOrBlank()) {
                    speechManager.updateTextManually(text)
                    submitCommandAndClose(text)
                } else {
                    memoError = AppStrings.tr(
                        isEnglish,
                        "لم يتم التعرف على الصوت بدقة، يمكنك التعديل يدوياً.",
                        "Speech could not be recognized clearly; you can edit manually."
                    )
                }
            } catch (e: Throwable) {
                isProcessingMemo = false
                memoError = e.localizedMessage
            }
        }
    }

    fun toggleMicCapture() {
        if (captureMode == VoiceCaptureMode.LIVE_SPEECH_STREAM) {
            if (isLiveListening) {
                speechManager.stopListening()
                return
            }
        } else {
            if (isRecordingAudioMemo) {
                stopAudioMemoAndTranscribe()
                return
            }
        }

        if (!hasMicrophonePermission(context)) {
            pendingStartAfterPermission = true
            showMicPermissionPrompt = true
            return
        }

        if (captureMode == VoiceCaptureMode.LIVE_SPEECH_STREAM) {
            memoError = null
            speechManager.startListening(isEnglishUi = isEnglish)
        } else {
            startAudioMemoRecording()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            speechManager.destroy()
            try {
                if (isRecordingAudioMemo) {
                    mediaRecorder?.stop()
                    mediaRecorder?.release()
                }
            } catch (_: Throwable) {
            }
            mediaRecorder = null
        }
    }

    LaunchedEffect(isAnyRecordingActive) {
        if (isAnyRecordingActive) {
            recordingSeconds = 0
            while (isActive && isAnyRecordingActive) {
                delay(100)
                recordingSeconds++
                if (isRecordingAudioMemo) {
                    memoAmplitude = try {
                        ((mediaRecorder?.maxAmplitude ?: 0) / 8000f).coerceIn(0.15f, 1.0f)
                    } catch (_: Throwable) {
                        0.25f
                    }
                }
            }
        } else {
            memoAmplitude = 0.15f
        }
    }

    val activeAmplitude = if (isLiveListening) streamState.rmsNormalized else memoAmplitude
    val infiniteTransition = rememberInfiniteTransition(label = "voice_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isAnyRecordingActive) 1.22f else 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "voice_pulse_scale"
    )

    val displayedError = memoError ?: streamState.errorMessage

    AlertDialog(
        onDismissRequest = {
            speechManager.cancelListening()
            if (isRecordingAudioMemo) {
                try {
                    mediaRecorder?.stop()
                    mediaRecorder?.release()
                } catch (_: Throwable) {
                }
                mediaRecorder = null
                isRecordingAudioMemo = false
            }
            onDismiss()
        },
        confirmButton = {
            when {
                isRecordingAudioMemo -> {
                    Button(
                        onClick = { stopAudioMemoAndTranscribe() },
                        colors = ButtonDefaults.buttonColors(containerColor = MoneyExpenseRed),
                        modifier = Modifier.testTag("voice_submit_button")
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(AppStrings.tr(isEnglish, "إيقاف وتفريغ", "Stop & Transcribe"), color = Color.White)
                    }
                }
                isLiveListening -> {
                    Button(
                        onClick = {
                            val current = streamState.combinedTranscript
                            speechManager.stopListening()
                            if (current.isNotBlank()) {
                                submitCommandAndClose(current)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MoneyExpenseRed),
                        modifier = Modifier.testTag("voice_submit_button")
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (streamState.combinedTranscript.isNotBlank()) {
                                AppStrings.tr(isEnglish, "إيقاف وتنفيذ", "Stop & Execute")
                            } else {
                                AppStrings.tr(isEnglish, "إيقاف الاستماع", "Stop Listening")
                            },
                            color = Color.White
                        )
                    }
                }
                streamState.combinedTranscript.isNotBlank() && !isProcessingMemo -> {
                    Button(
                        onClick = { submitCommandAndClose(streamState.combinedTranscript) },
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen),
                        modifier = Modifier.testTag("voice_submit_button")
                    ) {
                        Text(AppStrings.tr(isEnglish, "اعتماد وتنفيذ العملية", "Execute Operation"), color = Color.White)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                speechManager.cancelListening()
                if (isRecordingAudioMemo) {
                    try {
                        mediaRecorder?.stop()
                        mediaRecorder?.release()
                    } catch (_: Throwable) {
                    }
                    mediaRecorder = null
                    isRecordingAudioMemo = false
                }
                onDismiss()
            }) {
                Text(AppStrings.tr(isEnglish, "إغاء", "Cancel"))
            }
        },
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = PrimaryGreen,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = AppStrings.tr(isEnglish, "البث الصوتي الذكي المباشر", "Real-Time Voice Stream"),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = {
                        speechManager.cancelListening()
                        onDismiss()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("close_voice_dialog_btn")
                ) {
                    Icon(Icons.Default.Close, contentDescription = AppStrings.tr(isEnglish, "إغلاق", "Close"))
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Capture Mode & Language Selector Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = captureMode == VoiceCaptureMode.LIVE_SPEECH_STREAM,
                        onClick = {
                            if (!isAnyRecordingActive && streamState.isSpeechApiAvailable) {
                                captureMode = VoiceCaptureMode.LIVE_SPEECH_STREAM
                                memoError = null
                            }
                        },
                        enabled = streamState.isSpeechApiAvailable && !isAnyRecordingActive,
                        label = {
                            Text(
                                AppStrings.tr(isEnglish, "بث مباشر (STT)", "Live Speech API"),
                                fontSize = 11.sp
                            )
                        },
                        modifier = Modifier.testTag("voice_stream_mode_toggle")
                    )

                    FilterChip(
                        selected = captureMode == VoiceCaptureMode.AUDIO_MEMO_FALLBACK,
                        onClick = {
                            if (!isAnyRecordingActive) {
                                captureMode = VoiceCaptureMode.AUDIO_MEMO_FALLBACK
                                memoError = null
                            }
                        },
                        enabled = !isAnyRecordingActive,
                        label = {
                            Text(
                                AppStrings.tr(isEnglish, "مذكرة صوتية", "Audio Memo"),
                                fontSize = 11.sp
                            )
                        }
                    )

                    if (captureMode == VoiceCaptureMode.LIVE_SPEECH_STREAM) {
                        FilterChip(
                            selected = streamState.languageTag.startsWith("ar"),
                            onClick = {
                                if (!isLiveListening) {
                                    val nextTag = if (streamState.languageTag.startsWith("ar")) "en-US" else "ar-SA"
                                    speechManager.setLanguageTag(nextTag)
                                }
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(14.dp))
                            },
                            label = {
                                Text(
                                    if (streamState.languageTag.startsWith("ar")) "AR" else "EN",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            modifier = Modifier.testTag("voice_stream_lang_toggle")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Microphone Action Circle & Live Pulse
                Box(
                    modifier = Modifier
                        .size(86.dp)
                        .scale(if (isAnyRecordingActive) pulseScale else 1f)
                        .clip(CircleShape)
                        .background(
                            if (isAnyRecordingActive) MoneyExpenseRed.copy(alpha = 0.2f)
                            else MaterialTheme.colorScheme.primaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    IconButton(
                        onClick = { toggleMicCapture() },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(if (isAnyRecordingActive) MoneyExpenseRed else PrimaryGreen)
                            .testTag("voice_dialog_mic_button")
                    ) {
                        Icon(
                            imageVector = if (isAnyRecordingActive) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = AppStrings.tr(isEnglish, "تشغيل أو إيقاف الميكروفون", "Toggle microphone"),
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Live Audio Wave Bars & Status
                if (isAnyRecordingActive) {
                    val secs = recordingSeconds / 10
                    val formattedTime = String.format(Locale.ENGLISH, "%02d:%02d", secs / 60, secs % 60)
                    Text(
                        text = if (isLiveListening) {
                            AppStrings.tr(
                                isEnglish,
                                "🎙️ جاري البث والتحليل الفوري ($formattedTime)...",
                                "🎙️ Live speech streaming & semantic mapping ($formattedTime)..."
                            )
                        } else {
                            AppStrings.tr(
                                isEnglish,
                                "🔴 جاري تسجيل المذكرة الصوتية ($formattedTime)...",
                                "🔴 Recording audio memo ($formattedTime)..."
                            )
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MoneyExpenseRed,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.height(22.dp)
                    ) {
                        for (i in 1..10) {
                            val barHeight = (6 + (activeAmplitude * ((i % 5) + 1) * 3.2f)).dp
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(barHeight)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (isLiveListening) PrimaryGreen else MoneyExpenseRed)
                            )
                        }
                    }
                } else {
                    Text(
                        text = AppStrings.tr(
                            isEnglish,
                            "اضغط الميكروفون وتحدث: سند قبض، فائدة، فاتورة، رصيد افتتاحي...",
                            "Tap mic and speak: سند قبض، فائدة، فاتورة، رصيد افتتاحي..."
                        ),
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Real-time Semantic Operation Preview Card
                AnimatedVisibility(
                    visible = streamState.combinedTranscript.isNotBlank() ||
                        streamState.detectedOperation != SemanticOperationType.UNKNOWN,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    LiveSemanticOperationCard(
                        streamState = streamState,
                        currencySymbol = currencySymbol,
                        isEnglish = isEnglish
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Streaming Live Transcript Box (Editable)
                OutlinedTextField(
                    value = streamState.combinedTranscript,
                    onValueChange = { speechManager.updateTextManually(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("voice_input_field"),
                    label = {
                        Text(
                            if (streamState.status == VoiceRecognitionStatus.PARTIAL_STREAMING) {
                                AppStrings.tr(isEnglish, "النص الصوتي المباشر (مباشر)", "Live Streaming Transcript")
                            } else {
                                AppStrings.tr(isEnglish, "النص المفرّغ والأمر المحاسبي", "Dictated Command & Terms")
                            },
                            fontSize = 11.sp
                        )
                    },
                    placeholder = {
                        Text(
                            AppStrings.tr(
                                isEnglish,
                                "سيظهر كلامك هنا لحظياً أثناء النطق...",
                                "Your spoken words stream here in real time..."
                            ),
                            fontSize = 12.sp
                        )
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (streamState.combinedTranscript.isNotBlank() && !isAnyRecordingActive) {
                                IconButton(
                                    onClick = { speechManager.clearTranscript() },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = AppStrings.tr(isEnglish, "مسح النص", "Clear text"),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (streamState.combinedTranscript.isNotBlank() && !isProcessingMemo) {
                                IconButton(
                                    onClick = { submitCommandAndClose(streamState.combinedTranscript) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = AppStrings.tr(isEnglish, "تنفيذ العملية", "Execute operation"),
                                        tint = PrimaryGreen,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    singleLine = false,
                    maxLines = 4
                )

                if (isProcessingMemo) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = PrimaryGreen)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = AppStrings.tr(isEnglish, "جاري تفريغ التسجيل الصوتي...", "Transcribing audio memo..."),
                            fontSize = 12.sp,
                            color = PrimaryGreen
                        )
                    }
                }

                displayedError?.let { err ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "ℹ️ $err",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = AppStrings.tr(
                        isEnglish,
                        "أمثلة إملاء صوتي سريعة بنقرة واحدة:",
                        "One-tap sample dictated phrases:"
                    ),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.align(Alignment.Start)
                )
                Spacer(modifier = Modifier.height(4.dp))

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val examples = if (isEnglish) listOf(
                        "Receipt voucher 500 from Ahmed",
                        "Bank interest 350",
                        "Sales invoice 5 Arabic coffee to Khaled",
                        "Opening balance 1000 for customer Ali",
                        "Vouchers report",
                        "Smart analytics report"
                    ) else listOf(
                        "سند قبض 500 من العميل أحمد",
                        "فائدة بنكية 350",
                        "فاتورة مبيعات 5 قهوة عربية للعميل خالد",
                        "رصيد افتتاحي 1000 على العميل علي",
                        "تقرير السندات",
                        "تحليل ذكي ومؤشرات الأداء"
                    )
                    items(examples) { ex ->
                        SuggestionChip(
                            onClick = {
                                speechManager.updateTextManually(ex)
                                submitCommandAndClose(ex)
                            },
                            label = { Text(ex, fontSize = 11.sp) }
                        )
                    }
                }
            }
        }
    )

    if (showMicPermissionPrompt) {
        MicrophonePermissionDialog(
            onDismiss = {
                showMicPermissionPrompt = false
                pendingStartAfterPermission = false
            },
            onPermissionGranted = {
                showMicPermissionPrompt = false
                memoError = null
                if (pendingStartAfterPermission) {
                    pendingStartAfterPermission = false
                    if (captureMode == VoiceCaptureMode.LIVE_SPEECH_STREAM) {
                        speechManager.startListening(isEnglishUi = isEnglish)
                    } else {
                        startAudioMemoRecording()
                    }
                }
            },
            onPermissionDenied = {
                pendingStartAfterPermission = false
                memoError = AppStrings.tr(
                    isEnglish,
                    "يرجى منح إذن الميكروفون لاستخدام الإملاء الصوتي المباشر.",
                    "Please grant microphone permission to use live voice dictation."
                )
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveSemanticOperationCard(
    streamState: VoiceStreamState,
    currencySymbol: String,
    isEnglish: Boolean
) {
    val op = streamState.detectedOperation
    val badgeColor = when (op) {
        SemanticOperationType.CUSTOMER_RECEIPT,
        SemanticOperationType.INCOME_INTEREST_OR_REVENUE,
        SemanticOperationType.SALE_INVOICE -> MoneyIncomeGreen
        SemanticOperationType.SUPPLIER_PAYMENT,
        SemanticOperationType.EXPENSE_OR_BILL,
        SemanticOperationType.PURCHASE_INVOICE -> MoneyExpenseRed
        SemanticOperationType.CUSTOMER_OPENING_BALANCE,
        SemanticOperationType.SUPPLIER_OPENING_BALANCE -> MoneyGold
        SemanticOperationType.CASH_TRANSFER,
        SemanticOperationType.WAREHOUSE_TRANSFER,
        SemanticOperationType.SETTLEMENT,
        SemanticOperationType.REPORT_QUERY,
        SemanticOperationType.ENTITY_MANAGEMENT -> InfoCyan
        SemanticOperationType.UNKNOWN -> MaterialTheme.colorScheme.outline
    }
    val fmt = remember { DecimalFormat("#,##0.##") }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("voice_semantic_operation_badge"),
        shape = RoundedCornerShape(12.dp),
        color = badgeColor.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isEnglish) op.titleEn else op.titleAr,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = badgeColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = op.internalCode,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            // Live extracted entity/amount chips
            val slots = buildList {
                streamState.extractedAmount?.let {
                    add(if (isEnglish) "Amount: ${fmt.format(it)} $currencySymbol" else "المبلغ: ${fmt.format(it)} $currencySymbol")
                }
                streamState.extractedParty?.let {
                    add(if (isEnglish) "Party: $it" else "الطرف: $it")
                }
                streamState.extractedProduct?.let {
                    add(if (isEnglish) "Item: $it" else "الصنف: $it")
                }
                streamState.extractedCashBox?.let {
                    add(if (isEnglish) "Box: $it" else "الصندوق: $it")
                }
            }
            if (slots.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    slots.forEach { slot ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Text(
                                text = slot,
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // Recognized accounting term pills mapped to internal operation types
            if (streamState.matchedTerms.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    streamState.matchedTerms.take(4).forEach { hit ->
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = "\"${hit.matchedPhrase}\" → ${hit.operationType.internalCode}",
                                fontSize = 9.5.sp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
