package com.example.engine

import android.hardware.input.InputManager
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.reflect.Method

/**
 * High-speed persistent multi-touch injector executed inside Root (`su`) or Shizuku (`sh`)
 * via:
 *   CLASSPATH="<apkPath>" exec app_process / com.example.engine.TouchInjectorServer
 *
 * Runs with UID 0 (root) or UID 2000 (shell), both holding INJECT_EVENTS permission.
 * Injects real simultaneous multi-touch MotionEvents (up to 10 pointers) directly through
 * InputManagerGlobal / InputManager with sub-millisecond latency.
 *
 * Protocol (stdin, one line per event):
 *   D <slot 0..9> <x> <y>   -> Pointer down (ACTION_DOWN or ACTION_POINTER_DOWN)
 *   M <slot 0..9> <x> <y>   -> Pointer move (ACTION_MOVE preserving all active pointers)
 *   U <slot 0..9> <x> <y>   -> Pointer up   (ACTION_UP or ACTION_POINTER_UP)
 *   R                       -> Release all active pointers cleanly
 *   PI 0                    -> Attempt privileged system pointer hide -> CURSOR:HIDDEN:<m> or CURSOR:BLOCKED:<r>
 *   PI 1                    -> Restore system pointer -> CURSOR:VISIBLE
 *   P                       -> Health ping -> prints "PONG <activeCount>"
 *   C                       -> Capability query -> prints "CAP:MULTITOUCH_10"
 *   Q                       -> Release all and exit
 */
object TouchInjectorServer {

    private const val MAX_SLOTS = 10
    private const val INJECT_INPUT_EVENT_MODE_ASYNC = 0

    private val active = BooleanArray(MAX_SLOTS)
    private val coordX = FloatArray(MAX_SLOTS)
    private val coordY = FloatArray(MAX_SLOTS)
    private var gestureDownTime: Long = 0L

    private var inputManagerInstance: Any? = null
    private var injectMethod: Method? = null
    private var consecutiveFailures = 0

    @JvmStatic
    fun main(args: Array<String>) {
        runCatching {
            if (Looper.myLooper() == null) {
                @Suppress("DEPRECATION")
                Looper.prepareMainLooper()
            }
        }

        if (!initInputInjector()) {
            println("ERR:NO_INJECT_API")
            System.out.flush()
            return
        }

        println("READY")
        System.out.flush()

        val reader = BufferedReader(InputStreamReader(System.`in`))
        while (true) {
            val line = reader.readLine() ?: break
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val parts = trimmed.split(' ')
            when (parts[0]) {
                "D" -> if (parts.size >= 4) {
                    val slot = parts[1].toIntOrNull() ?: continue
                    val x = parts[2].toFloatOrNull() ?: continue
                    val y = parts[3].toFloatOrNull() ?: continue
                    if (slot in 0 until MAX_SLOTS && x.isFinite() && y.isFinite()) {
                        handleDown(slot, x, y)
                    }
                }
                "M" -> if (parts.size >= 4) {
                    val slot = parts[1].toIntOrNull() ?: continue
                    val x = parts[2].toFloatOrNull() ?: continue
                    val y = parts[3].toFloatOrNull() ?: continue
                    if (slot in 0 until MAX_SLOTS && x.isFinite() && y.isFinite()) {
                        handleMove(slot, x, y)
                    }
                }
                "U" -> if (parts.size >= 4) {
                    val slot = parts[1].toIntOrNull() ?: continue
                    val x = parts[2].toFloatOrNull() ?: continue
                    val y = parts[3].toFloatOrNull() ?: continue
                    if (slot in 0 until MAX_SLOTS && x.isFinite() && y.isFinite()) {
                        handleUp(slot, x, y)
                    }
                }
                "R" -> releaseAll()
                "PI" -> {
                    val mode = parts.getOrNull(1) ?: "1"
                    if (mode == "0") {
                        attemptHideSystemCursor()
                    } else {
                        attemptRestoreSystemCursor()
                    }
                }
                "P" -> {
                    println("PONG ${activeCount()}")
                    System.out.flush()
                }
                "C" -> {
                    println("CAP:MULTITOUCH_10")
                    System.out.flush()
                }
                "Q" -> {
                    attemptRestoreSystemCursor()
                    releaseAll()
                    break
                }
            }
        }
        attemptRestoreSystemCursor()
        releaseAll()
    }

    private fun attemptHideSystemCursor() {
        val im = inputManagerInstance
        if (im == null) {
            println("CURSOR:BLOCKED:NO_INPUT_MANAGER")
            System.out.flush()
            return
        }
        // Probe Android's privileged pointer visibility / icon APIs truthfully.
        // Type 0 = PointerIcon.TYPE_NULL (blank/hidden cursor) on ROMs honoring global setPointerIconType.
        val hiddenMethod = runCatching {
            val m = im.javaClass.getMethod("setPointerIconType", Int::class.javaPrimitiveType)
            m.invoke(im, 0)
            "setPointerIconType(NULL)"
        }.getOrNull() ?: runCatching {
            val m = im.javaClass.getMethod("setPointerVisible", Boolean::class.javaPrimitiveType)
            m.invoke(im, false)
            "setPointerVisible(false)"
        }.getOrNull()

        if (hiddenMethod != null) {
            println("CURSOR:HIDDEN:$hiddenMethod")
        } else {
            println("CURSOR:BLOCKED:UNSUPPORTED_BY_ROM")
        }
        System.out.flush()
    }

