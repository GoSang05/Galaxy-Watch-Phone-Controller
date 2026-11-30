package dev.galaxy.airmouse.mobile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.galaxy.airmouse.core.LanPairing
import java.net.NetworkInterface
import java.net.Inet4Address

@Composable
internal fun RemoteDevicesCard(store: RemoteStore,onChanged: ()->Unit) {
    val s by store.state.collectAsState()
    val status by NetworkBridge.state.collectAsState()
    val hid by HidBridge.state.collectAsState()
    val context=LocalContext.current
    var name by remember { mutableStateOf("") }; var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var showKey by remember { mutableStateOf(false) }
    val addresses=remember(s.receiver) { runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.mapNotNull { it.hostAddress }.distinct()
    }.getOrDefault(emptyList()) }
    fun update(next: RemoteSettings) { HidBridge.stop(context); store.update(next); onChanged() }
    Card(shape=RoundedCornerShape(26.dp),modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("연결 기기",style=MaterialTheme.typography.titleLarge)
            Text(if(hid.running) "Bluetooth 마우스 · ${hid.message}" else "${if(s.receiver) "갤럭시탭 수신 모드" else s.targets.firstOrNull { it.id==s.selected }?.name ?: "이 휴대전화"} · ${status.message}")
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text("이 기기를 수신기로 사용",Modifier.weight(1f)); Switch(s.receiver,{update(s.copy(receiver=it,selected="")); showKey=false})
            }
            if(s.receiver) {
                Text("갤럭시탭에서 이 옵션과 접근성 서비스를 켭니다. 같은 Wi-Fi의 휴대전화에 아래 연결키를 등록하면 탭에 커서가 표시됩니다.")
                Text("화면 잠금·입력 수신 끄기·서비스 종료 시 조작이 중지됩니다.",style=MaterialTheme.typography.bodySmall)
                if(addresses.isEmpty()) Text("Wi-Fi 연결 후 앱을 다시 여세요",color=MaterialTheme.colorScheme.error)
                addresses.forEach { address ->
                    val pairing=LanPairing(address,40678,store.receiverToken).code()
                    Text(address)
                    Button(onClick={
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Air Mouse 연결키",pairing).apply { description.extras=android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE",true) } })
                        showKey=true
                    }) { Text("연결키 복사") }
                    if(showKey) Text(pairing,style=MaterialTheme.typography.bodySmall)
                }
            } else {
                Text("같은 Wi-Fi의 Windows 수신 앱·갤럭시탭에서 연결키를 복사해 등록하고 아래에서 조작할 기기를 선택하세요.")
                FilterChip(s.selected.isEmpty() && !hid.running,{update(s.copy(selected=""))},label={Text("이 휴대전화")})
                s.targets.forEach { target ->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        FilterChip(s.selected==target.id,{update(s.copy(selected=target.id))},label={Text(target.name)})
                        TextButton(onClick={update(s.copy(selected=if(s.selected==target.id) "" else s.selected,targets=s.targets.filterNot { it.id==target.id }))}) { Text("삭제") }
                    }
                }
                OutlinedTextField(name,{name=it},label={Text("기기 이름 (예: 노트북)")},singleLine=true,modifier=Modifier.fillMaxWidth())
                OutlinedTextField(code,{code=it},label={Text("am1:// 연결키 붙여넣기")},modifier=Modifier.fillMaxWidth(),visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation())
                Button(onClick={
                    if(store.add(name,code)) { name=""; code=""; error=null; onChanged() }
                    else error="연결키 형식 또는 등록 기기 수(최대 8개)를 확인하세요"
                },enabled=code.isNotBlank()) { Text("기기 등록") }
                error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                Text("기기 전환은 직접 선택 방식입니다. 삼성 Multi Control과의 연동·화면 가장자리 자동 전환·파일 전송은 제공하지 않습니다.",style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}
