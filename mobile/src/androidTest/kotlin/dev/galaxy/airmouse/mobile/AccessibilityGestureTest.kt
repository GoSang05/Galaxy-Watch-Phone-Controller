package dev.galaxy.airmouse.mobile

import android.app.UiAutomation
import android.content.Intent
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.galaxy.airmouse.core.Kind
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/** Enable the service through Android Settings on an isolated emulator before running.
 * No test receiver, permission shortcut, or test command endpoint is shipped in the app.
 */
@RunWith(AndroidJUnit4::class)
class AccessibilityGestureTest {
    private data class Touch(val action: Int,val time: Long,val x: Float,val y: Float)
    @Test fun tapsLongPressAndContinuedDragReachAnotherWindow() {
        val i=InstrumentationRegistry.getInstrumentation()
        i.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val until=SystemClock.uptimeMillis()+8000
        while(ServiceBridge.service==null && SystemClock.uptimeMillis()<until) SystemClock.sleep(50)
        val service=ServiceBridge.service
        assertNotNull("Live service required; instrumentation may stop its target process. Prefer tools/verify_accessibility_drag.py on a real phone.",service)
        val context=i.targetContext
        val activity=i.startActivitySync(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val events=CopyOnWriteArrayList<Touch>()
        lateinit var engine: GestureEngine
        lateinit var overlay: CursorOverlay
        lateinit var probe: View
        i.runOnMainSync {
            probe=View(activity).apply { setBackgroundColor(0xFF203040.toInt()); setOnTouchListener { _,e -> events.add(Touch(e.actionMasked,e.eventTime,e.x,e.y)); true } }
            activity.addContentView(probe,ViewGroup.LayoutParams(-1,-1))
            engine=GestureEngine(service!!) { }
            overlay=CursorOverlay(service); overlay.show(); overlay.move(40f,40f)
        }
        i.waitForIdleSync(); SystemClock.sleep(300)
        try {
            i.runOnMainSync { assertTrue(engine.action(Kind.CLICK,300f,450f)) }; SystemClock.sleep(300)
            assertEquals(1,events.count { it.action==MotionEvent.ACTION_UP }); events.clear()
            i.runOnMainSync { assertTrue(engine.action(Kind.DOUBLE_CLICK,300f,450f)) }; SystemClock.sleep(450)
            assertEquals(2,events.count { it.action==MotionEvent.ACTION_UP }); events.clear()
            i.runOnMainSync { assertTrue(engine.action(Kind.LONG_PRESS,300f,450f)) }; SystemClock.sleep(950)
            val down=events.first { it.action==MotionEvent.ACTION_DOWN }; val up=events.last { it.action==MotionEvent.ACTION_UP }
            assertTrue(up.time-down.time>=650); events.clear()
            i.runOnMainSync { assertTrue(engine.action(Kind.DRAG_START,300f,450f)) }; SystemClock.sleep(180)
            i.runOnMainSync { engine.move(550f,700f) }; SystemClock.sleep(250)
            i.runOnMainSync { engine.release() }; SystemClock.sleep(250)
            assertEquals(1,events.count { it.action==MotionEvent.ACTION_DOWN })
            assertEquals(1,events.count { it.action==MotionEvent.ACTION_UP })
            assertTrue(events.any { it.action==MotionEvent.ACTION_MOVE && it.x>500f })
            assertFalse(engine.dragging)
        } finally {
            i.runOnMainSync { engine.release(); overlay.hide(); (probe.parent as? ViewGroup)?.removeView(probe); activity.finish() }
        }
    }
}
