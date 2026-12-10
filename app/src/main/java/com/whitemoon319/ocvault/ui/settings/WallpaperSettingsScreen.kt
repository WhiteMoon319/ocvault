package com.whitemoon319.ocvault.ui.settings

import android.graphics.Bitmap
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import com.whitemoon319.ocvault.ui.design.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import com.whitemoon319.ocvault.ui.design.Switch
import com.whitemoon319.ocvault.ui.design.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.appearance.Backdrop
import com.whitemoon319.ocvault.ui.appearance.WallpaperCropDialog
import com.whitemoon319.ocvault.ui.appearance.WallpaperCropState
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.SettingRow
import com.whitemoon319.ocvault.ui.components.SettingsGroup
import com.whitemoon319.ocvault.ui.components.SliderRow
import com.whitemoon319.ocvault.ui.text.tr
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import com.whitemoon319.ocvault.ui.design.RadioButton
import androidx.compose.material3.TextButton
import com.whitemoon319.ocvault.ui.theme.design.Design
import com.whitemoon319.ocvault.ui.theme.design.DesignLanguage
import com.whitemoon319.ocvault.ui.theme.design.LiquidGlass
import kotlinx.coroutines.launch

/**
 * 自定义背景二级页。
 *
 * 结构照 Aliothmoon/MAA-Meow 的 `WallpaperSettingsView`：
 * 总开关 → 预览 → 选图 / 移除 → 透明度 / 压暗 / 模糊 → 随图取色。
 *
 * ── 为什么单独一页，不塞在设置首页 ─────────────────────────
 *
 * 这组项有六个，其中三个是滑杆。滑杆在列表里占的竖向空间是普通开关的两倍多，
 * 塞进首页就会把「账号」「同步」这些高频项挤到很下面 —— 而换壁纸是低频动作。
 *
 * ── 裁剪会话为什么要把源图路径存进 rememberSaveable ──────────
 *
 * 裁剪页是全屏的，用户可能在这里被电话打断、进程被杀。重建后 `Bitmap` 没了，
 * 但 cacheDir 里的源图还在 —— 存路径就能重新解码、继续调，不用重选一张。
 * 只存 Bitmap 的话，重建回来就是「裁剪页凭空消失」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WallpaperSettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val uiScope = rememberCoroutineScope()

    val enabled by Backdrop.enabled.collectAsStateWithLifecycle()
    val preview by Backdrop.image.collectAsStateWithLifecycle()
    val imageAlpha by Backdrop.imageAlpha.collectAsStateWithLifecycle()
    val scrimLevel by Backdrop.scrim.collectAsStateWithLifecycle()
    val blurLevel by Backdrop.blur.collectAsStateWithLifecycle()
    val monetOn by Backdrop.monet.collectAsStateWithLifecycle()
    /** MAA 用 customBackgroundEnabled 决定「有没有图可操作」；这里用文件是否设过 */
    val hasImage by Backdrop.hasImage.collectAsStateWithLifecycle()

    /*
     * 设计语言。
     *
     * 放在这一页最前面，而不是另开一页：它和背景图同属「外观」，而且只有两个
     * 选项 —— 为一个二选一开一个二级页，只会让用户多点一次才知道里面是什么。
     */
    val design by Design.language.collectAsStateWithLifecycle()
    var designPickerOpen by remember { mutableStateOf(false) }

    var cropSource by remember { mutableStateOf<Bitmap?>(null) }
    val cropPathState = rememberSaveable { mutableStateOf<String?>(null) }
    val cropState = rememberSaveable(saver = WallpaperCropState.Saver) { WallpaperCropState() }
    val importFailed = tr(R.string.set_backdrop_failed)

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        uiScope.launch {
            val path = Backdrop.prepareSource(ctx, uri)
            val source = path?.let { Backdrop.decodeSource(it) }
            if (path != null && source != null) {
                cropState.initialized = false
                cropPathState.value = path
                cropSource = source
            } else {
                Backdrop.clearSourceCache(ctx)
                Toast.makeText(ctx, importFailed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    /* 进程重建后从缓存文件恢复裁剪会话（此时相册那条 URI 授权早已失效） */
    LaunchedEffect(cropPathState.value) {
        val path = cropPathState.value ?: return@LaunchedEffect
        if (cropSource != null) return@LaunchedEffect
        val restored = Backdrop.decodeSource(path)
        if (restored != null) {
            cropState.initialized = false
            cropSource = restored
        } else {
            cropPathState.value = null
            Backdrop.clearSourceCache(ctx)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.Outlined.ArrowBack,
                            contentDescription = tr(R.string.label_back),
                        )
                    }
                },
                title = {
                    Text(
                        tr(R.string.set_backdrop),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            /*
             * 设计语言。它决定的是「整个外壳」，比背景图更外层，所以排在最前。
             */
            item {
                Column {
                    SettingsGroup {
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
                    }
                }
            }

            item {
                Column {
                    SettingsGroup {
                        SettingRow(
                            title = tr(R.string.set_backdrop_enable),
                            description = tr(R.string.set_backdrop_enable_desc),
                            toggled = enabled,
                            onClick = { Backdrop.setEnabled(ctx, !enabled) },
                            trailing = {
                                Switch(checked = enabled, onCheckedChange = null)
                            },
                        )
                    }

                    /*
                     * 开关关掉后其余项仍然显示（只是变灰不可点）。
                     * 直接整块隐藏会让用户以为「功能没了」—— 他要的是「先关一下」，
                     * 不是「东西去哪了」。
                     */
                    SettingsGroup {
                        val inner = enabled && hasImage
                        preview?.let { img ->
                            Image(
                                bitmap = img,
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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = {
                                    picker.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                },
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    if (hasImage) tr(R.string.set_backdrop_replace)
                                    else tr(R.string.set_backdrop_pick)
                                )
                            }
                            if (hasImage) {
                                OutlinedButton(
                                    onClick = { Backdrop.clearImage(ctx) },
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(tr(R.string.set_backdrop_clear))
                                }
                            }
                        }
                        if (inner) {
                            ListItemDivider()
                            SliderRow(
                                title = tr(R.string.set_backdrop_alpha),
                                value = imageAlpha,
                                onCommit = { Backdrop.setImageAlpha(ctx, it) },
                            )
                            ListItemDivider()
                            SliderRow(
                                title = tr(R.string.set_scrim),
                                value = scrimLevel / Backdrop.MAX_SCRIM,
                                onCommit = { Backdrop.setScrim(ctx, it * Backdrop.MAX_SCRIM) },
                            )
                            /* Modifier.blur 在 API 31 以下是 no-op，留着滑杆会让人以为坏了 */
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                ListItemDivider()
                                SliderRow(
                                    title = tr(R.string.set_blur),
                                    value = blurLevel,
                                    onCommit = { Backdrop.setBlur(ctx, it) },
                                )
                            }
                            ListItemDivider()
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
        }
    }

    /*
     * 设计语言二选一。
     *
     * 用对话框而不是 SegmentedButton：这里要放一段「低于 Android 12 会退化」的
     * 说明，分段控件塞不下，而那句话是用户选之前就该知道的 —— 不然他会以为
     * 玻璃坏了。
     */
    if (designPickerOpen) {
        AlertDialog(
            onDismissRequest = { designPickerOpen = false },
            title = { Text(tr(R.string.set_design_pick)) },
            text = {
                Column {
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
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { designPickerOpen = false }) {
                    Text(tr(R.string.label_close))
                }
            },
        )
    }

    /* 全屏裁剪页：选图后先裁剪，确认才落盘；取消则清掉缓存里的源图 */
    val cropping = cropSource
    if (cropping != null) {
        WallpaperCropDialog(
            sourceBitmap = cropping,
            cropState = cropState,
            onCancel = {
                cropSource = null
                cropPathState.value = null
                Backdrop.clearSourceCache(ctx)
            },
            onConfirm = { cropped ->
                val saved = Backdrop.saveCropped(ctx, cropped)
                cropped.recycle()
                cropSource = null
                cropPathState.value = null
                Backdrop.clearSourceCache(ctx)
                if (!saved) Toast.makeText(ctx, importFailed, Toast.LENGTH_SHORT).show()
            },
        )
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
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}
