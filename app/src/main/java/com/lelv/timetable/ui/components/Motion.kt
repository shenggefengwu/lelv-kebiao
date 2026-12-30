package com.lelv.timetable.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ─────────────────────────────────────────────────────────────────────────────
// 乐律课表 v1.0.1 · 动画内核：与乐律管家（LifeAgent）Motion 2.0 同一套令牌，逐行对齐。
//
// 位移 / 尺寸 / 圆角 / 缩放 → Spatial 家族（允许轻微过冲）
// 颜色 / 透明度 / 模糊     → Effect 家族（不允许过冲）
// 六枚令牌数值对齐 Material 3 Expressive：
//   Spatial 0.6/800、0.8/380、0.8/200；Effects 1.0/3800、1.0/1600、1.0/800
// 降级：系统关闭动画（ANIMATOR_DURATION_SCALE=0）或省电模式 → LocalReduceMotion=true，
// 所有弹簧返回 snap()，循环动效在调用方看 LocalReduceMotion 自行静止。
// ─────────────────────────────────────────────────────────────────────────────

/** 用户在系统设置关闭动画或处于省电模式时为 true；由 LeLvTheme 统一注入。 */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** 六枚弹簧令牌（dampingRatio / stiffness）。 */
enum class LySpringToken(val dampingRatio: Float, val stiffness: Float) {
    SpatialFast(0.6f, 800f),
    SpatialDefault(0.8f, 380f),
    SpatialSlow(0.8f, 200f),
    EffectFast(1.0f, 3800f),
    EffectDefault(1.0f, 1600f),
    EffectSlow(1.0f, 800f),
    ;

    /** 纯函数返回 Compose SpringSpec，便于在非 @Composable 处使用。 */
    fun <T> spec(): SpringSpec<T> = spring(dampingRatio = dampingRatio, stiffness = stiffness)
}

/** 令牌入口对象：调用点只认令牌，不写魔数。 */
object LySprings {
    fun <T> spatialFast(): SpringSpec<T> = LySpringToken.SpatialFast.spec()
    fun <T> spatialDefault(): SpringSpec<T> = LySpringToken.SpatialDefault.spec()
    fun <T> spatialSlow(): SpringSpec<T> = LySpringToken.SpatialSlow.spec()
    fun <T> effectFast(): SpringSpec<T> = LySpringToken.EffectFast.spec()
    fun <T> effectDefault(): SpringSpec<T> = LySpringToken.EffectDefault.spec()
    fun <T> effectSlow(): SpringSpec<T> = LySpringToken.EffectSlow.spec()
}

/** 尊重 LocalReduceMotion 的弹簧入口：降级时直接到终态（snap）。 */
@Composable
fun <T> lySpring(token: LySpringToken): FiniteAnimationSpec<T> =
    if (LocalReduceMotion.current) snap() else token.spec()

/** 尊重 LocalReduceMotion 的无限循环系数：降级时返回静态值。 */
@Composable
fun lyLoopFactor(): Float = if (LocalReduceMotion.current) 0f else 1f

/**
 * 全局按压反馈：不接管点击，只观察手势给元素一个很轻的按压缩放（与乐律管家同一实现）。
 *
 * 压入 / 回弹统一用 SpatialFast 弹簧令牌（0.6 / 800），LocalReduceMotion 时完全不动。
 * 默认 0.965（3.5%），小图标按钮在调用处会略加大（如 0.93f）。
 */
@Composable
fun Modifier.pressScaleOnly(
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
): Modifier {
    if (!enabled) return this
    val reduce = LocalReduceMotion.current
    if (reduce) return this
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    return this
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
        .pointerInput(enabled, pressedScale) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                scope.launch {
                    scale.animateTo(
                        targetValue = pressedScale,
                        animationSpec = LySprings.spatialFast(),
                    )
                }
                waitForUpOrCancellation()
                scope.launch {
                    scale.animateTo(
                        targetValue = 1f,
                        animationSpec = LySprings.spatialFast(),
                    )
                }
            }
        }
}

/** 首屏 / 网格的阶梯入场：每张卡延迟 45ms，最多叠 10 层，滚动重建时不会拖沓。 */
@Composable
fun StaggeredReveal(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reduce = LocalReduceMotion.current
    var visible by remember { mutableStateOf(reduce) }
    LaunchedEffect(Unit) {
        if (!reduce) delay(index.coerceIn(0, 10) * 45L)
        visible = true
    }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (reduce) EnterTransition.None else fadeIn(tween(260)) + slideInVertically(
            animationSpec = LySpringToken.SpatialDefault.spec(),
            initialOffsetY = { it / 5 },
        ),
        exit = if (reduce) ExitTransition.None else fadeOut(tween(120)),
    ) {
        content()
    }
}

