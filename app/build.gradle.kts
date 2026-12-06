plugins {
    id("com.android.application")
    // built-in Kotlin 之下，编译器插件照旧单独应用；不再有 org.jetbrains.kotlin.android
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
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
        versionCode = 1
        versionName = "0.1.0"
        vectorDrawables { useSupportLibrary = true }
    }

    buildTypes {
        /*
         * release 复用 debug 签名。
         *
         * 目的只有一个：让 `./gradlew assembleRelease` 出来的包能直接
         * 覆盖安装到同一台手机上，用来对照「卡」到底是代码问题还是
         * debug 构建问题。证书一致 → 可以直接覆盖，不用卸载。
         *
         * 正式发布前必须换成自己的 keystore，这一行不能留。
         */
        release {
            signingConfig = signingConfigs.getByName("debug")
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

    debugImplementation("androidx.compose.ui:ui-tooling")
}
