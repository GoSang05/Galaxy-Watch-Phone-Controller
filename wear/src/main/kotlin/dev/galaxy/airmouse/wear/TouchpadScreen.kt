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

private enum class ContactResult { TAP, DRAG, TWO_FINGERS, CANCELLED }

/** One contact owns its mode until release; a second-tap drag scrolls instead of moving. */
private suspend fun AwaitPointerEventScope.trackContact(
    down: PointerInputChange,
    scroll: Boolean,
    onContact: (Offset?) -> Unit,
    onDelta: (Offset) -> Unit,
    onLongPress: () -> Unit,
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
            if (total.getDistance() > viewConfiguration.touchSlop) {
                change.consume()
                onDelta(total * (1f - viewConfiguration.touchSlop / total.getDistance()))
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
            onDelta(delta)
        }
    }
    onContact(null)
    return result
}

/** Average only continuing fingers' deltas: adding a finger must not jump the cursor/page.
 * Losing a finger ends scrolling and drains the remaining contact, preventing a stray click
 * or one-finger cursor tail before all fingers have been lifted.
 */
private suspend fun AwaitPointerEventScope.trackTwoFingerScroll(
    onContact: (Offset?) -> Unit,
    onDelta: (Offset) -> Unit,
) {
    fun center(changes: List<PointerInputChange>) = changes.fold(Offset.Zero) { p, c -> p + c.position } / changes.size.toFloat()
    val initial = currentEvent.changes.filter { it.pressed }
    if (initial.size < 2) return
    currentEvent.changes.forEach { it.consume() }
    onContact(center(initial))
    var totalY = 0f
    var dragging = false
    while (true) {
        val event = awaitPointerEvent()
        val cancelled = event.changes.any { it.isConsumed }
        val fingers = event.changes.filter { it.pressed }
        val continuing = fingers.filter { it.previousPressed }
        // positionChange must be read before consume().
        val dy = if (continuing.size >= 2) continuing.sumOf { it.positionChange().y.toDouble() }.toFloat() / continuing.size else 0f
        event.changes.forEach { it.consume() }
        if (cancelled) break
        if (fingers.size < 2) {
            onContact(null)
            while (currentEvent.changes.any { it.pressed }) awaitPointerEvent().changes.forEach { it.consume() }
            break
        }
        onContact(center(fingers))
        if (continuing.size != fingers.size) { totalY = 0f; continue }
        if (dragging) {
            onDelta(Offset(0f, dy))
        } else {
            totalY += dy
            if (abs(totalY) > viewConfiguration.touchSlop) {
                val slop = if (totalY > 0f) viewConfiguration.touchSlop else -viewConfiguration.touchSlop
                onDelta(Offset(0f, totalY - slop))
                dragging = true
            }
        }
    }
    onContact(null)
}

@Composable
internal fun TouchpadScreen(state: WatchState, onMove: (Float, Float) -> Unit, onScroll: (Float) -> Unit, onAction: (Kind) -> Unit) {
    val density = LocalDensity.current.density
    val currentMove by rememberUpdatedState(onMove)
    val currentScroll by rememberUpdatedState(onScroll)
    val currentAction by rememberUpdatedState(onAction)
    var contact by remember { mutableStateOf<Offset?>(null) }
    var scrolling by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black).testTag("touch-surface")) {
        Box(
            Modifier.fillMaxSize()
                .background(if (state.ready) Color(0xFF102334) else Color(0xFF10151D))
                .testTag("touchpad")
                .semantics {
                    contentDescription = "터치패드. 두 손가락 또는 두 번 탭하고 누른 채 밀어 스크롤"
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
                            val result = trackContact(first, false, { contact = it },
                                { currentMove(it.x / density, it.y / density) },
                                { currentAction(Kind.LONG_PRESS) })
                            if (result == ContactResult.TWO_FINGERS) {
                                scrolling = true
                                trackTwoFingerScroll({ contact = it }, { currentScroll(-it.y / density) })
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
                                    scrolling = true
                                    val secondResult = trackContact(second, true, { contact = it },
                                        // Upward finger movement scrolls toward the bottom of the page.
                                        { currentScroll(-it.y / density) }, {})
                                    if (secondResult == ContactResult.TWO_FINGERS) {
                                        trackTwoFingerScroll({ contact = it }, { currentScroll(-it.y / density) })
                                    }
                                    scrolling = false
                                    if (secondResult == ContactResult.TAP) currentAction(Kind.DOUBLE_CLICK)
                                }
                            }
                        }
                    } finally { contact = null; scrolling = false }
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
                Text(if (scrolling) "스크롤" else "터치패드", color = Color(0xFFE0F3FF), fontSize = 19.sp)
                Text(if (state.ready) "손가락 이동 · 탭 클릭\n두 손가락으로 밀어 스크롤" else "휴대전화 연결 대기\n접근성 서비스를 켜세요", color = Color(0xFFABC3D6), fontSize = 11.sp, textAlign = TextAlign.Center)
            }
        }
        Text("${if (state.ready) "●" else "○"} ${state.message}",
            color = if (state.ready) Color(0xFF80E6BD) else Color(0xFFCCD4DE), fontSize = 10.sp, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = 34.dp, start = 18.dp, end = 18.dp))
        Text("두 손가락 · 더블탭 홀드", color = Color(0xFF93AABE), fontSize = 8.sp, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 36.dp, start = 18.dp, end = 18.dp))
    }
}
