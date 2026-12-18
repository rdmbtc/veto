package io.arc.agentguard.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import io.arc.agentguard.MainActivity

/**
 * FCM data message from your backend when AgentGuard emits ApprovalRequested (or the offchain
 * engine raises an alert). Payload: { type: "approval", requestId, agent, host, amountMicro, limitMicro }
 */
class GuardMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        // TODO: call Backend.registerPush(token) from a WorkManager job.
    }

    override fun onMessageReceived(m: RemoteMessage) {
        if (m.data["type"] != "approval") return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Guardrail alerts", NotificationManager.IMPORTANCE_HIGH),
        )
        val agent = m.data["agent"].orEmpty()
        val host = m.data["host"].orEmpty()
        val amount = (m.data["amountMicro"]?.toLongOrNull() ?: 0L) / 1_000_000.0
        val id = m.data["requestId"].orEmpty()

        fun open(action: String) = PendingIntent.getActivity(
            this, (id + action).hashCode(),
            Intent(this, MainActivity::class.java).putExtra("requestId", id).putExtra("action", action)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        nm.notify(
            id.hashCode(),
            NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("$agent wants to pay $%.2f".format(amount))
                .setContentText("x402 • $host — needs your approval")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open("open"))
                // Approve opens the app so biometrics can run. Veto is safe to do from the shade.
                .addAction(0, "Veto", open("veto"))
                .addAction(0, "Review", open("approve"))
                .setAutoCancel(true)
                .build(),
        )
    }

    private companion object { const val CHANNEL = "guardrail_alerts" }
}
