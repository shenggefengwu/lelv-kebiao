# 乐律课表 · 设计说明

> 对应版本：**v1.0.2**（versionCode 3）· 包名 `com.lelv.timetable`
> 本文写给想读代码 / 改代码 / 提 PR 的人：从整体架构到几处关键算法（周次、OCR 解析、桌面卡片渲染、弹窗通知、极光背景），以及测试与调试入口。

---

## 1. 总体架构

单模块 Android 应用（`:app`）：**Kotlin 2.4.0 + Jetpack Compose（Material 3）+ kotlinx-serialization + ML Kit 中文 OCR（bundled 离线）**，`minSdk 27 / targetSdk 36`。逻辑层（`core/`）尽量写成不依赖 Android 框架的纯 Kotlin，便于 JVM 单测；数据层（`data/`）整文件加密；界面层（`ui/`）全部 Compose；桌面卡片（`widget/`）用 Canvas 画位图。

```
app/src/main/java/com/lelv/timetable/
├─ TimetableApp.kt         Application：AppContainer（TimetableStore + 协程 scope）、启动时重排提醒 / 刷新卡片、系统配置变化（深浅色）时重绘卡片
├─ core/                   纯 Kotlin 业务逻辑
│  ├─ timetable/           Timetable.kt（Course / TimetableData / TimetablePeriods / TimetableMath / TimetableWeeks /
│  │                       TimetableParser / TimetableExceptions / TimetablePeriodMigration）
│  │                       TimetableImageRecognizer（ML Kit OCR → 行 → TimetableParser）
│  │                       SchoolTimetableImport（强智教务课表页解析）
│  │                       ClassReminderScheduler / ClassReminderReceiver / ClassReminderCopy /
│  │                       ReminderPopupSpec（弹窗文案纯函数）· ClassModeController（自动勿扰）
│  ├─ ocr/                 TextOcrEngine（ML Kit 中文识别封装）
│  ├─ calendar/            ChinaHolidayCalendar（法定节假日 / 调休补班）
│  └─ notify/              NotificationLifecycle（通知过期标记与清理）
├─ data/                   TimetableStore（StateFlow 仓库；落盘 timetable.json.enc）
│                          CryptoBox / SecureFile / DataHealth（Android Keystore AES-256-GCM 整文件加密 + 备份 / 回读校验 / 冻结）
├─ ui/                     Jetpack Compose 界面
│  ├─ MainActivity.kt      唯一入口：课表周视图 ↔ 设置页（AnimatedContent 220ms 淡入 / 180ms 淡出）；根 Box 第一层 LyAuroraBackdrop
│  ├─ reminder/            ReminderPopupActivity（锁屏 / 息屏全屏弹窗卡片）
│  ├─ timetable/           TimetableScreen（7 列 × 12 节周视图）· TimetableDialogs（详情 / 编辑 / 学期 / 节次 / 调课 / 停课 / 识别预览）
│  ├─ settings/            SettingsScreen（6 组：课程管理 / 学期与节次 / 上课提醒 / 桌面卡片 / 权限与系统 / 关于）
│  ├─ scene/               SchoolImportActivity（WebView 登录强智教务，注入 school_timetable_parser.js 只读解析）
│  ├─ components/          Os7.kt（玻璃卡片 / 胶囊 / 弹窗等视觉件）· Motion.kt（弹簧令牌 / 按压缩放 / 阶梯入场 / 页面入场）
│  │                       Haptics.kt（8 语义触感）· Fx.kt（扫光 / 按压光 / 呼吸光 / 弹窗入场）
│  │                       Aurora.kt + AuroraBackdrop.kt（生成式极光背景）· WidgetShell.kt（预览玻璃外壳）
│  └─ theme/               Theme.kt（深浅配色 + 时光色律 tint）· TimeMood.kt · HomeAmbient.kt · Colors.kt
└─ widget/                 自适应桌面卡片
   ├─ TimetableWidgetProvider.kt   AppWidgetProvider：buildViews(context, bitmap, dark) 显式下发成对外壳
   ├─ TimetableWidgetRenderer.kt   Canvas 三形态渲染（HERO / AGENDA / WEEK）+ 无课日大字块 + 等高表头
   ├─ TimetableWidgetUpdater.kt    刷新调度、尺寸归一化、边界 tick
   ├─ WidgetSnapshot.kt            桌面卡片渲染用的快照模型与构造
   ├─ WidgetRefreshReceiver.kt     开机 / 覆盖安装 / 时间时区变化 / 换日 / 语言 刷新广播
   └─ PinWidgetResultReceiver.kt   「添加到桌面」结果回调（对比请求前后 AppWidget id 集合）
```