/** 数值切换时的轻量翻牌：向上滑入、向下淡出，避免统计数字硬跳（EffectFast 令牌）。 */
@Composable
fun AnimatedValueText(
    value: String,
    modifier: Modifier = Modifier,
    content: @Composable (String) -> Unit,
) {
    val reduce = LocalReduceMotion.current
    AnimatedContent(
        targetState = value,
        modifier = modifier,
        transitionSpec = {
            if (reduce) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                (slideInVertically(LySpringToken.EffectFast.spec()) { it / 3 } + fadeIn(LySpringToken.EffectFast.spec())) togetherWith
                    (slideOutVertically(LySpringToken.EffectFast.spec()) { -it / 3 } + fadeOut(LySpringToken.EffectFast.spec()))
            }
        },
        label = "animatedValue",
    ) { current ->
        content(current)
    }
}

/**
 * 页面首次进入：整页 360ms 淡入 + 轻微上浮，只跑一次。
 *
 * 不用 AnimatedVisibility 包整棵页面树，避免滚动容器在首帧被测量成 0 高；
 * 这里只改 graphicsLayer，不参与布局，滚动位置和测量结果都不受影响。
 */
@Composable
fun Modifier.pageEnter(
    enabled: Boolean = true,
    travel: Dp = 10.dp,
): Modifier {
    if (!enabled) return this
    if (LocalReduceMotion.current) return this
    val density = LocalDensity.current
    val travelPx = with(density) { travel.toPx() }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 360,
                easing = FastOutSlowInEasing,
            ),
        )
    }
    return this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * travelPx
    }
}

/**
 * 进度从 0 长到目标值，用于圆环、占比条等“静态读数”。
 * target 变化时会从当前值继续补间，不会先跳回 0。LocalReduceMotion 时直接返回目标值。
 */
@Composable
fun rememberAnimatedFraction(
    target: Float,
    durationMillis: Int = 900,
): Float {
    val clamped = target.coerceIn(0f, 1f)
    if (LocalReduceMotion.current) return clamped
    val progress = remember { Animatable(0f) }
    LaunchedEffect(clamped) {
        progress.animateTo(
            targetValue = clamped,
            animationSpec = tween(
                durationMillis = durationMillis,
                easing = FastOutSlowInEasing,
            ),
        )
    }
    return progress.value
}

/** 轻量呼吸系数，供状态点、在线标识等静态状态复用。LocalReduceMotion 时静止为 max。 */
@Composable
fun rememberBreathingAlpha(
    min: Float = 0.56f,
    max: Float = 1f,
    durationMillis: Int = 1900,
): Float {
    if (LocalReduceMotion.current) return max
    val transition = rememberInfiniteTransition(label = "breathe")
    val alpha by transition.animateFloat(
        initialValue = min,
        targetValue = max,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = durationMillis,
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breatheAlpha",
    )
    return alpha
}

/** 颜色过渡的统一轻量包装（Effect 家族不过冲）；供需要令牌化颜色动画的组件使用。 */
@Composable
fun lyAnimatedColorState(targetValue: Color, token: LySpringToken = LySpringToken.EffectFast) =
    animateColorAsState(
        targetValue = targetValue,
        animationSpec = if (LocalReduceMotion.current) snap() else token.spec(),
        label = "lyColor",
    )

/** 浮动动画的统一轻量包装（Spatial 家族）。 */
@Composable
fun lyAnimatedDpState(targetValue: Dp, token: LySpringToken = LySpringToken.SpatialFast) =
    animateDpAsState(
        targetValue = targetValue,
        animationSpec = if (LocalReduceMotion.current) snap() else token.spec(),
        label = "lyDp",
    )

/** 数值动画的统一轻量包装（Spatial 家族）。 */
@Composable
fun lyAnimatedFloatState(targetValue: Float, token: LySpringToken = LySpringToken.SpatialFast) =
    animateFloatAsState(
        targetValue = targetValue,
        animationSpec = if (LocalReduceMotion.current) snap() else token.spec(),
        label = "lyFloat",
    )