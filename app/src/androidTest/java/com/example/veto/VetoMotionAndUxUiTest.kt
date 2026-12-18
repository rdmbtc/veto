package com.example.veto

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.composeunstyled.DrawerHost
import com.example.veto.model.DailyRunwayMetrics
import com.example.veto.model.GuardrailTier
import com.example.veto.state.AndroidVetoPreferences
import com.example.veto.state.InMemoryVetoPreferences
import com.example.veto.state.VetoUiState
import com.example.veto.state.VetoViewModel
import com.example.veto.ui.VetoApp
import com.example.veto.ui.components.ActivityCalendarDotGridCard
import com.example.veto.ui.components.DailyRunwayConcentricGauge
import com.example.veto.ui.components.EditDisplayNameSheet
import com.example.veto.ui.components.LocalReducedMotion
import com.example.veto.ui.components.VetoMorphingActionButton
import com.example.veto.ui.components.VetoSubmitButton
import com.example.veto.ui.components.VetoSubmitState
import com.example.veto.ui.screens.ProfileScreen
import com.example.veto.ui.screens.RulesScreen
import com.example.veto.ui.theme.VetoTheme
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VetoMotionAndUxUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun assertWithinWidth(tag: String, maxWidthDp: Float) {
        val bounds = composeRule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("Node '$tag' clipped left: ${bounds.left}", bounds.left >= (-1f).dp)
        assertTrue("Node '$tag' overflowed right ($maxWidthDp): ${bounds.right}", bounds.right <= (maxWidthDp + 1f).dp)
    }

    /**
     * Simulates a slow failing submit action + rapid double click:
     * - Only ONE request starts
     * - Button width stays fixed across Idle, Pending, and Retry states
     * - Inline spinner & pending label render while pending
     * - On failure, typed input is preserved and Retry action is restored and succeeds on retry
     */
    @Test
    fun submitButton_slowFailureAndDoubleClick_startsOnlyOneRequestPreservesInputAndRetries() {
        var visible by mutableStateOf(true)
        var requestCount by mutableIntStateOf(0)
        var savedName by mutableStateOf<String?>(null)
        var firstDeferred = CompletableDeferred<Result<String>>()
        var secondDeferred = CompletableDeferred<Result<String>>()

        composeRule.setContent {
            VetoTheme {
                DrawerHost(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                    Box(modifier = Modifier.testTag("edit_name_host"))
                    EditDisplayNameSheet(
                        visible = visible,
                        currentName = "Veto Owner",
                        onSaveName = { raw ->
                            val attempt = ++requestCount
                            val res = if (attempt == 1) firstDeferred.await() else secondDeferred.await()
                            res.onSuccess { savedName = it }
                            res
                        },
                        onDismiss = { visible = false },
                    )
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithTag("edit_name_input").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        // Edit input text
        composeRule.onNodeWithTag("edit_name_input").performTextClearance()
        composeRule.onNodeWithTag("edit_name_input").performTextInput("Satoshi")
        composeRule.waitForIdle()

        val idleWidth = composeRule.onNodeWithTag("confirm_edit_name_button").getUnclippedBoundsInRoot().width

        // Simulate rapid double-click while slow request is pending
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("confirm_edit_name_button").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("confirm_edit_name_button").performClick()
        composeRule.mainClock.advanceTimeByFrame()

        assertEquals("Rapid double click must start strictly ONE request", 1, requestCount)
        composeRule.onNodeWithTag("confirm_edit_name_button_spinner", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Saving name…").assertIsDisplayed()

        val pendingWidth = composeRule.onNodeWithTag("confirm_edit_name_button").getUnclippedBoundsInRoot().width
        assertTrue(
            "Button width must remain fixed while pending (idle=$idleWidth, pending=$pendingWidth)",
            abs(idleWidth.value - pendingWidth.value) <= 1.5f,
        )

        // Complete slow request with failure -> input MUST stay preserved and Retry restored!
        composeRule.mainClock.autoAdvance = true
        firstDeferred.complete(Result.failure(RuntimeException("Temporary network error")))
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Retry Save").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Temporary network error").assertIsDisplayed()
        composeRule.onNodeWithTag("edit_name_input").assertTextContains("Satoshi")

        val retryWidth = composeRule.onNodeWithTag("confirm_edit_name_button").getUnclippedBoundsInRoot().width
        assertTrue(
            "Button width must remain fixed in Retry state (idle=$idleWidth, retry=$retryWidth)",
            abs(idleWidth.value - retryWidth.value) <= 1.5f,
        )

        // Retry succeeds cleanly and dismisses sheet
        composeRule.onNodeWithTag("confirm_edit_name_button").performClick()
        secondDeferred.complete(Result.success("Satoshi"))
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithTag("edit_name_sheet_title").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(2, requestCount)
        assertEquals("Satoshi", savedName)
    }

    @Test
    fun submitButton_reducedMotionKeyboardEnterAndNarrow320dp_activatesCleanly() {
        var submitCount by mutableIntStateOf(0)
        var state by mutableStateOf<VetoSubmitState>(VetoSubmitState.Idle)

        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalReducedMotion provides true,
                LocalDensity provides Density(base.density, fontScale = 1.5f),
            ) {
                VetoTheme {
                    Box(modifier = Modifier.size(width = 320.dp, height = 180.dp).padding(16.dp)) {
                        VetoSubmitButton(
                            idleLabel = "Save Policy",
                            state = state,
                            onSubmit = {
                                submitCount++
                                state = VetoSubmitState.Success("Policy saved")
                            },
                            buttonTestTag = "kb_submit_btn",
                            statusTestTag = "kb_submit_status",
                        )
                    }
                }
            }
        }

        assertWithinWidth("kb_submit_btn", 320f)
        composeRule.onNodeWithTag("kb_submit_btn").requestFocus()
        composeRule.onNodeWithTag("kb_submit_btn").performKeyInput {
            pressKey(Key.Enter)
        }
        composeRule.waitForIdle()
        assertEquals(1, submitCount)
        composeRule.onNodeWithTag("kb_submit_status").assertIsDisplayed()
        composeRule.onNodeWithText("Policy saved").assertIsDisplayed()
        assertWithinWidth("kb_submit_status", 320f)
    }

    @Test
    fun submitButton_repeatedIdenticalSyncErrorsNeverDeadlockRetry() {
        var visible by mutableStateOf(true)
        var attempts by mutableIntStateOf(0)
        var saved: String? = null

        composeRule.setContent {
            VetoTheme {
                DrawerHost(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                    Box(modifier = Modifier.testTag("sync_retry_host"))
                    EditDisplayNameSheet(
                        visible = visible,
                        currentName = "Veto Owner",
                        onSaveName = { raw ->
                            attempts++
                            val trimmed = raw.trim()
                            if (trimmed.isEmpty()) {
                                Result.failure(IllegalArgumentException("Please enter a display name"))
                            } else {
                                saved = trimmed
                                Result.success(trimmed)
                            }
                        },
                        onDismiss = { visible = false },
                    )
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithTag("edit_name_input").fetchSemanticsNodes().isNotEmpty()
        }

        // Clear to blank and click Save TWICE (producing identical sync Error -> Error)
        composeRule.onNodeWithTag("edit_name_input").performTextClearance()
        composeRule.onNodeWithTag("confirm_edit_name_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Please enter a display name").assertIsDisplayed()
        assertEquals(1, attempts)

        composeRule.onNodeWithTag("confirm_edit_name_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Second click on identical sync error must NOT deadlock", 2, attempts)

        // Third click still works without deadlock, then valid input succeeds
        composeRule.onNodeWithTag("confirm_edit_name_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Third click must remain responsive", 3, attempts)

        composeRule.onNodeWithTag("edit_name_input").performTextInput("Elena")
        composeRule.onNodeWithTag("confirm_edit_name_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithTag("edit_name_sheet_title").fetchSemanticsNodes().isEmpty()
        }
        assertEquals("Elena", saved)
    }

    @Test
    fun morphingButton_morphsTo48dpGreenCircleWithCheckmarkOver600msAndGuardsDoubleClick() {
        var clickCount by mutableIntStateOf(0)

        composeRule.setContent {
            VetoTheme {
                Box(modifier = Modifier.size(width = 320.dp, height = 100.dp).padding(16.dp)) {
                    VetoMorphingActionButton(
                        label = "Run x402 Simulation",
                        onClick = { clickCount++ },
                        resetAfterMs = 5_000L,
                        testTagName = "test_morph_btn",
                    )
                }
            }
        }

        val initialWidth = composeRule.onNodeWithTag("test_morph_btn").getUnclippedBoundsInRoot().width
        assertTrue("Initial morph button should be full width (~288dp), got $initialWidth", initialWidth > 220.dp)

        // Rapid double click triggers only once
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("test_morph_btn").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("test_morph_btn").performClick()
        composeRule.mainClock.advanceTimeBy(700L)

        assertEquals("Morphing button must guard against double click", 1, clickCount)
        composeRule.onNodeWithTag("test_morph_btn_check", useUnmergedTree = true).assertIsDisplayed()
        val morphedWidth = composeRule.onNodeWithTag("test_morph_btn").getUnclippedBoundsInRoot().width
        assertTrue("Morphed button must contract to ~48dp circle, got $morphedWidth", morphedWidth <= 54.dp)
        composeRule.mainClock.autoAdvance = true
    }

    @Test
    fun dailyRunwayConcentricGauge_displaysThreeRingsScoreAndLegendUnclippedAt320dp() {
        val metrics = DailyRunwayMetrics(
            budgetRemainingFraction = 0.72f,
            vaultLiquidityFraction = 0.86f,
            safetyScoreFraction = 0.94f,
        )
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1.5f)) {
                VetoTheme {
                    Box(modifier = Modifier.size(width = 320.dp, height = 200.dp).padding(16.dp)) {
                        DailyRunwayConcentricGauge(metrics = metrics)
                    }
                }
            }
        }

        composeRule.onNodeWithTag("daily_runway_concentric_gauge").assertIsDisplayed()
        assertWithinWidth("daily_runway_concentric_gauge", 320f)
        composeRule.onNodeWithTag("daily_runway_avg_score", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Budget Left").assertIsDisplayed()
        composeRule.onNodeWithText("Vault Reserve").assertIsDisplayed()
        composeRule.onNodeWithText("Safety Score").assertIsDisplayed()
    }

    @Test
    fun activityCalendarDotGrid_selectsPastDateAndUpdatesSummaryWithoutHover() {
        val days = VetoUiState.defaultSpendHistory()
        val pastDay = days[10]

        composeRule.setContent {
            VetoTheme {
                Box(modifier = Modifier.size(width = 340.dp, height = 380.dp).padding(16.dp)) {
                    ActivityCalendarDotGridCard(
                        days = days,
                        testTagPrefix = "test_cal",
                    )
                }
            }
        }

        // Today summary visible immediately without hover
        composeRule.onNodeWithTag("test_cal_selected_summary").assertIsDisplayed()
        composeRule.onNodeWithText("Today · ${days.last().monthShort} ${days.last().dayOfMonth}").assertIsDisplayed()

        // Tap a past dot -> summary updates to that date's spend & calls
        composeRule.onNodeWithTag("test_cal_day_${pastDay.dayKey}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("${pastDay.weekdayShort}, ${pastDay.monthShort} ${pastDay.dayOfMonth}").assertIsDisplayed()
        composeRule.onNodeWithText("${pastDay.spent.format()} USDC").assertIsDisplayed()
    }

    @Test
    fun approvalMultiStepProgress_showsAfterDemoApproveAndAdvancesToSettled() {
        val vm = VetoViewModel(
            enableAutoFeed = false,
            preferences = InMemoryVetoPreferences(onboardingCompleted = true, demoMode = true),
        )

        composeRule.setContent {
            Box(modifier = Modifier.size(width = 360.dp, height = 740.dp)) {
                VetoApp(viewModel = vm)
            }
        }

        composeRule.onNodeWithTag("alert_approve_button").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithTag("approval_multistep_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("approval_multistep_card").performScrollTo().assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 4_000L) {
            composeRule.onAllNodesWithText("Payment Settled").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("approval_multistep_dismiss").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithTag("approval_multistep_card").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun rulesGuardrailSlider_dragsAcrossPosturesFromBalancedToHighFlowAndFrozen() {
        var tier by mutableStateOf(GuardrailTier.BALANCED)
        var frozen by mutableStateOf(false)

        composeRule.setContent {
            VetoTheme {
                DrawerHost(modifier = Modifier.size(width = 360.dp, height = 740.dp)) {
                    RulesScreen(
                        uiState = VetoUiState(
                            selectedGuardrailTier = tier,
                            biometricGateEnabled = false,
                            pulse = VetoUiState.defaultPulseState().copy(frozen = frozen),
                        ),
                        onSelectTier = {
                            frozen = false
                            tier = it
                        },
                        onAdvanceTier = { tier = tier.next() },
                        onUpdateRules = {},
                        onToggleWhitelistEnforced = {},
                        onAddDomain = {},
                        onRemoveDomain = {},
                        onToggleBiometric = {},
                        onToggleLiveStream = {},
                        onTripKillSwitch = { frozen = true },
                        onUnfreezeVault = { frozen = false },
                        onTriggerDemoAlert = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("2/4").assertIsDisplayed()

        // Drag horizontal posture slider right -> High Flow (4/4)
        composeRule.onNodeWithTag("rules_posture_slider").performScrollTo().performTouchInput {
            swipeRight(startX = centerX, endX = right - 4f, durationMillis = 250L)
        }
        composeRule.waitForIdle()
        assertEquals(GuardrailTier.HIGH_FLOW, tier)
        composeRule.onNodeWithText("4/4").assertIsDisplayed()

        // Drag slider all the way left -> Frozen (0/4)
        composeRule.onNodeWithTag("rules_posture_slider").performTouchInput {
            swipeLeft(startX = right - 4f, endX = left + 4f, durationMillis = 250L)
        }
        composeRule.waitForIdle()
        assertTrue("Dragging slider to left stop must freeze vault", frozen)
        composeRule.onNodeWithText("0/4").assertIsDisplayed()

        // Drag slider OUT of Frozen -> High Flow (tests fresh closure capture after state transitions!)
        composeRule.onNodeWithTag("rules_posture_slider").performTouchInput {
            swipeRight(startX = left + 4f, endX = right - 4f, durationMillis = 250L)
        }
        composeRule.waitForIdle()
        assertTrue("Dragging slider out of Frozen must unfreeze vault", !frozen)
        assertEquals(GuardrailTier.HIGH_FLOW, tier)
        composeRule.onNodeWithText("4/4").assertIsDisplayed()

        // Drag slider BACK to Balanced (stop 2, center) — regression for stale initial-tier closure bug!
        composeRule.onNodeWithTag("rules_posture_slider").performTouchInput {
            swipeLeft(startX = right - 4f, endX = centerX, durationMillis = 250L)
        }
        composeRule.waitForIdle()
        assertEquals("Dragging slider back to center must restore Balanced", GuardrailTier.BALANCED, tier)
        composeRule.onNodeWithText("2/4").assertIsDisplayed()

        // Keyboard DirectionRight advances Balanced -> Autonomous
        composeRule.onNodeWithTag("rules_posture_slider").requestFocus()
        composeRule.onNodeWithTag("rules_posture_slider").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        assertEquals(GuardrailTier.AUTONOMOUS, tier)
        composeRule.onNodeWithText("3/4").assertIsDisplayed()
    }

    @Test
    fun radialGuardGauge_directArcDragInsideVerticalScrollAndCustomRulesSyncWorkCleanly() {
        val vm = VetoViewModel(
            enableAutoFeed = false,
            preferences = InMemoryVetoPreferences(onboardingCompleted = true, demoMode = true),
        )
        vm.toggleBiometricGate() // disable biometric sheet for direct drag verification

        composeRule.setContent {
            VetoTheme {
                DrawerHost(modifier = Modifier.size(width = 360.dp, height = 740.dp)) {
                    VetoApp(viewModel = vm, startTab = com.example.veto.model.VetoTab.RULES)
                }
            }
        }

        composeRule.onNodeWithText("2/4").assertIsDisplayed()

        // Direct circular touch drag along the radial arc from top (Balanced) to bottom-right (High Flow)
        composeRule.onNodeWithTag("radial_guard_canvas").performTouchInput {
            val start = Offset(centerX, top + height * 0.12f)
            val end = Offset(right - width * 0.16f, bottom - height * 0.18f)
            swipe(start = start, end = end, durationMillis = 260L)
        }
        composeRule.waitForIdle()
        assertEquals("Direct radial arc drag must switch to High Flow", GuardrailTier.HIGH_FLOW, vm.uiState.value.selectedGuardrailTier)
        composeRule.onNodeWithText("4/4").assertIsDisplayed()

        // Direct circular touch drag along the arc to bottom-left (Frozen)
        composeRule.onNodeWithTag("radial_guard_canvas").performTouchInput {
            val start = Offset(centerX, top + height * 0.12f)
            val end = Offset(left + width * 0.16f, bottom - height * 0.18f)
            swipe(start = start, end = end, durationMillis = 260L)
        }
        composeRule.waitForIdle()
        assertTrue("Direct radial arc drag to bottom-left must freeze vault", vm.uiState.value.pulse.frozen)
        composeRule.onNodeWithText("0/4").assertIsDisplayed()

        // Direct radial arc drag out of Frozen to top (Balanced)
        composeRule.onNodeWithTag("radial_guard_canvas").performTouchInput {
            val start = Offset(left + width * 0.16f, bottom - height * 0.18f)
            val end = Offset(centerX, top + height * 0.12f)
            swipe(start = start, end = end, durationMillis = 260L)
        }
        composeRule.waitForIdle()
        assertTrue("Direct radial arc drag out of Frozen must unfreeze", !vm.uiState.value.pulse.frozen)
        assertEquals(GuardrailTier.BALANCED, vm.uiState.value.selectedGuardrailTier)

        // Customize Daily Budget (+1 -> $6.00) and verify bottom morph button preserves custom rules instead of resetting!
        composeRule.onNodeWithTag("daily_budget_inc").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(com.example.veto.web3.Usdc.fromDollars("6.00"), vm.uiState.value.rules.dailyBudget)
        composeRule.onNodeWithText("Apply Custom Rules").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("rules_sync_morph_button").performClick()
        composeRule.waitForIdle()
        assertEquals(
            "Morphing Apply CTA must sync active custom rules without resetting to preset",
            com.example.veto.web3.Usdc.fromDollars("6.00"),
            vm.uiState.value.rules.dailyBudget,
        )
    }

    @Test
    fun activityCalendarDotGrid_narrow320dpPartialWeekAndArrowKeysWorkUnclipped() {
        val partialDays = VetoUiState.defaultSpendHistory().takeLast(10)
        val lastDay = partialDays.last()
        val prevDay = partialDays[partialDays.lastIndex - 1]

        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1.5f)) {
                VetoTheme {
                    Box(modifier = Modifier.size(width = 320.dp, height = 420.dp).padding(16.dp)) {
                        ActivityCalendarDotGridCard(
                            days = partialDays,
                            testTagPrefix = "narrow_cal",
                        )
                    }
                }
            }
        }

        assertWithinWidth("narrow_cal_card", 320f)
        assertWithinWidth("narrow_cal_selected_summary", 320f)

        // Arrow-left keyboard navigation selects previous day
        composeRule.onNodeWithTag("narrow_cal_day_${lastDay.dayKey}").requestFocus()
        composeRule.onNodeWithTag("narrow_cal_day_${lastDay.dayKey}").performKeyInput {
            pressKey(Key.DirectionLeft)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("${prevDay.weekdayShort}, ${prevDay.monthShort} ${prevDay.dayOfMonth}").assertIsDisplayed()
    }

    @Test
    fun profileScreen_hidesAdminJargonByDefaultAndUpdatesDisplayName() {
        val prefs = InMemoryVetoPreferences(onboardingCompleted = true, demoMode = true)
        val vm = VetoViewModel(enableAutoFeed = false, preferences = prefs)

        composeRule.setContent {
            VetoTheme {
                DrawerHost(modifier = Modifier.size(width = 360.dp, height = 720.dp)) {
                    VetoApp(viewModel = vm)
                }
            }
        }

        composeRule.onNodeWithTag("bottom_nav_profile").performClick()
        composeRule.waitForIdle()

        // Admin/developer jargon MUST NOT be shown to everyday users by default
        assertTrue(composeRule.onAllNodesWithText("Circle W3S & Backend").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Owner MPC").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Guardian Key").fetchSemanticsNodes().isEmpty())

        // Edit display name and verify it updates both Profile and Pulse greeting
        composeRule.onNodeWithTag("profile_edit_name_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithTag("edit_name_input").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("edit_name_input").performTextClearance()
        composeRule.onNodeWithTag("edit_name_input").performTextInput("Timur")
        composeRule.onNodeWithTag("confirm_edit_name_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Timur").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals("Timur", vm.uiState.value.displayName)
        assertEquals("Timur", prefs.displayName)

        composeRule.onNodeWithTag("bottom_nav_pulse").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pulse_greeting_subtitle").assertTextContains("Timur", substring = true)
    }

    @Test
    fun androidVetoPreferences_persistsDisplayNameWithoutDisturbingExistingKeys() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = AndroidVetoPreferences(ctx)
        val origName = prefs.displayName
        val origOwner = prefs.ownerAddress
        val origDevice = prefs.deviceId
        try {
            prefs.displayName = "  Elena Vance  "
            assertEquals("Elena Vance", AndroidVetoPreferences(ctx).displayName)
            assertEquals(origOwner, AndroidVetoPreferences(ctx).ownerAddress)
            assertEquals(origDevice, AndroidVetoPreferences(ctx).deviceId)
        } finally {
            prefs.displayName = origName
        }
    }
}
