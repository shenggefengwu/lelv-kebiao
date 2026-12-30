package com.lelv.timetable.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lelv.timetable.ui.theme.LocalIsDark
import com.lelv.timetable.ui.theme.LyGlassEdge
import com.lelv.timetable.ui.theme.LyInk
import com.lelv.timetable.ui.theme.LyLabelMuted
import com.lelv.timetable.ui.theme.LyMistBottom
import com.lelv.timetable.ui.theme.LyMistMiddle
import com.lelv.timetable.ui.theme.LyMistTop

/** OriginOS 7 风玻璃卡片圆角（与乐律管家共用同一套几何）。 */
val Os7Shape = RoundedCornerShape(24.dp)

/** 卡片主题色调（只做极淡的角落染色，不改变玻璃底色）。 */
enum class LyCardTone { PLAIN, SKY, JADE, AMBER, ROSE, LAVENDER }

@Composable
fun lyToneColor(tone: LyCardTone): Color = when (tone) {
    LyCardTone.PLAIN -> MaterialTheme.colorScheme.primary
    LyCardTone.SKY -> MaterialTheme.colorScheme.primary
    LyCardTone.JADE -> Color(0xFF0B8A73)
    LyCardTone.AMBER -> MaterialTheme.colorScheme.tertiary
    LyCardTone.ROSE -> MaterialTheme.colorScheme.error
    LyCardTone.LAVENDER -> Color(0xFF6C5BA8)
}

@Composable
fun os7GlassBrush(): Brush = if (LocalIsDark.current) {
    Brush.linearGradient(
        listOf(
            Color(0xFF1C2739).copy(alpha = 0.88f),
            Color(0xFF121B2C).copy(alpha = 0.80f),
        ),
    )
} else {
    Brush.linearGradient(
        listOf(
            Color(0xFFFCFDFF).copy(alpha = 0.90f),
            Color(0xFFF1F7FF).copy(alpha = 0.72f),
        ),
    )
}

@Composable
fun os7GlassBorderBrush(): Brush = if (LocalIsDark.current) {
    Brush.linearGradient(listOf(Color.White.copy(alpha = 0.24f), Color(0xFF2C3B54).copy(alpha = 0.55f)))
} else {
    Brush.linearGradient(listOf(Color.White.copy(alpha = 0.96f), LyGlassEdge.copy(alpha = 0.88f)))
}

