package com.example.veto.state

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import com.example.veto.web3.ArcConfig
import java.util.UUID

/**
 * Lightweight persistence contract for onboarding completion, backend URL, device identity,
 * Circle session token, and live owner wallet address. Pure interface for JVM unit testing.
 */
interface VetoPreferences {
    var onboardingCompleted: Boolean
    var backendBaseUrl: String
    var deviceId: String
    var sessionToken: String?
    var ownerAddress: String?
    var demoMode: Boolean
    var displayName: String
}

data class VetoWidgetSnapshot(
    val balanceDisplay: String = "$40.00",
    val spentDisplay: String = "$1.42",
    val budgetDisplay: String = "$5",
    val runwayRemainingPercent: Int = 72,
    val liveAgents: Int = 2,
    val frozen: Boolean = false,
    val alertCount: Int = 0,
    val topAlertId: Long? = null,
    val topAlertAgent: String? = null,
    val topAlertHost: String? = null,
    val topAlertAmount: String? = null,
    val topAlertReason: String? = null,
    val updatedAtMs: Long = 0L,
)

class InMemoryVetoPreferences(
    override var onboardingCompleted: Boolean = true,
    override var backendBaseUrl: String = ArcConfig.BACKEND_BASE_URL,
    override var deviceId: String = "veto-${UUID.randomUUID().toString().replace("-", "").take(16)}",
    override var sessionToken: String? = null,
    override var ownerAddress: String? = null,
    override var demoMode: Boolean = ArcConfig.DEMO_MODE,
    override var displayName: String = DEFAULT_DISPLAY_NAME,
) : VetoPreferences {
    companion object {
        const val DEFAULT_DISPLAY_NAME = "Veto Owner"
    }
}

class AndroidVetoPreferences(context: Context) : VetoPreferences {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override var onboardingCompleted: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
        set(value) {
            prefs.edit { putBoolean(KEY_ONBOARDING_COMPLETED, value) }
        }

    private val defaultBackendUrl: String = ArcConfig.VPS_BACKEND_BASE_URL

    override var backendBaseUrl: String
        get() = prefs.getString(KEY_BACKEND_URL, defaultBackendUrl)
            ?.takeIf { it.isNotBlank() }
            ?: defaultBackendUrl
        set(value) {
            prefs.edit { putString(KEY_BACKEND_URL, value.trim()) }
        }

    override var deviceId: String
        get() {
            val existing = prefs.getString(KEY_DEVICE_ID, null)
            if (!existing.isNullOrBlank()) return existing
            val generated = "veto-${UUID.randomUUID().toString().replace("-", "").take(20)}"
            prefs.edit { putString(KEY_DEVICE_ID, generated) }
            return generated
        }
        set(value) {
            prefs.edit { putString(KEY_DEVICE_ID, value.trim()) }
        }

    override var sessionToken: String?
        get() = prefs.getString(KEY_SESSION_TOKEN, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit { putString(KEY_SESSION_TOKEN, value) }
        }

    override var ownerAddress: String?
        get() = prefs.getString(KEY_OWNER_ADDRESS, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit { putString(KEY_OWNER_ADDRESS, value) }
        }

    override var demoMode: Boolean
        get() = prefs.getBoolean(KEY_DEMO_MODE, ArcConfig.DEMO_MODE)
        set(value) {
            prefs.edit { putBoolean(KEY_DEMO_MODE, value) }
        }

    override var displayName: String
        get() = prefs.getString(KEY_DISPLAY_NAME, InMemoryVetoPreferences.DEFAULT_DISPLAY_NAME)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: InMemoryVetoPreferences.DEFAULT_DISPLAY_NAME
        set(value) {
            val clean = value.trim().take(MAX_DISPLAY_NAME_LENGTH)
            prefs.edit {
                if (clean.isEmpty()) {
                    remove(KEY_DISPLAY_NAME)
                } else {
                    putString(KEY_DISPLAY_NAME, clean)
                }
            }
        }

