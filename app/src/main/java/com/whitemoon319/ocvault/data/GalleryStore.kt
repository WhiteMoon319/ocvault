package com.whitemoon319.ocvault.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * 图集编解码。
 *
 * ── 为什么图直接进 payload（base64），而不是像头像那样另存文件 ──────
 *
 * 头像是「本地文件 + payload 只存文件名」，那是历史遗留；代价是**换设备头像全空**：
 * B 设备拉到文件名，本地没有那个文件。图集不重复这个错误 —— base64 跟着记录
 * 一起同步，换设备、换签名、导出备份都还在。
 *
 * ── 代价与上限 ──────────────────────────────────────────────────
 *
 * base64 比原始字节大 4/3。服务端单次请求体上限 2MB（push 8MB），所以：
 * 单张压到 ≤ [MAX_BYTES]（120KB，base64 后约 160KB），最多 [MAX_COUNT] 张
 * → 最坏约 960KB，仍在 2MB 以内，留得下其余字段。
 *
 * ── 为什么用「降质循环」而不是固定质量 ──────────────────────────
 *
 * 同样 720px，一张干净的插画 60KB 就够，一张满是渐变的厚涂可能 300KB。
 * 固定质量要么浪费额度，要么撑爆上限。从 85 往下试，到 40 还超标就放弃 ——
 * 与其把一个 500KB 的图塞进去让整条推送被服务端 413 打回，不如告诉用户这张不行。
 */
object GalleryStore {
    /** 一条记录最多几张 */
    const val MAX_COUNT = 6

    /** 单张压缩后的字节上限 */
    const val MAX_BYTES = 120 * 1024

    /** 最长边像素上限 */
    private const val MAX_SIDE = 720

    /**
     * 相册 URI → base64（JPEG）。失败返回 null。
     *
     * 全程在 IO 线程：解码一张 4000×3000 的原图 + 缩放 + 压缩，主线程上足够卡出 ANR。
     */
    suspend fun encode(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            /* 先只量尺寸，不解码像素 —— 直接解原图很容易 OOM */
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            } ?: return@runCatching null
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sample = 1
            while (bounds.outWidth / sample > MAX_SIDE * 2 ||
                bounds.outHeight / sample > MAX_SIDE * 2
            ) {
                sample *= 2
            }

            val decoded = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@runCatching null

            val scaled = scaleTo(decoded, MAX_SIDE)
            if (scaled !== decoded) decoded.recycle()

            var quality = 85
            var bytes: ByteArray
            while (true) {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                bytes = out.toByteArray()
                if (bytes.size <= MAX_BYTES || quality <= 40) break
                quality -= 10
            }
            scaled.recycle()

            if (bytes.size > MAX_BYTES) return@runCatching null
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        }.getOrNull()
    }

    /**
     * base64 → Bitmap。
     *
     * 失败返回 null 而不是抛：数据可能是旧版本写的、也可能被同步截断过，
     * 一张图坏了不该让整个档案页崩掉。
     */
    fun decode(b64: String): Bitmap? = runCatching {
        val bytes = Base64.decode(b64, Base64.NO_WRAP)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()

    private fun scaleTo(src: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxSide) return src
        val ratio = maxSide.toFloat() / longest
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }
}