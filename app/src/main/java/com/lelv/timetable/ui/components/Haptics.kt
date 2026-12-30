package com.lelv.timetable.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView

/**
 * 乐律课表 v1.0.1 · 语义触感层（与乐律管家 Haptics.kt 逐行一致）
 *
 * 全 App 只用 8 种语义，不写裸常量；底层用 View.performHapticFeedback：
 * - 不需要 VIBRATE 权限；
 * - 自动遵循系统「触感反馈」总开关；
 * - 再叠加 App 内开关 [LocalVibrateEnabled]（由 MainActivity 注入，默认允许）。
 */
enum class LyHaptic { Tap, Toggle, Tick, Confirm, Reject, LongPress, GestureStart, GestureEnd }

/** 是否允许 App 内触感（默认允许）。 */
val LocalVibrateEnabled = staticCompositionLocalOf { true }

/**
 * 语义 → HapticFeedbackConstants 映射（纯函数，可单测）。
 * 低版本无对应常量时统一降级到全 API 可用的常量。
 */
fun lyHapticConstant(haptic: LyHaptic, sdk: Int = Build.VERSION.SDK_INT): Int = when (haptic) {
    LyHaptic.Tap -> HapticFeedbackConstants.VIRTUAL_KEY
    LyHaptic.Toggle ->
        if (sdk >= 34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.CLOCK_TICK
    LyHaptic.Tick -> HapticFeedbackConstants.CLOCK_TICK
    LyHaptic.Confirm ->
        if (sdk >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
    LyHaptic.Reject ->
        if (sdk >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
    LyHaptic.LongPress -> HapticFeedbackConstants.CONTEXT_CLICK
    LyHaptic.GestureStart ->
        if (sdk >= 34) HapticFeedbackConstants.GESTURE_START else HapticFeedbackConstants.VIRTUAL_KEY
    LyHaptic.GestureEnd ->
        if (sdk >= 34) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.VIRTUAL_KEY
}

/** 直接对 View 触发语义触感（非 @Composable 场景用）。 */
fun View.performLyHaptic(haptic: LyHaptic) {
    runCatching { performHapticFeedback(lyHapticConstant(haptic)) }
}

/** 组合内入口：返回 (LyHaptic) -> Unit，自动尊重 App 开关。 */
@Composable
fun rememberLyHaptic(): (LyHaptic) -> Unit {
    val view = LocalView.current
    val enabled = LocalVibrateEnabled.current
    return { haptic -> if (enabled) view.performLyHaptic(haptic) }
}