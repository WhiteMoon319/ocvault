package com.whitemoon319.ocvault.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.BuildConfig
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.net.OcApi
import com.whitemoon319.ocvault.data.sync.SyncBackendStore
import com.whitemoon319.ocvault.data.sync.SyncBackendType
import com.whitemoon319.ocvault.notify.Reminder
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.InfoRow
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.SectionHeader
import com.whitemoon319.ocvault.ui.components.SettingRow
import com.whitemoon319.ocvault.ui.components.SettingsGroup
import com.whitemoon319.ocvault.ui.design.CircularProgressIndicator
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Switch
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.TopAppBar
import com.whitemoon319.ocvault.ui.text.StylePref
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.theme.design.Design
import kotlinx.coroutines.launch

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

    /* 文采开关：雅言 / 白话。和语言（locale）正交，见 ui/text/Words.kt */
    val literary by StylePref.literary.collectAsStateWithLifecycle()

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
                    if (BuildConfig.TIME_TRIAL) {
                        SettingsGroup { SettingRow(title = tr(R.string.lines_local)) }
                        return@Column
                    }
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
                        if (!BuildConfig.TIME_TRIAL) {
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
                        }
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
                AppearanceSettings(design, { designPickerOpen = true }, onOpenColor, onOpenWallpaper)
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
                        if (!BuildConfig.TIME_TRIAL) {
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
                        if (!BuildConfig.TIME_TRIAL) {
                            UpdateRows()
                            ListItemDivider()
                        }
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

    val pendingTarget by vm.sync.pendingTarget.collectAsStateWithLifecycle()
    pendingTarget?.let { target ->
        OpaqueTheme {
            OcDialog(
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
            )
        }
    }
    if (designPickerOpen) DesignPicker(design, { Design.setLanguage(ctx, it) }) { designPickerOpen = false }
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
