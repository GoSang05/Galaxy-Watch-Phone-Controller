package dev.galaxy.airmouse.wear

import android.content.Context
import android.hardware.*
import android.os.BatteryManager
import android.os.SystemClock
import dev.galaxy.airmouse.core.*
import dev.galaxy.airmouse.link.WearLink
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import java.security.SecureRandom
import kotlin.math.abs

enum class InputMode { POINTER, SCROLL, TOUCHPAD }
data class WatchState(val active: Boolean=false,val ready: Boolean=false,val peer: String="휴대전화 찾는 중",val nearby: Boolean=false,val dragging: Boolean=false,val mode: InputMode=InputMode.POINTER,val sensitivity: Float=1f,val battery: Int=-1,val rtt: Long=0,val calibrating: Boolean=false,val message: String="휴대전화에서 접근성 서비스를 켜세요")

class WatchController(private val context: Context) : SensorEventListener {
    val state=MutableStateFlow(WatchState())
    private val manager=context.getSystemService(SensorManager::class.java)
    private val battery=context.getSystemService(BatteryManager::class.java)
    private val prefs=context.getSharedPreferences("watch",Context.MODE_PRIVATE)
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val gyro=manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val fusion=manager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val accel=manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val engine=MotionEngine()
    private val calibration=BiasCalibration()
    private var gravity=Vec3.ZERO
    private var acceleration=9.81
    private var fusionAt=0L
    private var link: WearLink?=null
    private var loop: Job?=null
    private var controlJob: Job?=null
    private var session=SecureRandom().nextLong()
    private var moveSequence=0L
    private var controlSequence=0L
    private var offset=0L
    private var bestRtt=Long.MAX_VALUE
    private var lastStatus=0L
    private var lastHello=0L
    private var lastBattery=0L
    private var selectedNode: String?=null
    private var syncAt=0L
    private var calibrationStart=0L
    private var sending=false
    private var dx=0f; private var dy=0f
    private var freezeUntil=0L
    private var phoneSensitivity=1f
    private data class Control(val kind: Kind,val session: Long)
    private var controlQueue=Channel<Control>(16)
    private var expectedAck=-1L
    private var ack: CompletableDeferred<Boolean>?=null
    private var sensorRegistered=false
    private fun now()=SystemClock.elapsedRealtimeNanos()
    init {
        engine.bias=Vec3(prefs.getFloat("bx",0f).toDouble(),prefs.getFloat("by",0f).toDouble(),prefs.getFloat("bz",0f).toDouble())
        state.value=state.value.copy(sensitivity=prefs.getFloat("sensitivity",1f).coerceIn(.5f,2f))
    }
    fun resume() {
        if (link!=null) return
        val endpoint=WearLink(context,"airmouse_phone_v1",::receive)
        link=endpoint; endpoint.start(); lastStatus=0; bestRtt=Long.MAX_VALUE; lastHello=0
        loop=scope.launch {
            while(isActive) {
                val t=now(); val info=endpoint.state.value
                val peerNode=info.node
                if(info.node!=selectedNode) {
                    if(state.value.active) deactivate("연결 기기가 바뀌었습니다 · 다시 시작하세요")
                    selectedNode=info.node; bestRtt=Long.MAX_VALUE; lastHello=0
                    state.value=state.value.copy(ready=false)
                }
                if(t-lastBattery>30_000_000_000L) { lastBattery=t; state.value=state.value.copy(battery=battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(-1,100)) }
                if(t-lastStatus>2_500_000_000L && state.value.ready) deactivate("휴대전화 응답 없음 · 다시 연결 중")
                state.value=state.value.copy(peer=info.name,nearby=info.nearby)
                if(peerNode!=null && t-lastHello>1_000_000_000L) {
                    lastHello=t
                    scope.launch { endpoint.send(peerNode,Packet(Kind.HELLO,session,time=t,flags=if(state.value.active) Packet.ACTIVE else 0,battery=state.value.battery)) }
                }
                val x=dx; val y=dy; dx=0f; dy=0f
                if(state.value.active && state.value.ready && !state.value.calibrating && !sending && peerNode!=null && abs(x)+abs(y)>.01f) {
                    sending=true
                    val p=Packet(if(state.value.mode==InputMode.SCROLL) Kind.SCROLL else Kind.MOVE,session,++moveSequence,t+offset,x=x,y=y,flags=Packet.ACTIVE)
                    scope.launch { try { endpoint.send(peerNode,p) } finally { sending=false } }
                }
                if(state.value.calibrating && t-calibrationStart>12_000_000_000L) finishCalibration(null)
                delay(20)
            }
        }
        controlQueue=Channel(16)
        controlJob=scope.launch {
            for(request in controlQueue) {
                if(request.session!=session) continue
                val kind=request.kind
                val node=endpoint.state.value.node ?: continue
                if(!state.value.active && kind!=Kind.STOP) continue
                val currentSession=request.session
                val seq=++controlSequence; expectedAck=seq
                val completion=CompletableDeferred<Boolean>(); ack=completion
                var delivered=false
                for(attempt in 0..3) {
                    if(currentSession!=session) break
                    endpoint.send(node,Packet(kind,currentSession,seq,now()+offset,flags=if(kind==Kind.STOP) 0 else Packet.ACTIVE))
                    val result=withTimeoutOrNull(180) { completion.await() }
                    if(result!=null) { delivered=true; if(!result) state.value=state.value.copy(message="휴대전화에서 동작을 실행하지 못했습니다"); break }
                }
                ack=null
                if(!delivered && kind!=Kind.STOP) deactivate("명령 응답 시간 초과 · 다시 시작하세요")
            }
        }
    }
    private fun receive(node: String,p: Packet) {
        val endpoint=link ?: return
        if(node!=endpoint.state.value.node || p.session!=session) return
        if(p.kind==Kind.CALIBRATE) { calibrate(); return }
        if(p.kind!=Kind.STATUS) return
        val t=now(); lastStatus=t
        if(p.flags and Packet.ACK!=0) {
            if(p.sequence==expectedAck) ack?.complete(p.flags and Packet.REJECTED==0)
        } else {
            val rtt=t-p.echo
            if(rtt !in 0..500_000_000L) return
            if(rtt<bestRtt || t-syncAt>30_000_000_000L) { bestRtt=rtt; offset=p.time-(p.echo+rtt/2); syncAt=t }
            val ready=p.flags and Packet.READY!=0
            phoneSensitivity=p.x.coerceIn(.3f,3f); engine.deadzone=p.y.coerceIn(.01f,.15f).toDouble()
            state.value=state.value.copy(ready=ready,rtt=rtt/1_000_000,dragging=p.flags and Packet.DRAGGING!=0,
                message=if(ready) { if(state.value.active) "제어 중 · 화면을 벗어나면 자동 정지" else "준비 완료 · 시작을 누르세요" } else "휴대전화의 접근성·입력 수신·잠금을 확인하세요")
            if(!ready && state.value.active) deactivate("휴대전화 입력 수신이 중지되었습니다")
            if(p.flags and Packet.REARM!=0 && state.value.active) deactivate("휴대전화에서 정지되었습니다 · 다시 시작하세요")
        }
    }
    fun toggleActive() {
        if(state.value.active) { deactivate("일시 중지됨"); return }
        if(!state.value.ready || gyro==null) { state.value=state.value.copy(message=if(gyro==null) "자이로스코프가 없습니다" else "휴대전화 연결을 기다리세요"); return }
        session=SecureRandom().nextLong(); moveSequence=0; controlSequence=0; lastHello=0
        state.value=state.value.copy(active=true,dragging=false,message="제어 중 · 손목을 움직이세요")
        engine.reset(); updateSensors()
    }
    fun deactivate(message: String="일시 중지됨") {
        val wasActive=state.value.active
        state.value=state.value.copy(active=false,dragging=false,calibrating=false,message=message)
        if(message.contains("응답 없음")) state.value=state.value.copy(ready=false)
        manager.unregisterListener(this); sensorRegistered=false; engine.reset(); dx=0f; dy=0f
        if(wasActive) controlQueue.trySend(Control(Kind.STOP,session))
    }
    fun action(kind: Kind) {
        if(!state.value.active || state.value.calibrating) return
        freezeUntil=now()+180_000_000L; dx=0f; dy=0f
        if(!controlQueue.trySend(Control(kind,session)).isSuccess) deactivate("명령이 너무 많습니다 · 다시 시작하세요")
    }
    fun toggleDrag() {
        if(state.value.mode==InputMode.SCROLL) return
        val next=!state.value.dragging; action(if(next) Kind.DRAG_START else Kind.DRAG_END)
        state.value=state.value.copy(dragging=next)
    }
    fun mode(value: InputMode) {
        if(state.value.dragging) action(Kind.DRAG_END)
        dx=0f; dy=0f; engine.reset()
        state.value=state.value.copy(mode=value,dragging=false); updateSensors()
    }
    fun sensitivity(delta: Float) {
        val next=(state.value.sensitivity+delta).coerceIn(.5f,2f)
        prefs.edit().putFloat("sensitivity",next).apply(); state.value=state.value.copy(sensitivity=next)
    }
    fun touch(x: Float,y: Float) {
        if(state.value.active && state.value.mode==InputMode.TOUCHPAD && !state.value.calibrating) { dx=(dx+x*1.7f).coerceIn(-80f,80f); dy=(dy+y*1.7f).coerceIn(-80f,80f) }
    }
    fun calibrate() {
        if(!state.value.ready) return
        if(state.value.dragging) action(Kind.DRAG_END)
        calibration.reset(); calibrationStart=now(); dx=0f; dy=0f
        state.value=state.value.copy(calibrating=true,dragging=false,message="손목을 1.5초 이상 가만히 두세요")
        updateSensors()
    }
    private fun finishCalibration(bias: Vec3?) {
        if(bias!=null) {
            engine.bias=bias
            prefs.edit().putFloat("bx",bias.x.toFloat()).putFloat("by",bias.y.toFloat()).putFloat("bz",bias.z.toFloat()).apply()
        }
        state.value=state.value.copy(calibrating=false,message=if(bias!=null) "센서 보정 완료" else "보정 실패 · 손목을 고정하고 다시 시도하세요")
        engine.reset(); updateSensors()
    }
    private fun updateSensors() {
        val needed=state.value.calibrating || (state.value.active && state.value.mode!=InputMode.TOUCHPAD)
        if(!needed) { manager.unregisterListener(this); sensorRegistered=false; return }
        if(sensorRegistered) return
        gravity=Vec3.ZERO; fusionAt=0; sensorRegistered=true
        val registered=gyro?.let { manager.registerListener(this,it,10_000,0) } ?: false
        fusion?.let { manager.registerListener(this,it,20_000,0) }
        accel?.let { manager.registerListener(this,it,20_000,0) }
        if(!registered) deactivate("센서 등록 실패 · 기기를 확인하세요")
    }
    override fun onSensorChanged(event: SensorEvent) {
        when(event.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                val m=FloatArray(9); SensorManager.getRotationMatrixFromVector(m,event.values)
                gravity=Vec3(m[6].toDouble(),m[7].toDouble(),m[8].toDouble())*9.81; fusionAt=event.timestamp
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val v=Vec3(event.values[0].toDouble(),event.values[1].toDouble(),event.values[2].toDouble())
                acceleration=v.length()
                if(event.timestamp-fusionAt>500_000_000L) gravity=if(gravity.length()<1) v else gravity*.92+v*.08
            }
            Sensor.TYPE_GYROSCOPE -> {
                val v=Vec3(event.values[0].toDouble(),event.values[1].toDouble(),event.values[2].toDouble())
                if(state.value.calibrating) { calibration.add(v,acceleration,event.timestamp)?.let { finishCalibration(it) }; return }
                if(!state.value.active || now()<freezeUntil) { engine.reset(); return }
                engine.sensitivity=state.value.sensitivity*phoneSensitivity.toDouble()
                val d=engine.sample(v,gravity,event.timestamp)
                dx=(dx+d.x).coerceIn(-80f,80f); dy=(dy+d.y).coerceIn(-80f,80f)
            }
        }
    }
    override fun onAccuracyChanged(sensor: Sensor?,accuracy: Int)=Unit
    fun pause() {
        val endpoint=link; val node=endpoint?.state?.value?.node
        val stop=Packet(Kind.STOP,session,++controlSequence,now()+offset)
        deactivate(); loop?.cancel(); controlJob?.cancel(); controlQueue.close(); link=null
        state.value=state.value.copy(ready=false)
        scope.launch { try { if(node!=null) endpoint?.send(node,stop) } finally { endpoint?.close() } }
    }
    fun destroy() { manager.unregisterListener(this); link?.close(); link=null; scope.cancel() }
}