**读码路线**：`MainActivity` → `TimetableScreen`（周视图）→ `TimetableStore`（数据）→ `TimetableMath`（周次 / 当前课 / 下一节）；提醒看 `ClassReminderScheduler` → `ClassReminderReceiver` → `ReminderPopupActivity`；桌面卡片看 `TimetableWidgetUpdater` → `TimetableWidgetRenderer`。

---

## 2. 数据模型与持久化

- **`TimetableData`**：`courses`（课名、地点、教师、星期 1–7、起止节、周次集合、颜色、备注）+ `semesters`（学期名称、起始周一）+ `settings`（当前学期、12 节节次表 `List<TimetablePeriod>`、提醒设置、迁移标记等）+ `exceptions`（`CourseException`：`MOVE` 调课 / `CANCEL` 停课等例外）。
- **周次计算**（`TimetableMath`）：以学期起始周一为第 1 周；`weekOf` / `clampedWeekOf` / `weekMonday` / `isCurrentWeek`；`today` / `current` / `next` 给出当天课程、正在上的课、下一节课（考虑节假日与调停课）。周视图左右滑切周，非本周显示「回到本周」。
- **默认作息**：`TimetablePeriods.GdufeFoshan` —— 广财佛山校区 12 节（1 08:30–09:15 … 12 21:05–21:50；大节 08:30–10:00 / 10:20–11:50 / 14:00–15:30 / 15:50–17:20 / 18:30–20:00 / 20:20–21:50）。`TimetablePeriodMigration` 会一次性把旧默认作息（08:00 起）迁移为广财作息，并把起止正落在旧节次边界上的课程 / 调课按相同节次重映射；非边界时间、停课、自定义作息不动；迁移后打标永不再动。节次弹窗可手改、可一键「恢复广财佛山校区作息」。
- **落盘加密**（`data/CryptoBox.kt`）：`filesDir/timetable.json.enc` = JSON → **AES-256-GCM**（密钥存在 Android Keystore，别名 `lelv_timetable_local_v1`，不落盘不导出；随机 12 字节 IV；密文形如 `enc:v1:<base64url>`）。
- **写入可靠性**（`SecureFile`）：临时文件 + `fsync` + 回读解密校验 + `rename`；解密失败先把原密文原样备份成 `xxx.bak-时间戳` 再降级为默认值；备份也失败则冻结该文件、拒绝后续写入（宁可暂时不保存也不销毁现场）；`DataHealth` 记录最近 50 条事件给设置页提示。`android:allowBackup="false"`。

---

## 3. 课程导入与解析

| 方式 | 入口 | 实现要点 |
| --- | --- | --- |
| 识图导入（离线 OCR） | 课表页 → 导入 → 识图导入 | `TimetableImageRecognizer` 用 ML Kit 中文识别（模型打包在 APK 内，**全程离线、不上传图片**）得到若干行；交给 `TimetableParser.parse`。`parseGluedLine` 专门处理中文 OCR 不插空格导致的粘连行：切出课名 / 地点 / 教师 / 周次（课名上限 40 字，不随意截断）。导入前展示识别预览，确认后替换本学期（有二次确认） |
| 教务系统导入 | 设置页 / 课表页 → 教务导入 | `SchoolImportActivity` 内置 WebView 打开 `http://jwxt.gdufe.edu.cn/jsxsd/`，**由用户本人在网页里输入学号、密码、验证码登录**，登录成功后点「打开课表并读取」：注入 `assets/school_timetable_parser.js` 只读解析课表页表格，再由 `SchoolTimetableImport` 转成 `Course`。不读取、不保存、不上传账号密码 |
| 粘贴文本导入 | 导入弹窗 → 粘贴文本 | `TimetableParser.parse` 支持「周一 3-4节 高等数学 @ 一教301 1-16周」等常见写法；时间按当前节次表换算 |
| 手动添加 / 编辑 | 课表页「+」/ 点课程块 | 默认节次取下一节；选节次快选器覆盖 12 节；周次支持区间、列表等写法（`TimetableWeeks.parse`） |

---

## 4. 上课提醒：弹窗通知

### 4.1 调度

