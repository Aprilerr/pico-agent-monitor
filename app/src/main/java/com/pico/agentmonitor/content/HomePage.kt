package com.pico.agentmonitor.content

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.agentmonitor.BuildConfig
import com.pico.agentmonitor.R
import com.pico.agentmonitor.data.AgentKind
import com.pico.agentmonitor.data.ConnectionState
import com.pico.agentmonitor.data.HostRuntimeStatus
import com.pico.agentmonitor.data.MonitorController
import com.pico.agentmonitor.data.MonitorStatus
import com.pico.agentmonitor.data.MonitoredConversation
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.design.TextFieldDefaults
import com.pico.spatial.ui.foundation.hover.SpatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.hover.spatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.spring as hoverSpring
import com.pico.spatial.ui.graphics.SpatialHoverStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private data class VisionGlassPalette(
    val isDark: Boolean,
    val surfaceBrush: Brush,
    val specularBorderBrush: Brush,
    val pillFill: Color,
    val activePillFill: Color,
    val inputBg: Color,
    val inputFocusedBg: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val dotBorder: Color,
)

@Composable
private fun rememberVisionGlassPalette(themePreference: String): VisionGlassPalette {
    val isDark = themePreference != "light"
    return remember(isDark) {
        if (isDark) {
            VisionGlassPalette(
                isDark = true,
                surfaceBrush = Brush.linearGradient(
                    colors = listOf(AppColors.darkGlassTop, AppColors.darkGlassBottom),
                ),
                specularBorderBrush = Brush.linearGradient(
                    colors = listOf(AppColors.darkSpecularTop, AppColors.darkSpecularBottom, AppColors.darkSpecularTop),
                ),
                pillFill = AppColors.darkGlassPill,
                activePillFill = AppColors.appleBlue.copy(alpha = 0.35f),
                inputBg = AppColors.darkGlassPill,
                inputFocusedBg = AppColors.darkSpecularTop.copy(alpha = 0.25f),
                textPrimary = AppColors.darkTextPrimary,
                textSecondary = AppColors.darkTextSecondary,
                textTertiary = AppColors.darkTextSecondary,
                dotBorder = AppColors.dotBorderDark,
            )
        } else {
            VisionGlassPalette(
                isDark = false,
                surfaceBrush = Brush.linearGradient(
                    colors = listOf(AppColors.lightGlassTop, AppColors.lightGlassBottom),
                ),
                specularBorderBrush = Brush.linearGradient(
                    colors = listOf(AppColors.lightSpecularTop, AppColors.lightSpecularBottom, AppColors.lightSpecularTop),
                ),
                pillFill = AppColors.lightGlassPill,
                activePillFill = AppColors.appleBlue.copy(alpha = 0.22f),
                inputBg = AppColors.lightGlassPill,
                inputFocusedBg = AppColors.lightSpecularTop.copy(alpha = 0.55f),
                textPrimary = AppColors.lightTextPrimary,
                textSecondary = AppColors.lightTextSecondary,
                textTertiary = AppColors.lightTextTertiary,
                dotBorder = AppColors.dotBorderLight,
            )
        }
    }
}

private fun Modifier.visionProGlass(
    shape: Shape,
    palette: VisionGlassPalette,
    borderWidthDp: Float = 1.1f,
): Modifier = this
    .clip(shape)
    .background(palette.surfaceBrush, shape)
    .border(borderWidthDp.dp, palette.specularBorderBrush, shape)

