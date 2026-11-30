package dev.galaxy.airmouse.mobile

import android.Manifest
import android.content.Intent
import android.bluetooth.BluetoothAdapter
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
internal fun HidControlCard(remotes: RemoteStore) {
    val context=LocalContext.current
    val state by HidBridge.state.collectAsState()
    val service by ServiceBridge.state.collectAsState()
    var pendingPermissionAction by remember { mutableIntStateOf(0) }
    val discoverable=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { HidBridge.refresh(context) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        HidBridge.refresh(context)
        val action=pendingPermissionAction; pendingPermissionAction=0
        if(HidBridge.allowed(context) && HidBridge.canAdvertise(context)) {
            if(action==1) {
                remotes.update(remotes.state.value.copy(receiver=false,selected=""))
                ServiceBridge.service?.refreshSettings(); HidBridge.preparePairing(context)
            } else if(action==2) discoverable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,120))
        }
    }
    fun requestBluetooth() {
        permission.launch(buildList {
            if(Build.VERSION.SDK_INT>=31) { add(Manifest.permission.BLUETOOTH_CONNECT); add(Manifest.permission.BLUETOOTH_ADVERTISE) }
            if(Build.VERSION.SDK_INT>=33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray())
    }
    fun selectHid() {
        remotes.update(remotes.state.value.copy(receiver=false,selected=""))
        ServiceBridge.service?.refreshSettings()
    }
    Card(shape=RoundedCornerShape(26.dp),modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Multi Control용 Bluetooth 마우스",style=MaterialTheme.typography.titleLarge)
            Text("워치 → 폰 → Bluetooth 마우스 → 노트북 → Multi Control → 폰·탭")
            Text("다른 기기에 우리 앱을 설치하지 않는 경로입니다. 노트북은 Multi Control의 기준 장치로 유지됩니다. 폰이 Multi Control 기준 장치가 되는 기능은 아닙니다.",style=MaterialTheme.typography.bodySmall)
            Text(if(state.running) "${state.host} · ${state.message}" else state.message)
            state.error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            if(!state.permission) Button(onClick={requestBluetooth()}) { Text("Bluetooth 권한 허용") }
            else if(state.running) {
                if(state.pairing && state.registered) {
                    Text("Windows 설정 → Bluetooth 및 장치 → 장치 추가 → Bluetooth에서 이 폰을 선택하고 양쪽의 페어링 확인을 승인하세요. Bluetooth 확인 번호는 두 기기 화면에서 직접 확인하며 ADB 코드가 아닙니다.")
                    Button(onClick={
                        if(!HidBridge.canAdvertise(context)) { pendingPermissionAction=2; requestBluetooth() }
                        else discoverable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,120))
                    }) { Text("폰을 2분간 검색 가능하게 하기") }
                }
                Button(onClick={HidBridge.stop(context)}) { Text("Bluetooth 마우스 중지") }
            }
            else {
                if(!service.running) Text("먼저 접근성 서비스를 켜세요")
                Text("아래에는 페어링된 노트북/PC만 표시합니다. 워치·이어폰은 마우스 출력 대상으로 연결하지 않습니다.")
                Button(enabled=service.running && state.bluetooth,onClick={
                    if(!HidBridge.canAdvertise(context)) { pendingPermissionAction=1; requestBluetooth() }
                    else { selectHid(); HidBridge.preparePairing(context) }
                }) { Text("새 노트북 페어링 준비") }
                if(state.hosts.isEmpty()) Text("등록된 노트북이 없습니다. ‘새 노트북 페어링 준비’부터 진행하세요.")
                state.hosts.forEach { host ->
                    OutlinedButton(enabled=service.running && state.bluetooth,onClick={
                        selectHid()
                        HidBridge.start(context,host.address)
                    },modifier=Modifier.fillMaxWidth()) { Text("${host.name}에 마우스로 연결") }
                }
                TextButton(onClick={HidBridge.refresh(context)}) { Text("페어링 목록 새로고침") }
                TextButton(onClick={context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))}) { Text("Bluetooth 설정 열기") }
            }
            Text("휴대전화의 기존 Bluetooth 키보드·마우스 수신 역할은 등록 중 중지될 수 있습니다. 폰의 수신 앱 방식으로 돌아오려면 위 연결을 중지하세요.",style=MaterialTheme.typography.bodySmall)
            Text("Multi Control에서 실제로 공유되는지는 연결 후 확인이 필요합니다. 확장 경로에서는 핀치를 Ctrl+휠, 최근 앱을 Win+Tab, 뒤로를 Alt+←로 보냅니다.",style=MaterialTheme.typography.bodySmall)
        }
    }
}
