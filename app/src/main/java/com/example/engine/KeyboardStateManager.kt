package com.example.engine

import android.view.KeyEvent
import kotlin.math.sqrt

data class JoystickVector(
    val active: Boolean,
    val unitX: Float,
    val unitY: Float
)

data class KeyStateChange(
    val accepted: Boolean,
    val keyCode: Int,
    val isDown: Boolean,
    val isWasd: Boolean,
    val joystickVector: JoystickVector
)

/**
 * Pure-Kotlin centralized keyboard & WASD state manager.
 * Guarantees:
 *   - Repeated key-down events are ignored (no double triggers or dropped holds).
 *   - Simultaneous diagonal WASD combinations (W+A, W+D, S+A, S+D) compute normalized vectors.
 *   - Opposite-key cancellation (W+A+S -> pure left, W+S -> neutral).
 *   - Partial release (releasing D while W+D held keeps W moving uninterrupted).
 *   - Per-device key ownership so disconnecting a keyboard releases ONLY its held keys.
 *   - SYN_DROPPED recovery clears stale held state cleanly with zero stuck virtual fingers.
 */
class KeyboardStateManager {

    companion object {
        const val DEFAULT_DEVICE_ID = "default"
    }

    private val lock = Any()
    private val heldKeys = LinkedHashSet<Int>()
    private val keysByDevice = HashMap<String, MutableSet<Int>>()
    private val latchedToggleNodes = HashSet<String>()
    private var synDroppedCount = 0

    private var keyUpCode: Int = KeyEvent.KEYCODE_W
    private var keyLeftCode: Int = KeyEvent.KEYCODE_A
    private var keyDownCode: Int = KeyEvent.KEYCODE_S
    private var keyRightCode: Int = KeyEvent.KEYCODE_D
    private var diagonalScale: Float = 1.0f
    private var deadZone: Float = 0.0f
    private var responseCurve: Float = 1.0f
    private var normalizeDiagonals: Boolean = true
    private var invertHorizontal: Boolean = false
    private var invertVertical: Boolean = false

    fun configureMovement(config: com.example.data.model.MovementConfig?) = synchronized(lock) {
        if (config == null) {
            keyUpCode = KeyEvent.KEYCODE_W
            keyLeftCode = KeyEvent.KEYCODE_A
            keyDownCode = KeyEvent.KEYCODE_S
            keyRightCode = KeyEvent.KEYCODE_D
            diagonalScale = 1.0f
            deadZone = 0.0f
            responseCurve = 1.0f
            normalizeDiagonals = true
            invertHorizontal = false
            invertVertical = false
        } else {
            keyUpCode = config.keyUpCode
            keyLeftCode = config.keyLeftCode
            keyDownCode = config.keyDownCode
            keyRightCode = config.keyRightCode
            diagonalScale = config.diagonalScale.coerceIn(0.5f, 1.4f)
            deadZone = config.deadZone.coerceIn(0.0f, 0.45f)
            responseCurve = config.responseCurve.coerceIn(0.5f, 2.5f)
            normalizeDiagonals = config.normalizeDiagonals
            invertHorizontal = config.invertHorizontal
            invertVertical = config.invertVertical
        }
    }

    fun isWasdKey(code: Int): Boolean =
        code == keyUpCode || code == keyDownCode ||
            code == keyLeftCode || code == keyRightCode ||
            code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN ||
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT

    fun onKeyDown(keyCode: Int, deviceId: String = DEFAULT_DEVICE_ID): KeyStateChange = synchronized(lock) {
        val deviceSet = keysByDevice.getOrPut(deviceId) { LinkedHashSet() }
        val addedGlobally = heldKeys.add(keyCode)
        deviceSet.add(keyCode)
        val vector = computeJoystickVectorLocked()
        return KeyStateChange(
            accepted = addedGlobally,
            keyCode = keyCode,
            isDown = true,
            isWasd = isWasdKey(keyCode),
            joystickVector = vector
        )
    }

    fun onKeyUp(keyCode: Int, deviceId: String = DEFAULT_DEVICE_ID): KeyStateChange = synchronized(lock) {
        keysByDevice[deviceId]?.remove(keyCode)
        val stillHeldByAnotherDevice = keysByDevice.values.any { it.contains(keyCode) }
        val removedGlobally = if (!stillHeldByAnotherDevice) {
            heldKeys.remove(keyCode)
        } else {
            false
        }
        val vector = computeJoystickVectorLocked()
        return KeyStateChange(
            accepted = removedGlobally,
            keyCode = keyCode,
            isDown = false,
            isWasd = isWasdKey(keyCode),
            joystickVector = vector
        )
    }

