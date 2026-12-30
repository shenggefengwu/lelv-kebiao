package com.lelv.timetable.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.lelv.timetable.ui.theme.LocalIsDark

/**
 * 乐律课表 v1.0.1 · 交互光效（移植自乐律管家 Frost.kt / Origin.kt 的 OriginOS 7 光影层）
 *
 * 这里只搬运「不依赖真背景模糊」的轻量光效：
 * - [LocalLightFxEnabled]：交互光效总开关（本应用固定开启）；
 * - [LocalFxRunning]：页面处于前台（ON_RESUME）时为 true，退到后台循环动效自动停；
 * - [Modifier.os7Sheen]：玻璃卡缓慢斜向扫过的流光；
 * - [Modifier.os7PressFx]：按压缩放弹簧 + 强调描边辉光 + 顶部受光 + 语义触感（替代裸 clickable）；
 * - [Modifier.os7ActiveGlow]：激活态呼吸辉光；
 * - [Modifier.os7DialogEntrance]：弹窗卡面 0.94 → 1 + 14dp 上浮 + 190ms 淡入。
 */
val LocalLightFxEnabled = staticCompositionLocalOf { true }
val LocalFxRunning = staticCompositionLocalOf { true }

/** 玻璃流光：缓慢斜向扫过的微光带（OriginOS 光影美学），关开关 / 退后台 / 减少动画时静止。 */
@Composable
fun Modifier.os7Sheen(intensity: Float = 0.05f): Modifier {
    val fx = LocalLightFxEnabled.current && LocalFxRunning.current && !LocalReduceMotion.current
    val dark = LocalIsDark.current
    val alpha = if (dark) intensity * 0.7f else intensity
    if (!fx) return this
    val transition = rememberInfiniteTransition(label = "sheen")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(6500, easing = LinearEasing), RepeatMode.Restart),
        label = "sheenT",
    )
    return this.drawWithContent {
        drawContent()
        val w = size.width
        val h = size.height
        val cx = -w * 0.6f + (w * 1.6f) * t
        drawRect(
            brush = Brush.linearGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = alpha), Color.Transparent),
                start = Offset(cx - w * 0.25f, 0f),
                end = Offset(cx + w * 0.25f, h),
            ),
        )
    }
}

/**
 * 按压光效：弹簧缩放 + 强调描边辉光 + 顶部受光；替代裸 clickable。
 *
 * 注意：这里已经有弹簧缩放 + 描边辉光，不能再叠 Material 默认 ripple（显式 ripple 不读主题
 * LocalIndication，会在圆角卡片上露出方形水波）；触摸反馈只保留自定义光效 + 可选触感。
 */
@Composable
fun Modifier.os7PressFx(
    shape: Shape,
    onClick: () -> Unit,
    enabled: Boolean = true,
    haptic: LyHaptic? = null,
): Modifier {
    val fx = LocalLightFxEnabled.current && !LocalReduceMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && fx) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
        label = "pressScale",
    )
    val glow by animateFloatAsState(
        targetValue = if (pressed && fx) 1f else 0f,
        animationSpec = tween(110),
        label = "pressGlow",
    )
    val accent = MaterialTheme.colorScheme.primary
    val fire = rememberLyHaptic()
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clip(shape)
        .drawBehind {
            if (glow > 0.01f) {
                drawRoundRect(
                    color = accent.copy(alpha = 0.38f * glow),
                    cornerRadius = CornerRadius(cornerPx(shape)),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.16f * glow), Color.Transparent),
                        startY = 0f,
                        endY = size.height * 0.6f,
                    ),
                )
            }
        }
        .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
            if (haptic != null) fire(haptic)
            onClick()
        }
}

/** 激活态呼吸辉光。 */
@Composable
fun Modifier.os7ActiveGlow(active: Boolean): Modifier {
    val fx = LocalLightFxEnabled.current && LocalFxRunning.current && !LocalReduceMotion.current
    if (!active || !fx) return this
    val accent = MaterialTheme.colorScheme.primary
    val transition = rememberInfiniteTransition(label = "glow")
    val a by transition.animateFloat(
        initialValue = 0.11f,
        targetValue = 0.21f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse),
        label = "glowA",
    )
    return this.drawBehind {
        drawCircle(
            brush = Brush.radialGradient(listOf(accent.copy(alpha = a), Color.Transparent)),
            radius = 40.dp.toPx(),
            center = Offset(size.width / 2, size.height / 2),
        )
    }
}

/** 统一圆角半径（本项目玻璃形状均为等圆角 RoundedCornerShape / Circle）。 */
private fun DrawScope.cornerPx(shape: Shape): Float = when (shape) {
    is RoundedCornerShape -> shape.topStart.toPx(size, this)
    CircleShape -> size.minDimension / 2f
    else -> 0f
}

// ─────────────────────────────────────────────────────────────────────────────
// 弹窗入场（乐律管家 Origin.kt 同款）：0.94 → 1 的轻微上浮 + 190ms 淡入。
// 只作用于弹窗卡面，不动 Dialog 遮罩，避免满屏黑幕也跟着缩放。
// ─────────────────────────────────────────────────────────────────────────────

private data class LyDialogEntrance(
    val scale: Float,
    val alpha: Float,
    val offsetY: androidx.compose.ui.unit.Dp,
)

@Composable
private fun rememberDialogEntrance(): LyDialogEntrance {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val scale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.94f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
        label = "os7DialogScale",
    )
    val alpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(190),
        label = "os7DialogAlpha",
    )
    val offsetY by animateDpAsState(
        targetValue = if (entered) 0.dp else 14.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 520f),
        label = "os7DialogOffset",
    )
    return LyDialogEntrance(scale, alpha, offsetY)
}

/** 给 Dialog 的卡面复用同一套入场；不改变调用方的布局（只做 graphicsLayer 缩放 / 透明 + offset 上浮）。 */
@Composable
fun Modifier.os7DialogEntrance(): Modifier {
    val entrance = rememberDialogEntrance()
    return this
        .offset(y = entrance.offsetY)
        .graphicsLayer {
            scaleX = entrance.scale
            scaleY = entrance.scale
            alpha = entrance.alpha
        }
}