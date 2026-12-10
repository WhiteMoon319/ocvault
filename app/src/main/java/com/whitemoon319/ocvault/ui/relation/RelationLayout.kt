package com.whitemoon319.ocvault.ui.relation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Save
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import com.whitemoon319.ocvault.ui.design.OcAssistChip
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import androidx.compose.material3.ExtendedFloatingActionButton
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.whitemoon319.ocvault.ui.design.Surface
import com.whitemoon319.ocvault.ui.design.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.ui.timeline.StampDialog
import com.whitemoon319.ocvault.ui.timeline.stampText
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.OcAvatar
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.text.tr

/*
 * 画的算法：力导向 + 碰撞分离（forceLayout），以及把 Bitmap 写进相册（savePng）。
 *
 * 这两个都是纯函数，不碰 Compose 状态 —— 和界面拆开之后，
 * 布局参数（斥力、迭代次数）改起来不用在 1300 行的文件里找。
 */

/* ---------------------------- 布局算法 ---------------------------- */

/**
 * 力导向 + 碰撞分离。
 *
 * 上一版只有斥力和引力，人一多就叠在一起 —— 因为公式允许两个点重合。
 * 这一版每轮迭代末尾强制把距离小于 minGap 的点推开，保证每个头像都看得见。
 *
 * 迭代 160 次：再加次数肉眼看不出来，但角色多时会在主线程上卡一下。
 */
