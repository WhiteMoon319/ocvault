package com.whitemoon319.ocvault.data

import android.app.Application
import android.os.Build
import android.util.Log
import com.whitemoon319.ocvault.data.auth.HttpAuthProvider
import com.whitemoon319.ocvault.data.net.CrashReportDto
import com.whitemoon319.ocvault.data.net.OcApi
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 崩溃落盘 + 下次启动补交。
 *
 * ── 为什么不引 Firebase / Sentry ────────────────────────────────
 *
 * 这个项目只有一个后端、一个作者，而崩溃本身是低频事件。为一个低频事件引一个
 * 第三方 SDK（连带它的初始化、它的隐私声明、它和国内网络的连通性），换来的
 * 只是「能在别人家的面板上看堆栈」—— 而这里自己的后端已经在手边。
 *
 * ── 为什么必须落盘、不能当场发 ──────────────────────────────────
 *
 * 崩溃发生时进程正在死：主线程已经挂了，网络栈可能在任意状态，OkHttp 的请求
 * 大概率发不出去。**当场发是把最不该省的一步依赖在最不可靠的时刻**。
 * 所以这里只做一件事：写文件（同步、几毫秒、失败也无所谓），发送留给下次启动。
 *
 * ── 为什么一定要把异常交还给上一个 handler ──────────────────────
 *
 * `setDefaultUncaughtExceptionHandler` 是**覆盖**，不是链式。如果这里吞掉异常
 * 不往下传，系统就不会认为进程崩了 —— 不弹「已停止运行」、不写 logcat 的
 * FATAL、也不会被 Play 或其他安装器记录。用户看到的是「点一下图标闪退，什么
 * 提示都没有」，比崩溃本身更难查。所以写完之后必须 `prev?.uncaughtException()`。
 */
object CrashReporter {

    private const val DIR = "crash"

    /** 堆栈最多留 16k。超过这个长度的部分没有诊断价值，只会把请求体撑大 */
    private const val MAX_STACK = 16_000

    /**
     * 最多留几份。
     *
     * 5 份够看出「是不是同一个崩在反复发生」；再多就只是占空间 —— 崩溃循环时
     * 每次启动都会写一份，没有上限的话用户手机上会攒出几百个小文件。
     */
    private const val KEEP = 5

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Volatile
    private var installed = false

    /**
     * 装上 handler。重复调用无害（第二次直接返回）。
     *
     * 必须在 `Application.onCreate` 里调，且要在任何可能崩的初始化**之前** ——
     * 晚于它崩的，就抓不到了。
     */
    fun install(app: Application) {
        if (installed) return
        installed = true
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            /* 落盘本身也可能失败（磁盘满、目录不可写），绝不能让它盖住原始崩溃 */
            runCatching { write(app, thread, error) }
                .onFailure { Log.w("CrashReporter", "落盘失败：${it.message}") }
            prev?.uncaughtException(thread, error)
        }
    }

    private fun write(app: Application, thread: Thread, error: Throwable) {
        val dir = File(app.filesDir, DIR)
        if (!dir.exists() && !dir.mkdirs()) return
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())
        val report = CrashReportDto(
            app = app.packageName,
            version = versionOf(app),
            android = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
            device = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            thread = thread.name,
            message = "${error.javaClass.name}: ${error.message.orEmpty()}".take(500),
            /* getStackTraceString 会把 cause 链也展开成文本，比手拼完整 */
            stack = Log.getStackTraceString(error).take(MAX_STACK),
            at = System.currentTimeMillis(),
        )
        val tmp = File.createTempFile("crash-$stamp-", ".tmp", dir)
        try {
            tmp.writeText(json.encodeToString(CrashReportDto.serializer(), report))
            check(tmp.renameTo(File(dir, tmp.nameWithoutExtension + ".json")))
        } finally {
            tmp.delete()
        }
        prune(dir)
    }

    /** 只留最新的 [KEEP] 份。按文件名排就是按时间排（时间戳是定长大端格式） */
    private fun prune(dir: File) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return
        if (files.size <= KEEP) return
        files.sortedBy { it.name }.dropLast(KEEP).forEach { runCatching { it.delete() } }
    }

    /**
     * 把攒下的崩溃补交给服务端。
     *
     * 三个前提缺一不可，缺了就**什么都不做、文件留着**：
     *  1. 已登录（接口要 token；本地模拟身份没有 token 可言）
     *  2. 有网络（靠调用处的异常兜住，失败就 return false）
     *  3. 服务端收下了（返回 true 才删文件）
     *
     * 第 3 条是关键：删文件的依据必须是「服务端确认收到」，而不是「我发过了」。
     * 后者在超时、断网、429 时都会误删 —— 那这次崩溃就等于没发生。
     *
     * @return 成功补交的条数
     */
    suspend fun flush(app: Application, auth: HttpAuthProvider): Int {
        val session = auth.current() ?: return 0
        if (session.mock) return 0
        val dir = File(app.filesDir, DIR)
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return 0
        if (files.isEmpty()) return 0
        var sent = 0
        for (f in files.sortedBy { it.name }) {
            val report = runCatching {
                json.decodeFromString(CrashReportDto.serializer(), f.readText())
            }.getOrNull()
            /* 读坏了（写到一半被杀）就删掉，留着也发不出去，只会每轮启动重试一次 */
            if (report == null) {
                runCatching { f.delete() }
                continue
            }
            if (OcApi.reportCrash(session.token, report)) {
                runCatching { f.delete() }
                sent++
            } else {
                /*
                 * 一条发不出去，后面就不必再试了 —— 几乎总是同一个原因
                 * （断网 / 401 / 429），继续打只会把 429 打得更久。
                 */
                break
            }
        }
        return sent
    }

    private fun versionOf(app: Application): String = runCatching {
        app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")
}