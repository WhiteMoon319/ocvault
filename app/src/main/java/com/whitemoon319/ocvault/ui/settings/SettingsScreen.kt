package com.whitemoon319.ocvault.ui.settings

import android.Manifest
import android.graphics.Bitmap
import android.widget.Toast
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.BuildConfig
import com.whitemoon319.ocvault.data.net.OcApi
import com.whitemoon319.ocvault.notify.Reminder
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import kotlin.math.roundToInt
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.appearance.Backdrop
import com.whitemoon319.ocvault.ui.appearance.WallpaperCropDialog
import com.whitemoon319.ocvault.ui.appearance.WallpaperCropState
import kotlinx.coroutines.launch
import com.whitemoon319.ocvault.ui.text.StylePref
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.data.auth.Session
import com.whitemoon319.ocvault.data.net.MeResponse
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.InfoRow
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.SectionHeader
import com.whitemoon319.ocvault.ui.components.SettingRow
import com.whitemoon319.ocvault.ui.components.SettingsGroup
import com.whitemoon319.ocvault.ui.theme.Spacing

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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: VaultViewModel,
    onBack: () -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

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
        Reminder.applySettings(ctx, granted, vm.settings.value.reminderHour)
    }
    val allOcs by vm.allOcs.collectAsStateWithLifecycle()
    val allWorlds by vm.allWorlds.collectAsStateWithLifecycle()
    val allRelations by vm.allRelations.collectAsStateWithLifecycle()
    val answers by vm.answers.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val dirty by vm.dirtyCount.collectAsStateWithLifecycle()
    val syncBusy by vm.syncBusy.collectAsStateWithLifecycle()

    /* 文采开关：雅言 / 白话。和语言（locale）正交，见 ui/text/Words.kt */
    val literary by StylePref.literary.collectAsStateWithLifecycle()

    /* 外观：背景图 / 玻璃 / 模糊 / 压暗。与文风一样是纯显示偏好，不进同步 */
    val hasBackdrop by Backdrop.hasImage.collectAsStateWithLifecycle()
    val glassOn by Backdrop.glass.collectAsStateWithLifecycle()
    val blurLevel by Backdrop.blur.collectAsStateWithLifecycle()
    val scrimLevel by Backdrop.scrim.collectAsStateWithLifecycle()
    val imageAlpha by Backdrop.imageAlpha.collectAsStateWithLifecycle()
    val monetOn by Backdrop.monet.collectAsStateWithLifecycle()
    val backdropPreview by Backdrop.image.collectAsStateWithLifecycle()
    val uiScope = rememberCoroutineScope()
    /*
     * 选图之后先过一遍裁剪页，不直接落盘。
     *
     * 壁纸的宽高比几乎不会是屏幕的宽高比，原样存下来只能由显示端 `Crop`
     * 掉一半内容 —— 丢哪一半用户没得选。裁剪页让他自己定「留哪块、转多少度」。
     *
     * 源图先进 cacheDir：相册那条 URI 的读权限活不过这次 Intent。
     */
    var cropSource by remember { mutableStateOf<Bitmap?>(null) }
    val cropState = rememberSaveable(saver = WallpaperCropState.Saver) { WallpaperCropState() }
    val importFailed = tr(R.string.set_backdrop_failed)
    val backdropPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) uiScope.launch {
            val path = Backdrop.prepareSource(ctx, uri)
            val source = path?.let { Backdrop.decodeSource(it) }
            if (source != null) {
                cropState.initialized = false
                cropSource = source
            } else {
                Toast.makeText(ctx, importFailed, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val syncNote by vm.syncNote.collectAsStateWithLifecycle()
    val conflicts by vm.openConflicts.collectAsStateWithLifecycle()

    /* ── 账号（M2）── */
    val session by vm.session.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val authError by vm.authError.collectAsStateWithLifecycle()
    val authBusy by vm.authBusy.collectAsStateWithLifecycle()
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
                        Icon(Icons.Outlined.ArrowBack, contentDescription = tr(R.string.label_back))
                    }
                },
                title = {
                    Text(tr(R.string.label_settings), style = MaterialTheme.typography.headlineMedium)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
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
                    AccountSection(
                        session = session,
                        me = me,
                        error = authError,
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
                                    Reminder.applySettings(ctx, turnOn, settings.reminderHour)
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
                        SettingRow(
                            title = tr(R.string.set_backdrop),
                            description = if (hasBackdrop) {
                                tr(R.string.set_backdrop_set)
                            } else {
                                tr(R.string.set_backdrop_none)
                            },
                            onClick = { backdropPicker.launch("image/*") },
                        )
                        if (hasBackdrop) {
                            ListItemDivider()
                            SettingRow(
                                title = tr(R.string.set_backdrop_clear),
                                onClick = { Backdrop.clearImage(ctx) },
                            )
                            ListItemDivider()
                            /*
                             * 预览：换了图能立刻确认换成了哪张。
                             * 120dp 高、Crop —— 和主界面看到的是同一种裁法。
                             */
                            backdropPreview?.let { preview ->
                                Image(
                                    bitmap = preview,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                        .height(120.dp)
                                        .clip(MaterialTheme.shapes.medium),
                                )
                                ListItemDivider()
                            }
                            /*
                             * 图的透明度。与「压暗」不是一回事：压暗是压一层主题底色，
                             * 这个是让图本身变淡、透出窗口底色。
                             */
                            SliderRow(
                                title = tr(R.string.set_backdrop_alpha),
                                value = imageAlpha,
                                onCommit = { Backdrop.setImageAlpha(ctx, it) },
                            )
                            ListItemDivider()
                            /*
                             * 玻璃开关。关掉后卡片退回不透明，但背景图仍在 ——
                             * 这两件事是独立的。
                             */
                            SettingRow(
                                title = tr(R.string.set_glass),
                                description = tr(R.string.set_glass_desc),
                                toggled = glassOn,
                                onClick = { Backdrop.setGlass(ctx, !glassOn) },
                                trailing = {
                                    Switch(checked = glassOn, onCheckedChange = null)
                                },
                            )
                            ListItemDivider()
                            /* Modifier.blur 在 API 31 以下是 no-op，留着滑杆会让人以为坏了 */
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                SliderRow(
                                    title = tr(R.string.set_blur),
                                    value = blurLevel,
                                    onCommit = { Backdrop.setBlur(ctx, it) },
                                )
                                ListItemDivider()
                            }
                            SliderRow(
                                title = tr(R.string.set_scrim),
                                value = scrimLevel / Backdrop.MAX_SCRIM,
                                onCommit = { Backdrop.setScrim(ctx, it * Backdrop.MAX_SCRIM) },
                            )
                            ListItemDivider()
                            /*
                             * 莫奈取色：拿背景图当种子，重排整套配色。
                             * 计算在 Dispatchers.Default 里做（见 AppBackgroundHost），
                             * 所以这里打开开关不会卡一下。
                             */
                            SettingRow(
                                title = tr(R.string.set_backdrop_monet),
                                description = tr(R.string.set_backdrop_monet_desc),
                                toggled = monetOn,
                                onClick = { Backdrop.setMonet(ctx, !monetOn) },
                                trailing = {
                                    Switch(checked = monetOn, onCheckedChange = null)
                                },
                            )
                        }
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
                                dirty > 0 -> tr(R.string.set_sync_dirty, dirty)
                                else -> tr(R.string.set_synced)
                            },
                            onClick = { if (!syncBusy) vm.syncNow() },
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
        ConflictDialog(
            conflicts = conflicts,
            onKeepLocal = { vm.resolveConflict(it, true) },
            onKeepServer = { vm.resolveConflict(it, false) },
            onKeepBoth = { vm.keepBoth(it) },
            onDismiss = { showConflicts = false },
        )
    }

    if (showLogin) {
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
     * 裁剪页。用全屏 Dialog 而不是又一个导航目的地：
     * 它要盖住底部导航栏（usePlatformDefaultWidth = false），
     * 而且取消时不该在返回栈里留一条记录。
     *
     * 进程被杀后不恢复裁剪会话 —— 源图还在 cacheDir，但 cropSource 这个
     * Bitmap 没了，硬恢复要重解码再对一次变换。重选一张更干脆。
     */
    val cropping = cropSource
    if (cropping != null) {
        WallpaperCropDialog(
            sourceBitmap = cropping,
            cropState = cropState,
            onCancel = {
                cropSource = null
                Backdrop.clearSourceCache(ctx)
            },
            onConfirm = { cropped ->
                val saved = Backdrop.saveCropped(ctx, cropped)
                cropped.recycle()
                cropSource = null
                Backdrop.clearSourceCache(ctx)
                if (!saved) Toast.makeText(ctx, importFailed, Toast.LENGTH_SHORT).show()
            },
        )
    }
}

