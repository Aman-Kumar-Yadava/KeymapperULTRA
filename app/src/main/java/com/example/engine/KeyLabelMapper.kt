package com.example.engine

import android.view.KeyEvent
import android.view.MotionEvent

object KeyLabelMapper {
    const val CODE_MOUSE_LEFT = -1
    const val CODE_MOUSE_RIGHT = -2
    const val CODE_MOUSE_MIDDLE = -3
    const val CODE_SCROLL_UP = -4
    const val CODE_SCROLL_DOWN = -5
    const val CODE_MOUSE_SIDE_1 = -6
    const val CODE_MOUSE_SIDE_2 = -7
    const val CODE_MOUSE_MOVE = -8

    fun labelForKeyCode(keyCode: Int): String = when (keyCode) {
        CODE_MOUSE_LEFT -> "Mouse-L"
        CODE_MOUSE_RIGHT -> "Mouse-R"
        CODE_MOUSE_MIDDLE -> "Mouse-M"
        CODE_SCROLL_UP -> "Scroll-U"
        CODE_SCROLL_DOWN -> "Scroll-D"
        CODE_MOUSE_SIDE_1 -> "Mouse-4"
        CODE_MOUSE_SIDE_2 -> "Mouse-5"
        CODE_MOUSE_MOVE -> "Mouse-Move"
        KeyEvent.KEYCODE_CTRL_LEFT -> "L-Ctrl"
        KeyEvent.KEYCODE_CTRL_RIGHT -> "R-Ctrl"
        KeyEvent.KEYCODE_ALT_LEFT -> "L-Alt"
        KeyEvent.KEYCODE_ALT_RIGHT -> "R-Alt"
        KeyEvent.KEYCODE_SHIFT_LEFT -> "L-Shift"
        KeyEvent.KEYCODE_SHIFT_RIGHT -> "R-Shift"
        KeyEvent.KEYCODE_SPACE -> "Space"
        KeyEvent.KEYCODE_ENTER -> "Return"
        KeyEvent.KEYCODE_ESCAPE -> "ESC"
        KeyEvent.KEYCODE_TAB -> "Tab"
        KeyEvent.KEYCODE_CAPS_LOCK -> "Caps"
        KeyEvent.KEYCODE_DEL -> "Bksp"
        KeyEvent.KEYCODE_GRAVE -> "~"
        KeyEvent.KEYCODE_DPAD_UP -> "Up"
        KeyEvent.KEYCODE_DPAD_DOWN -> "Down"
        KeyEvent.KEYCODE_DPAD_LEFT -> "Left"
        KeyEvent.KEYCODE_DPAD_RIGHT -> "Right"
        else -> {
            val raw = KeyEvent.keyCodeToString(keyCode)
            if (raw.startsWith("KEYCODE_")) {
                raw.removePrefix("KEYCODE_")
                    .replace("NUMPAD_", "N-")
                    .replace("_", "-")
                    .take(8)
            } else {
                raw.take(8)
            }
        }
    }

    fun codeFromMouseButton(buttonState: Int): Int? = when (buttonState) {
        MotionEvent.BUTTON_PRIMARY -> CODE_MOUSE_LEFT
        MotionEvent.BUTTON_SECONDARY -> CODE_MOUSE_RIGHT
        MotionEvent.BUTTON_TERTIARY -> CODE_MOUSE_MIDDLE
        MotionEvent.BUTTON_BACK -> CODE_MOUSE_SIDE_1
        MotionEvent.BUTTON_FORWARD -> CODE_MOUSE_SIDE_2
        else -> null
    }
}
