package dev.galaxy.airmouse.link

import dev.galaxy.airmouse.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import java.net.*
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

data class LanState(val connected: Boolean=false,val ready: Boolean=false,val message: String="연결 대기")

/** Phone-to-receiver link. Motion is conflated per kind; reliable controls have a
 * small bounded queue and explicit receiver acknowledgements. No replay on reconnect.
 */
class LanClient(private val pairing: LanPairing) {
    val state=MutableStateFlow(LanState())
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    @Volatile private var socket: Socket?=null
    private data class Request(val packet: Packet,val queued: Long,val complete: (Boolean)->Unit)
    private val controls=Channel<Request>(16)
    private val motions=ConcurrentHashMap<Kind,Request>()
    private var started=false
    private suspend fun finish(request: Request,ok: Boolean) = withContext(Dispatchers.Main.immediate) { request.complete(ok) }
    fun send(p: Packet,complete: (Boolean)->Unit={}) {
        if(!state.value.ready) { complete(false); return }
        if(p.kind in setOf(Kind.RECENTS,Kind.BACK,Kind.HOME,Kind.STOP)) motions.clear()
        val request=Request(p,System.nanoTime(),complete)
        if(p.kind.isMotion) motions[p.kind]=request
        else if(!controls.trySend(request).isSuccess) complete(false)
    }
    fun start() {
        if(started) return
        started=true
        scope.launch {
            while(isActive) {
                try {
                    state.value=LanState(message="연결 중")
                    val s=Socket(); socket=s
                    s.tcpNoDelay=true; s.keepAlive=true; s.soTimeout=1500
                    s.connect(InetSocketAddress(pairing.host,pairing.port),1500)
                    val wire=LanSecure.connect(s,pairing.key(),false)
                    val session=SecureRandom().nextLong(); var sequence=0L; var offset=0L
                    var helloAt=0L; var bestRtt=Long.MAX_VALUE; var syncAt=0L
                    fun exchange(packet: Packet): Packet {
                        wire.write(packet)
                        val reply=wire.read()
                        check(reply.kind==Kind.STATUS && reply.session==session && reply.sequence==packet.sequence && reply.echo==packet.time)
                        return reply
                    }
                    while(isActive) {
                        var t=System.nanoTime()
                        if(t-helloAt>1_000_000_000L || helloAt==0L) {
                            val reply=exchange(Packet(Kind.HELLO,session,++sequence,t,flags=Packet.ACTIVE))
                            val rtt=System.nanoTime()-t
                            if(rtt<bestRtt || t-syncAt>30_000_000_000L) { bestRtt=rtt; offset=reply.time-(t+rtt/2); syncAt=t }
                            helloAt=t
                            state.value=LanState(true,reply.flags and Packet.READY!=0,if(reply.flags and Packet.READY!=0) "연결됨" else "수신 기기 잠금·접근성 확인")
                        }
                        val batch=buildList {
                            withTimeoutOrNull(15) { controls.receive() }?.let { add(it) }
                            for(kind in listOf(Kind.MOVE,Kind.SCROLL,Kind.ZOOM)) motions.remove(kind)?.let { add(it) }
                        }
                        for(request in batch) {
                            t=System.nanoTime()
                            if(!state.value.ready || t-request.queued>250_000_000L) { finish(request,false); continue }
                            val p=request.packet.copy(session=session,sequence=++sequence,time=t+offset,flags=Packet.ACTIVE)
                            val reply=try { exchange(p) } catch(e: Exception) { finish(request,false); throw e }
                            finish(request,reply.flags and Packet.REJECTED==0)
                        }
                    }
                } catch(e: Exception) {
                    if(e is CancellationException) throw e
                    state.value=LanState(message="연결 끊김 · 주소·연결키·수신 앱 확인")
                } finally {
                    runCatching { socket?.close() }; socket=null
                    motions.clear()
                    while(true) { val r=controls.tryReceive().getOrNull() ?: break; withContext(NonCancellable+Dispatchers.Main.immediate) { r.complete(false) } }
                }
                delay(1500)
            }
        }
    }
    fun close() { runCatching { socket?.close() }; scope.cancel(); state.value=LanState(); motions.clear() }
}

/** Enabled explicitly on the tablet. Authentication precedes callbacks and a
 * disconnected/expired lease releases the local cursor and all held gestures.
 */
class LanServer(private val key: ByteArray,private val ready: ()->Boolean,
    private val input: (Packet)->Boolean,private val stopped: ()->Unit,private val port: Int=40678) {
    val state=MutableStateFlow(LanState(message="수신 시작 중"))
    @Volatile var boundPort=0; private set
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    @Volatile private var listener: ServerSocket?=null
    @Volatile private var socket: Socket?=null
    fun start() {
        scope.launch {
            try {
                val server=ServerSocket(); listener=server; server.reuseAddress=true
                server.bind(InetSocketAddress(port)); boundPort=server.localPort
                state.value=LanState(message="수신 대기 · 포트 40678")
                while(isActive) {
                    var authenticated=false
                    try {
                        val s=server.accept(); socket=s; s.tcpNoDelay=true; s.soTimeout=2500
                        val wire=LanSecure.connect(s,key,true)
                        val gate=InputGate(); var session: Long?=null
                        while(isActive) {
                            val p=wire.read(); val t=System.nanoTime()
                            if(session==null) { check(p.kind==Kind.HELLO); session=p.session; authenticated=true }
                            check(p.session==session)
                            val available=withContext(Dispatchers.Main.immediate) { ready() }
                            var accepted=false
                            if(p.kind==Kind.HELLO) {
                                gate.hello("lan",p,t); accepted=true
                                state.value=LanState(true,available,if(available) "휴대전화 연결됨" else "화면 잠금·접근성 확인")
                            } else if(gate.accept("lan",p,t)) {
                                accepted=withContext(Dispatchers.Main.immediate) { available && input(p) }
                            }
                            wire.write(Packet(Kind.STATUS,p.session,p.sequence,System.nanoTime(),p.time,
                                flags=(if(available) Packet.READY else 0) or Packet.ACK or (if(!accepted) Packet.REJECTED else 0)))
                        }
                    } catch(e: Exception) {
                        if(e is CancellationException) throw e
                    } finally {
                        runCatching { socket?.close() }; socket=null
                        if(authenticated) withContext(NonCancellable+Dispatchers.Main.immediate) { stopped() }
                        state.value=LanState(message="수신 대기 · 포트 40678")
                    }
                }
            } catch(e: Exception) {
                if(e is CancellationException) throw e
                state.value=LanState(message="수신 시작 실패 · 다른 수신 앱·네트워크 확인")
            } finally { runCatching { listener?.close() }; listener=null }
        }
    }
    fun close() { runCatching { listener?.close() }; runCatching { socket?.close() }; scope.cancel() }
}
