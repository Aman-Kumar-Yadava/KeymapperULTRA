package com.example.engine

import android.graphics.Bitmap
import android.hardware.input.InputManager
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import android.view.PointerIcon
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.reflect.InvocationTargetException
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
    private var lastEventTime: Long = 0L

    private var inputManagerInstance: Any? = null
    private var iInputManagerService: Any? = null
    private var iWindowManagerService: Any? = null
    private var injectMethod: Method? = null
    private var consecutiveFailures = 0

    // Cursor suppression state & cached working strategy for zero-overhead re-assertion
    private var cursorHideRequested = false
    private var lastCursorAssertMs = 0L
    private var activeHideStrategy: (() -> Boolean)? = null
    private var invisiblePointerIcon: PointerIcon? = null

    private fun nextEventTime(): Long {
        val now = SystemClock.uptimeMillis()
        val safe = if (now < lastEventTime) lastEventTime else now
        lastEventTime = safe
        return safe
    }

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

    private fun getOrCreateInvisibleIcon(): PointerIcon? {
        invisiblePointerIcon?.let { return it }
        return runCatching {
            val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            // Pixel (0,0) is already 0x00000000 (fully transparent)
            PointerIcon.create(bmp, 0f, 0f).also { invisiblePointerIcon = it }
        }.getOrNull()
    }

    private fun resolveSystemServices() {
        if (iInputManagerService == null) {
            iInputManagerService = runCatching {
                val globalClass = Class.forName("android.hardware.input.InputManagerGlobal")
                val imGlobal = inputManagerInstance ?: globalClass.getMethod("getInstance").invoke(null)
                runCatching {
                    globalClass.getMethod("getInputManagerService").invoke(imGlobal)
                }.getOrNull() ?: runCatching {
                    val f = globalClass.getDeclaredField("mIm")
                    f.isAccessible = true
                    f.get(imGlobal)
                }.getOrNull()
            }.getOrNull() ?: runCatching {
                val sm = Class.forName("android.os.ServiceManager")
                val binder = sm.getMethod("getService", String::class.java).invoke(null, "input") as? IBinder
                    ?: return@runCatching null
                val stub = Class.forName("android.hardware.input.IInputManager\$Stub")
                stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
            }.getOrNull() ?: runCatching {
                val im = inputManagerInstance ?: return@runCatching null
                val f = im.javaClass.getDeclaredField("mIm")
                f.isAccessible = true
                f.get(im)
            }.getOrNull()
        }
        if (iWindowManagerService == null) {
            iWindowManagerService = runCatching {
                val sm = Class.forName("android.os.ServiceManager")
                val binder = sm.getMethod("getService", String::class.java).invoke(null, "window") as? IBinder
                    ?: return@runCatching null
                val stub = Class.forName("android.view.IWindowManager\$Stub")
                stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
            }.getOrNull()
        }
    }

    private fun mouseDeviceIds(): IntArray {
        val ids = runCatching { InputDevice.getDeviceIds() }.getOrDefault(IntArray(0))
        val mice = mutableListOf<Int>()
        for (id in ids) {
            val dev = runCatching { InputDevice.getDevice(id) }.getOrNull() ?: continue
            val src = dev.sources
            if ((src and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE ||
                (src and InputDevice.SOURCE_MOUSE_RELATIVE) == InputDevice.SOURCE_MOUSE_RELATIVE
            ) {
                mice.add(id)
            }
        }
        return mice.toIntArray()
    }

    private fun unwrapError(t: Throwable): String {
        val cause = if (t is InvocationTargetException && t.targetException != null) t.targetException else t
        return "${cause.javaClass.simpleName}:${cause.message?.take(48).orEmpty()}"
    }

    private fun attemptHideSystemCursor() {
        cursorHideRequested = true
        resolveSystemServices()
        val im = inputManagerInstance
        val iim = iInputManagerService
        val iwm = iWindowManagerService
        if (im == null && iim == null && iwm == null) {
            println("CURSOR:BLOCKED:NO_INPUT_SERVICE")
            System.out.flush()
            return
        }

        val icon = getOrCreateInvisibleIcon()
        val failures = mutableListOf<String>()

        fun tryMethod(label: String, action: () -> Boolean): (() -> Boolean)? {
            return try {
                if (action()) action else {
                    failures.add("$label=false")
                    null
                }
            } catch (t: Throwable) {
                failures.add("$label(${unwrapError(t)})")
                null
            }
        }

        val targets = listOfNotNull(iim, im, iwm)

        // Strategy 1: Android 14/15/16 unified IInputManager.setPointerIcon(PointerIcon, displayId, deviceId, pointerId, IBinder)
        var winning: Pair<String, () -> Boolean>? = null
        if (winning == null && icon != null) {
            for (target in targets) {
                val m = runCatching {
                    target.javaClass.getMethod(
                        "setPointerIcon",
                        PointerIcon::class.java,
                        Int::class.javaPrimitiveType,
                        Int::class.javaPrimitiveType,
                        Int::class.javaPrimitiveType,
                        IBinder::class.java
                    )
                }.getOrNull() ?: continue
                val fn: () -> Boolean = {
                    val mice = mouseDeviceIds()
                    var anyOk = false
                    if (mice.isNotEmpty()) {
                        for (devId in mice) {
                            val res = m.invoke(target, icon, 0, devId, 0, null)
                            if (res != false) anyOk = true
                        }
                    } else {
                        val res = m.invoke(target, icon, 0, -1, 0, null)
                        anyOk = res != false
                    }
                    anyOk
                }
                if (tryMethod("${target.javaClass.simpleName}.setPointerIcon", fn) != null) {
                    winning = "${target.javaClass.simpleName}.setPointerIcon(1x1_transparent)" to fn
                    break
                }
            }
        }

        // Strategy 2: Android 7-13 setCustomPointerIcon(PointerIcon) with 1x1 fully transparent bitmap
        if (winning == null && icon != null) {
            for (target in targets) {
                val m = runCatching {
                    target.javaClass.getMethod("setCustomPointerIcon", PointerIcon::class.java)
                }.getOrNull() ?: continue
                val fn: () -> Boolean = {
                    m.invoke(target, icon)
                    true
                }
                if (tryMethod("${target.javaClass.simpleName}.setCustomPointerIcon", fn) != null) {
                    winning = "${target.javaClass.simpleName}.setCustomPointerIcon(1x1_transparent)" to fn
                    break
                }
            }
        }

        // Strategy 3: setPointerIconType(PointerIcon.TYPE_NULL = 0) on IInputManager / InputManager / IWindowManager
        if (winning == null) {
            for (target in targets) {
                val m = runCatching {
                    target.javaClass.getMethod("setPointerIconType", Int::class.javaPrimitiveType)
                }.getOrNull() ?: continue
                val fn: () -> Boolean = {
                    m.invoke(target, 0)
                    true
                }
                if (tryMethod("${target.javaClass.simpleName}.setPointerIconType", fn) != null) {
                    winning = "${target.javaClass.simpleName}.setPointerIconType(NULL)" to fn
                    break
                }
            }
        }

        // Strategy 4: vendor ROM setPointerVisible(false)
        if (winning == null) {
            for (target in targets) {
                val m = runCatching {
                    target.javaClass.getMethod("setPointerVisible", Boolean::class.javaPrimitiveType)
                }.getOrNull() ?: continue
                val fn: () -> Boolean = {
                    m.invoke(target, false)
                    true
                }
                if (tryMethod("${target.javaClass.simpleName}.setPointerVisible", fn) != null) {
                    winning = "${target.javaClass.simpleName}.setPointerVisible(false)" to fn
                    break
                }
            }
        }

        if (winning != null) {
            activeHideStrategy = winning.second
            lastCursorAssertMs = SystemClock.uptimeMillis()
            println("CURSOR:HIDDEN:${winning.first}")
        } else {
            activeHideStrategy = null
            val detail = failures.take(2).joinToString(";").ifBlank { "UNSUPPORTED_BY_ROM" }
            println("CURSOR:BLOCKED:$detail")
        }
        System.out.flush()
    }

    private fun reapplyHiddenCursorIfDue() {
        if (!cursorHideRequested) return
        val fn = activeHideStrategy ?: return
        val now = SystemClock.uptimeMillis()
        if (now - lastCursorAssertMs < 350L) return
        lastCursorAssertMs = now
        runCatching { fn() }
    }

    private fun attemptRestoreSystemCursor() {
        cursorHideRequested = false
        activeHideStrategy = null
        resolveSystemServices()
        val targets = listOfNotNull(iInputManagerService, inputManagerInstance, iWindowManagerService)
        for (target in targets) {
            runCatching {
                val m = target.javaClass.getMethod(
                    "setPointerIcon",
                    PointerIcon::class.java,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    IBinder::class.java
                )
                val mice = mouseDeviceIds()
                if (mice.isNotEmpty()) {
                    for (devId in mice) m.invoke(target, null, 0, devId, 0, null)
                } else {
                    m.invoke(target, null, 0, -1, 0, null)
                }
            }
            runCatching {
                target.javaClass.getMethod("setCustomPointerIcon", PointerIcon::class.java)
                    .invoke(target, null)
            }
            runCatching {
                target.javaClass.getMethod("setPointerIconType", Int::class.javaPrimitiveType)
                    .invoke(target, 1000) // PointerIcon.TYPE_ARROW
            }
            runCatching {
                target.javaClass.getMethod("setPointerVisible", Boolean::class.javaPrimitiveType)
                    .invoke(target, true)
            }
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
        val now = nextEventTime()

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
        val now = nextEventTime()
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
        val now = nextEventTime()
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
        reapplyHiddenCursorIfDue()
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
