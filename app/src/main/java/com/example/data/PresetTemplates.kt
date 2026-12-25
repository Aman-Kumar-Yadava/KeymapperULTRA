package com.example.data

import android.view.KeyEvent
import com.example.data.model.ComponentType
import com.example.data.model.KeyNode
import com.example.data.model.MouseDisplayPosition
import com.example.data.model.NodeColorTag
import com.example.data.model.PresetTemplate
import com.example.data.model.TouchBehaviorType

object PresetTemplates {

    val freeFirePreset = PresetTemplate(
        id = "preset_free_fire",
        title = "Free Fire Tactical PC",
        gameLabel = "Free Fire / MAX / India",
        description = "Optimized battle royale layout with fast Gloo Wall, AWM quick-switch, smooth FPS view lock, and WASD sprint control.",
        keyCount = 16,
        recommendedFor = listOf("com.dts.freefireth", "com.dts.freefiremax", "com.dts.freefireindia"),
        accentTag = NodeColorTag.CYAN,
        nodes = listOf(
            KeyNode(
                componentType = ComponentType.JOYSTICK,
                label = "WASD",
                hotkeyLabel = "WASD",
                xRatio = 0.16f,
                yRatio = 0.72f,
                radiusDp = 42f,
                colorTag = NodeColorTag.CYAN
            ),
            KeyNode(
                componentType = ComponentType.FPS_VIEW,
                label = "View",
                hotkeyCode = -8,
                hotkeyLabel = "Mouse-Move",
                xRatio = 0.68f,
                yRatio = 0.44f,
                radiusDp = 30f,
                colorTag = NodeColorTag.INDIGO,
                switchMouseHotkey = "Mouse-M",
                resetViewHotkey = "Return",
                mouseDisplayPosition = MouseDisplayPosition.CENTER,
                sensitivityX = 104,
                sensitivityY = 118,
                switchedSensitivityX = 411,
                switchedSensitivityY = 412,
                pressDelayMs = 15,
                counterAcceleration = 6.0f,
                preventViewFreeze = true
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Fire",
                hotkeyCode = -1,
                hotkeyLabel = "Mouse-L",
                xRatio = 0.87f,
                yRatio = 0.70f,
                radiusDp = 28f,
                touchType = TouchBehaviorType.PRESS,
                colorTag = NodeColorTag.CYAN
            ),
            KeyNode(
                componentType = ComponentType.AIM_SCOPE,
                label = "Scope",
                hotkeyCode = -2,
                hotkeyLabel = "Mouse-R",
                xRatio = 0.92f,
                yRatio = 0.48f,
                radiusDp = 26f,
                touchType = TouchBehaviorType.HOLD,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Jump",
                hotkeyCode = KeyEvent.KEYCODE_SPACE,
                hotkeyLabel = "Space",
                xRatio = 0.93f,
                yRatio = 0.61f,
                radiusDp = 24f,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Crouch",
                hotkeyCode = KeyEvent.KEYCODE_C,
                hotkeyLabel = "C",
                xRatio = 0.86f,
                yRatio = 0.85f,
                radiusDp = 22f,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Prone",
                hotkeyCode = KeyEvent.KEYCODE_Z,
                hotkeyLabel = "Z",
                xRatio = 0.78f,
                yRatio = 0.87f,
                radiusDp = 22f,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Reload",
                hotkeyCode = KeyEvent.KEYCODE_R,
                hotkeyLabel = "R",
                xRatio = 0.83f,
                yRatio = 0.24f,
                radiusDp = 22f,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "GLOO",
                hotkeyCode = KeyEvent.KEYCODE_Q,
                hotkeyLabel = "Q",
                xRatio = 0.80f,
                yRatio = 0.50f,
                radiusDp = 24f,
                touchType = TouchBehaviorType.TAP,
                colorTag = NodeColorTag.MAGENTA
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Med",
                hotkeyCode = KeyEvent.KEYCODE_4,
                hotkeyLabel = "4",
                xRatio = 0.14f,
                yRatio = 0.42f,
                radiusDp = 22f,
                colorTag = NodeColorTag.EMERALD
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Bag",
                hotkeyCode = KeyEvent.KEYCODE_TAB,
                hotkeyLabel = "Tab",
                xRatio = 0.08f,
                yRatio = 0.62f,
                radiusDp = 22f,
                switchMouseDisplay = true,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Use",
                hotkeyCode = KeyEvent.KEYCODE_F,
                hotkeyLabel = "F",
                xRatio = 0.68f,
                yRatio = 0.62f,
                radiusDp = 22f,
                colorTag = NodeColorTag.AMBER
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Wep1",
                hotkeyCode = KeyEvent.KEYCODE_1,
                hotkeyLabel = "1",
                xRatio = 0.84f,
                yRatio = 0.12f,
                radiusDp = 22f,
                colorTag = NodeColorTag.MAGENTA
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Wep2",
                hotkeyCode = KeyEvent.KEYCODE_2,
                hotkeyLabel = "2",
                xRatio = 0.92f,
                yRatio = 0.12f,
                radiusDp = 22f,
                colorTag = NodeColorTag.MAGENTA
            ),
            KeyNode(
                componentType = ComponentType.MOUSE_SCROLL,
                label = "Scroll",
                hotkeyLabel = "Scroll-U/D",
                xRatio = 0.77f,
                yRatio = 0.12f,
                radiusDp = 22f,
                colorTag = NodeColorTag.CYAN
            ),
            KeyNode(
                componentType = ComponentType.MACRO,
                label = "SitGloo",
                hotkeyCode = KeyEvent.KEYCODE_E,
                hotkeyLabel = "E",
                xRatio = 0.74f,
                yRatio = 0.56f,
                radiusDp = 24f,
                colorTag = NodeColorTag.MAGENTA,
                macroStepsJson = """[{"type":"TAP","xRatio":0.86,"yRatio":0.85,"durationMs":40},{"type":"DELAY","durationMs":35},{"type":"TAP","xRatio":0.80,"yRatio":0.50,"durationMs":40},{"type":"DELAY","durationMs":30},{"type":"TAP","xRatio":0.87,"yRatio":0.70,"durationMs":60}]"""
            )
        )
    )