- `ClassReminderScheduler.scheduleNext()`：每次先撤掉旧的三颗闹钟（`REQUEST_SOON / REQUEST_START / REQUEST_END`），再按最新课表为**最近一节课**挂三颗 AlarmManager 闹钟（课前 `minutesBefore` 分钟、上课、下课各一颗），触发后由 `ClassReminderReceiver` 续排下一节。
- `USE_EXACT_ALARM`（Android 13+ 日历 / 提醒类应用自动授予精确闹钟）+ `SCHEDULE_EXACT_ALARM`；无权限时自动降级 `setAndAllowWhileIdle`。开机、覆盖安装、系统时间 / 时区变化由 `WidgetRefreshReceiver`（及 `TimetableApp.onCreate`）重排。
- 自动课堂模式：`ClassModeController` 通过 `ACCESS_NOTIFICATION_POLICY` 进入勿扰，并在下课后按记录恢复；需用户在系统里授予「勿扰访问权限」。

### 4.2 弹窗渠道与全屏弹窗页

| 项 | 值 |
| --- | --- |
| 渠道 | `class_reminder_popup_v102`「上课弹窗提醒」：`IMPORTANCE_HIGH`、震动（0/160/90/160ms）、亮灯、`lockscreenVisibility=PUBLIC`、`setShowBadge(true)` |
| 通知本体 | `PRIORITY_MAX` + `DEFAULT_ALL` + `VISIBILITY_PUBLIC` + `CATEGORY_ALARM` + `setWhen / setShowWhen` + `BigTextStyle` + `setAutoCancel(true)` + `setOnlyAlertOnce(true)`；过期由 `NotificationLifecycle.applyExpiry` 自动收起 |
| 全屏意图 | `setFullScreenIntent(popupPendingIntent, true)` → `ReminderPopupActivity`（`excludeFromRecents`、`launchMode=singleTop`、`showWhenLocked`、`turnScreenOn`、透明主题 `Theme.LeLvTimetable.Popup`） |
| 两种形态 | 解锁使用中：系统弹 **heads-up 横幅**；锁屏 / 息屏：系统点亮屏幕并直接在锁屏上拉起**全屏弹窗卡片**（Compose 画半透明遮罩 + 玻璃卡片：kicker、badge、课程名、时间、地点、提示语、「知道了」「打开课表」） |
| 文案（纯函数） | `ReminderPopupSpec`：`kicker(kind, minutesBefore)`、`badge(kind)`、`timeRange(start, end)`、`locationLine(loc)`、`note(kind, autoMode, restored)`、`confirmLabel(kind)`；kind ∈ `soon / start / end / test` |
| 权限 | `USE_FULL_SCREEN_INTENT`（Android 14+ 需在系统里允许「全屏通知」，`CATEGORY_ALARM` 的应用默认允许）；设置页「弹窗提醒」行显示状态并可跳系统开关；未授权时退回横幅，不丢提醒 |
| 旧渠道清理 | `class_reminder_v115` / `class_reminder_info_v115` 不再发新通知，仅保留在 `ALL_CHANNELS` 里做清理 |

---

## 5. 桌面卡片：自适应三形态

`RemoteViews` 不支持任意布局与自定义 View，而课表的「7 列 × 12 节跨行色块 + 长文本自适应」用 Canvas 才能精确控制，所以桌面卡片是**整张位图 + XML 玻璃外壳**。

### 5.1 形态判定与尺寸

- `TimetableWidgetRenderer.plan()`：`宽 ≥ 276dp && 高 ≥ 195dp && 单节行高 ≥ 13.5dp` → **WEEK**（整周网格，7 列 × N 节 + 左侧节次轴）；否则 `宽 ≥ 118dp && 高 ≥ 142dp` → **AGENDA**（今日课程清单：正在上置顶高亮 / 之后按时间 / 今天已上完备注 / 明天或之后 / 无课大字块）；否则 → **HERO**（横条或小方块：左边状态 + 时间，右边课名 + 地点）。
- 尺寸优先读 `OPTION_APPWIDGET_SIZES`（`pickWidgetSizeDp` 竖屏取最窄 / 横屏取最宽），没有才回退 `minWidth/minHeight` 与 `maxWidth/maxHeight`，最后经 `normalizeReportedSize()` 兜底（报告值疑似像素就除以 density；夹取 60..640 × 50–900dp）。

### 5.2 等比位图 + 成对玻璃外壳

