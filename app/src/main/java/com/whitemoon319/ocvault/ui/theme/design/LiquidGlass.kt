package com.whitemoon319.ocvault.ui.theme.design

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.unit.LayoutDirection
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.colorControls
import top.yukonga.miuix.kmp.blur.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect

/**
 * 液态玻璃的两个效果单元。
 *
 * ── 来源 ────────────────────────────────────────────────────
 *
 * 效果链的形状（vibrancy → blur → lens）来自 SukiSU-Nova 的
 * `ui/component/liquid/`，那一套本身改编自
 * Kyant0/AndroidLiquidGlass（Apache License 2.0）。
 * 这里的 shader 原文照搬，只去掉了本项目用不到的色散分支。
 *
 * ── 这三个东西各自在做什么 ─────────────────────────────────
 *
 *   vibrancy  把背后内容的饱和度抬到 1.5。没有它，模糊之后是一片灰浆，
 *             玻璃看起来像磨砂塑料。抬饱和度是「玻璃」和「毛玻璃」的分界。
 *
 *   blur      真模糊。像素级，4dp 半径 —— 再大就看不出背后是什么了。
 *
 *   lens      折射。让圆角边缘附近的采样坐标沿法线偏移，模拟玻璃透镜。
 *             这是「液态」的来源：纯模糊只会平铺，边缘不会扭曲，
 *             看上去就是一块半透明板。
 */
object LiquidGlass {

    /**
     * 这台机器能不能用玻璃。
     *
     * ── 为什么卡在 33，而不是 RenderEffect 的 31 ────────────
     *
     * 真模糊只要 31（RenderEffect），但折射（lens）用的是
     * `android.graphics.RuntimeShader`，那是 **API 33** 才有的类。
     *
     * 31/32 上其实可以「有模糊、没折射」，看起来也不错。但那意味着要在
     * 33 以下执行 miuix 的绘制路径 —— 而它声明 minSdk 33，任何一处
     * 静态引用 RuntimeShader 的地方在低版本都会变成 NoClassDefFoundError。
     * 用一个能跑但不保证的外壳，换 31/32 用户的一点点观感提升，不划算。
     *
     * 所以门槛统一设在 33：低于它的设备连库函数都不调用，直接走
     * 「半透明 + 描边」的退路。
     */
    fun isSupported(): Boolean =
        android.os.Build.VERSION.SDK_INT >= 33 && isRuntimeShaderSupported()

    /** 饱和度。1.5 是 SukiSU 调的，也是「玻璃」与「磨砂」的分界 */
    const val VIBRANCY_SATURATION = 1.5f
}

/**
 * 提亮背后内容的色彩。
 *
 * brightness / contrast 保持中性，只动饱和度 —— 提高对比度会让背后的
 * 文字边缘在玻璃里泛出硬边，看起来像故障。
 */
fun BackdropEffectScope.vibrancy(saturation: Float = LiquidGlass.VIBRANCY_SATURATION) {
    colorControls(
        brightness = 0f,
        contrast = 1f,
        saturation = saturation,
    )
}

/**
 * 圆角矩形的边缘折射。
 *
 * [refractionHeight] 控制「多宽的边缘带参与折射」，
 * [refractionAmount] 控制「偏移多少像素」。两者都是 24dp 时，
 * 边缘会出现一条被压扁的亮带，就是玻璃容器侧面那圈厚度感。
 *
 * 只支持 [CornerBasedShape]（圆角矩形）；圆形 / 任意 Path 直接跳过，
 * 因为 shader 里用 SDF 算的是圆角矩形，形状对不上会画出一圈错位的边。
 */
