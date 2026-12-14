package com.whitemoon319.ocvault.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Main-thread editor state. A callback belongs to the request that produced it. */
internal class EditorTasks<K, V : Any> {
    private val entries = MutableStateFlow(emptyMap<K, V>())
    val states = entries.asStateFlow()

    fun put(key: K, value: V?) {
        entries.value = if (value == null) entries.value - key else entries.value + (key to value)
    }

    fun replace(key: K, expected: V, value: V?): Boolean {
        if (entries.value[key] !== expected) return false
        put(key, value)
        return true
    }
}
