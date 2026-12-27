package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.runtime.Composable
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Era
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.ui.text.tr

/**
 * 时间点的显示文本。月日为 0 时不显示那一段。
 *
 * 标 @Composable 是必须的：它内部调 `tr()`（本身是 @Composable，要读文风开关和
 * Locale）。少了这个标注就是「Composable calls are not allowed」的经典报错。
 */
@Composable
internal fun stampText(eras: List<Era>, stamp: Stamp): String {
    val era = TimelineMath.eraOf(eras, stamp.eraId) ?: return stamp.year.toString()
    return when {
        stamp.day > 0 -> tr(R.string.tl_d_ymd, era.name, stamp.year, stamp.month, stamp.day)
        stamp.month > 0 -> tr(R.string.tl_d_ym, era.name, stamp.year, stamp.month)
        else -> tr(R.string.tl_d_y, era.name, stamp.year)
    }
}
