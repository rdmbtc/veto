package com.example.veto.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.platform.LocalContext
import com.example.veto.web3.ArcConfig
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.veto.R
import com.example.veto.model.FeedItem
import com.example.veto.model.GuardrailAlert
import com.example.veto.model.GuardrailTier
import com.example.veto.model.IslandState
import com.example.veto.model.PaymentKind
import com.example.veto.model.VetoTab
import com.example.veto.security.BiometricCapability
import com.example.veto.state.VetoUiState
import com.example.veto.ui.components.ActivityCalendarDotGridCard
import com.example.veto.ui.components.ApprovalMultiStepProgressCard
import com.example.veto.ui.components.BiometricApprovalSheet
import com.example.veto.ui.components.BiometricUnfreezeSheet
import com.example.veto.ui.components.BudgetRingBadge
import com.example.veto.ui.components.CircleIconActionButton
import com.example.veto.ui.components.CreateAgentSheet
import com.example.veto.ui.components.DotMatrixSpendChart
import com.example.veto.ui.components.FrostedGlassPill
import com.example.veto.ui.components.KillSwitchSlideBar
import com.example.veto.ui.components.LocalReducedMotion
import com.example.veto.ui.components.PulseQuickActionsSheet
import com.example.veto.ui.components.PulsingLiveDot
import com.example.veto.ui.components.SwipeToApprovePill
import com.example.veto.ui.components.VetoBrandLogo
import com.example.veto.ui.components.VetoCardSurface
import com.example.veto.ui.icons.VetoIcons
import com.example.veto.ui.theme.VetoColors
import com.example.veto.ui.theme.VetoText
import kotlin.math.roundToInt

