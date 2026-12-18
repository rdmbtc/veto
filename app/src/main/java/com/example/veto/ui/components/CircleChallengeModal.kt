package com.example.veto.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import com.composeunstyled.UnstyledButton
import com.example.veto.model.CircleChallengeOutcome
import com.example.veto.model.PendingCircleChallenge
import com.example.veto.ui.icons.VetoIcons
import com.example.veto.ui.theme.VetoColors
import com.example.veto.ui.theme.VetoText
import com.example.veto.web3.ArcConfig
import com.example.veto.web3.VetoBackendClient

/**
 * Full-screen modal executing a real Circle User-Controlled Wallet W3S challenge
 * (`INITIALIZE` / `SET_PIN` / `CREATE_TRANSACTION`) via the `@circle-fin/w3s-pw-web-sdk`
 * runner hosted by `web3/server` (`/w3s/challenge`).
 *
 * Credentials (`userToken`, `encryptionKey`, `challengeId`) are passed strictly in-memory
 * via `evaluateJavascript` after the bridge signals readiness — never placed in URL parameters.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CircleChallengeModal(
    challenge: PendingCircleChallenge?,
    onOutcome: (CircleChallengeOutcome) -> Unit,
) {
    if (challenge == null) return

    var loading by remember(challenge.id) { mutableStateOf(true) }
    var errorMessage by remember(challenge.id) { mutableStateOf<String?>(null) }
    var retryNonce by remember(challenge.id) { mutableIntStateOf(0) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var delivered by remember(challenge.id) { mutableStateOf(false) }

    fun deliverOnce(outcome: CircleChallengeOutcome) {
        mainHandler.post {
            if (!delivered) {
                delivered = true
                onOutcome(outcome)
            }
        }
    }

    Dialog(
        onDismissRequest = { deliverOnce(CircleChallengeOutcome.Cancelled) },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        val dialogView = LocalView.current
        SideEffect {
            val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
            @Suppress("DEPRECATION")
            dialogWindow?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

        val safeInsets = WindowInsets.statusBars
            .union(WindowInsets.navigationBars)
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Vertical + WindowInsetsSides.Horizontal)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VetoColors.Canvas)
                .windowInsetsPadding(safeInsets)
                .imePadding()
                .testTag("circle_challenge_modal"),
        ) {
            // Top bar with action metadata & cancel button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(VetoColors.InkPrimary),
                    ) {
                        Icon(
                            imageVector = VetoIcons.ShieldRules,
                            contentDescription = null,
                            tint = VetoColors.OrangeBright,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = challenge.title,
                            style = VetoText.CardTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("circle_challenge_title"),
                        )
                        Text(
                            text = challenge.subtitle,
                            style = VetoText.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                CircleIconActionButton(
                    icon = VetoIcons.CancelCircle,
                    contentDescription = "Cancel confirmation",
                    onClick = { deliverOnce(CircleChallengeOutcome.Cancelled) },
                    size = 40.dp,
                    iconSize = 18.dp,
                    containerColor = VetoColors.CardSurface,
                    iconTint = VetoColors.InkPrimary,
                    modifier = Modifier.testTag("circle_challenge_cancel"),
                )
            }

            // Verification summary strip
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(VetoColors.CardSurface)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (challenge.isWalletSetup) "Personal Smart Wallet" else "Protected Vault Action",
                        style = VetoText.Micro,
                    )
                    Text(
                        text = if (challenge.isWalletSetup) {
                            "Arc Network · Security PIN Setup"
                        } else {
                            "Arc Network · ${ArcConfig.shortenAddress(challenge.targetContract)}"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = VetoColors.InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(VetoColors.AlertTintBg)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "Security PIN",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VetoColors.OrangeAccent,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = VetoColors.DividerHairline, thickness = 1.dp)

            // Embedded Circle W3S Challenge WebView
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                key(challenge.id, retryNonce) {
                    val webViewHolder = remember { ChallengeWebViewHolder() }

                    DisposableEffect(Unit) {
                        onDispose {
                            webViewHolder.disposed = true
                            webViewHolder.webView?.let { wv ->
                                runCatching {
                                    wv.stopLoading()
                                    wv.removeJavascriptInterface("VetoCircleBridge")
                                    wv.destroy()
                                }
                            }
                            webViewHolder.webView = null
                        }
                    }

                    val runnerUrl = remember(challenge.backendBaseUrl) {
                        VetoBackendClient.normalizeBaseUrl(challenge.backendBaseUrl) + "/w3s/challenge"
                    }
                    val allowedUri = remember(runnerUrl) { runCatching { runnerUrl.toUri() }.getOrNull() }

                    AndroidView(
                        factory = { context ->
                            WebView(context).apply {
                                val currentWebView = this
                                webViewHolder.webView = currentWebView
                                setBackgroundColor("#F1F0ED".toColorInt())
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.javaScriptCanOpenWindowsAutomatically = false
                                settings.cacheMode = WebSettings.LOAD_DEFAULT
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                runCatching {
                                    val cm = CookieManager.getInstance()
                                    cm.setAcceptCookie(true)
                                    cm.setAcceptThirdPartyCookies(currentWebView, true)
                                }

                                val startPayloadJson = buildString {
                                    append("{")
                                    append("\"appId\":\"${VetoBackendClient.escapeJson(challenge.appId)}\",")
                                    append("\"userToken\":\"${VetoBackendClient.escapeJson(challenge.userToken)}\",")
                                    append("\"encryptionKey\":\"${VetoBackendClient.escapeJson(challenge.encryptionKey)}\",")
                                    append("\"challengeId\":\"${VetoBackendClient.escapeJson(challenge.challengeId)}\"")
                                    append("}")
                                }
                                val jsQuotedJson = "\"${VetoBackendClient.escapeJson(startPayloadJson)}\""
                                val isBridgeActive = {
                                    !delivered && !webViewHolder.disposed && webViewHolder.webView === currentWebView
                                }

                                addJavascriptInterface(
                                    VetoCircleBridge(
                                        mainHandler = mainHandler,
                                        isActive = isBridgeActive,
                                        onStartChallenge = {
                                            currentWebView.evaluateJavascript("window.startCircleChallenge($jsQuotedJson);", null)
                                        },
                                        onUiReady = { loading = false },
                                        onChallengeError = { formatted ->
                                            loading = false
                                            errorMessage = formatted
                                        },
                                        onDeliver = ::deliverOnce,
                                    ),
                                    "VetoCircleBridge",
                                )

                                webChromeClient = object : WebChromeClient() {
                                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                        val level = consoleMessage?.messageLevel()
                                        if (level == ConsoleMessage.MessageLevel.ERROR || level == ConsoleMessage.MessageLevel.WARNING) {
                                            Log.w("CircleW3S", "WebView ${level.name}: ${consoleMessage.message()}")
                                        }
                                        return true
                                    }
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean {
                                        val target = request?.url ?: return true
                                        val sameHost = allowedUri != null &&
                                            target.scheme.equals(allowedUri.scheme, ignoreCase = true) &&
                                            target.host.equals(allowedUri.host, ignoreCase = true) &&
                                            target.port == allowedUri.port
                                        if (sameHost) return false
                                        if (
                                            request.isForMainFrame == false &&
                                            target.scheme.equals("https", ignoreCase = true) &&
                                            isTrustedCircleSubframeHost(target.host)
                                        ) {
                                            return false
                                        }
                                        if (target.scheme.equals("https", ignoreCase = true)) {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, target))
                                            }
                                        }
                                        return true
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        if (isBridgeActive()) {
                                            loading = false
                                        }
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?,
                                    ) {
                                        if (request?.isForMainFrame == true && isBridgeActive()) {
                                            loading = false
                                            errorMessage = formatChallengeWebError(error?.description?.toString())
                                        }
                                    }

                                    override fun onReceivedHttpError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        errorResponse: WebResourceResponse?,
                                    ) {
                                        val statusCode = errorResponse?.statusCode ?: return
                                        if (request?.isForMainFrame == true && statusCode >= 400 && isBridgeActive()) {
                                            loading = false
                                            errorMessage = "Circle challenge host returned HTTP $statusCode"
                                        }
                                    }
                                }

                                loadUrl(runnerUrl)
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                if (loading) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(VetoColors.Canvas.copy(alpha = 0.92f)),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                color = VetoColors.OrangeAccent,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(34.dp),
                            )
                            Spacer(Modifier.height(12.dp))
                            Text("Loading Security PIN…", style = VetoText.BodyMedium)
                        }
                    }
                }

                errorMessage?.let { err ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(VetoColors.Canvas)
                            .padding(24.dp),
                    ) {
                        VetoCardSurface(cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(20.dp),
                            ) {
                                Text("Circle Challenge Unavailable", style = VetoText.CardTitle)
                                Spacer(Modifier.height(6.dp))
                                Text(err, style = VetoText.Caption)
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = "Ensure web3/server is running at ${challenge.backendBaseUrl}",
                                    style = VetoText.Micro,
                                )
                                Spacer(Modifier.height(16.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    UnstyledButton(
                                        onClick = { deliverOnce(CircleChallengeOutcome.Cancelled) },
                                        contentPadding = PaddingValues(vertical = 12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(VetoColors.SoftChipBg),
                                    ) {
                                        Text("Cancel", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = VetoColors.InkPrimary)
                                    }
                                    UnstyledButton(
                                        onClick = {
                                            errorMessage = null
                                            loading = true
                                            retryNonce++
                                        },
                                        contentPadding = PaddingValues(vertical = 12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(VetoColors.InkPrimary)
                                            .testTag("circle_challenge_retry"),
                                    ) {
                                        Text("Retry", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private class ChallengeWebViewHolder(
    var webView: WebView? = null,
    var disposed: Boolean = false,
)

internal class VetoCircleBridge(
    private val mainHandler: Handler,
    private val isActive: () -> Boolean,
    private val onStartChallenge: () -> Unit,
    private val onUiReady: () -> Unit,
    private val onChallengeError: (String) -> Unit,
    private val onDeliver: (CircleChallengeOutcome) -> Unit,
) {
    @JavascriptInterface
    fun onReady() {
        mainHandler.post {
            if (isActive()) onStartChallenge()
        }
    }

    @JavascriptInterface
    fun onUiShown() {
        mainHandler.post {
            if (isActive()) onUiReady()
        }
    }

    @JavascriptInterface
    fun onComplete(payloadJson: String) {
        val parsed = runCatching { VetoBackendClient.parseObject(payloadJson) }.getOrNull()
        val status = (parsed?.get("status") as? String).orEmpty().ifBlank { "COMPLETE" }
        val type = (parsed?.get("type") as? String).orEmpty().ifBlank { "EXECUTE" }
        val txHash = (parsed?.get("txHash") as? String)?.takeIf { it.isNotBlank() }
        mainHandler.post {
            if (isActive()) {
                onDeliver(CircleChallengeOutcome.Completed(status = status, type = type, txHash = txHash))
            }
        }
    }

    @JavascriptInterface
    fun onError(code: String, message: String) {
        val formatted = "$message (code $code)"
        mainHandler.post {
            if (isActive()) {
                onChallengeError(formatted)
                onDeliver(CircleChallengeOutcome.Failed(formatted))
            }
        }
    }

    @JavascriptInterface
    fun onCancel() {
        mainHandler.post {
            if (isActive()) {
                onDeliver(CircleChallengeOutcome.Cancelled)
            }
        }
    }
}

internal fun isTrustedCircleSubframeHost(host: String?): Boolean {
    val clean = host?.trim()?.lowercase().orEmpty()
    return clean == "pw-auth.circle.com" || clean.endsWith(".circle.com")
}

internal fun formatChallengeWebError(rawDescription: String?): String {
    val msg = rawDescription.orEmpty()
    return when {
        msg.contains("CLEARTEXT", ignoreCase = true) ->
            "HTTPS is required for remote web3/server hosts (use https:// or local ADB 127.0.0.1)"
        msg.isBlank() -> "Unable to reach Circle challenge host"
        else -> msg
    }
}
