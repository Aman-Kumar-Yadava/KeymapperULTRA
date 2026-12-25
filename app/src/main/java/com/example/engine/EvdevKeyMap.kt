package com.example.engine

import android.view.KeyEvent

object EvdevKeyMap {
    private val nameToKeyCode: Map<String, Int> = mapOf(
        // Mouse buttons
        "BTN_LEFT" to KeyLabelMapper.CODE_MOUSE_LEFT,
        "BTN_RIGHT" to KeyLabelMapper.CODE_MOUSE_RIGHT,
        "BTN_MIDDLE" to KeyLabelMapper.CODE_MOUSE_MIDDLE,
        "BTN_SIDE" to KeyLabelMapper.CODE_MOUSE_SIDE_1,
        "BTN_EXTRA" to KeyLabelMapper.CODE_MOUSE_SIDE_2,
        // Letters
        "KEY_A" to KeyEvent.KEYCODE_A,
        "KEY_B" to KeyEvent.KEYCODE_B,
        "KEY_C" to KeyEvent.KEYCODE_C,
        "KEY_D" to KeyEvent.KEYCODE_D,
        "KEY_E" to KeyEvent.KEYCODE_E,
        "KEY_F" to KeyEvent.KEYCODE_F,
        "KEY_G" to KeyEvent.KEYCODE_G,
        "KEY_H" to KeyEvent.KEYCODE_H,
        "KEY_I" to KeyEvent.KEYCODE_I,
        "KEY_J" to KeyEvent.KEYCODE_J,
        "KEY_K" to KeyEvent.KEYCODE_K,
        "KEY_L" to KeyEvent.KEYCODE_L,
        "KEY_M" to KeyEvent.KEYCODE_M,
        "KEY_N" to KeyEvent.KEYCODE_N,
        "KEY_O" to KeyEvent.KEYCODE_O,
        "KEY_P" to KeyEvent.KEYCODE_P,
        "KEY_Q" to KeyEvent.KEYCODE_Q,
        "KEY_R" to KeyEvent.KEYCODE_R,
        "KEY_S" to KeyEvent.KEYCODE_S,
        "KEY_T" to KeyEvent.KEYCODE_T,
        "KEY_U" to KeyEvent.KEYCODE_U,
        "KEY_V" to KeyEvent.KEYCODE_V,
        "KEY_W" to KeyEvent.KEYCODE_W,
        "KEY_X" to KeyEvent.KEYCODE_X,
        "KEY_Y" to KeyEvent.KEYCODE_Y,
        "KEY_Z" to KeyEvent.KEYCODE_Z,
        // Numbers
        "KEY_0" to KeyEvent.KEYCODE_0,
        "KEY_1" to KeyEvent.KEYCODE_1,
        "KEY_2" to KeyEvent.KEYCODE_2,
        "KEY_3" to KeyEvent.KEYCODE_3,
        "KEY_4" to KeyEvent.KEYCODE_4,
        "KEY_5" to KeyEvent.KEYCODE_5,
        "KEY_6" to KeyEvent.KEYCODE_6,
        "KEY_7" to KeyEvent.KEYCODE_7,
        "KEY_8" to KeyEvent.KEYCODE_8,
        "KEY_9" to KeyEvent.KEYCODE_9,
        // Modifiers & special
        "KEY_SPACE" to KeyEvent.KEYCODE_SPACE,
        "KEY_ENTER" to KeyEvent.KEYCODE_ENTER,
        "KEY_KPENTER" to KeyEvent.KEYCODE_ENTER,
        "KEY_ESC" to KeyEvent.KEYCODE_ESCAPE,
        "KEY_TAB" to KeyEvent.KEYCODE_TAB,
        "KEY_BACKSPACE" to KeyEvent.KEYCODE_DEL,
        "KEY_CAPSLOCK" to KeyEvent.KEYCODE_CAPS_LOCK,
        "KEY_GRAVE" to KeyEvent.KEYCODE_GRAVE,
        "KEY_LEFTCTRL" to KeyEvent.KEYCODE_CTRL_LEFT,
        "KEY_RIGHTCTRL" to KeyEvent.KEYCODE_CTRL_RIGHT,
        "KEY_LEFTALT" to KeyEvent.KEYCODE_ALT_LEFT,
        "KEY_RIGHTALT" to KeyEvent.KEYCODE_ALT_RIGHT,
        "KEY_LEFTSHIFT" to KeyEvent.KEYCODE_SHIFT_LEFT,
        "KEY_RIGHTSHIFT" to KeyEvent.KEYCODE_SHIFT_RIGHT,
        // Arrows
        "KEY_UP" to KeyEvent.KEYCODE_DPAD_UP,
        "KEY_DOWN" to KeyEvent.KEYCODE_DPAD_DOWN,
        "KEY_LEFT" to KeyEvent.KEYCODE_DPAD_LEFT,
        "KEY_RIGHT" to KeyEvent.KEYCODE_DPAD_RIGHT,
        // Function keys
        "KEY_F1" to KeyEvent.KEYCODE_F1,
        "KEY_F2" to KeyEvent.KEYCODE_F2,
        "KEY_F3" to KeyEvent.KEYCODE_F3,
        "KEY_F4" to KeyEvent.KEYCODE_F4,
        "KEY_F5" to KeyEvent.KEYCODE_F5,
        "KEY_F6" to KeyEvent.KEYCODE_F6,
        "KEY_F7" to KeyEvent.KEYCODE_F7,
        "KEY_F8" to KeyEvent.KEYCODE_F8,
        "KEY_F9" to KeyEvent.KEYCODE_F9,
        "KEY_F10" to KeyEvent.KEYCODE_F10,
        "KEY_F11" to KeyEvent.KEYCODE_F11,
        "KEY_F12" to KeyEvent.KEYCODE_F12
    )

    fun keyCodeFromEvdevName(name: String): Int? = nameToKeyCode[name.trim()]
}
