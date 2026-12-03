package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ai.ChatReportCashBoxPoint
import com.example.ai.ChatReportDebtPoint
import com.example.ai.ChatReportVisualSeriesPoint
import com.example.localization.LocalIsEnglish

@Composable
fun RechartsCashFlowWebView(
    data: List<DailyCashFlowPoint>,
    modifier: Modifier = Modifier,
    currencySymbol: String = "ر.ي"
) {
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val isEnglish = LocalIsEnglish.current
    val htmlContent = remember(data, currencySymbol, isDarkTheme, isEnglish) {
        RechartsHtmlTemplates.buildCashFlowRechartsHtml(
            data = data,
            currencySymbol = currencySymbol,
            isDarkTheme = isDarkTheme,
            isEnglish = isEnglish
        )
    }

    RechartsWebViewHost(
        htmlContent = htmlContent,
        height = 250.dp,
        modifier = modifier.testTag("recharts_cashflow_webview")
    )
}

@Composable
fun RechartsCashBoxesAnalyticsWebView(
    points: List<ChatReportCashBoxPoint>,
    currencySymbol: String = "ر.ي",
    mode: RechartsChartMode = RechartsChartMode.BAR,
    height: Dp = 255.dp,
    modifier: Modifier = Modifier
) {
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val isEnglish = LocalIsEnglish.current
    val htmlContent = remember(points, currencySymbol, mode, isDarkTheme, isEnglish) {
        RechartsHtmlTemplates.buildCashBoxesRechartsHtml(
            points = points,
            currencySymbol = currencySymbol,
            mode = mode,
            isDarkTheme = isDarkTheme,
            isEnglish = isEnglish
        )
    }

    RechartsWebViewHost(
        htmlContent = htmlContent,
        height = height,
        modifier = modifier.testTag("recharts_cashboxes_webview")
    )
}

@Composable
fun RechartsDebtsAnalyticsWebView(
    points: List<ChatReportDebtPoint>,
    totalReceivables: Double,
    totalPayables: Double,
    currencySymbol: String = "ر.ي",
    mode: RechartsChartMode = RechartsChartMode.BAR,
    height: Dp = 255.dp,
    modifier: Modifier = Modifier
) {
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val isEnglish = LocalIsEnglish.current
    val htmlContent = remember(points, totalReceivables, totalPayables, currencySymbol, mode, isDarkTheme, isEnglish) {
        RechartsHtmlTemplates.buildDebtsRechartsHtml(
            points = points,
            totalReceivables = totalReceivables,
            totalPayables = totalPayables,
            currencySymbol = currencySymbol,
            mode = mode,
            isDarkTheme = isDarkTheme,
            isEnglish = isEnglish
        )
    }

    RechartsWebViewHost(
        htmlContent = htmlContent,
        height = height,
        modifier = modifier.testTag("recharts_debts_webview")
    )
}

@Composable
fun RechartsComparisonAnalyticsWebView(
    title: String,
    points: List<ChatReportVisualSeriesPoint>,
    primaryLabel: String,
    secondaryLabel: String,
    unitLabel: String = "ر.ي",
    mode: RechartsChartMode = RechartsChartMode.BAR,
    height: Dp = 255.dp,
    modifier: Modifier = Modifier
) {
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val isEnglish = LocalIsEnglish.current
    val htmlContent = remember(title, points, primaryLabel, secondaryLabel, unitLabel, mode, isDarkTheme, isEnglish) {
        RechartsHtmlTemplates.buildComparisonRechartsHtml(
            title = title,
            points = points,
            primaryLabel = primaryLabel,
            secondaryLabel = secondaryLabel,
            unitLabel = unitLabel,
            mode = mode,
            isDarkTheme = isDarkTheme,
            isEnglish = isEnglish
        )
    }

    RechartsWebViewHost(
        htmlContent = htmlContent,
        height = height,
        modifier = modifier.testTag("recharts_comparison_webview")
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun RechartsWebViewHost(
    htmlContent: String,
    height: Dp,
    modifier: Modifier = Modifier
) {
    val contentHash = remember(htmlContent) { htmlContent.hashCode() }

    AndroidView(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(14.dp)),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                webViewClient = WebViewClient()
            }
        },
        update = { webView ->
            if (webView.tag != contentHash) {
                webView.tag = contentHash
                webView.loadDataWithBaseURL(
                    "https://unpkg.com/",
                    htmlContent,
                    "text/html; charset=UTF-8",
                    "UTF-8",
                    null
                )
            }
        }
    )
}
