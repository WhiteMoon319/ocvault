package com.whitemoon319.ocvault.ui.appearance

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * 裁剪页的几何结果：缩放、平移（相对裁剪框中心，单位 px）。
 */
internal data class WallpaperCropTransform(
    val scale: Float,
    val panX: Float,
    val panY: Float,
)

/**
 * 壁纸裁剪的纯数学部分 —— 从 Aliothmoon/MAA-Meow 的
 * `presentation/view/settings/WallpaperCropMath.kt` 移植，逻辑未改。
 *
 * 抽成纯函数是为了能单独验：这三个函数共同保证「旋转到任何角度，图都
 * 盖满裁剪框，不留白边」。任何一步算错，用户就会看到裁剪框角上有一块
 * 底色 —— 而那种错在小屏上不明显、在平板上很明显。
 */
internal object WallpaperCropMath {
    private const val MIN_SCALE_FLOOR = 0.1f
    private const val MAX_SCALE = 5f

    /**
     * 手势绕「手指中心」变换之后，图应该平移到哪里。
     *
     * 只按手指中心缩放（`scale *= zoom`）会让图朝着裁剪框中心跑，两指捏合时
     * 手感像在拽弹簧。这里把「以中心为原点 → 旋转缩放 → 再放回手指处」算成
     * 一个平移量，捏合点下的那块像素才不会跑。
     */
    fun transformAroundCentroid(
        panX: Float,
        panY: Float,
        centroidX: Float,
        centroidY: Float,
        centerX: Float,
        centerY: Float,
        gesturePanX: Float,
        gesturePanY: Float,
        zoom: Float,
        rotationDegrees: Float,
    ): Offset {
        val relativeX = centroidX - centerX - panX
        val relativeY = centroidY - centerY - panY
        val radians = Math.toRadians(rotationDegrees.toDouble())
        val cosine = cos(radians).toFloat()
        val sine = sin(radians).toFloat()
        val transformedX = zoom * (relativeX * cosine - relativeY * sine)
        val transformedY = zoom * (relativeX * sine + relativeY * cosine)
        return Offset(
            centroidX - centerX + gesturePanX - transformedX,
            centroidY - centerY + gesturePanY - transformedY,
        )
    }

    /**
     * 当前旋转角度下，图至少要放大到多少倍才能盖满裁剪框。
     *
     * 旋转之后图片的外接矩形是一个更大的框（宽 = w·|cos|+h·|sin|），所以
     * 每转一个角度，最小缩放都要重算一次 —— 否则转 45° 时四个角会露出底色。
     */
    fun minScaleForRotation(
        cropWidth: Float,
        cropHeight: Float,
        displayWidth: Float,
        displayHeight: Float,
        rotationDegrees: Float,
    ): Float {
        if (cropWidth <= 0f || cropHeight <= 0f || displayWidth <= 0f || displayHeight <= 0f) {
            return MIN_SCALE_FLOOR
        }
        val radians = Math.toRadians(rotationDegrees.toDouble())
        val cosine = abs(cos(radians)).toFloat()
        val sine = abs(sin(radians)).toFloat()
        val requiredHalfWidth = cropWidth * cosine / 2f + cropHeight * sine / 2f
        val requiredHalfHeight = cropWidth * sine / 2f + cropHeight * cosine / 2f
        return max(
            requiredHalfWidth / (displayWidth / 2f),
            requiredHalfHeight / (displayHeight / 2f),
        ).coerceAtLeast(MIN_SCALE_FLOOR)
    }

    /**
     * 把缩放 / 平移夹进「图仍盖满裁剪框」的范围。
     *
     * 平移的边界要在**旋转后**的坐标系里算（localX/localY），算完再转回屏幕
     * 坐标系 —— 直接按屏幕轴夹，转过 45° 之后框角就会露白。
     */
    fun constrainTransform(
        scale: Float,
        panX: Float,
        panY: Float,
        rotationDegrees: Float,
        displayWidth: Float,
        displayHeight: Float,
        cropWidth: Float,
        cropHeight: Float,
        minimumScale: Float,
    ): WallpaperCropTransform {
        val constrainedScale = scale.coerceIn(minimumScale, max(MAX_SCALE, minimumScale))
        if (displayWidth <= 0f || displayHeight <= 0f || cropWidth <= 0f || cropHeight <= 0f) {
            return WallpaperCropTransform(constrainedScale, panX, panY)
        }

        val radians = Math.toRadians(rotationDegrees.toDouble())
        val cosine = cos(radians).toFloat()
        val sine = sin(radians).toFloat()
        val requiredHalfWidth = (cropWidth * abs(cosine) + cropHeight * abs(sine)) / 2f
        val requiredHalfHeight = (cropWidth * abs(sine) + cropHeight * abs(cosine)) / 2f
        val maxLocalX = (displayWidth * constrainedScale / 2f - requiredHalfWidth).coerceAtLeast(0f)
        val maxLocalY =
            (displayHeight * constrainedScale / 2f - requiredHalfHeight).coerceAtLeast(0f)

        val localX = panX * cosine + panY * sine
        val localY = -panX * sine + panY * cosine
        val constrainedX = localX.coerceIn(-maxLocalX, maxLocalX)
        val constrainedY = localY.coerceIn(-maxLocalY, maxLocalY)
        return WallpaperCropTransform(
            scale = constrainedScale,
            panX = constrainedX * cosine - constrainedY * sine,
            panY = constrainedX * sine + constrainedY * cosine,
        )
    }
}