internal fun forceLayout(
    ids: List<String>,
    edges: List<Pair<String, String>>,
    width: Float,
    height: Float,
    minGap: Float,
    /**
     * 已经摆好的节点。给了位置的**一步都不动**，只当障碍物。
     *
     * 这是「用户摆好的构图不该被算法改掉」的实现。以前每次增删节点都整图重算，
     * 摆了两小时的关系图在新建一个角色后散架 —— 算法永远比人手更"合理"，
     * 但用户要的是他摆的那张。
     */
    pinned: Map<String, Offset> = emptyMap(),
    /**
     * 同组引力：
     *
     * 同一世界条目下的角色互相吸引，自然聚成一簇。
     *
     * 系数只有关系边的一半 —— 同属一个阵营不等于彼此有私交，拉得太紧会让
     * 布局看起来像「他们有关系」，那是误导。这里只要「靠近」，不要「贴着」。
     */
    affinity: List<Pair<String, String>> = emptyList(),
    iterations: Int = 160,
): Map<String, Offset> {
    if (ids.isEmpty() || width <= 0f || height <= 0f) return emptyMap()
    val cx = width / 2f
    val cy = height / 2f
    val rnd = Random(0x5EED)
    val pad = minGap / 2f
    val pos = HashMap<String, Offset>(ids.size)
    ids.forEachIndexed { i, id ->
        /* 有固定位置就用它（也要夹进画布，否则窄屏上恢复出来的图会跑到屏幕外） */
        pos[id] = pinned[id]?.let { p ->
            Offset(p.x.coerceIn(pad, width - pad), p.y.coerceIn(pad, height - pad))
        } ?: run {
            val angle = (2.0 * Math.PI * i / ids.size).toFloat()
            val r = minOf(width, height) * 0.33f
            Offset(
                (cx + r * cos(angle) + rnd.nextFloat() * 10f - 5f).coerceIn(pad, width - pad),
                (cy + r * sin(angle) + rnd.nextFloat() * 10f - 5f).coerceIn(pad, height - pad),
            )
        }
    }

    val k = minOf(width, height) * 0.42f

    /*
     * 迭代次数按节点数缩水。
     *
     * 每一轮是两个 O(n²) 的双重循环，所以总代价是 O(n² · iterations)。
     * 20 个点是 3 万次距离计算（几毫秒），200 个点是 320 万次 —— 而这个
     * 函数跑在 remember 里，也就是主线程，卡起来是直接的掉帧。
     *
     * 60 轮和 160 轮的差别肉眼几乎看不出来（力导向收敛很快），但对 200 个点
     * 就是 2.6 倍的差距。宁可布局略欠一点，也不要在开关系图时白屏半秒。
     */
    val effective = when {
        ids.size <= 40 -> iterations
        ids.size <= 80 -> iterations * 3 / 5
        else -> iterations * 2 / 5
    }

    repeat(effective) { iter ->
        val temp = (1f - iter.toFloat() / iterations) * (minOf(width, height) * 0.05f) + 0.4f
        val disp = HashMap<String, Offset>(ids.size)
        ids.forEach { disp[it] = Offset.Zero }

        // 斥力
        for (i in ids.indices) {
            for (j in i + 1 until ids.size) {
                val a = ids[i]
                val b = ids[j]
                val pa = pos.getValue(a)
                val pb = pos.getValue(b)
                var d = pa - pb
                var dist = sqrt(d.x * d.x + d.y * d.y)
                if (dist < 0.01f) {
                    d = Offset(rnd.nextFloat() - 0.5f, rnd.nextFloat() - 0.5f)
                    dist = 1f
                }
                val f = (k * k) / dist
                val ux = d.x / dist
                val uy = d.y / dist
                disp[a] = disp.getValue(a) + Offset(ux * f, uy * f)
                disp[b] = disp.getValue(b) - Offset(ux * f, uy * f)
            }
        }

        // 引力（沿边）
        edges.forEach { (a, b) ->
            val pa = pos[a] ?: return@forEach
            val pb = pos[b] ?: return@forEach
            val d = pa - pb
            val dist = sqrt(d.x * d.x + d.y * d.y).coerceAtLeast(0.01f)
            val f = (dist * dist) / k * 0.055f
            val ux = d.x / dist
            val uy = d.y / dist
            disp[a] = (disp[a] ?: Offset.Zero) - Offset(ux * f, uy * f)
            disp[b] = (disp[b] ?: Offset.Zero) + Offset(ux * f, uy * f)
        }

        /* 同组引力：比关系边弱，只求靠近不求贴合 */
        affinity.forEach { (a, b) ->
            val pa = pos[a] ?: return@forEach
            val pb = pos[b] ?: return@forEach
            val d = pa - pb
            val dist = sqrt(d.x * d.x + d.y * d.y).coerceAtLeast(0.01f)
            val f = (dist * dist) / k * 0.022f
            val ux = d.x / dist
            val uy = d.y / dist
            disp[a] = (disp[a] ?: Offset.Zero) - Offset(ux * f, uy * f)
            disp[b] = (disp[b] ?: Offset.Zero) + Offset(ux * f, uy * f)
        }

        // 向心 + 落位
        ids.forEach { id ->
            /*
             * 固定节点跳过落位。
             *
             * 它仍然参与上面的斥力和引力（对别的点来说是障碍物），但自己不移动。
             * 少了这一句，钉住的点会在第一次迭代就被推走半格 ——「不动」就成了
             * 「几乎不动」，用户一眼能看出图在偷偷抖。
             */
            if (pinned.containsKey(id)) return@forEach
            val p = pos.getValue(id)
            val d = disp.getValue(id)
            val toCenter = Offset(cx - p.x, cy - p.y) * 0.012f
            var step = d * 0.016f + toCenter
            val len = sqrt(step.x * step.x + step.y * step.y)
            if (len > temp) step = step * (temp / len)
            pos[id] = Offset(
                (p.x + step.x).coerceIn(pad, width - pad),
                (p.y + step.y).coerceIn(pad, height - pad),
            )
        }

        // 碰撞分离：这一步才是「人多也不重叠」的关键
        for (i in ids.indices) {
            for (j in i + 1 until ids.size) {
                val a = ids[i]
                val b = ids[j]
                val pa = pos.getValue(a)
                val pb = pos.getValue(b)
                val d = pa - pb
                val dist = sqrt(d.x * d.x + d.y * d.y)
                if (dist > 0.01f && dist < minGap) {
                    val fixedA = pinned.containsKey(a)
                    val fixedB = pinned.containsKey(b)
                    /*
                     * 两边都被固定：不推。
                     *
                     * 这是用户自己把两个节点摆重叠了 —— 可能是故意的（表示同一个人的
                     * 两面），也可能只是懒得挪。算法没有资格替他改。
                     */
                    if (fixedA && fixedB) continue
                    val push = minGap - dist
                    val ux = d.x / dist
                    val uy = d.y / dist
                    /* 一方钉死时，整段位移全给另一方，否则各让一半 */
                    if (!fixedA) {
                        val give = if (fixedB) push else push / 2f
                        pos[a] = Offset(
                            (pa.x + ux * give).coerceIn(pad, width - pad),
                            (pa.y + uy * give).coerceIn(pad, height - pad),
                        )
                    }
                    if (!fixedB) {
                        val give = if (fixedA) push else push / 2f
                        pos[b] = Offset(
                            (pb.x - ux * give).coerceIn(pad, width - pad),
                            (pb.y - uy * give).coerceIn(pad, height - pad),
                        )
                    }
                }
            }
        }
    }
    return pos
}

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
    val resolver = ctx.contentResolver
    val values = android.content.ContentValues().apply {
        put(
            android.provider.MediaStore.Images.Media.DISPLAY_NAME,
            "relation-${System.currentTimeMillis()}.png",
        )
        put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/尺素寸心")
            /* 写完之前标记 pending，避免相册里出现一张半截图 */
            put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val uri = resolver.insert(
        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        values,
    ) ?: return false
    val wrote = resolver.openOutputStream(uri)?.use {
        bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
    } ?: false
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        values.clear()
        values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    }
    return wrote
}
