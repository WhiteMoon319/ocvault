package com.whitemoon319.ocvault.ui.theme.design

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DesignLanguage {
    Shujian, Miuix;

    companion object {
        fun fromStorage(raw: String?) = entries.find { it.name == raw } ?: Shujian
    }
}

/** Only applies while the paper theme is active. */
data class PaperSettings(
    val plain: Boolean = false,
    val stationary: Boolean = false,
    val reducedMotion: Boolean = false,
    val useCoverColor: Boolean = true,
)

object Design {
    private val selected = MutableStateFlow(DesignLanguage.Shujian)
    private val options = MutableStateFlow(PaperSettings())
    val language = selected.asStateFlow()
    val paper = options.asStateFlow()

    private fun storage(context: Context) = context.getSharedPreferences("oc_design", Context.MODE_PRIVATE)

    fun attach(ctx: Context) {
        val prefs = storage(ctx)
        val old = prefs.all["language"]
        selected.value = DesignLanguage.fromStorage(old as? String)
        if (old == "Material3") prefs.edit { putString("language", selected.value.name) }
        options.value = PaperSettings(
            plain = prefs.getBoolean("paper.plain", false),
            stationary = prefs.getBoolean("paper.stationary", false),
            reducedMotion = prefs.getBoolean("paper.reduced", false),
            useCoverColor = prefs.getBoolean("paper.tint", true),
        )
    }

    fun setLanguage(ctx: Context, value: DesignLanguage) {
        storage(ctx).edit { putString("language", value.name) }
        selected.value = value
    }

    fun updatePaper(context: Context, change: PaperSettings.() -> PaperSettings) {
        val next = options.value.change()
        storage(context).edit {
            putBoolean("paper.plain", next.plain)
            putBoolean("paper.stationary", next.stationary)
            putBoolean("paper.reduced", next.reducedMotion)
            putBoolean("paper.tint", next.useCoverColor)
        }
        options.value = next
    }
}
