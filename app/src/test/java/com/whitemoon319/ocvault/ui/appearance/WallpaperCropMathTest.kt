package com.whitemoon319.ocvault.ui.appearance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 裁剪数学的单元测试。
 *
 * ── 为什么从这里开始写测试 ──────────────────────────────
 *
 * 这是本项目的第一批单元测试。选它打头，不是因为最重要，而是因为**能跑起来**：
 * 纯函数、不碰 Android、不需要设备、不需要装 APK。
 *
 * 此前这个项目的全部验证都靠两条路：助理这边静态检查 + 用户在 Windows 上手动编译
 * 再装机点点看。两条都慢，而且「慢」会让人跳过验证 —— 于是 bug 一路带到真机上才
 * 被发现（预测性返回那次、玻璃关掉背景消失那次，都是这样）。
 *
 * 单元测试补的是第三条路：`./gradlew :app:testDebugUnitTest`，几十秒内出结果。
 *
 * ── 这几条断言对应的是用户能看见的错 ─────────────────────
 *
 * 1. 转 45° 时裁剪框四角露出底色 —— 最小缩放算小了
 * 2. 转 90° 后画面偏了 —— 宽高约束没有互换
 * 3. 拖到边界还能继续拖 —— 平移没夹住
 */
class WallpaperCropMathTest {

    /* 典型手机 1080×2400。裁剪框按屏幕比例缩小；显示区取正方形，便于验证对称性 */
    private val cropW = 540f
    private val cropH = 1200f
    private val displayW = 1000f
    private val displayH = 1000f

    private fun minScale(rotation: Float) =
        WallpaperCropMath.minScaleForRotation(cropW, cropH, displayW, displayH, rotation)

    @Test
    fun `旋转四十五度所需的最小缩放大于不旋转`() {
        val at0 = minScale(0f)
        val at45 = minScale(45f)
        assertTrue(
            "45° 的外接矩形更大，缩放必须更狠：0°=$at0 45°=$at45",
            at45 > at0,
        )
    }

    @Test
    fun `显示区是正方形时零度与九十度的约束相同`() {
        assertEquals(minScale(0f), minScale(90f), 1e-3f)
    }

    @Test
    fun `旋转九十度后宽高约束互换`() {
        /*
         * 裁剪框是竖的（540×1200），显示区是方的。转 90° 之后，裁剪框在图片的
         * 局部坐标系里变成横的，约束应该由「宽」转移到「高」。若没互换，转 90°
         * 会刚好差一倍，露边非常明显。
         */
        val horizontal = WallpaperCropMath.minScaleForRotation(
            cropWidth = cropH, cropHeight = cropW,      // 宽高互换的裁剪框
            displayWidth = displayW, displayHeight = displayH,
            rotationDegrees = 0f,
        )
        assertEquals(horizontal, minScale(90f), 1e-3f)
    }

    @Test
    fun `拖出边界会被夹回`() {
        val scale = minScale(0f)
        val t = WallpaperCropMath.constrainTransform(
            scale = scale,
            panX = 99999f,
            panY = -99999f,
            rotationDegrees = 0f,
            displayWidth = displayW,
            displayHeight = displayH,
            cropWidth = cropW,
            cropHeight = cropH,
            minimumScale = scale,
        )
        val maxX = displayW * t.scale / 2f - cropW / 2f
        val maxY = displayH * t.scale / 2f - cropH / 2f
        assertTrue("panX=${t.panX} 超出 ±$maxX", abs(t.panX) <= maxX + 1e-3f)
        assertTrue("panY=${t.panY} 超出 ±$maxY", abs(t.panY) <= maxY + 1e-3f)
    }

    @Test
    fun `缩放会被夹到允许范围内`() {
        val minScale = minScale(0f)
        val tooSmall = WallpaperCropMath.constrainTransform(
            scale = 0.0001f, panX = 0f, panY = 0f, rotationDegrees = 0f,
            displayWidth = displayW, displayHeight = displayH,
            cropWidth = cropW, cropHeight = cropH, minimumScale = minScale,
        )
        assertEquals(minScale, tooSmall.scale, 1e-4f)

        val tooBig = WallpaperCropMath.constrainTransform(
            scale = 99f, panX = 0f, panY = 0f, rotationDegrees = 0f,
            displayWidth = displayW, displayHeight = displayH,
            cropWidth = cropW, cropHeight = cropH, minimumScale = minScale,
        )
        assertTrue("上限应被限制住，实际 ${tooBig.scale}", tooBig.scale <= 5f + 1e-4f)
    }

    @Test
    fun `旋转四十五度并归中后仍然盖满裁剪框`() {
        /*
         * 这条是「不露底」的综合判据：旋转后图片的外接矩形必须同时覆盖裁剪框的
         * 宽和高。只测 minScale 的数值大小不够 —— 那只能说明「变大了」，
         * 不能说明「够大」。
         */
        val degrees = 45f
        val scale = minScale(degrees)
        val t = WallpaperCropMath.constrainTransform(
            scale = scale,
            panX = 0f,
            panY = 0f,
            rotationDegrees = degrees,
            displayWidth = displayW,
            displayHeight = displayH,
            cropWidth = cropW,
            cropHeight = cropH,
            minimumScale = scale,
        )
        val radians = Math.toRadians(degrees.toDouble())
        val c = abs(cos(radians)).toFloat()
        val s = abs(sin(radians)).toFloat()
        val w = displayW * t.scale
        val h = displayH * t.scale
        val boundingW = c * w + s * h
        val boundingH = s * w + c * h
        assertTrue("外接宽 $boundingW < 裁剪宽 $cropW", boundingW >= cropW - 1e-2f)
        assertTrue("外接高 $boundingH < 裁剪高 $cropH", boundingH >= cropH - 1e-2f)
    }
}