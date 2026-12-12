package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import kotlinx.coroutines.launch
import com.whitemoon319.ocvault.ui.design.Button
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.padding
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.ai.OpenAiClient
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.SectionHeader
import com.whitemoon319.ocvault.ui.components.SettingRow
import com.whitemoon319.ocvault.ui.components.SettingsGroup
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing

/**
 * AI 服务设置。
 *
 * ── 为什么单独一页 ────────────────────────────────────────────
 *
 * 四项里有两项是长文本输入（地址、key），塞进设置首页会把分组撑得很高，
 * 而这两样一次填完就不再动，属于典型的二级页内容。
 *
 * ── 为什么 key 不回显 ─────────────────────────────────────────
 *
 * 存进去的 key 读出来只为发请求，不进任何 UI 状态。这里只告诉用户
 * 「已保存」，输入框留空表示「不修改」—— 让明文在屏幕上多出现一次，
 * 就多一次被截屏、被肩窥的机会，而用户自己也不需要再看一遍。
 */
@Composable
fun AiSettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val st by AiConfig.state.collectAsStateWithLifecycle()

    /*
     * 输入框的本地状态。
     *
     * 不直接把 TextField 绑到 st.baseUrl：那样每敲一个字符都会走一次
     * SharedPreferences + StateFlow 更新，输入框的值再被状态回写，
     * 光标位置会跳。本地编辑、每次变更同步写盘，两边都稳。
     */
    var baseInput by remember { mutableStateOf(st.baseUrl) }
    var modelInput by remember { mutableStateOf(st.model) }
    var keyInput by remember { mutableStateOf("") }

    /*
     * 测试连接的状态。
     *
     * 存的是**原始结果**（模型回了什么 / 错在哪），不是拼好的字符串 ——
     * tr() 是 @Composable，在 scope.launch 里调不了。文案留到渲染时再取，
     * 顺带也让语言切换时这句提示跟着变。
     */
    var testing by remember { mutableStateOf(false) }
    var testReply by remember { mutableStateOf<String?>(null) }
    var testError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(st.baseUrl) { baseInput = st.baseUrl }
    LaunchedEffect(st.model) { modelInput = st.model }

    SettingsPageScaffold(
        title = tr(R.string.set_ai_service),
        onBack = onBack,
    ) {
        item {
            Column {
                SettingsGroup {
                    SettingRow(
                        title = tr(R.string.set_ai_use_own_key),
                        description = if (st.useOwnKey) {
                            tr(R.string.set_ai_use_own_key_on_desc)
                        } else {
                            tr(R.string.set_ai_use_own_key_off_desc)
                        },
                        toggled = st.useOwnKey,
                        onClick = { AiConfig.setUseOwnKey(ctx, !st.useOwnKey) },
                    )
                }

                SectionHeader(tr(R.string.set_ai_endpoint))
                /*
                 * 三个字段用 Column + padding 而不是 ListItemDivider。
                 *
                 * 分隔线是为「一行一条设置」设计的；这里三项都是 miuix 的
                 * 填充式输入框，自带背景色，中间夹一条细线会把它们切成
                 * 三段互不相干的东西，反而更乱。照 WebDAV 那三栏的做法，
                 * 用 snug(10dp) 的间距分开，视觉上是一组。
                 */
                SettingsGroup {
                    Column(
                        Modifier.padding(
                            horizontal = Spacing.lg,
                            vertical = Spacing.snug,
                        ),
                    ) {
                        TextField(
                            value = baseInput,
                            onValueChange = {
                                baseInput = it
                                AiConfig.setBaseUrl(ctx, it)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = tr(R.string.set_ai_base_url),
                            placeholder = AiConfig.DEFAULT_BASE,
                            singleLine = true,
                        )
                        TextField(
                            value = modelInput,
                            onValueChange = {
                                modelInput = it
                                AiConfig.setModel(ctx, it)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = Spacing.snug),
                            label = tr(R.string.set_ai_model),
                            placeholder = AiConfig.DEFAULT_MODEL,
                            singleLine = true,
                        )
                        TextField(
                            value = keyInput,
                            onValueChange = {
                                keyInput = it
                                AiConfig.setApiKey(ctx, it)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = Spacing.snug),
                            label = tr(R.string.set_ai_api_key),
                            placeholder = if (st.hasApiKey) {
                                tr(R.string.set_ai_api_key_saved)
                            } else {
                                "sk-..."
                            },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                        )
                    }
                }

                /*
                 * 测试连接。
                 *
                 * 没有这个按钮，用户填完之后唯一的反馈渠道是「去点一次出题，
                 * 等二十秒，看有没有反应」—— 而失败原因（key 错 / 地址错 /
                 * 模型没权限）在出题的报错里是混在一起的，很难定位。
                 * 这里用最小的请求单独验证，失败信息也更准确。
                 */
                Button(
                    onClick = {
                        testing = true
                        testReply = null
                        testError = null
                        scope.launch {
                            runCatching { OpenAiClient.ping(ctx) }
                                .onSuccess { testReply = it.ifBlank { "ok" } }
                                .onFailure { testError = it.message.orEmpty() }
                            testing = false
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.md),
                    enabled = !testing && st.hasApiKey && st.useOwnKey,
                ) {
                    Text(
                        if (testing) {
                            tr(R.string.set_ai_testing)
                        } else {
                            tr(R.string.set_ai_test)
                        },
                    )
                }

                /* 成功给原样回复，让用户确信对面真的是个模型；失败给具体原因 */
                testReply?.let { reply ->
                    Text(
                        text = tr(R.string.set_ai_test_ok, reply),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = Spacing.sm),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                testError?.let { err ->
                    Text(
                        text = err.ifBlank { tr(R.string.set_ai_test_failed) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = Spacing.sm),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                /* 说明：这条路的边界在哪，用户需要知道 */
                Text(
                    text = tr(R.string.set_ai_byok_note),
                    modifier = Modifier
                        .fillMaxWidth()
                        /*
                         * 左右取列表留白（与上面的卡片对齐），
                         * 上边距要明显大于按钮本身的内边距 —— 否则这句
                         * 会像按钮的附属标签，读起来是「试其通否」的注解，
                         * 而它其实讲的是整页的规则。
                         */
                        .padding(horizontal = Spacing.listHorizontal)
                        .padding(top = Spacing.lg, bottom = Spacing.xxl),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}