@Composable
fun HomePage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember { MonitorController(context, scope) }
    val palette = rememberVisionGlassPalette(controller.themePreference)

    DisposableEffect(controller) {
        controller.start()
        onDispose { controller.stop() }
    }

    val inspectedItem = controller.activeInspectionItem()
    val showSettingsPopover =
        controller.showSettings || (!controller.hasAnyConnectedHost && controller.snapshot.items.isEmpty())
    val isAnyPopoverOpen = showSettingsPopover || inspectedItem != null

    var renderedItem by remember { mutableStateOf<MonitoredConversation?>(null) }
    LaunchedEffect(inspectedItem) {
        if (inspectedItem != null) {
            renderedItem = inspectedItem
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FramelessLogoDockRow(
            controller = controller,
            palette = palette,
            showSnowOnLogos = controller.christmasEnabled && !isAnyPopoverOpen,
        )

        AnimatedVisibility(
            visible = showSettingsPopover,
            enter = springPopoverEnter(),
            exit = springPopoverExit(),
        ) {
            ChristmasCardSnowContainer(
                enabled = controller.christmasEnabled,
                isDark = palette.isDark,
            ) {
                AppleSettingsPopover(controller = controller, palette = palette)
            }
        }

        AnimatedVisibility(
            visible = !showSettingsPopover && inspectedItem != null,
            enter = springPopoverEnter(),
            exit = springPopoverExit(),
        ) {
            val target = inspectedItem ?: renderedItem
            if (target != null) {
                AnimatedContent(
                    targetState = target,
                    transitionSpec = {
                        (fadeIn(tween(180)) + scaleIn(
                            initialScale = 0.96f,
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
                        )) togetherWith fadeOut(tween(120))
                    },
                    label = "popover-switch",
                ) { current ->
                    ChristmasCardSnowContainer(
                        enabled = controller.christmasEnabled,
                        isDark = palette.isDark,
                    ) {
                        AppleSessionDetailPopover(
                            item = current,
                            palette = palette,
                            onAcknowledge = { controller.acknowledgeConversation(current) },
                            onClose = { controller.pinnedKey = null },
                        )
                    }
                }
            }
        }
    }
}

private data class SnowFlakeSpec(
    val xFraction: Float,
    val yOffset: Float,
    val radiusDp: Float,
    val speedMultiplier: Float,
    val driftAmplitudeDp: Float,
    val driftPhase: Float,
    val maxAlpha: Float,
)

private fun buildSnowFlakes(count: Int, seed: Int): List<SnowFlakeSpec> = List(count) { i ->
    val h = abs((i + 1) * 7919 + seed * 104729)
    SnowFlakeSpec(
        xFraction = ((i + 0.5f) / count + (((h % 100) / 100f) - 0.5f) * (0.6f / count)).coerceIn(0.05f, 0.95f),
        yOffset = ((h / 7) % 100) / 100f,
        radiusDp = 1.4f + ((h / 13) % 4) * 0.55f,
        speedMultiplier = 1f + ((h / 29) % 2),
        driftAmplitudeDp = 2.5f + ((h / 43) % 5),
        driftPhase = (((h / 59) % 628) / 100f),
        maxAlpha = 0.55f + ((h / 71) % 4) * 0.11f,
    )
}

@Composable
private fun LocalizedSnowfallCanvas(
    flakeCount: Int,
    seed: Int,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val flakes = remember(flakeCount, seed) { buildSnowFlakes(flakeCount, seed) }
    val infiniteTransition = rememberInfiniteTransition(label = "localized-snow-$seed")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "snow-phase",
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 6f || h <= 6f) return@Canvas

        val margin = 2f.coerceAtMost(w * 0.25f)
        val maxX = (w - margin).coerceAtLeast(margin)
        val snowColor = if (isDark) Color(0xFFF2F8FF) else Color.White
        flakes.forEach { f ->
            val progress = (f.yOffset + phase * f.speedMultiplier) % 1f
            val y = progress * h
            val driftPx = sin((progress * 2.0 * PI) + f.driftPhase).toFloat() * f.driftAmplitudeDp.dp.toPx()
            val x = (f.xFraction * w + driftPx).coerceIn(margin, maxX)
            // Soft fade-in near top, brightest right before landing on the surface, gentle melt at very bottom
            val edgeAlpha = when {
                progress < 0.16f -> progress / 0.16f
                progress > 0.88f -> (1f - progress) / 0.12f
                else -> 1f
            }
            drawCircle(
                color = snowColor.copy(alpha = (f.maxAlpha * edgeAlpha).coerceIn(0f, 1f)),
                radius = f.radiusDp.dp.toPx(),
                center = Offset(x, y),
            )
        }
    }
}

