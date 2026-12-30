import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// 正式签名走仓库根目录的 keystore.properties（已在 .gitignore，绝不提交）；
// 没有配置签名密钥时，release 构建自动退回 debug 签名，方便自己编译安装。
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}
val releaseStoreFile = keystoreProps.getProperty("storeFile")
    ?.takeIf { it.isNotBlank() }
    ?.let { rootProject.file(it) }
val hasReleaseKey = releaseStoreFile?.exists() == true &&
    !keystoreProps.getProperty("storePassword").isNullOrBlank() &&
    !keystoreProps.getProperty("keyAlias").isNullOrBlank()

android {
    namespace = "com.lelv.timetable"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.lelv.timetable"
        minSdk = 27
        targetSdk = 36
        // v1.0.0：从乐律管家拆出的独立课表应用。
        //          只保留「课表查看 / 课程管理 / 学期与节次 / 课前提醒 / 上课模式 / 自适应桌面卡片」，
        //          不含自习、周复盘、场景、AI 对话等其它模块；打开即课表，其余功能集中到设置页。
        // v1.0.1：默认作息改为广财佛山校区（旧默认作息自动迁移并重映射课程时间）；
        //          修复设置页卡片预览与桌面组件文字/图片被压缩拉伸；移植乐律管家动画与触感反馈。
        // v1.0.2：上课提醒改为弹窗通知（解锁横幅 heads-up + 锁屏/息屏全屏弹窗卡片）；
        //          无课日卡片改为「今天没有课啦，接下来的时间……」+ 随机一句，文字居中放大；
        //          组件顶部日期与周数等高排列；App 内背景换成乐律管家同款生成式极光动画界面。
        versionCode = (project.findProperty("versionCodeOverride") as String?)?.toIntOrNull() ?: 3
        versionName = (project.findProperty("versionNameOverride") as String?) ?: "1.0.2"
    }

    splits {
        abi {
            isEnable = true
            reset()
            // 本机中文 OCR 使用 bundled 版本，按 ABI 分包；x86_64 供模拟器验收。
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword") ?: keystoreProps.getProperty("storePassword")
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = if (hasReleaseKey) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.0")
    // 本机中文 OCR（bundled，不依赖 Play Services）；识图导入全程离线、不上传图片。
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    testImplementation("junit:junit:4.13.2")
}