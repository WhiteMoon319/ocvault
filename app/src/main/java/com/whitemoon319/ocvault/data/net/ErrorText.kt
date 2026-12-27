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
    if (e is com.whitemoon319.ocvault.data.auth.CredentialFailure) {
        return "本机登录信息暂不可用，请在设置的账号分区重试。离线档案仍可使用。"
    }
    Log.w("OcError", "原始错误", e)

    /*
     * ApiException 优先用它自己的 message。
     *
     * ── 这里踩过一次坑 ────────────────────────────────────
     *
     * 一开始我按状态码分类，把 401 一律翻成「登录已过期，请重新登录」。
     * 结果**登录接口密码错了也返回 401**，用户输错密码看到的是「登录已过期」——
     * 他以为自己被踢下线了，于是反复重登，越登越乱。
     *
     * 服务端那几条 message 本来就是写给用户看的：
     *   401 「请先登录」/「登录已失效，请重新登录」/「用户名或密码不正确」
     *   4xx 「密码强度不够」「账号已存在」
     * 按状态码重写只会把这层信息抹掉。所以顺序反过来：**先信服务端，再兜底**。
     */
    if (e is ApiException) {
        val fromServer = e.message.takeIf { it.isNotBlank() && it != e.code }
        return fromServer ?: when {
            e.status >= 500 -> "服务端出错了，稍后再试"
            e.isUnauthorized -> "登录已失效，请重新登录"
            e.status == 413 -> "一次要同步的内容太多"
            else -> "请求被服务端拒绝（${e.status}）"
        }
    }

    return when {
        /*
         * 本地校验抛的异常，message 本身就是给用户看的（「先贴一段文字」）。
         * 这类不能用通用话术盖掉。
         */
        e is IllegalArgumentException -> e.message?.takeIf { it.isNotBlank() } ?: "输入不完整"
        e is IOException -> "网络不通，稍后再试"
        else -> "出错了（${e.javaClass.simpleName}）"
    }
}