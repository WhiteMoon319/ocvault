package com.whitemoon319.ocvault.ui.appearance

import android.graphics.Bitmap
import android.graphics.Canvas as BitmapCanvas
import android.graphics.Matrix
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import com.whitemoon319.ocvault.ui.design.Button
import com.whitemoon319.ocvault.ui.design.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.OutlinedButton
import com.whitemoon319.ocvault.ui.design.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.createBitmap
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min

/**
 * 裁剪页的变换状态。
 *
 * 全部用 `FloatState`：手势是逐帧变化的，每次改都触发整棵子树重组太贵，
 * FloatState 只让读它的那几处失效（缩放 / 平移 / 旋转各一处）。
 *
 * 几何字段（screenW / cropW / displayW……）在 [SideEffect] 里写入，
 * 不驱动重组 —— 它们只在手势约束与最后出图时被读。
 */
@Stable
internal class WallpaperCropState {
    var scale by mutableFloatStateOf(1f)
    var panX by mutableFloatStateOf(0f)
    var panY by mutableFloatStateOf(0f)
    var rotationDegrees by mutableFloatStateOf(0f)
    var initialized by mutableStateOf(false)

    var screenW = 0f
    var screenH = 0f
    var cropW = 0f
    var cropH = 0f
    var cropLeft = 0f
    var cropTop = 0f
    var displayW = 0f
    var displayH = 0f
    var restoredScreenW = 0f
    var restoredScreenH = 0f

    fun resetTransform(initialScale: Float) {
        scale = initialScale
        panX = 0f
        panY = 0f
        rotationDegrees = 0f
    }

    /** 按当前旋转角度重算最小缩放，并把缩放 / 平移夹到「裁剪框无留白」的范围内 */
    fun applyConstraints() {
        val minScale = WallpaperCropMath.minScaleForRotation(
            cropW, cropH, displayW, displayH, rotationDegrees,
        )
        val constrained = WallpaperCropMath.constrainTransform(
            scale = scale,
            panX = panX,
            panY = panY,
            rotationDegrees = rotationDegrees,
            displayWidth = displayW,
            displayHeight = displayH,
            cropWidth = cropW,
            cropHeight = cropH,
            minimumScale = minScale,
        )
        scale = constrained.scale
        panX = constrained.panX
        panY = constrained.panY
    }

    /**
     * 按当前变换切出目标尺寸的位图。
     *
     * 这一串 `post*` 的顺序就是「屏幕上看到的样子」的数学翻译：
     * 先把源图缩放进屏幕（`baseScale` + 居中），再做用户的操作（缩放、
     * 旋转、平移），最后把裁剪框映射到输出位图。顺序错了图就会偏。
     */
    fun getCroppedBitmap(
        source: Bitmap,
        targetWidth: Int,
        targetHeight: Int,
    ): Bitmap? {
        val sw = screenW
        val sh = screenH
        if (sw <= 0f || sh <= 0f || cropW <= 0f || cropH <= 0f) return null

        val bw = source.width.toFloat()
        val bh = source.height.toFloat()
        val baseScale = min(sw / bw, sh / bh)

        val matrix = Matrix().apply {
            postScale(baseScale, baseScale)
            postTranslate((sw - bw * baseScale) / 2f, (sh - bh * baseScale) / 2f)
            postTranslate(-sw / 2f, -sh / 2f)
            postScale(scale, scale)
            postRotate(rotationDegrees)
            postTranslate(sw / 2f, sh / 2f)
            postTranslate(panX, panY)
            /* pan 以裁剪框中心为锚点，这里补上裁剪框中心相对屏幕中心的偏移 */
            postTranslate(cropLeft + cropW / 2f - sw / 2f, cropTop + cropH / 2f - sh / 2f)
            postTranslate(-cropLeft, -cropTop)
            postScale(targetWidth / cropW, targetHeight / cropH)
        }

        val output = createBitmap(targetWidth, targetHeight)
        return try {
            BitmapCanvas(output).drawBitmap(source, matrix, null)
            output
        } catch (error: Throwable) {
            output.recycle()
            throw error
        }
    }

    companion object {
        val Saver = listSaver<WallpaperCropState, Any>(
            save = {
                listOf(it.scale, it.panX, it.panY, it.rotationDegrees, it.screenW, it.screenH)
            },
            restore = {
                WallpaperCropState().apply {
                    scale = it[0] as Float
                    panX = it[1] as Float
                    panY = it[2] as Float
                    rotationDegrees = it[3] as Float
                    restoredScreenW = it[4] as Float
                    restoredScreenH = it[5] as Float
                }
            },
        )
    }
}

/**
 * 全屏裁剪页。以 Dialog 呈现（`usePlatformDefaultWidth = false`），
 * 这样它盖得住底部导航栏与状态栏 —— 裁剪时不该还看得见 Tab。
 *
 * 交互与 Aliothmoon/MAA-Meow 的 `WallpaperCropScreen` 一致：双指可缩放 /
 * 旋转、单指拖动定位；底部另有「还原 / 转九十度 / 缩小 / 放大」四个按钮，
 * 因为总有人（和总有一些场景）不方便用双指。
 */
