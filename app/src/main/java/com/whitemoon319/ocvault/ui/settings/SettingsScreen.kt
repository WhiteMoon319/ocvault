package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.BuildConfig
import com.whitemoon319.ocvault.data.net.OcApi
import com.whitemoon319.ocvault.notify.Reminder
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.RadioButton
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.CircularProgressIndicator
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Slider
import com.whitemoon319.ocvault.ui.design.Switch
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.appearance.Backdrop
import com.whitemoon319.ocvault.data.sync.SyncBackendStore
import com.whitemoon319.ocvault.data.sync.SyncBackendType
import kotlinx.coroutines.launch
import com.whitemoon319.ocvault.ui.text.StylePref
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.data.auth.CredentialIssue
import com.whitemoon319.ocvault.data.auth.CredentialStep
import com.whitemoon319.ocvault.data.auth.Session
import com.whitemoon319.ocvault.data.net.MeResponse
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.InfoRow
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.SectionHeader
import com.whitemoon319.ocvault.ui.components.SettingRow
import com.whitemoon319.ocvault.ui.components.SettingsGroup
import com.whitemoon319.ocvault.ui.theme.Spacing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.whitemoon319.ocvault.ui.design.OcDropdownMenu
import com.whitemoon319.ocvault.ui.design.OcDropdownMenuItem
import com.whitemoon319.ocvault.ui.theme.design.Appearance
import com.whitemoon319.ocvault.ui.theme.design.Design
import com.whitemoon319.ocvault.ui.theme.design.DesignLanguage
import com.whitemoon319.ocvault.ui.theme.design.LiquidGlass
import com.whitemoon319.ocvault.ui.theme.design.ColorMode
import com.whitemoon319.ocvault.ui.theme.design.ColorSpec
import com.whitemoon319.ocvault.ui.theme.design.KeyColorOptions
import com.whitemoon319.ocvault.ui.theme.design.PaletteStyle

/**
 * 设置 —— 全局的，不属于任何企划。
 *
 * ── 为什么从企划页搬出来 ────────────────────────────────────────
 *
 * 上一版把「设置 / 统计 / 关于」塞在企划列表下面，是把 App 级的东西挂到了
 * 业务实体上。企划是内容（可以有很多个、可以删），设置只有一个 —— 两者
 * 平铺在一屏里，层级是反的。
 *
 * 现在：齿轮在企划页右上角，设置是独立的全屏页，不进底栏（低频动作不该
 * 占一个常驻位置），也不吃底部 inset（全屏页不显示底栏）。
 *
 * ── 排版 ──────────────────────────────────────────────────────
 *
 * 一屏 = 若干「分区」，每个分区 = 小字灰标题 + 一张卡片。
 * 卡片里是若干行，行之间 0.5dp 缩进分隔线。参考 Aliothmoon/MAA-Meow。
 */