/**
 * 账号分区。
 *
 * 未登录时只显示一行入口 —— 不摆一个空的「用户名：—」占位，
 * 那会让人以为已经登了。
 *
 * 注意：`session` 是参数而不是从委托属性里直接读，`by` 委托展开成
 * getValue() 调用，K2 下不做 smart cast，直接 `if (session == null)` 之后
 * 再用 `session.username` 编不过。
 */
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
 * 密码框用 [PasswordVisualTransformation]，但**不做拦截式校验**——
 * 空值只是把按钮禁用，输错了由服务端回 `bad_credentials`，
 * 这里原样显示后端的中文 message，不自己编一套错误文案。
 */
@Composable
private fun LoginDialog(
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (String, String) -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val ready = username.isNotBlank() && password.isNotBlank() && !busy

    OpaqueTheme {
        AlertDialog(
            /* 键盘弹起时对话框要浮上去，否则密码框会被盖住 */
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { if (!busy) onDismiss() },
            title = { Text(tr(R.string.set_sign_in)) },
            text = {
                Column(
                    modifier = Modifier.imePadding(),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(tr(R.string.set_username)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.small,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(tr(R.string.set_password)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.small,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!error.isNullOrBlank()) {
                        Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        tr(R.string.set_login_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { onSubmit(username, password) },
                    enabled = ready,
                ) { Text(if (busy) tr(R.string.set_logging_in) else tr(R.string.set_sign_in)) }
            },
            dismissButton = {
                TextButton(onClick = onDismiss, enabled = !busy) { Text(tr(R.string.label_cancel)) }
            },
        )
    }
}

/**
 * 带标题的滑杆。
 *
 * 单独抽出来是因为设置页里已经有两个：模糊与压暗。两者只差一个「值怎么映射」，
 * 而映射写在调用点（压暗要乘 MAX_SCRIM），这里只管画。
 */
@Composable
private fun SliderRow(
    title: String,
    value: Float,
    onCommit: (Float) -> Unit,
) {
    /*
     * 拖动中的值只存在本地，**松手才落库**。
     *
     * 这两个滑杆控制的是全屏背景：模糊半径一变，整块 1200×2608 的位图就要
     * 重算一遍。如果每帧都写进 Backdrop（进而让 MainActivity 重组），手感
     * 会直接碎掉 —— 手指在动，画面跟不上。
     */
    var draft by remember(value) { mutableStateOf(value) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            /* 百分比：只有滑杆时用户只能看到「一半」，不知道具体多少 */
            Text(
                text = "${(draft.coerceIn(0f, 1f) * 100).roundToInt()}%",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
        }
        Slider(
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = { onCommit(draft) },
        )
    }
}