    private fun attemptRestoreSystemCursor() {
        val im = inputManagerInstance ?: return
        runCatching {
            val m = im.javaClass.getMethod("setPointerIconType", Int::class.javaPrimitiveType)
            m.invoke(im, 1000) // PointerIcon.TYPE_ARROW
        }
        runCatching {
            val m = im.javaClass.getMethod("setPointerVisible", Boolean::class.javaPrimitiveType)
            m.invoke(im, true)
        }
        println("CURSOR:VISIBLE")
        System.out.flush()
    }

    private fun initInputInjector(): Boolean {
        runCatching {
            val globalClass = Class.forName("android.hardware.input.InputManagerGlobal")
            val getInstance = globalClass.getMethod("getInstance")
            val instance = getInstance.invoke(null)
            val method = globalClass.getMethod(
                "injectInputEvent",
                InputEvent::class.java,
                Int::class.javaPrimitiveType
            )
            if (instance != null) {
                inputManagerInstance = instance
                injectMethod = method
                return true
            }
        }

        runCatching {
            val imClass = InputManager::class.java
            val getInstance = imClass.getMethod("getInstance")
            val instance = getInstance.invoke(null)
            val method = imClass.getMethod(
                "injectInputEvent",
                InputEvent::class.java,
                Int::class.javaPrimitiveType
            )
            if (instance != null) {
                inputManagerInstance = instance
                injectMethod = method
                return true
            }
        }

        return false
    }

    private fun activeCount(): Int {
        var c = 0
        for (i in 0 until MAX_SLOTS) if (active[i]) c++
        return c
    }

    private fun handleDown(slot: Int, x: Float, y: Float) {
        coordX[slot] = x
        coordY[slot] = y
        val now = SystemClock.uptimeMillis()

        if (active[slot]) {
            emitEvent(MotionEvent.ACTION_MOVE, now)
            return
        }

        val countBefore = activeCount()
        active[slot] = true
        if (countBefore == 0) {
            gestureDownTime = now
            emitEvent(MotionEvent.ACTION_DOWN, now)
        } else {
            val pointerIndex = pointerIndexForSlot(slot)
            val action = MotionEvent.ACTION_POINTER_DOWN or
                (pointerIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
            emitEvent(action, now)
        }
    }

    private fun handleMove(slot: Int, x: Float, y: Float) {
        coordX[slot] = x
        coordY[slot] = y
        val now = SystemClock.uptimeMillis()
        if (!active[slot]) {
            handleDown(slot, x, y)
            return
        }
        emitEvent(MotionEvent.ACTION_MOVE, now)
    }

    private fun handleUp(slot: Int, x: Float, y: Float) {
        if (!active[slot]) return
        coordX[slot] = x
        coordY[slot] = y
        val now = SystemClock.uptimeMillis()
        val countBefore = activeCount()

        if (countBefore <= 1) {
            emitEvent(MotionEvent.ACTION_UP, now)
            active[slot] = false
        } else {
            val pointerIndex = pointerIndexForSlot(slot)
            val action = MotionEvent.ACTION_POINTER_UP or
                (pointerIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
            emitEvent(action, now)
            active[slot] = false
        }
    }

    private fun releaseAll() {
        for (i in 0 until MAX_SLOTS) {
            if (active[i]) {
                handleUp(i, coordX[i], coordY[i])
            }
        }
    }

    private fun pointerIndexForSlot(targetSlot: Int): Int {
        var idx = 0
        for (i in 0 until MAX_SLOTS) {
            if (i == targetSlot) return idx
            if (active[i]) idx++
        }
        return idx
    }

    private fun emitEvent(action: Int, eventTime: Long) {
        val im = inputManagerInstance ?: return
        val method = injectMethod ?: return
        val count = activeCount()
        if (count <= 0) return

        val props = Array(count) { MotionEvent.PointerProperties() }
        val coords = Array(count) { MotionEvent.PointerCoords() }
        var pIdx = 0
        for (slot in 0 until MAX_SLOTS) {
            if (!active[slot]) continue
            props[pIdx].id = slot
            props[pIdx].toolType = MotionEvent.TOOL_TYPE_FINGER
            coords[pIdx].x = coordX[slot]
            coords[pIdx].y = coordY[slot]
            coords[pIdx].pressure = 1.0f
            coords[pIdx].size = 1.0f
            pIdx++
        }

        val event = MotionEvent.obtain(
            gestureDownTime,
            eventTime,
            action,
            count,
            props,
            coords,
            0,
            0,
            1.0f,
            1.0f,
            0,
            0,
            InputDevice.SOURCE_TOUCHSCREEN,
            0
        )
        val ok = runCatching {
            val result = method.invoke(im, event, INJECT_INPUT_EVENT_MODE_ASYNC)
            result != false
        }.onFailure { err ->
            println("ERR:INJECT_EXCEPTION:${err.javaClass.simpleName}")
            System.out.flush()
        }.getOrDefault(false)
        event.recycle()

        if (!ok) {
            consecutiveFailures++
            if (consecutiveFailures == 1 || consecutiveFailures % 20 == 0) {
                println("ERR:INJECT_REJECTED:$consecutiveFailures")
                System.out.flush()
            }
        } else {
            consecutiveFailures = 0
        }
    }
}
