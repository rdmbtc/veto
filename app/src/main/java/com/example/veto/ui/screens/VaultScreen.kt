package com.example.veto.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composeunstyled.UnstyledButton
import com.example.veto.R
import com.example.veto.model.Network
import com.example.veto.model.SandboxVerdictKind
import com.example.veto.model.VaultSubTab
import com.example.veto.state.VetoUiState
import com.example.veto.ui.components.CircleIconActionButton
import com.example.veto.ui.components.DailyRunwayConcentricGauge
import com.example.veto.ui.components.FrostedGlassPill
import com.example.veto.ui.components.LocalReducedMotion
import com.example.veto.ui.components.QrAddressSheet
import com.example.veto.ui.components.QrCodeMatrixView
import com.example.veto.ui.components.VaultTransferMode
import com.example.veto.ui.components.VaultTransferSheet
import com.example.veto.ui.components.VetoCardSurface
import com.example.veto.ui.components.VetoMorphingActionButton
import com.example.veto.ui.components.VetoSegmentedControl
import com.example.veto.ui.icons.VetoIcons
import com.example.veto.ui.theme.VetoColors
import com.example.veto.ui.theme.VetoText
import com.example.veto.web3.ArcConfig
import com.example.veto.web3.Usdc
import kotlin.math.roundToInt

@Composable
fun VaultScreen(
    uiState: VetoUiState,
    onTopUpTestUsdc: () -> Unit,
    onDeposit: (Usdc) -> Unit,
    onWithdraw: (Usdc) -> Unit,
    onSelectNetwork: (Network) -> Unit,
    onSimulatePayment: (agentAddress: String, host: String, amount: Usdc) -> Unit,
    onSimulateBurst: (agentAddress: String) -> Unit,
    onTriggerDemoAlert: (agentAddress: String) -> Unit,
    onSyncRpc: () -> Unit,
    onCopyAddress: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSetupCircleWallet: () -> Unit = {},
) {
    var selectedSubTab by remember { mutableStateOf(VaultSubTab.VAULT) }
    var transferMode by remember { mutableStateOf<VaultTransferMode?>(null) }
    var showQrSheet by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val copyOwnerAddressDirect: () -> Unit = {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Owner Address", uiState.ownerAddress))
        onCopyAddress("Owner address")
    }
    val topSafeInsets = WindowInsets.statusBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    val horizontalSafeInsets = WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VetoColors.Canvas)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 18.dp),
    ) {
        // 1. Full-Bleed Warm Studio Hero Banner (mirrors Reference Screen 3!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(292.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_hero_vault_capsule),
                contentDescription = "Arc Testnet USDC hardware vault",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            // Light atmospheric top scrim for crisp dark header contrast
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(106.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x99F3F1ED),
                                Color(0x33F3F1ED),
                                Color.Transparent,
                            )
                        )
                    ),
            )

            // Overlay Top Bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(topSafeInsets)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                CircleIconActionButton(
                    icon = VetoIcons.QrCode,
                    contentDescription = "Show owner address QR",
                    onClick = { showQrSheet = true },
                    containerColor = VetoColors.FrostedCircleLight,
                    borderColor = Color.White.copy(alpha = 0.72f),
                    elevation = 2.dp,
                    modifier = Modifier.testTag("vault_qr_button"),
                )

                Text(
                    text = "Arc Vault",
                    style = VetoText.ScreenTitle,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .testTag("vault_screen_title"),
                )

                CircleIconActionButton(
                    icon = VetoIcons.RefreshSync,
                    contentDescription = "Sync Arc Testnet RPC",
                    onClick = onSyncRpc,
                    containerColor = VetoColors.FrostedCircleLight,
                    borderColor = Color.White.copy(alpha = 0.72f),
                    elevation = 2.dp,
                    modifier = Modifier.testTag("vault_sync_button"),
                )
            }

            // Two Floating Frosted Glass Summary Pills ("Arc Testnet" | "$42.80 USDC")
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(horizontalSafeInsets)
                    .padding(start = 16.dp, end = 16.dp, bottom = 34.dp),
            ) {
                FrostedGlassPill(
                    baseColor = VetoColors.FrostedPillWarm,
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(start = 7.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
                    modifier = Modifier
                        .weight(0.45f)
                        .heightIn(min = 46.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.24f)),
                    ) {
                        Icon(
                            imageVector = VetoIcons.VaultWallet,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = uiState.selectedNetwork.title,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }

                FrostedGlassPill(
                    baseColor = VetoColors.FrostedPillDeep,
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(start = 7.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
                    modifier = Modifier
                        .weight(0.55f)
                        .heightIn(min = 46.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f)),
                    ) {
                        Icon(
                            imageVector = VetoIcons.DollarCircle,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    val heroBalance = uiState.effectiveDisplayBalance
                    Text(
                        text = "${heroBalance.format()} USDC",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("vault_hero_balance"),
                    )
                }
            }
        }

        // 2. Overlapping Off-White Bento Sheet (true -22.dp overlap without phantom gap)
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val overlapPx = 22.dp.roundToPx()
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, (placeable.height - overlapPx).coerceAtLeast(0)) {
                        placeable.placeRelative(0, -overlapPx)
                    }
                }
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(VetoColors.Canvas)
                .windowInsetsPadding(horizontalSafeInsets)
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            VetoSegmentedControl(
                items = VaultSubTab.entries,
                selectedItem = selectedSubTab,
                labelProvider = { it.label },
                onSelectItem = { selectedSubTab = it },
            )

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
                label = "vaultSubTab",
            ) { tab ->
                when (tab) {
                    VaultSubTab.VAULT -> VaultWalletBentoContent(
                        uiState = uiState,
                        onOpenQr = { showQrSheet = true },
                        onCopyDirect = copyOwnerAddressDirect,
                        onOpenDeposit = { transferMode = VaultTransferMode.DEPOSIT },
                        onOpenWithdraw = { transferMode = VaultTransferMode.WITHDRAW },
                        onTopUpFaucet = onTopUpTestUsdc,
                        onSelectNetwork = onSelectNetwork,
                        onSetupCircleWallet = onSetupCircleWallet,
                    )

                    VaultSubTab.SANDBOX -> VaultSandboxContent(
                        uiState = uiState,
                        onSimulatePayment = onSimulatePayment,
                        onSimulateBurst = onSimulateBurst,
                        onTriggerDemoAlert = onTriggerDemoAlert,
                        onSyncRpc = onSyncRpc,
                    )
                }
            }
        }
    }

    VaultTransferSheet(
        mode = transferMode,
        vaultBalance = uiState.effectiveVaultBalance,
        frozen = uiState.pulse.frozen,
        ownerUsdcBalance = uiState.rpcSyncInfo.onChainOwnerUsdc,
        liveSigningMode = !uiState.demoMode,
        onDeposit = onDeposit,
        onWithdraw = onWithdraw,
        onDismiss = { transferMode = null },
    )

    QrAddressSheet(
        visible = showQrSheet,
        ownerAddress = uiState.ownerAddress,
        onCopyAddress = copyOwnerAddressDirect,
        onDismiss = { showQrSheet = false },
    )
}

