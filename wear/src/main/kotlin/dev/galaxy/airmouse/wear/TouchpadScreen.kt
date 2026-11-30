package dev.galaxy.airmouse.wear

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import dev.galaxy.airmouse.core.Kind
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

private enum class ContactResult { TAP, DRAG, TWO_FINGERS, RIGHT_EDGE, BOTTOM_EDGE, CANCELLED }

/** Ordinary movement has a small threshold; edge navigation retains its larger slop. */
private suspend fun AwaitPointerEventScope.trackContact(
    down: PointerInputChange,
    scroll: Boolean,
    onContact: (Offset?) -> Unit,
    onDelta: (Offset, Long) -> Unit,
    onLongPress: () -> Unit,
    edge: ContactResult? = null,
    motionSlop: Float = viewConfiguration.touchSlop,
): ContactResult {
    var result = ContactResult.CANCELLED
    onContact(down.position)
    val completed = withTimeoutOrNull(if (scroll) Long.MAX_VALUE else viewConfiguration.longPressTimeoutMillis) {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id }
            if (event.changes.any { it.isConsumed }) break
            if (event.changes.count { it.pressed } >= 2) { result = ContactResult.TWO_FINGERS; break }
            if (change == null) break
            if (!change.pressed) {
                change.consume()
                result = ContactResult.TAP
                break
            }
            val total = change.position - down.position
            onContact(change.position)
            val slop = if (edge != null) viewConfiguration.touchSlop else motionSlop
            if (total.getDistance() > slop) {
                change.consume()
                if(edge==ContactResult.RIGHT_EDGE && -total.x>abs(total.y)*1.2f) { result=edge; break }
                if(edge==ContactResult.BOTTOM_EDGE && -total.y>abs(total.x)*1.2f) { result=edge; break }
                onDelta(total * (1f - slop / total.getDistance()), (change.uptimeMillis-down.uptimeMillis).coerceAtLeast(1))
                result = ContactResult.DRAG
                break
            }
        }
        true
    }
    if (completed == null) {
        onLongPress()
        waitForUpOrCancellation()?.consume()
    } else if (result == ContactResult.DRAG) {
        // Dragging has no long-press deadline, even if the finger pauses.
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id }
            if (event.changes.any { it.isConsumed }) {
                result = ContactResult.CANCELLED
                break
            }
            if (event.changes.count { it.pressed } >= 2) { result = ContactResult.TWO_FINGERS; break }
            if (change == null) { result = ContactResult.CANCELLED; break }
            if (!change.pressed) { change.consume(); break }
            val delta = change.positionChange()
            change.consume()
            onContact(change.position)
            onDelta(delta, (change.uptimeMillis-change.previousUptimeMillis).coerceAtLeast(1))
        }
    }
    onContact(null)
    return result
}

/** Tap, then hold/move: a real held left button, including while stationary.
 * A short second tap remains DOUBLE_CLICK. Always release on cancellation or mode change.
 */
private suspend fun AwaitPointerEventScope.trackButtonDrag(
    down: PointerInputChange, slop: Float,
    onContact: (Offset?) -> Unit, onDelta: (Offset, Long) -> Unit, onAction: (Kind) -> Unit,
): ContactResult {
    var held = false
    var moved = false
    fun press() { if (!held) { held = true; onAction(Kind.DRAG_START) } }
    onContact(down.position)
    try {
        while (true) {
            val elapsed = currentEvent.changes.maxOf { it.uptimeMillis } - down.uptimeMillis
            val event = withTimeoutOrNull(if (held) Long.MAX_VALUE else (150L-elapsed).coerceAtLeast(1)) { awaitPointerEvent() }
            if (event == null) { press(); continue }
            if (event.changes.any { it.isConsumed }) return ContactResult.CANCELLED
            if (event.changes.count { it.pressed } >= 2) return ContactResult.TWO_FINGERS
            val change = event.changes.firstOrNull { it.id == down.id } ?: return ContactResult.CANCELLED
            change.consume()
            if (!change.pressed) return if (held) ContactResult.DRAG else ContactResult.TAP
            onContact(change.position)
            val total = change.position-down.position
            if (!held && (change.uptimeMillis-down.uptimeMillis>=150L || total.getDistance()>slop)) press()
            if (!moved && total.getDistance()>slop) {
                moved = true
                onDelta(total*(1f-slop/total.getDistance()), (change.uptimeMillis-down.uptimeMillis).coerceAtLeast(1))
            } else if (moved) {
                onDelta(change.positionChange(), (change.uptimeMillis-change.previousUptimeMillis).coerceAtLeast(1))
            }
        }
    } finally {
        if (held) onAction(Kind.DRAG_END)
        onContact(null)
    }
}

