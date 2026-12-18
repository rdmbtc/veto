package com.example.veto.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composeunstyled.UnstyledButton
import com.example.veto.model.VetoTab
import com.example.veto.ui.icons.VetoIcons
import com.example.veto.ui.theme.VetoColors

@Composable
fun VetoCardSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    containerColor: Color = VetoColors.CardSurface,
    borderColor: Color? = VetoColors.CardBorder,
    elevation: Dp = 4.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null && !reducedMotion) 0.978f else 1f,
        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessMediumLow),
        label = "cardScale",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = Color(0x16000000),
                spotColor = Color(0x0D000000),
            )
            .clip(shape)
            .background(containerColor)
            .then(
                if (borderColor != null) {
                    Modifier.border(1.dp, borderColor, shape)
                } else {
                    Modifier
                }
            )
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                }
            ),
    ) {
        content()
    }
}

@Composable
fun CircleIconActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 19.dp,
    containerColor: Color = VetoColors.CardSurface,
    iconTint: Color = VetoColors.InkPrimary,
    borderColor: Color? = null,
    elevation: Dp = 3.dp,
    shadowSpotColor: Color = Color(0x14000000),
) {
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) 0.92f else 1f,
        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessMedium),
        label = "circleBtnScale",
    )

    UnstyledButton(
        onClick = onClick,
        contentPadding = PaddingValues(0.dp),
        interactionSource = interactionSource,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = elevation,
                shape = CircleShape,
                ambientColor = shadowSpotColor,
                spotColor = shadowSpotColor,
            )
            .clip(CircleShape)
            .background(containerColor)
            .then(
                if (borderColor != null) {
                    Modifier.border(0.8.dp, borderColor, CircleShape)
                } else {
                    Modifier
                }
            )
            .semantics { this.contentDescription = contentDescription },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun FrostedGlassPill(
    modifier: Modifier = Modifier,
    baseColor: Color = VetoColors.FrostedPillWarm,
    shape: Shape = RoundedCornerShape(24.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        baseColor.copy(alpha = (baseColor.alpha * 0.92f).coerceIn(0f, 1f)),
                        baseColor,
                    )
                )
            )
            .border(
                width = 0.8.dp,
                color = Color.White.copy(alpha = 0.28f),
                shape = shape,
            )
            .padding(contentPadding),
        content = content,
    )
}

@Composable
fun <T> VetoSegmentedControl(
    items: List<T>,
    selectedItem: T,
    labelProvider: (T) -> String,
    onSelectItem: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val reducedMotion = LocalReducedMotion.current
    val selectedIndex = items.indexOf(selectedItem).coerceAtLeast(0)
    val pillShape = CircleShape

    BoxWithConstraints(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .shadow(
                elevation = 3.dp,
                shape = pillShape,
                ambientColor = Color(0x12000000),
                spotColor = Color(0x0C000000),
            )
            .clip(pillShape)
            .background(VetoColors.CardSurface)
            .padding(3.dp),
    ) {
        val segmentWidth = maxWidth / items.size
        val rowMinHeight = maxOf(44.dp, minHeight)
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = if (reducedMotion) {
                tween(0)
            } else {
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                )
            },
            label = "segmentIndicator",
        )

        Box(modifier = Modifier.matchParentSize()) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(indicatorOffset.roundToPx(), 0) }
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(VetoColors.InkPrimary)
                    .testTag("segment_indicator"),
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = rowMinHeight)
                .testTag("segment_row"),
        ) {
            items.forEach { item ->
                val isSelected = item == selectedItem
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White else VetoColors.InkSecondary,
                    animationSpec = tween(if (reducedMotion) 0 else 200),
                    label = "tabTextColor",
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = rowMinHeight)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelectItem(item) }
                        .semantics { this.selected = isSelected }
                        .testTag("segment_tab_${labelProvider(item).lowercase()}")
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = labelProvider(item),
                        color = textColor,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Persistent floating 5-tab navigation bar matching our baseline design,
 * active across ALL five screens: Pulse, Agents, Rules, Vault, and Profile.
 */
