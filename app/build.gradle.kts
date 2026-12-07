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
fun gitCommitCount(repoDir: java.io.File): Int = try {
    val proc = ProcessBuilder("git", "rev-list", "--count", "HEAD")
        .directory(repoDir)
        .redirectErrorStream(true)
        .start()
    val text = proc.inputStream.bufferedReader().use { it.readText() }.trim()
    proc.waitFor()
    text.toIntOrNull() ?: 1
} catch (e: Exception) {
    1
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
    compileSdk = 34

    // AGP 9 要求 build-tools >= 36.0.0；本机只装了 35.0.0 和 36.0.0，钉在 36.0.0
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.whitemoon319.ocvault"
        minSdk = 26
        targetSdk = 34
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
            ?: gitCommitCount(rootDir)
        versionName = "0.2.0-alpha.1"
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
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.1")

    // 主题里用了 IndicationNodeFactory 自己做「无水波纹」的 indication，
    // 那是 Compose foundation 1.7 才有的接口；2024.06.00（1.6.8）编不过
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")

    implementation("androidx.navigation:navigation-compose:2.7.7")

    // Room 2.8 起才完整支持 KSP2；2.6.1 的 processor 在 KSP2 下会炸
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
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
}
