package com.example.veto.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composeunstyled.UnstyledButton
import com.example.veto.notifications.VetoNotificationHelper
import com.example.veto.security.BiometricCapability
import com.example.veto.state.VetoUiState
import com.example.veto.ui.components.EditDisplayNameSheet
import com.example.veto.ui.components.LocalReducedMotion
import com.example.veto.ui.components.PulsingLiveDot
import com.example.veto.ui.components.VetoBrandLogo
import com.example.veto.ui.components.VetoCardSurface
import com.example.veto.ui.components.VetoTogglePill
import com.example.veto.ui.icons.VetoIcons
import com.example.veto.ui.theme.VetoColors
import com.example.veto.ui.theme.VetoText
import com.example.veto.web3.ArcConfig
import com.example.veto.widget.VetoWidgetProvider

@Composable
fun ProfileScreen(
    uiState: VetoUiState,
    onToggleBiometric: () -> Unit,
    onToggleLiveStream: () -> Unit,
    onTogglePushAlerts: () -> Unit,
    onSyncRpc: () -> Unit,
    onCopyText: (String) -> Unit,
    onResetDemo: () -> Unit,
    modifier: Modifier = Modifier,
    onUpdateDisplayName: (String) -> Result<String> = { Result.success(it.trim()) },
    onToggleDemoMode: () -> Unit = {},
    onUpdateBackendUrl: (String) -> Unit = {},
    onReconnectBackend: () -> Unit = {},
    onSetupCircleWallet: () -> Unit = {},
    onBindGuardian: () -> Unit = {},
    onTestBiometric: () -> Unit = {},
    onShowNotice: (String) -> Unit = onCopyText,
    onRequestNotificationPermission: () -> Unit = {},
    onReplayOnboarding: () -> Unit = {},
) {
    val context = LocalContext.current
    val reducedMotion = LocalReducedMotion.current
    var showEditNameSheet by remember { mutableStateOf(false) }
    var showDeveloperSettings by remember { mutableStateOf(false) }
    var backendUrlInput by remember(uiState.backendState.baseUrl) {
        mutableStateOf(uiState.backendState.baseUrl)
    }

    val topSafeInsets = WindowInsets.statusBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

    val copyToClipboard: (String, String) -> Unit = { label, value ->
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
        onCopyText(label)
    }

    val initials = remember(uiState.displayName) {
        val parts = uiState.displayName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        fun firstGrapheme(token: String): String {
            val cp = token.codePointAt(0)
            val str = String(Character.toChars(cp))
            return if (Character.isLetter(cp)) str.uppercase() else str
        }
        fun firstTwoGraphemes(token: String): String {
            val sb = StringBuilder()
            var offset = 0
            var count = 0
            while (offset < token.length && count < 2) {
                val cp = token.codePointAt(offset)
                val str = String(Character.toChars(cp))
                sb.append(if (Character.isLetter(cp)) str.uppercase() else str)
                offset += Character.charCount(cp)
                count++
            }
            return sb.toString()
        }
        when {
            parts.size >= 2 -> firstGrapheme(parts[0]) + firstGrapheme(parts[1])
            parts.size == 1 -> firstTwoGraphemes(parts[0])
            else -> "VO"
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .background(VetoColors.Canvas)
            .windowInsetsPadding(topSafeInsets)
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 18.dp),
    ) {
        // 1. Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = "Account & Security",
                    style = VetoText.Caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Profile",
                    style = VetoText.GreetingTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("profile_screen_title"),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(VetoColors.CardSurface)
                    .border(
                        1.dp,
                        if (uiState.demoMode) VetoColors.InStockText.copy(alpha = 0.25f) else VetoColors.SuccessGreen.copy(alpha = 0.28f),
                        RoundedCornerShape(16.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("profile_mode_badge"),
            ) {
                PulsingLiveDot(
                    color = if (uiState.demoMode) VetoColors.InStockText else VetoColors.SuccessGreen,
                    active = !uiState.demoMode,
                    size = 6.5.dp,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (uiState.demoMode) "Demo Mode" else "Protected",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (uiState.demoMode) VetoColors.InStockText else VetoColors.SuccessGreen,
                    maxLines = 1,
                )
            }
        }

        // 2. Editable User Identity Hero Card
        VetoCardSurface(
            cornerRadius = 26.dp,
            elevation = 4.dp,
            onClick = { showEditNameSheet = true },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("profile_owner_card"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Box(modifier = Modifier.size(54.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(VetoColors.InkPrimary),
                    ) {
                        Text(
                            text = initials,
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.5.sp,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(
                                if (uiState.backendState.ownerWalletReady || uiState.demoMode) {
                                    VetoColors.SuccessGreen
                                } else {
                                    VetoColors.OrangeAccent
                                }
                            )
                            .border(2.dp, VetoColors.CardSurface, CircleShape),
                    )
                }

                Spacer(Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = uiState.displayName,
                        style = VetoText.ScreenTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("profile_display_name"),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (uiState.backendState.ownerWalletReady) {
                            "Verified Smart Wallet"
                        } else {
                            "Personal Smart Wallet"
                        },
                        style = VetoText.Caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = ArcConfig.shortenAddress(uiState.ownerAddress, 8, 5),
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = VetoColors.InkMuted,
                        maxLines = 1,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(VetoColors.AlertTintBg)
                            .clickable(role = Role.Button) { showEditNameSheet = true }
                            .testTag("profile_edit_name_button"),
                    ) {
                        Icon(
                            imageVector = VetoIcons.EditPencil,
                            contentDescription = "Edit display name",
                            tint = VetoColors.OrangeAccent,
                            modifier = Modifier.size(16.dp),
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(VetoColors.SoftChipBg)
                            .clickable(role = Role.Button) {
                                copyToClipboard("Wallet address", uiState.ownerAddress)
                            }
                            .testTag("profile_copy_owner_address"),
                    ) {
                        Icon(
                            imageVector = VetoIcons.Copy,
                            contentDescription = "Copy wallet address",
                            tint = VetoColors.InkPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        // 3. Consumer-Friendly Wallet Protection Card (replaces raw Circle W3S / MPC / Guardian Key jargon)
        VetoCardSurface(
            cornerRadius = 26.dp,
            elevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("profile_protection_card"),
        ) {
            val backend = uiState.backendState
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        PulsingLiveDot(
                            color = when {
                                uiState.pulse.frozen -> VetoColors.FrozenAccent
                                backend.ownerWalletReady || uiState.demoMode -> VetoColors.SuccessGreen
                                else -> VetoColors.OrangeAccent
                            },
                            active = !uiState.pulse.frozen,
                            size = 8.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Wallet Protection", style = VetoText.CardTitle, maxLines = 1)
                    }
                    Text(
                        text = when {
                            uiState.pulse.frozen -> "Frozen"
                            backend.ownerWalletReady -> "Active"
                            uiState.demoMode -> "Ready"
                            else -> "Setup PIN"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (uiState.pulse.frozen) VetoColors.FrozenAccent else VetoColors.SuccessGreen,
                    )
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Hardware biometrics & instant freeze keep every AI payment under your control.",
                    style = VetoText.Caption,
                )

                Spacer(Modifier.height(12.dp))

                // Two consumer-friendly security pillar cards
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(18.dp))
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
                                imageVector = VetoIcons.Fingerprint,
                                contentDescription = null,
                                tint = VetoColors.OrangeAccent,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Biometric Lock",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Protects approvals, rule edits & unfreeze",
                            style = VetoText.Micro,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(18.dp))
                            .background(VetoColors.SoftChipBg)
                            .padding(12.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(VetoColors.CardSurface),
                        ) {
                            Icon(
                                imageVector = VetoIcons.PowerKill,
                                contentDescription = null,
                                tint = VetoColors.InkPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Instant Freeze",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "One swipe halts every agent immediately",
                            style = VetoText.Micro,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Friendly Security Actions
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    UnstyledButton(
                        onClick = onSetupCircleWallet,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(VetoColors.InkPrimary)
                            .testTag("profile_setup_circle_wallet"),
                    ) {
                        Text(
                            text = if (backend.ownerWalletReady) "Security PIN" else "Set Up PIN",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    UnstyledButton(
                        onClick = onTestBiometric,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(VetoColors.AlertTintBg)
                            .testTag("profile_test_biometric"),
                    ) {
                        Text(
                            text = "Test Biometrics",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.OrangeAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                RegistryInfoRow(
                    label = "Device Biometrics",
                    value = uiState.biometricCapability.label,
                )
                uiState.lastSignedTx?.let { tx ->
                    HorizontalDivider(color = VetoColors.DividerHairline, modifier = Modifier.padding(vertical = 7.dp))
                    RegistryInfoRow(
                        label = "Last Approved",
                        value = tx.action,
                    )
                }
            }
        }

        // 4. Clean Consumer Preferences Card
        VetoCardSurface(cornerRadius = 26.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Preferences", style = VetoText.CardTitle)
                Spacer(Modifier.height(12.dp))

                PreferenceToggleRow(
                    title = "Biometric Approvals",
                    subtitle = if (uiState.biometricCapability == BiometricCapability.AVAILABLE) {
                        "Fingerprint or Face required for large payments"
                    } else {
                        "Required above per-tx cap & unfreeze"
                    },
                    checked = uiState.biometricGateEnabled,
                    onToggle = onToggleBiometric,
                    tag = "profile_toggle_biometric",
                )
                HorizontalDivider(color = VetoColors.DividerHairline, modifier = Modifier.padding(vertical = 10.dp))
                PreferenceToggleRow(
                    title = "Live Activity Feed",
                    subtitle = "Stream real-time agent payments",
                    checked = uiState.liveStreamEnabled,
                    onToggle = onToggleLiveStream,
                    tag = "profile_toggle_stream",
                )
                HorizontalDivider(color = VetoColors.DividerHairline, modifier = Modifier.padding(vertical = 10.dp))
                PreferenceToggleRow(
                    title = "Spend Alerts",
                    subtitle = "Notify when an agent needs approval",
                    checked = uiState.pushAlertsEnabled,
                    onToggle = {
                        val turningOn = !uiState.pushAlertsEnabled
                        onTogglePushAlerts()
                        if (turningOn && !uiState.notificationsPermissionGranted) {
                            onRequestNotificationPermission()
                        }
                    },
                    tag = "profile_toggle_push",
                )
                HorizontalDivider(color = VetoColors.DividerHairline, modifier = Modifier.padding(vertical = 10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    UnstyledButton(
                        onClick = {
                            val pinned = VetoWidgetProvider.requestPinWidget(context)
                            onShowNotice(
                                if (pinned) {
                                    "Confirm Veto Guard widget on your Home Screen"
                                } else {
                                    "Long-press Home Screen → Widgets → Veto Guard"
                                }
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(VetoColors.AlertTintBg)
                            .testTag("profile_add_widget_button"),
                    ) {
                        Text(
                            text = "Add Home Widget",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.OrangeAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    UnstyledButton(
                        onClick = {
                            if (!VetoNotificationHelper.hasNotificationPermission(context)) {
                                onRequestNotificationPermission()
                                onShowNotice("Allow Notifications to receive biometric x402 alerts")
                                return@UnstyledButton
                            }
                            val ok = VetoNotificationHelper.showTestNotification(context)
                            onShowNotice(
                                if (ok) {
                                    "Test alert sent to notification shade"
                                } else {
                                    "Enable Notifications for Veto in Android Settings"
                                }
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(VetoColors.SoftChipBg)
                            .testTag("profile_test_notification_button"),
                    ) {
                        Text(
                            text = "Test Alert",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = VetoColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // 5. Welcome Tour & Reset Utilities
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            UnstyledButton(
                onClick = onReplayOnboarding,
                contentPadding = PaddingValues(vertical = 14.dp, horizontal = 14.dp),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(VetoColors.CardSurface)
                    .testTag("profile_replay_onboarding_button"),
            ) {
                Text(
                    text = "Welcome Tour",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = VetoColors.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            UnstyledButton(
                onClick = onResetDemo,
                contentPadding = PaddingValues(vertical = 14.dp, horizontal = 14.dp),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(VetoColors.MoveBarBg)
                    .testTag("profile_reset_demo_button"),
            ) {
                Text(
                    text = "Reset State",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = VetoColors.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 6. Hidden-by-default Collapsible Developer & Network Section (cleanly tucked away from everyday users)
        val chevronAngle by animateFloatAsState(
            targetValue = if (showDeveloperSettings) 180f else 0f,
            animationSpec = tween(durationMillis = if (reducedMotion) 0 else 240, easing = FastOutSlowInEasing),
            label = "devChevron",
        )
        VetoCardSurface(
            cornerRadius = 22.dp,
            elevation = 2.dp,
            onClick = { showDeveloperSettings = !showDeveloperSettings },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("profile_advanced_toggle"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = VetoIcons.Sliders,
                        contentDescription = null,
                        tint = VetoColors.InkMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Advanced & Network",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = VetoColors.InkPrimary,
                        )
                        Text(
                            text = if (showDeveloperSettings) "Tap to hide technical settings" else "Server, demo mode & on-chain details",
                            style = VetoText.Micro,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = VetoIcons.ChevronDown,
                    contentDescription = if (showDeveloperSettings) "Collapse advanced settings" else "Expand advanced settings",
                    tint = VetoColors.InkMuted,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = chevronAngle },
                )
            }
        }

        AnimatedVisibility(
            visible = showDeveloperSettings,
            enter = expandVertically(tween(if (reducedMotion) 0 else 260)) + fadeIn(tween(if (reducedMotion) 0 else 220)),
            exit = shrinkVertically(tween(if (reducedMotion) 0 else 220)) + fadeOut(tween(if (reducedMotion) 0 else 160)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                // Demo / Simulation Toggle
                VetoCardSurface(cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        PreferenceToggleRow(
                            title = "Offline Simulation Mode",
                            subtitle = "Use local mock signing without backend",
                            checked = uiState.demoMode,
                            onToggle = onToggleDemoMode,
                            tag = "profile_toggle_demo_mode",
                        )
                    }
                }

                // Backend & Server Connection Diagnostics
                VetoCardSurface(
                    cornerRadius = 24.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_circle_backend_card"),
                ) {
                    val backend = uiState.backendState
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                backend.connected -> VetoColors.SuccessGreen
                                                backend.connecting -> VetoColors.OrangeAccent
                                                else -> VetoColors.DangerRed
                                            }
                                        ),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Backend Connection", style = VetoText.CardTitle)
                            }
                            Text(
                                text = if (backend.connecting) "Connecting…" else "Reconnect",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = VetoColors.OrangeAccent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onReconnectBackend)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("profile_reconnect_backend"),
                            )
                        }

                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = backend.statusLabel,
                            style = VetoText.Caption,
                            color = if (backend.firewallBlocked) VetoColors.DangerRed else VetoColors.InkSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )

                        if (backend.firewallBlocked) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(VetoColors.DangerSoftBg)
                                    .clickable {
                                        runCatching {
                                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.fromParts("package", context.packageName, null)
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            context.startActivity(intent)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                                    .testTag("profile_open_app_network_settings"),
                            ) {
                                Text(
                                    text = "Open App Network Settings",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = VetoColors.DangerRed,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Text("Server URL", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = VetoColors.InkMuted)
                        Spacer(Modifier.height(6.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(VetoColors.SoftChipBg)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                BasicTextField(
                                    value = backendUrlInput,
                                    onValueChange = { backendUrlInput = it.take(96) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.None,
                                        autoCorrectEnabled = false,
                                        keyboardType = KeyboardType.Uri,
                                    ),
                                    textStyle = VetoText.BodyMedium.copy(
                                        fontSize = 12.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = VetoColors.InkPrimary,
                                    ),
                                    cursorBrush = SolidColor(VetoColors.OrangeAccent),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("profile_backend_url_input"),
                                )
                            }

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(VetoColors.InkPrimary)
                                    .clickable { onUpdateBackendUrl(backendUrlInput) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                                    .testTag("profile_backend_url_save"),
                            ) {
                                Text(
                                    text = "Apply",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White,
                                )
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(
                                ArcConfig.VPS_BACKEND_BASE_URL to "VPS 24/7",
                                ArcConfig.USB_BACKEND_BASE_URL to "USB 127.0.0.1",
                                ArcConfig.BACKEND_BASE_URL to "Emulator",
                            ).forEach { (presetUrl, label) ->
                                val active = backend.baseUrl == presetUrl
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (active) VetoColors.AlertTintBg else VetoColors.SoftChipBg)
                                        .clickable {
                                            backendUrlInput = presetUrl
                                            onUpdateBackendUrl(presetUrl)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 7.dp),
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (active) VetoColors.OrangeAccent else VetoColors.InkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // On-Chain Contract & Guardian Registry
                VetoCardSurface(cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("On-Chain Registry", style = VetoText.CardTitle)
                            Text(
                                text = if (uiState.rpcSyncInfo.syncing) "Syncing…" else "Sync RPC",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = VetoColors.OrangeAccent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onSyncRpc)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("profile_sync_rpc_button"),
                            )
                        }

                        Spacer(Modifier.height(12.dp))
                        RegistryInfoRow("Network", "${ArcConfig.CHAIN_NAME} (${ArcConfig.CHAIN_ID})")
                        HorizontalDivider(color = VetoColors.DividerHairline, modifier = Modifier.padding(vertical = 8.dp))
                        RegistryInfoRow(
                            label = "AgentGuard",
                            value = ArcConfig.shortenAddress(ArcConfig.AGENT_GUARD_ADDRESS, 10, 6),
                            mono = true,
                            onClick = { copyToClipboard("AgentGuard address", ArcConfig.AGENT_GUARD_ADDRESS) },
                        )
                        HorizontalDivider(color = VetoColors.DividerHairline, modifier = Modifier.padding(vertical = 8.dp))
                        RegistryInfoRow(
                            label = "USDC Token",
                            value = ArcConfig.shortenAddress(ArcConfig.USDC_ADDRESS, 10, 6),
                            mono = true,
                            onClick = { copyToClipboard("USDC contract address", ArcConfig.USDC_ADDRESS) },
                        )
                        HorizontalDivider(color = VetoColors.DividerHairline, modifier = Modifier.padding(vertical = 8.dp))
                        RegistryInfoRow("RPC Status", uiState.rpcSyncInfo.statusText)
                        if (uiState.rpcSyncInfo.onChainVaultBalance != null) {
                            HorizontalDivider(color = VetoColors.DividerHairline, modifier = Modifier.padding(vertical = 8.dp))
                            val chainState = if (uiState.rpcSyncInfo.onChainFrozen == true) "Frozen" else "Active"
                            val wlState = if (uiState.rpcSyncInfo.onChainWhitelistEnforced == true) "Whitelist On" else "Whitelist Off"
                            RegistryInfoRow(
                                label = "On-Chain State",
                                value = "${uiState.rpcSyncInfo.onChainVaultBalance.format()} · $chainState · $wlState",
                            )
                        }
                        if (uiState.rpcSyncInfo.onChainOwnerUsdc != null) {
                            HorizontalDivider(color = VetoColors.DividerHairline, modifier = Modifier.padding(vertical = 8.dp))
                            RegistryInfoRow(
                                label = "Wallet USDC",
                                value = "${uiState.rpcSyncInfo.onChainOwnerUsdc.format()} USDC",
                            )
                        }
                        uiState.rpcSyncInfo.onChainOwner?.let { contractOwner ->
                            HorizontalDivider(color = VetoColors.DividerHairline, modifier = Modifier.padding(vertical = 8.dp))
                            val matched = contractOwner.equals(uiState.ownerAddress, ignoreCase = true)
                            RegistryInfoRow(
                                label = "On-Chain Owner",
                                value = if (matched) {
                                    "Matched · ${ArcConfig.shortenAddress(contractOwner)}"
                                } else {
                                    ArcConfig.shortenAddress(contractOwner, 10, 6)
                                },
                                mono = !matched,
                                onClick = { copyToClipboard("On-chain owner", contractOwner) },
                                modifier = Modifier.testTag("profile_onchain_owner_row"),
                            )
                        }
                        val onChainGuardian = uiState.rpcSyncInfo.onChainGuardian
                        val guardianBound = onChainGuardian != null &&
                            onChainGuardian.equals(uiState.guardianAddress, ignoreCase = true)
                        val canBindGuardian = !uiState.demoMode &&
                            uiState.backendState.connected &&
                            uiState.backendState.entitySecretReady
                        if (onChainGuardian != null || canBindGuardian) {
                            HorizontalDivider(color = VetoColors.DividerHairline, modifier = Modifier.padding(vertical = 8.dp))
                            when {
                                guardianBound -> {
                                    RegistryInfoRow(
                                        label = "Emergency Freeze Key",
                                        value = "Bound · ${ArcConfig.shortenAddress(onChainGuardian)}",
                                        onClick = { copyToClipboard("Emergency freeze address", onChainGuardian) },
                                        modifier = Modifier.testTag("profile_onchain_guardian_row"),
                                    )
                                }
                                canBindGuardian -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("profile_onchain_guardian_row"),
                                    ) {
                                        Text(
                                            text = "Emergency Freeze Key",
                                            fontSize = 12.sp,
                                            color = VetoColors.InkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = if (onChainGuardian != null) "Rebind" else "Bind Key",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = VetoColors.OrangeAccent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable(onClick = onBindGuardian)
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                                .testTag("profile_bind_guardian_button"),
                                        )
                                    }
                                }
                                onChainGuardian != null -> {
                                    RegistryInfoRow(
                                        label = "Emergency Freeze Key",
                                        value = ArcConfig.shortenAddress(onChainGuardian, 10, 6),
                                        mono = true,
                                        onClick = { copyToClipboard("Emergency freeze address", onChainGuardian) },
                                        modifier = Modifier.testTag("profile_onchain_guardian_row"),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 7. Subtle Veto Brand Footer
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 4.dp),
        ) {
            VetoBrandLogo(size = 24.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Veto · Protected AI Payments",
                style = VetoText.Micro,
            )
        }
    }

    EditDisplayNameSheet(
        visible = showEditNameSheet,
        currentName = uiState.displayName,
        onSaveName = { candidate -> onUpdateDisplayName(candidate) },
        onDismiss = { showEditNameSheet = false },
    )
}

@Composable
private fun RegistryInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onClick)
                        .padding(vertical = 2.dp)
                } else {
                    Modifier
                }
            ),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = VetoColors.InkSecondary,
            maxLines = 1,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = value,
            fontSize = 12.sp,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            color = VetoColors.InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun PreferenceToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
    tag: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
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
        VetoTogglePill(
            checked = checked,
            onToggle = onToggle,
            contentDescription = title,
            modifier = Modifier.testTag(tag),
        )
    }
}
