package com.whitemoon319.ocvault

import android.content.Context
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.VaultApp
import com.whitemoon319.ocvault.ui.appearance.Backdrop
import com.whitemoon319.ocvault.ui.theme.design.Design
import com.whitemoon319.ocvault.ui.text.LocalLiterary
import com.whitemoon319.ocvault.ui.text.StylePref
import com.whitemoon319.ocvault.ui.theme.AppBackgroundHost
import com.whitemoon319.ocvault.ui.theme.LocalReduceMotion
import com.whitemoon319.ocvault.ui.theme.MaxBackgroundBlur
import com.whitemoon319.ocvault.ui.theme.OcTheme

/**
 * 系统「移除动画」是否开启（无障碍 / 开发者选项里把动画缩放设成 0）。
 *
 * 视差是纯装饰性的连续位移，开了这个选项就不该动 —— 判据同 MAA-Meow 的
 * `MaaMotion.reduceMotion()`。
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
        /* 背景图偏好同理：只看有没有图 / 透明度 / 模糊 / 压暗，图片本身异步解码 */
        Backdrop.attach(this)
        /*
         * 设计语言（Material 3 / MIUI X）。
         *
         * 和文风、背景图一样在这里读一次 —— 它有持久化，重进 App 要回到
         * 用户上次选的那一套；但切换本身走 StateFlow，不需要重建 Activity。
         */
        Design.attach(this)
        com.whitemoon319.ocvault.ui.theme.design.Appearance.attach(this)
        /* AI 配置：自带 key 与地址，与登录态无关，进程一起就读 */
        com.whitemoon319.ocvault.data.ai.AiConfig.attach(this)
        /*
         * 同步后端（自建服务 / WebDAV）。
         *
         * 和登录态分开读：WebDAV 用户根本不会登录，但同步要能用。
         */
        com.whitemoon319.ocvault.data.sync.SyncBackendStore.attach(this)

        setContent {
            /*
             * 返回事件分发器。
             *
             * miuix 的弹窗（SuperDialog 的 DialogContentLayout）在内部注册了返回
             * 处理，它要从 LocalNavigationEventDispatcherOwner 取分发器。这个 Local
             * 由 navigation-compose 2.9+ 的 NavHost 或 activity-compose 1.11+ 的
             * ComponentActivity 提供 —— 我们两者都还不到那个版本，于是取到 null，
             * 一点弹窗就崩：
             *   IllegalStateException: No NavigationEventDispatcher was provided
             *   via LocalNavigationEventDispatcherOwner
             *
             * 自己在根节点提供一个。放得比 OcTheme 还外层：弹窗会开在单独的窗口
             * 里，但它的 composition 仍继承这里的 CompositionLocal。
             */
            /*
             * parent 必须显式传 null —— 这是根分发器。
             *
             * 默认参数是 parent = LocalNavigationEventDispatcherOwner.current，
             * 而它在求值时发现 current 为 null 就直接抛：
             *   No NavigationEventDispatcherOwner provided in
             *   LocalNavigationEventDispatcherOwner. If you intended to create
             *   a root dispatcher, explicitly pass null as the parent.
             * 也就是说「不传」和「传 null」语义不同：不传是「接父级」。
             */
            val backOwner: NavigationEventDispatcherOwner =
                rememberNavigationEventDispatcherOwner(parent = null)
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides backOwner,
            ) {
            OcTheme {
                /*
                 * 文风由 CompositionLocal 下发，全局一处。
                 *
                 * 读文案的地方有十几处屏幕、几十个对话框和列表项。把「雅言还是白话」
                 * 作为参数一层层传下去，等于每加一个界面就要多记一个参数，而漏了不会
                 * 报错 —— 那一屏会静静地变回白话。
                 */
                val literary by StylePref.literary.collectAsStateWithLifecycle()
                val bitmap by Backdrop.image.collectAsStateWithLifecycle()
                val imageAlpha by Backdrop.imageAlpha.collectAsStateWithLifecycle()
                val enabledOn by Backdrop.enabled.collectAsStateWithLifecycle()
                val blurAmount by Backdrop.blur.collectAsStateWithLifecycle()
                val scrimAmount by Backdrop.scrim.collectAsStateWithLifecycle()
                val monetOn by Backdrop.monet.collectAsStateWithLifecycle()

                /* 图在 IO 线程读，别卡首帧 */
                LaunchedEffect(Unit) { Backdrop.loadImage(this@MainActivity) }

                /*
                 * 视差信号。
                 *
                 * 位置由 VaultApp 按当前 Tab 写进来（-1..1），这里只读 —— 背景层在
                 * VaultApp 外面，父组件拿不到子组件的导航状态，所以只能「子写父读」。
                 * 用 FloatState 而不是普通 State：视差是逐帧变化的装饰量，每次改都
                 * 触发整棵子树重组太贵，FloatState 只让读它的 graphicsLayer 失效。
                 */
                val parallax = remember { mutableFloatStateOf(0f) }
                val motionPreference = remember { androidx.compose.runtime.mutableStateOf(reduceMotion(this@MainActivity)) }
                androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                    motionPreference.value = reduceMotion(this@MainActivity)
                }
                val reduceMotionOn = motionPreference.value

                CompositionLocalProvider(
                    LocalLiterary provides literary,
                    LocalReduceMotion provides reduceMotionOn,
                ) {
                    /*
                     * 背景与配色都在 AppBackgroundHost 里（照 MAA-Meow 的结构）：
                     * 有图 → 换成玻璃配色并在内容之下画背景；无图 → 原样透传。
                     *
                     * 总开关关掉时传 null —— 文件还在，但不绘制、也不换配色。
                     * 这就是 MAA-Meow 的 customBackgroundEnabled 语义。
                     */
                    AppBackgroundHost(
                        image = if (enabledOn) bitmap else null,
                        imageAlpha = imageAlpha,
                        scrimAlpha = scrimAmount,
                        blurRadius = MaxBackgroundBlur * blurAmount,
                        monetFromWallpaper = monetOn,
                        parallax = parallax,
                    ) {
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
                            VaultApp(parallax = parallax)
                        }
                    }
                }
            }
        }
    }
    }
}