package dev.galaxy.airmouse.mobile

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.res.Configuration
import android.os.*
import android.view.accessibility.AccessibilityEvent
import dev.galaxy.airmouse.core.*
import dev.galaxy.airmouse.link.WearLink
import kotlinx.coroutines.*

class AirMouseService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private lateinit var link: WearLink
    private lateinit var overlay: CursorOverlay
    private lateinit var gestures: GestureEngine
    private lateinit var settings: SettingsStore
    private val gate=InputGate()
    private var session=0L
    private var lastHello=0L
    private var source: String?=null
    private var remoteActive=false
    private var armed=false
    private val retiredSessions=linkedSetOf<Long>()
    private var scrollX=0f; private var scrollY=0f
    private fun now() = SystemClock.elapsedRealtimeNanos()
    override fun onServiceConnected() {
        ServiceBridge.service=this
        settings=SettingsStore(this); overlay=CursorOverlay(this)
        gestures=GestureEngine(this) { message -> ServiceBridge.state.value=ServiceBridge.state.value.copy(error=message) }
        link=WearLink(this,"airmouse_watch_v1",::receive); link.start()
        ServiceBridge.state.value=ServiceStatus(running=true)
        scope.launch {
            while (isActive) {
                if (now()-lastHello>2_500_000_000L || !available()) {
                    if(remoteActive) retireSession()
                    stopInput(); if (now()-lastHello>2_500_000_000L) ServiceBridge.state.value=ServiceBridge.state.value.copy(watch="워치 응답 없음",battery=-1)
                }
                if (remoteActive && !gestures.dragging && (kotlin.math.abs(scrollX)+kotlin.math.abs(scrollY)>4)) {
                    if (gestures.action(Kind.SCROLL,overlay.bounds.x,overlay.bounds.y,scrollX.coerceIn(-360f,360f),scrollY.coerceIn(-360f,360f))) { scrollX=0f; scrollY=0f }
                }
                if (remoteActive) { overlay.dragging=gestures.dragging; overlay.redraw() }
                delay(100)
            }
        }
    }
    private fun available() = settings.state.value.enabled && !getSystemService(KeyguardManager::class.java).isKeyguardLocked && getSystemService(PowerManager::class.java).isInteractive
    private fun receive(node: String,p: Packet) {
        settings.refresh(); overlay.settings=settings.state.value
        val t=now()
        if (p.kind==Kind.HELLO) {
            if (p.session in retiredSessions) { status(node,p,false); return }
            if (!gate.hello(node,p,t)) return
            if (session!=p.session) { if(source!=null) retireSession(); stopInput(); session=p.session }
            source=node; lastHello=t
            armed=p.flags and Packet.ACTIVE!=0 && p.session !in retiredSessions && available()
            if (!armed) stopInput()
            ServiceBridge.state.value=ServiceBridge.state.value.copy(watch=link.state.value.name,battery=p.battery,error=link.state.value.error)
            status(node,p,false); return
        }
        if (!available()) { retireSession(); stopInput(); status(node,p,false); return }
        if (!gate.accept(node,p,t)) {
            if (p.kind!=Kind.MOVE && p.kind!=Kind.SCROLL && gate.isDuplicateControl(node,p,t)) status(node,p,true)
            return
        }
        if (p.kind==Kind.STOP) { retireSession(); stopInput(); status(node,p,true); return }
        if (!armed) return
        if (p.flags and Packet.ACTIVE==0) return
        remoteActive=true
        try { overlay.show() } catch (e: Exception) { stopInput(); ServiceBridge.state.value=ServiceBridge.state.value.copy(error=e.localizedMessage); return }
        val s=settings.state.value
        var dx=if(s.swapAxes) p.y else p.x
        var dy=if(s.swapAxes) p.x else p.y
        dx*=s.speed*(if(s.invertX) -1 else 1); dy*=s.speed*(if(s.invertY) -1 else 1)
        when(p.kind) {
            Kind.MOVE -> { overlay.move(dx.coerceIn(-160f,160f),dy.coerceIn(-160f,160f)); gestures.move(overlay.bounds.x,overlay.bounds.y) }
            Kind.SCROLL -> { scrollX=(scrollX+dx*2).coerceIn(-400f,400f); scrollY=(scrollY+dy*2).coerceIn(-400f,400f) }
            Kind.CLICK,Kind.DOUBLE_CLICK,Kind.LONG_PRESS,Kind.DRAG_START,Kind.DRAG_END -> {
                val accepted=gestures.action(p.kind,overlay.bounds.x,overlay.bounds.y)
                if (!accepted) ServiceBridge.state.value=ServiceBridge.state.value.copy(error="이전 제스처가 끝난 후 다시 시도하세요")
                status(node,p,true,!accepted)
            }
            else -> Unit
        }
        ServiceBridge.state.value=ServiceBridge.state.value.copy(active=true,dragging=gestures.dragging,latencyMs=((t-p.time)/1_000_000).coerceAtLeast(0))
    }
    private fun status(node: String,p: Packet,ack: Boolean,rejected: Boolean=false) {
        val s=settings.state.value
        val reply=Packet(Kind.STATUS,p.session,p.sequence,now(),p.time,s.watchSensitivity,s.deadzone,
            (if(available()) Packet.READY else 0) or (if(gestures.dragging) Packet.DRAGGING else 0) or (if(ack) Packet.ACK else 0) or (if(rejected) Packet.REJECTED else 0) or (if(p.session in retiredSessions) Packet.REARM else 0))
        scope.launch { link.send(node,reply) }
    }
    fun refreshSettings() { settings.refresh(); overlay.settings=settings.state.value; if (!available()) { retireSession(); stopInput() } }
    fun calibrateWatch() { source?.let { node -> scope.launch { link.send(node,Packet(Kind.CALIBRATE,session,time=now())) } } }
    private fun stopInput() {
        remoteActive=false; scrollX=0f; scrollY=0f
        if (::gestures.isInitialized) gestures.release()
        if (::overlay.isInitialized) overlay.hide()
        ServiceBridge.state.value=ServiceBridge.state.value.copy(active=false,dragging=false)
    }
    private fun retireSession() { armed=false; retiredSessions.add(session); if(retiredSessions.size>32) retiredSessions.remove(retiredSessions.first()) }
    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); stopInput(); if (::overlay.isInitialized) overlay.resize() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() { stopInput(); gate.reset() }
    override fun onDestroy() {
        stopInput(); if(::link.isInitialized) link.close(); scope.cancel(); gate.reset()
        ServiceBridge.service=null; ServiceBridge.state.value=ServiceStatus(); super.onDestroy()
    }
}
