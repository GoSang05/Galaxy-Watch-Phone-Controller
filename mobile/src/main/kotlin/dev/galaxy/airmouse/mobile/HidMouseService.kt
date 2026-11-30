package dev.galaxy.airmouse.mobile

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.bluetooth.*
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import dev.galaxy.airmouse.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.FileDescriptor
import java.io.PrintWriter

data class HidHost(val address: String,val name: String)
data class HidState(val permission: Boolean=false,val bluetooth: Boolean=false,val hosts: List<HidHost> = emptyList(),
    val running: Boolean=false,val registered: Boolean=false,val connected: Boolean=false,val host: String="",
    val message: String="중지됨",val error: String?=null,val pairing: Boolean=false)

object HidBridge {
    val state=MutableStateFlow(HidState())
    internal var service: HidMouseService?=null
    fun allowed(context: Context)=Build.VERSION.SDK_INT<31 || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED
    fun canAdvertise(context: Context)=Build.VERSION.SDK_INT<31 || context.checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE)==PackageManager.PERMISSION_GRANTED
    @SuppressLint("MissingPermission")
    internal fun isComputer(device: BluetoothDevice)=isSupportedHidHost(device.bluetoothClass?.deviceClass)
    @SuppressLint("MissingPermission")
    fun refresh(context: Context) {
        val allowed=allowed(context)
        try {
            val adapter=context.getSystemService(BluetoothManager::class.java)?.adapter
            val enabled=allowed && adapter?.isEnabled==true
            val hosts=if(enabled) adapter!!.bondedDevices.filter(::isComputer).map { HidHost(it.address,it.name ?: "페어링된 PC") }.sortedBy { it.name } else emptyList()
            state.value=state.value.copy(permission=allowed,bluetooth=enabled,hosts=hosts)
        } catch(_: SecurityException) { state.value=state.value.copy(permission=false,hosts=emptyList()) }
    }
    fun start(context: Context,address: String) {
        if(!allowed(context)) return
        // Explicit UI action starts the connectedDevice foreground service.
        runCatching { context.startForegroundService(Intent(context,HidMouseService::class.java).putExtra("host",address)) }
            .onFailure { state.value=state.value.copy(error="앱을 화면에 연 상태에서 Bluetooth 연결을 다시 시작하세요") }
    }
    fun preparePairing(context: Context) {
        if(!allowed(context)) return
        runCatching { context.startForegroundService(Intent(context,HidMouseService::class.java).putExtra("pair",true)) }
            .onFailure { state.value=state.value.copy(error="앱을 화면에 연 상태에서 페어링 준비를 다시 시작하세요") }
    }
    fun stop(context: Context) { context.stopService(Intent(context,HidMouseService::class.java)) }
    fun send(p: Packet)=service?.send(p)==true
    fun release() { service?.release() }
}

/** The phone becomes a standard Bluetooth mouse for the Galaxy Book. The Book
 * remains Multi Control's primary device; no private Samsung API is used.
 */
