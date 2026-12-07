package com.whitemoon319.ocvault.ui.appearance

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 自定义背景图的**数据**部分：选图、存图、模糊 / 压暗参数。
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
 * 所以选完立刻把字节抄进 `filesDir/backdrop/`。代价是一份磁盘，好处是
 * 这张图从此属于这个 App，原图删了也不影响。
 *
 * ── 为什么解码要采样 ─────────────────────────────────────────
 *
 * 相册里随手一张 4000×3000，按原样读进来是 48MB 的 ARGB_8888，而它只是
 * 铺在 1200px 宽的屏上。`inSampleSize` 按 2 的幂降采样到 2000px 以内，
 * 内存差一个量级 —— 而背景图是最不该占内存的东西。
 */
object Backdrop {
    private const val PREFS = "oc_backdrop"
    private const val KEY_IMAGE = "image_path"
    private const val KEY_GLASS = "glass"
    private const val KEY_BLUR = "blur"
    private const val KEY_SCRIM = "scrim"
    private const val FILE = "backdrop/background.jpg"

    /** 模糊滑块 100% 对应的最大半径，与 MAA-Meow 的 `MaxBackgroundBlur` 一致 */
    const val MAX_BLUR_DP = 24f
    /** 压暗上限。再高整张图就看不见了 */
    const val MAX_SCRIM = 0.75f

    private val _image = MutableStateFlow<ImageBitmap?>(null)

    /** 当前背景图；null = 没设过，或设过但文件丢了 / 解码失败 */
    val image: StateFlow<ImageBitmap?> = _image.asStateFlow()

    private val _hasImage = MutableStateFlow(false)

    /** 「设过图」。与 [image] 分开：解码失败时它仍为 true，设置页才不会骗人说没设过 */
    val hasImage: StateFlow<Boolean> = _hasImage.asStateFlow()

    private val _glass = MutableStateFlow(true)

    /** 玻璃卡片（半透明配色）开关 */
    val glass: StateFlow<Boolean> = _glass.asStateFlow()

    private val _blur = MutableStateFlow(0f)

    /** 0f..1f，乘 [MAX_BLUR_DP] 得到实际半径 */
    val blur: StateFlow<Float> = _blur.asStateFlow()

    private val _scrim = MutableStateFlow(0.35f)

    /** 0f..1f，压在图上的一层主题底色不透明度，保证文字对比度 */
    val scrim: StateFlow<Float> = _scrim.asStateFlow()

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 启动时读偏好。图片本身异步加载，别在这一步解 BMP */
    fun attach(ctx: Context) {
        val p = prefs(ctx)
        _hasImage.value = p.getString(KEY_IMAGE, null)?.let { File(it).isFile } == true
        _glass.value = p.getBoolean(KEY_GLASS, true)
        _blur.value = p.getFloat(KEY_BLUR, 0f).coerceIn(0f, 1f)
        _scrim.value = p.getFloat(KEY_SCRIM, 0.35f).coerceIn(0f, MAX_SCRIM)
    }

    /** 把相册选中的图抄进沙箱并解码。返回是否成功（设置页据此决定要不要提示） */
    suspend fun setImage(ctx: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            File(ctx.filesDir, "backdrop").mkdirs()
            val dst = File(ctx.filesDir, FILE)
            val opened = ctx.contentResolver.openInputStream(uri)?.use { input ->
                dst.outputStream().use { out -> input.copyTo(out) }
                true
            } ?: false
            if (!opened) return@runCatching false
            prefs(ctx).edit().putString(KEY_IMAGE, dst.absolutePath).apply()
            _hasImage.value = true
            _image.value = decode(dst)
            _image.value != null
        }.getOrDefault(false)
    }

    fun clearImage(ctx: Context) {
        File(ctx.filesDir, FILE).delete()
        prefs(ctx).edit().remove(KEY_IMAGE).apply()
        _hasImage.value = false
        _image.value = null
    }

    fun setGlass(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_GLASS, on).apply()
        _glass.value = on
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
        _image.value = decode(f)
    }

    private fun decode(f: File): ImageBitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 2000) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(f.absolutePath, opts)?.asImageBitmap()
    }.getOrNull()
}