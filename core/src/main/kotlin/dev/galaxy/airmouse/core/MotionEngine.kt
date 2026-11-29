package dev.galaxy.airmouse.core

import kotlin.math.*

data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(v: Vec3) = Vec3(x + v.x, y + v.y, z + v.z)
    operator fun minus(v: Vec3) = Vec3(x - v.x, y - v.y, z - v.z)
    operator fun times(s: Double) = Vec3(x * s, y * s, z * s)
    fun dot(v: Vec3) = x * v.x + y * v.y + z * v.z
    fun cross(v: Vec3) = Vec3(y * v.z - z * v.y, z * v.x - x * v.z, x * v.y - y * v.x)
    fun length() = sqrt(dot(this))
    fun unit() = if (length() > 1e-6) this * (1 / length()) else ZERO
    companion object { val ZERO = Vec3(0.0, 0.0, 0.0) }
}
data class Delta(val x: Float, val y: Float)

/** No absolute yaw integration. Each sample produces only a bounded relative displacement.
 * Gravity comes from Android's GAME_ROTATION_VECTOR fusion, or low-pass accelerometer fallback.
 * The watch's top edge (-Y) is the pointing axis. Project it onto the gravity plane to
 * construct a roll-independent pitch axis. Near the vertical singularity freeze movement.
 */
class MotionEngine {
    var sensitivity = 1.0
    var deadzone = 0.035
    var bias = Vec3.ZERO
    private var previous = 0L
    private var filtered = Vec3.ZERO
    private var lastPitch = Vec3(1.0, 0.0, 0.0)
    fun reset() { previous = 0; filtered = Vec3.ZERO }
    fun sample(raw: Vec3, gravity: Vec3, nanos: Long): Delta {
        val before = previous; previous = nanos
        if (before == 0L || nanos <= before || nanos - before > 100_000_000L) { filtered = Vec3.ZERO; return Delta(0f, 0f) }
        val dt = (nanos - before) / 1e9
        val omega = raw - bias
        // Immediate zero prevents smoothing tails from moving a resting wrist.
        if (omega.length() < deadzone) { filtered = Vec3.ZERO; return Delta(0f, 0f) }
        val up = gravity.unit()
        if (up.length() < 0.9) return Delta(0f, 0f)
        val forward = Vec3(0.0, -1.0, 0.0)
        val horizontal = forward - up * forward.dot(up)
        if (horizontal.length() < 0.22) { filtered = Vec3.ZERO; return Delta(0f, 0f) }
        var pitch = horizontal.unit().cross(up).unit()
        if (pitch.dot(lastPitch) < 0) pitch = pitch * -1.0
        lastPitch = pitch
        val alpha = 1 - exp(-dt / 0.018)
        filtered = filtered + (omega - filtered) * alpha
        fun rate(v: Double): Double {
            val magnitude = (abs(v) - deadzone).coerceAtLeast(0.0)
            return sign(v) * magnitude * (1 + min(magnitude, 2.0) * 0.35)
        }
        val dx = rate(-filtered.dot(up)) * dt * 650 * sensitivity
        val dy = rate(filtered.dot(pitch)) * dt * 650 * sensitivity
        return Delta(dx.coerceIn(-80.0, 80.0).toFloat(), dy.coerceIn(-80.0, 80.0).toFloat())
    }
}

/** Calibration commits only after a full stationary window; movement starts a fresh window. */
class BiasCalibration {
    private var count = 0
    private var sum = Vec3.ZERO
    private var start = 0L
    fun reset() { count = 0; sum = Vec3.ZERO; start = 0 }
    fun add(v: Vec3, acceleration: Double, time: Long): Vec3? {
        if (v.length() > 0.12 || abs(acceleration - 9.81) > 0.8) { reset(); return null }
        if (start == 0L) start = time
        sum += v; count++
        return if (time - start >= 1_500_000_000L && count >= 60) sum * (1.0 / count) else null
    }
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
