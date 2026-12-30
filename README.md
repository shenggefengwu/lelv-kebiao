# 乐律课表 · LeLv Timetable

[![Release](https://img.shields.io/github/v/release/shenggefengwu/lelv-kebiao?style=flat-square&color=blue)](https://github.com/shenggefengwu/lelv-kebiao/releases)
![License](https://img.shields.io/badge/license-MIT-blue?style=flat-square)
![Android](https://img.shields.io/badge/Android-8.1%2B%20(API%2027)-3DDC84?style=flat-square&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4.0-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square)

**打开就是课表的纯本地 Android 课表应用**：周视图一亮就是整周课程，识图 / 教务 / 粘贴 / 手动四种导入，课前上课弹窗提醒，随尺寸变形的自适应桌面卡片，还有随时间流转的极光动画背景。
没有账号、没有广告、没有统计；数据全部加密存在你自己的手机里。

<a href="https://github.com/shenggefengwu/lelv-kebiao/releases/latest"><img src="https://img.shields.io/badge/⬇%20下载最新版%20APK-v1.0.2-2ea44f?style=for-the-badge" alt="Download APK" /></a>

---

## 目录

- [功能特性](#功能特性)
- [截图](#截图)
- [下载安装](#下载安装)
- [权限与隐私](#权限与隐私)
- [自己构建](#自己构建)
- [项目结构](#项目结构)
- [设计文档](#设计文档)
- [已知限制](#已知限制)
- [参与贡献](#参与贡献)
- [开源协议](#开源协议)

---

## 功能特性

- **点开图标，直接是课表**：7 列 × 12 节周视图，多学期切换，左右滑切周（不在本周时一键「回到本周」），点课程块看详情 / 编辑。
- **四种导入方式**
  - 识图导入：拍 / 选一张课表截图，**本机离线 OCR**（ML Kit 中文模型打包在 APK 里，不上传图片）识别课程、地点、教师、周次，预览确认后再替换；
  - 教务导入：内置网页登录强智教务（`jwxt.gdufe.edu.cn`），登录后一键只读解析课表；
  - 粘贴文本导入（如「周一 3-4节 高等数学 @ 一教301 1-16周」）；
  - 手动添加 / 编辑，可设调课、停课。
- **作息默认广财佛山校区 12 节**（1 08:30–09:15 … 12 21:05–21:50），节次时间可逐节手动修改，也可一键恢复默认；从旧版本升级的旧默认作息会自动迁移重映射。
- **弹窗上课提醒**：课前 10 / 15 / 30 分钟 + 上课 + 下课，三颗精确闹钟只挂最近一节课、触发后自动续排；解锁使用中弹 heads-up 横幅，锁屏 / 息屏时点亮屏幕并直接弹出全屏提醒卡片；可选自动进入课堂模式（勿扰）并在下课后恢复。
- **自适应桌面卡片**：拖多大画多大，按尺寸自动切换三种形态 —— **HERO**（下一节横条）、**AGENDA**（今日课程清单）、**WEEK**（整周网格）；整张位图等比渲染不变形，玻璃外壳与位图深浅色成对下发；无课日显示「今天没有课啦，接下来的时间……」+ 随机一句；顶栏日期与周数等比等高排列。
- **会呼吸的界面**：从同作者的「乐律管家」移植的生成式极光动画背景 + 时光色律（晨光 / 晴昼 / 暮色 / 星夜四时段随时间连续变色）、弹簧按压缩放、玻璃扫光、阶梯入场、8 种语义触感；系统关闭动画或省电模式时自动定格降级。
- **设置页 6 组**：课程管理 / 学期与节次 / 上课提醒 / 桌面卡片 / 权限与系统 / 关于 —— 除看课表外的全部功能都在这里。

## 截图

| 主课表 · 暮色极光 | 主课表 · 星夜深色 | 弹窗提醒 · 锁屏全屏卡片 | 弹窗提醒 · 解锁横幅 |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/01-main-timetable-dusk-light.jpg" width="200" /> | <img src="docs/screenshots/02-main-timetable-starry-dark.jpg" width="200" /> | <img src="docs/screenshots/11-reminder-fullscreen-popup.jpg" width="200" /> | <img src="docs/screenshots/10-notification-heads-up.jpg" width="200" /> |
| **桌面卡片 · 4×3 整周网格** | **桌面卡片 · 4×2 今日课程** | **桌面卡片 · 无课日大字** | **设置页** |
| <img src="docs/screenshots/17-widget-4x3-week-dark.jpg" width="200" /> | <img src="docs/screenshots/15-widget-4x2-today-light.jpg" width="200" /> | <img src="docs/screenshots/13-widget-4x2-no-class.jpg" width="200" /> | <img src="docs/screenshots/05-settings-top.jpg" width="200" /> |

| 课程详情 | 上课提醒设置与卡片预览 | 组件渲染 · 今日课程 4×2 | 组件渲染 · 无课日 4×2 |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/04-course-detail.jpg" width="200" /> | <img src="docs/screenshots/06-settings-reminder-widget-preview.jpg" width="200" /> | <img src="docs/screenshots/21-widget-render-agenda-4x2.jpg" width="300" /> | <img src="docs/screenshots/23-widget-render-no-class-4x2.jpg" width="300" /> |

更多截图（24 张，含晴昼 / 星夜 / 深色组件 / 桌面卡片预览 / 权限页等）见 [`docs/screenshots/`](docs/screenshots/)，完整原始验收截图打包在 [Releases](https://github.com/shenggefengwu/lelv-kebiao/releases) 的附件里。

## 下载安装

去 **[Releases](https://github.com/shenggefengwu/lelv-kebiao/releases/latest)** 下载 APK，按手机 CPU 架构选一个（不确定就选 **arm64-v8a**，2019 年后的手机基本都是）。
> Release 附件统一用 ASCII 文件名 `LeLvTimetable-v1.0.2-*`（GitHub 会清理附件名里的非 ASCII 字符，中文名会变成残缺的 `-v1.0.2-...`），内容就是发布包里的同名中文文件。

| 安装包（v1.0.2） | 适用设备 | 大小 | SHA-256 |
| --- | --- | --- | --- |
| `LeLvTimetable-v1.0.2-arm64-v8a.apk` | **真机推荐**（绝大多数 Android 手机） | 15.17 MB | `0f6dec89943c17a54ad63ed121f4bf6e2360f142fad424385fbc7bab5c6d24ab` |
| `LeLvTimetable-v1.0.2-armeabi-v7a.apk` | 旧款 32 位手机 | 11.09 MB | `4bcb9cec778ce15edac80ea226af5c247b0f0ebaa0948dc7a77324ec84b3f77c` |
| `LeLvTimetable-v1.0.2-x86_64.apk` | 模拟器 / x86 平板 | 15.71 MB | `ce3b64d8fd2a201ad5707b1b509ca49297d69f53302ca92b6e7bdb17e5b9a8d5` |
| `LeLvTimetable-v1.0.2-screenshots.zip` | 24 张验收截图 + 25 张组件渲染位图（不含 APK，纯截图） | 33.35 MB | — |

- **系统要求**：Android 8.1（API 27）及以上。
- **安装**：把 APK 传到手机，允许「安装未知来源应用」后点开安装；或电脑连好 USB 调试后 `adb install -r LeLvTimetable-v1.0.2-arm64-v8a.apk`。
- **校验**（可选）：`certutil -hashfile LeLvTimetable-v1.0.2-arm64-v8a.apk SHA256`，与上表或 Release 附件里的 `SHA256SUMS.txt` 对比。
- **三个包只装一个**，不要叠装。
- **首次启动**会请求通知权限（用于上课提醒）；Android 14+ 如未自动允许「全屏通知」，到「乐律课表 → 设置 → 权限与系统 → 弹窗提醒」点一下去开启即可，未开启时仍会弹横幅，不丢提醒。
- 想自己编译？见下方[自己构建](#自己构建)。注意：**自己编译出来的包签名与 Release 里的包不同，两者不能互相覆盖安装**（切换前先卸载，卸载会清掉本机课表数据）。

### 更新日志

见 [CHANGELOG.md](CHANGELOG.md)（当前 v1.0.2）。

## 权限与隐私

**一句话：没有账号、没有服务器、没有统计 SDK，课表只存在你手机里。**

| 权限 | 用途 |
| --- | --- |
| `POST_NOTIFICATIONS` | 上课提醒通知（Android 13+ 运行时申请） |
| `USE_FULL_SCREEN_INTENT` | 锁屏 / 息屏时弹出全屏提醒卡片（未授权时退回横幅） |
| `SCHEDULE_EXACT_ALARM`、`USE_EXACT_ALARM` | 让课前 / 上课 / 下课提醒准点响 |
| `ACCESS_NOTIFICATION_POLICY` | 可选：上课自动进入勿扰（课堂模式），下课恢复 |
| `RECEIVE_BOOT_COMPLETED`、`WAKE_LOCK`、`VIBRATE` | 重启后重排提醒与桌面卡片、提醒震动 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 可选：引导加入电池优化白名单，避免提醒被系统杀掉 |
| `INTERNET`、`ACCESS_NETWORK_STATE` | 仅用于内置 WebView 访问学校教务系统导入课表 |

- **数据存在哪**：`filesDir/timetable.json.enc`，JSON 整体用 **AES-256-GCM** 加密，密钥由 Android Keystore 托管，不落盘、不导出；`android:allowBackup="false"`，不参与系统云备份。
- **识图导入**：使用打包在 APK 内的 ML Kit 中文文字识别模型，**完全离线**，图片不上传。
- **教务导入**：应用只提供一个内嵌浏览器页面，由你**本人**输入学号、密码和验证码登录学校教务系统，登录后只读取课表页面解析；应用不读取、不保存、不上传你的账号密码。明文 HTTP 只对 `gdufe.edu.cn` 及其子域和白名单本地调试地址放行，其余强制 HTTPS。
- 应用内没有任何第三方统计、埋点、广告 SDK。

## 自己构建

**环境要求**

- JDK 17（请设置 `JAVA_HOME`）
- Android SDK：Platform **36**、Build-Tools 36.x（设置 `ANDROID_HOME` 或在根目录建 `local.properties` 写 `sdk.dir=...`）
- Gradle 8.13（用仓库自带的 wrapper 即可，首次运行会自动下载）
- 构建工具链：AGP 8.9.1 · Kotlin 2.4.0 · Jetpack Compose BOM 2024.12.01

**命令**

```bash
git clone https://github.com/shenggefengwu/lelv-kebiao.git
cd lelv-kebiao

./gradlew testDebugUnitTest     # 跑单测：115 条（Windows 用 gradlew.bat，下同）
./gradlew assembleDebug         # 调试包 → app/build/outputs/apk/debug/
./gradlew assembleRelease       # 发布包，三个 ABI → app/build/outputs/apk/release/
```

> 没有配置签名密钥时，`assembleRelease` 会**自动退回用 debug 签名**，装到自己手机上一样能用（只是不能覆盖安装 Release 里作者签名的包）。
> 想用自己的私钥签名：在仓库根目录新建 `keystore.properties`（已在 `.gitignore` 里，不会被提交）：

```properties
storeFile=keystore/your-release.jks
storePassword=你的密码
keyAlias=你的别名
keyPassword=你的密码
```

> ⚠️ 本仓库**不包含**任何签名密钥、`keystore.properties`、`local.properties`；请勿把你自己的密钥提交到公开仓库。
> 调试小工具（仅 debug 变体）：「SEED」播种示例课表、「DUMP_PREVIEWS」批量导出 25 张桌面卡片位图、「DUMP_WIDGET_STATE」打印快照 —— 用法见 [docs/DESIGN.md](docs/DESIGN.md)。

## 项目结构

```
lelv-kebiao/
├─ app/
│  ├─ build.gradle.kts                 单模块配置：包名 com.lelv.timetable、ABI 分包、R8 混淆
│  ├─ proguard-rules.pro               保留序列化 / ML Kit / 组件与接收器
│  └─ src/
│     ├─ main/
│     │  ├─ AndroidManifest.xml        权限、Activity / Receiver / 桌面组件声明
│     │  ├─ assets/school_timetable_parser.js   强智教务课表页只读解析脚本
│     │  ├─ java/com/lelv/timetable/   core（课表模型/解析/提醒/节假日/OCR）· data（加密存储）
│     │  │                             ui（Compose 界面：课表 / 设置 / 弹窗 / 极光背景 / 动效）· widget（桌面卡片）
│     │  └─ res/                       布局（桌面卡片 XML 壳）· 图标 · 极光底图 · 主题
│     ├─ debug/                        仅调试版：SEED / DUMP_PREVIEWS / DUMP_WIDGET_STATE 广播
│     └─ test/                         12 个测试类 / 115 条 JVM 单测
├─ docs/
│  ├─ DESIGN.md                        架构与关键算法说明
│  └─ screenshots/                     README 截图（压缩版）
├─ tools/make_icons.ps1                由前景图生成各密度启动图标的脚本（可选）
├─ CHANGELOG.md · LICENSE · README.md
└─ gradlew · gradlew.bat · gradle/wrapper/ · build.gradle.kts · settings.gradle.kts · gradle.properties
```

更详细的目录级职责见 [docs/DESIGN.md](docs/DESIGN.md#1-总体架构)。

## 设计文档

[docs/DESIGN.md](docs/DESIGN.md) 里有：

- 分层架构与读码路线；
- 数据模型、周次计算、默认作息迁移、Android Keystore + AES-256-GCM 加密落盘与写入可靠性；
- 四种课程导入（含 OCR 粘连行拆解 `parseGluedLine`）；
- 弹窗通知设计（高优先级渠道 + `fullScreenIntent` 全屏弹窗卡片 + 文案纯函数）；
- 桌面卡片渲染（HERO / AGENDA / WEEK 判定阈值、等比位图、外壳位图成对下发、无课日大字与等高表头算法）；
- 时光色律与极光背景图层、动效令牌与降级门控；
- 115 条单测分布与调试广播用法。

## 已知限制

1. **全屏弹窗的最终形态取决于系统 / 厂商 ROM**：Android 的规则是「锁屏或息屏时由系统拉起全屏弹窗页，解锁使用时退化为 heads-up 横幅」。Android 16 原生模拟器上息屏实测会点亮屏幕并直接弹出全屏卡片；vivo OriginOS 等厂商可能接管为原子通知 / 横幅，请到系统通知设置里允许「上课弹窗提醒」的横幅与锁屏通知。
2. **默认作息是广财佛山校区**，广州校区或其他学校请到「设置 → 学期与节次 → 节次时间」逐节修改（节次轴固定 12 节，暂不支持增删节数）；广州校区作息未内置预设（官方未公布第 12 节时间），只在弹窗里写明差异。
3. **教务导入目前只适配广财的强智教务（`jwxt.gdufe.edu.cn/jsxsd`）课表页结构**；其他学校可以用识图、粘贴文本或手动添加。
4. **识图准确率取决于截图清晰度**：一图多课、表格线干净、字不太小的时候识别最稳；个别教师名被漏读属正常，导入前可在预览里改。
5. **4×1 横条形态**能否拖出来取决于桌面（Launcher）的最小网格高度；4×2 / 4×3 / 4×4 正常。
6. **无课日的随机句在每次重绘时重新抽**（拖动尺寸、跨天、重启等），同一天里可能换一句；如果更想要「一天一换、当天固定」可以自行改 `TimetableWidgetUpdater`。
7. 部分机型（尤其是国内厂商 ROM）会严格限制后台精确闹钟与自启动，若收不到提醒请按设置页「权限与系统」的提示把应用加入电池优化白名单 / 自启动白名单。

## 参与贡献

欢迎 Issue 和 Pull Request！

- 提 Bug 时请写清：机型 + Android 版本 + 桌面（Launcher）名称 + 复现步骤，能配截图更好；
- 提 PR 前请先跑 `./gradlew testDebugUnitTest`，保证 115 条单测全过；改 UI 的 PR 请附上修改前后截图；
- 提交代码请遵循项目风格：逻辑放 `core/` 纯 Kotlin 并补单测，界面不引第三方统计 / 广告 / 闭源 SDK；
- 请勿在代码、截图、Issue 里出现你的学号、密码、真实姓名等隐私信息。

## 开源协议

本项目基于 [MIT License](LICENSE) 开源，© 2026 shenggefengwu。你可以自由使用、修改、分发、商用，只需保留版权声明与协议文本。

**声明**：本项目为个人开源作品，与广东财经大学官方无关；教务导入只是在应用内嵌网页中访问学校公开的教务系统，不绕过任何验证；内置的识图功能使用 Google ML Kit（遵循其各自的开源 / 使用条款）；「乐律课表」名称与图标仅用于标识本项目。