    val pubgPreset = PresetTemplate(
        id = "preset_pubg",
        title = "PUBG / BGMI Pro",
        gameLabel = "PUBG Mobile / BGMI",
        description = "Tactical lean-peek Q/E, vehicle exit, free-look Alt, dual fire triggers, and sniper scope sensitivity switching.",
        keyCount = 14,
        recommendedFor = listOf("com.tencent.ig", "com.pubg.imobile", "com.pubg.krmobile", "com.vng.pubgmobile"),
        accentTag = NodeColorTag.AMBER,
        nodes = listOf(
            KeyNode(
                componentType = ComponentType.JOYSTICK,
                label = "WASD",
                hotkeyLabel = "WASD",
                xRatio = 0.17f,
                yRatio = 0.74f,
                radiusDp = 42f,
                colorTag = NodeColorTag.CYAN
            ),
            KeyNode(
                componentType = ComponentType.FPS_VIEW,
                label = "View",
                hotkeyCode = -8,
                hotkeyLabel = "Mouse-Move",
                xRatio = 0.66f,
                yRatio = 0.45f,
                radiusDp = 30f,
                switchMouseHotkey = "L-Ctrl",
                sensitivityX = 95,
                sensitivityY = 105,
                switchedSensitivityX = 280,
                switchedSensitivityY = 280,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Fire",
                hotkeyCode = -1,
                hotkeyLabel = "Mouse-L",
                xRatio = 0.85f,
                yRatio = 0.68f,
                radiusDp = 28f,
                colorTag = NodeColorTag.CYAN
            ),
            KeyNode(
                componentType = ComponentType.AIM_SCOPE,
                label = "ADS",
                hotkeyCode = -2,
                hotkeyLabel = "Mouse-R",
                xRatio = 0.92f,
                yRatio = 0.46f,
                radiusDp = 26f,
                touchType = TouchBehaviorType.HOLD,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "PeekL",
                hotkeyCode = KeyEvent.KEYCODE_Q,
                hotkeyLabel = "Q",
                xRatio = 0.19f,
                yRatio = 0.36f,
                radiusDp = 22f,
                colorTag = NodeColorTag.AMBER
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "PeekR",
                hotkeyCode = KeyEvent.KEYCODE_E,
                hotkeyLabel = "E",
                xRatio = 0.27f,
                yRatio = 0.36f,
                radiusDp = 22f,
                colorTag = NodeColorTag.AMBER
            ),
            KeyNode(
                componentType = ComponentType.FREE_LOOK,
                label = "Eye",
                hotkeyCode = KeyEvent.KEYCODE_ALT_LEFT,
                hotkeyLabel = "L-Alt",
                xRatio = 0.78f,
                yRatio = 0.28f,
                radiusDp = 22f,
                colorTag = NodeColorTag.CYAN
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Jump",
                hotkeyCode = KeyEvent.KEYCODE_SPACE,
                hotkeyLabel = "Space",
                xRatio = 0.93f,
                yRatio = 0.64f,
                radiusDp = 24f,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Crouch",
                hotkeyCode = KeyEvent.KEYCODE_C,
                hotkeyLabel = "C",
                xRatio = 0.85f,
                yRatio = 0.85f,
                radiusDp = 22f,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Prone",
                hotkeyCode = KeyEvent.KEYCODE_Z,
                hotkeyLabel = "Z",
                xRatio = 0.92f,
                yRatio = 0.85f,
                radiusDp = 22f,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Reload",
                hotkeyCode = KeyEvent.KEYCODE_R,
                hotkeyLabel = "R",
                xRatio = 0.76f,
                yRatio = 0.85f,
                radiusDp = 22f,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Door",
                hotkeyCode = KeyEvent.KEYCODE_F,
                hotkeyLabel = "F",
                xRatio = 0.66f,
                yRatio = 0.62f,
                radiusDp = 22f,
                colorTag = NodeColorTag.EMERALD
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Bag",
                hotkeyCode = KeyEvent.KEYCODE_TAB,
                hotkeyLabel = "Tab",
                xRatio = 0.08f,
                yRatio = 0.82f,
                radiusDp = 22f,
                switchMouseDisplay = true,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Map",
                hotkeyCode = KeyEvent.KEYCODE_M,
                hotkeyLabel = "M",
                xRatio = 0.90f,
                yRatio = 0.14f,
                radiusDp = 22f,
                switchMouseDisplay = true,
                colorTag = NodeColorTag.INDIGO
            )
        )
    )