- `render(snapshot, wDp, hDp, density, dark, maxSidePx = 1440, withShell = true, freeSuffixIndex = null)`：先 `bmpW = (rawW × factor).toInt()`（factor 受 maxSidePx 限制：桌面端 2048、预览 2160），再 `bmpH = max(50, round(bmpW × rawH / rawW))`，画布按 `bmpW / wDp`、`bmpH / hDp` 分别缩放 —— **位图宽高比恒等于视图宽高比**，宿主怎么拉伸都不变形。
- 桌面端 `withShell = false`：外壳由 `res/layout/widget_timetable.xml` 的 `FrameLayout` + layer-list 背景画（26dp 圆角、底渐变、右上径向高光、左下冷光、内缩描边），里面 `ImageView` 用 `fitCenter` 放位图 —— 双保险。
- **外壳与位图成对下发**：`widget_timetable_bg_light.xml` / `widget_timetable_bg_dark.xml` **不带 `-night` 限定符**；`TimetableWidgetProvider.buildViews(context, bitmap, dark)` 按渲染这张位图时的 `dark` 显式 `setBackgroundResource(...)`。这样即使 App 进程被 Android 12+ 缓存冻结、`onConfigurationChanged` 不执行，外壳和位图也永远同一主题（修复「切深浅色后浅壳配深色字发白」）。
- 尺寸变化、跨零点、解锁等由 `TimetableWidgetUpdater` 刷新并排下一个边界 tick；`WidgetRefreshReceiver` 处理开机 / 覆盖安装 / 时间时区换日换语言。

### 5.3 v1.0.2 两处排版算法

- **无课日大字块**（`WidgetNoClassCopy` + `drawFreeBlock`）：仅在「今天一门课都没有」时出现（AGENDA 的 `AgendaKind.FREE` 或 HERO 独占）。第一行 `HEAD = "今天没有课啦，接下来的时间……"`（中文省略号），第二行 `SUFFIXES = ["好好休息", "自由安排", "放松一下吧", "休息一下吧"]`，`pick(random)` 每次重绘随机抽一句（导出位图 / 单测可传 `freeSuffixIndex` 固定）。排版：基准字号 `clamp(h × 0.20, 14, 28)dp`，第二行 0.8 倍；水平、垂直双居中；优先「第一行 ≤ 2 行、第二行 ≤ 1 行、总高 ≤ 区域高」，否则 `scale −= 0.04` 重试（下限 0.50），到下限再按高度压行距（下限 0.72）。AGENDA 独占时铺满列表区；与「明天 / 后天」课程共存时占剩余高度 58%（46–120dp）。
- **顶栏日期 / 周数等高**（`equalHeaderTextSize`）：`common = clamp(base × (avail − gap) / (leftW@base + rightW@base), min, base)`，两段同字号、同粗体、同一条基线（`headCenterY − (ascent + descent) / 2`）。AGENDA：base 12.6 / min 8.0 / gap 8；WEEK：base 13.6 / min 8.4 / gap 7（扣掉 56dp 今日药丸）。

---

## 6. 背景与动效

- **时光色律**（`ui/theme/TimeMood.kt`）：四时段 晨光 06–10 / 晴昼 10–16 / 暮色 16–19 / 星夜 19–06；锚点 0 / 5 / 7.5 / 13 / 17.5 / 21 / 24 分段线性插值，整点不跳色；`scheme(hour, dark)` 给出 accent / accent2 / glow / paper / control 与 7 个特效强度（浅深两套冷蓝色板）；`Theme.kt` 里 `LyTimetableTheme` 每 30s 取一次 `TimeMood.scheme` → `tintColorScheme` 重设 Material 配色 → `LocalTimeMood` 供全局。
- **极光背景**（`ui/components/AuroraBackdrop.kt` + `Aurora.kt` + `HomeAmbient.kt`）：`LyAuroraBackdrop` 放在 `MainActivity` 根 `Box` 第一层（课表页、设置页共用、切页不重建），`SchoolImportActivity` 同款。图层：① `gen_bg_light/dark.webp`（1080×2400，`drawGenCover` 按 Cover 裁切铺底）→ ①-b 珠光可读薄纱竖渐变 → ② 时段色罩（`HomeAmbient.applyToBackground` 把底色三色标与两团光斑往时段色轻染）→ ③ 两团漂移光斑 + 第三团点睛光 → ④ `LyAuroraDecor`（日 / 月光晕、光束、48s 斜向流光、律动环弧与轨道珠、星屑、光尘流萤、夜间流星、底部地平线）。整层 28s 往返（`infiniteRepeatable(tween(28_000, LinearEasing), Reverse)`）、±2% 平移、`1.045` 微缩放，避免边缘露白。
- **动效与触感**（`Motion.kt` / `Haptics.kt` / `Fx.kt`）：6 个弹簧令牌、`pressScaleOnly` 按压缩放、`StaggeredReveal` 阶梯入场、`pageEnter` 整页入场、`os7Sheen` 扫光、`os7PressFx` 定点按压光、`os7ActiveGlow` 呼吸光、`os7DialogEntrance` 弹窗入场、`LyHaptic` 8 种语义触感。
- **降级**：`LocalReduceMotion`（系统动画缩放为 0 或省电模式）→ 全部动效定格 / `snap()`；`LocalFxRunning`（前台）为假 → 循环动效回收停止。

