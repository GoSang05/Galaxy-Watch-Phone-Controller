package dev.galaxy.airmouse.mobile

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.res.Configuration
import android.os.*
import android.view.accessibility.AccessibilityEvent
import dev.galaxy.airmouse.core.*
import dev.galaxy.airmouse.link.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

class AirMouseService : AccessibilityService() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var link: WearLink?=null
    private lateinit var overlay: CursorOverlay
    private lateinit var gestures: GestureEngine
    private lateinit var settings: SettingsStore
    private lateinit var remotes: RemoteStore
    private var network=RemoteSettings()
    private var client: LanClient?=null
    private var server: LanServer?=null
    private var networkObservation: Job?=null
    private val gate=InputGate()
    private var session=0L; private var lastHello=0L
    private var source: String?=null
    private var remoteActive=false; private var armed=false
    private var hidActive=false
    private val retiredSessions=linkedSetOf<Long>()
    private var pendingAck: Long?=null
    private var lastAck: Pair<Long,Boolean>?=null
    private var scrollX=0f; private var scrollY=0f; private var zoom=0f
    private var lastMotion=0L
    private fun now()=SystemClock.elapsedRealtimeNanos()

    override fun onServiceConnected() {
        ServiceBridge.service=this
        settings=SettingsStore(this); remotes=RemoteStore(this); overlay=CursorOverlay(this)
        gestures=GestureEngine(this) { message -> ServiceBridge.state.value=ServiceBridge.state.value.copy(error=message) }
        ServiceBridge.state.value=ServiceStatus(running=true)
        configureNetwork(force=true)
        scope.launch {
            HidBridge.state.map { it.running }.distinctUntilChanged().collect { active ->
                if(active!=hidActive) { retireSession(); stopInput(); hidActive=active }
            }
        }
        scope.launch {
            while(isActive) {
                if(network.receiver && !receiverAvailable()) stopInput()
                if(!network.receiver && (now()-lastHello>2_500_000_000L || !wearAvailable())) {
                    if(remoteActive) retireSession()
                    if(remoteActive) client?.send(Packet(Kind.STOP,0))
                    stopInput()
                    if(now()-lastHello>2_500_000_000L) ServiceBridge.state.value=ServiceBridge.state.value.copy(watch="워치 응답 없음",battery=-1)
                }
                // A stalled gesture must not replay buffered motion much later.
                if(now()-lastMotion>250_000_000L) { scrollX=0f; scrollY=0f; zoom=0f }
                if(remoteActive && !gestures.dragging) {
                    if(abs(zoom)>.006f) {
                        if(gestures.action(Kind.ZOOM,overlay.bounds.x,overlay.bounds.y,zoom.coerceIn(-.7f,.7f))) zoom=0f
                    } else if(abs(scrollX)+abs(scrollY)>4f) {
                        if(gestures.action(Kind.SCROLL,overlay.bounds.x,overlay.bounds.y,scrollX.coerceIn(-360f,360f),scrollY.coerceIn(-360f,360f))) { scrollX=0f; scrollY=0f }
                    }
                }
                if(remoteActive && client==null && !hidActive) { overlay.dragging=gestures.dragging; overlay.redraw() }
                delay(50)
            }
        }
    }

    private fun unlocked() = !getSystemService(KeyguardManager::class.java).isKeyguardLocked && getSystemService(PowerManager::class.java).isInteractive
    // A registered remote target may be controlled while the relay phone's screen is off.
    // The receiving Android device independently enforces its own unlock/consent state.
    private fun wearAvailable()=settings.state.value.enabled && !network.receiver && (hidActive || network.selected.isNotEmpty() || unlocked())
    private fun receiverAvailable()=settings.state.value.enabled && network.receiver && !hidActive && unlocked()

    private fun configureNetwork(force: Boolean=false) {
        remotes.refresh()
        val next=remotes.state.value
        if(!force && next==network) return
        if(!force) { retireSession(); stopInput() }
        networkObservation?.cancel(); client?.close(); server?.close(); client=null; server=null
        link?.close(); link=null
        network=next; gate.reset(); pendingAck=null; lastAck=null; source=null; lastHello=0L
        if(next.receiver) {
            val receiver=LanServer(LanPairing("",40678,remotes.receiverToken).key(),::receiverAvailable,
                { p -> settings.refresh(); processLocal(p) },::stopInput)
            server=receiver; receiver.start()
            networkObservation=scope.launch { receiver.state.collect {
                NetworkBridge.state.value=it
                if(!it.connected) stopInput()
            } }
        } else {
            link=WearLink(this,"airmouse_watch_v1",::receive).also { it.start() }
            val target=next.targets.firstOrNull { it.id==next.selected }
            val pairing=target?.let { LanPairing.parse(it.code) }
            if(pairing!=null) {
                val sender=LanClient(pairing); client=sender; sender.start()
                networkObservation=scope.launch { sender.state.collect {
                    NetworkBridge.state.value=it
                    if(!it.ready) { overlay.hide(); scrollX=0f; scrollY=0f; zoom=0f }
                } }
            } else NetworkBridge.state.value=LanState(true,true,"휴대전화 제어")
        }
    }

    private fun receive(node: String,p: Packet) {
        if(network.receiver) return
        settings.refresh(); overlay.settings=settings.state.value
        val t=now()
        if(p.kind==Kind.HELLO) {
            if(p.session in retiredSessions) { status(node,p,false); return }
            if(!gate.hello(node,p,t)) return
            if(session!=p.session) {
                if(source!=null) retireSession()
                stopInput(); session=p.session; pendingAck=null; lastAck=null
            }
            source=node; lastHello=t
            armed=p.flags and Packet.ACTIVE!=0 && p.session !in retiredSessions && wearAvailable()
            if(!armed) stopInput()
            ServiceBridge.state.value=ServiceBridge.state.value.copy(watch=link?.state?.value?.name ?: "워치",battery=p.battery,error=link?.state?.value?.error)
            status(node,p,false); return
        }
        if(!wearAvailable()) { retireSession(); stopInput(); status(node,p,false); return }
        if(!gate.accept(node,p,t)) {
            if(!p.kind.isMotion && gate.isDuplicateControl(node,p,t) && pendingAck!=p.sequence) {
                status(node,p,true,lastAck?.takeIf { it.first==p.sequence }?.second==false)
            }
            return
        }
        if(p.kind==Kind.STOP) {
            client?.send(p); retireSession(); stopInput(); status(node,p,true); return
        }
        if(!armed || p.flags and Packet.ACTIVE==0) return
        if(p.kind==Kind.NEXT_TARGET) {
            // Acknowledge before retiring the old input session.
            status(node,p,true)
            remotes.next(); configureNetwork(); return
        }
        remoteActive=true
        val sender=client
        if(hidActive) {
            overlay.hide()
            val accepted=HidBridge.send(transformMove(p))
            if(!p.kind.isMotion) { lastAck=p.sequence to accepted; status(node,p,true,!accepted) }
        } else if(sender!=null) {
            overlay.hide()
            val forwarded=transformMove(p)
            if(p.kind.isMotion) sender.send(forwarded)
            else {
                pendingAck=p.sequence
                sender.send(forwarded) { accepted ->
                    if(session==p.session && source==node) {
                        pendingAck=null; lastAck=p.sequence to accepted; status(node,p,true,!accepted)
                    }
                }
            }
        } else {
            val accepted=processLocal(p)
            if(!p.kind.isMotion) { lastAck=p.sequence to accepted; status(node,p,true,!accepted) }
        }
        ServiceBridge.state.value=ServiceBridge.state.value.copy(active=true,dragging=gestures.dragging,latencyMs=((t-p.time)/1_000_000).coerceAtLeast(0))
    }

    private fun transformMove(p: Packet): Packet {
        val s=settings.state.value
        return if(p.kind==Kind.MOVE) p.copy(
            x=(if(s.swapAxes) p.y else p.x)*s.speed*(if(s.invertX) -1 else 1),
            y=(if(s.swapAxes) p.x else p.y)*s.speed*(if(s.invertY) -1 else 1)) else p
    }

    /** Runs on Main for both local watch input and authenticated tablet input. */
    private fun processLocal(p: Packet): Boolean {
        if(p.kind==Kind.STOP) { stopInput(); return true }
        val s=settings.state.value
        overlay.settings=s
        try { overlay.show() } catch(e: Exception) {
            stopInput(); ServiceBridge.state.value=ServiceBridge.state.value.copy(error=e.localizedMessage); return false
        }
        remoteActive=true
        var dx=if(s.swapAxes && p.kind==Kind.MOVE) p.y else p.x
        var dy=if(s.swapAxes && p.kind==Kind.MOVE) p.x else p.y
        if(p.kind==Kind.MOVE) {
            dx*=s.speed*(if(s.invertX) -1 else 1); dy*=s.speed*(if(s.invertY) -1 else 1)
        }
        val accepted=when(p.kind) {
            Kind.MOVE -> { overlay.move(dx.coerceIn(-160f,160f),dy.coerceIn(-160f,160f)); gestures.move(overlay.bounds.x,overlay.bounds.y); true }
            Kind.SCROLL -> {
                zoom=0f; lastMotion=now()
                scrollX=(scrollX+dx*2f).coerceIn(-400f,400f); scrollY=(scrollY+dy*2f).coerceIn(-400f,400f); true
            }
            Kind.ZOOM -> {
                scrollX=0f; scrollY=0f; lastMotion=now(); zoom=(zoom+p.x).coerceIn(-1f,1f); true
            }
            Kind.CLICK,Kind.DOUBLE_CLICK,Kind.LONG_PRESS,Kind.DRAG_START,Kind.DRAG_END,Kind.RECENTS,Kind.HOME,Kind.BACK -> {
                scrollX=0f; scrollY=0f; zoom=0f
                gestures.action(p.kind,overlay.bounds.x,overlay.bounds.y)
            }
            else -> false
        }
        if(!accepted) ServiceBridge.state.value=ServiceBridge.state.value.copy(error="현재 동작을 실행할 수 없습니다. 이전 제스처가 끝난 뒤 다시 시도하세요")
        ServiceBridge.state.value=ServiceBridge.state.value.copy(active=true,dragging=gestures.dragging)
        return accepted
    }

    private fun status(node: String,p: Packet,ack: Boolean,rejected: Boolean=false) {
        val targetIndex=if(hidActive) -1 else network.targets.indexOfFirst { it.id==network.selected }+1
        val reply=Packet(Kind.STATUS,p.session,p.sequence,now(),p.time,x=targetIndex.toFloat(),y=(network.targets.size+1).toFloat(),
            flags=(if(wearAvailable()) Packet.READY else 0) or (if(gestures.dragging) Packet.DRAGGING else 0) or
                (if(ack) Packet.ACK else 0) or (if(rejected) Packet.REJECTED else 0) or
                (if(p.session in retiredSessions) Packet.REARM else 0) or
                (if((hidActive && !HidBridge.state.value.connected) || (!hidActive && client!=null && client?.state?.value?.ready!=true)) Packet.TARGET_OFFLINE else 0))
        val endpoint=link
        scope.launch { endpoint?.send(node,reply) }
    }
    fun refreshSettings() {
        settings.refresh(); overlay.settings=settings.state.value; configureNetwork()
        if(!settings.state.value.enabled) { client?.send(Packet(Kind.STOP,0)); retireSession(); stopInput() }
    }
    private fun stopInput() {
        if(remoteActive) HidBridge.release()
        remoteActive=false; scrollX=0f; scrollY=0f; zoom=0f
        if(::gestures.isInitialized) gestures.release()
        if(::overlay.isInitialized) overlay.hide()
        ServiceBridge.state.value=ServiceBridge.state.value.copy(active=false,dragging=false)
    }
    private fun retireSession() { armed=false; retiredSessions.add(session); if(retiredSessions.size>32) retiredSessions.remove(retiredSessions.first()) }
    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); stopInput(); if(::overlay.isInitialized) overlay.resize() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?)=Unit
    override fun onInterrupt() { client?.send(Packet(Kind.STOP,0)); stopInput(); gate.reset() }
    override fun onDestroy() {
        stopInput(); HidBridge.stop(this); link?.close(); client?.close(); server?.close(); scope.cancel(); gate.reset()
        NetworkBridge.state.value=LanState(); ServiceBridge.service=null; ServiceBridge.state.value=ServiceStatus(); super.onDestroy()
    }
}
