package com.example.data

import com.example.data.model.ComponentType
import com.example.data.model.KeyNode
import com.example.data.model.KeymapProfile
import com.example.data.model.MouseDisplayPosition
import com.example.data.model.NodeColorTag
import com.example.data.model.SensitivitySwitchMode
import com.example.data.model.TouchBehaviorType
import org.json.JSONArray
import org.json.JSONObject

object ProfileSerializer {

    fun exportToJson(profile: KeymapProfile): String {
        val root = JSONObject()
        root.put("schema", "keyforge_profile_v3")
        root.put("name", profile.name)
        root.put("gamePackageName", profile.gamePackageName)
        root.put("description", profile.description)
        root.put("overlayOpacity", profile.overlayOpacity.toDouble())
        root.put("showKeyLabels", profile.showKeyLabels)

        val nodesArray = JSONArray()
        profile.nodes.forEach { n ->
            val obj = JSONObject()
            obj.put("componentType", n.componentType.name)
            obj.put("label", n.label)
            obj.put("hotkeyCode", n.hotkeyCode)
            obj.put("hotkeyLabel", n.hotkeyLabel)
            obj.put("xRatio", n.xRatio.toDouble())
            obj.put("yRatio", n.yRatio.toDouble())
            obj.put("endXRatio", n.endXRatio.toDouble())
            obj.put("endYRatio", n.endYRatio.toDouble())
            obj.put("radiusDp", n.radiusDp.toDouble())
            obj.put("enabled", n.enabled)
            obj.put("nodeOpacity", n.nodeOpacity.toDouble())
            obj.put("touchType", n.touchType.name)
            obj.put("crazyTapCps", n.crazyTapCps)
            obj.put("loopIntervalMs", n.loopIntervalMs)
            obj.put("loopTapDurationMs", n.loopTapDurationMs)
            obj.put("loopMaxDurationMs", n.loopMaxDurationMs)
            obj.put("resetViewFinger", n.resetViewFinger)
            obj.put("resetJoystick", n.resetJoystick)
            obj.put("switchMouseDisplay", n.switchMouseDisplay)
            obj.put("colorTag", n.colorTag.name)
            obj.put("switchMouseHotkey", n.switchMouseHotkey)
            obj.put("resetViewHotkey", n.resetViewHotkey)
            obj.put("mouseDisplayPosition", n.mouseDisplayPosition.name)
            obj.put("customViewFrame", n.customViewFrame)
            obj.put("viewFrameLeft", n.viewFrameLeft.toDouble())
            obj.put("viewFrameTop", n.viewFrameTop.toDouble())
            obj.put("viewFrameRight", n.viewFrameRight.toDouble())
            obj.put("viewFrameBottom", n.viewFrameBottom.toDouble())
            obj.put("sensitivityX", n.sensitivityX)
            obj.put("sensitivityY", n.sensitivityY)
            obj.put("linkSensitivity", n.linkSensitivity)
            obj.put("switchSensitivityHotkey", n.switchSensitivityHotkey)
            obj.put("switchSensitivityMode", n.switchSensitivityMode.name)
            obj.put("switchedSensitivityX", n.switchedSensitivityX)
            obj.put("switchedSensitivityY", n.switchedSensitivityY)
            obj.put("onlyReleaseAtEdge", n.onlyReleaseAtEdge)
            obj.put("releaseDelayMs", n.releaseDelayMs)
            obj.put("pressDelayMs", n.pressDelayMs)
            obj.put("mouseAcceleration", n.mouseAcceleration.toDouble())
            obj.put("counterAcceleration", n.counterAcceleration.toDouble())
            obj.put("preventViewFreeze", n.preventViewFreeze)
            obj.put("smoothAimCurve", n.smoothAimCurve)
            obj.put("swipeDurationMs", n.swipeDurationMs)
            obj.put("macroStepsJson", n.macroStepsJson)
            obj.put("configJson", n.configJson)
            nodesArray.put(obj)
        }
        root.put("nodes", nodesArray)
        return root.toString(2)
    }

