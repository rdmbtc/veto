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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.composeunstyled.DrawerHost
import com.example.veto.model.BackendConnectionState
import com.example.veto.model.CircleChallengeOutcome
import com.example.veto.model.PendingCircleChallenge
import com.example.veto.model.RpcSyncInfo
import com.example.veto.model.RulesSubTab
import com.example.veto.model.VetoTab
import com.example.veto.security.BiometricCapability
import com.example.veto.state.VetoUiState
import com.example.veto.state.VetoViewModel
import com.example.veto.ui.VetoApp
import com.example.veto.ui.components.BiometricUnfreezeSheet
import com.example.veto.ui.components.CircleChallengeModal
import com.example.veto.ui.components.CreateAgentSheet
import com.example.veto.ui.components.KillSwitchSlideBar
import com.example.veto.ui.components.SwipeToApprovePill
import com.example.veto.ui.components.VetoFloatingBottomBar
import com.example.veto.ui.components.VetoSegmentedControl
import com.example.veto.ui.screens.OnboardingScreen
import com.example.veto.ui.screens.ProfileScreen
import com.example.veto.ui.screens.RulesScreen
import com.example.veto.ui.theme.VetoTheme
import com.example.veto.web3.ArcConfig
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VetoResponsiveUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun assertWithinContainerWidth(tag: String, containerWidthDp: Float) {
        val bounds = composeRule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("Node '$tag' clipped left: ${bounds.left}", bounds.left >= (-1f).dp)
        assertTrue("Node '$tag' overflowed right ($containerWidthDp): ${bounds.right}", bounds.right <= (containerWidthDp + 1f).dp)
    }

    @Test
    fun floatingBottomBar_narrow320dpAnd150FontScale_allFiveTabsUnclippedInEveryActiveState() {
        var activeTab by mutableStateOf(VetoTab.PULSE)
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1.5f)) {
                VetoTheme {
                    Box(modifier = Modifier.size(width = 320.dp, height = 100.dp).padding(horizontal = 20.dp, vertical = 10.dp)) {
                        VetoFloatingBottomBar(
                            selectedTab = activeTab,
                            onSelectTab = { activeTab = it },
                            alertCount = 1,
                        )
                    }
                }
            }
        }

        VetoTab.entries.forEach { tab ->
            composeRule.runOnUiThread { activeTab = tab }
            composeRule.waitForIdle()
            VetoTab.entries.forEach { target ->
                assertWithinContainerWidth("bottom_nav_${target.route}", 320f)
            }
        }
    }

    @Test
    fun allFiveScreens_narrow320dpAnd150FontScale_renderCleanlyWithActiveBottomBar() {
        val vm = VetoViewModel(enableAutoFeed = false)
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1.5f)) {
                Box(modifier = Modifier.size(width = 320.dp, height = 640.dp)) {
                    VetoApp(viewModel = vm)
                }
            }
        }

        VetoTab.entries.forEach { tab ->
            composeRule.onNodeWithTag("bottom_nav_${tab.route}").performClick()
            composeRule.waitForIdle()
            assertWithinContainerWidth("veto_bottom_nav_bar", 320f)
            assertWithinContainerWidth("bottom_nav_${tab.route}", 320f)
        }
    }

    @Test
    fun radialGuardGauge_narrow320dpAndRtl_keepsLabelsClockwiseAndUnclipped() {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                VetoTheme {
                    DrawerHost(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                        RulesScreen(
                            uiState = VetoUiState(),
                            onSelectTier = {},
                            onAdvanceTier = {},
                            onUpdateRules = {},
                            onToggleWhitelistEnforced = {},
                            onAddDomain = {},
                            onRemoveDomain = {},
                            onToggleBiometric = {},
                            onToggleLiveStream = {},
                            onTripKillSwitch = {},
                            onUnfreezeVault = {},
                            onTriggerDemoAlert = {},
                        )
                    }
                }
            }
        }

        listOf(
            "tier_label_frozen",
            "tier_label_strict",
            "tier_label_balanced",
            "tier_label_autonomous",
            "tier_label_high_flow",
        ).forEach { assertWithinContainerWidth(it, 360f) }

        val strict = composeRule.onNodeWithTag("tier_label_strict", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val balanced = composeRule.onNodeWithTag("tier_label_balanced", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val autonomous = composeRule.onNodeWithTag("tier_label_autonomous", useUnmergedTree = true).getUnclippedBoundsInRoot()

        assertTrue("Strict should remain left of Balanced in RTL", strict.left < balanced.left)
        assertTrue("Balanced should remain left of Autonomous in RTL", balanced.right < autonomous.right)
    }

    @Test
    fun segmentedControl_highFontScale200_indicatorMatchesRowHeight() {
        var selected by mutableStateOf(RulesSubTab.LIMITS)
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2.0f)) {
                VetoTheme {
                    Box(modifier = Modifier.size(width = 320.dp, height = 140.dp).padding(16.dp)) {
                        VetoSegmentedControl(
                            items = RulesSubTab.entries,
                            selectedItem = selected,
                            labelProvider = { it.label },
                            onSelectItem = { selected = it },
                        )
                    }
                }
            }
        }

        val indicator = composeRule.onNodeWithTag("segment_indicator", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val row = composeRule.onNodeWithTag("segment_row", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(
            "Indicator height (${indicator.height}) should match row height (${row.height})",
            abs(indicator.height.value - row.height.value) <= 1.5f,
        )
    }

    @Test
    fun createAgentSheet_ignoresDuplicateTapDuringExitAnimation() {
        var visible by mutableStateOf(true)
        var createCount by mutableIntStateOf(0)

        composeRule.setContent {
            VetoTheme {
                DrawerHost(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                    Box(modifier = Modifier.testTag("sheet_root"))
                    CreateAgentSheet(
                        visible = visible,
                        onDismiss = { visible = false },
                        onCreateAgent = { _, _, _ -> createCount++ },
                    )
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Deploy AI Agent").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("confirm_create_agent_button").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("confirm_create_agent_button").performClick()
        composeRule.mainClock.advanceTimeByFrame()

        assertEquals("Duplicate tap during exit animation must not deploy twice", 1, createCount)

        composeRule.mainClock.autoAdvance = true
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Deploy AI Agent").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun killSwitchAndSwipeToApprove_respondToRealHorizontalSwipeGestures() {
        var frozen by mutableStateOf(false)
        var approvedCount by mutableIntStateOf(0)

        composeRule.setContent {
            VetoTheme {
                Box(modifier = Modifier.size(width = 360.dp, height = 220.dp).padding(16.dp)) {
                    androidx.compose.foundation.layout.Column {
                        KillSwitchSlideBar(
                            frozen = frozen,
                            onTripKillSwitch = { frozen = true },
                            onUnfreeze = { frozen = false },
                            modifier = Modifier.testTag("repro_kill_switch"),
                        )
                        androidx.compose.foundation.layout.Spacer(Modifier.size(16.dp))
                        SwipeToApprovePill(
                            label = "Approve $0.85",
                            onApprove = { approvedCount++ },
                            modifier = Modifier.testTag("repro_swipe_approve"),
                        )
                    }
                }
            }
        }

        // Partial swipe (25%) must NOT prematurely trip kill switch
        composeRule.onNodeWithTag("repro_kill_switch").performTouchInput {
            swipeRight(startX = left + 24f, endX = left + width * 0.30f, durationMillis = 200L)
        }
        composeRule.waitForIdle()
        assertEquals("Partial swipe must not trip Kill Switch", false, frozen)

        // Full horizontal swipe across KillSwitchSlideBar must trip freeze
        composeRule.onNodeWithTag("repro_kill_switch").performTouchInput {
            swipeRight(startX = left + 24f, endX = right - 12f, durationMillis = 300L)
        }
        composeRule.waitForIdle()
        assertTrue("Full horizontal swipe must trip Kill Switch", frozen)

        // Full horizontal swipe across SwipeToApprovePill must confirm approval
        composeRule.onNodeWithTag("repro_swipe_approve").performTouchInput {
            swipeRight(startX = left + 24f, endX = right - 12f, durationMillis = 300L)
        }
        composeRule.waitForIdle()
        assertEquals("Full horizontal swipe must approve alert", 1, approvedCount)
    }

    @Test
    fun killSwitchAndSwipeToApprove_workInRtlWithLeftSwipe() {
        var frozen by mutableStateOf(false)
        var approvedCount by mutableIntStateOf(0)

        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                VetoTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 220.dp).padding(16.dp)) {
                        androidx.compose.foundation.layout.Column {
                            KillSwitchSlideBar(
                                frozen = frozen,
                                onTripKillSwitch = { frozen = true },
                                onUnfreeze = { frozen = false },
                                modifier = Modifier.testTag("rtl_kill_switch"),
                            )
                            androidx.compose.foundation.layout.Spacer(Modifier.size(16.dp))
                            SwipeToApprovePill(
                                label = "Approve $0.85",
                                onApprove = { approvedCount++ },
                                modifier = Modifier.testTag("rtl_swipe_approve"),
                            )
                        }
                    }
                }
            }
        }

        // In RTL, dragging right-to-left across the stationary track must trip freeze & approve
        composeRule.onNodeWithTag("rtl_kill_switch").performTouchInput {
            swipeLeft(startX = right - 24f, endX = left + 12f, durationMillis = 300L)
        }
        composeRule.waitForIdle()
        assertTrue("RTL swipe-left must trip Kill Switch", frozen)

        composeRule.onNodeWithTag("rtl_swipe_approve").performTouchInput {
            swipeLeft(startX = right - 24f, endX = left + 12f, durationMillis = 300L)
        }
        composeRule.waitForIdle()
        assertEquals("RTL swipe-left must approve alert", 1, approvedCount)
    }

    @Test
    fun biometricUnfreezeSheet_ignoresDuplicateConfirmTapDuringExitAnimation() {
        var visible by mutableStateOf(true)
        var unfreezeCount by mutableIntStateOf(0)

        composeRule.setContent {
            VetoTheme {
                DrawerHost(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                    Box(modifier = Modifier.testTag("unfreeze_sheet_root"))
                    BiometricUnfreezeSheet(
                        visible = visible,
                        agentsToResume = 2,
                        totalAgents = 2,
                        onConfirmUnfreeze = { unfreezeCount++ },
                        onDismiss = { visible = false },
                    )
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Vault Unfreeze").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("confirm_biometric_unfreeze_button").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("confirm_biometric_unfreeze_button").performClick()
        composeRule.mainClock.advanceTimeByFrame()

        assertEquals("Duplicate tap during exit animation must not unfreeze twice", 1, unfreezeCount)

        composeRule.mainClock.autoAdvance = true
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Vault Unfreeze").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun biometricUnfreezeSheet_highFontScale200_staysWithinPanelAndNonOverlapping() {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2.0f)) {
                VetoTheme {
                    DrawerHost(modifier = Modifier.size(width = 320.dp, height = 640.dp)) {
                        Box(modifier = Modifier.testTag("narrow_unfreeze_root"))
                        BiometricUnfreezeSheet(
                            visible = true,
                            agentsToResume = 2,
                            totalAgents = 2,
                            onConfirmUnfreeze = {},
                            onDismiss = {},
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Biometric Vault Unfreeze").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        val panel = composeRule.onNodeWithTag("veto_modal_panel", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val title = composeRule.onNodeWithTag("biometric_unfreeze_title", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val confirm = composeRule.onNodeWithTag("confirm_biometric_unfreeze_button", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val cancel = composeRule.onNodeWithTag("cancel_biometric_unfreeze_button", useUnmergedTree = true).getUnclippedBoundsInRoot()

        listOf("title" to title, "confirm" to confirm, "cancel" to cancel).forEach { (name, bounds) ->
            assertTrue("$name clipped left of panel: ${bounds.left} < ${panel.left}", bounds.left >= panel.left - 1.dp)
            assertTrue("$name overflowed right of panel: ${bounds.right} > ${panel.right}", bounds.right <= panel.right + 1.dp)
        }
        assertTrue("Title (${title.bottom}) must stay above confirm CTA (${confirm.top})", title.bottom <= confirm.top)
        assertTrue("Confirm CTA (${confirm.bottom}) must stay above cancel CTA (${cancel.top})", confirm.bottom <= cancel.top)
    }

    @Test
    fun pulseScreen_duplicateAndSentinelAgentNames_renderAndSelectWithoutCrashing() {
        val vm = VetoViewModel(enableAutoFeed = false)
        vm.createAgent("Research-03", "First Copy")
        vm.createAgent("Research-03", "Second Copy")
        vm.createAgent("ALL", "Sentinel Name")

        val secondResearchAddr = vm.uiState.value.agents.last { it.name == "Research-03" }.address.lowercase()

        composeRule.setContent {
            Box(modifier = Modifier.size(width = 360.dp, height = 720.dp)) {
                VetoApp(viewModel = vm)
            }
        }

        composeRule.waitForIdle()
        // Scroll PulseFilterRow horizontally to force LazyRow composition of duplicate-named and sentinel-named chips
        composeRule.onNodeWithTag("pulse_filter_Trader-02").performTouchInput {
            swipeLeft(startX = right, endX = left - 300f, durationMillis = 250L)
        }
        composeRule.waitForIdle()

        // Clicking the second duplicate-named chip must not crash and must select that specific address
        composeRule.onNodeWithTag("pulse_filter_addr_$secondResearchAddr").performClick()
        composeRule.waitForIdle()
        assertEquals(secondResearchAddr, vm.uiState.value.selectedFilterAgent?.address?.lowercase())
    }

    @Test
    fun onboardingScreen_narrow320dpAnd150FontScale_advancesAllPagesAndCompletesUnclipped() {
        var finishedCount by mutableIntStateOf(0)
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1.5f)) {
                VetoTheme {
                    Box(modifier = Modifier.size(width = 320.dp, height = 640.dp)) {
                        OnboardingScreen(
                            biometricCapability = BiometricCapability.AVAILABLE,
                            backendState = BackendConnectionState(connected = true, ownerSetupPending = true),
                            onFinish = { finishedCount++ },
                            onSetupCircleWallet = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("onboarding_screen").assertIsDisplayed()
        assertWithinContainerWidth("onboarding_primary_cta", 320f)
        composeRule.onNodeWithTag("onboarding_primary_cta").performClick()
        composeRule.waitForIdle()
        assertWithinContainerWidth("onboarding_primary_cta", 320f)
        composeRule.onNodeWithTag("onboarding_primary_cta").performClick()
        composeRule.waitForIdle()
        assertWithinContainerWidth("onboarding_primary_cta", 320f)
        composeRule.onNodeWithTag("onboarding_primary_cta").performClick()
        composeRule.waitForIdle()
        assertEquals(1, finishedCount)
    }

    @Test
    fun circleChallengeModal_blocksNonLoopbackCleartextAndDeliversCancel() {
        var outcome by mutableStateOf<CircleChallengeOutcome?>(null)
        val challenge = PendingCircleChallenge(
            id = "test-cleartext-challenge",
            title = "Set Up Circle Owner Wallet",
            subtitle = "Verify cleartext policy and KTX WebView setup",
            targetContract = ArcConfig.AGENT_GUARD_ADDRESS,
            callData = null,
            appId = "19dd70e8-2fcc-5eb8-87c4-09463be7ce13",
            userToken = "ut-test",
            encryptionKey = "ek-test",
            challengeId = "ch-test",
            backendBaseUrl = "http://192.168.1.50:3001",
            isWalletSetup = true,
        )

        composeRule.setContent {
            VetoTheme {
                CircleChallengeModal(
                    challenge = if (outcome == null) challenge else null,
                    onOutcome = { outcome = it },
                )
            }
        }

        composeRule.onNodeWithTag("circle_challenge_modal").assertIsDisplayed()
        // NetworkSecurityConfig blocks cleartext to 192.168.1.50 -> WebView surfaces translated HTTPS error card
        composeRule.waitUntil(timeoutMillis = 6_000L) {
            composeRule.onAllNodesWithText("Circle Challenge Unavailable").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(
            "HTTPS is required for remote web3/server hosts (use https:// or local ADB 127.0.0.1)"
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("circle_challenge_retry").assertIsDisplayed()

        // Cancel button delivers Cancelled outcome cleanly
        composeRule.onNodeWithTag("circle_challenge_cancel").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) { outcome == CircleChallengeOutcome.Cancelled }
        assertEquals(CircleChallengeOutcome.Cancelled, outcome)
    }

    @Test
    fun profileScreen_narrow320dpAnd200FontScale_ownerAndBindGuardianRowsStayUnclipped() {
        var bindClicks by mutableIntStateOf(0)
        val ownerAddr = "0x5e41130e512f5937806803fdb5076d2efe85d374"
        val guardianAddr = "0xe36aefb7520fffb84ab14db4284670850da3a179"
        val state = VetoUiState(
            ownerAddress = ownerAddr,
            guardianAddress = guardianAddr,
            demoMode = false,
            backendState = BackendConnectionState(
                connected = true,
                apiKeyReady = true,
                entitySecretReady = true,
                ownerWalletReady = true,
                statusLabel = "Connected · Owner & Guardian MPC ready",
            ),
            rpcSyncInfo = RpcSyncInfo(
                syncedBlock = 77_805_651L,
                onChainOwner = ownerAddr,
                onChainGuardian = null,
                statusText = "Block #77805651 · Active · $0.00 (180 ms)",
            ),
        )

        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2.0f)) {
                VetoTheme {
                    Box(modifier = Modifier.size(width = 320.dp, height = 640.dp)) {
                        ProfileScreen(
                            uiState = state,
                            onToggleBiometric = {},
                            onToggleLiveStream = {},
                            onTogglePushAlerts = {},
                            onSyncRpc = {},
                            onCopyText = {},
                            onResetDemo = {},
                            onBindGuardian = { bindClicks++ },
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("profile_advanced_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_onchain_owner_row").performScrollTo().assertIsDisplayed()
        assertWithinContainerWidth("profile_onchain_owner_row", 320f)
        composeRule.onNodeWithTag("profile_onchain_guardian_row").performScrollTo().assertIsDisplayed()
        assertWithinContainerWidth("profile_onchain_guardian_row", 320f)
        composeRule.onNodeWithTag("profile_bind_guardian_button").performScrollTo().assertIsDisplayed()
        assertWithinContainerWidth("profile_bind_guardian_button", 320f)

        composeRule.onNodeWithTag("profile_bind_guardian_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, bindClicks)
    }
}
