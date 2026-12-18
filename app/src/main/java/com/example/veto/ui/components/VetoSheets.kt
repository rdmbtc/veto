package com.example.veto.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.View
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composeunstyled.DragHandle
import com.composeunstyled.DrawerPlacement
import com.composeunstyled.DrawerPresentation
import com.composeunstyled.DrawerSnapPoint
import com.composeunstyled.DrawerSnapPoints
import com.composeunstyled.DrawerValueChange
import com.composeunstyled.Overlay
import com.composeunstyled.Panel
import com.composeunstyled.UnstyledButton
import com.composeunstyled.UnstyledDrawer
import com.composeunstyled.UnstyledDrawerState
import com.composeunstyled.Viewport
import com.example.veto.model.Agent
import com.example.veto.model.GuardrailAlert
import com.example.veto.model.GuardrailTier
import com.example.veto.ui.icons.VetoIcons
import com.example.veto.ui.theme.VetoColors
import com.example.veto.ui.theme.VetoText
import com.example.veto.web3.ArcConfig
import com.example.veto.web3.Domains
import com.example.veto.web3.Usdc
import kotlin.math.roundToInt

private enum class VetoSheetState { Hidden, Expanded }

private class SheetValueHolder<T>(var value: T? = null)

@Composable
fun VetoModalSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    onUnmounted: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    var mounted by remember { mutableStateOf(visible) }
    val currentVisible by rememberUpdatedState(visible)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnUnmounted by rememberUpdatedState(onUnmounted)

    if (!visible && !mounted) return

    DisposableEffect(Unit) {
        onDispose { currentOnUnmounted() }
    }

    val drawerState = remember {
        UnstyledDrawerState(
            initialValue = VetoSheetState.Hidden,
            snapPoints = DrawerSnapPoints {
                VetoSheetState.Hidden at DrawerSnapPoint.Zero
                VetoSheetState.Expanded at DrawerSnapPoint.ContentSize
            },
        )
    }

    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            drawerState.animateTo(VetoSheetState.Expanded)
        } else {
            drawerState.animateTo(VetoSheetState.Hidden)
            mounted = false
        }
    }

    UnstyledDrawer(
        state = drawerState,
        placement = DrawerPlacement.Bottom,
        presentation = DrawerPresentation.Modal,
        // Compose Unstyled 2.11.0's API 34+ predictive-back callback skips onBackInvoked()
        // when onBackStarted() wasn't invoked (e.g. 3-button Back / programmatic Back); we register
        // an unconditional OnBackInvokedCallback on the modal window below instead.
        dismissOnNavigateBack = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
        onDismissed = { change ->
            if (change.reason != DrawerValueChange.Reason.Programmatic) {
                if (currentVisible) {
                    currentOnDismiss()
                } else {
                    mounted = false
                }
            } else if (!currentVisible) {
                mounted = false
            }
        },
        overlay = {
            Overlay(
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x55171719)),
            )
        },
    ) {
        Viewport {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                RegisterModalBackCallback(
                    enabled = visible,
                    onBack = {
                        if (currentVisible) {
                            currentOnDismiss()
                        }
                    },
                )
            }
            Panel(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("veto_modal_panel")
                    .onPreviewKeyEvent { event ->
                        if (currentVisible && event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                            currentOnDismiss()
                            true
                        } else {
                            false
                        }
                    }
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(VetoColors.Canvas)
                    .imePadding()
                    .navigationBarsPadding(),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    DragHandle(
                        modifier = Modifier
                            .padding(bottom = 14.dp)
                            .width(40.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFC9C8C4)),
                    )
                    content()
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun RegisterModalBackCallback(
    enabled: Boolean,
    onBack: () -> Unit,
) {
    val view = LocalView.current
    val currentOnBack by rememberUpdatedState(onBack)

    DisposableEffect(view, enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        val callback = OnBackInvokedCallback { currentOnBack() }
        var registeredDispatcher: OnBackInvokedDispatcher? = null

        fun registerIfNeeded() {
            if (registeredDispatcher != null) return
            val dispatcher = view.findOnBackInvokedDispatcher()
                ?: view.context.findHostActivity()?.window?.onBackInvokedDispatcher
                ?: return
            dispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                callback,
            )
            registeredDispatcher = dispatcher
        }

        registerIfNeeded()
        val attachListener = if (registeredDispatcher == null) {
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    registerIfNeeded()
                }

                override fun onViewDetachedFromWindow(v: View) = Unit
            }.also { view.addOnAttachStateChangeListener(it) }
        } else {
            null
        }

        onDispose {
            if (attachListener != null) {
                view.removeOnAttachStateChangeListener(attachListener)
            }
            registeredDispatcher?.let { dispatcher ->
                runCatching { dispatcher.unregisterOnBackInvokedCallback(callback) }
            }
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

@Composable
fun PulseQuickActionsSheet(
    visible: Boolean,
    onDeployAgent: () -> Unit,
    onTriggerAlert: () -> Unit,
    onSimulateBurst: () -> Unit,
    onTopUpFaucet: () -> Unit,
    onSyncRpc: () -> Unit,
    onDismiss: () -> Unit,
    selectedAgentName: String? = null,
) {
    VetoModalSheet(visible = visible, onDismiss = onDismiss) {
        var actionTriggered by remember { mutableStateOf(false) }
        LaunchedEffect(visible) {
            if (visible) actionTriggered = false
        }
        val enabled = visible && !actionTriggered

        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = "Agent Monitoring Actions", style = VetoText.ScreenTitle)
            Text(
                text = if (selectedAgentName != null) {
                    "Scoped to $selectedAgentName · Protected on Arc"
                } else {
                    "Quick actions · Protected on Arc"
                },
                style = VetoText.Caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))

            SheetActionRow(
                label = "Deploy new AI agent wallet",
                accent = true,
                enabled = enabled,
                tag = "quick_sheet_deploy_agent",
                onClick = {
                    actionTriggered = true
                    onDismiss()
                    onDeployAgent()
                },
            )
            SheetActionRow(
                label = if (selectedAgentName != null) {
                    "Raise Alert for $selectedAgentName ($0.85)"
                } else {
                    "Raise Guardrail Alert ($0.85 Firecrawl)"
                },
                accent = false,
                enabled = enabled,
                tag = "quick_sheet_trigger_alert",
                onClick = {
                    actionTriggered = true
                    onTriggerAlert()
                    onDismiss()
                },
            )
            SheetActionRow(
                label = if (selectedAgentName != null) {
                    "Simulate 24× burst for $selectedAgentName"
                } else {
                    "Simulate x402 nanopayment burst"
                },
                accent = false,
                enabled = enabled,
                tag = "quick_sheet_burst",
                onClick = {
                    actionTriggered = true
                    onSimulateBurst()
                    onDismiss()
                },
            )
            SheetActionRow(
                label = "+10.00 Test USDC faucet drip",
                accent = false,
                enabled = enabled,
                tag = "quick_sheet_faucet",
                onClick = {
                    actionTriggered = true
                    onTopUpFaucet()
                    onDismiss()
                },
            )
            SheetActionRow(
                label = "Refresh vault status",
                accent = false,
                enabled = enabled,
                tag = "quick_sheet_sync_rpc",
                onClick = {
                    actionTriggered = true
                    onSyncRpc()
                    onDismiss()
                },
            )
        }
    }
}

