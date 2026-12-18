package com.example.veto

import android.content.Context
import androidx.core.content.edit
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.veto.state.AndroidVetoPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VetoAppUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @After
    fun restoreLiveModePreference() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        ctx.getSharedPreferences(AndroidVetoPreferences.PREFS_NAME, Context.MODE_PRIVATE).edit {
            remove("demo_mode")
        }
    }

    private fun dismissOnboardingIfShown() {
        composeRule.waitForIdle()
        if (composeRule.onAllNodesWithTag("onboarding_screen").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("onboarding_skip_button").performClick()
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                composeRule.onAllNodesWithTag("pulse_screen_title").fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    private fun ensureOfflineSimulationForLocalFlowTests() {
        dismissOnboardingIfShown()
        composeRule.onNodeWithTag("bottom_nav_profile").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithTag("profile_mode_badge").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithText("Protected").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("profile_advanced_toggle").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                composeRule.onAllNodesWithTag("profile_toggle_demo_mode").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("profile_toggle_demo_mode").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                composeRule.onAllNodesWithText("Demo Mode").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("profile_advanced_toggle").performScrollTo().performClick()
            composeRule.onNodeWithTag("profile_screen_title").performScrollTo()
        }
        composeRule.onNodeWithTag("bottom_nav_pulse").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithTag("pulse_screen_title").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun onboardingAndLiveCircleControls_renderCleanlyAndCompleteFlow() {
        // If onboarding already dismissed in a prior test, replay it from Profile to test all 3 pages deterministically
        composeRule.waitForIdle()
        if (composeRule.onAllNodesWithTag("onboarding_screen").fetchSemanticsNodes().isEmpty()) {
            composeRule.onNodeWithTag("bottom_nav_profile").performClick()
            composeRule.onNodeWithTag("profile_replay_onboarding_button").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                composeRule.onAllNodesWithTag("onboarding_screen").fetchSemanticsNodes().isNotEmpty()
            }
        }

        // Page 1 -> Page 2 -> Page 3 -> Enter Veto
        composeRule.onNodeWithText("Guard every AI agent payment.").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_primary_cta").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Autonomous within your rules.").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("onboarding_primary_cta").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Your phone holds the veto key.").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("onboarding_primary_cta").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithTag("pulse_screen_title").fetchSemanticsNodes().isNotEmpty()
        }

        // Verify consumer Wallet Protection controls are visible and developer backend card is hidden by default
        composeRule.onNodeWithTag("bottom_nav_profile").performClick()
        composeRule.onNodeWithTag("profile_protection_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("profile_setup_circle_wallet").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("profile_test_biometric").performScrollTo().assertIsDisplayed()
        assertTrue(
            "Developer backend diagnostics must be hidden by default for everyday users",
            composeRule.onAllNodesWithTag("profile_circle_backend_card").fetchSemanticsNodes().isEmpty(),
        )
        composeRule.onNodeWithTag("profile_advanced_toggle").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithTag("profile_circle_backend_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("profile_circle_backend_card").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun allFiveTabs_bottomNavigationIsActiveAcrossEveryScreen() {
        ensureOfflineSimulationForLocalFlowTests()
        // 1. Starts on Pulse with Pulse tab active
        composeRule.onNodeWithTag("pulse_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_pulse").assertIsSelected()
        composeRule.onNodeWithTag("bottom_nav_agents").assertIsNotSelected()

        // 2. Navigate to Agents — bottom bar remains visible and Agents becomes selected
        composeRule.onNodeWithTag("bottom_nav_agents").performClick()
        composeRule.onNodeWithTag("agents_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_agents").assertIsSelected()
        composeRule.onNodeWithTag("bottom_nav_pulse").assertIsNotSelected()
        composeRule.onNodeWithText("Scraper-01").assertIsDisplayed()

        // 3. Navigate to Rules — bottom bar remains visible and Rules becomes selected
        composeRule.onNodeWithTag("bottom_nav_rules").performClick()
        composeRule.onNodeWithTag("rules_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_rules").assertIsSelected()
        composeRule.onNodeWithText("2/4").assertIsDisplayed()

        // 4. Navigate to Vault — bottom bar remains visible and Vault becomes selected
        composeRule.onNodeWithTag("bottom_nav_vault").performClick()
        composeRule.onNodeWithTag("vault_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_vault").assertIsSelected()
        composeRule.onNodeWithText("Owner QR").assertIsDisplayed()

        // 5. Navigate to Profile — bottom bar remains visible and Profile becomes selected
        composeRule.onNodeWithTag("bottom_nav_profile").performClick()
        composeRule.onNodeWithTag("profile_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_profile").assertIsSelected()
        composeRule.onNodeWithText("Veto Owner").assertIsDisplayed()

        // 6. Navigate back to Pulse seamlessly
        composeRule.onNodeWithTag("bottom_nav_pulse").performClick()
        composeRule.onNodeWithTag("pulse_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_pulse").assertIsSelected()
    }

    @Test
    fun pulseKillSwitchAlertAndAgentDeployment_workEndToEnd() {
        ensureOfflineSimulationForLocalFlowTests()
        // 1. Approve seeded Guardrail Alert on Pulse
        composeRule.onNodeWithTag("alert_approve_button").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Guardrail Alert").fetchSemanticsNodes().isEmpty()
        }

        // 2. Trip Kill Switch and Unfreeze (biometric gate enabled by default)
        composeRule.onNodeWithTag("pulse_kill_switch_bar").performScrollTo().performClick()
        composeRule.onNodeWithText("Vault Frozen · Tap to Unfreeze").assertIsDisplayed()
        composeRule.onNodeWithTag("pulse_kill_switch_bar").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Vault Unfreeze").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("confirm_biometric_unfreeze_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Slide to Freeze All Agents").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Slide to Freeze All Agents").assertIsDisplayed()
        composeRule.onNodeWithTag("pulse_screen_title").performScrollTo().assertIsDisplayed()

        // 3. Switch to Agents and deploy a new agent
        composeRule.onNodeWithTag("bottom_nav_agents").performClick()
        composeRule.onNodeWithTag("agents_add_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Deploy AI Agent").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("confirm_create_agent_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Research-03").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Research-03").assertIsDisplayed()
    }

    @Test
    fun rulesGaugeWhitelistVaultFaucetAndSandbox_workEndToEnd() {
        ensureOfflineSimulationForLocalFlowTests()
        // 1. Rules: select Autonomous tier on radial gauge & add domain in Whitelist tab
        composeRule.onNodeWithTag("bottom_nav_rules").performClick()
        composeRule.onNodeWithTag("tier_label_autonomous").performClick()
        composeRule.onNodeWithText("3/4").assertIsDisplayed()

        composeRule.onNodeWithTag("segment_tab_whitelist").performClick()
        composeRule.onNodeWithTag("whitelist_add_button").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Whitelist x402 Host").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("confirm_add_domain_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("api.exa.ai").fetchSemanticsNodes().isNotEmpty()
        }

        // 2. Vault: drip +10 Test USDC and run Sandbox evaluation
        composeRule.onNodeWithTag("bottom_nav_vault").performClick()
        composeRule.onNodeWithTag("vault_faucet_card").performScrollTo().performClick()

        composeRule.onNodeWithTag("segment_tab_sandbox").performScrollTo().performClick()
        composeRule.onNodeWithTag("sandbox_run_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("sandbox_verdict_card").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun biometricGateVaultTransferAgentDetailAndFrozenGauge_workEndToEnd() {
        ensureOfflineSimulationForLocalFlowTests()
        // 1. Vault: open Sandbox, select $2.50 (above $1.00 per-tx cap -> biometric alert) and run
        composeRule.onNodeWithTag("bottom_nav_vault").performClick()
        composeRule.onNodeWithTag("segment_tab_sandbox").performScrollTo().performClick()
        composeRule.onNodeWithText("$2.50").performScrollTo().performClick()
        composeRule.onNodeWithTag("sandbox_run_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("sandbox_verdict_card").performScrollTo().assertIsDisplayed()

        // 2. Switch to Pulse and swipe-approve the new biometric alert -> opens BiometricApprovalSheet
        composeRule.onNodeWithTag("bottom_nav_pulse").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Alert").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Approve $2.50").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Owner Approval").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("confirm_biometric_approve_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Alert").fetchSemanticsNodes().isEmpty()
        }

        // 3. Trip Kill Switch via real horizontal swipe -> Rules radial gauge shows 0/4 Frozen
        composeRule.onNodeWithTag("pulse_kill_switch_bar").performScrollTo().performTouchInput {
            swipeRight(startX = left + 24f, endX = right - 12f, durationMillis = 300L)
        }
        composeRule.onNodeWithText("Vault Frozen · Tap to Unfreeze").assertIsDisplayed()

        composeRule.onNodeWithTag("bottom_nav_rules").performClick()
        composeRule.onNodeWithText("0/4").assertIsDisplayed()

        // 4. Vault Withdraw while frozen MUST remain open and operational
        composeRule.onNodeWithTag("bottom_nav_vault").performClick()
        composeRule.onNodeWithTag("segment_tab_vault").performScrollTo().performClick()
        composeRule.onNodeWithTag("vault_withdraw_card").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Withdraw USDC").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("confirm_vault_transfer_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Withdraw USDC").fetchSemanticsNodes().isEmpty()
        }

        // 5. Agents: inspect AgentDetailSheet and close cleanly
        composeRule.onNodeWithTag("bottom_nav_agents").performClick()
        composeRule.onNodeWithTag("agent_card_Scraper-01").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Top x402 APIs Paid").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Done").performScrollTo().performClick()
    }

    @Test
    fun biometricUnfreezeGate_enforcedOnPulseAndRulesAndDirectWhenDisabled() {
        ensureOfflineSimulationForLocalFlowTests()
        // 1. PulseScreen KillSwitchBentoCard enforces biometric unfreeze when biometricGateEnabled = true
        composeRule.onNodeWithTag("pulse_kill_bento_card").performScrollTo().performClick()
        composeRule.onNodeWithText("Unfreeze").assertIsDisplayed()

        composeRule.onNodeWithTag("pulse_kill_bento_card").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Vault Unfreeze").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        // Canceling confirmation must keep vault frozen
        composeRule.onNodeWithTag("cancel_biometric_unfreeze_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Vault Unfreeze").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText("Unfreeze").assertIsDisplayed()

        // Confirming biometric sheet unfreezes the vault
        composeRule.onNodeWithTag("pulse_kill_bento_card").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Vault Unfreeze").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("confirm_biometric_unfreeze_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Freeze All").fetchSemanticsNodes().isNotEmpty()
        }

        // 2. RulesScreen enforces biometric unfreeze on BOTH quick-freeze button AND radial gauge Frozen label
        composeRule.onNodeWithTag("bottom_nav_rules").performClick()
        composeRule.onNodeWithTag("rules_quick_freeze").performScrollTo().performClick()
        composeRule.onNodeWithText("0/4").assertIsDisplayed()

        composeRule.onNodeWithTag("rules_quick_freeze").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Vault Unfreeze").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("confirm_biometric_unfreeze_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("2/4").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("tier_label_frozen").performScrollTo().performClick()
        composeRule.onNodeWithText("0/4").assertIsDisplayed()
        composeRule.onNodeWithTag("tier_label_frozen").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Vault Unfreeze").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("confirm_biometric_unfreeze_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("2/4").fetchSemanticsNodes().isNotEmpty()
        }

        // 3. Toggle Biometric Gate OFF -> unfreeze happens directly on Rules and Pulse without confirmation sheet
        composeRule.onNodeWithTag("rules_quick_biometric").performScrollTo().performClick()
        composeRule.onNodeWithTag("rules_quick_freeze").performClick()
        composeRule.onNodeWithText("0/4").assertIsDisplayed()
        composeRule.onNodeWithTag("rules_quick_freeze").performClick()
        composeRule.onNodeWithText("2/4").assertIsDisplayed()
        composeRule.waitForIdle()
        org.junit.Assert.assertTrue(
            "Biometric sheet must not open when biometricGateEnabled is off",
            composeRule.onAllNodesWithText("Biometric Vault Unfreeze").fetchSemanticsNodes().isEmpty(),
        )

        composeRule.onNodeWithTag("bottom_nav_pulse").performClick()
        composeRule.onNodeWithTag("pulse_kill_switch_bar").performScrollTo().performClick()
        composeRule.onNodeWithText("Vault Frozen · Tap to Unfreeze").assertIsDisplayed()
        composeRule.onNodeWithTag("pulse_kill_switch_bar").performClick()
        composeRule.onNodeWithText("Slide to Freeze All Agents").assertIsDisplayed()
        composeRule.waitForIdle()
        org.junit.Assert.assertTrue(
            "Biometric sheet must not open on Pulse when biometricGateEnabled is off",
            composeRule.onAllNodesWithText("Biometric Vault Unfreeze").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun pulseFilterChip_scopesQuickActionsAlertAndBurstToSelectedAgent() {
        ensureOfflineSimulationForLocalFlowTests()
        // 1. Select Trader-02 filter chip on Pulse (hides Scraper-01 seeded alert)
        composeRule.onNodeWithTag("pulse_filter_Trader-02").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Guardrail Alert").fetchSemanticsNodes().isEmpty()
        }

        // 2. Open '+' Quick Actions sheet -> labels scoped to Trader-02
        composeRule.onNodeWithTag("pulse_add_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Raise Alert for Trader-02 ($0.85)").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Simulate 24× burst for Trader-02").assertIsDisplayed()

        // 3. Trigger Demo Alert -> creates a Trader-02 alert visible under the Trader-02 filter
        composeRule.onNodeWithTag("quick_sheet_trigger_alert").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Guardrail Alert").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Guardrail Alert").performScrollTo().assertIsDisplayed()

        // 4. Open '+' again and run Simulate Burst scoped to Trader-02
        composeRule.onNodeWithTag("pulse_add_button").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Simulate 24× burst for Trader-02").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("quick_sheet_burst").performClick()

        // Burst of 24 rapid calls exceeds Trader-02's 20/min velocity limit -> auto-pauses Trader-02 while Scraper-01 stays Live
        composeRule.onNodeWithTag("bottom_nav_agents").performClick()
        composeRule.waitUntil(timeoutMillis = 6_000L) {
            composeRule.onAllNodesWithText("Limit Hit").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("agent_card_Trader-02", useUnmergedTree = true)
            .performScrollTo()
            .assert(androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText("Limit Hit")))
        composeRule.onNodeWithTag("agent_card_Scraper-01", useUnmergedTree = true)
            .performScrollTo()
            .assert(androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText("Live")))
    }

    @Test
    fun biometricUnfreezeSheet_dismissesOnBackPressAndPulseQuickDeployAdvancesPresets() {
        ensureOfflineSimulationForLocalFlowTests()
        // 1. Freeze vault and open BiometricUnfreezeSheet
        composeRule.onNodeWithTag("pulse_kill_bento_card").performScrollTo().performClick()
        composeRule.onNodeWithText("Unfreeze").assertIsDisplayed()
        composeRule.onNodeWithTag("pulse_kill_bento_card").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Vault Unfreeze").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        // 2. System Back (Espresso.pressBack) MUST dismiss modal sheet while keeping vault frozen and app open
        Espresso.pressBack()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Vault Unfreeze").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText("Unfreeze").assertIsDisplayed()

        // 3. Unfreeze cleanly via confirmation
        composeRule.onNodeWithTag("pulse_kill_bento_card").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Vault Unfreeze").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("confirm_biometric_unfreeze_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Freeze All").fetchSemanticsNodes().isNotEmpty()
        }

        // 4. Pulse '+' -> Deploy new AI agent wallet twice: presets advance cleanly (Research-03 -> ArbBot-04) without crash
        composeRule.onNodeWithTag("pulse_add_button").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Deploy new AI agent wallet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("quick_sheet_deploy_agent").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Deploy Research-03").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("confirm_create_agent_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Deploy AI Agent").fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNodeWithTag("pulse_add_button").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Deploy new AI agent wallet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("quick_sheet_deploy_agent").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Deploy ArbBot-04").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("confirm_create_agent_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Deploy AI Agent").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun androidVetoPreferences_persistsAndClearsFieldsViaKtxEdit() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = AndroidVetoPreferences(ctx)

        val origOnboarded = prefs.onboardingCompleted
        val origUrl = prefs.backendBaseUrl
        val origDevice = prefs.deviceId
        val origToken = prefs.sessionToken
        val origOwner = prefs.ownerAddress
        val origDemo = prefs.demoMode
        try {
            prefs.onboardingCompleted = true
            prefs.backendBaseUrl = "  http://localhost:3001  "
            prefs.deviceId = "  veto-ktx-test-device  "
            prefs.sessionToken = "tok-ktx-123"
            prefs.ownerAddress = "0x1111111111111111111111111111111111111111"
            prefs.demoMode = true

            val reloaded = AndroidVetoPreferences(ctx)
            assertTrue(reloaded.onboardingCompleted)
            assertEquals("http://localhost:3001", reloaded.backendBaseUrl)
            assertEquals("veto-ktx-test-device", reloaded.deviceId)
            assertEquals("tok-ktx-123", reloaded.sessionToken)
            assertEquals("0x1111111111111111111111111111111111111111", reloaded.ownerAddress)
            assertTrue(reloaded.demoMode)

            reloaded.sessionToken = null
            reloaded.ownerAddress = null
            reloaded.demoMode = false
            assertNull(AndroidVetoPreferences(ctx).sessionToken)
            assertNull(AndroidVetoPreferences(ctx).ownerAddress)
            assertFalse(AndroidVetoPreferences(ctx).demoMode)
        } finally {
            prefs.onboardingCompleted = origOnboarded
            prefs.backendBaseUrl = origUrl
            prefs.deviceId = origDevice
            prefs.sessionToken = origToken
            prefs.ownerAddress = origOwner
            prefs.demoMode = origDemo
        }
    }
}