/** Lock pan/pinch to the original pair; drain remaining contacts before a new gesture. */
private suspend fun AwaitPointerEventScope.trackTwoFingers(
    onContact: (Offset?) -> Unit,
    onDelta: (Offset) -> Unit,
    onZoom: (Float) -> Unit,
) {
    fun center(changes: List<PointerInputChange>) = changes.fold(Offset.Zero) { p, c -> p + c.position } / changes.size.toFloat()
    val initial = currentEvent.changes.filter { it.pressed }
    if (initial.size < 2) return
    currentEvent.changes.forEach { it.consume() }
    onContact(center(initial))
    val ids = initial.take(2).map { it.id }.toSet()
    val origins=initial.take(2).associate { it.id to it.position }
    val began=initial.maxOf { it.uptimeMillis }
    val start = center(initial.take(2))
    val startSpan = (initial[0].position-initial[1].position).getDistance().coerceAtLeast(1f)
    var previousCenter = start
    var previousSpan = startSpan
    var mode = 0 // 0 undecided, 1 pan, 2 pinch; lock until release.
    while (true) {
        val event = awaitPointerEvent()
        val cancelled = event.changes.any { it.isConsumed }
        val fingers = event.changes.filter { it.pressed && it.id in ids }
        event.changes.forEach { it.consume() }
        if (cancelled) break
        if (fingers.size < 2) {
            onContact(null)
            while (currentEvent.changes.any { it.pressed }) awaitPointerEvent().changes.forEach { it.consume() }
            break
        }
        val position = center(fingers)
        val span = (fingers[0].position-fingers[1].position).getDistance().coerceAtLeast(1f)
        onContact(position)
        if (mode == 0) {
            // Touch controllers may report the fingers in successive events. Do
            // not mistake the first half of a fast pan for a one-sided pinch.
            val bothMoved=fingers.all { (it.position-origins.getValue(it.id)).getDistance()>viewConfiguration.touchSlop*.25f }
            if(!bothMoved && fingers.maxOf { it.uptimeMillis }-began<100) continue
            val translation = position-start
            val spread = abs(span-startSpan)
            if (spread > viewConfiguration.touchSlop && spread > translation.getDistance()*1.4f) {
                mode=2
                // Remove the classification slop, avoiding an initial scale jump.
                val adjusted = if(span>startSpan) span-viewConfiguration.touchSlop else span+viewConfiguration.touchSlop
                onZoom(ln(adjusted/startSpan))
            } else if (translation.getDistance() > viewConfiguration.touchSlop) {
                mode=1
                onDelta(translation*(1f-viewConfiguration.touchSlop/translation.getDistance()))
            }
        } else if(mode==1) {
            onDelta(position-previousCenter)
        } else {
            onZoom(ln(span/previousSpan))
        }
        previousCenter=position; previousSpan=span
    }
    onContact(null)
}

/** Edge bands follow the round display rather than its square bounding box. */
private fun edgeAt(point: Offset,width: Float,height: Float,density: Float): ContactResult? {
    val radius=minOf(width,height)/2f; val cx=width/2f; val cy=height/2f
    val band=minOf(18f*density,width*.15f)
    val right=cx+sqrt((radius*radius-(point.y-cy)*(point.y-cy)).coerceAtLeast(0f))
    val bottom=cy+sqrt((radius*radius-(point.x-cx)*(point.x-cx)).coerceAtLeast(0f))
    return when {
        point.y in height*.25f..height*.75f && point.x>=right-band -> ContactResult.RIGHT_EDGE
        point.x in width*.25f..width*.75f && point.y>=bottom-band -> ContactResult.BOTTOM_EDGE
        else -> null
    }
}

/** An edge gesture owns the contact; it never also moves/clicks the remote cursor. */
private suspend fun AwaitPointerEventScope.trackEdge(
    down: PointerInputChange,edge: ContactResult,density: Float,
    onContact: (Offset?)->Unit,onAction: (Kind)->Unit,
): ContactResult {
    var anchor: Offset?=null
    var holdUntil=Long.MAX_VALUE
    var result=ContactResult.CANCELLED
    while(true) {
        val change=currentEvent.changes.firstOrNull { it.id==down.id } ?: break
        val position=change.position
        val delta=position-down.position
        val time=change.uptimeMillis
        if(currentEvent.changes.count { it.pressed }>=2) { result=ContactResult.TWO_FINGERS; break }
        if(edge==ContactResult.RIGHT_EDGE && -delta.x>maxOf(24f*density,size.width*.12f) && -delta.x>abs(delta.y)*1.2f) {
            onAction(Kind.BACK); break
        }
        if(edge==ContactResult.BOTTOM_EDGE && -delta.y>maxOf(28f*density,size.height*.13f) && -delta.y>abs(delta.x)*1.2f) {
            if(anchor==null || (position-anchor).getDistance()>viewConfiguration.touchSlop) { anchor=position; holdUntil=time+350 }
            if(time>=holdUntil) { onAction(Kind.RECENTS); break }
        } else { anchor=null; holdUntil=Long.MAX_VALUE }
        if(!change.pressed) break
        onContact(position)
        val event=withTimeoutOrNull(if(anchor==null) Long.MAX_VALUE else (holdUntil-time).coerceAtLeast(1)) { awaitPointerEvent() }
        if(event==null) { onAction(Kind.RECENTS); break }
        if(event.changes.any { it.isConsumed }) break
        event.changes.forEach { it.consume() }
    }
    if(result!=ContactResult.TWO_FINGERS) while(currentEvent.changes.any { it.pressed }) awaitPointerEvent().changes.forEach { it.consume() }
    onContact(null)
    return result
}

