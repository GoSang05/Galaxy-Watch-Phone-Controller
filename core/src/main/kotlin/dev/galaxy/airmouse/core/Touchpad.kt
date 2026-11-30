package dev.galaxy.airmouse.core

import kotlin.math.abs
import kotlin.math.hypot

data class TouchMotion(val kind: Kind, val x: Float, val y: Float)

/** Frame-local watch dp -> phone pixel input. Cursor and scroll never share a backlog. */
class TouchpadBuffer(private val gain: Float = 3f) {
    private var x = 0f
    private var y = 0f
    private var scrollX = 0f
    private var scrollY = 0f
    private var zoom = 0f
    fun move(dx: Float, dy: Float, elapsedMillis: Long = 0) {
        if (!dx.isFinite() || !dy.isFinite()) return
        // dp/s, independent of watch density and frame drain rate. No velocity is
        // integrated: lifting a finger or standing still cannot cause drift.
        val speed = if (elapsedMillis > 0) hypot(dx,dy) * 1000f / elapsedMillis else 0f
        val t = ((speed - 60f) / 590f).coerceIn(0f,1f)
        val acceleration = if (elapsedMillis > 0) .45f + 1.75f*t*t*(3f-2f*t) else 1f
        x = (x + dx * gain * acceleration).coerceIn(-96f, 96f)
        y = (y + dy * gain * acceleration).coerceIn(-96f, 96f)
    }
    fun scroll(dy: Float) = scroll(0f,dy)
    fun scroll(dx: Float,dy: Float) {
        if (!dx.isFinite() || !dy.isFinite()) return
        scrollX = (scrollX + dx * gain).coerceIn(-96f,96f)
        scrollY = (scrollY + dy * gain).coerceIn(-96f,96f)
    }
    fun zoom(logScale: Float) { if(logScale.isFinite()) zoom=(zoom+logScale).coerceIn(-.7f,.7f) }
    fun drain(): List<TouchMotion> = buildList {
        if (abs(x) + abs(y) > 0.01f) add(TouchMotion(Kind.MOVE, x, y))
        if (abs(scrollX)+abs(scrollY) > 0.01f) add(TouchMotion(Kind.SCROLL, scrollX, scrollY))
        if (abs(zoom) > .0001f) add(TouchMotion(Kind.ZOOM, zoom, 0f))
        this@TouchpadBuffer.clear()
    }
    fun clear() { x = 0f; y = 0f; scrollX=0f; scrollY=0f; zoom=0f }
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
