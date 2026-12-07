package com.whitemoon319.ocvault.ui.appearance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 自定义背景图的**数据**部分：选图、裁剪源、存图、模糊 / 压暗参数。
 *
 * 玻璃效果不在这里 —— 它是配色层的事（`ColorScheme.toGlass()`），
 * 见 `ui/theme/Theme.kt`。这一层只管「有没有图、图多糊、压多暗」。
 *
 * ── 为什么图要拷进沙箱 ───────────────────────────────────────
 *
 * 相册返回的是 `content://` 的 URI，那条读权限只活在这次 Intent 里，
 * 进程重启就失效。把 URI 直接存进 SharedPreferences，下次启动会是一张
 * 加载不出来的空图 —— 不崩、不报错，只是背景没了，最难查的那种。
 *
 * 所以选完立刻把字节抄进沙箱。代价是一份磁盘，好处是这张图从此属于这个
 * App，原图删了也不影响；裁剪页在进程被杀后也能从缓存文件恢复。
 *
 * ── 为什么保存裁剪结果而不是原图 ─────────────────────────────
 *
 * 壁纸的宽高比几乎不会是屏幕的宽高比。原样存下来，显示时只能 `Crop`
 * 掉一半内容（用户没法决定丢哪一半），而且 4000×3000 的 JPEG 存进
 * `filesDir` 是几 MB 的浪费。
 *
 * 裁剪页让用户自己决定「留下哪一块、转多少度」，保存时按**屏幕尺寸**
 * 重编码成 JPEG(90) —— 文件小、加载快、显示时不用再猜。
 *
 * ── 为什么解码要采样 ─────────────────────────────────────────
 *
 * 相册里随手一张 4000×3000，按原样读进来是 48MB 的 ARGB_8888，而它只是
 * 铺在 1200px 宽的屏上。`inSampleSize` 按 2 的幂降采样，内存差一个量级 ——
 * 而背景图是最不该占内存的东西。
 */
object Backdrop {
    private const val PREFS = "oc_backdrop"
    private const val KEY_IMAGE = "image_path"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_BLUR = "blur"
    private const val KEY_SCRIM = "scrim"
    private const val KEY_IMAGE_ALPHA = "image_alpha"
    private const val KEY_MONET = "monet"
    private const val DIR = "backdrop"
    private const val FILE = "background.jpg"
    private const val SOURCE_TMP = "backdrop_source"

    /** 压暗上限。再高整张图就看不见了 */
    const val MAX_SCRIM = 0.75f

    /** 裁剪源与结果的最长边上限。再大只是白占内存 */
    private const val MAX_SIDE = 2400

    /** 串行化文件写入：进程被系统杀掉时保存可能还在跑，与下一次保存共写同一文件 */
    private val ioMutex = Mutex()

    private val _image = MutableStateFlow<ImageBitmap?>(null)

    /** 当前背景图；null = 没设过，或设过但文件丢了 / 解码失败 */
    val image: StateFlow<ImageBitmap?> = _image.asStateFlow()

    private val _hasImage = MutableStateFlow(false)

    /** 「设过图」。与 [image] 分开：解码失败时它仍为 true，设置页才不会骗人说没设过 */
    val hasImage: StateFlow<Boolean> = _hasImage.asStateFlow()

    private val _enabled = MutableStateFlow(true)

    /**
     * 背景总开关（同 MAA-Meow 的 `customBackgroundEnabled`）。
     *
     * 关掉时**保留图片文件**只是不绘制 —— 与「移除背景图」不同：后者连文件一起删。
     */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _blur = MutableStateFlow(0f)

    /** 0f..1f，乘 [MAX_BLUR_DP] 得到实际半径 */
    val blur: StateFlow<Float> = _blur.asStateFlow()

    private val _scrim = MutableStateFlow(0.35f)

    /** 0f..1f，压在图上的一层主题底色不透明度，保证文字对比度 */
    val scrim: StateFlow<Float> = _scrim.asStateFlow()

    private val _imageAlpha = MutableStateFlow(1f)

    /** 背景图自身的透明度 0f..1f。压暗是压主题底色，这个才是压图本身 */
    val imageAlpha: StateFlow<Float> = _imageAlpha.asStateFlow()

    private val _monet = MutableStateFlow(false)

    /** 用背景图做莫奈取色（把整个配色推成图的色相）。默认关：本项目有一套自己的暖色 */
    val monet: StateFlow<Boolean> = _monet.asStateFlow()

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 启动时读偏好。图片本身异步加载，别在这一步解 BMP */
    fun attach(ctx: Context) {
        val p = prefs(ctx)
        _hasImage.value = p.getString(KEY_IMAGE, null)?.let { File(it).isFile } == true
        _enabled.value = p.getBoolean(KEY_ENABLED, true)
        _blur.value = p.getFloat(KEY_BLUR, 0f).coerceIn(0f, 1f)
        _scrim.value = p.getFloat(KEY_SCRIM, 0.35f).coerceIn(0f, MAX_SCRIM)
        _imageAlpha.value = p.getFloat(KEY_IMAGE_ALPHA, 1f).coerceIn(0f, 1f)
        _monet.value = p.getBoolean(KEY_MONET, false)
    }

