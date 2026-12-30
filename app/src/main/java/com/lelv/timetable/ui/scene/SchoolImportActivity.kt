package com.lelv.timetable.ui.scene

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.WarningAmber
import com.lelv.timetable.ui.components.GenArtIcon
import com.lelv.timetable.ui.components.GenMotion
import com.lelv.timetable.ui.components.LyGenArt
import com.lelv.timetable.ui.components.LyAlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.lelv.timetable.AppContainer
import com.lelv.timetable.TimetableApp
import com.lelv.timetable.core.timetable.ClassReminderScheduler
import com.lelv.timetable.core.timetable.Course
import com.lelv.timetable.core.timetable.SchoolParseOutcome
import com.lelv.timetable.core.timetable.SchoolParseResult
import com.lelv.timetable.core.timetable.SchoolTimetableImport
import com.lelv.timetable.core.timetable.TimetableSemester
import com.lelv.timetable.core.timetable.TimetableWeeks
import com.lelv.timetable.ui.components.LyCardTone
import com.lelv.timetable.ui.components.LyAuroraBackdrop
import com.lelv.timetable.ui.components.LyPageHeader
import com.lelv.timetable.ui.components.Os7GlassCard
import com.lelv.timetable.ui.components.Os7PillButton
import com.lelv.timetable.ui.components.Os7Tag
import com.lelv.timetable.ui.components.lyToneColor
import com.lelv.timetable.ui.components.pressScaleOnly
import com.lelv.timetable.ui.theme.LeLvTheme
import java.time.LocalDate

/**
 * 教务网站导入课表（v1.63）。
 *
 * 整体流程只有三步：
 * 1. 在这个页面里登录学校教务（WebView，账号密码不经过 App）；
 * 2. App 打开「学期理论课表」并注入只读解析器；
 * 3. 预览确认后写入当前/新建学期，同时重排课前提醒与桌面组件。
 *
 * 视觉沿用二级页的冷白玻璃 + 轨道水印；网页区域固定白底，避免深色主题把
 * 教务页面反色成看不清的灰块。
 */
class SchoolImportActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as TimetableApp).container
        setContent {
            LeLvTheme {
                SchoolImportScreen(
                    container = container,
                    onClose = { finish() },
                )
            }
        }
    }

    override fun onPause() {
        // 教务会话靠 Cookie；退到后台时主动落盘，避免系统回收 WebView 后要重新登录。
        runCatching { CookieManager.getInstance().flush() }
        super.onPause()
    }

    companion object {
        fun start(context: Context) {
            context.startActivity(
                Intent(context, SchoolImportActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

private enum class PageStage { UNKNOWN, LOGIN, MAIN, TABLE, OTHER }

private const val PROBE_JS = """
(function () {
  try {
    var user = document.querySelector('input[name="USERNAME"], input[name="userAccount"], input#xh');
    var pwd = document.querySelector('input[name="PASSWORD"], input[name="userPassword"], input[type="password"]');
    if (user && pwd) return 'login';
    if (document.querySelector('#kbtable') || document.querySelector('.kbcontent')) return 'table';
    if (/xsMain|framework/i.test(location.href)) return 'main';
    return 'other';
  } catch (e) {
    return 'other';
  }
})()
"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SchoolImportScreen(
    container: AppContainer,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    val prefs = remember { context.getSharedPreferences("school_import", Context.MODE_PRIVATE) }
    val snapshot = remember { container.timetableStore.snapshot() }
    val periods = snapshot.settings.periods
    val activeSemester = snapshot.activeSemester()
    val parserScript = remember { SchoolTimetableImport.loadParserScript(context) }

    var homeUrl by remember {
        mutableStateOf(prefs.getString("home_url", null) ?: SchoolTimetableImport.GDUFE.homeUrl)
    }
    var tableUrl by remember {
        mutableStateOf(prefs.getString("table_url", null) ?: SchoolTimetableImport.GDUFE.tableUrl)
    }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf("") }
    var pageTitle by remember { mutableStateOf("教务系统") }
    var progress by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var webError by remember { mutableStateOf<String?>(null) }
    var stage by remember { mutableStateOf(PageStage.UNKNOWN) }
    var parsing by remember { mutableStateOf(false) }
    var autoRead by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<SchoolParseResult?>(null) }
    var failure by remember { mutableStateOf<SchoolParseOutcome.Failure?>(null) }
    var imported by remember { mutableStateOf<ImportSummary?>(null) }
    var showHelp by remember { mutableStateOf(false) }
    var showUrlEditor by remember { mutableStateOf(false) }

    fun readTimetable() {
        val view = webView ?: return
        if (parsing) return
        if (parserScript.isBlank()) {
            failure = SchoolParseOutcome.Failure(
                code = "no_parser",
                message = "本地解析脚本缺失，无法读取课表。请重新安装完整的 APK。",
            )
            return
        }
        parsing = true
        failure = null
        view.evaluateJavascript(parserScript) { raw ->
            parsing = false
            when (val outcome = SchoolTimetableImport.parse(raw, periods)) {
                is SchoolParseOutcome.Success -> {
                    if (outcome.result.courses.isEmpty()) {
                        failure = SchoolParseOutcome.Failure(
                            code = "no_courses",
                            message = "课表页没有解析到课程。可能是本学期没有课、学分费未缴清，或页面结构改版。",
                        )
                    } else {
                        preview = outcome.result
                    }
                }
                is SchoolParseOutcome.Failure -> failure = outcome
            }
        }
    }

    fun openTableAndRead() {
        if (parsing) return
        if (stage == PageStage.LOGIN) {
            failure = SchoolParseOutcome.Failure(
                code = "login",
                message = "还停在教务登录页。请先在网页里输入学号、密码和验证码完成登录，再点「读取课表」。",
            )
            return
        }
        if (stage == PageStage.TABLE) {
            readTimetable()
            return
        }
        val view = webView ?: return
        autoRead = true
        webError = null
        view.loadUrl(tableUrl)
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.let {
                it.stopLoading()
                it.destroy()
            }
            webView = null
        }
    }

    BackHandler {
        when {
            imported != null -> {
                imported = null
                onClose()
            }
            preview != null -> preview = null
            webView?.canGoBack() == true -> webView?.goBack()
            else -> onClose()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        LyAuroraBackdrop()
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            LyPageHeader(
                title = "教务导入",
                subtitle = "${SchoolTimetableImport.GDUFE.schoolName} · ${SchoolTimetableImport.GDUFE.systemName}",
                accent = accent,
                onBack = onClose,
                trailing = {
                    IconButton(onClick = { showHelp = true }) {
                        Icon(
                            Icons.Outlined.HelpOutline,
                            contentDescription = "导入帮助",
                            tint = accent,
                        )
                    }
                    IconButton(onClick = { showUrlEditor = true }) {
                        Icon(
                            Icons.Outlined.Link,
                            contentDescription = "修改教务地址",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )

            StageStrip(
                stage = stage,
                loading = loading,
                parsing = parsing,
                pageTitle = pageTitle,
                currentUrl = currentUrl,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                shape = RoundedCornerShape(22.dp),
                color = Color.White,
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)),
            ) {
                Box(Modifier.fillMaxSize()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                                setBackgroundColor(android.graphics.Color.WHITE)
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    loadsImagesAutomatically = true
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    setGeolocationEnabled(false)
                                    javaScriptCanOpenWindowsAutomatically = false
                                    mediaPlaybackRequiresUserGesture = true
                                    userAgentString = userAgentString + " LeLvSchoolImport/1.63"
                                }
                                isVerticalScrollBarEnabled = true
                                CookieManager.getInstance().setAcceptCookie(true)
                                setDownloadListener { url, _, _, _, _ ->
                                    android.widget.Toast.makeText(
                                        ctx,
                                        "教务页面想下载文件：${url.take(120)}\n请在系统浏览器里完成下载。",
                                        android.widget.Toast.LENGTH_LONG,
                                    ).show()
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean {
                                        val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                        if (scheme.isNotBlank() && scheme != "http" && scheme != "https") {
                                            webError = "网页想跳转到其他 App（$scheme://），已拦截。"
                                            return true
                                        }
                                        return false
                                    }

                                    override fun onPageStarted(
                                        view: WebView?,
                                        url: String?,
                                        favicon: Bitmap?,
                                    ) {
                                        super.onPageStarted(view, url, favicon)
                                        val scheme = runCatching {
                                            android.net.Uri.parse(url).scheme?.lowercase()
                                        }.getOrNull()
                                        if (scheme != null && scheme != "http" && scheme != "https") {
                                            webError = "网页想跳转到其他 App（$scheme://），已拦截。"
                                            return
                                        }
                                        webError = null
                                        loading = true
                                        progress = maxOf(progress, 8)
                                        if (!url.isNullOrBlank()) currentUrl = url
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        loading = false
                                        progress = 100
                                        if (!url.isNullOrBlank()) currentUrl = url
                                        pageTitle = view?.title.orEmpty().ifBlank { "教务系统" }
                                        view?.evaluateJavascript(PROBE_JS) { raw ->
                                            val probe = SchoolTimetableImport.unwrapJsPayload(raw)
                                                ?.trim('"')
                                                .orEmpty()
                                            stage = when {
                                                probe.contains("login") -> PageStage.LOGIN
                                                probe.contains("table") -> PageStage.TABLE
                                                probe.contains("main") -> PageStage.MAIN
                                                else -> PageStage.OTHER
                                            }
                                            if (autoRead) {
                                                autoRead = false
                                                when (stage) {
                                                    PageStage.TABLE -> view.postDelayed({ readTimetable() }, 350)
                                                    PageStage.LOGIN -> failure = SchoolParseOutcome.Failure(
                                                        code = "login",
                                                        message = "我还停在教务登录页。请先在网页里完成登录，再点「读取课表」。",
                                                    )
                                                    else -> failure = SchoolParseOutcome.Failure(
                                                        code = "not_table",
                                                        message = "页面没有进入课表。登录后点「读取课表」，或在网页里打开「我的课表」。",
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        errorResponse: WebResourceError?,
                                    ) {
                                        super.onReceivedError(view, request, errorResponse)
                                        if (request?.isForMainFrame == true) {
                                            loading = false
                                            autoRead = false
                                            webError = "网页加载失败：${errorResponse?.description ?: "网络不可用"}"
                                        }
                                    }

                                    override fun onReceivedHttpError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        errorResponse: WebResourceResponse?,
                                    ) {
                                        super.onReceivedHttpError(view, request, errorResponse)
                                        if (request?.isForMainFrame == true) {
                                            loading = false
                                            autoRead = false
                                            webError = "教务返回 HTTP ${errorResponse?.statusCode ?: ""}，可以稍后重试或先连 VPN。"
                                        }
                                    }

                                    override fun onRenderProcessGone(
                                        view: WebView?,
                                        detail: RenderProcessGoneDetail?,
                                    ): Boolean {
                                        webError = "网页渲染进程被系统回收了。返回上一页重新进入即可。"
                                        return true
                                    }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        progress = newProgress
                                    }

                                    override fun onReceivedTitle(view: WebView?, titleText: String?) {
                                        if (!titleText.isNullOrBlank()) pageTitle = titleText
                                    }
                                }
                                webView = this
                                loadUrl(homeUrl)
                            }
                        },
                    )

                    if (loading) {
                        LinearProgressIndicator(
                            progress = { (progress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter),
                        )
                    }

                    webError?.let { message ->
                        WebErrorOverlay(
                            message = message,
                            onRetry = {
                                webError = null
                                loading = true
                                webView?.loadUrl(currentUrl.ifBlank { homeUrl })
                            },
                            onHome = {
                                webError = null
                                loading = true
                                webView?.loadUrl(homeUrl)
                            },
                        )
                    }
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Os7PillButton(
                        text = "教务首页",
                        onClick = {
                            webError = null
                            loading = true
                            webView?.loadUrl(homeUrl)
                        },
                        modifier = Modifier.weight(0.85f),
                        solid = false,
                    )
                    Os7PillButton(
                        text = when {
                            parsing -> "正在读取…"
                            stage == PageStage.TABLE -> "读取课表"
                            else -> "打开课表并读取"
                        },
                        onClick = { openTableAndRead() },
                        modifier = Modifier.weight(1.45f),
                        solid = true,
                        enabled = !parsing,
                    )
                }
            }
        }

        preview?.let { result ->
            ImportPreviewOverlay(
                result = result,
                activeSemester = activeSemester,
                onBack = { preview = null },
                onConfirm = { name, startDate, replace ->
                    val store = container.timetableStore
                    store.addSemester(name, startDate)
                    val importedCount = if (replace) {
                        store.replaceCourses(result.courses)
                        result.courses.size
                    } else {
                        store.addCourses(result.courses)
                    }
                    // 用内存里的最新快照直接排下一次课前提醒，避免异步落盘尚未完成时读到旧课表。
                    ClassReminderScheduler.scheduleNext(context, store.snapshot())
                    imported = ImportSummary(
                        semesterName = name,
                        imported = importedCount,
                        skipped = if (replace) 0 else (result.courses.size - importedCount).coerceAtLeast(0),
                        total = result.courses.size,
                        replaced = replace,
                    )
                    preview = null
                },
            )
        }

        imported?.let { summary ->
            ImportSuccessOverlay(
                summary = summary,
                onDone = onClose,
                onReadAgain = {
                    imported = null
                    preview = null
                    failure = null
                    webView?.loadUrl(tableUrl)
                },
            )
        }

        failure?.let { problem ->
            LyAlertDialog(
                onDismissRequest = { failure = null },
                title = {
                    Text(
                        when (problem.code) {
                            "login" -> "请先登录教务"
                            "no_table", "not_table" -> "还没到课表页"
                            "no_courses" -> "没有读到课程"
                            else -> "读取失败"
                        },
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(problem.message, fontSize = 13.sp)
                        if (problem.diagnostics.isNotEmpty()) {
                            Text(
                                "诊断信息（只在本机显示）",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                            Text(
                                problem.diagnostics.joinToString("\n"),
                                fontSize = 9.sp,
                                lineHeight = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (problem.code == "login" || problem.code == "no_table" || problem.code == "not_table") {
                            Text(
                                "校外/手机流量：先连学校 VPN（aTrust / WebVPN），再点「教务首页」重新打开。",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        failure = null
                        when (problem.code) {
                            "login", "no_table", "not_table" -> {
                                webError = null
                                loading = true
                                webView?.loadUrl(homeUrl)
                            }
                            else -> Unit
                        }
                    }) {
                        Text(if (problem.code == "login") "去登录" else "知道了")
                    }
                },
                dismissButton = if (problem.code == "no_table" || problem.code == "not_table") {
                    {
                        TextButton(onClick = {
                            failure = null
                            autoRead = true
                            webView?.loadUrl(tableUrl)
                        }) { Text("直接打开课表页") }
                    }
                } else {
                    null
                },
            )
        }

        if (showHelp) {
            HelpDialog(
                onDismiss = { showHelp = false },
                onHome = {
                    showHelp = false
                    webError = null
                    loading = true
                    webView?.loadUrl(homeUrl)
                },
            )
        }

        if (showUrlEditor) {
            UrlEditorDialog(
                homeUrl = homeUrl,
                tableUrl = tableUrl,
                onDismiss = { showUrlEditor = false },
                onSave = { newHome, newTable ->
                    homeUrl = newHome
                    tableUrl = newTable
                    prefs.edit()
                        .putString("home_url", newHome)
                        .putString("table_url", newTable)
                        .apply()
                    showUrlEditor = false
                    webError = null
                    loading = true
                    webView?.loadUrl(newHome)
                },
            )
        }
    }
}

@Composable
private fun StageStrip(
    stage: PageStage,
    loading: Boolean,
    parsing: Boolean,
    pageTitle: String,
    currentUrl: String,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val title = when {
        parsing -> "正在读取课表…"
        loading -> "正在打开教务页面…"
        stage == PageStage.LOGIN -> "① 先登录教务"
        stage == PageStage.TABLE -> "③ 已进入课表页"
        stage == PageStage.MAIN -> "② 登录成功，去课表"
        else -> "在网页里打开「我的课表」"
    }
    val hint = when {
        parsing -> "只读分析当前页面，不上传任何内容。"
        loading -> "校外或手机流量请先连学校 VPN。"
        stage == PageStage.LOGIN -> "输入学号、密码和验证码，登录后点下面的「打开课表并读取」。"
        stage == PageStage.TABLE -> "点「读取课表」，确认预览后写入乐律。"
        stage == PageStage.MAIN -> "可以点「打开课表并读取」，App 会自动进入学期理论课表。"
        else -> "登录后如果没自动跳转，点「打开课表并读取」即可。"
    }
    Os7GlassCard(
        modifier = modifier,
        tone = LyCardTone.SKY,
        contentPadding = 12.dp,
        hintTitle = "导入步骤",
        hints = listOf(
            hint,
            "账号密码只在教务网页里提交，乐律不读取、不保存。校外或手机流量请先连学校 VPN；校园 Wi-Fi 可直接访问。",
        ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (stage == PageStage.OTHER || stage == PageStage.UNKNOWN) Icons.Outlined.Language
                    else Icons.Outlined.School,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 9.dp),
            ) {
                Text(
                    title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    pageTitle + if (currentUrl.isNotBlank()) " · ${shortHost(currentUrl)}" else "",
                    fontSize = 8.5.sp,
                    lineHeight = 12.sp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            when {
                parsing || loading -> CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(17.dp),
                    color = accent,
                )
                stage == PageStage.LOGIN -> Os7Tag("待登录", color = MaterialTheme.colorScheme.tertiary)
                stage == PageStage.TABLE -> Os7Tag("可读取", color = accent)
                else -> Unit
            }
        }
    }
}

@Composable
private fun WebErrorOverlay(
    message: String,
    onRetry: () -> Unit,
    onHome: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.White.copy(alpha = 0.94f))
            .padding(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            // v2.00.11：网页加载失败空态改用生成式水晶课表图标，替代 34dp 扁平 CloudOff 矢量。
            GenArtIcon(
                res = LyGenArt.TIMETABLE,
                size = 56.dp,
                contentDescription = null,
                motion = GenMotion.BREATH,
                glow = MaterialTheme.colorScheme.error,
            )
            Text(
                message,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = Color(0xFF2C3330),
            )
            Text(
                "校外和手机流量需要先连学校 VPN；校园 Wi-Fi 可直接打开。",
                fontSize = 10.sp,
                color = Color(0xFF6D7B73),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Os7PillButton(
                    text = "重试",
                    onClick = onRetry,
                    solid = false,
                    modifier = Modifier.width(116.dp),
                )
                Os7PillButton(
                    text = "教务首页",
                    onClick = onHome,
                    solid = true,
                    modifier = Modifier.width(132.dp),
                )
            }
        }
    }
}

@Composable
private fun ImportPreviewOverlay(
    result: SchoolParseResult,
    activeSemester: TimetableSemester?,
    onBack: () -> Unit,
    onConfirm: (String, String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    var semesterName by remember(result) {
        mutableStateOf(result.semesterName.ifBlank { activeSemester?.name ?: "本学期" })
    }
    var startDate by remember(result) {
        mutableStateOf(
            runCatching {
                activeSemester
                    ?.takeIf { it.name == result.semesterName && it.startDate.isNotBlank() }
                    ?.startDate
            }.getOrNull()
                ?: SchoolTimetableImport.semesterStartFor(semesterName),
        )
    }
    var replace by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(Modifier.fillMaxSize()) {
            LyAuroraBackdrop()
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                LyPageHeader(
                    title = "确认导入",
                    subtitle = "解析到 ${result.courses.size} 门课程 · ${result.courses.map { it.dayOfWeek }.distinct().size} 个上课日",
                    accent = accent,
                    onBack = onBack,
                )

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Os7GlassCard(
                            tone = LyCardTone.SKY,
                            contentPadding = 14.dp,
                            hintTitle = "待写入课表",
                            hints = listOf("来源：${result.pageTitle.ifBlank { "教务课表页" }}（只读识别，确认后才会写入）。"),
                        ) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    result.courses.size.toString(),
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                )
                                Text(
                                    " 门课程待写入",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(bottom = 5.dp),
                                )
                                Spacer(Modifier.weight(1f))
                                Os7Tag(if (result.tableFound) "强智课表" else "网页课表", color = accent)
                            }
                        }
                    }

                    item {
                        Os7GlassCard(
                            contentPadding = 14.dp,
                            hintTitle = "写入设置",
                            hints = listOf(
                                "按学校校历核对第一周周一；2026-2027 第一学期为 2026-09-07。",
                                "合并导入：同一门课（星期+开始时间+课名+教室）不会重复添加；覆盖本学期：先清空这个学期已有的课，再写入本次课表。",
                            ),
                        ) {
                            Text("写入哪个学期", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            OutlinedTextField(
                                value = semesterName,
                                onValueChange = {
                                    semesterName = it
                                    error = null
                                },
                                label = { Text("学期名称") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = startDate,
                                onValueChange = {
                                    startDate = it
                                    error = null
                                },
                                label = { Text("第一周周一（yyyy-MM-dd）") },
                                singleLine = true,
                                isError = error != null,
                                supportingText = error?.let { message ->
                                    {
                                        Text(
                                            message,
                                            fontSize = 9.sp,
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (activeSemester != null &&
                                (activeSemester.name != semesterName || activeSemester.startDate != startDate)
                            ) {
                                Text(
                                    "当前学期：${activeSemester.name}（第一周 ${activeSemester.startDate.ifBlank { "未设置" }}）",
                                    fontSize = 9.sp,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                                Text(
                                    "点这里沿用当前学期",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            semesterName = activeSemester.name
                                            startDate = activeSemester.startDate
                                                .ifBlank { SchoolTimetableImport.semesterStartFor(activeSemester.name) }
                                            error = null
                                        }
                                        .padding(vertical = 3.dp, horizontal = 2.dp),
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        if (replace) "覆盖本学期" else "合并导入",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Switch(checked = replace, onCheckedChange = { replace = it })
                            }
                        }
                    }

                    if (result.warnings.isNotEmpty()) {
                        item {
                            Os7GlassCard(tone = LyCardTone.AMBER, contentPadding = 12.dp) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Outlined.WarningAmber,
                                        contentDescription = null,
                                        tint = lyToneColor(LyCardTone.AMBER),
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        " 请顺手核对",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                result.warnings.take(4).forEach { warning ->
                                    Text(
                                        "· $warning",
                                        fontSize = 9.5.sp,
                                        lineHeight = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    result.courses.groupBy { it.dayOfWeek }.toSortedMap().forEach { (day, courses) ->
                        item(key = "day-$day") {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 4.dp, top = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    dayLabel(day),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent,
                                )
                                Text(
                                    " · ${courses.size} 门",
                                    fontSize = 9.sp,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                        items(courses, key = { "${it.id}" }) { course ->
                            CoursePreviewRow(course = course)
                        }
                    }
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Os7PillButton(
                        text = "返回网页",
                        onClick = onBack,
                        modifier = Modifier.weight(0.8f),
                        solid = false,
                    )
                    Os7PillButton(
                        text = "导入 ${result.courses.size} 门",
                        onClick = {
                            val name = semesterName.trim()
                            val date = startDate.trim()
                            when {
                                name.isBlank() -> error = "学期名称不能为空"
                                runCatching { LocalDate.parse(date) }.isFailure -> error = "日期格式应为 yyyy-MM-dd"
                                else -> onConfirm(name, date, replace)
                            }
                        },
                        modifier = Modifier.weight(1.3f),
                        solid = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun CoursePreviewRow(course: Course) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.10f)),
    ) {
        Row(
            Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .width(3.dp)
                    .height(30.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(courseColor(course.colorIndex)),
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 9.dp),
            ) {
                Text(
                    course.name,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(course.location, course.teacher)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                        .ifBlank { "地点/老师未写" },
                    fontSize = 9.sp,
                    lineHeight = 13.sp,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "${course.startLabel}-${course.endLabel}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                )
                Text(
                    TimetableWeeks.label(course.weeks),
                    fontSize = 8.5.sp,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun ImportSuccessOverlay(
    summary: ImportSummary,
    onDone: () -> Unit,
    onReadAgain: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(Modifier.fillMaxSize()) {
            LyAuroraBackdrop()
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // v2.00.11：导入完成改用生成式水晶对勾徽章（76dp 星光弹跳），替代 58dp 扁平 CheckCircle。
                GenArtIcon(
                    res = LyGenArt.SEAL_OK,
                    size = 76.dp,
                    contentDescription = null,
                    motion = GenMotion.SPARKLE,
                    glow = accent,
                )
                Text(
                    "导入完成",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Text(
                    summary.semesterName,
                    fontSize = 11.sp,
                    color = accent,
                    modifier = Modifier.padding(top = 3.dp),
                )
                Os7GlassCard(
                    modifier = Modifier.padding(top = 18.dp),
                    tone = LyCardTone.JADE,
                    contentPadding = 16.dp,
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            summary.imported.toString(),
                            fontSize = 38.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                        )
                        Text(
                            " 门课程已写入",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    Text(
                        buildString {
                            append(if (summary.replaced) "已覆盖该学期原有课程。" else "合并导入，已跳过 ${summary.skipped} 门重复课程。")
                            append("课表周视图、桌面组件和课前提醒已经刷新。")
                        },
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Os7PillButton(
                        text = "再读一次",
                        onClick = onReadAgain,
                        modifier = Modifier.weight(1f),
                        solid = false,
                    )
                    Os7PillButton(
                        text = "回到课表",
                        onClick = onDone,
                        modifier = Modifier.weight(1.25f),
                        solid = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun HelpDialog(
    onDismiss: () -> Unit,
    onHome: () -> Unit,
) {
    LyAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("打不开 / 读不到？") },
        text = {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                HelpLine("1", "校外、手机流量：先连学校 VPN（aTrust / WebVPN），再回来点「教务首页」。")
                HelpLine("2", "校园 Wi-Fi：可以直接打开 jwxt.gdufe.edu.cn，不需要 VPN。")
                HelpLine("3", "账号密码与融合门户一致；登录页验证码区分大小写。")
                HelpLine("4", "欠缴学分费时，教务可能只显示登录页或空白课表。")
                HelpLine("5", "登录成功后点「打开课表并读取」，App 会自动进入「学期理论课表」。")
                HelpLine("6", "节次时间按 App 作息算；和学校铃声不一致时，点课表左侧的节次时间就能改。")
                HelpLine("7", "仍失败：停在课表页再点一次「读取课表」，把诊断信息截图反馈。")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("知道了") } },
        dismissButton = { TextButton(onClick = onHome) { Text("打开教务首页") } },
    )
}

@Composable
private fun HelpLine(index: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .padding(top = 1.dp)
                .size(16.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                index,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            text,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 7.dp),
        )
    }
}

@Composable
private fun UrlEditorDialog(
    homeUrl: String,
    tableUrl: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var home by remember { mutableStateOf(homeUrl) }
    var table by remember { mutableStateOf(tableUrl) }
    var error by remember { mutableStateOf<String?>(null) }

    LyAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("教务地址") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "默认是广东财经大学强智教务。换学校或 VPN 映射地址时才需要改；只填学校自己的 http/https 地址。",
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.outline,
                )
                OutlinedTextField(
                    value = home,
                    onValueChange = { home = it; error = null },
                    label = { Text("教务首页") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = table,
                    onValueChange = { table = it; error = null },
                    label = { Text("课表页") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(it, fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
                }
                Text(
                    "恢复广财默认",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            home = SchoolTimetableImport.GDUFE.homeUrl
                            table = SchoolTimetableImport.GDUFE.tableUrl
                            error = null
                        }
                        .padding(vertical = 3.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val h = home.trim()
                val t = table.trim()
                when {
                    !h.startsWith("http://") && !h.startsWith("https://") ->
                        error = "教务首页需要以 http:// 或 https:// 开头"
                    !t.startsWith("http://") && !t.startsWith("https://") ->
                        error = "课表页需要以 http:// 或 https:// 开头"
                    else -> onSave(h, t)
                }
            }) { Text("保存并打开") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

private data class ImportSummary(
    val semesterName: String,
    val imported: Int,
    val skipped: Int,
    val total: Int,
    val replaced: Boolean,
)

private fun shortHost(url: String): String = runCatching {
    val uri = java.net.URI(url)
    uri.host?.removePrefix("www.") ?: url
}.getOrDefault(url)

private fun dayLabel(day: Int): String = when (day) {
    1 -> "周一"
    2 -> "周二"
    3 -> "周三"
    4 -> "周四"
    5 -> "周五"
    6 -> "周六"
    7 -> "周日"
    else -> "未知"
}

private fun courseColor(index: Int): Color = when (index % 6) {
    0 -> Color(0xFF5B8DEF)
    1 -> Color(0xFF52A88C)
    2 -> Color(0xFFE0A24A)
    3 -> Color(0xFF9B7BD4)
    4 -> Color(0xFFE07A8B)
    else -> Color(0xFF4FA3B8)
}

/**
 * 课表面板「导入」的二选一入口：
 * - 从教务网站导入：登录一次，之后每学期点两下就能刷新课表；
 * - 粘贴文本导入：保留原来的兜底路径。
 */
@Composable
fun SchoolImportSourceDialog(
    onDismiss: () -> Unit,
    onWebImport: () -> Unit,
    onPasteImport: () -> Unit,
) {
    LyAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入课表") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(
                    "从教务读到的课会自动带星期、节次、周次、教室和老师，确认后才写入。",
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.outline,
                )
                SchoolImportSourceRow(
                    icon = Icons.Outlined.School,
                    title = "从教务网站导入",
                    subtitle = "广东财经大学 · 强智教务，登录后自动读取本学期课表",
                    onClick = onWebImport,
                )
                SchoolImportSourceRow(
                    icon = Icons.Outlined.ContentPaste,
                    title = "粘贴课表文本",
                    subtitle = "每行一节，适合从微信、文档或截图识别结果复制",
                    onClick = onPasteImport,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun SchoolImportSourceRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f),
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.11f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 9.dp),
            ) {
                Text(
                    title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    subtitle,
                    fontSize = 9.sp,
                    lineHeight = 12.sp,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