@Composable
fun CreateAgentSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    onCreateAgent: (name: String, roleTag: String, tier: GuardrailTier) -> Unit,
    existingAgentNames: Set<String> = emptySet(),
    onSubmitAsync: (suspend (name: String, roleTag: String, tier: GuardrailTier) -> Result<String>)? = null,
) {
    VetoModalSheet(visible = visible, onDismiss = onDismiss) {
        val scope = rememberCoroutineScope()
        val presets = remember {
            listOf(
                "Research-03" to "Deep Search",
                "ArbBot-04" to "DEX Monitor",
                "Support-05" to "API Ops",
            )
        }
        var agentName by remember { mutableStateOf("Research-03") }
        var roleTag by remember { mutableStateOf("Deep Search") }
        var selectedTier by remember { mutableStateOf(GuardrailTier.BALANCED) }
        var submitState by remember { mutableStateOf<VetoSubmitState>(VetoSubmitState.Idle) }

        LaunchedEffect(visible) {
            if (visible) {
                val unusedPreset = presets.firstOrNull { (name, _) -> name !in existingAgentNames }
                if (unusedPreset != null) {
                    agentName = unusedPreset.first
                    roleTag = unusedPreset.second
                } else {
                    var suffix = existingAgentNames.size + 1
                    while ("Agent-$suffix" in existingAgentNames) suffix++
                    agentName = "Agent-$suffix"
                    roleTag = "Autonomous Agent"
                }
                selectedTier = GuardrailTier.BALANCED
                submitState = VetoSubmitState.Idle
            }
        }
        val interactionsEnabled = visible && submitState !is VetoSubmitState.Pending && submitState !is VetoSubmitState.Success

        Column(modifier = Modifier.fillMaxWidth()) {
            Text(text = "Deploy AI Agent", style = VetoText.ScreenTitle)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Creates a protected wallet for your AI agent with spending guardrails.",
                style = VetoText.Caption,
            )

            Spacer(Modifier.height(14.dp))
            Text("Agent name", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = VetoColors.InkMuted)
            Spacer(Modifier.height(6.dp))
            val cleanName = agentName.trim()
            val triggerDeploy: () -> Unit = {
                if (interactionsEnabled && cleanName.isNotEmpty()) {
                    if (onSubmitAsync != null) {
                        submitState = VetoSubmitState.Pending("Deploying $cleanName…")
                        scope.launch {
                            val result = onSubmitAsync(cleanName, roleTag, selectedTier)
                            result.onSuccess { msg ->
                                submitState = VetoSubmitState.Success(msg, buttonLabel = "Deployed")
                                onDismiss()
                            }.onFailure { err ->
                                submitState = VetoSubmitState.Error(
                                    message = err.message?.takeIf { it.isNotBlank() } ?: "Could not deploy agent. Try again.",
                                    retryLabel = "Retry Deploy",
                                )
                            }
                        }
                    } else {
                        submitState = VetoSubmitState.Success("Deployed $cleanName", buttonLabel = "Deployed")
                        onCreateAgent(cleanName, roleTag, selectedTier)
                        onDismiss()
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VetoColors.CardSurface)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = agentName,
                    onValueChange = {
                        if (interactionsEnabled) {
                            agentName = it.takeSafeCodePoints(32)
                            if (submitState is VetoSubmitState.Error) submitState = VetoSubmitState.Idle
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { triggerDeploy() }),
                    textStyle = VetoText.BodyMedium.copy(fontSize = 14.5.sp, color = VetoColors.InkPrimary),
                    cursorBrush = SolidColor(VetoColors.OrangeAccent),
                    decorationBox = { inner ->
                        if (agentName.isEmpty()) {
                            Text("e.g. Research-03", style = VetoText.Caption, fontSize = 14.5.sp)
                        }
                        inner()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_agent_name_input"),
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(
                    "Research-03" to "Deep Search",
                    "ArbBot-04" to "DEX Monitor",
                    "Support-05" to "API Ops",
                ).forEach { (presetName, presetRole) ->
                    val active = agentName == presetName
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) VetoColors.InkPrimary else VetoColors.CardSurface)
                            .clickable(enabled = interactionsEnabled) {
                                agentName = presetName
                                roleTag = presetRole
                                if (submitState is VetoSubmitState.Error) submitState = VetoSubmitState.Idle
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = presetName,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (active) Color.White else VetoColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("Initial guardrail posture", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = VetoColors.InkMuted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(GuardrailTier.STRICT, GuardrailTier.BALANCED, GuardrailTier.AUTONOMOUS).forEach { tier ->
                    val active = selectedTier == tier
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (active) VetoColors.OrangeAccent else VetoColors.CardSurface)
                            .clickable(enabled = interactionsEnabled) { selectedTier = tier }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = tier.title,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (active) Color.White else VetoColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            VetoSubmitButton(
                idleLabel = "Deploy ${cleanName.ifEmpty { "Agent" }}",
                state = submitState,
                enabled = interactionsEnabled && cleanName.isNotEmpty(),
                buttonTestTag = "confirm_create_agent_button",
                statusTestTag = "create_agent_submit_status",
                onSubmit = triggerDeploy,
            )
        }
    }
}

@Composable
fun AgentDetailSheet(
    agent: Agent?,
    vaultFrozen: Boolean,
    onToggleEnabled: (String, Boolean) -> Unit,
    onSimulateBurst: (String) -> Unit,
    onTriggerAlert: (String) -> Unit,
    onRemoveAgent: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val holder = remember { SheetValueHolder<Agent>() }
    val displayed = agent ?: holder.value
    SideEffect {
        if (agent != null) holder.value = agent
    }

    VetoModalSheet(
        visible = agent != null,
        onDismiss = onDismiss,
        onUnmounted = { holder.value = null },
    ) {
        if (displayed != null) {
            val interactionsEnabled = agent != null
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = displayed.name,
                            style = VetoText.ScreenTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${displayed.roleTag} · ${ArcConfig.shortenAddress(displayed.address)}",
                            style = VetoText.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    StatusBadgePill(status = displayed.status)
                }

                Spacer(Modifier.height(14.dp))

                // Budget summary row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(VetoColors.CardSurface)
                        .padding(14.dp),
                ) {
                    BudgetRingBadge(
                        fraction = displayed.budgetFraction,
                        centerLabel = "${(displayed.budgetFraction * 100f).roundToInt()}%",
                        accentColor = if (vaultFrozen) VetoColors.FrozenAccent else VetoColors.OrangeAccent,
                        size = 64.dp,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Spent today", style = VetoText.Caption)
                        Text(
                            text = "${displayed.spentToday.format()} / ${displayed.rules.dailyBudget.format()} USDC",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.InkPrimary,
                            style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "${displayed.callsToday} x402 calls · Auto ≤ ${displayed.rules.autoApproveBelow.format()} · ${displayed.rules.maxPaymentsPerMinute}/min",
                            style = VetoText.Micro,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // 4 Quick Action Circles
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    QuickActionCircleItem(
                        label = if (displayed.enabled) "Pause" else "Resume",
                        icon = VetoIcons.HoldPause,
                        iconTint = VetoColors.InkPrimary,
                        selected = !displayed.enabled,
                        circleSize = 54.dp,
                        onClick = {
                            if (interactionsEnabled) onToggleEnabled(displayed.address, !displayed.enabled)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("agent_sheet_toggle"),
                    )
                    QuickActionCircleItem(
                        label = "Burst 24×",
                        icon = VetoIcons.LightningFilled,
                        iconTint = VetoColors.OrangeAccent,
                        selected = false,
                        circleSize = 54.dp,
                        onClick = {
                            if (interactionsEnabled) {
                                onSimulateBurst(displayed.address)
                                onDismiss()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("agent_sheet_burst"),
                    )
                    QuickActionCircleItem(
                        label = "Alert",
                        icon = VetoIcons.Bell,
                        iconTint = VetoColors.InkPrimary,
                        selected = false,
                        circleSize = 54.dp,
                        onClick = {
                            if (interactionsEnabled) {
                                onTriggerAlert(displayed.address)
                                onDismiss()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("agent_sheet_alert"),
                    )
                    QuickActionCircleItem(
                        label = "Remove",
                        icon = VetoIcons.CancelCircle,
                        iconTint = VetoColors.DangerRed,
                        selected = false,
                        circleSize = 54.dp,
                        onClick = {
                            if (interactionsEnabled) {
                                onRemoveAgent(displayed.address)
                                onDismiss()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("agent_sheet_remove"),
                    )
                }

                if (displayed.apisPaid.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(VetoColors.CardSurface)
                            .padding(14.dp),
                    ) {
                        Text(
                            text = "Top x402 APIs Paid",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.InkMuted,
                        )
                        displayed.apisPaid.entries.sortedByDescending { it.value.micro }.forEach { (host, amt) ->
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = host,
                                    fontSize = 12.5.sp,
                                    color = VetoColors.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "${amt.format()} USDC",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = VetoColors.InkPrimary,
                                    style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                UnstyledButton(
                    enabled = interactionsEnabled,
                    onClick = { if (interactionsEnabled) onDismiss() },
                    contentPadding = PaddingValues(vertical = 13.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(VetoColors.InkPrimary),
                ) {
                    Text("Done", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
fun AddDomainSheet(
    visible: Boolean,
    existingDomains: Set<String>,
    onAddDomain: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmitAsync: (suspend (String) -> Result<String>)? = null,
) {
    VetoModalSheet(visible = visible, onDismiss = onDismiss) {
        val scope = rememberCoroutineScope()
        var hostname by remember { mutableStateOf("api.exa.ai") }
        var submitState by remember { mutableStateOf<VetoSubmitState>(VetoSubmitState.Idle) }

        LaunchedEffect(visible) {
            if (visible) {
                val suggestions = listOf("api.exa.ai", "api.openai.com", "api.anthropic.com", "rpc.ankr.com")
                hostname = suggestions.firstOrNull { it !in existingDomains } ?: "api.exa.ai"
                submitState = VetoSubmitState.Idle
            }
        }
        val enabled = visible && submitState !is VetoSubmitState.Pending && submitState !is VetoSubmitState.Success
        val normalized = Domains.normalize(hostname)

        Column(modifier = Modifier.fillMaxWidth()) {
            Text(text = "Whitelist x402 Host", style = VetoText.ScreenTitle)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Allow your AI agents to pay this trusted API service.",
                style = VetoText.Caption,
            )

            val hostValid = Domains.isValidHostname(hostname)
            val triggerWhitelist: () -> Unit = {
                if (enabled && hostValid) {
                    if (onSubmitAsync != null) {
                        submitState = VetoSubmitState.Pending("Whitelisting…")
                        scope.launch {
                            onSubmitAsync(normalized).onSuccess { msg ->
                                submitState = VetoSubmitState.Success(msg, buttonLabel = "Added")
                                onDismiss()
                            }.onFailure { err ->
                                submitState = VetoSubmitState.Error(
                                    message = err.message?.takeIf { it.isNotBlank() } ?: "Failed to whitelist host",
                                    retryLabel = "Retry Whitelist",
                                )
                            }
                        }
                    } else {
                        submitState = VetoSubmitState.Success("Whitelisted $normalized", buttonLabel = "Added")
                        onAddDomain(normalized)
                        onDismiss()
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VetoColors.CardSurface)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = hostname,
                    onValueChange = {
                        if (enabled) {
                            hostname = it.take(64)
                            if (submitState is VetoSubmitState.Error) submitState = VetoSubmitState.Idle
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { triggerWhitelist() }),
                    textStyle = VetoText.BodyMedium.copy(fontSize = 14.5.sp, color = VetoColors.InkPrimary),
                    cursorBrush = SolidColor(VetoColors.OrangeAccent),
                    decorationBox = { inner ->
                        if (hostname.isEmpty()) {
                            Text("e.g. api.exa.ai", style = VetoText.Caption, fontSize = 14.5.sp)
                        }
                        inner()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_domain_input"),
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("api.exa.ai", "api.openai.com", "rpc.ankr.com").forEach { suggestion ->
                    val active = normalized == suggestion
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) VetoColors.InkPrimary else VetoColors.CardSurface)
                            .clickable(enabled = enabled) {
                                hostname = suggestion
                                if (submitState is VetoSubmitState.Error) submitState = VetoSubmitState.Idle
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = suggestion.removePrefix("api."),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (active) Color.White else VetoColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            VetoSubmitButton(
                idleLabel = if (normalized.isNotEmpty()) "Whitelist $normalized" else "Whitelist Domain",
                state = submitState,
                enabled = enabled && hostValid,
                buttonTestTag = "confirm_add_domain_button",
                statusTestTag = "add_domain_submit_status",
                onSubmit = triggerWhitelist,
            )
        }
    }
}

/**
 * Consumer-friendly sheet allowing users to customize their profile display name,
 * powered by [VetoSubmitButton] with inline loading, fixed width, double-click guard, and retry.
 */
@Composable
fun EditDisplayNameSheet(
    visible: Boolean,
    currentName: String,
    onSaveName: suspend (String) -> Result<String>,
    onDismiss: () -> Unit,
) {
    VetoModalSheet(visible = visible, onDismiss = onDismiss) {
        val scope = rememberCoroutineScope()
        val reducedMotion = LocalReducedMotion.current
        var nameInput by remember { mutableStateOf(currentName) }
        var submitState by remember { mutableStateOf<VetoSubmitState>(VetoSubmitState.Idle) }

        LaunchedEffect(visible, currentName) {
            if (visible) {
                nameInput = currentName
                submitState = VetoSubmitState.Idle
            }
        }
        val editable = visible && submitState !is VetoSubmitState.Pending && submitState !is VetoSubmitState.Success

        val triggerSaveName: () -> Unit = {
            if (editable) {
                submitState = VetoSubmitState.Pending("Saving name…")
                scope.launch {
                    val res = onSaveName(nameInput)
                    res.onSuccess { saved ->
                        submitState = VetoSubmitState.Success("Saved as $saved", buttonLabel = "Saved")
                        delay(if (reducedMotion) 80L else 380L)
                        onDismiss()
                    }.onFailure { err ->
                        // Preserve user input and restore retry button
                        submitState = VetoSubmitState.Error(
                            message = err.message?.takeIf { it.isNotBlank() } ?: "Could not save name",
                            retryLabel = "Retry Save",
                        )
                    }
                }
            }
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Edit Your Name",
                style = VetoText.ScreenTitle,
                modifier = Modifier.testTag("edit_name_sheet_title"),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Personalize your Veto profile and dashboard greeting.",
                style = VetoText.Caption,
            )

            Spacer(Modifier.height(14.dp))
            Text("Display name", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = VetoColors.InkMuted)
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VetoColors.CardSurface)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = nameInput,
                    onValueChange = {
                        if (editable) {
                            nameInput = it.takeSafeCodePoints(28)
                            if (submitState is VetoSubmitState.Error) submitState = VetoSubmitState.Idle
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { triggerSaveName() }),
                    textStyle = VetoText.BodyMedium.copy(fontSize = 15.sp, color = VetoColors.InkPrimary),
                    cursorBrush = SolidColor(VetoColors.OrangeAccent),
                    decorationBox = { inner ->
                        if (nameInput.isEmpty()) {
                            Text("Enter your name", style = VetoText.Caption, fontSize = 15.sp)
                        }
                        inner()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_name_input"),
                )
            }

            Spacer(Modifier.height(16.dp))
            VetoSubmitButton(
                idleLabel = "Save Name",
                state = submitState,
                enabled = editable,
                buttonTestTag = "confirm_edit_name_button",
                statusTestTag = "edit_name_status",
                onSubmit = triggerSaveName,
            )
        }
    }
}

enum class VaultTransferMode(val title: String) {
    DEPOSIT("Deposit USDC"),
    WITHDRAW("Withdraw USDC"),
}

@Composable
fun VaultTransferSheet(
    mode: VaultTransferMode?,
    vaultBalance: Usdc,
    frozen: Boolean,
    onDeposit: (Usdc) -> Unit,
    onWithdraw: (Usdc) -> Unit,
    onDismiss: () -> Unit,
    ownerUsdcBalance: Usdc? = null,
    liveSigningMode: Boolean = !ArcConfig.DEMO_MODE,
) {
    val holder = remember { SheetValueHolder<VaultTransferMode>() }
    val displayedMode = mode ?: holder.value
    SideEffect {
        if (mode != null) holder.value = mode
    }

    VetoModalSheet(
        visible = mode != null,
        onDismiss = onDismiss,
        onUnmounted = { holder.value = null },
    ) {
        if (displayedMode != null) {
            var selectedMicro by remember { mutableLongStateOf(10_000_000L) }
            var submitted by remember { mutableStateOf(false) }

            LaunchedEffect(mode) {
                if (mode != null) {
                    selectedMicro = if (mode == VaultTransferMode.WITHDRAW) {
                        minOf(10_000_000L, vaultBalance.micro)
                    } else {
                        10_000_000L
                    }
                    submitted = false
                }
            }
            val interactionsEnabled = mode != null && !submitted
            val presets = if (displayedMode == VaultTransferMode.DEPOSIT) {
                listOf(Usdc.fromDollars("5"), Usdc.fromDollars("10"), Usdc.fromDollars("25"), Usdc.fromDollars("50"))
            } else {
                listOf(
                    Usdc.fromDollars("5"),
                    Usdc.fromDollars("10"),
                    Usdc(vaultBalance.micro / 2L),
                    vaultBalance,
                ).filter { it.micro in 1L..vaultBalance.micro }.distinct()
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(text = displayedMode.title, style = VetoText.ScreenTitle)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        displayedMode == VaultTransferMode.WITHDRAW && frozen ->
                            "Vault is frozen · Your funds stay withdrawable anytime."
                        displayedMode == VaultTransferMode.DEPOSIT && liveSigningMode ->
                            "Adds USDC from your wallet into your protected agent vault."
                        else -> "Current vault balance: ${vaultBalance.format()} USDC"
                    },
                    style = VetoText.Caption,
                )

                Spacer(Modifier.height(14.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(VetoColors.CardSurface)
                        .padding(14.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Protected Vault", style = VetoText.Caption)
                        Text(
                            text = "Arc Network",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = VetoColors.InkPrimary,
                        )
                    }
                    if (displayedMode == VaultTransferMode.DEPOSIT && ownerUsdcBalance != null) {
                        HorizontalDivider(color = VetoColors.DividerHairline, thickness = 1.dp)
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Owner wallet USDC", style = VetoText.Caption)
                            Text(
                                text = "${ownerUsdcBalance.format()} USDC",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = VetoColors.InkPrimary,
                                style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                            )
                        }
                    }
                    HorizontalDivider(color = VetoColors.DividerHairline, thickness = 1.dp)
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Selected amount", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "${Usdc(selectedMicro).format()} USDC",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.InkPrimary,
                            style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                if (presets.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        presets.forEach { preset ->
                            val active = selectedMicro == preset.micro
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (active) VetoColors.OrangeAccent else VetoColors.CardSurface)
                                    .clickable(enabled = interactionsEnabled) { selectedMicro = preset.micro }
                                    .padding(horizontal = 6.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = preset.format(showCents = preset.micro % 1_000_000L != 0L),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) Color.White else VetoColors.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else if (displayedMode == VaultTransferMode.WITHDRAW) {
                    Text(
                        text = "Vault balance is $0.00 · Top up with Test USDC or Deposit first.",
                        style = VetoText.Caption,
                        color = VetoColors.InkMuted,
                    )
                }

                Spacer(Modifier.height(18.dp))
                UnstyledButton(
                    enabled = interactionsEnabled && selectedMicro > 0L,
                    onClick = {
                        if (interactionsEnabled && selectedMicro > 0L) {
                            submitted = true
                            val amt = Usdc(selectedMicro)
                            if (displayedMode == VaultTransferMode.DEPOSIT) onDeposit(amt) else onWithdraw(amt)
                            onDismiss()
                        }
                    },
                    contentPadding = PaddingValues(vertical = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(VetoColors.InkPrimary)
                        .testTag("confirm_vault_transfer_button"),
                ) {
                    Text(
                        text = if (displayedMode == VaultTransferMode.DEPOSIT) {
                            "Deposit ${Usdc(selectedMicro).format()} USDC"
                        } else {
                            "Withdraw ${Usdc(selectedMicro).format()} USDC"
                        },
                        color = Color.White,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
fun QrAddressSheet(
    visible: Boolean,
    ownerAddress: String,
    onCopyAddress: () -> Unit,
    onDismiss: () -> Unit,
) {
    VetoModalSheet(visible = visible, onDismiss = onDismiss) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = "Owner Vault Address", style = VetoText.ScreenTitle)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Send ERC-20 USDC on Arc Testnet (Chain ID ${ArcConfig.CHAIN_ID})",
                style = VetoText.Caption,
            )
            Spacer(Modifier.height(16.dp))

            QrCodeMatrixView(content = ownerAddress, size = 188.dp)

            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VetoColors.CardSurface)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(
                    text = ownerAddress,
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = VetoColors.InkPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(16.dp))
            UnstyledButton(
                onClick = {
                    onCopyAddress()
                    onDismiss()
                },
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(VetoColors.InkPrimary),
            ) {
                Text("Copy Owner Address", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/**
 * Owner Biometric / MPC Approval confirmation sheet shown for high-value alerts above per-tx cap
 * when `biometricGateEnabled` is active.
 */
@Composable
fun BiometricApprovalSheet(
    alert: GuardrailAlert?,
    onConfirmApprove: (Long) -> Unit,
    onDismiss: () -> Unit,
    liveSigningMode: Boolean = !ArcConfig.DEMO_MODE,
    biometricAvailable: Boolean = true,
    onVeto: ((Long) -> Unit)? = null,
) {
    val holder = remember { SheetValueHolder<GuardrailAlert>() }
    val displayed = alert ?: holder.value
    SideEffect {
        if (alert != null) holder.value = alert
    }

    VetoModalSheet(
        visible = alert != null,
        onDismiss = onDismiss,
        onUnmounted = { holder.value = null },
    ) {
        if (displayed != null) {
            var submitted by remember(displayed.requestId) { mutableStateOf(false) }
            val enabled = alert != null && !submitted
            val reducedMotion = LocalReducedMotion.current
            val pulseScale = if (reducedMotion) {
                1f
            } else {
                val inf = rememberInfiniteTransition(label = "bioHalo")
                inf.animateFloat(
                    initialValue = 1f,
                    targetValue = 1.28f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1150, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "bioHaloScale",
                ).value
            }
            val outerRingAlpha = if (reducedMotion) 0.16f else (1.32f - pulseScale).coerceIn(0.06f, 0.24f)

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(84.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .graphicsLayer {
                                scaleX = pulseScale * 1.08f
                                scaleY = pulseScale * 1.08f
                            }
                            .clip(CircleShape)
                            .border(1.2.dp, VetoColors.OrangeAccent.copy(alpha = outerRingAlpha), CircleShape),
                    )
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .graphicsLayer {
                                scaleX = pulseScale
                                scaleY = pulseScale
                            }
                            .clip(CircleShape)
                            .background(VetoColors.OrangeAccent.copy(alpha = 0.14f)),
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(VetoColors.AlertTintBg)
                            .border(1.5.dp, VetoColors.OrangeAccent.copy(alpha = 0.42f), CircleShape),
                    ) {
                        Icon(
                            imageVector = VetoIcons.Fingerprint,
                            contentDescription = null,
                            tint = VetoColors.OrangeAccent,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Biometric Owner Approval",
                    style = VetoText.ScreenTitle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("biometric_sheet_title"),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${displayed.agentName} requests ${displayed.amount.format()} USDC to ${displayed.host}",
                    style = VetoText.Caption,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(VetoColors.AlertTintBg)
                        .border(1.dp, VetoColors.AlertBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "${displayed.amount.format()} USDC",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VetoColors.OrangeAccent,
                        style = VetoText.DisplayAmount.copy(fontSize = 20.sp),
                        maxLines = 1,
                    )
                    if (displayed.source == "x402") {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(VetoColors.InkPrimary)
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = "x402",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(VetoColors.CardSurface)
                        .border(1.dp, VetoColors.CardBorder, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                ) {
                    val x402Desc = displayed.description?.takeIf { it.isNotBlank() }
                    if (displayed.source == "x402" && x402Desc != null) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Purchase", style = VetoText.Caption)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = x402Desc,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = VetoColors.InkPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        HorizontalDivider(color = VetoColors.DividerHairline, thickness = 1.dp)
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Guardrail Trigger", style = VetoText.Caption)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = displayed.reason,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = VetoColors.OrangeAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    displayed.payTo?.takeIf { it.isNotBlank() }?.let { merchant ->
                        HorizontalDivider(color = VetoColors.DividerHairline, thickness = 1.dp)
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Recipient", style = VetoText.Caption)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = ArcConfig.shortenAddress(merchant, 8, 6),
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium,
                                color = VetoColors.InkPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                    HorizontalDivider(color = VetoColors.DividerHairline, thickness = 1.dp)
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Verification", style = VetoText.Caption)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (liveSigningMode) {
                                if (biometricAvailable) "Fingerprint / Face & PIN" else "Security PIN"
                            } else {
                                "Demo Mode"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = VetoColors.InkPrimary,
                            maxLines = 1,
                        )
                    }
                    HorizontalDivider(color = VetoColors.DividerHairline, thickness = 1.dp)
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Network", style = VetoText.Caption)
                        Text(
                            text = "Arc Testnet",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = VetoColors.InkPrimary,
                            maxLines = 1,
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                UnstyledButton(
                    enabled = enabled,
                    onClick = {
                        if (enabled) {
                            submitted = true
                            onConfirmApprove(displayed.requestId)
                            onDismiss()
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(VetoColors.InkPrimary)
                        .testTag("confirm_biometric_approve_button"),
                ) {
                    Text(
                        text = "Authenticate & Approve ${displayed.amount.format()}",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onVeto != null) {
                    Spacer(Modifier.height(8.dp))
                    UnstyledButton(
                        enabled = enabled,
                        onClick = {
                            if (enabled) {
                                submitted = true
                                onVeto(displayed.requestId)
                                onDismiss()
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(VetoColors.DangerSoftBg)
                            .testTag("veto_biometric_sheet_button"),
                    ) {
                        Text(
                            text = "Veto Payment",
                            color = VetoColors.DangerInkAA,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Owner Biometric / MPC confirmation sheet shown before calling `unfreezeAll()`
 * when `biometricGateEnabled` is active.
 */
@Composable
fun BiometricUnfreezeSheet(
    visible: Boolean,
    agentsToResume: Int,
    totalAgents: Int,
    onConfirmUnfreeze: () -> Unit,
    onDismiss: () -> Unit,
    liveSigningMode: Boolean = !ArcConfig.DEMO_MODE,
    biometricAvailable: Boolean = true,
) {
    VetoModalSheet(visible = visible, onDismiss = onDismiss) {
        var submitted by remember { mutableStateOf(false) }
        LaunchedEffect(visible) {
            if (visible) submitted = false
        }
        val enabled = visible && !submitted

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(VetoColors.FrozenSoftBg),
            ) {
                Icon(
                    imageVector = VetoIcons.Fingerprint,
                    contentDescription = null,
                    tint = VetoColors.FrozenAccent,
                    modifier = Modifier.size(28.dp),
                )
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "Biometric Vault Unfreeze",
                style = VetoText.ScreenTitle,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("biometric_unfreeze_title"),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Owner verification required to resume autonomous x402 payments.",
                style = VetoText.Caption,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(14.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(VetoColors.CardSurface)
                    .padding(14.dp),
            ) {
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Action", style = VetoText.Caption)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Resume $agentsToResume of $totalAgents agent${if (totalAgents == 1) "" else "s"}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = VetoColors.FrozenAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                HorizontalDivider(color = VetoColors.DividerHairline, thickness = 1.dp)
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Verification", style = VetoText.Caption)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (liveSigningMode) {
                            if (biometricAvailable) "Biometrics & Security PIN" else "Security PIN"
                        } else {
                            "Demo Mode"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = VetoColors.InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                HorizontalDivider(color = VetoColors.DividerHairline, thickness = 1.dp)
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Network", style = VetoText.Caption)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Arc Network",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = VetoColors.InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            UnstyledButton(
                enabled = enabled,
                onClick = {
                    if (enabled) {
                        submitted = true
                        onConfirmUnfreeze()
                        onDismiss()
                    }
                },
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(VetoColors.InkPrimary)
                    .testTag("confirm_biometric_unfreeze_button"),
            ) {
                Text(
                    text = "Authenticate & Unfreeze Vault",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(8.dp))
            UnstyledButton(
                enabled = enabled,
                onClick = {
                    if (enabled) {
                        submitted = true
                        onDismiss()
                    }
                },
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(VetoColors.SoftChipBg)
                    .testTag("cancel_biometric_unfreeze_button"),
            ) {
                Text(
                    text = "Keep Vault Frozen",
                    color = VetoColors.InkPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    label: String,
    accent: Boolean,
    enabled: Boolean,
    tag: String = "",
    onClick: () -> Unit,
) {
    UnstyledButton(
        enabled = enabled,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (accent) VetoColors.InkPrimary else VetoColors.CardSurface)
            .then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = label,
                color = if (accent) Color.White else VetoColors.InkPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = VetoIcons.ChevronRight,
                contentDescription = null,
                tint = if (accent) Color.White else VetoColors.InkMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun String.takeSafeCodePoints(maxCodePoints: Int): String {
    if (maxCodePoints <= 0 || isEmpty()) return ""
    var offset = 0
    var count = 0
    while (offset < length && count < maxCodePoints) {
        offset += Character.charCount(codePointAt(offset))
        count++
    }
    return substring(0, offset)
}