---

## 7. 测试与调试

- **单元测试 115 条 / 12 个类**（`app/src/test/…`，`./gradlew testDebugUnitTest`）：

| 测试类 | 条数 | 覆盖 |
| --- | --- | --- |
| `TimetableParserTest` | 17 | 粘贴文本解析、粘连行拆解、时间 / 节次 / 周次 |
| `WidgetSnapshotTest` | 15 | 桌面快照与 4×1 / 4×2 / 4×3 渲染回归 |
| `TimetableWeekViewTest` | 11 | 周视图数据、周次计算 |
| `WidgetNoClassCopyTest` | 11 | 无课日文案、随机后缀、等高表头公式 |
| `GdufePeriodsTest` | 10 | 广财默认作息、旧默认迁移与重映射 |
| `ReminderPopupSpecTest` | 8 | 弹窗文案（kicker / badge / note / timeRange …） |
| `SchoolTimetableImportTest` | 8 | 教务课表页解析结果转换 |
| `TimetableHolidayTest` | 6 | 节假日 / 调休对「今天有没有课」的影响 |
| `ClassReminderAccuracyTest` | 4 | 提醒时间计算准确性 |
| `TimetableSettingsCompatTest` | 4 | 设置 JSON 兼容与迁移 |
| `TimetableTableParserTest` | 2 | 表格型课表文本解析 |
| `TimeMoodTest` | 19 | 时光色律时段边界、插值、色板、特效强度、星屑 / 光尘 |

- **调试广播（仅 debug 变体，release 包不含）**：

```bash
# 写入一份含 22 字长课名 / 16 字长地点的广财作息示例课表（并给大学体育加一条停课例外）
adb shell am broadcast -a com.lelv.timetable.debug.SEED \
  -n com.lelv.timetable/com.lelv.timetable.debug.DebugSeedReceiver
# 渲染 25 张桌面卡片位图到 /sdcard/Android/data/com.lelv.timetable/files/previews/
adb shell am broadcast -a com.lelv.timetable.debug.DUMP_PREVIEWS \
  -n com.lelv.timetable/com.lelv.timetable.debug.DebugPreviewReceiver
# 打印当前桌面快照 JSON
adb shell am broadcast -a com.lelv.timetable.debug.DUMP_WIDGET_STATE \
  -n com.lelv.timetable/com.lelv.timetable.debug.DebugSeedReceiver
```

---

## 8. 版本演进

| 版本 | 要点 |
| --- | --- |
| 1.0.0 | 从作者的另一款应用「乐律管家」中拆出课表域独立成 App：打开即周课表；设置页 6 组承载非查看功能；自适应桌面卡片（HERO / AGENDA / WEEK）；课前 / 上课 / 下课提醒与自动勿扰；离线 OCR / 教务 / 粘贴 / 手动四种导入 |
| 1.0.1 | 默认作息改广财佛山校区（旧默认自动迁移重映射）；修复桌面卡片预览与组件文字 / 图片压缩拉伸；移植弹簧、按压回弹、扫光、触感、阶梯入场、页面淡入淡出等动效 |
| 1.0.2 | 上课提醒改弹窗通知（解锁 heads-up + 锁屏 / 息屏全屏弹窗卡片）；无课日大字「今天没有课啦，接下来的时间……」+ 随机一句居中放大；应用内背景换生成式极光动画 + 时光色律；组件顶栏日期 / 周数等高排列；修复「添加到桌面」误报与冻结时深浅色错配 |

更细的变更见 [CHANGELOG.md](../CHANGELOG.md)。
