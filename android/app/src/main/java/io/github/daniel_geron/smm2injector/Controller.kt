package io.github.daniel_geron.smm2injector

import android.view.KeyEvent
import android.view.ViewTreeObserver
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

/*
 * Controller support (e.g. the AYN Thor's built-in controls): the d-pad and left stick move the
 * game-style cursor between buttons, A selects, B goes back and L/R switch tabs.
 */

/**
 * True while the app is used with a controller or keyboard rather than touch. Then only the focused
 * item shows the cursor, so it's always clear what A will press.
 */
val LocalControllerMode = compositionLocalOf { false }

/** Provides [LocalControllerMode], following Android's touch mode. */
@Composable
fun ProvideControllerMode(content: @Composable () -> Unit) {
    val view = LocalView.current
    var controller by remember { mutableStateOf(!view.isInTouchMode) }
    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnTouchModeChangeListener { inTouchMode -> controller = !inTouchMode }
        view.viewTreeObserver.addOnTouchModeChangeListener(listener)
        onDispose { view.viewTreeObserver.removeOnTouchModeChangeListener(listener) }
    }
    CompositionLocalProvider(LocalControllerMode provides controller, content = content)
}

/**
 * Turns a controller's A into select (d-pad centre) and B into back. Most controllers are already
 * set up that way by Android, but not all of them.
 */
fun remapGamepadKey(event: KeyEvent): KeyEvent {
    val keyCode = when (event.keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_DPAD_CENTER
        KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BACK
        else -> return event
    }
    return KeyEvent(
        event.downTime, event.eventTime, event.action, keyCode, event.repeatCount,
        event.metaState, event.deviceId, event.scanCode, event.flags, event.source,
    )
}

/** Applies [remapGamepadKey] inside a dialog, which gets its keys in its own window. */
@Composable
fun DialogGamepadKeys() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.parent as? DialogWindowProvider)?.window
        val original = window?.callback
        if (window != null && original != null) window.callback = GamepadWindowCallback(original)
        onDispose { if (window != null && original != null) window.callback = original }
    }
}

private class GamepadWindowCallback(private val inner: Window.Callback) : Window.Callback by inner {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = inner.dispatchKeyEvent(remapGamepadKey(event))
}
