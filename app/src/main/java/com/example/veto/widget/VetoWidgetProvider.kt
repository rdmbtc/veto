package com.example.veto.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import com.example.veto.MainActivity
import com.example.veto.R
import com.example.veto.model.GuardrailAlert
import com.example.veto.notifications.VetoNotificationHelper
import com.example.veto.state.AndroidVetoPreferences
import com.example.veto.state.VetoWidgetSnapshot
import com.example.veto.web3.ArcRpcClient
import com.example.veto.web3.Usdc
import com.example.veto.web3.VetoBackendClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VetoWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        // Render cached warm snapshot immediately, then refresh live Arc RPC & x402 approvals asynchronously
        appWidgetIds.forEach { appWidgetId ->
            updateSingleWidget(context, appWidgetManager, appWidgetId)
        }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                refreshSnapshotFromNetwork(context)
                updateAllWidgets(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET_REFRESH) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    refreshSnapshotFromNetwork(context)
                    updateAllWidgets(context)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private suspend fun refreshSnapshotFromNetwork(context: Context) {
        val prefs = AndroidVetoPreferences(context)
        val cur = prefs.readWidgetSnapshot()
        val baseUrl = prefs.backendBaseUrl
        val client = VetoBackendClient()
        val rpc = ArcRpcClient()

        var next = cur.copy(updatedAtMs = System.currentTimeMillis())

        val ownerAddr = prefs.ownerAddress
        if (!ownerAddr.isNullOrBlank()) {
            rpc.fetchSnapshot(ownerAddr).onSuccess { snap ->
                val displayBal = when {
                    snap.vaultBalance.micro > 0L -> snap.vaultBalance.format()
                    snap.ownerUsdcBalance.micro > 0L -> snap.ownerUsdcBalance.format()
                    else -> Usdc.ZERO.format()
                }
                next = next.copy(
                    balanceDisplay = displayBal,
                    frozen = snap.frozen,
                )
            }
        }

        if (!prefs.demoMode) {
            val resolvedUrl = client.resolveReachableBaseUrl(baseUrl) { fallback ->
                prefs.backendBaseUrl = fallback
                prefs.sessionToken = null
            }
            client.withFreshSession(
                baseUrl = resolvedUrl,
                deviceId = prefs.deviceId,
                cachedToken = { prefs.sessionToken },
                saveToken = { prefs.sessionToken = it },
            ) { authToken ->
                client.listAgents(resolvedUrl, authToken)
            }.onSuccess { agents ->
                next = next.copy(liveAgents = if (next.frozen) 0 else agents.size)
            }

            client.withFreshSession(
                baseUrl = resolvedUrl,
                deviceId = prefs.deviceId,
                cachedToken = { prefs.sessionToken },
                saveToken = { prefs.sessionToken = it },
            ) { authToken ->
                client.pendingApprovals(resolvedUrl, authToken)
            }.onSuccess { pending ->
                val top = pending.firstOrNull()
                next = next.copy(
                    alertCount = pending.size,
                    topAlertId = top?.id,
                    topAlertAgent = top?.agentName,
                    topAlertHost = top?.host,
                    topAlertAmount = top?.let { Usdc(it.amountMicro).format() },
                    topAlertReason = top?.description?.ifBlank { top.reason },
                )
                if (top != null && top.id != cur.topAlertId) {
                    VetoNotificationHelper.showApprovalNotification(
                        context,
                        GuardrailAlert(
                            requestId = top.id,
                            agentName = top.agentName,
                            agentAddress = top.agentAddress,
                            host = top.host,
                            amount = Usdc(top.amountMicro),
                            limit = Usdc.ZERO,
                            requiresBiometric = top.requiresBiometric,
                            expiresAtMs = top.expiresAt,
                            reason = top.reason,
                            source = top.source,
                            payTo = top.payTo,
                            resource = top.resource,
                            description = top.description,
                        ),
                    )
                }
            }
        }

        prefs.saveWidgetSnapshot(next)
    }

    companion object {
        const val ACTION_WIDGET_REFRESH = "com.example.veto.ACTION_WIDGET_REFRESH"

        private const val COLOR_ORANGE = 0xFFFD581A.toInt()
        private const val COLOR_SAGE = 0xFF3E9C5C.toInt()
        private const val COLOR_AMBER = 0xFF9A723D.toInt()

        fun updateAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val ids = appWidgetManager.getAppWidgetIds(ComponentName(context, VetoWidgetProvider::class.java))
            if (ids.isEmpty()) return
            ids.forEach { id -> updateSingleWidget(context, appWidgetManager, id) }
        }

        fun requestPinWidget(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val mgr = AppWidgetManager.getInstance(context)
            if (!mgr.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, VetoWidgetProvider::class.java)
            return runCatching { mgr.requestPinAppWidget(provider, null, null) }.getOrDefault(false)
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
        ) {
            val snapshot = AndroidVetoPreferences(context).readWidgetSnapshot()
            val views = buildRemoteViews(context, appWidgetId, snapshot)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        internal fun buildRemoteViews(
            context: Context,
            appWidgetId: Int,
            snapshot: VetoWidgetSnapshot,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_veto)

            val topAlertId = snapshot.topAlertId
            val hasAlert = snapshot.alertCount > 0 && topAlertId != null

            // Status pill styling strictly in Veto's warm brand palette
            when {
                snapshot.frozen -> {
                    views.setTextViewText(R.id.widget_status_pill, "● Frozen")
                    views.setTextColor(R.id.widget_status_pill, COLOR_AMBER)
                    views.setInt(R.id.widget_status_pill, "setBackgroundResource", R.drawable.bg_widget_pill_amber)
                }
                hasAlert -> {
                    val label = if (snapshot.alertCount == 1) "● 1 Approval" else "● ${snapshot.alertCount} Alerts"
                    views.setTextViewText(R.id.widget_status_pill, label)
                    views.setTextColor(R.id.widget_status_pill, COLOR_ORANGE)
                    views.setInt(R.id.widget_status_pill, "setBackgroundResource", R.drawable.bg_widget_pill_orange)
                }
                else -> {
                    views.setTextViewText(R.id.widget_status_pill, "● Protected")
                    views.setTextColor(R.id.widget_status_pill, COLOR_SAGE)
                    views.setInt(R.id.widget_status_pill, "setBackgroundResource", R.drawable.bg_widget_pill_green)
                }
            }

            if (hasAlert) {
                views.setViewVisibility(R.id.widget_alert_container, View.VISIBLE)
                views.setViewVisibility(R.id.widget_bento_container, View.GONE)
                views.setTextViewText(
                    R.id.widget_alert_amount,
                    "${snapshot.topAlertAmount ?: "$0.85"} USDC",
                )
                views.setTextViewText(
                    R.id.widget_alert_route,
                    "${snapshot.topAlertAgent ?: "AI Agent"} → ${snapshot.topAlertHost ?: "x402"}",
                )
                views.setTextViewText(
                    R.id.widget_alert_hint,
                    "Tap to approve with Fingerprint or Face Scan",
                )
                views.setTextViewText(R.id.widget_open_button, "Approve")
                views.setTextViewText(R.id.widget_refresh_button, "Veto")

                val alertIntent = VetoNotificationHelper.buildOpenApprovalIntent(
                    context = context,
                    requestId = topAlertId,
                    autoPromptBiometric = true,
                )
                val vetoIntent = VetoNotificationHelper.buildVetoApprovalIntent(
                    context = context,
                    requestId = topAlertId,
                )
                views.setOnClickPendingIntent(R.id.widget_root, alertIntent)
                views.setOnClickPendingIntent(R.id.widget_alert_container, alertIntent)
                views.setOnClickPendingIntent(R.id.widget_open_button, alertIntent)
                views.setOnClickPendingIntent(R.id.widget_refresh_button, vetoIntent)
            } else {
                views.setViewVisibility(R.id.widget_alert_container, View.GONE)
                views.setViewVisibility(R.id.widget_bento_container, View.VISIBLE)
                views.setTextViewText(R.id.widget_balance_value, snapshot.balanceDisplay)
                val agentText = if (snapshot.frozen) {
                    "Vault halted"
                } else {
                    "${snapshot.liveAgents} live agent${if (snapshot.liveAgents == 1) "" else "s"}"
                }
                views.setTextViewText(R.id.widget_agents_value, agentText)
                views.setTextColor(R.id.widget_agents_value, if (snapshot.frozen) COLOR_AMBER else COLOR_SAGE)

                val pct = snapshot.runwayRemainingPercent.coerceIn(0, 100)
                views.setTextViewText(R.id.widget_runway_pct, "$pct%")
                views.setTextViewText(R.id.widget_spent_value, "${snapshot.spentDisplay} / ${snapshot.budgetDisplay}")
                views.setProgressBar(R.id.widget_runway_bar, 100, pct, false)
                views.setTextViewText(R.id.widget_open_button, "Open")
                views.setTextViewText(R.id.widget_refresh_button, "Sync")

                val launchIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                val openPi = PendingIntent.getActivity(
                    context,
                    appWidgetId,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                views.setOnClickPendingIntent(R.id.widget_root, openPi)
                views.setOnClickPendingIntent(R.id.widget_open_button, openPi)

                val refreshIntent = Intent(context, VetoWidgetProvider::class.java).apply {
                    action = ACTION_WIDGET_REFRESH
                }
                val refreshPi = PendingIntent.getBroadcast(
                    context,
                    7700 + appWidgetId,
                    refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                views.setOnClickPendingIntent(R.id.widget_refresh_button, refreshPi)
            }

            val syncText = if (snapshot.updatedAtMs > 0L) {
                val timeFmt = SimpleDateFormat("HH:mm", Locale.US).format(Date(snapshot.updatedAtMs))
                "Arc Testnet · Synced $timeFmt"
            } else {
                "x402 Guardrails Armed"
            }
            views.setTextViewText(R.id.widget_footer_sync, syncText)

            return views
        }
    }
}
