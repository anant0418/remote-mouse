package com.phonemouse.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

data class Finger(val id: Long, val x: Float, val y: Float)

/** Turns fingers on the pad into commands. Distances are in dp, times in milliseconds. */
class PadGestures(private val emit: (Command) -> Unit, private val label: (String) -> Unit, private val fling: (Float, Float) -> Unit = { _, _ -> }) {
    var speed = 6
    var scrollSpeed = 5
    var tapToClick = true
    var natural = true

    private enum class Mode { None, Scroll, Zoom, Done }

    private val starts = HashMap<Long, Finger>()
    private var last: Map<Long, Finger> = emptyMap()
    private var most = 0
    private var moved = false
    private var dragging = false
    private var canDrag = false
    private var mode = Mode.None
    private var downAt = 0L
    private var lastTime = 0L
    private var lastTapAt = -1000L
    private var clicks = 0
    private var gap0 = 0f
    private var centre0 = Finger(0, 0f, 0f)
    private var zoomSent = 0
    private var vx = 0f
    private var vy = 0f

    fun frame(time: Long, fingers: List<Finger>) {
        if (last.isEmpty() && fingers.isNotEmpty()) {
            starts.clear(); most = 0; moved = false; mode = Mode.None; downAt = time; zoomSent = 0; vx = 0f; vy = 0f
            canDrag = time - lastTapAt < 250
        }
        for (f in fingers) if (f.id !in starts) starts[f.id] = f
        if (fingers.size > most) {
            most = fingers.size
            if (most > 1) { centre0 = centre(fingers); gap0 = gap(fingers) }
        }
        for (f in fingers) { val s = starts.getValue(f.id); if (hypot(f.x - s.x, f.y - s.y) > 7) { if (!moved) began(); moved = true } }
        if (fingers.size == most || dragging) when {
            fingers.isEmpty() -> {}
            dragging || most == 1 -> one(time, fingers[0])
            most == 2 -> two(time, fingers)
            else -> three(fingers)
        }
        val now = fingers.associateBy { it.id }
        if (fingers.isEmpty() && last.isNotEmpty()) lifted(time)
        last = now; lastTime = time
    }

    private fun began() { if (most == 1 && canDrag) { dragging = true; emit(Command.Button(false, true, 1)); label("Dragging") } }

    private fun one(time: Long, f: Finger) {
        val p = last[f.id] ?: return
        if (!moved) return
        val dx = f.x - p.x; val dy = f.y - p.y
        if (dx == 0f && dy == 0f) return
        // Slow fingers get precision, quick ones get distance.
        val v = hypot(dx, dy) / (time - lastTime).coerceIn(4, 40)
        val k = speed / 6f * (0.85f + min(2.6f, v * 1.3f))
        emit(Command.Move(dx * k, dy * k))
        label(if (dragging) "Dragging" else "Moving")
    }

    private fun two(time: Long, f: List<Finger>) {
        val c = centre(f); val g = gap(f)
        if (mode == Mode.None) {
            if (abs(g - gap0) > 26) { mode = Mode.Zoom; gap0 = g }
            else if (hypot(c.x - centre0.x, c.y - centre0.y) > 9) mode = Mode.Scroll
        }
        if (mode == Mode.Zoom) {
            val steps = ((g - gap0) / 34).toInt()
            if (steps != zoomSent) { emit(Command.Zoom(steps - zoomSent)); label(if (steps > zoomSent) "Zooming in" else "Zooming out"); zoomSent = steps }
        }
        if (mode == Mode.Scroll && f.all { it.id in last }) {
            val p = centre(f.map { last.getValue(it.id) })
            val k = (if (natural) -1.7f else 1.7f) * scrollSpeed / 5
            val dx = (c.x - p.x) * k; val dy = (c.y - p.y) * k
            if (dx == 0f && dy == 0f) return
            val dt = (time - lastTime).coerceIn(4, 40)
            vx = vx * 0.6f + dx / dt * 0.4f; vy = vy * 0.6f + dy / dt * 0.4f
            scrolled(dx, dy)
        }
    }

    private fun scrolled(dx: Float, dy: Float) {
        emit(Command.Scroll(dx, dy))
        label(if (abs(dx) > abs(dy)) "Scrolling sideways" else if (dy > 0) "Scrolling down" else "Scrolling up")
    }

    private fun three(f: List<Finger>) {
        if (mode == Mode.Done) return
        val c = centre(f); val dx = c.x - centre0.x; val dy = c.y - centre0.y
        if (abs(dy) > 40 && abs(dy) > abs(dx)) { mode = Mode.Done; emit(Command.Do(Action.MissionControl)); label("Mission Control") }
        else if (abs(dx) > 40) { mode = Mode.Done; emit(Command.Do(if (dx < 0) Action.NextSpace else Action.PreviousSpace)); label("Switched desktop") }
    }

    private fun lifted(time: Long) {
        if (dragging) { dragging = false; emit(Command.Button(false, false, 1)); label("Dropped"); return }
        if (moved) {
            if (mode == Mode.Scroll && time - lastTime < 60 && hypot(vx, vy) > 0.25f) fling(vx, vy)
            return
        }
        if (!tapToClick || time - downAt > 350) return
        if (most == 1) {
            clicks = if (time - lastTapAt < 400) min(3, clicks + 1) else 1
            lastTapAt = time
            emit(Command.Button(false, true, clicks)); emit(Command.Button(false, false, clicks))
            label(if (clicks == 1) "Click" else if (clicks == 2) "Double click" else "Triple click")
        } else if (most == 2) { emit(Command.Button(true, true, 1)); emit(Command.Button(true, false, 1)); label("Right click") }
    }

    /** The system took the touch away: let go of anything being dragged. */
    fun cancel() {
        if (dragging) emit(Command.Button(false, false, 1))
        dragging = false; last = emptyMap(); starts.clear()
    }

    /** The bar at the side: pulling it down always goes down the page. */
    fun bar(dy: Float) { if (dy != 0f) scrolled(0f, dy * 3f * scrollSpeed / 5) }

    private fun centre(f: List<Finger>) = Finger(0, f.map { it.x }.average().toFloat(), f.map { it.y }.average().toFloat())
    private fun gap(f: List<Finger>) = if (f.size < 2) 0f else hypot(f[0].x - f[1].x, f[0].y - f[1].y)
}
