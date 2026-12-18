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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.veto.model.Agent
import com.example.veto.model.AgentsSubTab
import com.example.veto.model.GuardrailTier
import com.example.veto.model.PaymentKind
import com.example.veto.state.VetoUiState
import com.example.veto.ui.components.ActivityCalendarDotGridCard
import com.example.veto.ui.components.AgentDetailSheet
import com.example.veto.ui.components.BudgetRingBadge
import com.example.veto.ui.components.CircleIconActionButton
import com.example.veto.ui.components.CreateAgentSheet
import com.example.veto.ui.components.DotMatrixSpendChart
import com.example.veto.ui.components.LocalReducedMotion
import com.example.veto.ui.components.PulsingLiveDot
import com.example.veto.ui.components.StatusBadgePill
import com.example.veto.ui.components.VetoCardSurface
import com.example.veto.ui.components.VetoSegmentedControl
import com.example.veto.ui.components.VetoTogglePill
import com.example.veto.ui.icons.VetoIcons
import com.example.veto.ui.theme.VetoColors
import com.example.veto.ui.theme.VetoText
import com.example.veto.web3.ArcConfig
import kotlin.math.roundToInt

@Composable
fun AgentsScreen(
    uiState: VetoUiState,
    onToggleAgent: (String, Boolean) -> Unit,
    onCreateAgent: (String, String, GuardrailTier) -> Unit,
    onRemoveAgent: (String) -> Unit,
    onSimulateBurst: (String) -> Unit,
    onTriggerAlert: (String) -> Unit,
    modifier: Modifier = Modifier,
    onCreateAgentAsync: (suspend (String, String, GuardrailTier) -> Result<String>)? = null,
    onCopyText: (String) -> Unit = {},
) {
    var selectedSubTab by remember { mutableStateOf(AgentsSubTab.FLEET) }
    var showCreateSheet by remember { mutableStateOf(false) }
    var inspectingAgentAddress by remember { mutableStateOf<String?>(null) }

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

        // 1. Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = "${uiState.pulse.liveAgents} active · ${uiState.agents.size} registered",
                    style = VetoText.Caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Agent Fleet",
                    style = VetoText.GreetingTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("agents_screen_title"),
                )
            }

            CircleIconActionButton(
                icon = VetoIcons.Plus,
                contentDescription = "Deploy new agent",
                onClick = { showCreateSheet = true },
                containerColor = VetoColors.InkPrimary,
                iconTint = Color.White,
                modifier = Modifier.testTag("agents_add_button"),
            )
        }

        Spacer(Modifier.height(16.dp))

        // 2. Segmented Control ("Fleet" | "Activity")
        VetoSegmentedControl(
            items = AgentsSubTab.entries,
            selectedItem = selectedSubTab,
            labelProvider = { it.label },
            onSelectItem = { selectedSubTab = it },
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        // 3. Content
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
            label = "agentsSubTab",
            modifier = Modifier.weight(1f),
        ) { tab ->
            when (tab) {
                AgentsSubTab.FLEET -> FleetListContent(
                    uiState = uiState,
                    onToggleAgent = onToggleAgent,
                    onInspectAgent = { inspectingAgentAddress = it.address },
                    onSimulateBurst = onSimulateBurst,
                )

                AgentsSubTab.ACTIVITY -> FleetActivityContent(
                    uiState = uiState,
                    onCopyText = onCopyText,
                )
            }
        }
    }

    CreateAgentSheet(
        visible = showCreateSheet,
        onDismiss = { showCreateSheet = false },
        onCreateAgent = onCreateAgent,
        existingAgentNames = uiState.agents.map { it.name }.toSet(),
        onSubmitAsync = onCreateAgentAsync,
    )

    val inspectedAgent = uiState.agents.firstOrNull { it.address.equals(inspectingAgentAddress, ignoreCase = true) }
    AgentDetailSheet(
        agent = inspectedAgent,
        vaultFrozen = uiState.pulse.frozen,
        onToggleEnabled = onToggleAgent,
        onSimulateBurst = onSimulateBurst,
        onTriggerAlert = onTriggerAlert,
        onRemoveAgent = onRemoveAgent,
        onDismiss = { inspectingAgentAddress = null },
    )
}

