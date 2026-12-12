package com.whitemoon319.ocvault.ui.article

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.text.input.TextFieldValue

/** Group consecutive typing. A replacement or AI edit always has its own undo step. */
internal class BodyHistory {
    private val past = mutableStateListOf<TextFieldValue>()
    private val future = mutableStateListOf<TextFieldValue>()
    private var lastTyped: Long? = null
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    fun record(before: TextFieldValue, after: TextFieldValue, typedAt: Long? = null) {
        if (before.text == after.text) {
            if (before.selection != after.selection) lastTyped = null
            return
        }
        val last = lastTyped
        if (typedAt == null || last == null || typedAt - last !in 0L..750L) {
            past.add(before.copy(composition = null))
            while (past.size > 1 && (past.size > 30 || past.sumOf { it.text.length.toLong() } > 1_000_000L)) {
                past.removeAt(0)
            }
        }
        lastTyped = typedAt
        future.clear()
    }

    fun undo(current: TextFieldValue): TextFieldValue {
        if (!canUndo) return current
        future.add(current.copy(composition = null))
        lastTyped = null
        return past.removeAt(past.lastIndex)
    }

    fun redo(current: TextFieldValue): TextFieldValue {
        if (!canRedo) return current
        past.add(current.copy(composition = null))
        lastTyped = null
        return future.removeAt(future.lastIndex)
    }
}
