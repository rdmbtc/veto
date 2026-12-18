package com.example.veto.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composeunstyled.UnstyledButton
import com.example.veto.model.GlobalRules
import com.example.veto.model.GuardrailTier
import com.example.veto.model.RulesSubTab
import com.example.veto.security.BiometricCapability
import com.example.veto.state.VetoUiState
import com.example.veto.ui.components.AddDomainSheet
import com.example.veto.ui.components.BiometricUnfreezeSheet
import com.example.veto.ui.components.CircleIconActionButton
import com.example.veto.ui.components.GuardrailPostureSlider
import com.example.veto.ui.components.LocalReducedMotion
import com.example.veto.ui.components.QuickActionCircleItem
import com.example.veto.ui.components.RadialGuardGauge
import com.example.veto.ui.components.VetoCardSurface
import com.example.veto.ui.components.VetoMorphingActionButton
import com.example.veto.ui.components.VetoSegmentedControl
import com.example.veto.ui.components.VetoTogglePill
import com.example.veto.ui.components.guardrailStopToTier
import com.example.veto.ui.icons.VetoIcons
import com.example.veto.ui.theme.VetoColors
import com.example.veto.ui.theme.VetoText
import com.example.veto.web3.Usdc

@Composable
fun RulesScreen(
    uiState: VetoUiState,
    onSelectTier: (GuardrailTier) -> Unit,
    onAdvanceTier: () -> Unit,
    onUpdateRules: (GlobalRules) -> Unit,
    onToggleWhitelistEnforced: () -> Unit,
    onAddDomain: (String) -> Unit,
    onRemoveDomain: (String) -> Unit,
    onToggleBiometric: () -> Unit,
    onToggleLiveStream: () -> Unit,
    onTripKillSwitch: () -> Unit,
    onUnfreezeVault: () -> Unit,
    onTriggerDemoAlert: () -> Unit,
    modifier: Modifier = Modifier,
    onAddDomainAsync: (suspend (String) -> Result<String>)? = null,
) {
    var selectedSubTab by remember { mutableStateOf(RulesSubTab.LIMITS) }
    var showAddDomainSheet by remember { mutableStateOf(false) }
    var showBiometricUnfreeze by remember { mutableStateOf(false) }
    var pendingTierAfterUnfreeze by remember { mutableStateOf<GuardrailTier?>(null) }

    LaunchedEffect(uiState.pulse.frozen) {
        if (!uiState.pulse.frozen) {
            showBiometricUnfreeze = false
            pendingTierAfterUnfreeze?.let { pendingTier ->
                pendingTierAfterUnfreeze = null
                onSelectTier(pendingTier)
            }
        }
    }

    val handleFreezeToggle: () -> Unit = {
        if (uiState.pulse.frozen) {
            if (uiState.biometricGateEnabled) {
                showBiometricUnfreeze = true
            } else {
                onUnfreezeVault()
            }
        } else {
            onTripKillSwitch()
        }
    }

    val handleSelectStop: (Int) -> Unit = { stop ->
        when (stop) {
            0 -> {
                if (!uiState.pulse.frozen) {
                    onTripKillSwitch()
                }
            }
            else -> {
                val targetTier = guardrailStopToTier(stop)
                if (targetTier != null) {
                    if (uiState.pulse.frozen) {
                        pendingTierAfterUnfreeze = targetTier
                        handleFreezeToggle()
                    } else if (targetTier != uiState.selectedGuardrailTier) {
                        onSelectTier(targetTier)
                    }
                }
            }
        }
    }

    val topSafeInsets = WindowInsets.statusBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VetoColors.Canvas)
            .windowInsetsPadding(topSafeInsets),
    ) {
        Spacer(Modifier.height(10.dp))

        // 1. Header (mirrors Reference Screen 2 top bar rhythm)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = "Spending limits & safety rules",
                    style = VetoText.Caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Guardrails",
                    style = VetoText.GreetingTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("rules_screen_title"),
                )
            }

            CircleIconActionButton(
                icon = VetoIcons.Plus,
                contentDescription = "Add whitelisted domain",
                onClick = { showAddDomainSheet = true },
                containerColor = VetoColors.CardSurface,
                iconTint = VetoColors.InkPrimary,
                modifier = Modifier.testTag("rules_add_domain_top"),
            )
        }

        Spacer(Modifier.height(16.dp))

        // 2. Segmented Control ("Limits" | "Whitelist")
        VetoSegmentedControl(
            items = RulesSubTab.entries,
            selectedItem = selectedSubTab,
            labelProvider = { it.label },
            onSelectItem = { selectedSubTab = it },
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        // 3. Tab Content
        val reducedMotion = LocalReducedMotion.current
        AnimatedContent(
            targetState = selectedSubTab,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(80)) togetherWith fadeOut(tween(80))
                } else {
                    val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                    (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { (it / 6) * dir } +
                        fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { -(it / 8) * dir } +
                            fadeOut(tween(180)))
                }
            },
            label = "rulesSubTab",
            modifier = Modifier.weight(1f),
        ) { tab ->
            when (tab) {
                RulesSubTab.LIMITS -> LimitsTabContent(
                    uiState = uiState,
                    onSelectTier = onSelectTier,
                    onSelectStop = handleSelectStop,
                    onAdvanceTier = onAdvanceTier,
                    onUpdateRules = onUpdateRules,
                    onOpenWhitelistTab = { selectedSubTab = RulesSubTab.WHITELIST },
                    onToggleWhitelistEnforced = onToggleWhitelistEnforced,
                    onToggleBiometric = onToggleBiometric,
                    onToggleLiveStream = onToggleLiveStream,
                    onToggleFreeze = handleFreezeToggle,
                    onTriggerDemoAlert = onTriggerDemoAlert,
                )

                RulesSubTab.WHITELIST -> WhitelistTabContent(
                    rules = uiState.rules,
                    onToggleWhitelistEnforced = onToggleWhitelistEnforced,
                    onRemoveDomain = onRemoveDomain,
                    onOpenAddDomain = { showAddDomainSheet = true },
                )
            }
        }
    }

    AddDomainSheet(
        visible = showAddDomainSheet,
        existingDomains = uiState.rules.whitelist,
        onAddDomain = onAddDomain,
        onDismiss = { showAddDomainSheet = false },
        onSubmitAsync = onAddDomainAsync,
    )

    BiometricUnfreezeSheet(
        visible = showBiometricUnfreeze && uiState.pulse.frozen,
        agentsToResume = uiState.agents.count { it.enabled },
        totalAgents = uiState.agents.size,
        onConfirmUnfreeze = onUnfreezeVault,
        onDismiss = {
            showBiometricUnfreeze = false
            pendingTierAfterUnfreeze = null
        },
        liveSigningMode = !uiState.demoMode,
        biometricAvailable = uiState.biometricCapability == BiometricCapability.AVAILABLE,
    )
}

