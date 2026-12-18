package com.example.veto.notifications

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.veto.model.GuardrailAlert
import com.example.veto.state.AndroidVetoPreferences
import com.example.veto.web3.BackendApiException
import com.example.veto.web3.BackendLiveEvent
import com.example.veto.web3.BackendPendingApproval
import com.example.veto.web3.Usdc
import com.example.veto.web3.VetoBackendClient
import com.example.veto.widget.VetoWidgetProvider
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Lightweight Foreground Service maintaining a single persistent SSE link to `veto_backend`
 * so AI agent x402 purchase requests trigger instant Android Biometric Notifications and
 * live Home Screen Widget updates even when the app is minimized or the screen is locked.
 */
class VetoMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val backendClient = VetoBackendClient()
    private val notifiedIds: MutableSet<Long> = Collections.synchronizedSet(mutableSetOf())
    private var startedLoop = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTimeout(startId: Int) {
        stopSelf(startId)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf(startId)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = AndroidVetoPreferences(applicationContext)
        if (prefs.demoMode) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notif = VetoNotificationHelper.buildMonitorForegroundNotification(
            applicationContext,
            "Listening for Arc Testnet x402 payment approvals",
        )
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    VetoNotificationHelper.MONITOR_NOTIFICATION_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(VetoNotificationHelper.MONITOR_NOTIFICATION_ID, notif)
            }
        }.onFailure {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!startedLoop) {
            startedLoop = true
            startRealtimeLoop()
        }
        return START_NOT_STICKY
    }

    private fun startRealtimeLoop() {
        scope.launch {
            var retryMs = 2_500L
            while (isActive) {
                val prefs = AndroidVetoPreferences(applicationContext)
                if (prefs.demoMode) {
                    stopSelf()
                    return@launch
                }
                val baseUrl = backendClient.resolveReachableBaseUrl(prefs.backendBaseUrl) { fallback ->
                    prefs.backendBaseUrl = fallback
                    prefs.sessionToken = null
                }

                // Sync any pending approvals queued before connect (auto-refreshes expired 24h JWT on HTTP 401)
                val pendingRes = backendClient.withFreshSession(
                    baseUrl = baseUrl,
                    deviceId = prefs.deviceId,
                    cachedToken = { prefs.sessionToken },
                    saveToken = { prefs.sessionToken = it },
                ) { authToken ->
                    backendClient.pendingApprovals(baseUrl, authToken)
                }
                pendingRes.onSuccess { pending ->
                    syncPendingSnapshotAndNotify(prefs, pending)
                }

                val token = prefs.sessionToken
                if (token.isNullOrBlank()) {
                    delay(retryMs)
                    retryMs = (retryMs * 2L).coerceAtMost(30_000L)
                    continue
                }

                // Stream real-time SSE approval events
                var sseError: Throwable? = null
                backendClient.streamLiveEvents(baseUrl, token)
                    .catch { err -> sseError = err }
                    .collect { ev ->
                        retryMs = 2_500L
                        when (ev) {
                            is BackendLiveEvent.ApprovalRequested -> {
                                val appr = ev.approval
                                if (appr.status == "PENDING") {
                                    notifyIfNew(appr)
                                    val cur = prefs.readWidgetSnapshot()
                                    prefs.saveWidgetSnapshot(
                                        cur.copy(
                                            alertCount = maxOf(1, cur.alertCount),
                                            topAlertId = appr.id,
                                            topAlertAgent = appr.agentName,
                                            topAlertHost = appr.host,
                                            topAlertAmount = Usdc(appr.amountMicro).format(),
                                            topAlertReason = appr.description.ifBlank { appr.reason },
                                            updatedAtMs = System.currentTimeMillis(),
                                        )
                                    )
                                    VetoWidgetProvider.updateAllWidgets(applicationContext)
                                }
                            }
                            is BackendLiveEvent.ApprovalResolved -> {
                                notifiedIds.remove(ev.approval.id)
                                VetoNotificationHelper.cancelApprovalNotification(applicationContext, ev.approval.id)
                                backendClient.withFreshSession(
                                    baseUrl = baseUrl,
                                    deviceId = prefs.deviceId,
                                    cachedToken = { prefs.sessionToken },
                                    saveToken = { prefs.sessionToken = it },
                                ) { authToken ->
                                    backendClient.pendingApprovals(baseUrl, authToken)
                                }.onSuccess { remaining ->
                                    syncPendingSnapshotAndNotify(prefs, remaining)
                                }
                            }
                            is BackendLiveEvent.Feed -> Unit
                        }
                    }

                if (sseError is BackendApiException && (sseError as BackendApiException).statusCode == 401) {
                    prefs.sessionToken = null
                    retryMs = 1_000L
                }

                delay(retryMs)
                retryMs = (retryMs * 2L).coerceAtMost(20_000L)
            }
        }
    }

    private fun syncPendingSnapshotAndNotify(
        prefs: AndroidVetoPreferences,
        pending: List<BackendPendingApproval>,
    ) {
        val top = pending.firstOrNull()
        val cur = prefs.readWidgetSnapshot()
        prefs.saveWidgetSnapshot(
            cur.copy(
                alertCount = pending.size,
                topAlertId = top?.id,
                topAlertAgent = top?.agentName,
                topAlertHost = top?.host,
                topAlertAmount = top?.let { Usdc(it.amountMicro).format() },
                topAlertReason = top?.description?.ifBlank { top.reason },
                updatedAtMs = System.currentTimeMillis(),
            )
        )
        VetoWidgetProvider.updateAllWidgets(applicationContext)
        pending.forEach { notifyIfNew(it) }
    }

    private fun notifyIfNew(appr: BackendPendingApproval) {
        if (!notifiedIds.add(appr.id)) return
        VetoNotificationHelper.showApprovalNotification(
            applicationContext,
            GuardrailAlert(
                requestId = appr.id,
                agentName = appr.agentName,
                agentAddress = appr.agentAddress,
                host = appr.host,
                amount = Usdc(appr.amountMicro),
                limit = Usdc.ZERO,
                requiresBiometric = appr.requiresBiometric,
                expiresAtMs = appr.expiresAt,
                reason = appr.reason,
                source = appr.source,
                payTo = appr.payTo,
                resource = appr.resource,
                description = appr.description,
            ),
        )
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun startIfPermitted(context: Context) {
            val prefs = AndroidVetoPreferences(context)
            if (prefs.demoMode) return
            if (!VetoNotificationHelper.hasNotificationPermission(context)) return
            runCatching {
                val intent = Intent(context, VetoMonitorService::class.java)
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, VetoMonitorService::class.java))
            }
        }
    }
}