@Composable
private fun VaultWalletBentoContent(
    uiState: VetoUiState,
    onOpenQr: () -> Unit,
    onCopyDirect: () -> Unit,
    onOpenDeposit: () -> Unit,
    onOpenWithdraw: () -> Unit,
    onTopUpFaucet: () -> Unit,
    onSelectNetwork: (Network) -> Unit,
    onSetupCircleWallet: () -> Unit = {},
) {
    val pulse = uiState.pulse
    val remainingUsdc = (pulse.dailyBudget - pulse.spentToday).coerceAtLeastZero()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!uiState.demoMode && uiState.backendState.connected && uiState.backendState.ownerSetupPending) {
            VetoCardSurface(
                cornerRadius = 22.dp,
                containerColor = VetoColors.AlertTintBg,
                borderColor = VetoColors.AlertBorder,
                elevation = 2.dp,
                onClick = onSetupCircleWallet,
                modifier = Modifier.fillMaxWidth().testTag("vault_circle_setup_banner"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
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
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Set Up Wallet PIN",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Create your security PIN to activate your personal vault",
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

        // Row 1: Full-Width Daily Runway Card with 3-Concentric-Ring Radial Gauge (Persimmon / Amber / Sage)
        VetoCardSurface(
            cornerRadius = 26.dp,
            elevation = 4.dp,
            onClick = onOpenDeposit,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("vault_deposit_card"),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Daily Runway", style = VetoText.CardTitle, maxLines = 1)
                        Text(
                            text = "${remainingUsdc.format()} left of ${pulse.dailyBudget.format(showCents = false)} daily cap",
                            style = VetoText.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(VetoColors.InkPrimary)
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = VetoIcons.Plus,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Deposit",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                DailyRunwayConcentricGauge(metrics = uiState.dailyRunwayMetrics)
            }
        }

        // Row 2: Owner Wallet QR + Owner Vault Withdraw (paired cleanly)
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            VetoCardSurface(
                cornerRadius = 26.dp,
                elevation = 4.dp,
                onClick = onOpenQr,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 212.dp)
                    .testTag("vault_owner_qr_card"),
            ) {
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 212.dp)
                        .padding(14.dp),
                ) {
                    Column {
                        Text(
                            text = "Owner QR",
                            style = VetoText.CardTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = ArcConfig.shortenAddress(uiState.ownerAddress),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = VetoColors.InkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        QrCodeMatrixView(content = uiState.ownerAddress, size = 94.dp)
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(14.dp))
                                .background(VetoColors.SoftChipBg)
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = "Expand QR",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = VetoColors.InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(VetoColors.InkPrimary)
                                .clickable(onClick = onCopyDirect)
                                .testTag("vault_copy_address_button"),
                        ) {
                            Icon(
                                imageVector = VetoIcons.Copy,
                                contentDescription = "Copy owner address",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            // Right Column: Stacked Test USDC Top-Up + Withdraw cards matching Owner QR height
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                VetoCardSurface(
                    cornerRadius = 24.dp,
                    elevation = 4.dp,
                    onClick = onTopUpFaucet,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 100.dp)
                        .testTag("vault_faucet_card"),
                ) {
                    Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 100.dp)
                            .padding(14.dp),
                    ) {
                        Column {
                            Text("Test USDC", style = VetoText.CardTitle, maxLines = 1)
                            Text(
                                text = "Instant top-up",
                                style = VetoText.Micro,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(VetoColors.AlertTintBg)
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    text = "+$10",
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
                                    .background(VetoColors.OrangeAccent),
                            ) {
                                Icon(
                                    imageVector = VetoIcons.Plus,
                                    contentDescription = "Add 10 Test USDC",
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }
                }

                VetoCardSurface(
                    cornerRadius = 24.dp,
                    elevation = 4.dp,
                    onClick = onOpenWithdraw,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 100.dp)
                        .testTag("vault_withdraw_card"),
                ) {
                    Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 100.dp)
                            .padding(14.dp),
                    ) {
                        Column {
                            Text("Owner Vault", style = VetoText.CardTitle, maxLines = 1)
                            Text(
                                text = if (pulse.frozen) "Open while frozen" else "Withdraw anytime",
                                style = VetoText.Micro,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (pulse.frozen) VetoColors.FrozenSoftBg else VetoColors.InStockBg)
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    text = "Withdraw",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (pulse.frozen) VetoColors.FrozenAccent else VetoColors.InStockText,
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
                                    contentDescription = "Withdraw USDC",
                                    tint = VetoColors.InkPrimary,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Row 3: Networks Card (Arc Testnet Live | Base Soon | Starknet Soon)
        VetoCardSurface(cornerRadius = 26.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Settlement Networks", style = VetoText.CardTitle)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Arc native gas & ERC-20 USDC share one liquidity pool",
                    style = VetoText.Caption,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Network.entries.forEach { net ->
                        val active = uiState.selectedNetwork == net
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (active) VetoColors.InkPrimary else VetoColors.SoftChipBg)
                                .clickable { onSelectNetwork(net) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = net.title.substringBefore(' '),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) Color.White else VetoColors.InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (net.live) "Live" else "Soon",
                                fontSize = 10.sp,
                                color = if (active) VetoColors.ProgressGreenEnd else VetoColors.InkSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultSandboxContent(
    uiState: VetoUiState,
    onSimulatePayment: (agentAddress: String, host: String, amount: Usdc) -> Unit,
    onSimulateBurst: (agentAddress: String) -> Unit,
    onTriggerDemoAlert: (agentAddress: String) -> Unit,
    onSyncRpc: () -> Unit,
) {
    val firstAgentAddr = uiState.agents.firstOrNull()?.address.orEmpty()
    var selectedAgentAddress by remember(firstAgentAddr) { mutableStateOf(firstAgentAddr) }
    var selectedHost by remember { mutableStateOf("api.firecrawl.dev") }
    var selectedMicro by remember { mutableLongStateOf(850_000L) }

    val activeAgent = uiState.agents.firstOrNull { it.address == selectedAgentAddress } ?: uiState.agents.firstOrNull()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Interactive x402 Sandbox Card
        VetoCardSurface(cornerRadius = 26.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("x402 Guardrail Sandbox", style = VetoText.CardTitle)
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "Test how your spending rules handle an agent payment.",
                    style = VetoText.Caption,
                )

                Spacer(Modifier.height(14.dp))
                Text("Agent", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = VetoColors.InkMuted)
                Spacer(Modifier.height(6.dp))
                if (uiState.agents.isEmpty()) {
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
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(VetoColors.AlertTintBg),
                        ) {
                            Icon(
                                imageVector = VetoIcons.AgentsFleet,
                                contentDescription = null,
                                tint = VetoColors.OrangeAccent,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "No registered agents yet · Deploy one in the Agents tab.",
                            style = VetoText.Caption,
                        )
                    }
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(uiState.agents, key = { it.address }) { ag ->
                            val active = activeAgent?.address == ag.address
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (active) VetoColors.InkPrimary else VetoColors.SoftChipBg)
                                    .clickable { selectedAgentAddress = ag.address }
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                                    .testTag("sandbox_agent_${ag.name}"),
                            ) {
                                Text(
                                    text = ag.name,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (active) Color.White else VetoColors.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Target x402 host", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = VetoColors.InkMuted)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        "api.perplexity.ai" to "Perplexity",
                        "api.firecrawl.dev" to "Firecrawl",
                        "untrusted.xyz" to "Untrusted",
                    ).forEach { (host, shortLabel) ->
                        val active = selectedHost == host
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) VetoColors.InkPrimary else VetoColors.SoftChipBg)
                                .clickable { selectedHost = host }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = shortLabel,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (active) Color.White else VetoColors.InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Payment amount (USDC)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = VetoColors.InkMuted)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        4_000L to "$0.004",
                        150_000L to "$0.15",
                        850_000L to "$0.85",
                        2_500_000L to "$2.50",
                    ).forEach { (micro, label) ->
                        val active = selectedMicro == micro
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) VetoColors.OrangeAccent else VetoColors.SoftChipBg)
                                .clickable { selectedMicro = micro }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) Color.White else VetoColors.InkPrimary,
                                maxLines = 1,
                                style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                VetoMorphingActionButton(
                    label = "Run x402 Simulation",
                    leadingIcon = VetoIcons.Terminal,
                    completedAnnouncement = "Simulation complete",
                    testTagName = "sandbox_run_button",
                    onClick = {
                        onSimulatePayment(
                            activeAgent?.address.orEmpty(),
                            selectedHost,
                            Usdc(selectedMicro),
                        )
                    },
                )

                // Live Sandbox Verdict Box
                uiState.lastSandboxResult?.let { res ->
                    Spacer(Modifier.height(12.dp))
                    val (bg, fg) = when (res.kind) {
                        SandboxVerdictKind.ALLOW -> VetoColors.SuccessSoftBg to VetoColors.SuccessGreen
                        SandboxVerdictKind.NEEDS_APPROVAL -> VetoColors.AlertTintBg to VetoColors.OrangeAccent
                        SandboxVerdictKind.DENY -> VetoColors.DangerSoftBg to VetoColors.DangerRed
                        SandboxVerdictKind.BRAKE -> VetoColors.DangerSoftBg to VetoColors.DangerRed
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(bg)
                            .padding(12.dp)
                            .testTag("sandbox_verdict_card"),
                    ) {
                        Text(
                            text = res.headline,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = fg,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = res.detail,
                            fontSize = 11.5.sp,
                            color = VetoColors.InkPrimary,
                        )
                    }
                }
            }
        }

        // Quick Sandbox Stress Triggers (targets the currently selected Sandbox agent)
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            VetoCardSurface(
                cornerRadius = 24.dp,
                onClick = { activeAgent?.address?.let(onSimulateBurst) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("sandbox_burst_card"),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(VetoColors.AlertTintBg),
                    ) {
                        Icon(
                            imageVector = VetoIcons.LightningFilled,
                            contentDescription = null,
                            tint = VetoColors.OrangeAccent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("x402 Burst", style = VetoText.CardTitle, maxLines = 1)
                    Text("24 rapid calls · brake", style = VetoText.Micro, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            VetoCardSurface(
                cornerRadius = 24.dp,
                onClick = { activeAgent?.address?.let(onTriggerDemoAlert) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("sandbox_alert_card"),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(VetoColors.SoftChipBg),
                    ) {
                        Icon(
                            imageVector = VetoIcons.Bell,
                            contentDescription = null,
                            tint = VetoColors.InkPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Alert Demo", style = VetoText.CardTitle, maxLines = 1)
                    Text("$0.85 approval", style = VetoText.Micro, maxLines = 1)
                }
            }
        }

        // Live Arc RPC Telemetry Card
        VetoCardSurface(
            cornerRadius = 24.dp,
            onClick = onSyncRpc,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Network Status", style = VetoText.CardTitle)
                    Text(
                        text = if (uiState.rpcSyncInfo.syncing) "Syncing…" else "Tap to sync",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = VetoColors.OrangeAccent,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = uiState.rpcSyncInfo.statusText,
                    style = VetoText.Caption,
                )
                HorizontalDivider(
                    color = VetoColors.DividerHairline,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                Text(
                    text = "Block #${uiState.pulse.blockNumber} · Arc Network",
                    fontSize = 11.sp,
                    color = VetoColors.InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
