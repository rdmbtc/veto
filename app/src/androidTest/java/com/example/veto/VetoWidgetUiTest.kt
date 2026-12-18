package com.example.veto

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.veto.state.VetoWidgetSnapshot
import com.example.veto.widget.VetoWidgetProvider
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VetoWidgetUiTest {

    private fun dpToPx(context: Context, dp: Int): Int =
        (dp * context.resources.displayMetrics.density).toInt()

    private fun layoutAtSize(view: View, widthPx: Int, heightPx: Int) {
        val wSpec = View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
        view.measure(wSpec, hSpec)
        view.layout(0, 0, widthPx, heightPx)
    }

    @Test
    fun widgetCalmBentoState_fitsCompactAndStandard4x2BoundsWithAlignedTileHeaders() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val snapshot = VetoWidgetSnapshot(
            balanceDisplay = "$40.00",
            spentDisplay = "$0.85",
            budgetDisplay = "$5",
            runwayRemainingPercent = 83,
            liveAgents = 1,
            frozen = false,
            alertCount = 0,
            updatedAtMs = System.currentTimeMillis(),
        )
        val remoteViews = VetoWidgetProvider.buildRemoteViews(context, appWidgetId = 1, snapshot = snapshot)

        listOf(250 to 140, 320 to 175).forEach { (wDp, hDp) ->
            val parent = FrameLayout(context)
            val root = remoteViews.apply(context, parent)
            val wPx = dpToPx(context, wDp)
            val hPx = dpToPx(context, hDp)
            layoutAtSize(root, wPx, hPx)

            val header = root.findViewById<View>(R.id.widget_header)
            val bento = root.findViewById<View>(R.id.widget_bento_container)
            val alert = root.findViewById<View>(R.id.widget_alert_container)
            val footer = root.findViewById<View>(R.id.widget_footer)

            assertEquals(View.VISIBLE, bento.visibility)
            assertEquals(View.GONE, alert.visibility)
            assertTrue("Header must sit above bento at ${wDp}x${hDp}", header.bottom <= bento.top)
            assertTrue("Bento must sit above footer at ${wDp}x${hDp}", bento.bottom <= footer.top)
            assertTrue("Footer must stay inside widget bottom at ${wDp}x${hDp}", footer.bottom <= hPx)

            // Both Bento tiles must fit all 3 rows cleanly with zero vertical clipping
            val leftTile = root.findViewById<View>(R.id.widget_left_tile)
            val rightTile = root.findViewById<View>(R.id.widget_right_tile)
            val balanceLbl = root.findViewById<TextView>(R.id.widget_label_balance)
            val balanceVal = root.findViewById<TextView>(R.id.widget_balance_value)
            val agentsVal = root.findViewById<TextView>(R.id.widget_agents_value)
            val runwayLbl = root.findViewById<TextView>(R.id.widget_label_runway)
            val runwayPct = root.findViewById<TextView>(R.id.widget_runway_pct)
            val spentVal = root.findViewById<TextView>(R.id.widget_spent_value)
            val runwayBar = root.findViewById<ProgressBar>(R.id.widget_runway_bar)

            assertEquals("$40.00", balanceVal.text.toString())
            assertEquals("1 live agent", agentsVal.text.toString())
            assertEquals("83%", runwayPct.text.toString())
            assertEquals("$0.85 / $5", spentVal.text.toString())
            assertEquals(83, runwayBar.progress)

            assertTrue(
                "Left tile agents row must not be crushed at ${wDp}x${hDp} (height=${agentsVal.height})",
                agentsVal.height >= dpToPx(context, 10),
            )
            assertTrue(
                "Left tile agents row clipped at ${wDp}x${hDp}: bottom=${agentsVal.bottom} > inner=${leftTile.height - leftTile.paddingBottom}",
                agentsVal.bottom <= leftTile.height - leftTile.paddingBottom + 2,
            )
            assertTrue(
                "Right tile runway progress bar clipped at ${wDp}x${hDp}: bottom=${runwayBar.bottom} > inner=${rightTile.height - rightTile.paddingBottom} " +
                    "(headerRow=${(runwayLbl.parent as View).height}, spent=${spentVal.height}, bar=${runwayBar.height}, leftBottom=${agentsVal.bottom})",
                runwayBar.bottom <= rightTile.height - rightTile.paddingBottom + 2,
            )
            val leftLabelY = balanceLbl.top
            val rightLabelY = (runwayLbl.parent as View).top + runwayLbl.top
            assertTrue(
                "Left and right tile headers must align vertically (left=$leftLabelY, right=$rightLabelY)",
                abs(leftLabelY - rightLabelY) <= 3,
            )
        }
    }

    @Test
    fun widgetPendingAlertState_andPreviewLayout_renderUnclippedAtCompact4x2Bounds() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val alertSnap = VetoWidgetSnapshot(
            balanceDisplay = "$40.00",
            spentDisplay = "$0.00",
            budgetDisplay = "$5",
            runwayRemainingPercent = 100,
            liveAgents = 1,
            frozen = false,
            alertCount = 1,
            topAlertId = 2005L,
            topAlertAgent = "Codex-x402-Agent",
            topAlertHost = "api.perplexity.ai",
            topAlertAmount = "$0.85",
            topAlertReason = "x402 Purchase",
            updatedAtMs = System.currentTimeMillis(),
        )
        val remoteViews = VetoWidgetProvider.buildRemoteViews(context, appWidgetId = 2, snapshot = alertSnap)
        val root = remoteViews.apply(context, FrameLayout(context))
        val wPx = dpToPx(context, 250)
        val hPx = dpToPx(context, 140)
        layoutAtSize(root, wPx, hPx)

        val alertBox = root.findViewById<View>(R.id.widget_alert_container)
        val bentoBox = root.findViewById<View>(R.id.widget_bento_container)
        val statusPill = root.findViewById<TextView>(R.id.widget_status_pill)
        val amountView = root.findViewById<TextView>(R.id.widget_alert_amount)
        val routeView = root.findViewById<TextView>(R.id.widget_alert_route)
        val hintView = root.findViewById<TextView>(R.id.widget_alert_hint)
        val openBtn = root.findViewById<TextView>(R.id.widget_open_button)
        val vetoBtn = root.findViewById<TextView>(R.id.widget_refresh_button)

        assertEquals(View.VISIBLE, alertBox.visibility)
        assertEquals(View.GONE, bentoBox.visibility)
        assertEquals("● 1 Approval", statusPill.text.toString())
        assertEquals("$0.85 USDC", amountView.text.toString())
        assertEquals("Codex-x402-Agent → api.perplexity.ai", routeView.text.toString())
        assertEquals("Approve", openBtn.text.toString())
        assertEquals("Veto", vetoBtn.text.toString())
        assertTrue("Alert hint must not be crushed at 250x140 (height=${hintView.height})", hintView.height >= dpToPx(context, 10))
        assertTrue(
            "Alert hint clipped at 250x140: bottom=${hintView.bottom} > inner=${alertBox.height - alertBox.paddingBottom}",
            hintView.bottom <= alertBox.height - alertBox.paddingBottom + 2,
        )

        // Also inflate static preview layout at 250x140 to verify zero inflation/layout issues
        val preview = LayoutInflater.from(context).inflate(R.layout.widget_veto_preview, FrameLayout(context), false)
        layoutAtSize(preview, wPx, hPx)
        val previewHeader = preview.findViewById<View>(R.id.preview_widget_header)
        val previewFooter = preview.findViewById<View>(R.id.preview_widget_footer)
        assertTrue("Preview header and footer must never overlap", previewHeader.bottom < previewFooter.top)
        assertTrue("Preview footer must stay inside 140dp height", previewFooter.bottom <= hPx)
    }
}
