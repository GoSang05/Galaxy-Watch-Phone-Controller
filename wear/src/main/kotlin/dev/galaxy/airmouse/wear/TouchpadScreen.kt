package dev.galaxy.airmouse.wear

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import dev.galaxy.airmouse.core.Kind
import dev.galaxy.airmouse.core.TOUCHPAD_FRACTION

@Composable
internal fun TouchpadScreen(state: WatchState, onMove: (Float, Float) -> Unit, onScroll: (Float) -> Unit, onAction: (Kind) -> Unit) {
    val density = LocalDensity.current.density
    var contact by remember { mutableStateOf<Offset?>(null) }
    var scrolling by remember { mutableStateOf<Float?>(null) }
    // Physical left/right must be preserved even in an RTL system language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxSize().background(Color.Black).testTag("touch-surface")) {
            Row(Modifier.fillMaxSize()) {
                Box(
                    Modifier.weight(TOUCHPAD_FRACTION).fillMaxHeight()
                        .background(if (state.ready) Color(0xFF102334) else Color(0xFF10151D))
                        .testTag("touchpad")
                        .semantics {
                            contentDescription = "터치패드"
                            if (!state.ready) disabled()
                            onClick("클릭") { if (state.ready) onAction(Kind.CLICK); state.ready }
                            onLongClick("길게 누르기") { if (state.ready) onAction(Kind.LONG_PRESS); state.ready }
                        }
                        .pointerInput(state.ready) {
                            if (state.ready) detectTapGestures(
                                onTap = { onAction(Kind.CLICK) },
                                onDoubleTap = { onAction(Kind.DOUBLE_CLICK) },
                                onLongPress = { onAction(Kind.LONG_PRESS) },
                            )
                        }
                        .pointerInput(state.ready, density) {
                            try {
                                if (state.ready) detectDragGestures(
                                    onDragStart = { contact = it }, onDragEnd = { contact = null }, onDragCancel = { contact = null },
                                ) { change, amount ->
                                    change.consume(); contact = change.position
                                    onMove(amount.x / density, amount.y / density)
                                }
                            } finally { contact = null }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val color = Color(0xFF80D8FF).copy(alpha = .08f)
                        for (i in 1..3) drawLine(color, Offset(size.width * i / 4, size.height * .12f), Offset(size.width * i / 4, size.height * .88f))
                        for (i in 1..5) drawLine(color, Offset(0f, size.height * i / 6), Offset(size.width, size.height * i / 6))
                        contact?.let { drawCircle(Color(0xFF80D8FF).copy(alpha = .3f), 15.dp.toPx(), it) }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(horizontal = 18.dp)) {
                        Text("터치패드", color = Color(0xFFE0F3FF), fontSize = 19.sp)
                        Text(if (state.ready) "손가락으로 이동\n탭하여 클릭" else "휴대전화 연결 대기\n접근성 서비스를 켜세요", color = Color(0xFFABC3D6), fontSize = 11.sp, textAlign = TextAlign.Center)
                    }
                }
                Box(
                    Modifier.weight(1f - TOUCHPAD_FRACTION).fillMaxHeight()
                        .background(if (state.ready) Color(0xFF23485C) else Color(0xFF19232E))
                        .testTag("scrollbar")
                        .semantics { contentDescription = "세로 스크롤 바"; if (!state.ready) disabled() }
                        .pointerInput(state.ready, density) {
                            try {
                                if (state.ready) detectDragGestures(
                                    onDragStart = { scrolling = it.y / size.height }, onDragEnd = { scrolling = null }, onDragCancel = { scrolling = null },
                                ) { change, amount ->
                                    change.consume(); scrolling = change.position.y / size.height
                                    onScroll(amount.y / density)
                                }
                            } finally { scrolling = null }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val x = size.width * .5f
                        val top = size.height * .32f
                        val bottom = size.height * .72f
                        drawLine(Color(0xFF80D8FF).copy(alpha = .25f), Offset(x, top), Offset(x, bottom), 4.dp.toPx())
                        val h = size.height * .105f
                        val y = ((scrolling ?: .52f) * size.height).coerceIn(top + h / 2, bottom - h / 2)
                        drawRoundRect(if (state.ready) Color(0xFF80D8FF) else Color(0xFF738492), Offset(x - 3.dp.toPx(), y - h / 2), Size(6.dp.toPx(), h), CornerRadius(3.dp.toPx()))
                    }
                    Text("스크롤", color = Color(0xFFD0EBFA), fontSize = 9.sp, modifier = Modifier.offset(y = (-48).dp))
                }
            }
            Canvas(Modifier.fillMaxSize()) {
                val x = size.width * TOUCHPAD_FRACTION
                drawLine(Color(0xFF80D8FF).copy(alpha = .35f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            }
            Text("${if (state.ready) "●" else "○"} ${state.message}",
                color = if (state.ready) Color(0xFF80E6BD) else Color(0xFFCCD4DE), fontSize = 10.sp, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(TOUCHPAD_FRACTION).padding(top = 34.dp, start = 18.dp, end = 8.dp))
            Text("탭 · 두 번 탭 · 길게 누르기", color = Color(0xFF93AABE), fontSize = 8.sp, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(TOUCHPAD_FRACTION).padding(bottom = 36.dp, start = 18.dp, end = 8.dp))
        }
    }
}
