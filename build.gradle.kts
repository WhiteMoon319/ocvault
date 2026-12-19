plugins {
    // AGP 9.1.1 要求 Gradle 至少为 9.3.1，项目固定使用 9.4.0 以避开 9.3.1 的 Kotlin DSL 构建脚本兼容问题，
    // build-tools 用本机已有的 36.0.0，不额外装 SDK 组件。
    id("com.android.application") version "9.1.1" apply false

    // AGP 9 起 Kotlin 编译是内置的（built-in Kotlin），不再需要 org.jetbrains.kotlin.android。
    // Kotlin 编译器插件（compose / serialization）仍要显式声明，版本会顺带把 KGP 对齐到 2.4.21。
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false

    // Room 走 KSP。KSP2 与 AGP 9 的 built-in Kotlin 配套。
    id("com.google.devtools.ksp") version "2.3.15" apply false
}
