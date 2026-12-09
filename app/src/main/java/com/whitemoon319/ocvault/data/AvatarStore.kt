package com.whitemoon319.ocvault.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * 头像文件存取。
 *
 * 不引 Coil：这里只需要「读一张本地 256×256 的方图」，引一个图片库等于
 * 背上网络、变换、生命周期一大堆用不上的东西，还多一个版本要和 AGP9/KSP2
 * 对齐。自己做一个 LruCache 就够。
 *
 * 存的是 JPEG，尺寸固定在 256×256 —— 头像在界面上最大也就 96dp，
 * 1080p 下 256px 绰绰有余，而原图动辄 4000×3000，直接存会吃掉几十 MB
 * 还得每次解码。
 */
object AvatarStore {

    private const val DIR = "avatars"
    private const val SIDE = 256
    private const val CACHE_SIZE = 48

    private val cache = object : android.util.LruCache<String, ImageBitmap>(CACHE_SIZE) {}

    private fun dir(ctx: Context): File = File(ctx.filesDir, DIR).apply { if (!exists()) mkdirs() }

    fun fileOf(ctx: Context, name: String): File = File(dir(ctx), name)

    /**
     * 从相册选择的结果落盘。返回文件名，失败返回 null。
     *
     * 中心裁正方形再缩放：头像框是圆的，直接拉伸会把人脸压扁。
     */
    fun save(ctx: Context, ocId: String, uri: Uri): String? = runCatching {
        val full = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)
        } ?: return null

        val side = minOf(full.width, full.height)
        val square = Bitmap.createBitmap(full, (full.width - side) / 2, (full.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, SIDE, SIDE, true)

        val name = "$ocId.jpg"
        FileOutputStream(fileOf(ctx, name)).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
        }

        full.recycle()
        if (square !== full) square.recycle()
        if (scaled !== square) scaled.recycle()

        cache.remove(name)
        name
    }.getOrNull()

    fun load(ctx: Context, name: String): ImageBitmap? {
        if (name.isBlank()) return null
        val key = keyOf(name)
        cache.get(key)?.let { return it }
        if (isInline(name)) {
            return decodeInline(name)?.also { cache.put(key, it) }
        }
        return runCatching {
            val f = fileOf(ctx, name)
            if (!f.exists()) return null
            val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: return null
            bmp.asImageBitmap().also { cache.put(key, it) }
        }.getOrNull()
    }

    /*
     * ── 内嵌头像 ────────────────────────────────────────────────
     *
     * 头像原来是「本地文件 + payload 只存文件名」，于是换设备、重装、导出备份
     * 之后头像全空：B 设备拿到文件名，本地根本没有那个文件，而界面上只会
     * 静静地退回「首字」—— 看起来就是「我的头像怎么没了」。
     *
     * 现在新选的头像压成 256px JPEG 再 base64，直接存进 `Oc.avatar`。
     * 字段类型没变（还是 String），所以老数据不用迁移：靠内容判断——
     * JPEG 的 base64 一定以 `/9j/` 开头，而旧值是 `oc_xxx.jpg` 这种文件名。
     */

    /** 这个值是新格式（base64）还是旧格式（文件名） */
    private fun isInline(name: String): Boolean = name.startsWith("/9j/")

    /** 缓存键：base64 有十几 KB，不能拿它本身当 key（一个 key 比一张图还大） */
    private fun keyOf(name: String): String =
        if (isInline(name)) "${name.length}:${name.hashCode()}" else name

    private fun decodeInline(b64: String): ImageBitmap? = runCatching {
        val bytes = android.util.Base64.decode(b64, android.util.Base64.NO_WRAP)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()

    /**
     * 相册 URI → 内嵌 base64（256px JPEG，质量 80，约 15KB）。
     *
     * 全程 IO 线程：原图动辄 4000×3000，解码 + 裁切 + 压缩在主线程上是 ANR。
     */
    suspend fun encodeInline(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val full = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it)
            } ?: return@runCatching null
            val side = minOf(full.width, full.height)
            val square = Bitmap.createBitmap(full, (full.width - side) / 2, (full.height - side) / 2, side, side)
            val scaled = Bitmap.createScaledBitmap(square, SIDE, SIDE, true)
            val out = java.io.ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
            full.recycle()
            if (square !== full) square.recycle()
            if (scaled !== square) scaled.recycle()
            android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
        }.getOrNull()
    }

    /**
     * 只查内存缓存，不碰磁盘。
     *
     * 给 Compose 的 produceState 做初始值：这一句在主线程上跑，所以必须
     * O(1) 且绝不做 IO。命中就直接显示图，没命中先显示「首字」，等
     * [loadAsync] 回来再替换。
     */
    fun peek(name: String): ImageBitmap? =
        if (name.isBlank()) null else cache.get(keyOf(name))

    /**
     * 异步读盘解码。
     *
     * 列表滚动时 LazyColumn 会不断把旧 item 的槽位换成新 item，
     * `remember(oc.avatar)` 每次都重新执行 —— 如果里面是同步的
     * `BitmapFactory.decodeFile`，那就是在主线程上一边滑一边解 JPEG，
     * 中低端机上必然掉帧。挪到 IO 线程后，滑动手感只取决于合成，不取决于磁盘。
     */
    suspend fun loadAsync(ctx: Context, name: String): ImageBitmap? =
        withContext(Dispatchers.IO) { load(ctx, name) }

    fun delete(ctx: Context, name: String) {
        if (name.isBlank()) return
        cache.remove(name)
        runCatching { fileOf(ctx, name).delete() }
    }
}

/** 取名字的第一个字做回退头像。中文取一个字，英文取首字母大写 */
fun initialOf(name: String): String {
    val t = name.trim()
    if (t.isEmpty()) return "?"
    val first = t.first()
    return if (first.isLetter()) first.uppercase() else first.toString()
}