@Composable
fun PulseScreen(
    uiState: VetoUiState,
    onSelectFilter: (String) -> Unit,
    onTripKillSwitch: () -> Unit,
    onUnfreezeVault: () -> Unit,
    onApproveAlert: (Long) -> Unit,
    onVetoAlert: (Long) -> Unit,
    onTriggerDemoAlert: () -> Unit,
    onSimulateBurst: () -> Unit,
    onTopUpFaucet: () -> Unit,
    onSyncRpc: () -> Unit,
    onCreateAgent: (String, String, GuardrailTier) -> Unit,
    onNavigateTab: (VetoTab) -> Unit,
    modifier: Modifier = Modifier,
    onCreateAgentAsync: (suspend (String, String, GuardrailTier) -> Result<String>)? = null,
    onDismissApprovalProgress: () -> Unit = {},
    onConsumeFocusedApproval: () -> Unit = {},
    onSetupCircleWallet: () -> Unit = {},
    onRequestNotificationPermission: () -> Unit = {},
    onCopyText: (String) -> Unit = {},
) {
    var showQuickSheet by remember { mutableStateOf(false) }
    var showCreateAgentSheet by remember { mutableStateOf(false) }
    var pendingBiometricAlertId by remember { mutableStateOf<Long?>(null) }
    var showBiometricUnfreeze by remember { mutableStateOf(false) }

    val pulse = uiState.pulse
    LaunchedEffect(pulse.frozen) {
        if (!pulse.frozen) {
            showBiometricUnfreeze = false
        }
    }

    LaunchedEffect(uiState.focusedApprovalRequestId, pulse.alerts) {
        val targetId = uiState.focusedApprovalRequestId ?: return@LaunchedEffect
        val matched = pulse.alerts.firstOrNull { it.requestId == targetId }
        if (matched != null) {
            pendingBiometricAlertId = matched.requestId
            onConsumeFocusedApproval()
        }
    }

    fun requestUnfreeze() {
        if (!pulse.frozen) return
        if (uiState.biometricGateEnabled) {
            showBiometricUnfreeze = true
        } else {
            onUnfreezeVault()
        }
    }
    val topSafeInsets = WindowInsets.statusBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VetoColors.Canvas)
            .windowInsetsPadding(topSafeInsets)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 18.dp),
    ) {
        Spacer(Modifier.height(10.dp))

        // 1. Greeting Header + Arc Finality Status Pill (mirrors Reference Screen 1)
        PulseHeaderRow(
            subtitle = when (pulse.island) {
                IslandState.FROZEN -> "${uiState.displayName} · Vault Frozen"
                IslandState.LIMIT_HIT -> "${uiState.displayName} · ${pulse.alerts.size} alert${if (pulse.alerts.size == 1) "" else "s"}"
                IslandState.CALM -> "Hi, ${uiState.displayName} · Protected"
            },
            title = if (pulse.frozen) "Vault Frozen" else "Agent Pulse",
            finalityLabel = "${pulse.finalityMs} ms",
            finalitySub = if (pulse.frozen) "Paused" else "Finality",
            islandState = pulse.island,
            onStatusClick = onSyncRpc,
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        Spacer(Modifier.height(16.dp))

        // 2. Primary Vault Balance Summary Card (mirrors Reference Screen 1 Revenue Card)
        VaultBalanceSummaryCard(
            uiState = uiState,
            onClick = { onNavigateTab(VetoTab.VAULT) },
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .testTag("pulse_balance_card"),
        )

        // Prompt to enable live Android 13+ biometric push alerts in context (never blocking cold-start onboarding)
        if (!uiState.demoMode && !uiState.notificationsPermissionGranted) {
            Spacer(Modifier.height(10.dp))
            VetoCardSurface(
                cornerRadius = 22.dp,
                containerColor = VetoColors.AlertTintBg,
                borderColor = VetoColors.AlertBorder,
                elevation = 2.dp,
                onClick = onRequestNotificationPermission,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .testTag("pulse_enable_notifications_banner"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(VetoColors.OrangeAccent),
                    ) {
                        Icon(
                            imageVector = VetoIcons.Bell,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enable Biometric Push Alerts",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Pop up Fingerprint / Face Scan when AI agents request x402",
                            style = VetoText.Micro,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(VetoColors.OrangeAccent)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "Allow",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Optional Live Circle W3S Wallet Setup prompt when backend is live and owner PIN isn't set yet
        if (!uiState.demoMode && uiState.backendState.connected && uiState.backendState.ownerSetupPending) {
            Spacer(Modifier.height(10.dp))
            VetoCardSurface(
                cornerRadius = 22.dp,
                containerColor = VetoColors.AlertTintBg,
                borderColor = VetoColors.AlertBorder,
                elevation = 2.dp,
                onClick = onSetupCircleWallet,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .testTag("pulse_circle_setup_banner"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(VetoColors.OrangeAccent),
                    ) {
                        Icon(
                            imageVector = VetoIcons.Fingerprint,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Set Up Security PIN",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Create your wallet PIN to authorize agent approvals",
                            style = VetoText.Micro,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = VetoIcons.ChevronRight,
                        contentDescription = null,
                        tint = VetoColors.OrangeAccent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 3. Filter & Action Chips Row (+ | All Agents | Scraper-01 | Trader-02 | Alerts)
        PulseFilterRow(
            uiState = uiState,
            onSelectFilter = onSelectFilter,
            onAddClick = { showQuickSheet = true },
        )

        Spacer(Modifier.height(14.dp))

        // 4. Featured Agent Fleet Hero Studio Card (mirrors Reference Screen 1 Hero Card)
        PulseFleetHeroCard(
            uiState = uiState,
            onClick = { onNavigateTab(VetoTab.AGENTS) },
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .testTag("pulse_hero_card"),
        )

        Spacer(Modifier.height(14.dp))

        // 5. Two-Column Stat Bento Cards (x402 Spend Dot-Matrix & Kill Switch Ring)
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            SpendDotMatrixBentoCard(
                callsToday = uiState.selectedFilterCallsToday,
                spentLabel = uiState.selectedFilterSpent.format(),
                hourlySeries = uiState.selectedFilterSpendByHour,
                onClick = { onNavigateTab(VetoTab.AGENTS) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("pulse_spend_bento_card"),
            )

            KillSwitchBentoCard(
                frozen = pulse.frozen,
                budgetFraction = uiState.selectedFilterBudgetProgress,
                onToggleFreeze = {
                    if (pulse.frozen) requestUnfreeze() else onTripKillSwitch()
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("pulse_kill_bento_card"),
            )
        }

        // 6. Post-Approve Multi-Step Animated Settlement Progress Card
        val reducedMotion = LocalReducedMotion.current
        AnimatedVisibility(
            visible = uiState.approvalProgress != null,
            enter = if (reducedMotion) fadeIn(tween(0)) else expandVertically() + fadeIn(),
            exit = if (reducedMotion) fadeOut(tween(0)) else shrinkVertically() + fadeOut(),
        ) {
            uiState.approvalProgress?.let { progress ->
                Column {
                    Spacer(Modifier.height(14.dp))
                    ApprovalMultiStepProgressCard(
                        progress = progress,
                        onDismiss = onDismissApprovalProgress,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
        }

        // 7. Pending Guardrail Alerts (Approve / Veto — respects active agent filter & biometric gate)
        val visibleAlerts = uiState.filteredAlerts
        if (visibleAlerts.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            visibleAlerts.take(2).forEach { alert ->
                GuardrailAlertCard(
                    alert = alert,
                    onApprove = {
                        if (!pulse.frozen && uiState.biometricGateEnabled && alert.requiresBiometric) {
                            pendingBiometricAlertId = alert.requestId
                        } else {
                            onApproveAlert(alert.requestId)
                        }
                    },
                    onVeto = { onVetoAlert(alert.requestId) },
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .testTag("guardrail_alert_card_${alert.requestId}"),
                )
                Spacer(Modifier.height(10.dp))
            }
            if (visibleAlerts.size > 2) {
                Text(
                    text = "+${visibleAlerts.size - 2} more pending approval${if (visibleAlerts.size - 2 == 1) "" else "s"}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = VetoColors.OrangeAccent,
                    modifier = Modifier.padding(horizontal = 26.dp, vertical = 2.dp),
                )
                Spacer(Modifier.height(8.dp))
            }
        } else {
            Spacer(Modifier.height(14.dp))
        }

        // 8. Physical Slide-to-Freeze Kill Switch Capsule
        KillSwitchSlideBar(
            frozen = pulse.frozen,
            onTripKillSwitch = onTripKillSwitch,
            onUnfreeze = ::requestUnfreeze,
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .testTag("pulse_kill_switch_bar"),
        )

        Spacer(Modifier.height(14.dp))

        // 9. Interactive 28-Day Spend History Calendar (Dot Grid)
        ActivityCalendarDotGridCard(
            days = uiState.spendHistory,
            title = "Spend Calendar",
            subtitle = "Tap any day to inspect activity",
            testTagPrefix = "pulse_calendar",
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        Spacer(Modifier.height(14.dp))

        // 10. Live x402 Nanopayments Stream Card
        LiveX402FeedCard(
            items = uiState.filteredFeed.take(6),
            streaming = uiState.liveStreamEnabled && !pulse.frozen,
            onOpenAll = { onNavigateTab(VetoTab.AGENTS) },
            onCopyText = onCopyText,
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .testTag("pulse_live_feed_card"),
        )
    }

    PulseQuickActionsSheet(
        visible = showQuickSheet,
        onDeployAgent = { showCreateAgentSheet = true },
        onTriggerAlert = onTriggerDemoAlert,
        onSimulateBurst = onSimulateBurst,
        onTopUpFaucet = onTopUpFaucet,
        onSyncRpc = onSyncRpc,
        onDismiss = { showQuickSheet = false },
        selectedAgentName = uiState.selectedFilterAgent?.name,
    )

    CreateAgentSheet(
        visible = showCreateAgentSheet,
        onDismiss = { showCreateAgentSheet = false },
        onCreateAgent = onCreateAgent,
        existingAgentNames = uiState.agents.map { it.name }.toSet(),
        onSubmitAsync = onCreateAgentAsync,
    )

    val biometricAlert = pulse.alerts.firstOrNull { it.requestId == pendingBiometricAlertId }
    val bioReady = uiState.biometricCapability == BiometricCapability.AVAILABLE
    BiometricApprovalSheet(
        alert = biometricAlert,
        onConfirmApprove = onApproveAlert,
        onDismiss = { pendingBiometricAlertId = null },
        liveSigningMode = !uiState.demoMode,
        biometricAvailable = bioReady,
        onVeto = onVetoAlert,
    )

    BiometricUnfreezeSheet(
        visible = showBiometricUnfreeze && pulse.frozen,
        agentsToResume = uiState.agents.count { it.enabled },
        totalAgents = uiState.agents.size,
        onConfirmUnfreeze = onUnfreezeVault,
        onDismiss = { showBiometricUnfreeze = false },
        liveSigningMode = !uiState.demoMode,
        biometricAvailable = bioReady,
    )
}

@Composable
private fun PulseHeaderRow(
    subtitle: String,
    title: String,
    finalityLabel: String,
    finalitySub: String,
    islandState: IslandState,
    onStatusClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val badgeIconTint = when (islandState) {
        IslandState.CALM -> VetoColors.SuccessGreen
        IslandState.LIMIT_HIT -> VetoColors.OrangeAccent
        IslandState.FROZEN -> VetoColors.FrozenAccent
    }
    val badgeIcon = when (islandState) {
        IslandState.CALM -> VetoIcons.PulseActivity
        IslandState.LIMIT_HIT -> VetoIcons.Bell
        IslandState.FROZEN -> VetoIcons.Snowflake
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
        ) {
            VetoBrandLogo(size = 38.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = subtitle,
                    style = VetoText.Caption,
                    color = VetoColors.InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("pulse_greeting_subtitle"),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = title,
                    style = VetoText.GreetingTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("pulse_screen_title"),
                )
            }
        }

        VetoCardSurface(
            cornerRadius = 24.dp,
            elevation = 3.dp,
            onClick = onStatusClick,
            modifier = Modifier.testTag("pulse_status_pill"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(VetoColors.SoftChipBg),
                ) {
                    Icon(
                        imageVector = badgeIcon,
                        contentDescription = null,
                        tint = badgeIconTint,
                        modifier = Modifier.size(17.dp),
                    )
                }
                Spacer(Modifier.width(9.dp))
                Column {
                    Text(
                        text = finalityLabel,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VetoColors.InkPrimary,
                        lineHeight = 14.sp,
                        maxLines = 1,
                        style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                    )
                    Text(
                        text = finalitySub,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Normal,
                        color = VetoColors.InkSecondary,
                        lineHeight = 13.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultBalanceSummaryCard(
    uiState: VetoUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pulse = uiState.pulse
    val pct = (pulse.budgetUtilization * 100f).roundToInt()

    VetoCardSurface(
        cornerRadius = 26.dp,
        elevation = 4.dp,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (pulse.frozen) VetoColors.FrozenSoftBg else VetoColors.SoftChipBg),
            ) {
                Icon(
                    imageVector = if (pulse.frozen) VetoIcons.Snowflake else VetoIcons.LightningFilled,
                    contentDescription = null,
                    tint = if (pulse.frozen) VetoColors.FrozenAccent else VetoColors.OrangeAccent,
                    modifier = Modifier.size(22.dp),
                )
            }

            Spacer(Modifier.width(14.dp))

            val displayedAmount = uiState.effectiveDisplayBalance
            val showingOwnerWallet = !uiState.demoMode &&
                (uiState.rpcSyncInfo.onChainVaultBalance?.micro ?: 0L) == 0L &&
                (uiState.rpcSyncInfo.onChainOwnerUsdc?.micro ?: 0L) > 0L
            val reducedMotion = LocalReducedMotion.current

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    AnimatedContent(
                        targetState = displayedAmount.format(),
                        transitionSpec = {
                            val dur = if (reducedMotion) 0 else 220
                            fadeIn(tween(dur)) togetherWith fadeOut(tween(dur))
                        },
                        label = "pulseBalanceCounter",
                        modifier = Modifier.weight(1f, fill = false),
                    ) { formatted ->
                        Text(
                            text = formatted,
                            style = VetoText.DisplayAmount,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("pulse_vault_balance"),
                        )
                    }
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (showingOwnerWallet) "USDC · Wallet" else "USDC",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        color = VetoColors.InkSecondary,
                        maxLines = 1,
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                }

                Spacer(Modifier.height(3.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (pulse.frozen) "FROZEN" else "${pulse.spentToday.format()} spent",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = when {
                            pulse.frozen -> VetoColors.FrozenAccent
                            pct >= 85 -> VetoColors.DangerRed
                            else -> VetoColors.SuccessGreen
                        },
                        maxLines = 1,
                        style = VetoText.Caption.copy(fontFeatureSettings = VetoText.Tabular),
                    )
                    Text(
                        text = if (pulse.frozen) " · withdrawals open" else " · $pct% of ${pulse.dailyBudget.format(showCents = false)} cap",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Normal,
                        color = VetoColors.InkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(VetoColors.SoftChipBg),
            ) {
                Icon(
                    imageVector = VetoIcons.ChevronRight,
                    contentDescription = "Open Vault",
                    tint = VetoColors.InkMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

private data class PulseFilterChip(
    val itemKey: String,
    val filterValue: String,
    val label: String,
    val tag: String,
    val isAgentChip: Boolean,
)

@Composable
private fun PulseFilterRow(
    uiState: VetoUiState,
    onSelectFilter: (String) -> Unit,
    onAddClick: () -> Unit,
) {
    val chips = remember(uiState.agents, uiState.pulse.alerts.size) {
        buildList {
            add(
                PulseFilterChip(
                    itemKey = "filter:all",
                    filterValue = VetoUiState.PULSE_FILTER_ALL,
                    label = "All Agents",
                    tag = "pulse_filter_${VetoUiState.PULSE_FILTER_ALL}",
                    isAgentChip = false,
                )
            )
            val seenNames = mutableSetOf(
                VetoUiState.PULSE_FILTER_ALL,
                VetoUiState.PULSE_FILTER_ALERTS,
            )
            uiState.agents.forEach { ag ->
                val isFirstUniqueName = seenNames.add(ag.name)
                val tag = if (isFirstUniqueName) {
                    "pulse_filter_${ag.name}"
                } else {
                    "pulse_filter_addr_${ag.address.lowercase()}"
                }
                add(
                    PulseFilterChip(
                        itemKey = "agent:${ag.address.lowercase()}",
                        filterValue = ag.address,
                        label = ag.name,
                        tag = tag,
                        isAgentChip = true,
                    )
                )
            }
            val alertLabel = if (uiState.pulse.alerts.isNotEmpty()) {
                "Alerts (${uiState.pulse.alerts.size})"
            } else {
                "Alerts"
            }
            add(
                PulseFilterChip(
                    itemKey = "filter:alerts",
                    filterValue = VetoUiState.PULSE_FILTER_ALERTS,
                    label = alertLabel,
                    tag = "pulse_filter_${VetoUiState.PULSE_FILTER_ALERTS}",
                    isAgentChip = false,
                )
            )
        }
    }

    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "pulse_add_action") {
            CircleIconActionButton(
                icon = VetoIcons.Plus,
                contentDescription = "Quick agent actions",
                onClick = onAddClick,
                size = 42.dp,
                iconSize = 18.dp,
                containerColor = VetoColors.InkPrimary,
                iconTint = Color.White,
                elevation = 2.dp,
                modifier = Modifier.testTag("pulse_add_button"),
            )
        }

        items(chips, key = { it.itemKey }) { chip ->
            val reducedMotion = LocalReducedMotion.current
            val isSelected = if (chip.isAgentChip) {
                uiState.selectedFilterAgent?.address.equals(chip.filterValue, ignoreCase = true)
            } else {
                uiState.selectedPulseFilter == chip.filterValue
            }
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) VetoColors.CardSurface else VetoColors.PillInactive,
                animationSpec = tween(if (reducedMotion) 0 else 200),
                label = "pulseChipBg",
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) VetoColors.InkPrimary else VetoColors.InkMuted,
                animationSpec = tween(if (reducedMotion) 0 else 200),
                label = "pulseChipText",
            )
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (pressed && !reducedMotion) 0.95f else 1f,
                animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessMedium),
                label = "pulseChipScale",
            )
            val shape = RoundedCornerShape(22.dp)

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .then(
                        if (isSelected) {
                            Modifier.shadow(
                                elevation = 3.dp,
                                shape = shape,
                                ambientColor = Color(0x14000000),
                                spotColor = Color(0x0D000000),
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clip(shape)
                    .background(bgColor)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                    ) { onSelectFilter(chip.filterValue) }
                    .semantics { this.selected = isSelected }
                    .testTag(chip.tag)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(
                    text = chip.label,
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                    color = textColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun PulseFleetHeroCard(
    uiState: VetoUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pulse = uiState.pulse
    val reducedMotion = LocalReducedMotion.current
    val animatedProgress by animateFloatAsState(
        targetValue = uiState.selectedFilterBudgetProgress.coerceIn(0.06f, 1f),
        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessLow),
        label = "pulseHeroBar",
    )

    VetoCardSurface(
        cornerRadius = 28.dp,
        elevation = 5.dp,
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(248.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Image(
                painter = painterResource(id = R.drawable.img_hero_pulse_nodes),
                contentDescription = "Autonomous AI agent compute cluster",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0x54231D18))
                        )
                    ),
            )

            // Top-left frosted live fleet pill
            FrostedGlassPill(
                baseColor = VetoColors.FrostedBadgeDark,
                shape = RoundedCornerShape(18.dp),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp),
            ) {
                PulsingLiveDot(
                    color = when {
                        pulse.frozen -> VetoColors.FrozenAccent
                        pulse.alerts.isNotEmpty() -> VetoColors.OrangeAccent
                        else -> VetoColors.ProgressGreenEnd
                    },
                    active = !pulse.frozen,
                    size = 7.dp,
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = if (pulse.frozen) {
                        "Vault frozen"
                    } else {
                        "${pulse.liveAgents} live agent${if (pulse.liveAgents == 1) "" else "s"}"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                )
            }

            // Top-right frosted arrow button
            CircleIconActionButton(
                icon = VetoIcons.ArrowUpRight,
                contentDescription = "Open Agents Fleet",
                onClick = onClick,
                size = 38.dp,
                iconSize = 18.dp,
                containerColor = Color(0x8A332D27),
                iconTint = Color.White,
                borderColor = Color.White.copy(alpha = 0.25f),
                elevation = 0.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp),
            )

            // Bottom frosted daily spend + green progress bar
            FrostedGlassPill(
                baseColor = VetoColors.FrostedBarDark,
                shape = RoundedCornerShape(22.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
                    .heightIn(min = 50.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                ) {
                    Text(
                        text = uiState.selectedFilterSpent.format(),
                        fontSize = 20.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        letterSpacing = (-0.4).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "USDC / ${uiState.selectedFilterBudget.format(showCents = false)}",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Normal,
                        color = Color.White.copy(alpha = 0.80f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .widthIn(min = 56.dp, max = 96.dp)
                        .weight(0.42f, fill = false)
                        .fillMaxWidth()
                        .height(6.5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.24f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedProgress)
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    colors = if (pulse.frozen) {
                                        listOf(VetoColors.FrozenAccent, VetoColors.WarmAmberLight)
                                    } else {
                                        listOf(VetoColors.ProgressGreenStart, VetoColors.ProgressGreenEnd)
                                    }
                                )
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun SpendDotMatrixBentoCard(
    callsToday: Int,
    spentLabel: String,
    hourlySeries: List<com.example.veto.web3.Usdc>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    VetoCardSurface(
        cornerRadius = 26.dp,
        elevation = 4.dp,
        onClick = onClick,
        modifier = modifier.heightIn(min = 200.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 200.dp)
                .padding(14.dp),
        ) {
            Column {
                Text(
                    text = "x402 Spend",
                    style = VetoText.CardTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "$callsToday calls today",
                    style = VetoText.Caption,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            DotMatrixSpendChart(
                values = hourlySeries.takeLast(14),
                rows = 5,
                modifier = Modifier.padding(vertical = 8.dp),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(16.dp))
                        .background(VetoColors.SoftChipBg)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = spentLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VetoColors.InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                    )
                }

                Spacer(Modifier.width(6.dp))

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(VetoColors.OrangeAccent),
                ) {
                    Icon(
                        imageVector = VetoIcons.PulseActivity,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun KillSwitchBentoCard(
    frozen: Boolean,
    budgetFraction: Float,
    onToggleFreeze: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pct = (budgetFraction * 100f).roundToInt()

    VetoCardSurface(
        cornerRadius = 26.dp,
        elevation = 4.dp,
        onClick = onToggleFreeze,
        modifier = modifier.heightIn(min = 200.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 200.dp)
                .padding(14.dp),
        ) {
            Column {
                Text(
                    text = "Kill Switch",
                    style = VetoText.CardTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (frozen) "Agents halted" else "Protection armed",
                    style = VetoText.Caption,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
            ) {
                BudgetRingBadge(
                    fraction = if (frozen) 1f else budgetFraction.coerceAtLeast(0.06f),
                    centerLabel = if (frozen) "OFF" else "$pct%",
                    accentColor = if (frozen) VetoColors.FrozenAccent else VetoColors.OrangeAccent,
                    size = 68.dp,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (frozen) VetoColors.FrozenSoftBg else VetoColors.SoftChipBg)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = if (frozen) "Unfreeze" else "Freeze All",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (frozen) VetoColors.FrozenAccent else VetoColors.InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(6.dp))

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (frozen) VetoColors.FrozenAccent else VetoColors.OrangeAccent),
                ) {
                    Icon(
                        imageVector = if (frozen) VetoIcons.Snowflake else VetoIcons.PowerKill,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun GuardrailAlertCard(
    alert: GuardrailAlert,
    onApprove: () -> Unit,
    onVeto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isX402Live = alert.source == "x402"
    val reducedMotion = LocalReducedMotion.current
    val pulseAlpha = if (isX402Live && !reducedMotion) {
        val inf = rememberInfiniteTransition(label = "x402AlertGlow")
        inf.animateFloat(
            initialValue = 0.30f,
            targetValue = 0.72f,
            animationSpec = infiniteRepeatable(
                animation = tween(1100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "x402AlertBorderAlpha",
        ).value
    } else {
        0.45f
    }
    VetoCardSurface(
        cornerRadius = 26.dp,
        containerColor = if (isX402Live) VetoColors.CardSurfaceWarm else VetoColors.CardSurface,
        borderColor = if (isX402Live) VetoColors.OrangeAccent.copy(alpha = pulseAlpha) else VetoColors.AlertBorder,
        elevation = if (isX402Live) 6.dp else 4.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(VetoColors.AlertTintBg)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    PulsingLiveDot(
                        color = VetoColors.OrangeAccent,
                        active = true,
                        size = 6.dp,
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = when {
                            isX402Live -> "x402 Biometric Request"
                            alert.requiresBiometric -> "Biometric Alert"
                            else -> "Guardrail Alert"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VetoColors.OrangeAccent,
                        maxLines = 1,
                    )
                }

                Text(
                    text = "${alert.amount.format()} USDC",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = VetoColors.InkPrimary,
                    style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                    maxLines = 1,
                )
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = "${alert.agentName} → ${alert.host}",
                style = VetoText.CardTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${alert.description?.takeIf { it.isNotBlank() } ?: alert.reason} · Request #${alert.requestId}",
                style = VetoText.Caption,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                SwipeToApprovePill(
                    label = "Approve ${alert.amount.format()}",
                    onApprove = onApprove,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("alert_approve_button"),
                )

                CircleIconActionButton(
                    icon = VetoIcons.CancelCircle,
                    contentDescription = "Veto request",
                    onClick = onVeto,
                    size = 48.dp,
                    iconSize = 20.dp,
                    containerColor = VetoColors.DangerSoftBg,
                    iconTint = VetoColors.DangerRed,
                    elevation = 0.dp,
                    modifier = Modifier.testTag("alert_veto_button"),
                )
            }
        }
    }
}

@Composable
private fun LiveX402FeedCard(
    items: List<FeedItem>,
    streaming: Boolean,
    onOpenAll: () -> Unit,
    modifier: Modifier = Modifier,
    onCopyText: (String) -> Unit = {},
) {
    val context = LocalContext.current
    VetoCardSurface(
        cornerRadius = 26.dp,
        elevation = 4.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Live x402 Stream",
                        style = VetoText.CardTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (streaming) "Real-time agent payments" else "Stream paused",
                        style = VetoText.Caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (streaming) VetoColors.SuccessSoftBg else VetoColors.SoftChipBg)
                        .clickable(onClick = onOpenAll)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    PulsingLiveDot(
                        color = if (streaming) VetoColors.SuccessGreen else VetoColors.InkSubtle,
                        active = streaming,
                        size = 6.dp,
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (streaming) "Live" else "Paused",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (streaming) VetoColors.SuccessGreen else VetoColors.InkMuted,
                        maxLines = 1,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            if (items.isEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(VetoColors.SoftChipBg)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(VetoColors.AlertTintBg),
                    ) {
                        Icon(
                            imageVector = VetoIcons.PulseActivity,
                            contentDescription = null,
                            tint = VetoColors.OrangeAccent,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "No payments in this filter",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.InkPrimary,
                        )
                        Text(
                            text = "New x402 calls settle here in real time",
                            style = VetoText.Micro,
                        )
                    }
                }
            } else {
                items.forEachIndexed { idx, item ->
                    if (idx > 0) {
                        HorizontalDivider(
                            color = VetoColors.DividerHairline,
                            thickness = 1.dp,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                    val hasFullTx = !item.txHash.isNullOrBlank() && item.txHash.startsWith("0x") && item.txHash.length >= 64
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (!item.txHash.isNullOrBlank()) {
                                    Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            if (hasFullTx) {
                                                runCatching {
                                                    val intent = Intent(Intent.ACTION_VIEW, ArcConfig.txUrl(item.txHash).toUri()).apply {
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                    context.startActivity(intent)
                                                }
                                            } else {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("Tx Hash", item.txHash))
                                                onCopyText("Transaction hash")
                                            }
                                        }
                                        .padding(vertical = 2.dp)
                                } else {
                                    Modifier
                                }
                            ),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    if (item.kind == PaymentKind.X402) VetoColors.SoftChipBg else VetoColors.AlertTintBg
                                ),
                        ) {
                            Icon(
                                imageVector = if (item.kind == PaymentKind.X402) {
                                    VetoIcons.LightningFilled
                                } else {
                                    VetoIcons.ShieldRules
                                },
                                contentDescription = null,
                                tint = if (item.kind == PaymentKind.X402) {
                                    VetoColors.InkPrimary
                                } else {
                                    VetoColors.OrangeAccent
                                },
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.label,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = VetoColors.InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (hasFullTx) {
                                    "${item.agentName} · ArcScan ↗ · ${formatRelativeAge(item.timestampMs)}"
                                } else {
                                    "${item.agentName} · ${item.kind.badge} · ${formatRelativeAge(item.timestampMs)}"
                                },
                                style = VetoText.Micro,
                                color = if (hasFullTx) VetoColors.OrangeAccent else VetoColors.InkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = item.amount.format(forceFine = item.amount.micro < 10_000L),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.InkPrimary,
                            style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

internal fun formatRelativeAge(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    val diffSec = ((nowMs - timestampMs) / 1_000L).coerceAtLeast(0L)
    return when {
        diffSec < 5L -> "just now"
        diffSec < 60L -> "${diffSec}s ago"
        diffSec < 3_600L -> "${diffSec / 60L}m ago"
        else -> "${diffSec / 3_600L}h ago"
    }
}