@Composable
fun SettingsScreen(
    vm: VaultViewModel,
    onBack: () -> Unit,
    onOpenWallpaper: () -> Unit,
    onOpenColor: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenSyncBackend: () -> Unit,
    onOpenAi: () -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    /*
     * 设计语言（UI 风格）。
     *
     * 它决定的是整个外壳 —— 底栏、按钮、圆角、玻璃材质全都跟着换，
     * 比背景图更外层，所以放在「外观」组的第一项。
     *
     * 之前它藏在「背景图」这个二级页里：想换 UI 风格得先猜它在那儿。
     */
    val design by Design.language.collectAsStateWithLifecycle()
    /* 自带 key 的开关状态，用来在入口行上显示当前走哪条路 */
    val ai by com.whitemoon319.ocvault.data.ai.AiConfig.state.collectAsStateWithLifecycle()
    var designPickerOpen by remember { mutableStateOf(false) }

    /*
     * 通知权限请求。
     *
     * Android 13+ 发通知要运行时权限。没授予就打开开关，结果是「开关是开的
     * 但一条通知都收不到」—— 用户会以为功能坏了，而且不会想到是权限问题。
     *
     * 所以：申请 ─ 用户拒绝 ─ 把开关退回 false。宁可让他知道「没开成」，
     * 也不要留一个假的开着状态。
     */
    val notifPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.setDailyReminder(granted)
        Reminder.applySettings(
            ctx, granted,
            vm.settings.value.reminderHour, vm.settings.value.reminderMinute,
        )
    }
    val allOcs by vm.allOcs.collectAsStateWithLifecycle()
    val allWorlds by vm.allWorlds.collectAsStateWithLifecycle()
    val allRelations by vm.allRelations.collectAsStateWithLifecycle()
    val answers by vm.answers.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val dirty by vm.dirtyCount.collectAsStateWithLifecycle()
    val syncBusy by vm.sync.syncBusy.collectAsStateWithLifecycle()

    /*
     * 外观设置。照搬 SukiSU 的四件套：深浅 / 种子色 / 调色风格 / 色彩规范。
     * 四项一起决定那 52 个 token，改任意一项整盘配色立刻重算。
     */
    val appearance by Appearance.state.collectAsStateWithLifecycle()
    /* 当前展开的是哪个外观菜单；null = 都收起。四个菜单共用一个状态，天然互斥 */
    var themeMenu by remember { mutableStateOf<String?>(null) }

    /* 文采开关：雅言 / 白话。和语言（locale）正交，见 ui/text/Words.kt */
    val literary by StylePref.literary.collectAsStateWithLifecycle()

    /* 外观偏好都在二级页（settings/backdrop）；这里只需要知道「设过没有」 */
    val hasBackdrop by Backdrop.hasImage.collectAsStateWithLifecycle()
    val syncNote by vm.sync.syncNote.collectAsStateWithLifecycle()

    /*
     * ── 整档导出 ──────────────────────────────────────────────────
     *
     * 写文件走 SAF（CreateDocument）：系统把用户选的位置以 URI 授权给我们，
     * 不需要任何存储权限，也不限定在 Download 目录 —— 存 SD 卡、存网盘客户端
     * 的目录都行。
     *
     * 结果不用对话框，就在那一行的说明文字里换一句：导出是低风险动作，
     * 弹窗反而打断。但要**说出来**——写失败却不吭声，用户会以为备份好了。
     */
    val unreadable by vm.unreadable.collectAsStateWithLifecycle()
    val upgrade = rememberUpgradeDialog(vm)
    val exportScope = rememberCoroutineScope()
    var exportNote by remember { mutableStateOf<Int?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        exportScope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    requireNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { vm.exportAll(it) }
                }.isSuccess
            }
            exportNote = if (ok) R.string.set_export_ok else R.string.set_export_fail
        }
    }
    val conflicts by vm.openConflicts.collectAsStateWithLifecycle()
    val syncState by vm.sync.syncState.collectAsStateWithLifecycle()
    /* 当前同步后端。改完回到这一页要立刻显示新名字，所以订阅 StateFlow */
    val backendCfg by SyncBackendStore.config.collectAsStateWithLifecycle()

    /* ── 账号（M2）── */
    val session by vm.session.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val authError by vm.authError.collectAsStateWithLifecycle()
    val authBusy by vm.authBusy.collectAsStateWithLifecycle()
    val issue by vm.credentialIssue.collectAsStateWithLifecycle()
    var showLogin by remember { mutableStateOf(false) }
    var showConflicts by remember { mutableStateOf(false) }

    // 进设置页时拉一次云端资料（余额、用量）。没登录就什么都不做。
    LaunchedEffect(session?.token) {
        if (session != null) vm.refreshMe()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr(R.string.label_back))
                    }
                },
                title = tr(R.string.label_settings),
                color = MaterialTheme.colorScheme.background,
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(
                start = Spacing.lg,
                end = Spacing.lg,
                top = Spacing.xs,
                bottom = 48.dp,
            ),
            // 分区之间 20dp；标题到卡片之间的 8dp 由 SectionHeader 自己带
            verticalArrangement = Arrangement.spacedBy(Spacing.sectionGap),
        ) {
            item {
                Column {
                    SectionHeader(tr(R.string.label_account))
                    /*
                     * WebDAV 模式下同步不需要登录，但 AI 命题仍然要 ——
                     * 不解释一句的话，用户会以为「换了后端还要再登一次」，
                     * 或者反过来以为「登录了同步就会走服务端」。
                     */
                    if (backendCfg.type == SyncBackendType.WebDav) {
                        SettingsGroup {
                            SettingRow(title = tr(R.string.dav_account_note))
                        }
                    }
                    val problem = issue
                    if (problem != null) {
                        CredentialRecovery(problem, authBusy, authError) { confirmed ->
                            vm.retryCredentials(problem, confirmed) { showLogin = true }
                        }
                    } else AccountSection(
                        session = session,
                        me = me,
                        error = authError.takeUnless { showLogin },
                        onLoginClick = {
                            vm.clearAuthError()
                            showLogin = true
                        },
                        onLogout = { vm.logout() },
                    )
                }
            }

            item {
                Column {
                    SectionHeader(tr(R.string.set_features))
                    SettingsGroup {
                        /*
                         * 这一行原来是「开关」，但是死的：`enabled = false` 硬编码，
                         * onClick 永远不会执行；而 `settings.aiEnabled` 也没有任何
                         * 业务代码读取 —— 拨了等于没拨，纯装饰。
                         *
                         * AI 开不开由**服务端**的 ai_enabled 决定，客户端改不了
                         * （关了之后 AI 路由返回 403 ai_disabled）。所以这里改成
                         * 只读状态行，至少说的是真话。
                         */
                        InfoRow(
                            label = tr(R.string.set_ai),
                            value = when {
                                session == null -> tr(R.string.set_ai_need_login)
                                me == null -> tr(R.string.set_ai_unknown)
                                me?.aiEnabled == true -> tr(R.string.set_ai_on)
                                else -> tr(R.string.set_ai_off)
                            },
                            valueColor = if (session != null && me?.aiEnabled == true) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        ListItemDivider()
                        /*
                         * 入口行。上一行说的是「内置服务开没开」（服务端决定，
                         * 客户端改不了），这一行才是用户能改的东西。
                         */
                        SettingRow(
                            title = tr(R.string.set_ai_service),
                            description = if (ai.useOwnKey && ai.hasApiKey) {
                                tr(R.string.set_ai_own_key_on)
                            } else {
                                tr(R.string.set_ai_own_key_off)
                            },
                            onClick = onOpenAi,
                        )
                        ListItemDivider()
                        SettingRow(
                            title = tr(R.string.set_reminder),
                            description = tr(R.string.set_reminder_desc, settings.reminderHour),
                            toggled = settings.dailyReminder,
                            onClick = {
                                val turnOn = !settings.dailyReminder
                                val needPerm = turnOn &&
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        ctx,
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    ) != PackageManager.PERMISSION_GRANTED
                                if (needPerm) {
                                    notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    vm.setDailyReminder(turnOn)
                                    Reminder.applySettings(ctx, turnOn, settings.reminderHour, settings.reminderMinute)
                                }
                            },
                            trailing = {
                                Switch(
                                    checked = settings.dailyReminder,
                                    onCheckedChange = null,
                                )
                            },
                        )
                        ListItemDivider()
                        /*
                         * 提醒时刻。
                         *
                         * 只给整点是不够的 —— 21:00 常在收拾孩子、21:30 才是自己的时间。
                         * 点开来是系统的 TimePickerDialog；改完**立刻重排闹钟**：
                         * 只写设置不重排，用户会以为改了没生效。
                         */
                        SettingRow(
                            title = tr(R.string.set_reminder_time),
                            description = "${settings.reminderHour.toString().padStart(2, '0')}:" +
                                settings.reminderMinute.toString().padStart(2, '0'),
                            onClick = {
                                android.app.TimePickerDialog(
                                    ctx,
                                    { _, h, m ->
                                        vm.setReminderTime(h, m)
                                        Reminder.applySettings(ctx, settings.dailyReminder, h, m)
                                    },
                                    settings.reminderHour,
                                    settings.reminderMinute,
                                    true,
                                ).show()
                            },
                        )
                        ListItemDivider()
                        /*
                         * 文采开关。
                         *
                         * 刻意不放在「语言」那一栏：语言是 locale（中文 / 英文），
                         * 文采是同一种语言里的两种写法。两者正交，混在一起会让人
                         * 以为「切白话 = 切语言」。
                         *
                         * 用 StylePref（SharedPreferences）而不是 Settings 模型：
                         * 这是纯显示偏好，不该跟着同步走 —— 一台机器爱雅言、
                         * 另一台爱白话，各随其便。
                         */
                        SettingRow(
                            title = tr(R.string.set_style),
                            description = tr(
                                if (literary) R.string.set_style_on else R.string.set_style_off
                            ),
                            toggled = literary,
                            onClick = { StylePref.set(ctx, !literary) },
                            trailing = {
                                Switch(checked = literary, onCheckedChange = null)
                            },
                        )
                    }
                }
            }

            item {
                Column {
                    SectionHeader(tr(R.string.set_appearance))
                    SettingsGroup {
                        /*
                         * 设计语言。决定整个外壳，故排在外观组第一项。
                         */
                        SettingRow(
                            title = tr(R.string.set_design_language),
                            description = tr(R.string.set_design_language_desc),
                            onClick = { designPickerOpen = true },
                            trailing = {
                                Text(
                                    text = if (design == DesignLanguage.Miuix) {
                                        tr(R.string.set_design_miuix)
                                    } else {
                                        tr(R.string.set_design_material3)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        )
                        /*
                         * 深色模式。
                         *
                         * 这是 SukiSU ColorMode 的前三档（不含 Monet —— 本项目
                         * 不取系统壁纸色）。选它之后整盘 token 重算，不是简单地
                         * 把颜色反相。
                         */
                        Box {
                            SettingRow(
                                title = tr(R.string.set_color_mode),
                                description = when (appearance.colorMode) {
                                    ColorMode.System -> tr(R.string.set_color_mode_system)
                                    ColorMode.Light -> tr(R.string.set_color_mode_light)
                                    ColorMode.Dark -> tr(R.string.set_color_mode_dark)
                                },
                                onClick = { themeMenu = "mode" },
                            )
                            OcDropdownMenu(
                                expanded = themeMenu == "mode",
                                onDismissRequest = { themeMenu = null },
                            ) {
                                ColorMode.entries.forEach { m ->
                                    OcDropdownMenuItem(
                                        text = {
                                            Text(
                                                when (m) {
                                                    ColorMode.System -> tr(R.string.set_color_mode_system)
                                                    ColorMode.Light -> tr(R.string.set_color_mode_light)
                                                    ColorMode.Dark -> tr(R.string.set_color_mode_dark)
                                                },
                                            )
                                        },
                                        onClick = {
                                            Appearance.setColorMode(ctx, m)
                                            themeMenu = null
                                        },
                                    )
                                }
                            }
                        }
                        ListItemDivider()

                        /*
                         * 配色方案。主题色 / 调色风格 / 色彩规范，三项都在二级页。
                         *
                         * 它们每改一次都要整屏重算 51 个 token，属于「盯着看效果」
                         * 的选项，不是「顺手切一下」的选项 —— 摊在首页会占掉三行，
                         * 把账号和同步挤到很下面。
                         */
                        SettingRow(
                            title = tr(R.string.set_color_palette),
                            description = tr(R.string.set_color_palette_desc),
                            onClick = onOpenColor,
                            trailing = {
                                Icon(
                                    Icons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        )
                        ListItemDivider()
                        /*
                         * 背景图入口。总开关、预览、选图、三个滑杆都在二级页
                         * （同 MAA-Meow 的 WallpaperSettingsView）—— 换壁纸是
                         * 低频动作，不值得占首页。
                         */
                        SettingRow(
                            title = tr(R.string.set_backdrop),
                            description = if (hasBackdrop) {
                                tr(R.string.set_backdrop_set)
                            } else {
                                tr(R.string.set_backdrop_none)
                            },
                            onClick = onOpenWallpaper,
                        )
                    }
                }
            }

            item {
                Column {
                    SectionHeader(tr(R.string.set_content))
                    SettingsGroup {
                        InfoRow(tr(R.string.label_project), tr(R.string.set_count_projects, projects.size))
                        ListItemDivider()
                        InfoRow(
                            tr(R.string.set_chars_all),
                            "${allOcs.size} / ${allWorlds.size} / ${allRelations.size}",
                        )
                        ListItemDivider()
                        InfoRow(tr(R.string.set_answers), tr(R.string.set_count_answers, answers.size, settings.streak))
                        ListItemDivider()
                        /*
                         * 同步入口。
                         *
                         * 文案分四档而不是统一一句「同步」：
                         * 「已是最新」和「3 条待推送」是两种完全不同的处境，
                         * 前者不该让用户点，后者他点了才知道在等什么。
                         */
                        SettingRow(
                            title = tr(R.string.label_sync),
                            description = when {
                                syncBusy -> tr(R.string.set_syncing)
                                !syncNote.isNullOrBlank() -> syncNote.orEmpty()
                                /*
                                 * 失败优先于「N 条待推送」：待推送是常态，
                                 * 失败是需要用户动手的。两个同时成立时必须先说失败。
                                 */
                                !syncState?.lastError.isNullOrBlank() ->
                                    tr(R.string.set_sync_error, syncState?.lastError.orEmpty().take(80))
                                dirty > 0 -> tr(R.string.set_sync_dirty, dirty)
                                (syncState?.lastPushAt ?: 0L) > 0L ->
                                    tr(R.string.set_sync_at, agoText(syncState?.lastPushAt ?: 0L))
                                else -> tr(R.string.set_synced)
                            },
                            onClick = { if (!syncBusy) vm.sync.syncNow() },
                            trailing = {
                                if (syncBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Text(
                                        tr(R.string.label_sync),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            },
                        )
                        ListItemDivider()
                        /*
                         * 同步后端。默认是自建服务；换成 WebDAV 之后，
                         * 上面那一行的行为完全不变 —— 换的只是数据往哪儿走。
                         */
                        SettingRow(
                            title = tr(R.string.set_sync_backend),
                            description = if (backendCfg.type == SyncBackendType.WebDav) {
                                tr(R.string.set_sync_backend_dav)
                            } else {
                                tr(R.string.set_sync_backend_service)
                            },
                            onClick = onOpenSyncBackend,
                            trailing = {
                                Icon(
                                    Icons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        )
                        if (conflicts.isNotEmpty()) {
                            ListItemDivider()
                            /*
                             * 可点的冲突入口。原来是只读的 InfoRow —— 看得到
                             * 却处理不了，等于给用户看一个他不知道怎么办的数字。
                             */
                            SettingRow(
                                title = tr(R.string.set_conflicts),
                                description = tr(R.string.set_conflicts_desc, conflicts.size),
                                onClick = { showConflicts = true },
                                trailing = {
                                    Icon(
                                        Icons.Outlined.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                            )
                        }
                        ListItemDivider()
                        SettingRow(
                            title = tr(R.string.trash_title),
                            description = tr(R.string.trash_empty_hint),
                            onClick = onOpenTrash,
                        )
                        ListItemDivider()
                        SettingRow(title = tr(R.string.copy_title), description = tr(R.string.copy_hint), onClick = upgrade)
                        ListItemDivider()
                        SettingRow(
                            title = tr(R.string.set_export),
                            /*
                             * 平时是说明；点过之后换成结果。
                             *
                             * 成功后一直留着「已导出」也没关系 —— 用户要的正是这个
                             * 确认；失败同理，他至少知道备份没做成。
                             */
                            description = exportNote?.let { tr(it) }
                                ?: unreadable?.let { tr(R.string.unreadable_record, it) }
                                ?: tr(R.string.set_export_hint),
                            onClick = {
                                exportLauncher.launch(
                                    "ocvault-${java.time.LocalDate.now()}.json"
                                )
                            },
                        )
                    }
                }
            }

            item {
                Column {
                    SectionHeader(tr(R.string.set_about))
                    SettingsGroup {
                        /*
                         * 版本号从构建注入，不手写。
                         *
                         * 上一版这里写死的是 "0.3.0（M2 · 账号）"，而 build.gradle
                         * 里的 versionName 早就是 0.1.0-alpha.1 了 —— 界面骗人。
                         * 这类硬编码最难发现：不崩、不报错，只是让用户报 bug 时
                         * 说不清自己装的是哪一版。
                         *
                         * versionCode 就是 git 提交数，括号里带上它，一眼能对上
                         * 是哪次构建；BUILD_TYPE 单独一行，做 debug/release 性能
                         * 对照时不用去翻安装包的来源。
                         */
                        InfoRow(
                            tr(R.string.set_version),
                            "${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）",
                        )
                        ListItemDivider()
                        UpdateRows()
                        ListItemDivider()
                        InfoRow(tr(R.string.set_build), BuildConfig.BUILD_TYPE)
                        ListItemDivider()
                        InfoRow(tr(R.string.set_package), BuildConfig.APPLICATION_ID)
                        ListItemDivider()
                        InfoRow(tr(R.string.set_storage), "Room / ocvault.db")
                        ListItemDivider()
                        /* 从 OcApi.BASE 取，换域名只改那一行，这里跟着变 */
                        InfoRow(tr(R.string.set_server), OcApi.BASE.substringAfter("://"))
                    }
                }
            }

            item {
                Column {
                    Spacer(Modifier.height(Spacing.xs))
                    Text(
                        tr(R.string.set_local_only),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = Spacing.xs),
                    )
                    /*
                     * 关于页的落款。
                     *
                     * 「函绵邈于尺素，吐滂沛乎寸心」出自陆机《文赋》—— 意思是
                     * 把辽远的情思收进一尺白绢，从方寸之心里倒出滂沛的文章。
                     * App 名「尺素寸心」就是从这句里取的，放在这里，任何时候
                     * 打开设置都能看到出处。
                     */
                    Spacer(Modifier.height(Spacing.md))
                    Text(
                        tr(R.string.about_quote),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(start = Spacing.xs),
                    )
                }
            }
        }
    }

    /*
     * 冲突处理。
     *
     * 传的是 [conflicts] 这个 Flow 的当前值而不是快照：作者处理完一条，
     * Flow 会推新的列表进来，对话框自己就少一条，不需要手动刷新。
     */
    if (showConflicts) {
        val rejected = tr(R.string.conf_not_applied)
        val onRejected = { android.widget.Toast.makeText(ctx, rejected, android.widget.Toast.LENGTH_LONG).show() }
        ConflictDialog(
            conflicts = conflicts,
            onKeepLocal = { vm.resolveConflict(it, true, onRejected) },
            onKeepServer = { vm.resolveConflict(it, false, onRejected) },
            onKeepBoth = { vm.keepBoth(it, onRejected) },
            onMerge = { c, payload -> vm.resolveConflictWith(c, payload, onRejected) },
            onDismiss = { showConflicts = false },
        )
    }

    LaunchedEffect(issue) { if (issue != null) showLogin = false }
    if (showLogin && issue == null) {
        LoginDialog(
            busy = authBusy,
            error = authError,
            onDismiss = {
                showLogin = false
                vm.clearAuthError()
            },
            onSubmit = { u, p ->
                vm.login(u, p) { ok -> if (ok) showLogin = false }
            },
        )
    }

    /*
     * 设计语言二选一。
     *
     * 用对话框而不是分段控件：这里要放一段「低于 Android 12 会退化」的说明，
     * 分段控件塞不下，而这句话是用户选之前就该知道的 —— 不然他会以为玻璃坏了。
     */
    val pendingTarget by vm.sync.pendingTarget.collectAsStateWithLifecycle()
    pendingTarget?.let { target ->
        OpaqueTheme { OcDialog(
            onDismissRequest = vm.sync::dismissTarget,
            title = { Text(tr(R.string.sync_target_title)) },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(tr(R.string.sync_target_detail) + "\n" + target)
                }
            },
            confirmButton = {
                TextButton(tr(R.string.label_sync), onClick = {
                    vm.sync.dismissTarget()
                    vm.sync.syncNow(target)
                })
            },
            dismissButton = { TextButton(tr(R.string.label_cancel), onClick = vm.sync::dismissTarget) },
        ) }
    }
    if (designPickerOpen) OpaqueTheme {
        OcDialog(
            onDismissRequest = { designPickerOpen = false },
            title = { Text(tr(R.string.set_design_pick)) },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()).selectableGroup()) {
                    DesignOptionRow(
                        label = tr(R.string.set_design_material3),
                        selected = design == DesignLanguage.Material3,
                        onClick = {
                            Design.setLanguage(ctx, DesignLanguage.Material3)
                            designPickerOpen = false
                        },
                    )
                    DesignOptionRow(
                        label = tr(R.string.set_design_miuix),
                        selected = design == DesignLanguage.Miuix,
                        onClick = {
                            Design.setLanguage(ctx, DesignLanguage.Miuix)
                            designPickerOpen = false
                        },
                    )
                    if (!LiquidGlass.isSupported()) {
                        Text(
                            text = tr(R.string.set_design_miuix_unsupported),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = Spacing.sm),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(tr(R.string.label_close), onClick = { designPickerOpen = false })
            },
        )
    }

}


/** 本地登录信息异常时保留离线入口。一次确认只对应当前这次错误。 */
@Composable
internal fun CredentialRecovery(
    issue: CredentialIssue,
    busy: Boolean,
    notice: String?,
    retry: (confirmed: Boolean) -> Unit,
) {
    var confirming by remember(issue) { mutableStateOf(false) }
    val explanation = tr(when {
        issue.step == CredentialStep.Clear -> R.string.session_clear_error
        issue.step == CredentialStep.Rebuild -> R.string.session_reset_error
        issue.unreadable -> R.string.session_invalid
        issue.step == CredentialStep.Save -> R.string.session_unsaved
        else -> R.string.session_unavailable
    })
    SettingsGroup {
        SettingRow(
            title = tr(R.string.session_retry), modifier = Modifier.testTag("credential-retry"), enabled = !busy,
            description = listOfNotNull(explanation, notice).joinToString("\n"),
            onClick = { retry(false) },
        )
        if (issue.canRebuild) {
            ListItemDivider()
            SettingRow(title = tr(R.string.session_reset), modifier = Modifier.testTag("credential-reset"),
                enabled = !busy, onClick = { confirming = true })
        }
    }
    if (confirming) OpaqueTheme {
        OcDialog(
            onDismissRequest = { confirming = false },
            title = { Text(tr(R.string.session_reset)) },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(tr(R.string.session_confirm))
                }
            },
            confirmButton = {
                TextButton(tr(R.string.session_reset), onClick = { confirming = false; retry(true) },
                    modifier = Modifier.testTag("credential-confirm"), enabled = !busy)
            },
            dismissButton = { TextButton(tr(R.string.label_cancel), onClick = { confirming = false },
                modifier = Modifier.testTag("credential-cancel")) },
        )
    }
}

@Composable
private fun AccountSection(
    session: Session?,
    me: MeResponse?,
    error: String?,
    onLoginClick: () -> Unit,
    onLogout: () -> Unit,
) {
    SettingsGroup {
        if (session == null) {
            SettingRow(
                title = tr(R.string.set_login),
                description = tr(R.string.set_login_desc),
                onClick = onLoginClick,
                trailing = {
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
            if (!error.isNullOrBlank()) {
                ListItemDivider(startInset = 0.dp)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        } else {
            InfoRow(tr(R.string.label_account), session.displayName.ifBlank { session.username })
            ListItemDivider()
            InfoRow(tr(R.string.set_username), session.username)
            ListItemDivider()
            InfoRow(tr(R.string.set_balance), me?.balance?.text ?: "—")
            ListItemDivider()
            InfoRow(
                tr(R.string.set_expiry),
                if (session.expiresAt == Long.MAX_VALUE) tr(R.string.set_local_mode)
                else tr(R.string.set_expiry_desc, session.daysLeft().coerceAtLeast(0)),
            )
            ListItemDivider()
            SettingRow(
                title = tr(R.string.set_logout),
                onClick = onLogout,
            )
        }
    }
}

/**
 * 登录对话框。
 *
 * 密码框用 [PasswordVisualTransformation]，但**不做拦截式校验** ——
 * 空值只是把按钮禁用，输错了由服务端回 bad_credentials，这里原样显示
 * 后端的 message，不自编一套错误文案。
 */
@Composable
internal fun LoginDialog(
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (String, String) -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val ready = username.isNotBlank() && password.isNotBlank() && !busy

    OpaqueTheme {
        OcDialog(
            /* 键盘弹起时对话框要浮上去，否则密码框会被盖住 */
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { if (!busy) onDismiss() },
            title = { Text(tr(R.string.set_sign_in)) },
            text = {
                val scroll = rememberScrollState()
                LaunchedEffect(error) { if (!error.isNullOrBlank()) scroll.scrollTo(0) }
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp).imePadding()
                        .verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    if (!error.isNullOrBlank()) {
                        Text(error, Modifier.testTag("login-error").semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    TextField(
                        value = username,
                        onValueChange = { username = it },
                        label = tr(R.string.set_username),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        value = password,
                        onValueChange = { password = it },
                        label = tr(R.string.set_password),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        tr(R.string.set_login_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(if (busy) tr(R.string.set_logging_in) else tr(R.string.set_sign_in), onClick = { onSubmit(username, password) },
                    enabled = ready,)
            },
            dismissButton = {
                TextButton(tr(R.string.label_cancel), onClick = onDismiss, enabled = !busy)
            },
        )
    }
}

/**
 * 「3 分钟前」这种相对时间。
 *
 * 不显示绝对时刻（14:32）：同步是后台行为，用户关心的是「新不新」，不是
 * 「几点几分」。超过一天退化成天数 —— 「27 小时前」不如「1 天前」好读。
 */
@Composable
private fun agoText(at: Long): String {
    if (at <= 0L) return tr(R.string.set_synced)
    val minutes = (System.currentTimeMillis() - at) / 60_000L
    return when {
        minutes < 1L -> tr(R.string.sync_just_now)
        minutes < 60L -> tr(R.string.sync_min_ago, minutes)
        minutes < 60L * 24L -> tr(R.string.sync_hour_ago, minutes / 60L)
        else -> tr(R.string.sync_day_ago, minutes / (60L * 24L))
    }
}


/**
 * 对话框里的一行单选。
 *
 * 整行可点（不只是那个 20dp 的圆点）：对话框里的行高 56dp，手指很容易落在
 * 文字上。RadioButton 的 onClick 给 null，点击交给整行处理 ——
 * 否则点圆点是选中、点文字是关闭，同一行两种结果。
 */
@Composable
private fun DesignOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = Spacing.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = Spacing.sm),
        )
    }
}