@Composable
private fun ChristmasCardSnowContainer(
    enabled: Boolean,
    isDark: Boolean,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        content()
        return
    }

    Box(
        modifier = Modifier.widthIn(min = 320.dp, max = 500.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Snow falls ONLY directly above the expanded popover card
            LocalizedSnowfallCanvas(
                flakeCount = 18,
                seed = 2026,
                isDark = isDark,
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .height(26.dp),
            )
            Box(contentAlignment = Alignment.TopCenter) {
                content()
                // Soft settled snow drift resting along the top edge of the card
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .height(6.dp)
                        .offset(y = (-1).dp),
                ) {
                    val w = size.width
                    val h = size.height
                    if (w <= 2f || h <= 2f) return@Canvas
                    val drift = Path().apply {
                        moveTo(0f, h * 0.55f)
                        quadraticTo(w * 0.24f, 0f, w * 0.48f, h * 0.30f)
                        quadraticTo(w * 0.74f, 0f, w, h * 0.55f)
                        quadraticTo(w * 0.74f, h, w * 0.48f, h * 0.78f)
                        quadraticTo(w * 0.24f, h, 0f, h * 0.55f)
                        close()
                    }
                    drawPath(
                        path = drift,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0f),
                                Color(0xFFF2F9FF).copy(alpha = 0.85f),
                                Color.White.copy(alpha = 0.94f),
                                Color(0xFFE4F2FF).copy(alpha = 0.82f),
                                Color.White.copy(alpha = 0f),
                            ),
                        ),
                    )
                }
            }
        }
    }
}

private fun pickChristmasHatRes(compositeKey: String): Int = when (abs(compositeKey.hashCode()) % 3) {
    0 -> R.drawable.ic_christmas_hat_a
    1 -> R.drawable.ic_christmas_hat_b
    else -> R.drawable.ic_christmas_hat_c
}

private fun springPopoverEnter() =
    scaleIn(
        initialScale = 0.86f,
        transformOrigin = TransformOrigin(0.5f, 0f),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
    ) + slideInVertically(
        initialOffsetY = { -18 },
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
    ) + fadeIn(animationSpec = tween(durationMillis = 220))

private fun springPopoverExit() =
    scaleOut(
        targetScale = 0.9f,
        transformOrigin = TransformOrigin(0.5f, 0f),
        animationSpec = tween(durationMillis = 160),
    ) + slideOutVertically(
        targetOffsetY = { -12 },
        animationSpec = tween(durationMillis = 160),
    ) + fadeOut(animationSpec = tween(durationMillis = 150))

@Composable
private fun FramelessLogoDockRow(
    controller: MonitorController,
    palette: VisionGlassPalette,
    showSnowOnLogos: Boolean,
) {
    val items = controller.snapshot.items

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
    ) {
        if (items.isEmpty()) {
            AppleIdlePill(
                connectionState = controller.overallConnectionState,
                hostName = controller.primaryHostName,
                christmasEnabled = controller.christmasEnabled,
                palette = palette,
                onClick = { controller.showSettings = !controller.showSettings },
            )
        } else {
            LazyRow(
                modifier = Modifier.weight(1f, fill = false),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            ) {
                items(items = items, key = { it.compositeKey }) { item ->
                    val isDismissing = item.compositeKey in controller.dismissingKeys
                    FramelessLayeredLogo(
                        item = item,
                        palette = palette,
                        christmasEnabled = controller.christmasEnabled,
                        showSnowOnLogo = showSnowOnLogos,
                        isSelected = controller.pinnedKey == item.compositeKey || controller.hoveredKey == item.compositeKey,
                        isDismissing = isDismissing,
                        onHoverChanged = { hovered ->
                            if (!isDismissing) controller.onLogoHoverChanged(item.compositeKey, hovered)
                        },
                        onClick = {
                            if (!isDismissing) controller.onLogoClick(item)
                        },
                    )
                }
            }
        }

        SubtleGearButton(
            connected = controller.hasAnyConnectedHost,
            palette = palette,
            onClick = { controller.showSettings = !controller.showSettings },
        )
    }
}