@SuppressLint("MissingPermission") // Every entry is guarded; revocation is caught and stops the service.
class HidMouseService : Service(),BluetoothProfile.ServiceListener {
    private val handler=Handler(Looper.getMainLooper())
    private var adapter: BluetoothAdapter?=null
    private var hid: BluetoothHidDevice?=null
    private var host: BluetoothDevice?=null
    private var connectionState=BluetoothProfile.STATE_DISCONNECTED
    private var stopping=false
    private val encoder=HidReports()
    private val dragTimeout=Runnable { release() }
    private var doubleClickWake: PowerManager.WakeLock?=null
    private val doubleClick=HidDoubleClick(
        { delay,task -> handler.postDelayed({task()},delay) },
        ::transmitReport,
        { release(); HidBridge.state.value=HidBridge.state.value.copy(error="Bluetooth 더블클릭 전송 실패") },
        ::releaseClickWake,
    )
    private var registered=false
    private var lastAttempt=0L
    private val monitor=object: Runnable {
        override fun run() {
            if(stopping) return
            try {
                if(!HidBridge.allowed(this@HidMouseService) || adapter?.isEnabled!=true) { fail("Bluetooth 또는 근처 기기 권한을 확인하세요"); return }
                if(registered && host!=null && connectionState==BluetoothProfile.STATE_DISCONNECTED && SystemClock.elapsedRealtime()-lastAttempt>5000) connectHost()
            } catch(_: SecurityException) { fail("Bluetooth 권한이 해제되었습니다"); return }
            handler.postDelayed(this,2000)
        }
    }
    override fun onBind(intent: Intent?)=null
    override fun onCreate() { super.onCreate(); HidBridge.service=this }
    override fun onStartCommand(intent: Intent?,flags: Int,startId: Int): Int {
        if(intent?.action=="stop") { stopSelf(); return START_NOT_STICKY }
        if(!HidBridge.allowed(this)) { fail("근처 기기 권한을 먼저 허용하세요"); return START_NOT_STICKY }
        try {
            val pairing=intent?.getBooleanExtra("pair",false)==true
            val address=intent?.getStringExtra("host")
            if(!pairing && address==null) { stopSelf(); return START_NOT_STICKY }
            adapter=getSystemService(BluetoothManager::class.java)?.adapter
            val selected=address?.let { target -> adapter?.bondedDevices?.firstOrNull { it.address==target } }
            if((!pairing && selected==null) || adapter?.isEnabled!=true) { fail("Bluetooth를 켜고 노트북과 먼저 페어링하세요"); return START_NOT_STICKY }
            if(selected!=null && !HidBridge.isComputer(selected)) { fail("노트북/PC만 연결할 수 있습니다. 워치는 출력 대상이 아닙니다"); return START_NOT_STICKY }
            if(HidBridge.state.value.running && host==selected) return START_NOT_STICKY
            if(host!=null) { fail("기존 연결을 중지한 뒤 다른 기기를 선택하세요"); return START_NOT_STICKY }
            host=selected
            val manager=getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("hid-control","Bluetooth 마우스 연결",NotificationManager.IMPORTANCE_LOW))
            val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val stop=PendingIntent.getService(this,1,Intent(this,HidMouseService::class.java).setAction("stop"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notification=Notification.Builder(this,"hid-control").setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("워치 Bluetooth 마우스 연결").setContentText("노트북에 입력 전달 · 앱에서 상태 확인")
                .setContentIntent(open).setOngoing(true).addAction(Notification.Action.Builder(null,"중지",stop).build()).build()
            startForeground(41,notification)
            HidBridge.state.value=HidBridge.state.value.copy(running=true,host=selected?.name ?: "새 노트북",message="HID 등록 중",error=null,pairing=pairing)
            if(!adapter!!.getProfileProxy(this,this,BluetoothProfile.HID_DEVICE)) { fail("이 휴대전화에서 Bluetooth HID를 사용할 수 없습니다"); return START_NOT_STICKY }
            handler.postDelayed({ if(!registered && !stopping) fail("HID 등록 시간 초과 · 다른 마우스 앱 또는 Bluetooth 상태 확인") },8000)
            handler.post(monitor)
        } catch(_: SecurityException) { fail("근처 기기 권한이 필요합니다") }
        catch(_: Exception) { fail("Bluetooth 마우스 서비스를 시작할 수 없습니다") }
        return START_NOT_STICKY
    }
    override fun onServiceConnected(profile: Int,proxy: BluetoothProfile) {
        if(profile!=BluetoothProfile.HID_DEVICE) return
        val endpoint=proxy as BluetoothHidDevice
        if(stopping) { adapter?.closeProfileProxy(profile,endpoint); return }
        hid=endpoint
        try {
            val sdp=BluetoothHidDeviceAppSdpSettings("Galaxy Watch Touchpad","Watch touchpad via phone","Air Mouse",BluetoothHidDevice.SUBCLASS1_COMBO,HidReports.descriptor)
            if(!endpoint.registerApp(sdp,null,null,mainExecutor,callback)) fail("HID 등록 거부 · 다른 Bluetooth 마우스 앱을 먼저 중지하세요")
        } catch(_: SecurityException) { fail("Bluetooth 권한을 확인하세요") }
    }
    override fun onServiceDisconnected(profile: Int) {
        if(profile==BluetoothProfile.HID_DEVICE && !stopping) { hid=null; fail("Bluetooth HID 서비스 연결이 끊겼습니다") }
    }
    private val callback=object: BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?,isRegistered: Boolean) {
            if(stopping) return
            registered=isRegistered
            HidBridge.state.value=HidBridge.state.value.copy(registered=isRegistered,message=if(isRegistered) { if(host==null) "Windows에서 이 폰을 페어링하세요" else "노트북 연결 중" } else "HID 등록 해제")
            if(isRegistered) connectHost() else fail("시스템이 HID 등록을 해제했습니다. 연결을 다시 시작하세요")
        }
        override fun onConnectionStateChanged(device: BluetoothDevice,state: Int) {
            if(stopping) return
            if(host==null && state==BluetoothProfile.STATE_CONNECTED) {
                if(!HidBridge.isComputer(device)) {
                    runCatching { hid?.disconnect(device) }
                    HidBridge.state.value=HidBridge.state.value.copy(error="노트북/PC만 연결할 수 있습니다. 워치는 출력 대상이 아닙니다")
                    return
                }
                host=device
                HidBridge.state.value=HidBridge.state.value.copy(host=device.name ?: "노트북",pairing=false,error=null)
            }
            if(device!=host) return
            connectionState=state
            val connected=state==BluetoothProfile.STATE_CONNECTED
            HidBridge.state.value=HidBridge.state.value.copy(connected=connected,message=if(connected) "Bluetooth 마우스 연결됨" else "노트북 Bluetooth 연결 대기")
            if(connected) release() else { doubleClick.cancel(); encoder.reset() }
        }
        override fun onGetReport(device: BluetoothDevice,type: Byte,id: Byte,bufferSize: Int) {
            if(stopping || (host!=null && device!=host) || !HidBridge.isComputer(device)) return
            try {
                val data=encoder.current(id.toInt())
                if(type==BluetoothHidDevice.REPORT_TYPE_INPUT && data!=null) hid?.replyReport(device,type,id,data)
                else hid?.reportError(device,BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
            } catch(_: SecurityException) { fail("Bluetooth 권한이 해제되었습니다") }
        }
        override fun onSetReport(device: BluetoothDevice,type: Byte,id: Byte,data: ByteArray) {
            if(stopping || device!=host) return
            // Keyboard LED output is acknowledged, never treated as input or recorded.
            try { hid?.reportError(device,if(type==BluetoothHidDevice.REPORT_TYPE_OUTPUT && id.toInt()==2) BluetoothHidDevice.ERROR_RSP_SUCCESS else BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ) }
            catch(_: SecurityException) { fail("Bluetooth 권한이 해제되었습니다") }
        }
        override fun onVirtualCableUnplug(device: BluetoothDevice) { if(device==host && !stopping) fail("노트북에서 Bluetooth 연결을 해제했습니다") }
    }
    private fun connectHost() {
        val device=host ?: return
        lastAttempt=SystemClock.elapsedRealtime()
        try {
            if(hid?.getConnectionState(device)==BluetoothProfile.STATE_CONNECTED) {
                connectionState=BluetoothProfile.STATE_CONNECTED
                HidBridge.state.value=HidBridge.state.value.copy(connected=true,message="Bluetooth 마우스 연결됨")
                release()
            } else hid?.connect(device)
        } catch(_: SecurityException) { fail("Bluetooth 연결 권한을 확인하세요") }
    }
    fun send(packet: Packet): Boolean {
        if(stopping || !registered || connectionState!=BluetoothProfile.STATE_CONNECTED) return false
        if(packet.kind==Kind.STOP || packet.kind==Kind.DRAG_END) { release(); return true }
        // Preserve the double-click position and keep other reports out of its four transitions.
        if(doubleClick.active) return packet.kind.isMotion
        if(packet.kind==Kind.DOUBLE_CLICK) {
            val wake=doubleClickWake ?: getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"$packageName:hid-doubleclick").apply { setReferenceCounted(false); doubleClickWake=this }
            wake.acquire(500L)
            return doubleClick.start(encoder.encode(packet)).also { if(!it) releaseClickWake() }
        }
        return try {
            var accepted=true
            for(report in encoder.encode(packet)) if(!transmitReport(report)) accepted=false
            if(accepted && packet.kind==Kind.DRAG_START) {
                handler.removeCallbacks(dragTimeout)
                handler.postDelayed(dragTimeout,30_000)
            }
            if(!accepted) { release(); HidBridge.state.value=HidBridge.state.value.copy(error="Bluetooth 입력 전송 실패") }
            accepted
        } catch(_: SecurityException) { fail("Bluetooth 권한이 해제되었습니다"); false }
    }
    private fun transmitReport(report: HidReport): Boolean {
        val device=host ?: return false
        if(stopping || !registered || connectionState!=BluetoothProfile.STATE_CONNECTED) return false
        return try { hid?.sendReport(device,report.id,report.bytes)==true }
        catch(_: SecurityException) { fail("Bluetooth 권한이 해제되었습니다"); false }
    }
    fun release() {
        handler.removeCallbacks(dragTimeout)
        doubleClick.cancel()
        val reports=encoder.reset()
        val device=host ?: return
        if(connectionState!=BluetoothProfile.STATE_CONNECTED) return
        for(report in reports) runCatching { hid?.sendReport(device,report.id,report.bytes) }
    }
    private fun releaseClickWake() { doubleClickWake?.let { runCatching { if(it.isHeld) it.release() } } }
    private fun fail(message: String) { HidBridge.state.value=HidBridge.state.value.copy(error=message); stopSelf() }
    override fun onDestroy() {
        stopping=true; handler.removeCallbacksAndMessages(null); release()
        val endpoint=hid
        runCatching { host?.let { endpoint?.disconnect(it) } }
        runCatching { endpoint?.unregisterApp() }
        if(endpoint!=null) runCatching { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE,endpoint) }
        hid=null; host=null; registered=false; HidBridge.service=null
        HidBridge.state.value=HidBridge.state.value.copy(running=false,registered=false,connected=false,host="",message="중지됨",pairing=false)
        stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy()
    }
    override fun dump(fd: FileDescriptor,writer: PrintWriter,args: Array<out String>?) {
        writer.println("AirMouse HID running=${HidBridge.state.value.running}, registered=$registered, connected=${connectionState==BluetoothProfile.STATE_CONNECTED}")
    }
}
