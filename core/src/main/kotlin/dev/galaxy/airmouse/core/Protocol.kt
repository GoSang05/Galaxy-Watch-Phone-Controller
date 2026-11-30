package dev.galaxy.airmouse.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

// Append only: deployed peers encode kinds by ordinal.
enum class Kind { HELLO, STATUS, MOVE, CLICK, DOUBLE_CLICK, LONG_PRESS, DRAG_START, DRAG_END, SCROLL, STOP, CALIBRATE, ZOOM, RECENTS, HOME, BACK, NEXT_TARGET }

data class Packet(
    val kind: Kind, val session: Long, val sequence: Long = 0,
    val time: Long = 0, val echo: Long = 0, val x: Float = 0f, val y: Float = 0f,
    val flags: Int = 0, val battery: Int = -1,
) {
    fun encode(): ByteArray = ByteBuffer.allocate(SIZE).order(ByteOrder.BIG_ENDIAN).apply {
        putInt(MAGIC); put(1); put(kind.ordinal.toByte()); putShort(flags.toShort())
        putLong(session); putLong(sequence); putLong(time); putLong(echo)
        putFloat(x); putFloat(y); putInt(battery)
    }.array()
    companion object {
        const val PATH = "/airmouse/v1"
        const val SIZE = 52
        const val MAGIC = 0x4149524D
        const val ACTIVE = 1
        const val READY = 2
        const val DRAGGING = 4
        const val ACK = 8
        const val REJECTED = 16
        const val REARM = 32
        const val TARGET_OFFLINE = 64
        fun decode(bytes: ByteArray): Packet? {
            if (bytes.size != SIZE) return null
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            if (b.int != MAGIC || b.get().toInt() != 1) return null
            val kind = Kind.entries.getOrNull(b.get().toInt()) ?: return null
            val flags = b.short.toInt()
            val p = Packet(kind, b.long, b.long, b.long, b.long, b.float, b.float, flags, b.int)
            return p.takeIf { it.x.isFinite() && it.y.isFinite() && it.sequence >= 0 && it.battery in -1..100 }
        }
    }
}

/** Timestamps are mapped to the phone's monotonic clock by the HELLO/STATUS exchange. */
class InputGate {
    private var node: String? = null
    private var session = 0L
    private var sequence = -1L
    private var controlSequence = -1L
    private var leaseUntil = 0L
    fun hello(source: String, p: Packet, now: Long): Boolean {
        if (node != null && node != source && now < leaseUntil) return false
        if (node != source || session != p.session) { node = source; session = p.session; sequence = -1; controlSequence = -1 }
        leaseUntil = now + 2_500_000_000L
        return true
    }
    fun accept(source: String, p: Packet, now: Long): Boolean {
        if (node != source || session != p.session || now > leaseUntil) return false
        val age = now - p.time
        if (age < -100_000_000L || age > 250_000_000L) return false
        if (p.kind.isMotion) {
            if (p.sequence <= sequence) return false
            sequence = p.sequence
        } else {
            if (p.sequence <= controlSequence) return false
            controlSequence = p.sequence
        }
        return true
    }
    fun isDuplicateControl(source: String, p: Packet, now: Long) = node == source && session == p.session && now <= leaseUntil && p.sequence == controlSequence
    fun reset() { node = null; sequence = -1; controlSequence = -1; leaseUntil = 0 }
}

val Kind.isMotion get() = this == Kind.MOVE || this == Kind.SCROLL || this == Kind.ZOOM