@Composable
private fun FramelessLayeredLogo(
    item: MonitoredConversation,
    palette: VisionGlassPalette,
    christmasEnabled: Boolean,
    showSnowOnLogo: Boolean,
    isSelected: Boolean,
    isDismissing: Boolean,
    onHoverChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val hoverGroup = remember { SpatialHoverEffectGroup.obtain() }

    LaunchedEffect(isHovered) {
        onHoverChanged(isHovered)
    }

    val slotWidth by animateDpAsState(
        targetValue = if (isDismissing) 0.dp else 64.dp,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "dismiss-width",
    )
    val dismissAlpha by animateFloatAsState(
        targetValue = if (isDismissing) 0f else 1f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "dismiss-alpha",
    )
    val dismissScale by animateFloatAsState(
        targetValue = if (isDismissing) 0.45f else 1f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "dismiss-scale",
    )
    val dismissShiftY by animateFloatAsState(
        targetValue = if (isDismissing) -28f else 0f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "dismiss-y",
    )

    val fgRes = when (item.agent) {
        AgentKind.DSH -> if (palette.isDark) R.drawable.ic_agent_dsh_fg_light else R.drawable.ic_agent_dsh_fg_dark
        else -> if (palette.isDark) R.drawable.ic_agent_antigravity_fg_light else R.drawable.ic_agent_antigravity_fg_dark
    }
    val hatRes = remember(item.compositeKey) { pickChristmasHatRes(item.compositeKey) }
    val slotHeight = if (christmasEnabled) 82.dp else 64.dp

    Box(
        modifier = Modifier
            .width(slotWidth)
            .height(slotHeight)
            .graphicsLayer(
                alpha = dismissAlpha,
                scaleX = dismissScale,
                scaleY = dismissScale,
                translationY = dismissShiftY,
            )
            .semantics { contentDescription = "${item.agent.displayName}: ${item.title}" }
            .spatialHoverEffectGroup(hoverGroup)
            .pointerInput(item.compositeKey) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Enter -> onHoverChanged(true)
                            PointerEventType.Exit -> onHoverChanged(false)
                            else -> Unit
                        }
                    }
                }
            }
            .hoverable(interactionSource = interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        contentAlignment = Alignment.BottomCenter,
    ) {
        // When popover card is collapsed, snow falls ONLY directly onto each circular Logo
        if (showSnowOnLogo && !isDismissing) {
            LocalizedSnowfallCanvas(
                flakeCount = 7,
                seed = item.compositeKey.hashCode(),
                isDark = palette.isDark,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .width(58.dp)
                    .height(34.dp),
            )
        }

        Box(
            modifier = Modifier
                .padding(bottom = 5.dp)
                .size(54.dp)
                .visionProGlass(
                    shape = CircleShape,
                    palette = palette,
                    borderWidthDp = if (isSelected) 1.6f else 1.1f,
                )
                .spatialHoverEffect { context ->
                    animation(hoverSpring(dampingRatio = 0.72f, stiffness = 950f, delayMillis = 0)) {
                        scale(if (context.isActive) 1.10f else 1f, origin = TransformOrigin.Center)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .spatialHoverEffect { context ->
                        animation(hoverSpring(dampingRatio = 0.68f, stiffness = 1050f, delayMillis = 0)) {
                            scale(if (context.isActive) 1.18f else 1f, origin = TransformOrigin.Center)
                            offset(x = 0.dp, y = if (context.isActive) (-3).dp else 0.dp)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(id = fgRes),
                    contentDescription = item.agent.displayName,
                    modifier = Modifier.size(32.dp),
                )
            }
        }

        // Cute random Christmas hat (A / B / C) hugging the circular top rim!
        if (christmasEnabled) {
            Image(
                painter = painterResource(id = hatRes),
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 7.dp)
                    .width(56.dp)
                    .height(29.dp)
                    .spatialHoverEffect { context ->
                        animation(hoverSpring(dampingRatio = 0.65f, stiffness = 950f, delayMillis = 0)) {
                            scale(if (context.isActive) 1.10f else 1f, origin = TransformOrigin.Center)
                            offset(x = 0.dp, y = if (context.isActive) (-3).dp else 0.dp)
                        }
                    },
            )
        }

        if (item.status == MonitorStatus.RUNNING) {
            val infiniteTransition = rememberInfiniteTransition(label = "running-pulse")
            val pulseAlpha by infiniteTransition.animateFloat(
                initialValue = 0.4f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 900),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "pulse-alpha",
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(5.dp)
                    .graphicsLayer(alpha = pulseAlpha)
                    .background(AppColors.appleAmber, CircleShape),
            )
        }

        val dotColor: Color? = when (item.status) {
            MonitorStatus.COMPLETED_UNREAD -> AppColors.appleGreen
            MonitorStatus.NEEDS_INPUT -> AppColors.appleBlue
            MonitorStatus.RUNNING -> null
        }

        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-1).dp, y = if (christmasEnabled) 22.dp else 1.dp)
                    .size(14.dp)
                    .spatialHoverEffect { context ->
                        animation(hoverSpring(dampingRatio = 0.65f, stiffness = 1000f, delayMillis = 0)) {
                            scale(if (context.isActive) 1.18f else 1f, origin = TransformOrigin.Center)
                            offset(
                                x = if (context.isActive) 2.dp else 0.dp,
                                y = if (context.isActive) (-2).dp else 0.dp,
                            )
                        }
                    }
                    .background(dotColor, CircleShape)
                    .border(2.dp, palette.dotBorder, CircleShape),
            )
        }
    }
}

