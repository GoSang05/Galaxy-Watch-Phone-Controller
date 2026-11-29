package dev.galaxy.airmouse.link

import android.content.Context
import com.google.android.gms.wearable.*
import dev.galaxy.airmouse.core.Packet
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.tasks.await

data class LinkState(val node: String? = null, val name: String = "연결할 기기 찾는 중", val nearby: Boolean = false, val error: String? = null)

/** Owned by the visible watch activity or phone accessibility service. No persistent input queue. */
class WearLink(context: Context, private val peerCapability: String, private val receive: (String, Packet) -> Unit) : MessageClient.OnMessageReceivedListener {
    private val app = context.applicationContext
    private val messages = Wearable.getMessageClient(app)
    private val capabilities = Wearable.getCapabilityClient(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val state = MutableStateFlow(LinkState())
    private var started = false
    fun start() {
        if (started) return
        started = true
        messages.addListener(this).addOnFailureListener { state.value = state.value.copy(error = it.localizedMessage) }
        scope.launch {
            while (isActive) {
                try {
                    val nodes = withTimeout(2000) { capabilities.getCapability(peerCapability, CapabilityClient.FILTER_REACHABLE).await().nodes }
                    val node = nodes.firstOrNull { it.id == state.value.node && it.isNearby }
                        ?: nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull()
                    state.value = if (node == null) LinkState() else LinkState(node.id, node.displayName, node.isNearby)
                } catch (e: Exception) {
                    if (e is CancellationException && e !is TimeoutCancellationException) throw e
                    state.value = LinkState(error = e.localizedMessage ?: "Google Play 서비스 연결 실패")
                }
                delay(2500)
            }
        }
    }
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != Packet.PATH) return
        val packet = Packet.decode(event.data) ?: return
        scope.launch { receive(event.sourceNodeId, packet) }
    }
    suspend fun send(node: String, packet: Packet): Boolean = try {
        withTimeout(350) { messages.sendMessage(node, Packet.PATH, packet.encode()).await() }
        true
    } catch (e: Exception) {
        if (e is CancellationException && e !is TimeoutCancellationException) throw e
        state.value = state.value.copy(error = e.localizedMessage ?: "전송 시간 초과")
        false
    }
    fun close() { started = false; messages.removeListener(this); scope.cancel() }
}
