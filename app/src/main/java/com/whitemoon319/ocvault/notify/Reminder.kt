package com.whitemoon319.ocvault.notify

import androidx.core.content.edit
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.whitemoon319.ocvault.MainActivity
import com.whitemoon319.ocvault.R
import java.util.Calendar

/**
 * 每日提醒。
 *
 * ── 为什么用 AlarmManager 而不是 WorkManager ──────────────
 *
 * WorkManager 的周期任务最小间隔 15 分钟，而且**不保证准点**：系统会按
 * Doze、电量、使用频率把任务推迟，凌晨能推到几小时后。对「每天 21:00
 * 提醒你答题」这种需求，推迟 3 小时等于没提醒。
 *
 * `setAndAllowWhileIdle` 在 Doze 下仍会唤醒（代价是每 9 分钟最多一次），
 * 而且**不需要 `SCHEDULE_EXACT_ALARM` 权限**——那个权限在 Android 14 上
 * 默认不授予，还得引导用户去系统设置里手动打开，为一个每日提醒不值得。
 *
 * 所以：一次性闹钟 + 响完自己排下一天。多了一次重排，但换来不用申请任何
 * 特殊权限。
 *
 * ── 状态存在哪 ────────────────────────────────────────
 *
 * SharedPreferences，不是 Room。因为 [ReminderReceiver] 收到广播时进程
 * 可能是冷启动，onReceive 只有约 10 秒预算，开数据库（要建协程、要等
 * Room 初始化）既慢又容易超时。这里要读的只是「开没开」和「几点」，两个
 * 原始类型，SharedPreferences 是唯一合理的选择。
 */
object Reminder {

    private const val PREFS = "oc_reminder"
    private const val KEY_ON = "on"
    private const val KEY_HOUR = "hour"
    private const val KEY_MINUTE = "minute"

    private const val REQ_ALARM = 4401
    private const val REQ_NOTIFY = 4402

    const val ACTION_FIRE = "com.whitemoon319.ocvault.action.DAILY_REMIND"
    const val CHANNEL_ID = "daily_question"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 建通知渠道。Android 8 以下没有渠道概念，直接跳过 */
    fun ensureChannel(ctx: Context) {
        val mgr = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (mgr.getNotificationChannel(CHANNEL_ID) != null) return
        val ch = NotificationChannel(
            CHANNEL_ID,
            ctx.getString(R.string.daily_channel),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = ctx.getString(R.string.daily_channel_description)
            setShowBadge(true)
        }
        mgr.createNotificationChannel(ch)
    }

    /** 开关或时间变了，都走这里。这是唯一会写 SharedPreferences 的入口 */
    fun applySettings(ctx: Context, enabled: Boolean, hour: Int, minute: Int = 0) {
        prefs(ctx).edit {
            putBoolean(KEY_ON, enabled)
            putInt(KEY_HOUR, hour.coerceIn(0, 23))
            putInt(KEY_MINUTE, minute.coerceIn(0, 59))
        }
        rescheduleIfEnabled(ctx)
    }

    fun permitted(ctx: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        val manager = ctx.getSystemService(NotificationManager::class.java) ?: return false
        return manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    /**
     * 补排。
     *
     * 闹钟会被系统清掉：重启、应用被强制停止、应用更新。所以每次进程启动
     * 和收到 BOOT_COMPLETED 都要重新排一遍，否则「开了但从来不响」——
     * 这比没做这个功能更糟。
     */
    fun rescheduleIfEnabled(ctx: Context) {
        ensureChannel(ctx)
        if (prefs(ctx).getBoolean(KEY_ON, false) && permitted(ctx)) schedule(ctx) else cancel(ctx)
    }

    fun cancel(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(alarmIntent(ctx))
    }

    private fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val hour = prefs(ctx).getInt(KEY_HOUR, 21)
        val minute = prefs(ctx).getInt(KEY_MINUTE, 0)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTrigger(hour, minute), alarmIntent(ctx))
    }

    /** 下一个提醒时刻，今天这个点已经过了就排明天。 */
    private fun nextTrigger(hour: Int, minute: Int): Long {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (target.timeInMillis <= now.timeInMillis) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        return target.timeInMillis
    }

    private fun alarmIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_FIRE)
        return PendingIntent.getBroadcast(
            ctx,
            REQ_ALARM,
            i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * 发通知。
     *
     * 没有 POST_NOTIFICATIONS 权限时系统会静默丢弃，不抛异常——所以这里
     * 即使 runCatching 了也不会拿到反馈。权限问题必须在设置开关那里处理，
     * 不能指望这里兜底。
     */
    fun showNotification(ctx: Context) {
        if (!prefs(ctx).getBoolean(KEY_ON, false) || !permitted(ctx)) return
        ensureChannel(ctx)
        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            ctx,
            REQ_NOTIFY,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_remind)
            .setContentTitle(ctx.getString(R.string.daily_title))
            .setContentText(ctx.getString(R.string.daily_body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(REQ_NOTIFY, n)
        } catch (_: SecurityException) {
            // 通知权限可在闹钟触发前被撤销。
        }
    }
}

/**
 * 闹钟到点、开机、应用被更新。
 *
 * 刻意保持极简：不碰数据库、不启协程、不做网络。onReceive 只有约 10 秒，
 * 而且这时候进程可能是冷的。
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            // 重启 / 应用更新后闹钟会被系统清掉，补排
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> Reminder.rescheduleIfEnabled(ctx)

            Reminder.ACTION_FIRE -> {
                Reminder.showNotification(ctx)
                // 一次性闹钟，响完自己排下一天
                Reminder.rescheduleIfEnabled(ctx)
            }
        }
    }
}
