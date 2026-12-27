package com.whitemoon319.ocvault.data.update

import android.content.SharedPreferences
import androidx.core.content.edit
import com.whitemoon319.ocvault.BuildConfig

/** Kept out of synced settings. A failed attempt also consumes the daily check across restarts. */
internal class UpdateSchedule(private val prefs: SharedPreferences) {
    var enabled: Boolean
        get() = prefs.getBoolean("auto", !BuildConfig.DEBUG && stableName.matches(BuildConfig.VERSION_NAME))
        set(value) = prefs.edit { putBoolean("auto", value) }
    val skipped get() = prefs.getInt("skip", 0)

    // KTX edit(commit = true) discards the Boolean. Do not request an update if the timestamp could not be persisted.
    @android.annotation.SuppressLint("UseKtx")
    fun claim(now: Long): Boolean = synchronized(lock) {
        due(enabled, now, prefs.getLong("attempt", 0), prefs.getLong("later", 0)) &&
            prefs.edit().putLong("attempt", now).commit()
    }

    fun dismiss(code: Int, skip: Boolean, now: Long) = prefs.edit {
        if (skip) putInt("skip", code) else putLong("later", now)
    }

    private companion object { val lock = Any() }
}
