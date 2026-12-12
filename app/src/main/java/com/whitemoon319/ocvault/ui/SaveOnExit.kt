package com.whitemoon319.ocvault.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Flush pending editor changes before backgrounding, or when navigation disposes the page. */
@Composable
internal fun SaveOnExit(itemId: String, save: () -> Unit) = key(itemId) {
    val owner = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(save)
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) latest()
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            latest()
        }
    }
}
