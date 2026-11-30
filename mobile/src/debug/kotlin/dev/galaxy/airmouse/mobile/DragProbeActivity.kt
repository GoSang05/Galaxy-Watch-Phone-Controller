package dev.galaxy.airmouse.mobile

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import dev.galaxy.airmouse.core.Kind

/** Records only this empty diagnostic window. Uses the live accessibility service
 * without instrumentation killing/suppressing its process or changing consent.
 */
class DragProbeActivity : Activity() {
    private val handler=Handler(Looper.getMainLooper())
    private var engine: GestureEngine?=null
    private var downs=0; private var ups=0; private var cancels=0; private var moves=0
    private var startX=0f; private var startY=0f; private var travel=0f
    private var description="드래그 진단 · 이 화면 안에서만 테스트"
    private var errors=0
    private lateinit var probe: View
    private fun note(message: String) {
        Log.i("AirMouseProbe",message)
        java.io.File(filesDir,"drag-probe.txt").appendText("$message\n")
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        java.io.File(filesDir,"drag-probe.txt").writeText("CREATE\n")
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        probe=object : View(this) {
            private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: Canvas) {
                c.drawColor(Color.rgb(24,36,52)); paint.color=Color.CYAN; paint.textSize=34f
                c.drawText(description,30f,100f,paint)
                c.drawText("DOWN=$downs MOVE=$moves UP=$ups CANCEL=$cancels",30f,160f,paint)
                c.drawText("아래의 점을 잡고 움직이는 빈 테스트 화면",30f,220f,paint)
                c.drawCircle(width*.5f,height*.5f,60f,paint)
            }
            override fun onTouchEvent(e: MotionEvent): Boolean {
                when(e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { downs++; startX=e.rawX; startY=e.rawY }
                    MotionEvent.ACTION_MOVE -> { moves++; travel=maxOf(travel,kotlin.math.hypot(e.rawX-startX,e.rawY-startY)) }
                    MotionEvent.ACTION_UP -> { ups++; performClick() }
                    MotionEvent.ACTION_CANCEL -> cancels++
                }
                Log.i("AirMouseProbe","touch action=${e.actionMasked} downs=$downs moves=$moves ups=$ups cancels=$cancels travel=$travel")
                if(e.actionMasked!=MotionEvent.ACTION_MOVE) note("TOUCH action=${e.actionMasked} downs=$downs moves=$moves ups=$ups cancels=$cancels travel=$travel")
                invalidate(); return true
            }
            override fun performClick(): Boolean { super.performClick(); return true }
        }
        setContentView(probe)
        val deadline=SystemClock.uptimeMillis()+8000
        fun ready() {
            val service=ServiceBridge.service
            if(service==null) {
                if(SystemClock.uptimeMillis()<deadline) handler.postDelayed({ready()},100)
                else { description="접근성 서비스 재연결 필요"; probe.invalidate(); note("NO_SERVICE") }
                return
            }
            note("READY mode=${intent.getStringExtra("mode") ?: "watch"} focus=${hasWindowFocus()}")
            val mode=intent.getStringExtra("mode") ?: "watch"
            if(mode!="watch") {
                engine=GestureEngine(service) { errors++; note("ERROR $it") }
                val x=resources.displayMetrics.widthPixels*.4f+.2f
                val y=resources.displayMetrics.heightPixels*.4f+.2f
                note("START accepted=${engine!!.action(Kind.DRAG_START,x,y)}")
                if(mode=="release-in-flight") {
                    engine?.move(x+180f,y+240f); engine?.release()
                } else if(mode=="hold-only") {
                    handler.postDelayed({engine?.release()},700)
                } else {
                    if(mode=="subpixel") handler.postDelayed({engine?.move(x+.1f,y+.1f)},100)
                    handler.postDelayed({ note("HOLD downs=$downs ups=$ups cancels=$cancels active=${engine?.dragging}"); engine?.move(x+180f,y+240f) },300)
                    handler.postDelayed({engine?.release()},700)
                }
                handler.postDelayed({
                    description="DOWN=$downs UP=$ups CANCEL=$cancels 이동=${travel.toInt()}"
                    note("RESULT downs=$downs moves=$moves ups=$ups cancels=$cancels travel=$travel errors=$errors active=${engine?.dragging}")
                    probe.invalidate()
                },1100)
            }
        }
        handler.postDelayed({ready()},1000)
    }
    override fun onResume() { super.onResume(); note("RESUME") }
    override fun onPause() { note("PAUSE"); handler.removeCallbacksAndMessages(null); engine?.release(); super.onPause() }
}
