package com.lelv.timetable.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lelv.timetable.TimetableApp
import com.lelv.timetable.core.timetable.ClassModeController
import com.lelv.timetable.ui.components.LocalFxRunning
import com.lelv.timetable.ui.components.LocalVibrateEnabled
import com.lelv.timetable.ui.components.LyAuroraBackdrop
import com.lelv.timetable.ui.settings.SettingsScreen
import com.lelv.timetable.ui.theme.LeLvTheme
import com.lelv.timetable.ui.timetable.TimetableScreen
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 乐律课表唯一入口 Activity。
 *
 * - 打开 App（桌面图标 / 桌面卡片 / 通知）默认直接进入课表周视图；
 * - 右上角齿轮进入设置页（承载新增、识图、导入、提醒、桌面卡片、权限等全部非查看功能）；
 * - 快捷方式：OPEN_SETTINGS 直接进设置、OPEN_ADD_COURSE 直接弹出新增课程弹窗。
 */
class MainActivity : ComponentActivity() {

    private val pendingAction = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        runCatching { ClassModeController.recoverIfStale(this) }
        handleIntent(intent)
        setContent {
            LeLvTheme {
                val action by pendingAction.collectAsState()
                TimetableRoot(
                    action = action,
                    onActionConsumed = {
                        if (pendingAction.value == action) pendingAction.value = null
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        when (intent?.action) {
            ACTION_OPEN_SETTINGS -> pendingAction.value = ACTION_OPEN_SETTINGS
            ACTION_OPEN_ADD_COURSE -> pendingAction.value = ACTION_OPEN_ADD_COURSE
            ACTION_OPEN_TIMETABLE -> pendingAction.value = ACTION_OPEN_TIMETABLE
            else -> Unit
        }
    }

    companion object {
        /** 桌面卡片 / 课前提醒通知点击：回到课表。 */
        const val ACTION_OPEN_TIMETABLE = "com.lelv.timetable.action.OPEN_TIMETABLE"

        /** 快捷方式 / 设置入口。 */
        const val ACTION_OPEN_SETTINGS = "com.lelv.timetable.action.OPEN_SETTINGS"

        /** 快捷方式：新增课程。 */
        const val ACTION_OPEN_ADD_COURSE = "com.lelv.timetable.action.OPEN_ADD_COURSE"

        internal const val PREFS = "lelvtimetable_ui"
        internal const val KEY_NOTIF_ASKED = "notif_asked_v1"
    }
}

private enum class RootPage { TIMETABLE, SETTINGS }

@Composable
private fun TimetableRoot(
    action: String?,
    onActionConsumed: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = context.applicationContext as TimetableApp
    val container = app.container
    var page by remember { mutableStateOf(RootPage.TIMETABLE) }
    var addCourseSignal by remember { mutableIntStateOf(0) }

    LaunchedEffect(action) {
        when (action) {
            MainActivity.ACTION_OPEN_SETTINGS -> {
                page = RootPage.SETTINGS
                onActionConsumed()
            }
            MainActivity.ACTION_OPEN_ADD_COURSE -> {
                page = RootPage.TIMETABLE
                addCourseSignal += 1
                onActionConsumed()
            }
            MainActivity.ACTION_OPEN_TIMETABLE -> {
                page = RootPage.TIMETABLE
                onActionConsumed()
            }
        }
    }

    // 首次启动询问一次通知权限（Android 13+）；拒绝了不再反复打扰，设置页里有入口。
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* 结果会在回到设置页 / 发送提醒时体现 */ }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            val prefs = context.getSharedPreferences(MainActivity.PREFS, android.content.Context.MODE_PRIVATE)
            if (!granted && !prefs.getBoolean(MainActivity.KEY_NOTIF_ASKED, false)) {
                prefs.edit().putBoolean(MainActivity.KEY_NOTIF_ASKED, true).apply()
                runCatching { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
    }

    BackHandler(enabled = page == RootPage.SETTINGS) { page = RootPage.TIMETABLE }

    // v1.0.1：与乐律管家同一套「不可见即冻结」—— 生命周期不是 ON_RESUME 时停掉全部无限循环动效
    // （卡片流光、徽章呼吸、激活辉光），回前台自动恢复；触感开关默认允许（View.performHapticFeedback 自动遵循系统触感总开关）。
    val lifecycleOwner = LocalLifecycleOwner.current
    var fxRunning by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            fxRunning = event == Lifecycle.Event.ON_RESUME
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    CompositionLocalProvider(
        LocalFxRunning provides fxRunning,
        LocalVibrateEnabled provides true,
    ) {
        Box(Modifier.fillMaxSize()) {
            // v1.0.2：全局背景换成乐律管家同款「生成式极光动画界面」（极光丝带底图 + 珠光薄纱 +
            // 时段色罩 + 漂移光斑 + 日月光晕 / 流光 / 星屑 / 流萤 / 流星）。只画一层，两页切换时背景不闪。
            LyAuroraBackdrop()
            // 与乐律管家根页面切换同一节奏：fadeIn(220) togetherWith fadeOut(180)，不再左右滑。
            AnimatedContent(
                targetState = page,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                label = "rootPage",
            ) { target ->
                when (target) {
                    RootPage.TIMETABLE -> TimetableScreen(
                        container = container,
                        onOpenSettings = { page = RootPage.SETTINGS },
                        addCourseSignal = addCourseSignal,
                        onAddCourseConsumed = { addCourseSignal = 0 },
                    )
                    RootPage.SETTINGS -> SettingsScreen(
                        container = container,
                        onBack = { page = RootPage.TIMETABLE },
                    )
                }
            }
        }
    }
}