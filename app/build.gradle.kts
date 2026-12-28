import java.util.Properties

plugins {
    id("com.android.application")
    // built-in Kotlin 之下，编译器插件照旧单独应用；不再有 org.jetbrains.kotlin.android
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

/**
 * versionCode = git 提交数。
 *
 * ── 为什么不用手写的 1、2、3 ──────────────────────────────────
 *
 * 手写必然忘。忘的后果不是「版本号不好看」，是**装不上**：Android 拒绝
 * 用相同或更低的 versionCode 覆盖安装，用户会收到「应用未安装」，
 * 而真正的原因藏在 versionCode 里，跟代码一点关系都没有。
 *
 * 提交数是单调递增的，正好是 versionCode 需要的语义。而且它不撒谎 ——
 * 「第 35 个构建」比「版本 1」诚实得多。
 *
 * ── 取不到的兜底 ────────────────────────────────────────────
 *
 * 从 zip 包解压出来的源码没有 .git，这时 `git rev-list` 会失败。
 * 兜底成 1 会让它比现有的 35 小 —— 覆盖安装会失败，但至少**不会**
 * 悄悄装上一个 versionCode 顺高的包，把「这一版到底是哪一版」搞乱。
 *
 * 打包成 zip 分发时请附带 .git，或者手工传 -PversionCode=N。
 */
val gitVersionCode: Int by lazy {
    runCatching {
        providers.exec {
            commandLine("git", "rev-list", "--count", "HEAD")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim().toInt()
    }.getOrDefault(1)
}

/**
 * versionName：从 git **tag** 推导；没有 tag 就用提交短哈希。
 *
 * 逻辑照搬 Aliothmoon/MAA-Meow 的 `gitVersionName`（app/build.gradle.kts）：
 *
 *     git describe --tags --always
 *
 * `--always` 是关键：HEAD 上有 tag 就输出 tag 名，没有就输出**短哈希**。于是这一行
 * 同时覆盖了两种处境，不需要先判断「有没有 tag」。
 *
 * 然后按 tag 的形状分三种情况（正则匹配 `v1.2.3` / `v1.2.3-alpha.1` /
 * `v1.2.3-12-gabc1234`）：
 *
 * | HEAD 的位置 | versionName |
 * |---|---|
 * | 正好在 v0.3.0 上 | `0.3.0` |
 * | 正好在 v0.3.0-alpha.1 上 | `0.3.0-alpha.1` |
 * | v0.3.0 之后又提交了 12 次 | `0.3.1-alpha.12` |
 * | 从来没打过 tag（纯哈希） | `a449de7` |
 * | 连 .git 都没有（zip 分发） | `0.0.0-dev` |
 *
 * 第三行是 MAA 的选择：tag 之后的新提交自动把 patch 位 +1 并标 alpha，于是「这
 * 个包比上一版新多少」一眼能看出来，而不是一直显示旧 tag 号骗人。
 */
val gitVersionName: String by lazy {
    val desc = runCatching {
        providers.exec {
            commandLine("git", "describe", "--tags", "--always")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim()
    }.getOrDefault("")

    val match = Regex(
        """^v?(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z.]+))?(?:-(\d+)-g[0-9a-f]+)?$"""
    ).matchEntire(desc)
    if (match != null) {
        val (major, minor, patch, pre, distance) = match.destructured
        when {
            distance.isEmpty() && pre.isEmpty() -> "$major.$minor.$patch"
            distance.isEmpty() -> "$major.$minor.$patch-$pre"
            else -> "$major.$minor.${patch.toInt() + 1}-alpha.$distance"
        }
    } else {
        desc.removePrefix("v").ifEmpty { "0.0.0-dev" }
    }
}

/*
 * release 签名。
 *
 * 口令放在根目录的 keystore.properties（不入库，见 .gitignore）。文件不存在时
 * 回退到 debug 签名 —— 别人 clone 下来、或者 CI 上没有密钥，`assembleRelease`
 * 仍然能跑出一个能装的包，只是证书是 debug 的。
 *
 * 换证书的代价：Android 不认签名不同的覆盖安装，已装的用户必须卸载重装，
 * 本地数据（Room 库）会跟着没。所以这个 keystore 一旦对外发过包就不要换。
 */
val keystorePropsFile = rootProject.file("keystore.properties")
// 写成 Properties() 而不是 java.util.Properties()：Kotlin DSL 里 `java` 已被
// Gradle 的 JavaPluginExtension 占用，全限定名会解析失败
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.whitemoon319.ocvault"
    /*
     * compileSdk 37 不是主动选择：miuix-blur 的 AAR 元数据要求它，AGP 直接拒绝更低的值。
     * 也就是说这个数字是被依赖顶上去的，不附带「已适配 Android 17 行为变更」的承诺。
     *
     * targetSdk 跟到 36（Android 16）。34 停在 Android 14，等于 15 / 16 的所有行为变更
     * 都靠系统兼容开关兜着走 —— edge-to-edge 强制、可预测返回强制、前台服务类型校验、
     * 16KB page size，一项都没有主动表态。
     *
     * 已知适配状态：
     *   · edge-to-edge：MainActivity 已调 enableEdgeToEdge()，15 起的强制全面屏不再需要额外开关
     *   · 可预测返回：Manifest 已开 enableOnBackInvokedCallback；36 起该属性失效（强制开）
     *   · 前台服务类型：本项目没有 Service，提醒走 AlarmManager + Notification，不涉及
     *   · 16KB page size：没有 native 库，不涉及
     */
    compileSdk = 37

    // AGP 9 要求 build-tools >= 36.0.0；本机只装了 35.0.0 和 36.0.0，钉在 36.0.0
    buildToolsVersion = "36.0.0"

    defaultConfig {
        // Alpha 1 is a separate installation, even when built by the tag workflow.
        val version = project.findProperty("versionName") as String? ?: gitVersionName
        val trial = version.startsWith("3.0.0-alpha.")
        buildConfigField("boolean", "MULTI_TIMELINE", version.startsWith("3.").toString())
        applicationId = if (trial) "com.whitemoon319.ocvault.alpha" else "com.whitemoon319.ocvault"
        buildConfigField("boolean", "TIME_TRIAL", trial.toString())
        manifestPlaceholders["vaultLabel"] = if (trial) "@string/trial_app_name" else "@string/app_name"
        manifestPlaceholders["enableReminders"] = (!trial).toString()
        minSdk = 26
        /* Android 16。从 34 提到 36 是有意的：停在 34 等于对 15 / 16 的行为变更不表态 */
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        /*
         * versionCode 走 git 提交数，可以用 -PversionCode=N 手工覆盖
         * （打 zip 分发包、.git 缺失时用得上）。
         *
         * versionName 是给人看的，versionCode 是给系统判断「谁更新」的。
         * 两者不需要有关系 —— 而且事实上一直没关系：versionName 从 M1 到
         * M3 一直是 0.1.0-alpha.1 没动过，versionCode 已经从 1 走到 50 多。
         * 现在补到 0.2.0-alpha.1，是因为「加完同步和双文风还是 0.1.0」
         * 报 bug 时对不上号了；但 versionName 的语义仍然是「这一档功能」，
         * 不复位、不跟提交数对齐。
         */
        versionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull()
            ?: gitVersionCode
        /* CI 用 -PversionName 覆盖（tag 包按 tag 名出包）；本地一律从 git 推导 */
        versionName = (project.findProperty("versionName") as String?) ?: gitVersionName
        vectorDrawables { useSupportLibrary = true }
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".dbg" }
        /*
         * 有 keystore.properties 就用正式证书签，没有就退回 debug 证书。
         *
         * 之前这里写死 debug 签名，是为了让 release 包能直接覆盖 debug 包做
         * 性能对照；现在密钥有了，正式包必须用正式证书 —— 用户装过一次
         * 之后就用它认更新了。
         */
        release {
            signingConfig = if (keystorePropsFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            /*
             * 开 R8。
             *
             * 这不是"发布前才做的事"——它现在就是性能对照实验的实验组。
             * debug 构建下 Compose 没有内联、没有裁剪、每个 Composable
             * 都是独立对象，还带调试插桩；同一份代码在 debug 和 release
             * 上的滚动性能可以差两三倍。不装 release 就永远分不清"卡"是
             * 代码问题还是构建类型问题。
             */
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        /*
         * 关掉的话 BuildConfig 根本不会生成，「关于」里的版本号只能手写，
         * 而手写的版本号一定会和 build.gradle 里的 versionName 不同步 ——
         * 用户看到的是 0.3.0，装的是 0.1.0-alpha.1，报 bug 时对不上号。
         *
         * AGP 8 起 buildConfig 默认是 false（省生成代码），要显式打开。
         */
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

// AGP 9 移除了 android.kotlinOptions{}，jvmTarget 挪到 kotlin.compilerOptions
kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

ksp {
    // 导出 schema。以后加字段要写 Migration，不能靠 fallbackToDestructiveMigration ——
    // 用户的档案是真数据，一次「清库重来」就是灾难
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.exifinterface:exifinterface:1.4.1")
    implementation("androidx.activity:activity-compose:1.12.4")

    // 主题里用了 IndicationNodeFactory 自己做「无水波纹」的 indication，
    // 那是 Compose foundation 1.7 才有的接口；2024.06.00（1.6.8）编不过
    implementation(platform("androidx.compose:compose-bom:2026.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    /*
     * 液态玻璃的后台采集与模糊。
     *
     * ── 为什么需要它 ─────────────────────────────────────
     * Compose 自带的 Modifier.blur() 只能模糊「自己」，拿不到身后的
     * 内容。要做到「玻璃」必须先把背后那一层录成 GraphicsLayer，再
     * 在绘制时采样回来 —— 这套采集机制是 miuix-blur 的 Backdrop，
     * 自己写要动 RenderNode 和 layer 管理，不是底栏该背的成本。
     *
     * 0.9.2 而不是 0.9.4：0.9.4 依赖 Compose 1.12.0，而 1.12.0 要求
     * compileSdk 37（本机和 CI 都没有）。0.9.2 要 Compose 1.11.1，
     * compileSdk 35 即可，API 与 0.9.4 一致（drawBackdrop / blur /
     * colorControls / runtimeShaderEffect 签名相同）。
     */
    implementation("top.yukonga.miuix.kmp:miuix-blur-android:0.9.4")
    /*
     * MIUI X 的组件与主题本体。
     *
     * blur 只是它的一个特效模块，光有 blur 不叫 MIUI X —— 规范体现在
     * 组件形态上：FloatingNavigationBar、Card 的大圆角与间距、
     * SuperSwitch / SuperSlider、TopAppBar 的胶囊按钮、
     * 以及 MiuixTheme 的一套字号与色板。
     *
     * 0.8.8 是 miuix-android 这条线的最后一版（之后拆成了
     * core/ui/material/glass/nav 等独立模块，0.9.5 那套要 Compose 1.13 +
     * Kotlin 2.5，本项目是 1.11.3 / 2.4.21，上不去）。
     * 0.8.8 要 Compose 1.10.3，低于本项目，取高版本，安全。
     */
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.4")
    /* materialkolor：SukiSU 用的同一个取色库，一颗种子出整套 M3 色板 */
    implementation("com.materialkolor:material-kolor:5.0.1")
    implementation("top.yukonga.miuix.kmp:miuix-icons-android:0.9.4")

    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    /*
     * miuix 弹窗使用 NavigationEventHandler，根节点显式提供分发器，
     * 保持弹窗与应用内返回手势的优先级一致。
     */
    implementation("androidx.navigationevent:navigationevent-compose:1.1.2")


    // Room 2.8 起才完整支持 KSP2；2.6.1 的 processor 在 KSP2 下会炸
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // M2：只用 OkHttp，不引 Retrofit —— 一共三个接口，Retrofit 的
    // 注解 + converter 反而多一层，调试时还得多看一层堆栈
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // token 存 EncryptedSharedPreferences：普通 SP 是明文，root 或备份就能读
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    // 莫奈取色（把背景图的色相推成整套配色）用的是 Material Color Utilities ——
    // 与 Android 系统动态取色同一套算法，但它只随 View 版的 material 库发布，
    // material3 里没有。这里只用 com.google.android.material.color.utilities 下几个
    // 纯计算类（QuantizerCelebi / Score / SchemeTonalSpot），不碰任何 View 组件。
    implementation("com.google.android.material:material:1.12.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    // 单元测试。纯 JVM 跑、不需要设备 —— 这个项目最缺的就是「不靠用户手动编译也能验证」
    // 的那条通路，所以先从纯函数（裁剪数学）开始覆盖。
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.06.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    // Android 17 移除了 InputManager.getInstance；Espresso 3.5 会在 Compose
    // 测试的 idle / click 路径反射这个方法，导致真机交互测试无法启动。
    // 3.7 已切换到公开的输入注入路径，兼容当前 compile/target SDK。
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")

}

// ──────────────────────── i18n 校验 ────────────────────────
/*
 * 构建期检查两语文案的一致性。做法对齐 Aliothmoon/MAA-Meow 的 `I18nVerifyPlugin`：
 * 那边给 Gradle 写了插件挂到 preBuild；本项目只有一个模块，一个 task 就够。
 *
 * 检查三件事，都是「编译会过、运行才出错」的那类：
 *   1. values / values-en 的 key 集合必须完全相等
 *      —— 漏翻一条，那一句会静默回退到另一种语言，没人会发现
 *   2. 带序号的占位符（%1$s）必须一一对应
 *      —— 对不上会崩在 String.format，堆栈里只有一行 resource id
 *   3. 有 X_lit 的 key 必须在 LiteraryMap 里登记
 *      —— 漏登记则雅言永远退回白话；编译不报错，界面看上去「就是这种写法」
 *
 * 第 3 条最容易漏：文案加了两条、界面写了 tr(...)，却忘了映射表那一行。
 */
tasks.register("verifyI18n") {
    group = "verification"
    description = "校验两语文案的 key 集合 / 占位符 / 雅言映射"
    val res: File = layout.projectDirectory.dir("src/main/res").asFile
    val srcRoot: File = layout.projectDirectory.dir("src/main/java").asFile
    inputs.dir(res)
    inputs.dir(srcRoot)
    doLast {
        /* 只取 key 与文本；XML 转义由 aapt 负责，这里不重复校验 */
        val stringRe = Regex("<string\\s+name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
        /* Android 带序号占位符：%1$s、%2$d、%1$04d */
        val placeholderRe = Regex("""%\d+\$[-#+ 0-9.]*[a-zA-Z]""")

        fun parse(f: File): Map<String, String> =
            stringRe.findAll(f.readText()).associate { it.groupValues[1] to it.groupValues[2] }

        fun placeholders(v: String): Map<String, Int> =
            placeholderRe.findAll(v).map { it.value }.groupingBy { it }.eachCount()

        val zh = parse(File(res, "values/strings.xml"))
        val en = parse(File(res, "values-en/strings.xml"))
        val errors = mutableListOf<String>()

        val missing = (zh.keys - en.keys).sorted()
        if (missing.isNotEmpty()) {
            errors += "values-en 缺 ${missing.size} 条：${missing.take(12)}"
        }
        val extra = (en.keys - zh.keys).sorted()
        if (extra.isNotEmpty()) {
            errors += "values-en 多 ${extra.size} 条：${extra.take(12)}"
        }

        zh.keys.intersect(en.keys).sorted().forEach { k ->
            if (placeholders(zh.getValue(k)) != placeholders(en.getValue(k))) {
                errors += "占位符不一致：$k\n    zh: ${zh.getValue(k)}\n    en: ${en.getValue(k)}"
            }
        }

        val textDir = File(srcRoot, "com/whitemoon319/ocvault/ui/text")
        val registry = File(textDir, "LiteraryMap.kt").readText()
        val tables = textDir.listFiles().orEmpty().filter { it.name.startsWith("Literary") && it.name.endsWith("Terms.kt") }
        val registration = Regex("""register(\w+)Terms\(\)""")
        val calls = registration.findAll(registry).map { it.groupValues[1] }.toList()
        val groups = tables.map { it.name.removePrefix("Literary").removeSuffix("Terms.kt") }
        if (calls.sorted() != groups.sorted()) errors += "LiteraryMap 注册的分表与文件不一致"

        val pair = Regex("""put\(R\.string\.(\w+),\s*R\.string\.(\w+)\)""")
        val mapped = mutableSetOf<String>()
        tables.forEach { file ->
            pair.findAll(file.readText()).forEach { match ->
                val (plain, literary) = match.destructured
                if (!mapped.add(plain)) errors += "重复登记雅言文案 $plain"
                if (literary != "${plain}_lit" || plain !in zh || literary !in zh) {
                    errors += "雅言文案映射有误 $plain → $literary"
                }
            }
        }
        val need = zh.keys.filter { it.endsWith("_lit") }.map { it.removeSuffix("_lit") }.toSet()
        val notMapped = (need - mapped).sorted()
        if (notMapped.isNotEmpty()) errors += "LiteraryMap 漏登记 ${notMapped.size} 条：${notMapped.take(12)}"

        if (errors.isNotEmpty()) {
            throw GradleException(
                buildString {
                    appendLine("i18n 校验失败（${errors.size} 类问题）：")
                    errors.forEach { appendLine("  - $it") }
                    appendLine()
                    append("改完再跑：./gradlew :app:verifyI18n")
                }
            )
        }
        logger.lifecycle("i18n 校验通过：${zh.size} 条 key")
    }
}

/* 每次构建都过一遍。文案出错不该等到装机才发现 */
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn("verifyI18n") }