    /**
     * Releases every key currently held by a disconnected input device.
     * Returns the exact list of keys that are no longer held by any device.
     */
    fun onDeviceDisconnected(deviceId: String): Pair<List<Int>, JoystickVector> = synchronized(lock) {
        val removedFromDevice = keysByDevice.remove(deviceId).orEmpty()
        val fullyReleased = mutableListOf<Int>()
        for (code in removedFromDevice) {
            val stillHeldElsewhere = keysByDevice.values.any { it.contains(code) }
            if (!stillHeldElsewhere && heldKeys.remove(code)) {
                fullyReleased.add(code)
            }
        }
        return fullyReleased to computeJoystickVectorLocked()
    }

    /**
     * Handles Linux evdev SYN_DROPPED (kernel event ring overflow).
     * Clears uncertain held keys so no movement or action finger can remain stuck.
     */
    fun onSynDropped(): Pair<List<Int>, JoystickVector> = synchronized(lock) {
        synDroppedCount++
        val cleared = heldKeys.toList()
        heldKeys.clear()
        keysByDevice.clear()
        return cleared to JoystickVector(active = false, unitX = 0f, unitY = 0f)
    }

    fun clearAll(): List<Int> = synchronized(lock) {
        val cleared = heldKeys.toList()
        heldKeys.clear()
        keysByDevice.clear()
        latchedToggleNodes.clear()
        return cleared
    }

    fun toggleLatch(ownerKey: String): Boolean = synchronized(lock) {
        if (latchedToggleNodes.contains(ownerKey)) {
            latchedToggleNodes.remove(ownerKey)
            false
        } else {
            latchedToggleNodes.add(ownerKey)
            true
        }
    }

    fun clearLatch(ownerKey: String): Boolean = synchronized(lock) {
        latchedToggleNodes.remove(ownerKey)
    }

    fun isLatched(ownerKey: String): Boolean = synchronized(lock) {
        latchedToggleNodes.contains(ownerKey)
    }

    fun isHeld(keyCode: Int): Boolean = synchronized(lock) {
        heldKeys.contains(keyCode)
    }

    fun hasKeysForDevice(deviceId: String): Boolean = synchronized(lock) {
        !keysByDevice[deviceId].isNullOrEmpty()
    }

    fun heldCount(): Int = synchronized(lock) { heldKeys.size }

    fun heldSnapshot(): Set<Int> = synchronized(lock) { heldKeys.toSet() }

    fun synDroppedCount(): Int = synchronized(lock) { synDroppedCount }

    fun currentJoystickVector(): JoystickVector = synchronized(lock) {
        computeJoystickVectorLocked()
    }

    private fun computeJoystickVectorLocked(): JoystickVector {
        var vx = 0f
        var vy = 0f
        if (heldKeys.contains(keyUpCode) || heldKeys.contains(KeyEvent.KEYCODE_DPAD_UP)) vy -= 1f
        if (heldKeys.contains(keyDownCode) || heldKeys.contains(KeyEvent.KEYCODE_DPAD_DOWN)) vy += 1f
        if (heldKeys.contains(keyLeftCode) || heldKeys.contains(KeyEvent.KEYCODE_DPAD_LEFT)) vx -= 1f
        if (heldKeys.contains(keyRightCode) || heldKeys.contains(KeyEvent.KEYCODE_DPAD_RIGHT)) vx += 1f

        if (vx == 0f && vy == 0f) {
            return JoystickVector(active = false, unitX = 0f, unitY = 0f)
        }
        if (invertHorizontal) vx = -vx
        if (invertVertical) vy = -vy

        val isDiagonal = vx != 0f && vy != 0f
        if (normalizeDiagonals) {
            val mag = sqrt(vx * vx + vy * vy)
            vx /= mag
            vy /= mag
        }
        if (isDiagonal) {
            vx *= diagonalScale
            vy *= diagonalScale
        }
        val rawMag = sqrt(vx * vx + vy * vy)
        if (rawMag <= deadZone) {
            return JoystickVector(active = false, unitX = 0f, unitY = 0f)
        }
        val scaledMag = Math.pow(
            rawMag.coerceIn(0f, 1.4f).toDouble(),
            responseCurve.toDouble()
        ).toFloat()
        val factor = if (rawMag > 0.0001f) scaledMag / rawMag else 0f
        return JoystickVector(
            active = true,
            unitX = vx * factor,
            unitY = vy * factor
        )
    }
}
