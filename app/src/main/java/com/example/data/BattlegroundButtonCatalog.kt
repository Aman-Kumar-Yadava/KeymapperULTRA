package com.example.data

import android.view.KeyEvent
import com.example.data.model.BattlegroundButtonTemplate
import com.example.data.model.ButtonCategory
import com.example.data.model.ComponentType
import com.example.data.model.NodeColorTag
import com.example.data.model.TouchBehaviorType
import com.example.engine.KeyLabelMapper

object BattlegroundButtonCatalog {

    val items: List<BattlegroundButtonTemplate> = listOf(
        // MOVEMENT
        BattlegroundButtonTemplate("mov_wasd", "WASD Stick", ButtonCategory.MOVEMENT, ComponentType.JOYSTICK, 0, "WASD", TouchBehaviorType.PRESS, NodeColorTag.CYAN, 42f, 0.16f, 0.72f, "Virtual analog stick mapped to W/A/S/D"),
        BattlegroundButtonTemplate("mov_sprint", "Sprint Lock", ButtonCategory.MOVEMENT, ComponentType.TOUCH, KeyEvent.KEYCODE_SHIFT_LEFT, "L-Shift", TouchBehaviorType.HOLD, NodeColorTag.CYAN, 24f, 0.16f, 0.48f, "Toggle auto-sprint button"),
        BattlegroundButtonTemplate("mov_jump", "Jump", ButtonCategory.MOVEMENT, ComponentType.TOUCH, KeyEvent.KEYCODE_SPACE, "Space", TouchBehaviorType.TAP, NodeColorTag.INDIGO, 24f, 0.93f, 0.62f, "Jump / vault obstacle"),
        BattlegroundButtonTemplate("mov_crouch", "Crouch / Slide", ButtonCategory.MOVEMENT, ComponentType.TOUCH, KeyEvent.KEYCODE_C, "C", TouchBehaviorType.TAP, NodeColorTag.INDIGO, 22f, 0.86f, 0.84f, "Crouch or slide while sprinting"),
        BattlegroundButtonTemplate("mov_prone", "Prone", ButtonCategory.MOVEMENT, ComponentType.TOUCH, KeyEvent.KEYCODE_Z, "Z", TouchBehaviorType.TAP, NodeColorTag.INDIGO, 22f, 0.78f, 0.86f, "Go prone in grass or cover"),
        BattlegroundButtonTemplate("mov_peek_l", "Peek Left", ButtonCategory.MOVEMENT, ComponentType.TOUCH, KeyEvent.KEYCODE_Q, "Q", TouchBehaviorType.PRESS, NodeColorTag.AMBER, 22f, 0.20f, 0.36f, "Lean left to peek cover"),
        BattlegroundButtonTemplate("mov_peek_r", "Peek Right", ButtonCategory.MOVEMENT, ComponentType.TOUCH, KeyEvent.KEYCODE_E, "E", TouchBehaviorType.PRESS, NodeColorTag.AMBER, 22f, 0.28f, 0.36f, "Lean right to peek cover"),

        // AIM & VIEW
        BattlegroundButtonTemplate("aim_view", "FPS View", ButtonCategory.AIM_CAMERA, ComponentType.FPS_VIEW, KeyLabelMapper.CODE_MOUSE_MOVE, "Mouse-Move", TouchBehaviorType.HOLD, NodeColorTag.CYAN, 30f, 0.66f, 0.44f, "Hides cursor & turns mouse into 360 aim"),
        BattlegroundButtonTemplate("aim_eye", "Free Look", ButtonCategory.AIM_CAMERA, ComponentType.FREE_LOOK, KeyEvent.KEYCODE_ALT_LEFT, "L-Alt", TouchBehaviorType.PRESS, NodeColorTag.CYAN, 24f, 0.78f, 0.28f, "Drag the eye button without stopping"),
        BattlegroundButtonTemplate("aim_scope", "Scope / ADS", ButtonCategory.AIM_CAMERA, ComponentType.AIM_SCOPE, KeyLabelMapper.CODE_MOUSE_RIGHT, "Mouse-R", TouchBehaviorType.HOLD, NodeColorTag.INDIGO, 26f, 0.92f, 0.48f, "Open scope with switched sensitivity"),
        BattlegroundButtonTemplate("aim_pick", "Cursor Mode", ButtonCategory.AIM_CAMERA, ComponentType.MOUSE_PICK, KeyEvent.KEYCODE_GRAVE, "~", TouchBehaviorType.HOLD, NodeColorTag.EMERALD, 24f, 0.50f, 0.30f, "Switch between hidden aim & visible cursor"),

        // COMBAT
        BattlegroundButtonTemplate("cmb_fire_view", "Fire + View", ButtonCategory.COMBAT, ComponentType.FIRE_VIEW, KeyLabelMapper.CODE_MOUSE_LEFT, "Mouse-L", TouchBehaviorType.PRESS, NodeColorTag.AMBER, 30f, 0.85f, 0.70f, "Holds fire & drags camera seamlessly (takes over from View)"),
        BattlegroundButtonTemplate("cmb_fire", "Fire", ButtonCategory.COMBAT, ComponentType.TOUCH, KeyLabelMapper.CODE_MOUSE_LEFT, "Mouse-L", TouchBehaviorType.PRESS, NodeColorTag.CYAN, 28f, 0.85f, 0.70f, "Primary shoot trigger"),
        BattlegroundButtonTemplate("cmb_burst", "Rapid Fire", ButtonCategory.COMBAT, ComponentType.TOUCH, KeyLabelMapper.CODE_MOUSE_LEFT, "Mouse-L", TouchBehaviorType.LOOP_TAP, NodeColorTag.MAGENTA, 26f, 0.82f, 0.62f, "Loop Tap fire for DMR / pistols"),
        BattlegroundButtonTemplate("cmb_reload", "Reload", ButtonCategory.COMBAT, ComponentType.TOUCH, KeyEvent.KEYCODE_R, "R", TouchBehaviorType.TAP, NodeColorTag.INDIGO, 22f, 0.80f, 0.24f, "Reload current weapon"),
        BattlegroundButtonTemplate("cmb_wep1", "Weapon 1", ButtonCategory.COMBAT, ComponentType.TOUCH, KeyEvent.KEYCODE_1, "1", TouchBehaviorType.TAP, NodeColorTag.MAGENTA, 22f, 0.44f, 0.88f, "Switch to primary weapon slot"),
        BattlegroundButtonTemplate("cmb_wep2", "Weapon 2", ButtonCategory.COMBAT, ComponentType.TOUCH, KeyEvent.KEYCODE_2, "2", TouchBehaviorType.TAP, NodeColorTag.MAGENTA, 22f, 0.54f, 0.88f, "Switch to secondary weapon slot"),
        BattlegroundButtonTemplate("cmb_gloo", "Gloo / Nade", ButtonCategory.COMBAT, ComponentType.TOUCH, KeyEvent.KEYCODE_G, "G", TouchBehaviorType.TAP, NodeColorTag.MAGENTA, 24f, 0.78f, 0.52f, "Deploy Gloo Wall or throw grenade"),
        BattlegroundButtonTemplate("cmb_scroll", "Mouse Scroll", ButtonCategory.COMBAT, ComponentType.MOUSE_SCROLL, KeyLabelMapper.CODE_SCROLL_UP, "Scroll-U", TouchBehaviorType.TAP, NodeColorTag.AMBER, 22f, 0.74f, 0.16f, "Scroll wheel weapon switch or zoom"),

        // LOOT & UTILITY
        BattlegroundButtonTemplate("util_use", "Interact / Loot", ButtonCategory.LOOT_UTILITY, ComponentType.TOUCH, KeyEvent.KEYCODE_F, "F", TouchBehaviorType.TAP, NodeColorTag.EMERALD, 22f, 0.68f, 0.62f, "Pick loot, open doors, enter vehicle"),
        BattlegroundButtonTemplate("util_bag", "Backpack", ButtonCategory.LOOT_UTILITY, ComponentType.TOUCH, KeyEvent.KEYCODE_TAB, "Tab", TouchBehaviorType.TAP, NodeColorTag.INDIGO, 22f, 0.10f, 0.64f, "Open bag & show cursor automatically"),
        BattlegroundButtonTemplate("util_map", "Map", ButtonCategory.LOOT_UTILITY, ComponentType.TOUCH, KeyEvent.KEYCODE_M, "M", TouchBehaviorType.TAP, NodeColorTag.INDIGO, 22f, 0.90f, 0.14f, "Toggle tactical minimap"),
        BattlegroundButtonTemplate("util_heal", "Medkit / Heal", ButtonCategory.LOOT_UTILITY, ComponentType.TOUCH, KeyEvent.KEYCODE_4, "4", TouchBehaviorType.TAP, NodeColorTag.EMERALD, 22f, 0.16f, 0.38f, "Use healing item or shield"),
        BattlegroundButtonTemplate("util_revive", "Revive", ButtonCategory.LOOT_UTILITY, ComponentType.TOUCH, KeyEvent.KEYCODE_V, "V", TouchBehaviorType.PRESS, NodeColorTag.EMERALD, 22f, 0.72f, 0.42f, "Revive knocked teammate"),
        BattlegroundButtonTemplate("util_emote", "Emote", ButtonCategory.LOOT_UTILITY, ComponentType.TOUCH, KeyEvent.KEYCODE_B, "B", TouchBehaviorType.TAP, NodeColorTag.MAGENTA, 22f, 0.62f, 0.20f, "Trigger quick emote wheel"),

        // ADVANCED
        BattlegroundButtonTemplate("adv_touch", "Custom Touch", ButtonCategory.ADVANCED, ComponentType.TOUCH, 0, "Unset", TouchBehaviorType.TAP, NodeColorTag.INDIGO, 24f, 0.50f, 0.50f, "General single-point touch trigger"),
        BattlegroundButtonTemplate("adv_swipe", "Swipe Action", ButtonCategory.ADVANCED, ComponentType.SWIPE, 0, "Unset", TouchBehaviorType.TAP, NodeColorTag.AMBER, 24f, 0.42f, 0.50f, "Draggable swipe stripe with speed & sensitivity"),
        BattlegroundButtonTemplate("adv_macro", "Macro Combo", ButtonCategory.ADVANCED, ComponentType.MACRO, 0, "Unset", TouchBehaviorType.TAP, NodeColorTag.MAGENTA, 24f, 0.56f, 0.56f, "Multi-click & swipe combo with custom delays")
    )

    fun byCategory(category: ButtonCategory): List<BattlegroundButtonTemplate> =
        items.filter { it.category == category }
}