    fun saveWidgetSnapshot(snapshot: VetoWidgetSnapshot) {
        prefs.edit {
            putString(KEY_WIDGET_BALANCE, snapshot.balanceDisplay)
            putString(KEY_WIDGET_SPENT, snapshot.spentDisplay)
            putString(KEY_WIDGET_BUDGET, snapshot.budgetDisplay)
            putInt(KEY_WIDGET_RUNWAY_PCT, snapshot.runwayRemainingPercent.coerceIn(0, 100))
            putInt(KEY_WIDGET_LIVE_AGENTS, snapshot.liveAgents.coerceAtLeast(0))
            putBoolean(KEY_WIDGET_FROZEN, snapshot.frozen)
            putInt(KEY_WIDGET_ALERT_COUNT, snapshot.alertCount.coerceAtLeast(0))
            putLong(KEY_WIDGET_ALERT_ID, snapshot.topAlertId ?: -1L)
            putString(KEY_WIDGET_ALERT_AGENT, snapshot.topAlertAgent.orEmpty())
            putString(KEY_WIDGET_ALERT_HOST, snapshot.topAlertHost.orEmpty())
            putString(KEY_WIDGET_ALERT_AMOUNT, snapshot.topAlertAmount.orEmpty())
            putString(KEY_WIDGET_ALERT_REASON, snapshot.topAlertReason.orEmpty())
            putLong(KEY_WIDGET_UPDATED_MS, snapshot.updatedAtMs)
        }
    }

    fun readWidgetSnapshot(): VetoWidgetSnapshot {
        val alertId = prefs.getLong(KEY_WIDGET_ALERT_ID, -1L).takeIf { it > 0L }
        return VetoWidgetSnapshot(
            balanceDisplay = prefs.getString(KEY_WIDGET_BALANCE, "$40.00") ?: "$40.00",
            spentDisplay = prefs.getString(KEY_WIDGET_SPENT, "$1.42") ?: "$1.42",
            budgetDisplay = prefs.getString(KEY_WIDGET_BUDGET, "$5") ?: "$5",
            runwayRemainingPercent = prefs.getInt(KEY_WIDGET_RUNWAY_PCT, 72),
            liveAgents = prefs.getInt(KEY_WIDGET_LIVE_AGENTS, 2),
            frozen = prefs.getBoolean(KEY_WIDGET_FROZEN, false),
            alertCount = prefs.getInt(KEY_WIDGET_ALERT_COUNT, 0),
            topAlertId = alertId,
            topAlertAgent = prefs.getString(KEY_WIDGET_ALERT_AGENT, null)?.takeIf { it.isNotBlank() },
            topAlertHost = prefs.getString(KEY_WIDGET_ALERT_HOST, null)?.takeIf { it.isNotBlank() },
            topAlertAmount = prefs.getString(KEY_WIDGET_ALERT_AMOUNT, null)?.takeIf { it.isNotBlank() },
            topAlertReason = prefs.getString(KEY_WIDGET_ALERT_REASON, null)?.takeIf { it.isNotBlank() },
            updatedAtMs = prefs.getLong(KEY_WIDGET_UPDATED_MS, 0L),
        )
    }

    companion object {
        const val PREFS_NAME = "veto_agent_guard_prefs"
        const val MAX_DISPLAY_NAME_LENGTH = 28
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
        private const val KEY_BACKEND_URL = "backend_base_url"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_SESSION_TOKEN = "session_token"
        private const val KEY_OWNER_ADDRESS = "owner_address"
        private const val KEY_DEMO_MODE = "demo_mode"
        private const val KEY_DISPLAY_NAME = "user_display_name"
        private const val KEY_WIDGET_BALANCE = "widget_balance"
        private const val KEY_WIDGET_SPENT = "widget_spent"
        private const val KEY_WIDGET_BUDGET = "widget_budget"
        private const val KEY_WIDGET_RUNWAY_PCT = "widget_runway_pct"
        private const val KEY_WIDGET_LIVE_AGENTS = "widget_live_agents"
        private const val KEY_WIDGET_FROZEN = "widget_frozen"
        private const val KEY_WIDGET_ALERT_COUNT = "widget_alert_count"
        private const val KEY_WIDGET_ALERT_ID = "widget_alert_id"
        private const val KEY_WIDGET_ALERT_AGENT = "widget_alert_agent"
        private const val KEY_WIDGET_ALERT_HOST = "widget_alert_host"
        private const val KEY_WIDGET_ALERT_AMOUNT = "widget_alert_amount"
        private const val KEY_WIDGET_ALERT_REASON = "widget_alert_reason"
        private const val KEY_WIDGET_UPDATED_MS = "widget_updated_ms"

        private fun isEmulatorDevice(): Boolean =
            Build.FINGERPRINT.startsWith("generic") ||
                Build.FINGERPRINT.startsWith("unknown") ||
                Build.MODEL.contains("google_sdk") ||
                Build.MODEL.contains("Emulator") ||
                Build.MODEL.contains("Android SDK built for x86") ||
                Build.HARDWARE.contains("goldfish") ||
                Build.HARDWARE.contains("ranchu") ||
                Build.PRODUCT.contains("sdk_gphone") ||
                Build.PRODUCT.contains("emulator") ||
                (Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic"))
    }
}