@Composable
internal fun WallpaperCropDialog(
    sourceBitmap: Bitmap,
    cropState: WallpaperCropState,
    onCancel: () -> Unit,
    onConfirm: suspend (Bitmap) -> Unit,
) {
    var isSaving by remember { mutableStateOf(false) }
    Dialog(
        onDismissRequest = { if (!isSaving) onCancel() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        WallpaperCropContent(
            sourceBitmap = sourceBitmap,
            cropState = cropState,
            isSaving = isSaving,
            onSavingChange = { isSaving = it },
            onCancel = onCancel,
            onConfirm = onConfirm,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WallpaperCropContent(
    sourceBitmap: Bitmap,
    cropState: WallpaperCropState,
    isSaving: Boolean,
    onSavingChange: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onConfirm: suspend (Bitmap) -> Unit,
) {
    val context = LocalContext.current
    val rootView = LocalView.current
    val coroutineScope = rememberCoroutineScope()
    var isTouching by remember { mutableStateOf(false) }
    var topBarHeight by remember { mutableIntStateOf(0) }
    var bottomBarHeight by remember { mutableIntStateOf(0) }
    val failedMsg = tr(R.string.set_backdrop_failed)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val totalW = constraints.maxWidth.toFloat()
        val totalH = constraints.maxHeight.toFloat()
        /* 输出尺寸用屏幕本身，不是裁剪框 —— 存下来的图直接铺满整屏 */
        val targetWidth = rootView.width.takeIf { it > 0 } ?: constraints.maxWidth
        val targetHeight = rootView.height.takeIf { it > 0 } ?: constraints.maxHeight
        val screenRatio = targetWidth.toFloat() / targetHeight

        /*
         * 裁剪框：宽高比 = 屏幕宽高比，这样「选了哪块」就是「屏幕上看到哪块」，
         * 不会出现裁完发现左右又被切掉一截。
         * 尺寸取上下工具栏之间的剩余区域的 70% / 62%，两头都留出空间。
         */
        val availableTop = topBarHeight.toFloat()
        val availableH = (totalH - topBarHeight - bottomBarHeight).coerceAtLeast(1f)
        val maxCropW = totalW * 0.70f
        val maxCropH = availableH * 0.62f
        val cropW: Float
        val cropH: Float
        if (maxCropW / screenRatio <= maxCropH) {
            cropW = maxCropW
            cropH = cropW / screenRatio
        } else {
            cropH = maxCropH
            cropW = cropH * screenRatio
        }
        val cropLeft = (totalW - cropW) / 2f
        val cropTop = availableTop + (availableH - cropH) / 2f
        /* 裁剪框中心不在整屏中心（底栏更高），图与变换都以框中心为锚点 */
        val cropCenterY = cropTop + cropH / 2f
        val cropCenterOffsetY = cropCenterY - totalH / 2f

        val bitmapW = sourceBitmap.width.toFloat()
        val bitmapH = sourceBitmap.height.toFloat()
        val baseScale = min(totalW / bitmapW, totalH / bitmapH)
        val displayW = bitmapW * baseScale
        val displayH = bitmapH * baseScale

        SideEffect {
            cropState.screenW = totalW
            cropState.screenH = totalH
            cropState.cropW = cropW
            cropState.cropH = cropH
            cropState.cropLeft = cropLeft
            cropState.cropTop = cropTop
            cropState.displayW = displayW
            cropState.displayH = displayH
        }

        val initScale = WallpaperCropMath.minScaleForRotation(cropW, cropH, displayW, displayH, 0f)

        LaunchedEffect(sourceBitmap, totalW, totalH, cropW, cropH) {
            if (!cropState.initialized) {
                cropState.resetTransform(initScale)
                cropState.initialized = true
            } else {
                /* 转屏 / 分屏：按新屏宽把平移量等比缩放，否则图会跑到框外 */
                if (cropState.restoredScreenW > 0f && cropState.restoredScreenH > 0f) {
                    cropState.panX *= totalW / cropState.restoredScreenW
                    cropState.panY *= totalH / cropState.restoredScreenH
                    cropState.restoredScreenW = 0f
                    cropState.restoredScreenH = 0f
                }
                cropState.applyConstraints()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isSaving) {
                    if (isSaving) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            isTouching = event.changes.any { it.pressed }
                        }
                    }
                }
                .pointerInput(isSaving) {
                    if (isSaving) return@pointerInput
                    detectTransformGestures { centroid, pan, zoom, rotation ->
                        val anchoredPan = WallpaperCropMath.transformAroundCentroid(
                            panX = cropState.panX,
                            panY = cropState.panY,
                            centroidX = centroid.x,
                            centroidY = centroid.y,
                            centerX = totalW / 2f,
                            centerY = cropCenterY,
                            gesturePanX = pan.x,
                            gesturePanY = pan.y,
                            zoom = zoom,
                            rotationDegrees = rotation,
                        )
                        cropState.panX = anchoredPan.x
                        cropState.panY = anchoredPan.y
                        cropState.rotationDegrees += rotation
                        cropState.scale *= zoom
                        cropState.applyConstraints()
                    }
                }
        ) {
            val imageBitmap = remember(sourceBitmap) { sourceBitmap.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = cropState.scale
                        scaleY = cropState.scale
                        translationX = cropState.panX
                        translationY = cropState.panY + cropCenterOffsetY
                        rotationZ = cropState.rotationDegrees
                    },
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                /*
                 * 框外压暗、框内留亮。手指按住时把暗度调浅一点（0.78 → 0.45），
                 * 否则正在调的那块图反而看不清 —— 这是「摸着调」的界面，
                 * 手感比整洁重要。
                 */
                val maskAlpha = if (isTouching) 0.45f else 0.78f
                drawRect(
                    Color.Black.copy(alpha = maskAlpha),
                    topLeft = Offset.Zero,
                    size = Size(size.width, cropTop),
                )
                drawRect(
                    Color.Black.copy(alpha = maskAlpha),
                    topLeft = Offset(0f, cropTop + cropH),
                    size = Size(size.width, size.height - cropTop - cropH),
                )
                drawRect(
                    Color.Black.copy(alpha = maskAlpha),
                    topLeft = Offset(0f, cropTop),
                    size = Size(cropLeft, cropH),
                )
                drawRect(
                    Color.Black.copy(alpha = maskAlpha),
                    topLeft = Offset(cropLeft + cropW, cropTop),
                    size = Size(size.width - cropLeft - cropW, cropH),
                )
                drawRect(
                    Color.White.copy(alpha = 0.9f),
                    topLeft = Offset(cropLeft, cropTop),
                    size = Size(cropW, cropH),
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }

        /* 顶栏：只有「罢了」。裁剪页不需要标题，它自己就是全部内容 */
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { topBarHeight = it.height }
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                enabled = !isSaving,
                shape = MaterialTheme.shapes.medium,
                onClick = onCancel,
            ) {
                Text(tr(R.string.ed_nevermind), color = Color.White)
            }
        }

        /* 底栏：还原 / 转九十度 / 缩小 / 放大 / 就用这张 */
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { bottomBarHeight = it.height }
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                    )
                )
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = Spacing.xxl, vertical = 28.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.snug),
            ) {
                /* 窄屏（分屏 / 折叠屏 / 大字）下按钮自动换行，不会被裁掉 */
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(
                        10.dp,
                        Alignment.CenterHorizontally,
                    ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.snug),
                ) {
                    OutlinedButton(
                        enabled = !isSaving,
                        shape = MaterialTheme.shapes.medium,
                        onClick = { cropState.resetTransform(initScale) },
                    ) {
                        Text(tr(R.string.set_crop_reset), color = Color.White)
                    }
                    OutlinedButton(
                        enabled = !isSaving,
                        shape = MaterialTheme.shapes.medium,
                        onClick = {
                            cropState.rotationDegrees = (cropState.rotationDegrees + 90f) % 360f
                            cropState.applyConstraints()
                        },
                    ) {
                        Text(tr(R.string.set_crop_rotate), color = Color.White)
                    }
                    OutlinedButton(
                        enabled = !isSaving,
                        shape = MaterialTheme.shapes.medium,
                        onClick = {
                            cropState.scale *= 0.8f
                            cropState.applyConstraints()
                        },
                    ) { Text("−", color = Color.White) }
                    OutlinedButton(
                        enabled = !isSaving,
                        shape = MaterialTheme.shapes.medium,
                        onClick = {
                            cropState.scale *= 1.25f
                            cropState.applyConstraints()
                        },
                    ) { Text("+", color = Color.White) }
                }
                Button(
                    enabled = !isSaving,
                    shape = MaterialTheme.shapes.medium,
                    onClick = {
                        if (isSaving) return@Button
                        coroutineScope.launch {
                            onSavingChange(true)
                            try {
                                /*
                                 * 出图放 Default 线程：1200×2608 的 JPEG 编码在主线程
                                 * 要几百毫秒，会卡住整个裁剪页直到落盘完成。
                                 */
                                val bitmap = withContext(Dispatchers.Default) {
                                    runCatching {
                                        cropState.getCroppedBitmap(
                                            source = sourceBitmap,
                                            targetWidth = targetWidth,
                                            targetHeight = targetHeight,
                                        )
                                    }.getOrNull()
                                }
                                if (bitmap != null) {
                                    onConfirm(bitmap)
                                } else {
                                    Toast.makeText(context, failedMsg, Toast.LENGTH_SHORT).show()
                                }
                            } finally {
                                onSavingChange(false)
                            }
                        }
                    },
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(tr(R.string.set_crop_save))
                    }
                }
            }
        }
    }
}