@Composable
fun VetoFloatingBottomBar(
    selectedTab: VetoTab,
    onSelectTab: (VetoTab) -> Unit,
    modifier: Modifier = Modifier,
    alertCount: Int = 0,
) {
    val barShape = RoundedCornerShape(32.dp)
    val reducedMotion = LocalReducedMotion.current
    val latestOnSelectTab by rememberUpdatedState(onSelectTab)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .shadow(
                elevation = 8.dp,
                shape = barShape,
                ambientColor = Color(0x18000000),
                spotColor = Color(0x12000000),
            )
            .clip(barShape)
            .background(VetoColors.CardSurface)
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .testTag("veto_bottom_nav_bar"),
    ) {
        val compact = maxWidth < 310.dp
        val activeWeight = if (compact) 1.95f else 2.25f

        val items = listOf(
            VetoTab.PULSE to VetoIcons.PulseActivity,
            VetoTab.AGENTS to VetoIcons.AgentsFleet,
            VetoTab.RULES to VetoIcons.ShieldRules,
            VetoTab.VAULT to VetoIcons.VaultWallet,
            VetoTab.PROFILE to VetoIcons.UserProfile,
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            items.forEach { (tab, icon) ->
                val isSelected = tab == selectedTab
                val animatedWeight by animateFloatAsState(
                    targetValue = if (isSelected) activeWeight else 1f,
                    animationSpec = if (reducedMotion) {
                        tween(0)
                    } else {
                        spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        )
                    },
                    label = "navWeight_${tab.route}",
                )
                val pillBg by animateColorAsState(
                    targetValue = if (isSelected) VetoColors.InkPrimary else Color.Transparent,
                    animationSpec = tween(
                        durationMillis = if (reducedMotion) 0 else 240,
                        easing = FastOutSlowInEasing,
                    ),
                    label = "navBg_${tab.route}",
                )
                val iconTint by animateColorAsState(
                    targetValue = if (isSelected) Color.White else VetoColors.InkMuted,
                    animationSpec = tween(durationMillis = if (reducedMotion) 0 else 220),
                    label = "navIcon_${tab.route}",
                )
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val pressScale by animateFloatAsState(
                    targetValue = if (pressed && !reducedMotion) 0.92f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                    label = "navScale_${tab.route}",
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(animatedWeight)
                        .heightIn(min = 48.dp)
                        .graphicsLayer {
                            scaleX = pressScale
                            scaleY = pressScale
                        }
                        .clip(RoundedCornerShape(26.dp))
                        .background(pillBg)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                        ) { latestOnSelectTab(tab) }
                        .semantics {
                            contentDescription = tab.label
                            this.selected = isSelected
                        }
                        .testTag("bottom_nav_${tab.route}")
                        .padding(horizontal = if (compact) 6.dp else 10.dp, vertical = 10.dp),
                ) {
                    Box {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(if (isSelected) 19.dp else 21.dp),
                        )
                        if (tab == VetoTab.PULSE && alertCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(6.5.dp)
                                    .clip(CircleShape)
                                    .background(VetoColors.OrangeAccent),
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = isSelected,
                        enter = fadeIn(tween(if (reducedMotion) 0 else 200)) +
                            expandHorizontally(
                                animationSpec = tween(if (reducedMotion) 0 else 220, easing = FastOutSlowInEasing),
                                expandFrom = Alignment.Start,
                            ),
                        exit = fadeOut(tween(if (reducedMotion) 0 else 120)) +
                            shrinkHorizontally(
                                animationSpec = tween(if (reducedMotion) 0 else 160, easing = FastOutSlowInEasing),
                                shrinkTowards = Alignment.Start,
                            ),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(if (compact) 4.dp else 6.dp))
                            Text(
                                text = tab.label,
                                color = Color.White,
                                fontSize = if (compact) 12.sp else 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
