package com.whitemoon319.ocvault

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.whitemoon319.ocvault.ui.VaultApp
import com.whitemoon319.ocvault.ui.theme.OcTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        /*
         * 自己管 insets。默认的「状态栏留白」在深色主题下会露出一条白边，
         * 而这是个以阅读为主的界面，那一圈白很刺眼。
         */
        enableEdgeToEdge()
        setContent {
            OcTheme {
                Surface(
                    /*
                     * imePadding 挂在这里，而不是每个编辑页各写一遍。
                     *
                     * ── 为什么必须显式加 ──────────────────────────────
                     *
                     * Manifest 里写了 adjustResize，但 enableEdgeToEdge() 把
                     * decorFitsSystemWindows 关掉了。从那一刻起窗口不再因为键盘
                     * 而缩，键盘是**画在内容上面**的：输入框被盖住，用户看到的是
                     * 「点了没反应」，其实光标在、字也打进去了，只是看不见。
                     *
                     * 而且各屏的 Scaffold 都写着 contentWindowInsets = 0 —— 那是
                     * 为了让背景铺到状态栏下面，副作用是 Scaffold 也不会替你让出
                     * 键盘的高度。所以这条只能手动补。
                     *
                     * 挂在根节点：十个屏幕一次覆盖。写在每个编辑页的代价是漏一个
                     * 就「这个页面打字被键盘盖住」，而这种 bug 不崩、不报错。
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