@Composable
fun Os7GlassCard(
    modifier: Modifier = Modifier,
    tone: LyCardTone = LyCardTone.PLAIN,
    contentPadding: Dp = 14.dp,
    hintTitle: String = "",
    hints: List<String> = emptyList(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val dark = LocalIsDark.current
    var showHints by remember { mutableStateOf(false) }
    val toneColor = if (tone == LyCardTone.PLAIN) null else lyToneColor(tone)
    val glass = os7GlassBrush()
    val borderBrush = os7GlassBorderBrush()
    val shape = Os7Shape

    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(glass)
            .then(
                if (toneColor != null) {
                    Modifier.drawBehind {
                        val center = Offset(size.width * 0.9f, 0f)
                        val radius = size.width * 0.66f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    toneColor.copy(alpha = if (dark) 0.22f else 0.15f),
                                    Color.Transparent,
                                ),
                                center = center,
                                radius = radius,
                            ),
                            radius = radius,
                            center = center,
                        )
                    }
                } else {
                    Modifier
                },
            )
            .border(1.dp, borderBrush, shape)
            // v1.0.1：冷雾玻璃流光（乐律管家 Frost.kt os7Sheen 同款，5% 白斜向扫光，6.5s 一圈；退后台 / 减少动画时静止）。
            .os7Sheen()
            .then(
                if (hints.isNotEmpty()) {
                    Modifier.pointerInput(hints) {
                        detectTapGestures(onLongPress = { showHints = true })
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        Column(Modifier.fillMaxWidth().padding(contentPadding), content = content)
    }

    if (showHints && hints.isNotEmpty()) {
        Os7HintsDialog(
            title = hintTitle.ifBlank { "小提示" },
            hints = hints,
            onDismiss = { showHints = false },
        )
    }
}

/** 无内边距玻璃卡：内容区自己决定 padding；长按弹提示。 */
@Composable
fun Os7GroupCard(
    modifier: Modifier = Modifier,
    tone: LyCardTone = LyCardTone.PLAIN,
    hintTitle: String = "",
    hints: List<String> = emptyList(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Os7GlassCard(
        modifier = modifier,
        tone = tone,
        contentPadding = 0.dp,
        hintTitle = hintTitle,
        hints = hints,
        content = content,
    )
}

@Composable
private fun Os7HintsDialog(title: String, hints: List<String>, onDismiss: () -> Unit) {
    LyAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                hints.forEach { hint ->
                    Text(
                        "· $hint",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("知道了") } },
    )
}

@Composable
fun Os7Tag(text: String, color: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(999.dp)
    Text(
        text,
        fontSize = 9.5.sp,
        lineHeight = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = color,
        maxLines = 1,
        modifier = modifier
            .clip(shape)
            .background(color.copy(alpha = 0.13f))
            .border(0.6.dp, color.copy(alpha = 0.26f), shape)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

@Composable
fun Os7Switch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    // v1.0.1：开关切换带 Toggle 语义触感（Android 14+ 为 TOGGLE_ON，低版本降级 CLOCK_TICK），与乐律管家一致。
    val haptic = rememberLyHaptic()
    Switch(
        checked = checked,
        onCheckedChange = { next ->
            haptic(LyHaptic.Toggle)
            onCheckedChange(next)
        },
        enabled = enabled,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = MaterialTheme.colorScheme.primary,
            checkedBorderColor = MaterialTheme.colorScheme.primary,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f),
            uncheckedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
        ),
    )
}

@Composable
fun Os7PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    solid: Boolean = true,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(999.dp)
    val active = enabled && !loading
    val bg = if (solid) {
        accent.copy(alpha = if (enabled) 1f else 0.38f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.62f)
    }
    val fg = if (solid) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Box(
        modifier
            .heightIn(min = 42.dp)
            .clip(shape)
            .background(bg)
            .then(
                if (solid) Modifier
                else Modifier.border(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f), shape),
            )
            // v1.0.1：改用乐律管家同款 os7PressFx —— 弹簧缩放 0.96 + 强调描边辉光 + 顶部受光 + Tap 触感。
            .os7PressFx(shape = shape, onClick = onClick, enabled = active, haptic = LyHaptic.Tap)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(15.dp),
                strokeWidth = 2.dp,
                color = fg,
            )
        } else {
            Text(
                text,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) fg else fg.copy(alpha = 0.6f),
                maxLines = 2,
                textAlign = TextAlign.Center,
                lineHeight = 16.sp,
            )
        }
    }
}

/**
 * 乐律风弹窗：26dp 大圆角、实底、最大 460dp 宽；内容超长时由调用方内部滚动，
 * 整窗限制最大高度避免超过屏幕。
 *
 * v1.0.1：卡面入场改用乐律管家 Origin.kt 同款 os7DialogEntrance（0.94 → 1 + 14dp 上浮 + 190ms 淡入），
 * 遮罩不动、只有卡面缩放上浮；旧的 pressScaleOnly 已统一迁到 Motion.kt（SpatialFast 弹簧版）。
 */
