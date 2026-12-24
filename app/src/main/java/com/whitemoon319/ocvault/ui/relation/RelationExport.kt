package com.whitemoon319.ocvault.ui.relation

/**
 * 把一张 Bitmap 写进相册。
 *
 * Android 10 起走 MediaStore 的 `RELATIVE_PATH` + `IS_PENDING`，**不需要任何权限**。
 * 10 以下没有这两个字段，往 `EXTERNAL_CONTENT_URI` 插需要 WRITE_EXTERNAL_STORAGE ——
 * 没申请就失败。
 *
 * 这是有意的取舍：minSdk 是 26，但为两代老系统多要一个存储权限，等于让所有新系统
 * 用户也看那个授权框。宁可老机器上导出失败并提示，也不把权限塞给所有人。
 */
internal fun savePng(ctx: android.content.Context, bmp: android.graphics.Bitmap): Boolean {
    val tag = "RelExport"
    val resolver = ctx.contentResolver
    val values = android.content.ContentValues().apply {
        put(
            android.provider.MediaStore.Images.Media.DISPLAY_NAME,
            "relation-${System.currentTimeMillis()}.png",
        )
        put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/尺素寸心")
            /* 写完之前标记 pending，避免相册显示不完整的图片 */
            put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val uri = runCatching {
        resolver.insert(
            android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values,
        )
    }.onFailure {
        android.util.Log.e(tag, "savePng insert failed", it)
    }.getOrNull()
    android.util.Log.i(tag, "savePng uri=$uri sdk=${android.os.Build.VERSION.SDK_INT}")
    if (uri == null) {
        android.util.Log.w(tag, "savePng insert returned null")
        return false
    }
    val ok = runCatching {
        val out = resolver.openOutputStream(uri)
        android.util.Log.i(tag, "savePng out=$out")
        check(out != null)
        val compressed = out.use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        android.util.Log.i(tag, "savePng compress=$compressed")
        check(compressed)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            values.clear()
            values.put("is_pending", 0)
            val updated = resolver.update(uri, values, null, null)
            android.util.Log.i(tag, "savePng update=$updated")
            check(updated > 0)
        }
    }.onFailure {
        android.util.Log.e(tag, "savePng write failed", it)
    }.isSuccess
    if (!ok) runCatching { resolver.delete(uri, null, null) }
    android.util.Log.i(tag, "savePng final=$ok")
    return ok
}
