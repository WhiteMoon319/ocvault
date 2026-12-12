package com.whitemoon319.ocvault.ui.profile
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import com.whitemoon319.ocvault.ui.design.OcAssistChip
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import com.whitemoon319.ocvault.ui.design.Icon
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.stampText

@Composable
internal fun OcMomentSelector(
    moments: List<com.whitemoon319.ocvault.data.model.TimelineEvent>,
    eras: List<com.whitemoon319.ocvault.data.model.Era>,
    atStamp: Stamp?,
    selectMoment: (Stamp?) -> Unit,
    onAdd: () -> Unit,
    onClear: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OcFilterChip(
                selected = atStamp == null,
                onClick = { selectMoment(null) },
                label = { Text(tr(R.string.tl_at_base)) },
            )
            moments.forEach { ev ->
                OcFilterChip(
                    selected = atStamp == ev.stamp,
                    onClick = {
                        selectMoment(if (atStamp == ev.stamp) null else ev.stamp)
                    },
                    label = {
                        val shown = if (ev.title.isBlank()) {
                            stampText(eras, ev.stamp)
                        } else {
                            ev.title
                        }
                        Text(shown)
                    },
                )
            }
            OcAssistChip(
                onClick = { onAdd() },
                label = { Text(tr(R.string.tl_add_moment)) },
                leadingIcon = {
                    Icon(
                        Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
            )
        }
        if (atStamp != null) {
            Spacer(Modifier.height(Spacing.xs))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    tr(R.string.tl_at_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                /*
                 * 删除入口必须显眼。
                 *
                 * 「新增时间点」是个带加号的按钮，一眼看得见；而建错了
                 * 想删的时候原来无处可点 —— 只能让它一直挂在时间轴上。
                 * 加和删要一样容易找。
                 */
                OcTextButtonEx(tr(R.string.tl_clear_moment), onClick = { onClear() }, contentColor = MaterialTheme.colorScheme.error)
            }
        }
    }
}
