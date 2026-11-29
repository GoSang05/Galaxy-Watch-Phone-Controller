package dev.galaxy.airmouse.core

import kotlin.math.abs

const val TOUCHPAD_FRACTION = 0.75f
data class TouchMotion(val kind: Kind, val x: Float, val y: Float)

/** Frame-local watch dp -> phone pixel input. Cursor and scroll never share a backlog. */
class TouchpadBuffer(private val gain: Float = 3f) {
    private var x = 0f
    private var y = 0f
    private var scroll = 0f
    fun move(dx: Float, dy: Float) {
        if (!dx.isFinite() || !dy.isFinite()) return
        x = (x + dx * gain).coerceIn(-96f, 96f)
        y = (y + dy * gain).coerceIn(-96f, 96f)
    }
    fun scroll(dy: Float) { if (dy.isFinite()) scroll = (scroll + dy * gain).coerceIn(-96f, 96f) }
    fun drain(): List<TouchMotion> = buildList {
        if (abs(x) + abs(y) > 0.01f) add(TouchMotion(Kind.MOVE, x, y))
        if (abs(scroll) > 0.01f) add(TouchMotion(Kind.SCROLL, 0f, scroll))
        this@TouchpadBuffer.clear()
    }
    fun clear() { x = 0f; y = 0f; scroll = 0f }
}

class CursorBounds {
    var x = 0f; private set
    var y = 0f; private set
    var width = 1f; private set
    var height = 1f; private set
    fun resize(w: Float, h: Float) {
        val nx = if (width > 1) x / width else 0.5f
        val ny = if (height > 1) y / height else 0.5f
        width = w.coerceAtLeast(1f); height = h.coerceAtLeast(1f)
        x = (nx * width).coerceIn(0f, width - 1)
        y = (ny * height).coerceIn(0f, height - 1)
    }
    fun move(dx: Float, dy: Float) {
        if (!dx.isFinite() || !dy.isFinite()) return
        x = (x + dx).coerceIn(0f, width - 1)
        y = (y + dy).coerceIn(0f, height - 1)
    }
}
