package com.whitemoon319.ocvault

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.VaultApp
import com.whitemoon319.ocvault.ui.appearance.Backdrop
import com.whitemoon319.ocvault.ui.text.LocalLiterary
import com.whitemoon319.ocvault.ui.text.StylePref
import com.whitemoon319.ocvault.ui.theme.LocalOpaqueColorScheme
import com.whitemoon319.ocvault.ui.theme.OcTheme
import com.whitemoon319.ocvault.ui.theme.toGlass

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        /*
         * 自己管 insets。默认的「状态栏留白」在深色主题下会露出一条白边，
         * 而这是个以阅读为主的界面，那一圈白很刺眼。
         */
        enableEdgeToEdge()

        /* 文风偏好（雅言 / 白话）在这里读一次，之后只有设置页那个开关会改它 */
        StylePref.attach(this)
        /* 背景图偏好同理：只看有没有图 / 模糊 / 压暗，图片本身异步解码 */
        Backdrop.attach(this)

        setContent {
            OcTheme {
                /*
                 * 文风由 CompositionLocal 下发，全局一处。
                 *
                 * ── 为什么放在这一层而不是每个屏幕 ─────────────────
                 *
                 * 读文案的地方有十几处屏幕、几十个对话框和列表项。把「雅言还是
                 * 白话」作为参数一层层传下去，等于每加一个界面就要多记一个参数，
                 * 而漏了不会报错 —— 那一屏会静静地变回白话。
                 */
                val literary by StylePref.literary.collectAsStateWithLifecycle()
                val bitmap by Backdrop.image.collectAsStateWithLifecycle()
                val glassPref by Backdrop.glass.collectAsStateWithLifecycle()
                val blurAmount by Backdrop.blur.collectAsStateWithLifecycle()
                val scrimAmount by Backdrop.scrim.collectAsStateWithLifecycle()

                /* 图在 IO 线程读，别卡首帧 */
                LaunchedEffect(Unit) { Backdrop.loadImage(this@MainActivity) }

                /*
                 * 玻璃：把整个配色换成半透明版，而不是逐个组件涂透明度。
                 *
                 * 这样做的好处很具体 —— 本项目每一屏都是
                 * `Scaffold(containerColor = colorScheme.background)`，卡片用
                 * `colorScheme.surface`，对话框用 `surfaceContainerHigh`。换配色
                 * 之后这些**一处都不用改**就全部透出背景图；而 `background` 同时
                 * 变成 Transparent，背景图才不会被 Scaffold 整片盖住。
                 *
                 * 做法对齐 Aliothmoon/MAA-Meow 的 ColorScheme.toGlass()。
                 */
                val base = MaterialTheme.colorScheme
                val glassOn = glassPref && bitmap != null
                val scheme = remember(base, glassOn) { if (glassOn) base.toGlass() else base }

                /*
                 * 弹窗是独立窗口，看不见主界面那张图 —— 用半透明配色会透出它
                 * 身后的窗口底色。这里把「玻璃前」的配色留给 OpaqueTheme，
                 * 让弹窗自己决定要不要换回来。
                 */
                val opaque = if (glassOn) base else null

                CompositionLocalProvider(
                    LocalLiterary provides literary,
                    LocalOpaqueColorScheme provides opaque,
                ) {
                    MaterialTheme(colorScheme = scheme) {
                        Surface(
                            /*
                             * imePadding 挂在这里，而不是每个编辑页各写一遍。
                             *
                             * Manifest 里写了 adjustResize，但 enableEdgeToEdge() 把
                             * decorFitsSystemWindows 关掉了。从那一刻起窗口不再因为
                             * 键盘而缩，键盘是**画在内容上面**的：输入框被盖住，用户
                             * 看到的是「点了没反应」，其实光标在、字也打进去了。
                             *
                             * 各屏的 Scaffold 都写着 contentWindowInsets = 0，是为了让
                             * 背景铺到状态栏下面，副作用是也不替你得让出键盘的高度。
                             */
                            modifier = Modifier.fillMaxSize().imePadding(),
                            color = MaterialTheme.colorScheme.background,
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                val bg = bitmap
                                if (bg != null) {
                                    /*
                                     * 背景层。blur 只在 API 31+ 生效 —— 低版本上
                                     * Modifier.blur 不产生效果，直接跳过更省事。
                                     */
                                    Image(
                                        bitmap = bg,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(
                                                if (blurAmount > 0f && Build.VERSION.SDK_INT >= 31) {
                                                    Modifier.blur((Backdrop.MAX_BLUR_DP * blurAmount).dp)
                                                } else {
                                                    Modifier
                                                }
                                            ),
                                    )
                                    /*
                                     * 压一层，保证文字对比度。
                                     *
                                     * 没有这一层，浅色主题的字会压在亮照片上读不了；
                                     * 深色主题同理。用主题底色而不是纯黑 / 纯白，
                                     * 这样它跟着明暗主题一起变。
                                     */
                                    if (scrimAmount > 0f) {
                                        Box(
                                            Modifier
                                                .fillMaxSize()
                                                .background(base.background.copy(alpha = scrimAmount))
                                        )
                                    }
                                }
                                VaultApp()
                            }
                        }
                    }
                }
            }
        }
    }
}