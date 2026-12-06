plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "1.9.24" apply false
    // Room 用 KSP，不用 kapt —— kapt 在 AGP 8 + Kotlin 1.9 上更慢，且会和 Compose 抢增量编译
    id("com.google.devtools.ksp") version "1.9.24-1.0.20" apply false
}