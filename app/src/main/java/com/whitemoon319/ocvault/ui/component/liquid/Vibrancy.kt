/*
 * 移植自 SukiSU-Nova（Apache License 2.0）
 *   https://github.com/SukiSU-Nova/SukiSU-Nova
 *   原路径：manager/app/src/main/java/com/sukisu/nova/ui/component/Vibrancy.kt
 *
 * 上游该文件自身注明源自 compose-miuix-ui 的 IosLiquidGlassNavigationBar 示例。
 * 保留原实现；仅修改包名以适应本项目，逻辑未作改动。
 */

// Adapted from Kyant0/AndroidLiquidGlass — https://github.com/Kyant0/AndroidLiquidGlass (Apache 2.0).
// Mirrored from compose-miuix-ui example.

package com.whitemoon319.ocvault.ui.component.liquid

import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.colorControls

fun BackdropEffectScope.vibrancy() {
    colorControls(
        brightness = 0f,
        contrast = 1f,
        saturation = 1.5f,
    )
}