    fun importFromJson(json: String, targetPackageName: String? = null): Result<KeymapProfile> {
        return runCatching {
            val root = JSONObject(json)
            val name = root.optString("name").ifBlank { "Imported Keymap" }
            val gamePkg = targetPackageName?.takeIf { it.isNotBlank() }
                ?: root.optString("gamePackageName").ifBlank { "com.unknown.game" }
            val description = root.optString("description", "Imported from KeyForge JSON")
            val opacity = root.optDouble("overlayOpacity", 0.72).toFloat().coerceIn(0.15f, 1.0f)
            val showLabels = root.optBoolean("showKeyLabels", true)

            val arr = root.getJSONArray("nodes")
            val nodes = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        KeyNode(
                            componentType = runCatching {
                                ComponentType.valueOf(o.optString("componentType", "TOUCH"))
                            }.getOrDefault(ComponentType.TOUCH),
                            label = o.optString("label", "K"),
                            hotkeyCode = o.optInt("hotkeyCode", 0),
                            hotkeyLabel = o.optString("hotkeyLabel", "Unset"),
                            xRatio = o.optDouble("xRatio", 0.5).toFloat().coerceIn(0.03f, 0.97f),
                            yRatio = o.optDouble("yRatio", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                            endXRatio = o.optDouble("endXRatio", 0.6).toFloat().coerceIn(0.03f, 0.97f),
                            endYRatio = o.optDouble("endYRatio", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                            radiusDp = o.optDouble("radiusDp", 24.0).toFloat().coerceIn(16f, 76f),
                            enabled = o.optBoolean("enabled", true),
                            nodeOpacity = o.optDouble("nodeOpacity", 1.0).toFloat().coerceIn(0.15f, 1.0f),
                            touchType = when (val raw = o.optString("touchType", "TAP")) {
                                "CRAZY_TAP" -> TouchBehaviorType.LOOP_TAP
                                else -> runCatching { TouchBehaviorType.valueOf(raw) }.getOrDefault(TouchBehaviorType.TAP)
                            },
                            crazyTapCps = o.optInt("crazyTapCps", 10).coerceIn(1, 30),
                            loopIntervalMs = o.optInt("loopIntervalMs", 80).coerceIn(15, 2000),
                            loopTapDurationMs = o.optInt("loopTapDurationMs", 35).coerceIn(10, 500),
                            loopMaxDurationMs = o.optInt("loopMaxDurationMs", 0).coerceIn(0, 15000),
                            resetViewFinger = o.optBoolean("resetViewFinger", false),
                            resetJoystick = o.optBoolean("resetJoystick", false),
                            switchMouseDisplay = o.optBoolean("switchMouseDisplay", false),
                            colorTag = runCatching {
                                NodeColorTag.valueOf(o.optString("colorTag", "INDIGO"))
                            }.getOrDefault(NodeColorTag.INDIGO),
                            switchMouseHotkey = o.optString("switchMouseHotkey", "Mouse-M"),
                            resetViewHotkey = o.optString("resetViewHotkey", "Return"),
                            mouseDisplayPosition = runCatching {
                                MouseDisplayPosition.valueOf(o.optString("mouseDisplayPosition", "CENTER"))
                            }.getOrDefault(MouseDisplayPosition.CENTER),
                            customViewFrame = o.optBoolean("customViewFrame", false),
                            viewFrameLeft = o.optDouble("viewFrameLeft", 0.53).toFloat().coerceIn(0.05f, 0.90f),
                            viewFrameTop = o.optDouble("viewFrameTop", 0.14).toFloat().coerceIn(0.05f, 0.85f),
                            viewFrameRight = o.optDouble("viewFrameRight", 0.95).toFloat().coerceIn(0.15f, 0.98f),
                            viewFrameBottom = o.optDouble("viewFrameBottom", 0.86).toFloat().coerceIn(0.20f, 0.98f),
                            sensitivityX = o.optInt("sensitivityX", 104).coerceIn(1, 1000),
                            sensitivityY = o.optInt("sensitivityY", 118).coerceIn(1, 1000),
                            linkSensitivity = o.optBoolean("linkSensitivity", false),
                            switchSensitivityHotkey = o.optString("switchSensitivityHotkey", ""),
                            switchSensitivityMode = runCatching {
                                SensitivitySwitchMode.valueOf(o.optString("switchSensitivityMode", "LONG_PRESS"))
                            }.getOrDefault(SensitivitySwitchMode.LONG_PRESS),
                            switchedSensitivityX = o.optInt("switchedSensitivityX", 411).coerceIn(1, 1000),
                            switchedSensitivityY = o.optInt("switchedSensitivityY", 412).coerceIn(1, 1000),
                            onlyReleaseAtEdge = o.optBoolean("onlyReleaseAtEdge", false),
                            releaseDelayMs = o.optInt("releaseDelayMs", 0).coerceIn(0, 500),
                            pressDelayMs = o.optInt("pressDelayMs", 15).coerceIn(0, 500),
                            mouseAcceleration = o.optDouble("mouseAcceleration", 0.0).toFloat().coerceIn(0f, 3.0f),
                            counterAcceleration = o.optDouble("counterAcceleration", 6.0).toFloat().coerceIn(0f, 15f),
                            preventViewFreeze = o.optBoolean("preventViewFreeze", false),
                            smoothAimCurve = o.optBoolean("smoothAimCurve", true),
                            swipeDurationMs = o.optInt("swipeDurationMs", 180).coerceIn(30, 1500),
                            macroStepsJson = o.optString("macroStepsJson", "[]"),
                            configJson = o.optString("configJson", "")
                        )
                    )
                }
            }
            KeymapProfile(
                gamePackageName = gamePkg,
                name = name,
                description = description,
                overlayOpacity = opacity,
                showKeyLabels = showLabels,
                nodes = nodes
            )
        }
    }
}
