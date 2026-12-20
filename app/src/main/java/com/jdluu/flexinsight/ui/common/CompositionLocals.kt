package com.jdluu.flexinsight.ui.common

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf

val LocalSnackbarHostState = compositionLocalOf<SnackbarHostState> {
    error("No SnackbarHostState provided")
}

/** Tracks active sensitive-screen callers so FLAG_SECURE stays enabled while any screen needs it. */
class SecureWindowController(
    private val onSecureChanged: (Boolean) -> Unit
) {
    private var activeCount = 0

    fun acquire() {
        activeCount++
        if (activeCount == 1) {
            onSecureChanged(true)
        }
    }

    fun release() {
        if (activeCount > 0) {
            activeCount--
            if (activeCount == 0) {
                onSecureChanged(false)
            }
        }
    }
}

val LocalSecureWindowController = staticCompositionLocalOf<SecureWindowController?> { null }

/** Keeps FLAG_SECURE active on the host window while [enabled] is true and this composable is mounted. */
@Composable
fun SecureScreenEffect(enabled: Boolean = true) {
    val controller = LocalSecureWindowController.current
    DisposableEffect(controller, enabled) {
        if (enabled && controller != null) {
            controller.acquire()
            onDispose { controller.release() }
        } else {
            onDispose { }
        }
    }
}