@Composable
fun LyAlertDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
) {
    val dark = LocalIsDark.current
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .widthIn(max = 460.dp)
                .heightIn(max = 720.dp)
                .os7DialogEntrance(),
            shape = RoundedCornerShape(26.dp),
            color = if (dark) Color(0xFF1B2538) else Color(0xFFF9FBFF),
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                if (dark) Color.White.copy(alpha = 0.14f) else Color.White,
            ),
            shadowElevation = 14.dp,
            tonalElevation = 0.dp,
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    title()
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.weight(1f, fill = false)) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                        text()
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (dismissButton != null) {
                        dismissButton()
                        Spacer(Modifier.width(6.dp))
                    }
                    confirmButton()
                }
            }
        }
    }
}

// v1.0.2：旧的静态 LyPageBackdrop（渐变 + 三个光晕 + 轨道环）已移除，
// App 内全局背景统一由 AuroraBackdrop.kt 的 LyAuroraBackdrop() 提供
// （乐律管家同款生成式极光动画界面，含时光色律时段氛围）。

@Composable
fun LyPageHeader(
    title: String,
    subtitle: String?,
    accent: Color,
    onBack: () -> Unit,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val shape = CircleShape
    val haptic = rememberLyHaptic()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(shape)
                .background(os7GlassBrush())
                .border(0.9.dp, os7GlassBorderBrush(), shape)
                .pressScaleOnly(pressedScale = 0.94f)
                .clickable {
                    haptic(LyHaptic.Tap)
                    onBack()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "返回",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(19.dp),
            )
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                title,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
        trailing?.invoke(this)
    }
}

enum class LyGenArt { TIMETABLE, SEAL_OK }
enum class GenMotion { BREATH, SPARKLE }

/** 生成式小徽章（乐律管家同款语义）：柔和光晕 + 水晶感圆角方块 + 功能图形。 */
@Composable
fun GenArtIcon(
    res: LyGenArt,
    size: Dp,
    contentDescription: String?,
    motion: GenMotion = GenMotion.BREATH,
    glow: Color = MaterialTheme.colorScheme.primary,
) {
    // v1.0.1：呼吸动效受 LocalFxRunning（退后台冻结）/ LocalLightFxEnabled / LocalReduceMotion 统一约束，
    // 静止时停在 1.0，不再在后台空转动画（与乐律管家 GenArtIcon 的处理一致）。
    val fx = LocalFxRunning.current && LocalLightFxEnabled.current && !LocalReduceMotion.current
    val transition = rememberInfiniteTransition(label = "genArt")
    val pulse by transition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(1700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "genArtPulse",
    )
    val scale = if (motion == GenMotion.BREATH && fx) pulse else 1f
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                val side = this.size.minDimension
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glow.copy(alpha = 0.30f), Color.Transparent),
                        center = center,
                        radius = side * 0.62f,
                    ),
                    radius = side * 0.62f,
                    center = center,
                )
                val inset = side * 0.17f
                val radius = side * 0.22f
                val topLeft = Offset(inset, inset)
                val rectSize = Size(side - inset * 2, side - inset * 2)
                val path = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = topLeft.x,
                            top = topLeft.y,
                            right = topLeft.x + rectSize.width,
                            bottom = topLeft.y + rectSize.height,
                            cornerRadius = CornerRadius(radius, radius),
                        ),
                    )
                }
                drawPath(
                    path = path,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.96f),
                            glow.copy(alpha = 0.22f),
                        ),
                        start = topLeft,
                        end = Offset(topLeft.x + rectSize.width, topLeft.y + rectSize.height),
                    ),
                )
                drawPath(
                    path = path,
                    color = Color.White.copy(alpha = 0.92f),
                    style = Stroke(width = 1.dp.toPx()),
                )
                // 高光小星点
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = side * 0.035f,
                    center = Offset(side * 0.74f, side * 0.28f),
                )
            },
    ) {
        Icon(
            imageVector = if (res == LyGenArt.TIMETABLE) Icons.Outlined.CalendarMonth else Icons.Outlined.CheckCircle,
            contentDescription = contentDescription,
            tint = glow,
            modifier = Modifier.size(size * 0.42f).align(Alignment.Center),
        )
    }
}