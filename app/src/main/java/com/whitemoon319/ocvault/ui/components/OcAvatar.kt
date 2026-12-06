package com.whitemoon319.ocvault.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.data.AvatarStore
import com.whitemoon319.ocvault.data.initialOf
import com.whitemoon319.ocvault.data.model.Oc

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
    // key 用 avatar 文件名：换了图片文件名会变，会自动重新解码
    val bmp = remember(oc.avatar) { AvatarStore.load(ctx, oc.avatar) }
    val accent = Color(oc.colorArgb.toInt())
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
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = oc.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                text = initialOf(oc.name),
                color = Color.White,
                fontSize = textSize,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}