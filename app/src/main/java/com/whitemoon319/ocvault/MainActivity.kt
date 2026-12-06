package com.whitemoon319.ocvault

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.VaultApp
import com.whitemoon319.ocvault.ui.text.LocalLiterary
import com.whitemoon319.ocvault.ui.text.StylePref
import com.whitemoon319.ocvault.ui.theme.OcTheme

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
                CompositionLocalProvider(LocalLiterary provides literary) {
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
                        VaultApp()
                    }
                }
            }
        }
    }
}