@Composable
private fun AppleSessionDetailPopover(
    item: MonitoredConversation,
    palette: VisionGlassPalette,
    onAcknowledge: () -> Unit,
    onClose: () -> Unit,
) {
    val statusColor = when (item.status) {
        MonitorStatus.COMPLETED_UNREAD -> AppColors.appleGreen
        MonitorStatus.NEEDS_INPUT -> AppColors.appleBlue
        MonitorStatus.RUNNING -> AppColors.appleAmber
    }
    val statusShortLabel = when (item.status) {
        MonitorStatus.COMPLETED_UNREAD -> "已完成"
        MonitorStatus.NEEDS_INPUT -> "等待回答"
        MonitorStatus.RUNNING -> "执行中"
    }
    val agentFullLabel = when (item.agent) {
        AgentKind.DSH -> "DeepSeek Harness"
        AgentKind.ANTIGRAVITY -> "Antigravity"
        AgentKind.UNKNOWN -> "Agent"
    }

    val cardShape = RoundedCornerShape(26.dp)
    Column(
        modifier = Modifier
            .widthIn(min = 320.dp, max = 440.dp)
            .fillMaxWidth()
            .visionProGlass(shape = cardShape, palette = palette)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(statusColor, CircleShape),
                )
                Text(
                    text = statusShortLabel,
                    style = PicoTheme.typography.labelMedium,
                    color = statusColor,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "· $agentFullLabel",
                    style = PicoTheme.typography.labelSmall,
                    color = palette.textSecondary,
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Box(
                modifier = Modifier
                    .background(palette.pillFill, RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = item.hostDisplay().replace(" (", " · ").removeSuffix(")"),
                    style = PicoTheme.typography.bodyTiny,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Text(
            text = item.title,
            style = PicoTheme.typography.titleMedium,
            color = palette.textPrimary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .fillMaxHeight()
                    .background(statusColor.copy(alpha = 0.85f), CircleShape),
            )
            Text(
                text = "“${item.lastUserPrompt.ifBlank { "暂无提问摘要" }}”",
                style = PicoTheme.typography.bodySmall,
                color = palette.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.pillFill),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val footerParts = buildList {
                if (item.turnCount > 0) add("第 ${item.turnCount} 轮")
                if (item.updatedAtMs > 0L) add(formatShortTime(item.updatedAtMs))
            }
            Text(
                text = footerParts.joinToString(" · ").ifBlank { "实时同步中" },
                style = PicoTheme.typography.bodyTiny,
                color = palette.textSecondary,
            )

            if (item.status == MonitorStatus.RUNNING) {
                Button(
                    onClick = onClose,
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.pillFill,
                        contentColor = palette.textPrimary,
                    ),
                ) {
                    Text("收起", color = palette.textPrimary)
                }
            } else {
                Button(
                    onClick = onAcknowledge,
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = statusColor.copy(alpha = if (palette.isDark) 0.34f else 0.22f),
                        contentColor = palette.textPrimary,
                    ),
                ) {
                    Text("已查看", color = palette.textPrimary)
                }
            }
        }
    }
}

