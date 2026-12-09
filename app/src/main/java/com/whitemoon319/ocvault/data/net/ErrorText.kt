package com.whitemoon319.ocvault.data.net

import android.util.Log
import java.io.IOException

/**
 * 把异常翻成一句人话。
 *
 * ── 为什么不能直接把 e.message 给用户 ──────────────────────
 *
 * `e.message` 是给开发者看的：`java.net.SocketTimeoutException: timeout`、
 * `HTTP 500 internal server error`、`JsonDecodingException: Unexpected JSON token`。
 * 摆到界面上，用户既看不懂，也没法据此做任何事 —— 他只会以为「这软件坏了」。
 *
 * 所以对外只给四类：网络、登录、请求被拒、服务端。原始信息打到 Logcat，
 * 留给排查用。
 *
 * 返回中文而不是 @StringRes：这个字符串有两个去处 —— 一个是 UI 提示（本该走
 * tr()，但现有调用点是 `hint_xxx: %1$s` 的实参，本来就是自由文本），另一个是
 * 存进 `syncState.lastError` 这个**单列字符串**，它没有资源 id 的位置。
 * 与其为它发明一套错误码，不如让这句话本身就能读。
 */
fun friendlyMessage(e: Throwable): String {
    Log.w("OcError", "原始错误", e)

    return when {
        e is ApiException && e.isUnauthorized -> "登录已过期，请重新登录"
        e is ApiException && e.status == 413 -> "一次要同步的内容太多"
        e is ApiException && e.status >= 500 -> "服务端出错了，稍后再试"
        /*
         * 4xx 用服务端自己的说法。
         *
         * 服务端的错误体是 { code, message }，message 是写给用户看的（「密码错误」
         * 「账号已存在」），比「请求被拒绝（400）」有用得多 —— 这条链路不能一刀切。
         */
        e is ApiException && e.status >= 400 ->
            e.message.takeIf { it.isNotBlank() } ?: "请求被服务端拒绝（${e.status}）"
        /*
         * 本地校验抛的异常，message 本身就是给用户看的（「先贴一段文字」）。
         * 这类不能用通用话术盖掉。
         */
        e is IllegalArgumentException -> e.message?.takeIf { it.isNotBlank() } ?: "输入不完整"
        e is IOException -> "网络不通，稍后再试"
        else -> "出错了（${e.javaClass.simpleName}）"
    }
}