@Composable
internal fun TouchpadScreen(state: WatchState, onMove: (Float, Float, Long) -> Unit, onScroll: (Float, Float) -> Unit, onAction: (Kind) -> Unit, onZoom: (Float) -> Unit = {}) {
    val density = LocalDensity.current.density
    val currentMove by rememberUpdatedState(onMove)
    val currentScroll by rememberUpdatedState(onScroll)
    val currentAction by rememberUpdatedState(onAction)
    val currentZoom by rememberUpdatedState(onZoom)
    var contact by remember { mutableStateOf<Offset?>(null) }
    var scrolling by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black).testTag("touch-surface")) {
        Box(
            Modifier.fillMaxSize()
                .background(if (state.ready) Color(0xFF102334) else Color(0xFF10151D))
                .testTag("touchpad")
                .semantics {
                    contentDescription = "터치패드. 더블탭 후 누른 채 이동은 드래그. 두 손가락 이동은 스크롤, 벌리거나 모으면 확대 축소. 오른쪽 가장자리에서 왼쪽으로 밀면 뒤로. 아래 가장자리에서 위로 밀고 멈추면 최근 앱"
                    if (!state.ready) disabled()
                    onClick("클릭") { if (state.ready) currentAction(Kind.CLICK); state.ready }
                    onLongClick("길게 누르기") { if (state.ready) currentAction(Kind.LONG_PRESS); state.ready }
                }
                .pointerInput(state.ready, density) {
                    if (!state.ready) return@pointerInput
                    try {
                        awaitEachGesture {
                            val first = awaitFirstDown()
                            first.consume()
                            var result = trackContact(first, false, { contact = it },
                                { delta, dt -> currentMove(delta.x / density, delta.y / density, dt) },
                                { currentAction(Kind.LONG_PRESS) },edgeAt(first.position,size.width.toFloat(),size.height.toFloat(),density),2f*density)
                            if(result==ContactResult.RIGHT_EDGE || result==ContactResult.BOTTOM_EDGE) {
                                result=trackEdge(first,result,density,{contact=it},currentAction)
                            }
                            if (result == ContactResult.TWO_FINGERS) {
                                scrolling = true
                                trackTwoFingers({ contact = it }, { currentScroll(-it.x / density,-it.y / density) }, currentZoom)
                                scrolling = false
                            } else if (result == ContactResult.TAP) {
                                val firstUpTime = currentEvent.changes.first { it.id == first.id }.uptimeMillis
                                val second = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) {
                                    var down: PointerInputChange
                                    do { down = awaitFirstDown() }
                                    while (down.uptimeMillis - firstUpTime < viewConfiguration.doubleTapMinTimeMillis)
                                    down
                                }
                                if (second == null) {
                                    currentAction(Kind.CLICK)
                                } else {
                                    second.consume()
                                    val secondResult = trackButtonDrag(second,2f*density,{ contact=it },
                                        { delta,dt -> currentMove(delta.x/density,delta.y/density,dt) },
                                        { kind -> dragging=kind==Kind.DRAG_START; currentAction(kind) })
                                    if (secondResult == ContactResult.TWO_FINGERS) {
                                        scrolling = true
                                        trackTwoFingers({ contact = it }, { currentScroll(-it.x / density,-it.y / density) }, currentZoom)
                                    }
                                    scrolling = false
                                    if (secondResult == ContactResult.TAP) currentAction(Kind.DOUBLE_CLICK)
                                }
                            }
                        }
                    } finally { contact = null; scrolling = false; dragging = false }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val color = Color(0xFF80D8FF).copy(alpha = .08f)
                for (i in 1..3) drawLine(color, Offset(size.width * i / 4, size.height * .12f), Offset(size.width * i / 4, size.height * .88f))
                for (i in 1..5) drawLine(color, Offset(0f, size.height * i / 6), Offset(size.width, size.height * i / 6))
                contact?.let { drawCircle((if (scrolling) Color(0xFF80E6BD) else Color(0xFF80D8FF)).copy(alpha = .3f), 15.dp.toPx(), it) }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(horizontal = 18.dp)) {
                Text(if (dragging) "드래그" else if (scrolling) "스크롤" else "터치패드", color = Color(0xFFE0F3FF), fontSize = 19.sp)
                Text(if (state.ready) "이동 · 탭 클릭\n더블탭 홀드: 잡고 이동\n두 손가락: 스크롤 / 확대" else "휴대전화 연결 대기\n접근성 서비스를 켜세요", color = Color(0xFFABC3D6), fontSize = 11.sp, textAlign = TextAlign.Center)
            }
        }
        Text("${if (state.ready) "●" else "○"} ${state.message}",
            color = if (state.ready) Color(0xFF80E6BD) else Color(0xFFCCD4DE), fontSize = 10.sp, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = 34.dp, start = 18.dp, end = 18.dp))
    }
}