@Composable
private fun LimitsTabContent(
    uiState: VetoUiState,
    onSelectTier: (GuardrailTier) -> Unit,
    onSelectStop: (Int) -> Unit,
    onAdvanceTier: () -> Unit,
    onUpdateRules: (GlobalRules) -> Unit,
    onOpenWhitelistTab: () -> Unit,
    onToggleWhitelistEnforced: () -> Unit,
    onToggleBiometric: () -> Unit,
    onToggleLiveStream: () -> Unit,
    onToggleFreeze: () -> Unit,
    onTriggerDemoAlert: () -> Unit,
) {
    val rules = uiState.rules
    val tier = uiState.selectedGuardrailTier
    val currentStop = if (uiState.pulse.frozen) 0 else tier.stepNumber

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val compact = maxWidth < 340.dp
        val circleSize = if (compact) 52.dp else 60.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 18.dp),
        ) {
            Spacer(Modifier.height(14.dp))

            // Iconic 270° Draggable Radial Guardrail Gauge
            RadialGuardGauge(
                currentTier = tier,
                onSelectTier = { target -> onSelectStop(target.stepNumber) },
                frozen = uiState.pulse.frozen,
                onFreezeClick = onToggleFreeze,
                onDragToStop = onSelectStop,
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .testTag("radial_guard_gauge"),
            )

            Spacer(Modifier.height(6.dp))

            // Synced 5-Stop Horizontal Guardrail Posture Slider (Frozen .. High Flow)
            VetoCardSurface(
                cornerRadius = 22.dp,
                elevation = 3.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Guardrail Level",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.InkPrimary,
                        )
                        Text(
                            text = if (uiState.pulse.frozen) {
                                "Frozen · $0/day"
                            } else {
                                "${tier.title} · ${tier.dailyBudget.format(showCents = false)}/day"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (uiState.pulse.frozen) VetoColors.FrozenAccent else VetoColors.OrangeAccent,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    GuardrailPostureSlider(
                        currentStop = currentStop,
                        onSelectStop = onSelectStop,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Quick Actions Row (mirrors Reference Screen 2!)
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = "Safety Controls",
                    style = VetoText.SectionTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    QuickActionCircleItem(
                        label = "Whitelist",
                        icon = VetoIcons.Globe,
                        iconTint = if (rules.whitelistEnforced) VetoColors.InkPrimary else VetoColors.InkMuted,
                        selected = rules.whitelistEnforced,
                        circleSize = circleSize,
                        onClick = onToggleWhitelistEnforced,
                        modifier = Modifier.weight(1f).testTag("rules_quick_whitelist"),
                    )
                    QuickActionCircleItem(
                        label = "Biometric",
                        icon = VetoIcons.Fingerprint,
                        iconTint = if (uiState.biometricGateEnabled) VetoColors.InkPrimary else VetoColors.InkMuted,
                        selected = uiState.biometricGateEnabled,
                        circleSize = circleSize,
                        onClick = onToggleBiometric,
                        modifier = Modifier.weight(1f).testTag("rules_quick_biometric"),
                    )
                    QuickActionCircleItem(
                        label = "Stream",
                        icon = VetoIcons.PulseActivity,
                        iconTint = if (uiState.liveStreamEnabled) VetoColors.SuccessGreen else VetoColors.InkMuted,
                        selected = uiState.liveStreamEnabled,
                        circleSize = circleSize,
                        onClick = onToggleLiveStream,
                        modifier = Modifier.weight(1f).testTag("rules_quick_stream"),
                    )
                    QuickActionCircleItem(
                        label = if (uiState.pulse.frozen) "Frozen" else "Freeze",
                        icon = VetoIcons.PowerKill,
                        iconTint = if (uiState.pulse.frozen) VetoColors.FrozenAccent else VetoColors.DangerRed,
                        selected = uiState.pulse.frozen,
                        circleSize = circleSize,
                        onClick = onToggleFreeze,
                        modifier = Modifier.weight(1f).testTag("rules_quick_freeze"),
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // Fine-grained Guardrail Limits Card
            VetoCardSurface(
                cornerRadius = 26.dp,
                elevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Spending Limits", style = VetoText.CardTitle)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Auto-approve ≤ per-payment cap ≤ daily budget",
                        style = VetoText.Caption,
                    )
                    Spacer(Modifier.height(12.dp))

                    LimitStepperRow(
                        label = "Auto-Approve Below",
                        subtitle = "Instant x402 pass",
                        valueText = rules.autoApproveBelow.format(),
                        canDecrement = rules.autoApproveBelow.micro > 0L,
                        canIncrement = rules.autoApproveBelow.micro < rules.perTxCap.micro,
                        onDecrement = {
                            val step = if (rules.autoApproveBelow.micro > 50_000L) 50_000L else 10_000L
                            val next = (rules.autoApproveBelow.micro - step).coerceAtLeast(0L)
                            if (next != rules.autoApproveBelow.micro) {
                                onUpdateRules(rules.copy(autoApproveBelow = Usdc(next)))
                            }
                        },
                        onIncrement = {
                            val step = if (rules.autoApproveBelow.micro < 50_000L) 10_000L else 50_000L
                            val next = (rules.autoApproveBelow.micro + step).coerceAtMost(rules.perTxCap.micro)
                            if (next != rules.autoApproveBelow.micro) {
                                onUpdateRules(rules.copy(autoApproveBelow = Usdc(next)))
                            }
                        },
                        tagPrefix = "auto_approve",
                    )

                    HorizontalDivider(
                        color = VetoColors.DividerHairline,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )

                    LimitStepperRow(
                        label = "Per-Transaction Cap",
                        subtitle = "Biometric hard ceiling",
                        valueText = rules.perTxCap.format(),
                        canDecrement = rules.perTxCap.micro > rules.autoApproveBelow.micro,
                        canIncrement = rules.perTxCap.micro < rules.dailyBudget.micro,
                        onDecrement = {
                            val next = (rules.perTxCap.micro - 250_000L).coerceAtLeast(rules.autoApproveBelow.micro)
                            if (next != rules.perTxCap.micro) {
                                onUpdateRules(rules.copy(perTxCap = Usdc(next)))
                            }
                        },
                        onIncrement = {
                            val next = (rules.perTxCap.micro + 250_000L).coerceAtMost(rules.dailyBudget.micro)
                            if (next != rules.perTxCap.micro) {
                                onUpdateRules(rules.copy(perTxCap = Usdc(next)))
                            }
                        },
                        tagPrefix = "per_tx_cap",
                    )

                    HorizontalDivider(
                        color = VetoColors.DividerHairline,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )

                    LimitStepperRow(
                        label = "Daily Budget",
                        subtitle = "Rolling 24h ceiling",
                        valueText = rules.dailyBudget.format(),
                        canDecrement = rules.dailyBudget.micro > 1_000_000L,
                        canIncrement = rules.dailyBudget.micro < 100_000_000L,
                        onDecrement = {
                            val next = (rules.dailyBudget.micro - 1_000_000L).coerceAtLeast(1_000_000L)
                            if (next != rules.dailyBudget.micro) {
                                onUpdateRules(rules.copy(dailyBudget = Usdc(next)))
                            }
                        },
                        onIncrement = {
                            val next = (rules.dailyBudget.micro + 1_000_000L).coerceAtMost(100_000_000L)
                            if (next != rules.dailyBudget.micro) {
                                onUpdateRules(rules.copy(dailyBudget = Usdc(next)))
                            }
                        },
                        tagPrefix = "daily_budget",
                    )

                    HorizontalDivider(
                        color = VetoColors.DividerHairline,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )

                    LimitStepperRow(
                        label = "Velocity Brake",
                        subtitle = "Auto-pause tripwire",
                        valueText = "${rules.velocityPerMinute}/min",
                        canDecrement = rules.velocityPerMinute > 5,
                        canIncrement = rules.velocityPerMinute < 100,
                        onDecrement = {
                            val next = (rules.velocityPerMinute - 5).coerceAtLeast(5)
                            if (next != rules.velocityPerMinute) {
                                onUpdateRules(rules.copy(velocityPerMinute = next))
                            }
                        },
                        onIncrement = {
                            val next = (rules.velocityPerMinute + 5).coerceAtMost(100)
                            if (next != rules.velocityPerMinute) {
                                onUpdateRules(rules.copy(velocityPerMinute = next))
                            }
                        },
                        tagPrefix = "velocity",
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Bottom Morphing Sync Policy Card (Persimmon Orange -> Sage Green Circle Checkmark over 0.6s)
            VetoCardSurface(
                cornerRadius = 26.dp,
                elevation = 3.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Sync Policy to Fleet",
                                style = VetoText.CardTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Applies active rules to ${uiState.agents.size} agent${if (uiState.agents.size == 1) "" else "s"}",
                                style = VetoText.Caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircleIconActionButton(
                                icon = VetoIcons.Globe,
                                contentDescription = "Open domain whitelist",
                                onClick = onOpenWhitelistTab,
                                size = 38.dp,
                                iconSize = 17.dp,
                                containerColor = VetoColors.SoftChipBg,
                                iconTint = VetoColors.InkPrimary,
                                elevation = 0.dp,
                            )
                            CircleIconActionButton(
                                icon = VetoIcons.Bell,
                                contentDescription = "Test guardrail alert",
                                onClick = onTriggerDemoAlert,
                                size = 38.dp,
                                iconSize = 17.dp,
                                containerColor = VetoColors.SoftChipBg,
                                iconTint = VetoColors.InkPrimary,
                                elevation = 0.dp,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    val matchesTierPreset =
                        rules.autoApproveBelow == tier.autoApproveBelow &&
                            rules.perTxCap == tier.perTxCap &&
                            rules.dailyBudget == tier.dailyBudget &&
                            rules.velocityPerMinute == tier.velocityPerMinute
                    VetoMorphingActionButton(
                        label = if (matchesTierPreset) "Apply ${tier.title} Rules" else "Apply Custom Rules",
                        leadingIcon = VetoIcons.ShieldRules,
                        completedAnnouncement = if (matchesTierPreset) "${tier.title} rules synced" else "Custom rules synced",
                        testTagName = "rules_sync_morph_button",
                        onClick = { onUpdateRules(rules) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LimitStepperRow(
    label: String,
    subtitle: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    tagPrefix: String,
    canDecrement: Boolean = true,
    canIncrement: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = label,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = VetoColors.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = VetoText.Micro,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            UnstyledButton(
                enabled = canDecrement,
                onClick = onDecrement,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (canDecrement) VetoColors.SoftChipBg else VetoColors.SoftChipBg.copy(alpha = 0.45f))
                    .testTag("${tagPrefix}_dec"),
            ) {
                Text(
                    text = "−",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (canDecrement) VetoColors.InkPrimary else VetoColors.InkSubtle,
                )
            }

            Text(
                text = valueText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = VetoColors.InkPrimary,
                style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                maxLines = 1,
                modifier = Modifier.testTag("${tagPrefix}_value"),
            )

            UnstyledButton(
                enabled = canIncrement,
                onClick = onIncrement,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (canIncrement) VetoColors.InkPrimary else VetoColors.InkSubtle)
                    .testTag("${tagPrefix}_inc"),
            ) {
                Icon(
                    imageVector = VetoIcons.Plus,
                    contentDescription = "Increase $label",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun WhitelistTabContent(
    rules: GlobalRules,
    onToggleWhitelistEnforced: () -> Unit,
    onRemoveDomain: (String) -> Unit,
    onOpenAddDomain: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 18.dp),
    ) {
        VetoCardSurface(cornerRadius = 26.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Enforce Domain Whitelist", style = VetoText.CardTitle)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Blocks payments to unapproved services",
                        style = VetoText.Caption,
                        maxLines = 2,
                    )
                }
                VetoTogglePill(
                    checked = rules.whitelistEnforced,
                    onToggle = onToggleWhitelistEnforced,
                    contentDescription = "Enforce whitelist",
                    modifier = Modifier.testTag("whitelist_enforced_toggle"),
                )
            }
        }

        VetoCardSurface(cornerRadius = 26.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Approved Services (${rules.whitelist.size})",
                    style = VetoText.CardTitle,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Only these trusted API domains can receive agent payments",
                    style = VetoText.Caption,
                )
                Spacer(Modifier.height(12.dp))

                if (rules.whitelist.isEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(VetoColors.SoftChipBg)
                            .padding(12.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(VetoColors.AlertTintBg),
                        ) {
                            Icon(
                                imageVector = VetoIcons.Globe,
                                contentDescription = null,
                                tint = VetoColors.OrangeAccent,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "No approved services yet. Add trusted API domains below.",
                            style = VetoText.Caption,
                        )
                    }
                } else {
                    rules.whitelist.forEachIndexed { idx, domain ->
                        if (idx > 0) {
                            HorizontalDivider(
                                color = VetoColors.DividerHairline,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = domain,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = VetoColors.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Verified API host",
                                    style = VetoText.Micro,
                                    maxLines = 1,
                                )
                            }
                            CircleIconActionButton(
                                icon = VetoIcons.CancelCircle,
                                contentDescription = "Remove $domain",
                                onClick = { onRemoveDomain(domain) },
                                size = 34.dp,
                                iconSize = 16.dp,
                                containerColor = VetoColors.SoftChipBg,
                                iconTint = VetoColors.DangerRed,
                                elevation = 0.dp,
                                modifier = Modifier.testTag("remove_domain_$domain"),
                            )
                        }
                    }
                }
            }
        }

        UnstyledButton(
            onClick = onOpenAddDomain,
            contentPadding = PaddingValues(vertical = 15.dp, horizontal = 18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(VetoColors.InkPrimary)
                .testTag("whitelist_add_button"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(VetoColors.OrangeAccent),
                ) {
                    Icon(
                        imageVector = VetoIcons.Plus,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Add Whitelisted Domain",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}
