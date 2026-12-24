package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import com.whitemoon319.ocvault.data.roleplay.Casting
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest

/** Store small form values, never the archive or a complete conversation. */
@Composable
internal inline fun <reified T> formValue(crossinline initial: () -> T): MutableState<T> =
    rememberSaveable(saver = Saver<MutableState<T>, String>(
        save = { Json.encodeToString(it.value) },
        restore = { raw -> runCatching { mutableStateOf(Json.decodeFromString<T>(raw)) }.getOrNull() },
    )) { mutableStateOf(initial()) }

internal fun formDigest(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

// Indices are safe only for the exact ordered candidates, permissions and time boundary.
internal fun Casting.grantKey() = formDigest(Json.encodeToString(this))
