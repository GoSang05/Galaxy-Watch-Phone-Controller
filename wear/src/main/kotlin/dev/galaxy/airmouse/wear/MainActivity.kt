package dev.galaxy.airmouse.wear

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.material3.*
import dev.galaxy.airmouse.core.Kind

class MainActivity : ComponentActivity() {
    private lateinit var controller: WatchController
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); controller=WatchController(this)
        setContent {
            val s by controller.state.collectAsState()
            LaunchedEffect(s.active) {
                if(s.active) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            MaterialTheme {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    ScalingLazyColumn(modifier=Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=24.dp,vertical=34.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        item { Text("AIR MOUSE",color=Color(0xFF80D8FF),fontSize=12.sp) }
                        item { Text("${if(s.ready) "● 연결됨" else "○ 연결 대기"}  ·  ${s.battery}%",fontSize=11.sp,color=if(s.ready) Color(0xFF80E6BD) else Color.LightGray) }
                        item { Text(s.message,fontSize=11.sp,textAlign=androidx.compose.ui.text.style.TextAlign.Center) }
                        item { Button(onClick=controller::toggleActive,enabled=s.ready,modifier=Modifier.fillMaxWidth().height(52.dp)) { Text(if(s.active) "■ 정지" else "▶ 시작") } }
                        if(s.active) {
                            item {
                                Box(Modifier.fillMaxWidth().height(76.dp).background(if(s.dragging) Color(0xFF59452A) else Color(0xFF153B50),RoundedCornerShape(28.dp))
                                    .semantics { contentDescription="클릭 또는 터치패드"; onClick { controller.action(Kind.CLICK); true } }
                                    .pointerInput(s.mode,s.dragging) { detectTapGestures(onTap={controller.action(Kind.CLICK)},onDoubleTap={controller.action(Kind.DOUBLE_CLICK)},onLongPress={controller.action(Kind.LONG_PRESS)}) }
                                    .pointerInput(s.mode) { if(s.mode==InputMode.TOUCHPAD) detectDragGestures { change,amount -> change.consume(); controller.touch(amount.x,amount.y) } },contentAlignment=Alignment.Center) {
                                    Text(if(s.mode==InputMode.TOUCHPAD) "터치패드\n탭으로 클릭" else "클릭\n두 번 탭 · 길게 누르기",fontSize=13.sp,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                                }
                            }
                            item { Button(onClick=controller::toggleDrag,enabled=s.mode!=InputMode.SCROLL,modifier=Modifier.fillMaxWidth()) { Text(if(s.dragging) "드래그 놓기" else "드래그 잡기") } }
                            item { Text("입력 모드",fontSize=11.sp,color=Color.LightGray) }
                            item { ModeButton("손목 포인터",s.mode==InputMode.POINTER) { controller.mode(InputMode.POINTER) } }
                            item { ModeButton("손목 스크롤",s.mode==InputMode.SCROLL) { controller.mode(InputMode.SCROLL) } }
                            item { ModeButton("터치패드",s.mode==InputMode.TOUCHPAD) { controller.mode(InputMode.TOUCHPAD) } }
                        }
                        item { Text("감도 ${"%.1f".format(s.sensitivity)}×",fontSize=12.sp) }
                        item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { Button(onClick={controller.sensitivity(-.1f)},modifier=Modifier.size(48.dp)) { Text("−") }; Button(onClick={controller.sensitivity(.1f)},modifier=Modifier.size(48.dp)) { Text("+") } } }
                        item { Button(onClick=controller::calibrate,enabled=s.ready && !s.calibrating,modifier=Modifier.fillMaxWidth()) { Text(if(s.calibrating) "보정 중…" else "센서 보정") } }
                        item { Text("${s.peer}\n왕복 ${s.rtt} ms · ${if(s.nearby) "근거리" else "원격 / 미연결"}",fontSize=10.sp,color=Color.LightGray,textAlign=androidx.compose.ui.text.style.TextAlign.Center) }
                        item { Text("화면을 벗어나면 자동 정지\n사용 후 정지를 눌러주세요",fontSize=10.sp,color=Color.Gray,textAlign=androidx.compose.ui.text.style.TextAlign.Center) }
                    }
                }
            }
        }
    }
    override fun onResume() { super.onResume(); controller.resume() }
    override fun onPause() { controller.pause(); window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); super.onPause() }
    override fun onDestroy() { controller.destroy(); super.onDestroy() }
}
@Composable private fun ModeButton(label: String,selected: Boolean,click: ()->Unit) {
    Button(onClick=click,modifier=Modifier.fillMaxWidth()) { Text(if(selected) "✓ $label" else label,fontSize=12.sp) }
}