@Composable
private fun FleetListContent(
    uiState: VetoUiState,
    onToggleAgent: (String, Boolean) -> Unit,
    onInspectAgent: (Agent) -> Unit,
    onSimulateBurst: (String) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 18.dp),
    ) {
        // Overview 2-column Bento Row with warm tactile icon badges
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            VetoCardSurface(cornerRadius = 24.dp, modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Live Nodes", style = VetoText.Caption, maxLines = 1)
                        PulsingLiveDot(
                            color = if (uiState.pulse.frozen) VetoColors.FrozenAccent else VetoColors.SuccessGreen,
                            active = !uiState.pulse.frozen && uiState.pulse.liveAgents > 0,
                            size = 6.5.dp,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${uiState.pulse.liveAgents} / ${uiState.agents.size}",
                        style = VetoText.DisplayAmount.copy(fontSize = 22.sp),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (uiState.pulse.frozen) "Vault frozen" else "Protected agent wallets",
                        style = VetoText.Micro,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            VetoCardSurface(cornerRadius = 24.dp, modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("x402 Calls", style = VetoText.Caption, maxLines = 1)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(VetoColors.AlertTintBg),
                        ) {
                            Icon(
                                imageVector = VetoIcons.LightningFilled,
                                contentDescription = null,
                                tint = VetoColors.OrangeAccent,
                                modifier = Modifier.size(11.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${uiState.totalCallsToday}",
                        style = VetoText.DisplayAmount.copy(fontSize = 22.sp),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${uiState.pulse.spentToday.format()} USDC today",
                        style = VetoText.Micro,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (uiState.agents.isEmpty()) {
            VetoCardSurface(cornerRadius = 26.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(18.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(VetoColors.AlertTintBg),
                    ) {
                        Icon(
                            imageVector = VetoIcons.AgentsFleet,
                            contentDescription = null,
                            tint = VetoColors.OrangeAccent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("No agents deployed", style = VetoText.CardTitle)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Tap the + button above to register an AI agent wallet on Arc Testnet.",
                            style = VetoText.Caption,
                        )
                    }
                }
            }
        } else {
            uiState.agents.forEach { agent ->
                AgentFleetCard(
                    agent = agent,
                    vaultFrozen = uiState.pulse.frozen,
                    onToggle = { onToggleAgent(agent.address, !agent.enabled) },
                    onInspect = { onInspectAgent(agent) },
                    onBurst = { onSimulateBurst(agent.address) },
                )
            }
        }
    }
}

@Composable
private fun AgentFleetCard(
    agent: Agent,
    vaultFrozen: Boolean,
    onToggle: () -> Unit,
    onInspect: () -> Unit,
    onBurst: () -> Unit,
) {
    val pct = (agent.budgetFraction * 100f).roundToInt()

    VetoCardSurface(
        cornerRadius = 26.dp,
        elevation = 4.dp,
        onClick = onInspect,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("agent_card_${agent.name}"),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = agent.name,
                            style = VetoText.CardTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(8.dp))
                        StatusBadgePill(status = agent.status)
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${agent.roleTag} · ${ArcConfig.shortenAddress(agent.address)}",
                        style = VetoText.Caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                VetoTogglePill(
                    checked = agent.enabled && !vaultFrozen,
                    onToggle = onToggle,
                    contentDescription = "Toggle ${agent.name}",
                    modifier = Modifier.testTag("agent_toggle_${agent.name}"),
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                BudgetRingBadge(
                    fraction = agent.budgetFraction,
                    centerLabel = "$pct%",
                    accentColor = when {
                        vaultFrozen -> VetoColors.FrozenAccent
                        pct >= 85 -> VetoColors.DangerRed
                        else -> VetoColors.OrangeAccent
                    },
                    size = 62.dp,
                )

                Spacer(Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${agent.spentToday.format()} / ${agent.rules.dailyBudget.format(showCents = false)} USDC",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VetoColors.InkPrimary,
                        style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${agent.callsToday} calls · Auto ≤ ${agent.rules.autoApproveBelow.format()} · ${agent.rules.maxPaymentsPerMinute}/min",
                        style = VetoText.Micro,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    DotMatrixSpendChart(
                        values = agent.spendByHour.takeLast(14),
                        rows = 4,
                        modifier = Modifier.height(30.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = VetoColors.DividerHairline, thickness = 1.dp)
            Spacer(Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val topHost = agent.apisPaid.entries.maxByOrNull { it.value.micro }?.key ?: "No API calls yet"
                Text(
                    text = topHost,
                    fontSize = 12.sp,
                    color = VetoColors.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .clip(RoundedCornerShape(17.dp))
                            .background(VetoColors.AlertTintBg)
                            .clickable(onClick = onBurst)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = VetoIcons.LightningFilled,
                            contentDescription = null,
                            tint = VetoColors.OrangeAccent,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Burst",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.OrangeAccent,
                            maxLines = 1,
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(VetoColors.SoftChipBg),
                    ) {
                        Icon(
                            imageVector = VetoIcons.ArrowUpRight,
                            contentDescription = "Inspect ${agent.name}",
                            tint = VetoColors.InkPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FleetActivityContent(
    uiState: VetoUiState,
    onCopyText: (String) -> Unit = {},
) {
    val context = LocalContext.current
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 18.dp),
    ) {
        ActivityCalendarDotGridCard(
            days = uiState.spendHistory,
            title = "Activity Calendar",
            subtitle = "Daily agent spend & call volume",
            testTagPrefix = "activity_calendar",
        )

        VetoCardSurface(cornerRadius = 26.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Recent x402 & Arc Settlements", style = VetoText.CardTitle)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${uiState.pulse.feed.size} events captured · Tap any settled tx to copy hash",
                    style = VetoText.Caption,
                )
                Spacer(Modifier.height(12.dp))

                if (uiState.pulse.feed.isEmpty()) {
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
                                imageVector = VetoIcons.PulseActivity,
                                contentDescription = null,
                                tint = VetoColors.OrangeAccent,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "No events recorded yet",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = VetoColors.InkPrimary,
                            )
                            Text(
                                text = "Approved x402 payments and Arc settlements appear here",
                                style = VetoText.Micro,
                            )
                        }
                    }
                } else {
                    uiState.pulse.feed.take(18).forEachIndexed { idx, item ->
                        if (idx > 0) {
                            HorizontalDivider(
                                color = VetoColors.DividerHairline,
                                thickness = 1.dp,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (!item.txHash.isNullOrBlank()) {
                                        Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("Tx Hash", item.txHash))
                                                onCopyText("Transaction hash")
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
                                    .size(32.dp)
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
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.label,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = VetoColors.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${item.agentName} · ${item.host} · ${formatRelativeAge(item.timestampMs)}",
                                    style = VetoText.Micro,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = item.amount.format(forceFine = item.amount.micro < 10_000L),
                                fontSize = 12.5.sp,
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
}
