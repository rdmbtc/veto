package com.example.veto.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.composeunstyled.DrawerHost
import com.example.veto.model.VetoTab
import com.example.veto.state.VetoViewModel
import com.example.veto.ui.components.CircleChallengeModal
import com.example.veto.ui.components.LocalReducedMotion
import com.example.veto.ui.components.VetoFloatingBottomBar
import com.example.veto.ui.components.rememberSystemReducedMotion
import com.example.veto.ui.screens.AgentsScreen
import com.example.veto.ui.screens.OnboardingScreen
import com.example.veto.ui.screens.ProfileScreen
import com.example.veto.ui.screens.PulseScreen
import com.example.veto.ui.screens.RulesScreen
import com.example.veto.ui.screens.VaultScreen
import com.example.veto.ui.theme.VetoColors
import com.example.veto.ui.theme.VetoTheme
import kotlinx.coroutines.delay

@Composable
fun VetoApp(
    viewModel: VetoViewModel = viewModel(),
    navController: NavHostController = rememberNavController(),
    startTab: VetoTab = VetoTab.PULSE,
    onRequestNotificationPermission: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: startTab.route
    val selectedTab = VetoTab.entries.firstOrNull { it.route == currentRoute } ?: startTab

    LaunchedEffect(uiState.statusNotice) {
        if (uiState.statusNotice != null) {
            delay(2800L)
            viewModel.dismissNotice()
        }
    }

    fun navigateToTab(tab: VetoTab) {
        if (navController.currentDestination?.route == tab.route) return
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(uiState.focusedApprovalRequestId, uiState.onboardingCompleted) {
        if (uiState.onboardingCompleted && uiState.focusedApprovalRequestId != null) {
            navigateToTab(VetoTab.PULSE)
        }
    }

    val bottomSafeInsets = WindowInsets.navigationBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
    val reducedMotion = LocalReducedMotion.current || rememberSystemReducedMotion()

    fun tabIndexFor(route: String?): Int =
        VetoTab.entries.indexOfFirst { it.route == route }.takeIf { it >= 0 } ?: 0

    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        VetoTheme {
            DrawerHost(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(VetoColors.Canvas),
                ) {
                    AnimatedContent(
                        targetState = uiState.onboardingCompleted,
                        transitionSpec = {
                            val dur = if (reducedMotion) 80 else 280
                            fadeIn(tween(dur)) togetherWith fadeOut(tween(if (reducedMotion) 60 else 200))
                        },
                        label = "onboardingGate",
                    ) { onboarded ->
                        if (!onboarded) {
                            OnboardingScreen(
                                biometricCapability = uiState.biometricCapability,
                                backendState = uiState.backendState,
                                onFinish = viewModel::completeOnboarding,
                                onSetupCircleWallet = viewModel::setupCircleOwnerWallet,
                            )
                        } else {
                            LaunchedEffect(Unit) {
                                if (navController.currentDestination?.route != startTab.route) {
                                    navigateToTab(startTab)
                                }
                            }
                            Column(modifier = Modifier.fillMaxSize()) {
                                NavHost(
                                    navController = navController,
                                    startDestination = startTab.route,
                                    enterTransition = {
                                        if (reducedMotion) {
                                            fadeIn(animationSpec = tween(80))
                                        } else {
                                            val fromIdx = tabIndexFor(initialState.destination.route)
                                            val toIdx = tabIndexFor(targetState.destination.route)
                                            val dir = if (toIdx >= fromIdx) 1 else -1
                                            slideInHorizontally(
                                                animationSpec = tween(300, easing = FastOutSlowInEasing),
                                                initialOffsetX = { fullWidth -> (fullWidth / 7) * dir },
                                            ) + fadeIn(animationSpec = tween(260, easing = FastOutSlowInEasing))
                                        }
                                    },
                                    exitTransition = {
                                        if (reducedMotion) {
                                            fadeOut(animationSpec = tween(80))
                                        } else {
                                            val fromIdx = tabIndexFor(initialState.destination.route)
                                            val toIdx = tabIndexFor(targetState.destination.route)
                                            val dir = if (toIdx >= fromIdx) 1 else -1
                                            slideOutHorizontally(
                                                animationSpec = tween(250, easing = FastOutSlowInEasing),
                                                targetOffsetX = { fullWidth -> -(fullWidth / 9) * dir },
                                            ) + fadeOut(animationSpec = tween(200, easing = FastOutSlowInEasing))
                                        }
                                    },
                                    popEnterTransition = {
                                        if (reducedMotion) {
                                            fadeIn(animationSpec = tween(80))
                                        } else {
                                            val fromIdx = tabIndexFor(initialState.destination.route)
                                            val toIdx = tabIndexFor(targetState.destination.route)
                                            val dir = if (toIdx >= fromIdx) 1 else -1
                                            slideInHorizontally(
                                                animationSpec = tween(300, easing = FastOutSlowInEasing),
                                                initialOffsetX = { fullWidth -> (fullWidth / 7) * dir },
                                            ) + fadeIn(animationSpec = tween(260, easing = FastOutSlowInEasing))
                                        }
                                    },
                                    popExitTransition = {
                                        if (reducedMotion) {
                                            fadeOut(animationSpec = tween(80))
                                        } else {
                                            val fromIdx = tabIndexFor(initialState.destination.route)
                                            val toIdx = tabIndexFor(targetState.destination.route)
                                            val dir = if (toIdx >= fromIdx) 1 else -1
                                            slideOutHorizontally(
                                                animationSpec = tween(250, easing = FastOutSlowInEasing),
                                                targetOffsetX = { fullWidth -> -(fullWidth / 9) * dir },
                                            ) + fadeOut(animationSpec = tween(200, easing = FastOutSlowInEasing))
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    composable(VetoTab.PULSE.route) {
                                        PulseScreen(
                                            uiState = uiState,
                                            onSelectFilter = viewModel::selectPulseFilter,
                                            onTripKillSwitch = viewModel::submitTripKillSwitch,
                                            onUnfreezeVault = viewModel::submitUnfreezeVault,
                                            onApproveAlert = viewModel::submitApproveAlert,
                                            onVetoAlert = viewModel::submitVetoAlert,
                                            onDismissApprovalProgress = viewModel::dismissApprovalProgress,
                                            onConsumeFocusedApproval = viewModel::clearFocusedApprovalRequest,
                                            onTriggerDemoAlert = viewModel::triggerPulseDemoAlert,
                                            onSimulateBurst = viewModel::simulatePulseBurst,
                                            onTopUpFaucet = viewModel::submitTopUpTestUsdc,
                                            onSyncRpc = viewModel::syncArcTestnetRpc,
                                            onCreateAgent = { name, role, tier ->
                                                viewModel.submitCreateAgent(name, role, tier)
                                            },
                                            onCreateAgentAsync = viewModel::submitCreateAgentAsync,
                                            onSetupCircleWallet = viewModel::setupCircleOwnerWallet,
                                            onRequestNotificationPermission = onRequestNotificationPermission,
                                            onCopyText = viewModel::notifyCopied,
                                            onNavigateTab = ::navigateToTab,
                                        )
                                    }

                                    composable(VetoTab.AGENTS.route) {
                                        AgentsScreen(
                                            uiState = uiState,
                                            onToggleAgent = viewModel::submitSetAgentEnabled,
                                            onCreateAgent = { name, role, tier ->
                                                viewModel.submitCreateAgent(name, role, tier)
                                            },
                                            onCreateAgentAsync = viewModel::submitCreateAgentAsync,
                                            onRemoveAgent = viewModel::submitRemoveAgent,
                                            onSimulateBurst = viewModel::simulateBurst,
                                            onTriggerAlert = viewModel::triggerDemoAlert,
                                            onCopyText = viewModel::notifyCopied,
                                        )
                                    }

                                    composable(VetoTab.RULES.route) {
                                        RulesScreen(
                                            uiState = uiState,
                                            onSelectTier = viewModel::submitSelectGuardrailTier,
                                            onAdvanceTier = viewModel::submitAdvanceGuardrailTier,
                                            onUpdateRules = viewModel::submitUpdateGlobalRules,
                                            onToggleWhitelistEnforced = viewModel::submitToggleWhitelistEnforced,
                                            onAddDomain = viewModel::submitAddDomain,
                                            onAddDomainAsync = viewModel::submitAddDomainAsync,
                                            onRemoveDomain = viewModel::submitRemoveDomain,
                                            onToggleBiometric = viewModel::toggleBiometricGate,
                                            onToggleLiveStream = viewModel::toggleLiveStream,
                                            onTripKillSwitch = viewModel::submitTripKillSwitch,
                                            onUnfreezeVault = viewModel::submitUnfreezeVault,
                                            onTriggerDemoAlert = { viewModel.triggerDemoAlert() },
                                        )
                                    }

                                    composable(VetoTab.VAULT.route) {
                                        VaultScreen(
                                            uiState = uiState,
                                            onTopUpTestUsdc = viewModel::submitTopUpTestUsdc,
                                            onDeposit = viewModel::submitDepositToVault,
                                            onWithdraw = viewModel::submitWithdrawFromVault,
                                            onSelectNetwork = viewModel::selectNetwork,
                                            onSimulatePayment = { agentAddr, host, amt ->
                                                viewModel.simulateX402Payment(agentAddr, host, amt)
                                            },
                                            onSimulateBurst = viewModel::simulateBurst,
                                            onTriggerDemoAlert = viewModel::triggerDemoAlert,
                                            onSyncRpc = viewModel::syncArcTestnetRpc,
                                            onSetupCircleWallet = viewModel::setupCircleOwnerWallet,
                                            onCopyAddress = viewModel::notifyCopied,
                                        )
                                    }

                                    composable(VetoTab.PROFILE.route) {
                                        ProfileScreen(
                                            uiState = uiState,
                                            onToggleBiometric = viewModel::toggleBiometricGate,
                                            onToggleLiveStream = viewModel::toggleLiveStream,
                                            onTogglePushAlerts = viewModel::togglePushAlerts,
                                            onToggleDemoMode = viewModel::toggleDemoMode,
                                            onUpdateDisplayName = viewModel::updateDisplayName,
                                            onUpdateBackendUrl = viewModel::updateBackendBaseUrl,
                                            onReconnectBackend = { viewModel.connectLiveBackend(silent = false) },
                                            onSetupCircleWallet = viewModel::setupCircleOwnerWallet,
                                            onBindGuardian = viewModel::submitBindGuardian,
                                            onTestBiometric = viewModel::testBiometricPrompt,
                                            onSyncRpc = viewModel::syncArcTestnetRpc,
                                            onCopyText = viewModel::notifyCopied,
                                            onShowNotice = viewModel::showNotice,
                                            onRequestNotificationPermission = onRequestNotificationPermission,
                                            onReplayOnboarding = viewModel::replayOnboarding,
                                            onResetDemo = viewModel::resetDemoWorkspace,
                                        )
                                    }
                                }

                                // Persistent Floating 5-Tab Navigation Bar active on ALL screens without occluding scroll CTAs
                                VetoFloatingBottomBar(
                                    selectedTab = selectedTab,
                                    onSelectTab = ::navigateToTab,
                                    alertCount = uiState.pulse.alerts.size,
                                    modifier = Modifier
                                        .background(VetoColors.Canvas)
                                        .windowInsetsPadding(bottomSafeInsets)
                                        .padding(horizontal = 20.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }

                    // Live Circle W3S Signing Challenge Modal
                    CircleChallengeModal(
                        challenge = uiState.activeCircleChallenge,
                        onOutcome = viewModel::onCircleChallengeOutcome,
                    )

                    // Whisper-clean top floating pill for live signing progress or status notices
                    val topBannerText = uiState.signingStatus ?: uiState.statusNotice
                    val isSigning = uiState.signingStatus != null
                    AnimatedVisibility(
                        visible = topBannerText != null,
                        enter = if (reducedMotion) fadeIn(tween(0)) else slideInVertically { -it } + fadeIn(),
                        exit = if (reducedMotion) fadeOut(tween(0)) else slideOutVertically { -it } + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .windowInsetsPadding(
                                WindowInsets.statusBars
                                    .union(WindowInsets.displayCutout)
                                    .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                            )
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                    ) {
                        val lastNotice = remember { arrayOfNulls<String>(1) }
                        val displayed = topBannerText ?: lastNotice[0]
                        SideEffect {
                            if (topBannerText != null) {
                                lastNotice[0] = topBannerText
                            }
                        }
                        displayed?.let { msg ->
                            val dotColor = when {
                                msg.contains("error", ignoreCase = true) ||
                                    msg.contains("failed", ignoreCase = true) ||
                                    msg.contains("offline", ignoreCase = true) ||
                                    msg.contains("cancelled", ignoreCase = true) ||
                                    msg.contains("blocked", ignoreCase = true) -> VetoColors.DangerRed
                                msg.contains("approved", ignoreCase = true) ||
                                    msg.contains("ready", ignoreCase = true) ||
                                    msg.contains("succeeded", ignoreCase = true) ||
                                    msg.contains("synced", ignoreCase = true) ||
                                    msg.contains("updated", ignoreCase = true) ||
                                    msg.contains("connected", ignoreCase = true) -> VetoColors.ProgressGreenEnd
                                else -> VetoColors.OrangeBright
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .shadow(
                                        elevation = 8.dp,
                                        shape = RoundedCornerShape(22.dp),
                                        ambientColor = Color(0x22000000),
                                    )
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(VetoColors.InkPrimary)
                                    .clickable(enabled = !isSigning) { viewModel.dismissNotice() }
                                    .padding(horizontal = 15.dp, vertical = 9.dp),
                            ) {
                                if (isSigning) {
                                    CircularProgressIndicator(
                                        color = VetoColors.OrangeBright,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(13.dp),
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(dotColor),
                                    )
                                }
                                Spacer(Modifier.width(9.dp))
                                Text(
                                    text = msg,
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
