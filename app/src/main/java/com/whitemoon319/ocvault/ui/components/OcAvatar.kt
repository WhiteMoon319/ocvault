package com.whitemoon319.ocvault.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.data.AvatarStore
import com.whitemoon319.ocvault.data.initialOf
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.normalizedAccent

/**
 * 角色头像。
 *
 * 有条目图就显示图，没有就退回「首字 + 主题色」的圆 —— 保证列表和
 * 关系图里每个角色都有一个能一眼分辨的标识，而不是一排灰点。
 */
@Composable
fun OcAvatar(
    oc: Oc,
    size: Dp = 44.dp,
    ring: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    /*
     * 先查内存缓存（O(1)、无 IO），没命中就先显示「首字」，再异步解码。
     *
     * 之前在 remember 里直接调 AvatarStore.load —— 那是同步的
     * BitmapFactory.decodeFile，跑在组合线程上。列表一滚，每张新进来的
     * 卡片都要在主线程解一次 JPEG。
     */
    val bmp by key(oc.avatar) {
        produceState(initialValue = AvatarStore.peek(oc.avatar)) {
            if (value == null && oc.avatar.isNotBlank()) value = AvatarStore.loadAsync(ctx, oc.avatar)
        }
    }
    val accent = Color(oc.colorArgb.normalizedAccent().toInt())
    val textSize = with(LocalDensity.current) { (size * 0.40f).toSp() }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(accent)
            .then(
                if (ring) Modifier.border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                else Modifier
            ),
        contentAlignment = Alignment.Center,
    ) {
        // bmp 是 by 委托属性，K2 不给它做 smart cast：先取一次局部快照
        val bitmap = bmp
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = oc.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                text = initialOf(oc.name),
                color = if (accent.luminance() > 0.179f) Color.Black else Color.White,
                fontSize = textSize,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}