fun BackdropEffectScope.lens(
    refractionHeight: Float,
    refractionAmount: Float,
    depthEffect: Boolean = false,
) {
    if (!isRuntimeShaderSupported()) return
    if (refractionHeight <= 0f || refractionAmount <= 0f) return

    /* 折射要往形状外面采样，采集区必须比形状大出 refractionAmount */
    if (padding < refractionAmount) padding = refractionAmount

    val radii = roundedRectCornerRadii() ?: return

    /* shader 是在降采样后的坐标里跑的，所有尺寸都要先除掉采样比 */
    val sf = downscaleFactor.coerceAtLeast(1).toFloat()
    val scaledSizeW = size.width / sf
    val scaledSizeH = size.height / sf
    val scaledPadding = padding / sf
    val scaledRefractionHeight = refractionHeight / sf
    val scaledRefractionAmount = refractionAmount / sf
    val scaledRadii = FloatArray(radii.size) { radii[it] / sf }

    runtimeShaderEffect(
        key = "LiquidGlassLens",
        shaderString = ROUNDED_RECT_REFRACTION_SHADER,
        uniformShaderName = "content",
    ) {
        setFloatUniform("size", scaledSizeW, scaledSizeH)
        setFloatUniform("offset", -scaledPadding, -scaledPadding)
        setFloatUniform("cornerRadii", scaledRadii)
        setFloatUniform("refractionHeight", scaledRefractionHeight)
        setFloatUniform("refractionAmount", -scaledRefractionAmount)
        setFloatUniform("depthEffect", if (depthEffect) 1f else 0f)
    }
}

/**
 * 从 Shape 里取出四个角的半径（px，顺序：左上、右上、右下、左下）。
 *
 * Shape 给的是 `Dp`，但要按实际尺寸钳到 `minDimension / 2` ——
 * 胶囊形状的 radius 常常写成 1000.dp，不钳的话 SDF 会算出负数，
 * 整块玻璃直接不显示。
 */
private fun BackdropEffectScope.roundedRectCornerRadii(): FloatArray? {
    val cornerShape = shape as? CornerBasedShape ?: return null
    val sizePx = size
    val maxRadius = sizePx.minDimension / 2f
    val isLtr = layoutDirection == LayoutDirection.Ltr
    val topLeft = if (isLtr) cornerShape.topStart.toPx(sizePx, this) else cornerShape.topEnd.toPx(sizePx, this)
    val topRight = if (isLtr) cornerShape.topEnd.toPx(sizePx, this) else cornerShape.topStart.toPx(sizePx, this)
    val bottomRight = if (isLtr) cornerShape.bottomEnd.toPx(sizePx, this) else cornerShape.bottomStart.toPx(sizePx, this)
    val bottomLeft = if (isLtr) cornerShape.bottomStart.toPx(sizePx, this) else cornerShape.bottomEnd.toPx(sizePx, this)
    return floatArrayOf(
        topLeft.coerceAtMost(maxRadius),
        topRight.coerceAtMost(maxRadius),
        bottomRight.coerceAtMost(maxRadius),
        bottomLeft.coerceAtMost(maxRadius),
    )
}

/* 圆角矩形的有向距离场 + 梯度。lens 的两个 shader 都用这一段 */
private const val ROUNDED_RECT_SDF = """
float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}
float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}
float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}
"""

/*
 * 折射本体。
 *
 * 逻辑分三步，每一步都决定了观感：
 *
 *   1. 算当前像素到圆角矩形边缘的距离 sd；
 *   2. 离边缘超过 refractionHeight 的像素原样采样（内部是平的，不该扭曲）；
 *   3. 边缘带内按 circleMap 做一个从 1 到 0 的曲线，沿梯度方向把采样点
 *      往外推 refractionAmount —— 越靠近边缘推得越多，形成「透镜厚边」。
 */
private const val ROUNDED_RECT_REFRACTION_SHADER = """
uniform shader content;
uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
$ROUNDED_RECT_SDF
float circleMap(float x) {
    return 1.0 - sqrt(1.0 - x * x);
}
half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);
    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));

    float2 refractedCoord = coord + d * grad;
    return content.eval(refractedCoord);
}
"""