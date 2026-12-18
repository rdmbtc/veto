package com.example.veto.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.veto.MainActivity
import com.example.veto.R
import com.example.veto.model.GuardrailAlert

object VetoNotificationHelper {
    const val CHANNEL_APPROVALS = "veto_approvals"
    const val CHANNEL_MONITOR = "veto_monitor"
    const val MONITOR_NOTIFICATION_ID = 4100
    const val EXTRA_APPROVAL_REQUEST_ID = "veto_approval_request_id"
    const val EXTRA_AUTO_PROMPT_BIOMETRIC = "veto_auto_prompt_biometric"
    const val ACTION_VETO_APPROVAL = "com.example.veto.ACTION_VETO_APPROVAL"

    private const val VETO_ORANGE_INT = 0xFFFD581A.toInt()

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val approvals = NotificationChannel(
            CHANNEL_APPROVALS,
            "Biometric Payment Approvals",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Instant heads-up alerts when an AI agent requests an Arc Testnet x402 payment."
            enableLights(true)
            lightColor = VETO_ORANGE_INT
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 180L, 90L, 220L)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val monitor = NotificationChannel(
            CHANNEL_MONITOR,
            "Live Guard Monitor",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps Veto connected to Arc Testnet for instant biometric approval alerts."
            setShowBadge(false)
        }

        mgr.createNotificationChannel(approvals)
        mgr.createNotificationChannel(monitor)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun buildOpenApprovalIntent(
        context: Context,
        requestId: Long,
        autoPromptBiometric: Boolean = true,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_APPROVAL_REQUEST_ID, requestId)
            putExtra(EXTRA_AUTO_PROMPT_BIOMETRIC, autoPromptBiometric)
        }
        val reqCode = (requestId and 0x7FFF_FFFFL).toInt()
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun buildVetoApprovalIntent(
        context: Context,
        requestId: Long,
    ): PendingIntent {
        val vetoIntent = Intent(context, VetoNotificationActionReceiver::class.java).apply {
            action = ACTION_VETO_APPROVAL
            putExtra(EXTRA_APPROVAL_REQUEST_ID, requestId)
        }
        return PendingIntent.getBroadcast(
            context,
            ((requestId + 50_000L) and 0x7FFF_FFFFL).toInt(),
            vetoIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun showApprovalNotification(context: Context, alert: GuardrailAlert) {
        ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val openPending = buildOpenApprovalIntent(context, alert.requestId, autoPromptBiometric = true)
        val vetoPending = buildVetoApprovalIntent(context, alert.requestId)

        val amountText = "${alert.amount.format()} USDC"
        val title = formatApprovalNotificationTitle(amountText, alert.requiresBiometric)
        val summary = "${alert.agentName} → ${alert.host}"
        val detail = buildString {
            append(summary)
            append("\n")
            append(alert.description?.takeIf { it.isNotBlank() } ?: alert.reason)
            append("\nTap to verify with Fingerprint or Face Scan on Arc Testnet.")
        }

        val notif = NotificationCompat.Builder(context, CHANNEL_APPROVALS)
            .setSmallIcon(R.drawable.ic_veto_notif)
            .setColor(VETO_ORANGE_INT)
            .setColorized(false)
            .setContentTitle(title)
            .setContentText(summary)
            .setSubText("Arc x402")
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .addAction(0, "Verify & Approve", openPending)
            .addAction(0, "Veto", vetoPending)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notificationIdFor(alert.requestId), notif)
        } catch (_: SecurityException) {
            // Permission may have been revoked between check and notify.
        }
    }

    fun cancelApprovalNotification(context: Context, requestId: Long) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(notificationIdFor(requestId))
        }
    }

    fun showTestNotification(context: Context): Boolean {
        ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            9901,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_APPROVALS)
            .setSmallIcon(R.drawable.ic_veto_notif)
            .setColor(VETO_ORANGE_INT)
            .setContentTitle("Veto Guard · Notifications Active")
            .setContentText("Ready for instant Arc Testnet x402 biometric payment approvals.")
            .setSubText("Arc Testnet")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(9901, notif)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun buildMonitorForegroundNotification(context: Context, statusText: String): Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            MONITOR_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_veto_notif)
            .setColor(VETO_ORANGE_INT)
            .setContentTitle("Veto AI Payment Guard")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build()
    }

    internal fun formatApprovalNotificationTitle(amountText: String, requiresBiometric: Boolean): String =
        if (requiresBiometric) {
            "$amountText · Biometric"
        } else {
            "Approve $amountText"
        }

    private fun notificationIdFor(requestId: Long): Int =
        10_000 + ((requestId and 0xFFFFL).toInt())
}
