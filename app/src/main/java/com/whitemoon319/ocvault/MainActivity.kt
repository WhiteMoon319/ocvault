package com.whitemoon319.ocvault

import android.content.Context
import android.os.Bundle
import android.provider.Settings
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.VaultApp
import com.whitemoon319.ocvault.ui.appearance.Backdrop
import com.whitemoon319.ocvault.ui.text.LocalLiterary
import com.whitemoon319.ocvault.ui.text.StylePref
import com.whitemoon319.ocvault.ui.theme.LocalOpaqueColorScheme
import com.whitemoon319.ocvault.ui.theme.OcTheme
import com.whitemoon319.ocvault.ui.theme.ProvideColorScheme
import com.whitemoon319.ocvault.ui.theme.toGlass

/**
 * 视差：单侧最大横移占屏宽的比例。
 *
 * 数值照 MAA-Meow 的 `PARALLAX_SHIFT`。4% 是「能看出来位置变了、但不至于让人
 * 觉得图在追着手指跑」的量。
 */
private const val PARALLAX_SHIFT = 0.04f

/**
 * 恒定放大 1.1，两侧各溢出 5%。
 *
 * 必须比 [PARALLAX_SHIFT] 大，否则横移到尽头时图会露出边（一块纯底色）。
 * 这也是为什么视差不能直接对原图做 `translationX` —— 得先放大留出余量。
 */
private const val PARALLAX_ZOOM = 1.1f

/**
 * 系统「移除动画」是否开启（无障碍 / 开发者选项里把动画缩放设成 0）。
 *
 * 视差是纯装饰性的连续位移，开了这个选项就不该动 —— 照 MAA-Meow 的
 * `MaaMotion.reduceMotion()` 同样的判据。
 */
private fun reduceMotion(ctx: Context): Boolean = runCatching {
    Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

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
                val hasBackdrop = bitmap != null
                /*
                 * 三种组合，必须分开算 —— 这是「关掉玻璃背景就没了」的根因。
                 *
                 * 早先写的是 `if (glass) base.toGlass() else base`：关玻璃退回 base，
                 * 而 base 的 background 不透明，Scaffold 用 background 铺满整屏，
                 * 背景图被整片盖住。
                 */
                val scheme = remember(base, glassPref, hasBackdrop) {
                    when {
                        !hasBackdrop -> base
                        glassPref -> base.toGlass()
                        else -> base.withTransparentBackground()
                    }
                }

                /*
                 * 弹窗是独立窗口，看不见主界面那张图 —— 用半透明配色会透出它
                 * 身后的窗口底色。这里把「玻璃前」的配色留给 OpaqueTheme，
                 * 让弹窗自己决定要不要换回来。只要设了背景图就给，与玻璃开关无关。
                 */
                val opaque = if (hasBackdrop) base else null

                /*
                 * 视差信号。
                 *
                 * 位置由 VaultApp 按当前 Tab 写进来（-1..1），这里只读 —— 背景层在
                 * VaultApp 外面，父组件拿不到子组件的导航状态，所以只能是「子写父读」。
                 * 用 MutableFloatState 而不是普通 State：视差是逐帧变化的装饰量，
                 * 每次改都触发整棵子树重组太贵，FloatState 只让读它的 graphicsLayer 失效。
                 */
                val parallax = remember { mutableFloatStateOf(0f) }
                /* 系统关了动画就不横移（照 MAA-Meow 的 reduceMotion 判据） */
                val parallaxOn = remember { !reduceMotion(this@MainActivity) }

                CompositionLocalProvider(
                    LocalLiterary provides literary,
                    LocalOpaqueColorScheme provides opaque,
                ) {
                    /*
                     * ProvideColorScheme 而不是裸 MaterialTheme：
                     * ① 裸调会把 AppTypography / AppShapes 重置成 M3 默认值；
                     * ② LocalContentColor 不会自动跟着 colorScheme 走。
                     * 见 ui/theme/Theme.kt 里那个函数的注释。
                     */
                    ProvideColorScheme(scheme) {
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
                             * 背景铺到状态栏下面，副作用是也不替你让出键盘的高度。
                             */
                            modifier = Modifier.fillMaxSize().imePadding(),
                            color = MaterialTheme.colorScheme.background,
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                val bg = bitmap
                                if (bg != null) {
                                    /*
                                     * 背景层。三层叠在同一个 Image 上，顺序不能换：
                                     *
                                     *   1. graphicsLayer 先恒定放大 1.1 —— 给视差留出
                                     *      横向余量，否则移到尽头会露出底色边；
                                     *   2. 再按当前 Tab 横移 0..4% 屏宽；
                                     *   3. 最后才 blur —— 先移后糊，边缘才不会糊出屏幕外。
                                     *
                                     * 顺序与 MAA-Meow 的 BackgroundImageLayer 一致。
                                     * 它的 blur 也不判 SDK_INT：Modifier.blur 在 API 31
                                     * 以下是 no-op，判断只是多一层，不起作用。
                                     */
                                    Image(
                                        bitmap = bg,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .matchParentSize()
                                            .graphicsLayer {
                                                val zoom = if (parallaxOn) PARALLAX_ZOOM else 1f
                                                scaleX = zoom
                                                scaleY = zoom
                                                translationX = if (parallaxOn) {
                                                    parallax.floatValue.coerceIn(-1f, 1f) *
                                                        size.width * PARALLAX_SHIFT
                                                } else {
                                                    0f
                                                }
                                            }
                                            .then(
                                                if (blurAmount > 0f) {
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
                                VaultApp(parallax = parallax)
                            }
                        }
                    }
                }
            }
        }
    }
}