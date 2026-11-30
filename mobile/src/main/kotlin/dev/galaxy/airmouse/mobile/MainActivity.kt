package dev.galaxy.airmouse.mobile

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.galaxy.airmouse.link.WearLink

class MainActivity : ComponentActivity() {
    private lateinit var store: SettingsStore
    private lateinit var remotes: RemoteStore
    private var discovery: WearLink?=null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge(); store=SettingsStore(this); remotes=RemoteStore(this)
        discovery=WearLink(this,"airmouse_watch_v1") { _,_ -> }; discovery?.start()
        setContent {
            val s by store.state.collectAsState()
            val status by ServiceBridge.state.collectAsState()
            val link by discovery!!.state.collectAsState()
            val remoteSettings by remotes.state.collectAsState()
            var showConsent by remember { mutableStateOf(false) }
            fun update(next: MouseSettings) { store.update(next); ServiceBridge.service?.refreshSettings() }
            MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xFF80D8FF),background=Color(0xFF080E18),surface=Color(0xFF152033),secondary=Color(0xFFB7C9E8))) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal=22.dp,vertical=24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                        Text("GALAXY WATCH CONTROLLER",color=MaterialTheme.colorScheme.primary,fontSize=11.sp,letterSpacing=2.sp)
                        Text("Air Mouse",style=MaterialTheme.typography.headlineLarge)
                        Text("워치를 여는 순간, 손끝으로 제어",color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Card(shape=RoundedCornerShape(28.dp)) {
                            Column(Modifier.padding(22.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                                Text(if(status.active) "●  터치패드 제어 중" else if(status.running && s.enabled) "●  워치 입력 대기" else "○  일시 중지",color=if(status.active) Color(0xFF80E6BD) else MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.titleLarge)
                                Text(if(remoteSettings.receiver) "수신 모드 · 휴대전화에 연결키를 등록하세요" else link.node?.let { "${link.name} · ${if(link.nearby) "근거리 연결" else "원격 연결 (지연 가능)"}" } ?: "워치 앱 설치·페어링을 확인하세요")
                                if(status.battery>=0) Text("워치 배터리 ${status.battery}%  ·  추정 입력 지연 ${status.latencyMs} ms")
                                Text("접근성 서비스: ${if(status.running) "사용 중" else "활성화 필요"}")
                                Button(onClick={showConsent=true},modifier=Modifier.fillMaxWidth()) { Text(if(status.running) "접근성 설정 열기" else "커서 제어 설정하기") }
                                SettingSwitch("입력 수신",s.enabled) { update(s.copy(enabled=it)) }
                                if(status.running) TextButton(onClick={ServiceBridge.service?.disableSelf()}) { Text("접근성 서비스 완전히 중지") }
                            }
                        }
                        (status.error ?: link.error)?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                        HidControlCard(remotes)
                        RemoteDevicesCard(remotes) { ServiceBridge.service?.refreshSettings() }
                        SettingsCard("움직임") {
                            ValueSlider("커서 속도",s.speed,.25f..3f,"%.2f×".format(s.speed)) { update(s.copy(speed=it)) }
                            SettingSwitch("좌우 방향 반전",s.invertX) { update(s.copy(invertX=it)) }
                            SettingSwitch("상하 방향 반전",s.invertY) { update(s.copy(invertY=it)) }
                            SettingSwitch("X / Y축 교환",s.swapAxes) { update(s.copy(swapAxes=it)) }
                        }
                        SettingsCard("가상 커서 모양 · 폰/탭 수신 모드") {
                            ValueSlider("크기",s.cursorSize,16f..48f,"${s.cursorSize.toInt()} dp") { update(s.copy(cursorSize=it)) }
                            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                listOf("화살표","원형","십자선").forEachIndexed { index,label -> FilterChip(selected=s.shape==index,onClick={update(s.copy(shape=index))},label={Text(label)}) }
                            }
                        }
                        SettingsCard("시작하기") {
                            Text("1  휴대전화와 워치에 각각 APK를 설치합니다.\n2  Galaxy Wearable에서 두 기기를 페어링합니다.\n3  위의 접근성 설정에서 Air Mouse를 켭니다.\n4  워치 앱을 열면 바로 터치패드가 나타납니다.")
                            Text("화면 전체: 손가락 이동·탭 클릭\n두 손가락 이동: 가로·세로 스크롤\n두 손가락 벌리기·모으기: 확대·축소\n더블탭 후 두 번째 손가락을 떼지 않고 이동: 잡고 드래그\n하단 바에 커서를 둔 뒤 위로 드래그하고 잠깐 홀드하세요.\n오른쪽 끝 → 왼쪽 밀기: 뒤로\n아래 끝 → 위로 밀고 잠깐 멈춤: 최근 앱\n천천히 이동하면 정밀하게, 빠르게 이동하면 더 멀리 움직입니다.\n워치 앱을 벗어나면 입력이 중지됩니다.")
                            Text("접근성 제스처를 이용하므로 실제 마우스 포인터·호버·우클릭은 지원하지 않습니다. 잠금 화면에서는 동작하지 않습니다.",style=MaterialTheme.typography.bodySmall)
                        }
                        Text("개인정보 보호 · 화면 내용이나 입력 내역을 읽거나 저장하지 않습니다. 워치는 Data Layer로 연결합니다. Bluetooth 모드는 사용자가 페어링한 노트북에 마우스 입력을 보내고, 수신 앱 모드는 등록한 기기에 인증·암호화한 로컬 Wi-Fi로 전달합니다.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if(showConsent) AlertDialog(onDismissRequest={showConsent=false},title={Text("접근성 권한 안내")},text={Text("Air Mouse는 다른 앱 위에 커서를 표시하고, 워치에서 요청한 탭·길게 누르기·드래그·스크롤을 실행합니다. 화면 내용이나 입력 내역을 읽거나 저장하지 않습니다. Android 설정에서 직접 동의하고 활성화해야 하며 언제든 해제할 수 있습니다.")},confirmButton={TextButton(onClick={showConsent=false; startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))}){Text("설정으로 이동")}},dismissButton={TextButton(onClick={showConsent=false}){Text("취소")}})
                }
            }
        }
    }
    override fun onResume() { super.onResume(); if(::store.isInitialized) store.refresh(); if(::remotes.isInitialized) remotes.refresh(); HidBridge.refresh(this) }
    override fun onDestroy() { discovery?.close(); super.onDestroy() }
}

@Composable private fun SettingsCard(title: String,content: @Composable ColumnScope.()->Unit) {
    Card(shape=RoundedCornerShape(26.dp),modifier=Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) { Text(title,style=MaterialTheme.typography.titleLarge); content() } }
}
@Composable private fun SettingSwitch(label: String,value: Boolean,onChange: (Boolean)->Unit) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) { Text(label,modifier=Modifier.weight(1f)); Switch(checked=value,onCheckedChange=onChange) }
}
@Composable private fun ValueSlider(label: String,value: Float,range: ClosedFloatingPointRange<Float>,display: String,onChange: (Float)->Unit) {
    Column { Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) { Text(label); Text(display,color=MaterialTheme.colorScheme.primary) }; Slider(value=value,onValueChange=onChange,valueRange=range) }
}