    /**
     * 把相册选中的图片拷进缓存目录，返回路径；失败返回 null。
     *
     * 走缓存而不是直接进 `filesDir`：这张只是**待裁剪的源**，用户可能取消。
     * 真正生效的是裁剪结果（[saveCropped]）。
     */
    suspend fun prepareSource(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(ctx.cacheDir, SOURCE_TMP)
            val copied = ctx.contentResolver.openInputStream(uri)?.use { input ->
                src.outputStream().use { out -> input.copyTo(out) }
                true
            } ?: false
            if (copied) src.absolutePath else null
        }.getOrNull()
    }

    /**
     * 解码裁剪源：按 EXIF 方向摆正，并按 2 的幂降采样。
     *
     * EXIF 那一步不能省 —— 手机竖拍的照片像素上是横的，方向记在文件头里。
     * 不读它，用户会看到一张躺倒的图，而且「转 90°」按钮怎么按都不对
     * （旋转是相对显示方向算的）。
     */
    suspend fun decodeSource(path: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sample = 1
            while (bounds.outWidth / sample > MAX_SIDE || bounds.outHeight / sample > MAX_SIDE) {
                sample *= 2
            }
            val decoded = BitmapFactory.decodeFile(
                path,
                BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: return@runCatching null
            orientByExif(path, decoded)
        }.getOrNull()
    }

    fun clearSourceCache(ctx: Context) {
        File(ctx.cacheDir, SOURCE_TMP).delete()
    }

    /**
     * 保存裁剪结果：压缩成 JPEG(90)，先写临时文件再**同目录原子重命名**。
     *
     * 直接往目标文件写，写到一半进程被杀 = 留下一张半截 JPEG：加载出来是
     * 灰的，而且下次启动才会发现。临时文件 + rename 保证「要么旧图、要么
     * 新图」，没有中间态。
     */
    suspend fun saveCropped(ctx: Context, bitmap: Bitmap): Boolean =
        withContext(NonCancellable + Dispatchers.IO) {
            ioMutex.withLock {
                runCatching {
                    val dir = File(ctx.filesDir, DIR).apply { mkdirs() }
                    val dst = File(dir, FILE)
                    val tmp = File(dir, "$FILE.tmp")
                    try {
                        tmp.outputStream().use { out ->
                            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out))
                        }
                        check(tmp.renameTo(dst)) { "重命名背景文件失败" }
                    } finally {
                        tmp.delete()
                    }
                    prefs(ctx).edit().putString(KEY_IMAGE, dst.absolutePath)
                        .putBoolean(KEY_ENABLED, true).apply()
                    _enabled.value = true
                    _hasImage.value = true
                    _image.value = decodeScaled(dst)
                    _image.value != null
                }.getOrDefault(false)
            }
        }

    fun clearImage(ctx: Context) {
        File(ctx.filesDir, "$DIR/$FILE").delete()
        prefs(ctx).edit().remove(KEY_IMAGE).apply()
        _hasImage.value = false
        _image.value = null
    }

    fun setEnabled(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_ENABLED, on).apply()
        _enabled.value = on
    }

    fun setBlur(ctx: Context, v: Float) {
        val clamped = v.coerceIn(0f, 1f)
        prefs(ctx).edit().putFloat(KEY_BLUR, clamped).apply()
        _blur.value = clamped
    }

    fun setScrim(ctx: Context, v: Float) {
        val clamped = v.coerceIn(0f, MAX_SCRIM)
        prefs(ctx).edit().putFloat(KEY_SCRIM, clamped).apply()
        _scrim.value = clamped
    }

    fun setImageAlpha(ctx: Context, v: Float) {
        val clamped = v.coerceIn(0f, 1f)
        prefs(ctx).edit().putFloat(KEY_IMAGE_ALPHA, clamped).apply()
        _imageAlpha.value = clamped
    }

    fun setMonet(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_MONET, on).apply()
        _monet.value = on
    }

    /** 启动时把图读回内存。IO 线程，别卡首帧 */
    suspend fun loadImage(ctx: Context) = withContext(Dispatchers.IO) {
        val path = prefs(ctx).getString(KEY_IMAGE, null)
        val f = path?.let { File(it) }
        if (f == null || !f.isFile) {
            /* 文件被清掉（清数据、换设备）就当没设过，不留一个指向空文件的假状态 */
            if (path != null) prefs(ctx).edit().remove(KEY_IMAGE).apply()
            _hasImage.value = false
            _image.value = null
            return@withContext
        }
        _hasImage.value = true
        _image.value = decodeScaled(f)
    }

    private fun decodeScaled(f: File): ImageBitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > MAX_SIDE && sample < 64) sample *= 2
        BitmapFactory.decodeFile(
            f.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )?.asImageBitmap()
    }.getOrNull()

    /**
     * 按 EXIF 的 Orientation 把位图摆正。
     *
     * 用平台自带的 `android.media.ExifInterface`（API 24+ 可构造于文件路径），
     * 不引 androidx.exifinterface —— 只读一个字段，不值得多一条依赖。
     */
    private fun orientByExif(path: String, src: Bitmap): Bitmap = runCatching {
        val orientation = ExifInterface(path)
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                m.setRotate(180f)
                m.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                m.setRotate(90f)
                m.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> m.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                m.setRotate(-90f)
                m.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> m.setRotate(-90f)
            else -> return@runCatching src
        }
        Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true).also {
            if (it !== src) src.recycle()
        }
    }.getOrDefault(src)
}