@Composable
private fun AppleIdlePill(
    connectionState: ConnectionState,
    hostName: String?,
    christmasEnabled: Boolean,
    palette: VisionGlassPalette,
    onClick: () -> Unit,
) {
    val dotColor = when (connectionState) {
        ConnectionState.CONNECTED -> AppColors.appleGreen
        ConnectionState.CONNECTING -> AppColors.appleAmber
        ConnectionState.ERROR -> PicoTheme.colorScheme.error
        ConnectionState.IDLE -> palette.textTertiary
    }
    val text = when (connectionState) {
        ConnectionState.CONNECTED -> if (christmasEnabled) {
            "❄ ${hostName ?: "局域网"} · 圣诞静默监听中"
        } else {
            "${hostName ?: "局域网"} · 静默监听中"
        }
        ConnectionState.CONNECTING -> "正在连接宿主机…"
        ConnectionState.ERROR -> "未连接宿主机 · 点击配置"
        ConnectionState.IDLE -> "点击配置局域网宿主机"
    }

    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .visionProGlass(shape = shape, palette = palette)
            .spatialHoverEffect(style = SpatialHoverStyle.Highlight)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(dotColor, CircleShape),
        )
        Text(
            text = text,
            style = PicoTheme.typography.bodySmall,
            color = palette.textPrimary,
        )
    }
}

