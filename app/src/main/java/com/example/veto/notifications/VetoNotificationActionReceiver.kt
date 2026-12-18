package com.example.veto.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.veto.state.AndroidVetoPreferences
import com.example.veto.web3.Usdc
import com.example.veto.web3.VetoBackendClient
import com.example.veto.widget.VetoWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class VetoNotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != VetoNotificationHelper.ACTION_VETO_APPROVAL) return
        val requestId = intent.getLongExtra(VetoNotificationHelper.EXTRA_APPROVAL_REQUEST_ID, -1L)
        if (requestId <= 0L) return

        VetoNotificationHelper.cancelApprovalNotification(context, requestId)
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = AndroidVetoPreferences(context)
                val client = VetoBackendClient()
                val baseUrl = client.resolveReachableBaseUrl(prefs.backendBaseUrl) { fallback ->
                    prefs.backendBaseUrl = fallback
                    prefs.sessionToken = null
                }
                client.withFreshSession(
                    baseUrl = baseUrl,
                    deviceId = prefs.deviceId,
                    cachedToken = { prefs.sessionToken },
                    saveToken = { prefs.sessionToken = it },
                ) { authToken ->
                    client.resolveApproval(
                        baseUrl = baseUrl,
                        bearerToken = authToken,
                        approvalId = requestId,
                        decision = "VETOED",
                        biometricVerified = false,
                    )
                }

                // Refresh remaining queue so widget reflects accurate alert count
                val remaining = client.withFreshSession(
                    baseUrl = baseUrl,
                    deviceId = prefs.deviceId,
                    cachedToken = { prefs.sessionToken },
                    saveToken = { prefs.sessionToken = it },
                ) { authToken ->
                    client.pendingApprovals(baseUrl, authToken)
                }.getOrNull()

                val snap = prefs.readWidgetSnapshot()
                if (remaining != null) {
                    val top = remaining.firstOrNull()
                    prefs.saveWidgetSnapshot(
                        snap.copy(
                            alertCount = remaining.size,
                            topAlertId = top?.id,
                            topAlertAgent = top?.agentName,
                            topAlertHost = top?.host,
                            topAlertAmount = top?.let { Usdc(it.amountMicro).format() },
                            topAlertReason = top?.description?.ifBlank { top.reason },
                            updatedAtMs = System.currentTimeMillis(),
                        )
                    )
                } else if (snap.topAlertId == requestId) {
                    prefs.saveWidgetSnapshot(
                        snap.copy(
                            alertCount = (snap.alertCount - 1).coerceAtLeast(0),
                            topAlertId = null,
                            topAlertAgent = null,
                            topAlertHost = null,
                            topAlertAmount = null,
                            topAlertReason = null,
                            updatedAtMs = System.currentTimeMillis(),
                        )
                    )
                }
                VetoWidgetProvider.updateAllWidgets(context)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
