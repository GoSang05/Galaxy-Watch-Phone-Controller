package dev.galaxy.airmouse.mobile

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import dev.galaxy.airmouse.core.Kind
import kotlin.math.roundToInt

/** dispatchGesture cancels existing gestures, so this engine owns one stroke chain at a time. */
class GestureEngine(private val service: AccessibilityService, private val error: (String) -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private var busy = false
    var dragging = false; private set
    private var previous: GestureDescription.StrokeDescription? = null
    private var lastX = 0f; private var lastY = 0f
    private var targetX = 0f; private var targetY = 0f
    private var startedAt = 0L
    private var closing = false
    private val dragTimeout=Runnable { release() }
    fun action(kind: Kind, x: Float, y: Float, scrollX: Float = 0f, scrollY: Float = 0f): Boolean {
        if (kind == Kind.DRAG_END) { release(); return true }
        val global = when(kind) {
            Kind.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
            Kind.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
            Kind.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
            else -> null
        }
        if(global!=null) {
            release()
            val accepted=service.performGlobalAction(global)
            if(!accepted) error("현재 화면에서 시스템 탐색을 실행할 수 없습니다")
            return accepted
        }
        if (busy || dragging || closing) return false
        val builder = GestureDescription.Builder()
        when (kind) {
            Kind.DRAG_START -> {
                dragging=true
                // Android rounds gesture coordinates to screen pixels. Compare
                // those same coordinates before deciding a continuation moves.
                targetX=x.roundToInt().toFloat(); targetY=y.roundToInt().toFloat(); lastX=targetX; lastY=targetY
                startedAt=android.os.SystemClock.elapsedRealtime()
                handler.removeCallbacks(dragTimeout); handler.postDelayed(dragTimeout,30_000)
                return segment()
            }
            Kind.CLICK, Kind.LONG_PRESS, Kind.DOUBLE_CLICK -> {
                val p = Path().apply { moveTo(x,y) }
                val duration = if (kind == Kind.LONG_PRESS) 700L else 45L
                builder.addStroke(GestureDescription.StrokeDescription(p,0,duration))
                if (kind == Kind.DOUBLE_CLICK) builder.addStroke(GestureDescription.StrokeDescription(p,125,45))
            }
            Kind.SCROLL -> {
                val wm = service.getSystemService(android.view.WindowManager::class.java).currentWindowMetrics.bounds
                val sx=x.coerceIn(1f,(wm.width()-2).toFloat()); val sy=y.coerceIn(1f,(wm.height()-2).toFloat())
                val ex=(sx-scrollX).coerceIn(1f,(wm.width()-2).toFloat())
                val ey=(sy-scrollY).coerceIn(1f,(wm.height()-2).toFloat())
                if (kotlin.math.abs(ex-sx)+kotlin.math.abs(ey-sy)<2) return false
                val p = Path().apply { moveTo(sx,sy); lineTo(ex,ey) }
                builder.addStroke(GestureDescription.StrokeDescription(p,0,100))
            }
            Kind.ZOOM -> {
                val wm=service.getSystemService(android.view.WindowManager::class.java).currentWindowMetrics.bounds
                val plan=dev.galaxy.airmouse.core.PinchPlan.create(wm.width().toFloat(),wm.height().toFloat(),x,y,scrollX) ?: return false
                for(sign in listOf(-1,1)) {
                    val path=Path().apply { moveTo(plan.cx+sign*plan.fromRadius,plan.cy); lineTo(plan.cx+sign*plan.toRadius,plan.cy) }
                    builder.addStroke(GestureDescription.StrokeDescription(path,0,120))
                }
            }
            else -> return false
        }
        busy=true
        val accepted = service.dispatchGesture(builder.build(),object: AccessibilityService.GestureResultCallback() {
            override fun onCompleted(g: GestureDescription) { busy=false }
            override fun onCancelled(g: GestureDescription) { busy=false; error("다른 터치 입력이 제스처를 취소했습니다") }
        },handler)
        if (!accepted) { busy=false; error("시스템이 제스처 실행을 거부했습니다") }
        return accepted
    }
    fun move(x: Float,y: Float) {
        if(!x.isFinite() || !y.isFinite()) return
        targetX=x.roundToInt().toFloat(); targetY=y.roundToInt().toFloat()
        if(dragging && !busy) segment()
    }
    private fun segment(): Boolean {
        if (busy) return false
        if (android.os.SystemClock.elapsedRealtime()-startedAt>30_000) dragging=false
        val keep = dragging && !closing
        val endX=targetX; val endY=targetY
        // A continued stationary stroke generates no MotionEvents. Android
        // rejects that empty event list and breaks the held pointer. Leaving a
        // willContinue stroke open already holds DOWN until movement or UP.
        if(previous!=null && keep && lastX==endX && lastY==endY) return true
        val p=Path().apply { moveTo(lastX,lastY); if (lastX!=endX || lastY!=endY) lineTo(endX,endY) }
        val stroke=previous?.continueStroke(p,0,if (keep) 64 else 1,keep)
            ?: GestureDescription.StrokeDescription(p,0,64,keep)
        busy=true
        val accepted=service.dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(),object: AccessibilityService.GestureResultCallback() {
            override fun onCompleted(g: GestureDescription) {
                busy=false; lastX=endX; lastY=endY
                if (keep) { previous=stroke; segment() } else { previous=null; closing=false; handler.removeCallbacks(dragTimeout) }
            }
            override fun onCancelled(g: GestureDescription) {
                busy=false; dragging=false; previous=null; closing=false
                handler.removeCallbacks(dragTimeout)
                error("드래그가 취소되었습니다. 워치에서 다시 시작하세요")
            }
        },handler)
        if (!accepted) { busy=false; dragging=false; previous=null; closing=false; handler.removeCallbacks(dragTimeout); error("드래그 실행 실패") }
        return accepted
    }
    fun release() {
        val wasDragging = dragging
        dragging=false
        handler.removeCallbacks(dragTimeout)
        if (previous!=null || wasDragging) { closing=true; if (!busy) segment() }
    }
}
