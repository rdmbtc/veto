package com.example.veto.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composeunstyled.UnstyledButton
import com.example.veto.R
import com.example.veto.model.BackendConnectionState
import com.example.veto.security.BiometricCapability
import com.example.veto.ui.components.BudgetRingBadge
import com.example.veto.ui.components.FrostedGlassPill
import com.example.veto.ui.components.LocalReducedMotion
import com.example.veto.ui.components.VetoBrandLogo
import com.example.veto.ui.components.VetoCardSurface
import com.example.veto.ui.icons.VetoIcons
import com.example.veto.ui.theme.VetoColors
import com.example.veto.ui.theme.VetoText
import kotlinx.coroutines.launch

/**
 * Warm minimalist first-launch Welcome & Onboarding flow introducing Veto's on-chain
 * AI Agent Guardrails, hardware BiometricPrompt gate, and Circle W3S Owner Wallet.
 */
@Composable
fun OnboardingScreen(
    biometricCapability: BiometricCapability,
    backendState: BackendConnectionState,
    onFinish: () -> Unit,
    onSetupCircleWallet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    val scope = rememberCoroutineScope()

    val topSafeInsets = WindowInsets.statusBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    val bottomSafeInsets = WindowInsets.navigationBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VetoColors.Canvas)
            .testTag("onboarding_screen"),
    ) {
        // 1. Minimalist Brand Bar + Skip Pill
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(topSafeInsets)
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VetoBrandLogo(size = 38.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Veto",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.4).sp,
                        color = VetoColors.InkPrimary,
                    )
                    Text(
                        text = "AI Payment Guard",
                        style = VetoText.Micro,
                    )
                }
            }

            if (pagerState.currentPage < 2) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(VetoColors.CardSurface)
                        .clickable(onClick = onFinish)
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .testTag("onboarding_skip_button"),
                ) {
                    Text(
                        text = "Skip",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = VetoColors.InkMuted,
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(VetoColors.CardSurface)
                        .border(1.dp, VetoColors.SuccessGreen.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.5.dp)
                            .clip(CircleShape)
                            .background(VetoColors.SuccessGreen),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Arc Testnet",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VetoColors.SuccessGreen,
                    )
                }
            }
        }

        // 2. Swipeable Editorial Pages
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { page ->
            when (page) {
                0 -> OnboardingWelcomePage()
                1 -> OnboardingGuardrailsPage()
                else -> OnboardingCustodyPage(
                    biometricCapability = biometricCapability,
                    backendState = backendState,
                    onSetupCircleWallet = onSetupCircleWallet,
                )
            }
        }

        // 3. Pinned Bottom Indicators & Obsidian CTA Capsule
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(bottomSafeInsets)
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val reducedMotion = LocalReducedMotion.current
                repeat(3) { index ->
                    val selected = pagerState.currentPage == index
                    val width by animateDpAsState(
                        targetValue = if (selected) 26.dp else 7.dp,
                        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessMedium),
                        label = "dotWidth",
                    )
                    val color by animateColorAsState(
                        targetValue = if (selected) VetoColors.InkPrimary else VetoColors.TrackGray,
                        animationSpec = tween(if (reducedMotion) 0 else 200),
                        label = "dotColor",
                    )
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .height(7.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(color)
                            .clickable {
                                scope.launch { pagerState.animateScrollToPage(index) }
                            },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            val isLastPage = pagerState.currentPage == 2
            UnstyledButton(
                onClick = {
                    if (isLastPage) {
                        onFinish()
                    } else {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    }
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(VetoColors.InkPrimary)
                    .testTag("onboarding_primary_cta"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Spacer(Modifier.width(44.dp))
                    Text(
                        text = if (isLastPage) "Enter Veto" else "Continue",
                        color = Color.White,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(if (isLastPage) VetoColors.OrangeAccent else Color.White.copy(alpha = 0.14f)),
                    ) {
                        Icon(
                            imageVector = if (isLastPage) VetoIcons.ArrowUpRight else VetoIcons.ChevronRight,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingWelcomePage() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(6.dp))

        // Editorial Nano Banana 3 Hero Card
        VetoCardSurface(
            cornerRadius = 30.dp,
            elevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(312.dp),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Image(
                    painter = painterResource(id = R.drawable.img_hero_onboarding_guardian),
                    contentDescription = "Veto autonomous AI payment shield",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0x521E1915))
                            )
                        ),
                )

                FrostedGlassPill(
                    baseColor = VetoColors.FrostedBadgeDark,
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(VetoColors.ProgressGreenEnd),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "Protection · Active",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                    )
                }

                FrostedGlassPill(
                    baseColor = VetoColors.FrostedBarDark,
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(14.dp),
                ) {
                    Icon(
                        imageVector = VetoIcons.LightningFilled,
                        contentDescription = null,
                        tint = VetoColors.OrangeBright,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Instant USDC Micro-Payments · Daily Caps",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        Text(
            text = "WELCOME TO VETO",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp,
            color = VetoColors.OrangeAccent,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Guard every AI agent payment.",
            fontSize = 30.sp,
            lineHeight = 35.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-0.8).sp,
            color = VetoColors.InkPrimary,
            modifier = Modifier.testTag("onboarding_headline"),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Monitor autonomous USDC spending in real time, enforce daily caps on Arc Testnet, and keep instant veto control right in your pocket.",
            fontSize = 14.5.sp,
            lineHeight = 21.sp,
            color = VetoColors.InkMuted,
        )
        Spacer(Modifier.height(18.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
        ) {
            OnboardingMetricPill(value = "420 ms", label = "Arc Finality", modifier = Modifier.weight(1f).fillMaxHeight())
            OnboardingMetricPill(value = "USDC", label = "On-Chain Caps", modifier = Modifier.weight(1f).fillMaxHeight())
            OnboardingMetricPill(value = "1-Swipe", label = "Kill Switch", modifier = Modifier.weight(1f).fillMaxHeight())
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun OnboardingGuardrailsPage() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(6.dp))

        // Interactive-feeling Guardrail Preview Composition Card
        VetoCardSurface(
            cornerRadius = 30.dp,
            elevation = 5.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(18.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Balanced Posture", style = VetoText.CardTitle)
                        Text(
                            text = "$0.05 auto · $1.00 cap · $5/day",
                            style = VetoText.Caption,
                        )
                    }
                    BudgetRingBadge(
                        fraction = 0.28f,
                        centerLabel = "2/4",
                        accentColor = VetoColors.OrangeAccent,
                        size = 56.dp,
                    )
                }

                HorizontalDivider(color = VetoColors.DividerHairline, thickness = 1.dp)

                // Sample Alert Pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(VetoColors.AlertTintBg)
                        .padding(horizontal = 12.dp, vertical = 11.dp),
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
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Scraper-01 → api.firecrawl.dev",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "$0.85 USDC · Waiting for owner approval",
                            style = VetoText.Micro,
                            color = VetoColors.OrangeAccent,
                        )
                    }
                }

                // Sample Kill Switch Strip
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(VetoColors.MoveBarBg)
                        .padding(6.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(VetoColors.OrangeAccent),
                    ) {
                        Icon(
                            imageVector = VetoIcons.PowerKill,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "One-Swipe Kill Switch",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.InkPrimary,
                        )
                        Text(
                            text = "Instant wallet freeze · Funds stay withdrawable",
                            style = VetoText.Micro,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        Text(
            text = "SMART GUARDRAILS",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp,
            color = VetoColors.OrangeAccent,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Autonomous within your rules.",
            fontSize = 30.sp,
            lineHeight = 35.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-0.8).sp,
            color = VetoColors.InkPrimary,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Sub-cent x402 API calls flow seamlessly on whitelisted hosts. Over-cap calls pause for your approval, and runaway loops trip the velocity brake.",
            fontSize = 14.5.sp,
            lineHeight = 21.sp,
            color = VetoColors.InkMuted,
        )
        Spacer(Modifier.height(18.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
        ) {
            OnboardingMetricPill(value = "≤ $0.05", label = "Auto-Pass", modifier = Modifier.weight(1f).fillMaxHeight())
            OnboardingMetricPill(value = "$1.00", label = "Per-Tx Cap", modifier = Modifier.weight(1f).fillMaxHeight())
            OnboardingMetricPill(value = "20/min", label = "Rate Brake", modifier = Modifier.weight(1f).fillMaxHeight())
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun OnboardingCustodyPage(
    biometricCapability: BiometricCapability,
    backendState: BackendConnectionState,
    onSetupCircleWallet: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(6.dp))

        // Two-key custody architecture cards (matched height for crisp alignment)
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
        ) {
            VetoCardSurface(
                cornerRadius = 26.dp,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(VetoColors.AlertTintBg),
                    ) {
                        Icon(
                            imageVector = VetoIcons.Fingerprint,
                            contentDescription = null,
                            tint = VetoColors.OrangeAccent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Biometric Lock", style = VetoText.CardTitle, maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Fingerprint & Face verify large approvals, rules & unfreeze.",
                        style = VetoText.Caption,
                    )
                }
            }

            VetoCardSurface(
                cornerRadius = 26.dp,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(VetoColors.SoftChipBg),
                    ) {
                        Icon(
                            imageVector = VetoIcons.PowerKill,
                            contentDescription = null,
                            tint = VetoColors.InkPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Instant Freeze", style = VetoText.CardTitle, maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "One-swipe emergency halt without waiting for prompts.",
                        style = VetoText.Caption,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Live device & wallet readiness summary card
        VetoCardSurface(cornerRadius = 26.dp, modifier = Modifier.fillMaxWidth()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(16.dp),
            ) {
                ReadinessStatusRow(
                    title = "Biometric Security",
                    subtitle = biometricCapability.label,
                    active = biometricCapability == BiometricCapability.AVAILABLE,
                )
                HorizontalDivider(color = VetoColors.DividerHairline, thickness = 1.dp)
                ReadinessStatusRow(
                    title = "Smart Wallet Sync",
                    subtitle = if (backendState.connected) {
                        if (backendState.ownerWalletReady) "Connected · Wallet ready" else "Connected · Ready for PIN setup"
                    } else {
                        "Ready to activate anytime in Profile"
                    },
                    active = backendState.connected,
                )

                if (backendState.connected && !backendState.ownerWalletReady) {
                    Spacer(Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(VetoColors.AlertTintBg)
                            .clickable(onClick = onSetupCircleWallet)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("onboarding_setup_circle_wallet"),
                    ) {
                        Text(
                            text = "Set Up Security PIN Now",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.OrangeAccent,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        Text(
            text = "SECURITY IN YOUR HANDS",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp,
            color = VetoColors.OrangeAccent,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Your phone holds the veto key.",
            fontSize = 30.sp,
            lineHeight = 35.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-0.8).sp,
            color = VetoColors.InkPrimary,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Approve high-value agent requests with hardware biometrics and keep instant emergency control right in your pocket.",
            fontSize = 14.5.sp,
            lineHeight = 21.sp,
            color = VetoColors.InkMuted,
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun OnboardingMetricPill(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    VetoCardSurface(
        cornerRadius = 20.dp,
        elevation = 2.dp,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            Text(
                text = value,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = VetoColors.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = VetoText.Micro,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ReadinessStatusRow(
    title: String,
    subtitle: String,
    active: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(if (active) VetoColors.SuccessGreen else VetoColors.InStockText),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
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
    }
}
