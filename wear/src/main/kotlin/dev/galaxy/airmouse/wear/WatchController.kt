package dev.galaxy.airmouse.wear

import android.content.Context
import android.os.BatteryManager
import android.os.SystemClock
import dev.galaxy.airmouse.core.*
import dev.galaxy.airmouse.link.WearLink
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import java.security.SecureRandom

data class WatchState(val ready: Boolean = false, val message: String = "휴대전화 연결 대기", val battery: Int = -1, val rtt: Long = 0)

/** Sensor-free touch input: a visible activity automatically handshakes with the phone. */
class WatchController(private val context: Context) {
    val state = MutableStateFlow(WatchState())
    private val lifetime = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val battery = context.getSystemService(BatteryManager::class.java)
    private val random = SecureRandom()
    private val motion = TouchpadBuffer()
    private var connection: CoroutineScope? = null
    private var link: WearLink? = null
    private var session = random.nextLong()
    private var movementSequence = 0L
    private var commandSequence = 0L
    private var selectedNode: String? = null
    private var offset = 0L
    private var bestRtt = Long.MAX_VALUE
    private var syncAt = 0L
    private var lastStatus = 0L
    private var lastHello = 0L
    private var lastBattery = 0L
    private var sending = false
    private data class Command(val kind: Kind, val session: Long)
    private var commands = Channel<Command>(16)
    private var expectedAck = -1L
    private var acknowledgement: CompletableDeferred<Boolean>? = null
    private fun now() = SystemClock.elapsedRealtimeNanos()

    private fun freshSession(message: String) {
        session = random.nextLong()
        movementSequence = 0; commandSequence = 0; expectedAck = -1
        acknowledgement?.complete(false)
        motion.clear(); lastHello = 0; lastStatus = 0
        state.value = state.value.copy(ready = false, message = message)
    }

    fun resume() {
        if (link != null) return
        freshSession("휴대전화 연결 대기")
        bestRtt = Long.MAX_VALUE; selectedNode = null; sending = false
        val owner = CoroutineScope(SupervisorJob(lifetime.coroutineContext[Job]) + Dispatchers.Main.immediate)
        connection = owner
        val endpoint = WearLink(context, "airmouse_phone_v1", ::receive)
        link = endpoint; endpoint.start()
        commands = Channel(16)
        owner.launch {
            while (isActive) {
                val t = now()
                val info = endpoint.state.value
                val node = info.node
                if (node != selectedNode) {
                    selectedNode = node; bestRtt = Long.MAX_VALUE
                    freshSession("휴대전화 연결 대기")
                }
                if (lastBattery == 0L || t - lastBattery > 30_000_000_000L) {
                    lastBattery = t
                    state.value = state.value.copy(battery = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(-1, 100))
                }
                if (state.value.ready && t - lastStatus > 2_500_000_000L) freshSession("연결 복구 중")
                if (node != null && t - lastHello > 1_000_000_000L) {
                    lastHello = t
                    val hello = Packet(Kind.HELLO, session, time = t, flags = Packet.ACTIVE, battery = state.value.battery)
                    owner.launch { endpoint.send(node, hello) }
                }
                val frame = motion.drain()
                if (state.value.ready && !sending && node != null && frame.isNotEmpty()) {
                    sending = true
                    val packets = frame.map { Packet(it.kind, session, ++movementSequence, t + offset, x = it.x, y = it.y, flags = Packet.ACTIVE) }
                    owner.launch {
                        try { for (packet in packets) endpoint.send(node, packet) }
                        finally { sending = false }
                    }
                }
                if (node == null && info.error != null) state.value = state.value.copy(message = "휴대전화 연결을 확인하세요")
                delay(20)
            }
        }
        owner.launch {
            for (request in commands) {
                if (!state.value.ready || request.session != session) continue
                val node = endpoint.state.value.node ?: continue
                val sequence = ++commandSequence
                expectedAck = sequence
                val completion = CompletableDeferred<Boolean>()
                acknowledgement = completion
                var delivered = false
                for (attempt in 0..3) {
                    if (request.session != session) break
                    endpoint.send(node, Packet(request.kind, request.session, sequence, now() + offset, flags = Packet.ACTIVE))
                    if (withTimeoutOrNull(180) { completion.await() } != null) { delivered = true; break }
                }
                acknowledgement = null
                if (!delivered && request.session == session) freshSession("연결 복구 중")
            }
        }
    }

    private fun receive(node: String, packet: Packet) {
        if (node != link?.state?.value?.node || packet.session != session || packet.kind != Kind.STATUS) return
        if (packet.flags and Packet.ACK != 0) {
            if (packet.sequence == expectedAck) acknowledgement?.complete(packet.flags and Packet.REJECTED == 0)
            if(packet.flags and Packet.REJECTED!=0) state.value=state.value.copy(message="동작 거부 · 수신 기기 확인")
            return
        }
        val t = now()
        val rtt = t - packet.echo
        if (rtt !in 0..500_000_000L) return
        if (rtt < bestRtt || t - syncAt > 30_000_000_000L) {
            bestRtt = rtt; offset = packet.time - (packet.echo + rtt / 2); syncAt = t
        }
        lastStatus = t
        val ready = packet.flags and Packet.READY != 0
        if (ready && packet.flags and Packet.REARM != 0) { freshSession("연결 복구 중"); return }
        if (!ready) motion.clear()
        val target=if(packet.x<0) "Bluetooth" else if(packet.x<1) "휴대전화" else "기기 ${packet.x.toInt()+1}"
        state.value = state.value.copy(ready = ready, rtt = rtt / 1_000_000, message = if (ready) "$target · ${if(packet.flags and Packet.TARGET_OFFLINE!=0) "연결 대기" else "연결됨"}" else "휴대전화 접근성·잠금 확인")
    }

    fun move(dx: Float, dy: Float, elapsedMillis: Long) { if (state.value.ready) motion.move(dx, dy, elapsedMillis) }
    fun scroll(dx: Float, dy: Float) { if (state.value.ready) motion.scroll(dx,dy) }
    fun zoom(logScale: Float) { if(state.value.ready) motion.zoom(logScale) }
    fun action(kind: Kind) {
        if (!state.value.ready || kind !in setOf(Kind.CLICK, Kind.DOUBLE_CLICK, Kind.LONG_PRESS,Kind.RECENTS,Kind.HOME,Kind.BACK,Kind.NEXT_TARGET)) return
        if(kind in setOf(Kind.RECENTS,Kind.BACK,Kind.HOME)) motion.clear()
        if (!commands.trySend(Command(kind, session)).isSuccess) freshSession("연결 복구 중")
    }
    fun pause() {
        val endpoint = link
        val node = endpoint?.state?.value?.node
        val stop = Packet(Kind.STOP, session, ++commandSequence, now() + offset)
        state.value = state.value.copy(ready = false)
        motion.clear(); connection?.cancel(); connection = null; commands.close(); link = null
        lifetime.launch { try { if (node != null) endpoint.send(node, stop) } finally { endpoint?.close() } }
    }
    fun destroy() { connection?.cancel(); link?.close(); lifetime.cancel() }
}
