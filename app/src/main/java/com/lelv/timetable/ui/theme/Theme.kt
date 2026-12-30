package com.lelv.timetable.ui.theme

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lelv.timetable.ui.components.LocalLightFxEnabled
import com.lelv.timetable.ui.components.LocalReduceMotion

private val LightColors = lightColorScheme(
    primary = BlueLightPrimary,
    onPrimary = BlueLightOnPrimary,
    primaryContainer = BlueLightPrimaryContainer,
    onPrimaryContainer = BlueLightOnPrimaryContainer,
    inversePrimary = BlueLightInversePrimary,
    secondary = BlueLightSecondary,
    onSecondary = BlueLightOnSecondary,
    secondaryContainer = BlueLightSecondaryContainer,
    onSecondaryContainer = BlueLightOnSecondaryContainer,
    tertiary = BlueLightTertiary,
    onTertiary = BlueLightOnTertiary,
    tertiaryContainer = BlueLightTertiaryContainer,
    onTertiaryContainer = BlueLightOnTertiaryContainer,
    error = BlueLightError,
    onError = BlueLightOnError,
    errorContainer = BlueLightErrorContainer,
    onErrorContainer = BlueLightOnErrorContainer,
    background = BlueLightBackground,
    onBackground = BlueLightOnBackground,
    surface = BlueLightSurface,
    onSurface = BlueLightOnSurface,
    surfaceVariant = BlueLightSurfaceVariant,
    onSurfaceVariant = BlueLightOnSurfaceVariant,
    outline = BlueLightOutline,
    outlineVariant = BlueLightOutlineVariant,
    surfaceContainerLowest = BlueLightContainerLowest,
    surfaceContainerLow = BlueLightContainerLow,
    surfaceContainer = BlueLightContainer,
    surfaceContainerHigh = BlueLightContainerHigh,
    surfaceContainerHighest = BlueLightContainerHighest,
    inverseSurface = BlueLightInverseSurface,
    inverseOnSurface = BlueLightInverseOnSurface,
)

private val DarkColors = darkColorScheme(
    primary = BlueDarkPrimary,
    onPrimary = BlueDarkOnPrimary,
    primaryContainer = BlueDarkPrimaryContainer,
    onPrimaryContainer = BlueDarkOnPrimaryContainer,
    inversePrimary = BlueDarkInversePrimary,
    secondary = BlueDarkSecondary,
    onSecondary = BlueDarkOnSecondary,
    secondaryContainer = BlueDarkSecondaryContainer,
    onSecondaryContainer = BlueDarkOnSecondaryContainer,
    tertiary = BlueDarkTertiary,
    onTertiary = BlueDarkOnTertiary,
    tertiaryContainer = BlueDarkTertiaryContainer,
    onTertiaryContainer = BlueDarkOnTertiaryContainer,
    error = BlueDarkError,
    onError = BlueDarkOnError,
    errorContainer = BlueDarkErrorContainer,
    onErrorContainer = BlueDarkOnErrorContainer,
    background = BlueDarkBackground,
    onBackground = BlueDarkOnBackground,
    surface = BlueDarkSurface,
    onSurface = BlueDarkOnSurface,
    surfaceVariant = BlueDarkSurfaceVariant,
    onSurfaceVariant = BlueDarkOnSurfaceVariant,
    outline = BlueDarkOutline,
    outlineVariant = BlueDarkOutlineVariant,
    surfaceContainerLowest = BlueDarkContainerLowest,
    surfaceContainerLow = BlueDarkContainerLow,
    surfaceContainer = BlueDarkContainer,
    surfaceContainerHigh = BlueDarkContainerHigh,
    surfaceContainerHighest = BlueDarkContainerHighest,
    inverseSurface = BlueDarkInverseSurface,
    inverseOnSurface = BlueDarkInverseOnSurface,
)

/** 当前是否深色（课程块配色等非 M3 场景使用）。 */
val LocalIsDark = staticCompositionLocalOf { false }

private val LeLvTypography = Typography(
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium),
)

/**
 * 乐律课表主题：
 * - v1.0.1 交互反馈三件套：柔和品牌水波 ripple（品牌色 16% / 深色 26%，同时置空 Material3 默认
 *   黑色水波配置）；LocalReduceMotion 降级裁判；LocalLightFxEnabled 固定开启。
 * - v1.0.2 时光色律：与乐律管家同款，每 30s 取一次当前小时 → TimeMood.scheme(hour, dark)
 *   → 控件 / 容器 / 描边向时段情绪色靠拢（特调冷调天蓝，错误色等语义色不动），
 *   并通过 LocalTimeMood 供全局动画背景（LyAuroraBackdrop）与卡片光效使用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeLvTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    timeMoodEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val baseScheme = if (darkTheme) DarkColors else LightColors
    val moodHour = rememberTimeMoodHour()
    val timeMood = remember(moodHour, darkTheme, timeMoodEnabled) {
        if (timeMoodEnabled) TimeMood.scheme(moodHour, darkTheme) else null
    }
    val colorScheme = remember(timeMood, darkTheme) {
        if (timeMood != null) TimeMood.tintColorScheme(baseScheme, timeMood, darkTheme) else baseScheme
    }
    val softRippleColor = colorScheme.primary.copy(alpha = if (darkTheme) 0.26f else 0.16f)
    val softIndication = ripple(color = softRippleColor, bounded = true)
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        runCatching {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            scale == 0f || pm?.isPowerSaveMode == true
        }.getOrDefault(false)
    }
    CompositionLocalProvider(
        LocalIsDark provides darkTheme,
        LocalTimeMood provides timeMood,
        LocalIndication provides softIndication,
        LocalRippleConfiguration provides null,
        LocalReduceMotion provides reduceMotion,
        LocalLightFxEnabled provides true,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LeLvTypography,
            content = content,
        )
    }
}