@Composable
private fun SubtleGearButton(
    connected: Boolean,
    palette: VisionGlassPalette,
    onClick: () -> Unit,
) {
    val shape = CircleShape
    Box(
        modifier = Modifier
            .requiredSize(38.dp)
            .visionProGlass(shape = shape, palette = palette)
            .then(
                if (!connected) Modifier.border(1.2.dp, PicoTheme.colorScheme.error, shape) else Modifier,
            )
            .spatialHoverEffect(style = SpatialHoverStyle.Highlight)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(
                id = if (palette.isDark) R.drawable.ic_settings_gear else R.drawable.ic_settings_gear_dark,
            ),
            contentDescription = "局域网设置",
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun GlassPillAction(
    label: String,
    palette: VisionGlassPalette,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) palette.activePillFill else palette.pillFill, shape)
            .border(
                width = 1.dp,
                color = if (selected) AppColors.appleBlue.copy(alpha = 0.7f) else palette.textPrimary.copy(alpha = 0.16f),
                shape = shape,
            )
            .spatialHoverEffect(style = SpatialHoverStyle.Highlight)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = PicoTheme.typography.labelSmall,
            color = palette.textPrimary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun HostEndpointChip(
    status: HostRuntimeStatus,
    palette: VisionGlassPalette,
    onRemove: () -> Unit,
) {
    val dotColor = when (status.connectionState) {
        ConnectionState.CONNECTED -> AppColors.appleGreen
        ConnectionState.CONNECTING -> AppColors.appleAmber
        ConnectionState.ERROR -> PicoTheme.colorScheme.error
        ConnectionState.IDLE -> palette.textTertiary
    }
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(palette.pillFill, shape)
            .border(1.dp, palette.textPrimary.copy(alpha = 0.16f), shape)
            .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(dotColor, CircleShape),
        )
        Text(
            text = status.displayLabel,
            style = PicoTheme.typography.labelSmall,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "×",
                style = PicoTheme.typography.labelSmall,
                color = palette.textSecondary,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun AppleSettingsPopover(
    controller: MonitorController,
    palette: VisionGlassPalette,
) {
    var urlInput by remember { mutableStateOf("") }
    var tokenInput by remember { mutableStateOf("") }

    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .widthIn(min = 360.dp, max = 500.dp)
            .fillMaxWidth()
            .visionProGlass(shape = shape, palette = palette)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "多机局域网连接与外观",
                style = PicoTheme.typography.titleSmall,
                color = palette.textPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassPillAction(
                    label = "深色透明",
                    palette = palette,
                    selected = palette.isDark,
                    onClick = { controller.setThemeMode("dark") },
                )
                GlassPillAction(
                    label = "浅色玻璃",
                    palette = palette,
                    selected = !palette.isDark,
                    onClick = { controller.setThemeMode("light") },
                )
            }
        }

        // Connected / configured PC hosts list (multi-IP support) + Christmas snow toggle
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(controller.hostStatuses, key = { it.config.baseUrl }) { hostStatus ->
                HostEndpointChip(
                    status = hostStatus,
                    palette = palette,
                    onRemove = { controller.removeHost(hostStatus.config.baseUrl) },
                )
            }
            item(key = "christmas-toggle") {
                GlassPillAction(
                    label = if (controller.christmasEnabled) "❄ 圣诞飘雪：开" else "❄ 圣诞飘雪：关",
                    palette = palette,
                    selected = controller.christmasEnabled,
                    onClick = { controller.toggleChristmasMode() },
                )
            }
        }

        // UDP auto-discovered hosts not yet added
        val addedUrls = controller.hostStatuses.map { it.config.baseUrl }.toSet()
        val newDiscovered = controller.discoveredHosts.filter { it.baseUrl !in addedUrls }
        if (newDiscovered.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(newDiscovered, key = { it.baseUrl }) { host ->
                    GlassPillAction(
                        label = "+ 发现: ${host.hostname} (${host.baseUrl.removePrefix("http://")})",
                        palette = palette,
                        onClick = { controller.selectDiscoveredHost(host) },
                    )
                }
            }
        }

        // Add new LAN PC IP input row (explicit dark/light TextField colors)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                modifier = Modifier.weight(1.4f),
                placeholder = { Text("192.168.1.88:7890", color = palette.textSecondary) },
                colors = TextFieldDefaults.textFieldColors(
                    backgroundColor = palette.inputBg,
                    focusedColor = palette.inputFocusedBg,
                    textColor = palette.textPrimary,
                    placeholderColor = palette.textSecondary,
                    errorColor = PicoTheme.colorScheme.error,
                ),
            )
            TextField(
                value = tokenInput,
                onValueChange = { tokenInput = it },
                modifier = Modifier.weight(0.65f),
                placeholder = { Text("Token", color = palette.textSecondary) },
                colors = TextFieldDefaults.textFieldColors(
                    backgroundColor = palette.inputBg,
                    focusedColor = palette.inputFocusedBg,
                    textColor = palette.textPrimary,
                    placeholderColor = palette.textSecondary,
                    errorColor = PicoTheme.colorScheme.error,
                ),
            )
            Button(
                onClick = {
                    if (urlInput.isNotBlank()) {
                        controller.addOrUpdateHost(urlInput, tokenInput)
                        urlInput = ""
                        tokenInput = ""
                    }
                },
                size = ButtonDefaults.Small,
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.activePillFill,
                    contentColor = palette.textPrimary,
                ),
            ) {
                Text("添加", color = palette.textPrimary)
            }
        }

        controller.errorMessage?.let { err ->
            Text(
                text = err,
                style = PicoTheme.typography.bodyTiny,
                color = PicoTheme.colorScheme.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (controller.hasAnyConnectedHost) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                if (BuildConfig.DEBUG) {
                    item {
                        GlassPillAction(
                            label = "模拟 AGY 绿点",
                            palette = palette,
                            onClick = { controller.triggerDemo(AgentKind.ANTIGRAVITY, "COMPLETED") },
                        )
                    }
                    item {
                        GlassPillAction(
                            label = "模拟 dsh 蓝点",
                            palette = palette,
                            onClick = { controller.triggerDemo(AgentKind.DSH, "NEEDS_INPUT") },
                        )
                    }
                }
                item {
                    GlassPillAction(
                        label = "全部已查看",
                        palette = palette,
                        onClick = { controller.acknowledgeAllCompleted() },
                    )
                }
            }
        }
    }
}

private fun formatShortTime(epochMs: Long): String {
    val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
    return formatter.format(Date(epochMs))
}