    val codPreset = PresetTemplate(
        id = "preset_codm",
        title = "Call of Duty: Mobile",
        gameLabel = "COD Mobile",
        description = "Fast multiplayer & BR setup with instant slide-cancel, scorestreaks 1-2-3, quick grenade, and hip-fire toggle.",
        keyCount = 12,
        recommendedFor = listOf("com.activision.callofduty.shooter", "com.garena.game.codm"),
        accentTag = NodeColorTag.MAGENTA,
        nodes = listOf(
            KeyNode(
                componentType = ComponentType.JOYSTICK,
                label = "WASD",
                hotkeyLabel = "WASD",
                xRatio = 0.15f,
                yRatio = 0.74f,
                radiusDp = 42f,
                colorTag = NodeColorTag.CYAN
            ),
            KeyNode(
                componentType = ComponentType.FPS_VIEW,
                label = "View",
                hotkeyCode = -8,
                hotkeyLabel = "Mouse-Move",
                xRatio = 0.67f,
                yRatio = 0.44f,
                radiusDp = 30f,
                switchMouseHotkey = "Mouse-M",
                sensitivityX = 112,
                sensitivityY = 112,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Fire",
                hotkeyCode = -1,
                hotkeyLabel = "Mouse-L",
                xRatio = 0.84f,
                yRatio = 0.70f,
                radiusDp = 28f,
                colorTag = NodeColorTag.CYAN
            ),
            KeyNode(
                componentType = ComponentType.AIM_SCOPE,
                label = "ADS",
                hotkeyCode = -2,
                hotkeyLabel = "Mouse-R",
                xRatio = 0.91f,
                yRatio = 0.50f,
                radiusDp = 26f,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Jump",
                hotkeyCode = KeyEvent.KEYCODE_SPACE,
                hotkeyLabel = "Space",
                xRatio = 0.93f,
                yRatio = 0.64f,
                radiusDp = 24f,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Slide",
                hotkeyCode = KeyEvent.KEYCODE_C,
                hotkeyLabel = "C",
                xRatio = 0.88f,
                yRatio = 0.85f,
                radiusDp = 22f,
                colorTag = NodeColorTag.MAGENTA
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Reload",
                hotkeyCode = KeyEvent.KEYCODE_R,
                hotkeyLabel = "R",
                xRatio = 0.76f,
                yRatio = 0.86f,
                radiusDp = 22f,
                colorTag = NodeColorTag.INDIGO
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Nade",
                hotkeyCode = KeyEvent.KEYCODE_G,
                hotkeyLabel = "G",
                xRatio = 0.67f,
                yRatio = 0.85f,
                radiusDp = 22f,
                colorTag = NodeColorTag.AMBER
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Skill",
                hotkeyCode = KeyEvent.KEYCODE_Q,
                hotkeyLabel = "Q",
                xRatio = 0.80f,
                yRatio = 0.45f,
                radiusDp = 22f,
                colorTag = NodeColorTag.MAGENTA
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Streak1",
                hotkeyCode = KeyEvent.KEYCODE_1,
                hotkeyLabel = "1",
                xRatio = 0.14f,
                yRatio = 0.36f,
                radiusDp = 20f,
                colorTag = NodeColorTag.EMERALD
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Streak2",
                hotkeyCode = KeyEvent.KEYCODE_2,
                hotkeyLabel = "2",
                xRatio = 0.21f,
                yRatio = 0.36f,
                radiusDp = 20f,
                colorTag = NodeColorTag.EMERALD
            ),
            KeyNode(
                componentType = ComponentType.TOUCH,
                label = "Streak3",
                hotkeyCode = KeyEvent.KEYCODE_3,
                hotkeyLabel = "3",
                xRatio = 0.28f,
                yRatio = 0.36f,
                radiusDp = 20f,
                colorTag = NodeColorTag.EMERALD
            )
        )
    )

    val allTemplates = listOf(freeFirePreset, pubgPreset, codPreset)

    fun bestTemplateForPackage(packageName: String): PresetTemplate {
        val pkg = packageName.lowercase()
        return when {
            pkg.contains("pubg") || pkg.contains("tencent.ig") || pkg.contains("bgmi") -> pubgPreset
            pkg.contains("callofduty") || pkg.contains("codm") -> codPreset
            pkg.contains("freefire") -> freeFirePreset
            else -> freeFirePreset
        }
    }
}
