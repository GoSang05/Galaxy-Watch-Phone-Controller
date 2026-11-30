package dev.galaxy.airmouse.core

import kotlin.math.abs
import kotlin.math.hypot

data class TouchMotion(val kind: Kind, val x: Float, val y: Float)

/** Frame-local watch dp -> phone pixel input. Cursor and scroll never share a backlog. */
class TouchpadBuffer(private val gain: Float = 3f, private val now: () -> Long = { System.nanoTime()/1_000_000 }) {
    private var x = 0f
    private var y = 0f
    private var scrollX = 0f
    private var scrollY = 0f
    private var zoom = 0f
    private var began = 0L
    private var latest = 0L
    private var pending = false
    private fun touch() {
        val t=now()
        if(pending && t-began>80) clear()
        if(!pending) { began=t; pending=true }
        latest=t
    }
    fun move(dx: Float, dy: Float, elapsedMillis: Long = 0) {
        if (!dx.isFinite() || !dy.isFinite()) return
        touch()
        // dp/s, independent of watch density and frame drain rate. No velocity is
        // integrated: lifting a finger or standing still cannot cause drift.
        val speed = if (elapsedMillis > 0) hypot(dx,dy) * 1000f / elapsedMillis else 0f
        val t = ((speed - 40f) / 460f).coerceIn(0f,1f)
        // Earlier mid-speed response, with less high-speed amplification on top
        // of Windows' own pointer acceleration. No smoothing tail after release.
        val acceleration = if (elapsedMillis > 0) .6f + 1.4f*t*t*(3f-2f*t) else 1f
        x = (x + dx * gain * acceleration).coerceIn(-96f, 96f)
        y = (y + dy * gain * acceleration).coerceIn(-96f, 96f)
    }
    fun scroll(dy: Float) = scroll(0f,dy)
    fun scroll(dx: Float,dy: Float) {
        if (!dx.isFinite() || !dy.isFinite()) return
        touch()
        scrollX = (scrollX + dx * gain).coerceIn(-96f,96f)
        scrollY = (scrollY + dy * gain).coerceIn(-96f,96f)
    }
    fun zoom(logScale: Float) { if(logScale.isFinite()) { touch(); zoom=(zoom+logScale).coerceIn(-.7f,.7f) } }
    fun drain(): List<TouchMotion> = buildList {
        if(pending && now()-latest>80) this@TouchpadBuffer.clear()
        if (abs(x) + abs(y) > 0.01f) add(TouchMotion(Kind.MOVE, x, y))
        if (abs(scrollX)+abs(scrollY) > 0.01f) add(TouchMotion(Kind.SCROLL, scrollX, scrollY))
        if (abs(zoom) > .0001f) add(TouchMotion(Kind.ZOOM, zoom, 0f))
        this@TouchpadBuffer.clear()
    }
    fun clear() { x = 0f; y = 0f; scrollX=0f; scrollY=0f; zoom=0f; pending=false }
}

data class TouchOutput(val action: Kind?, val motion: List<TouchMotion>)

/** Capturing motion at each button boundary keeps press -> move -> release
 * ordered even when a control ACK takes longer than a display frame.
 */
class TouchpadOutput(private val now: () -> Long = { System.nanoTime()/1_000_000 }) {
    private val buffer=TouchpadBuffer(now=now)
    private data class Control(val kind: Kind,val motion: List<TouchMotion>,val time: Long)
    private val controls=ArrayDeque<Control>()
    fun move(dx: Float,dy: Float,dt: Long)=buffer.move(dx,dy,dt)
    fun scroll(dx: Float,dy: Float)=buffer.scroll(dx,dy)
    fun zoom(scale: Float)=buffer.zoom(scale)
    fun action(kind: Kind): Boolean {
        if(controls.size>=16) return false
        val motion=buffer.drain()
        controls.addLast(Control(kind,if(kind in setOf(Kind.BACK,Kind.HOME,Kind.RECENTS)) emptyList() else motion,now()))
        return true
    }
    fun next(): TouchOutput {
        val command=controls.removeFirstOrNull()
        return if(command!=null) TouchOutput(command.kind,if(now()-command.time<=80) command.motion else emptyList())
        else TouchOutput(null,buffer.drain())
    }
    fun clear() { controls.clear(); buffer.clear() }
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
