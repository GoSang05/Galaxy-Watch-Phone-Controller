package dev.galaxy.airmouse.core

import org.junit.Assert.*
import org.junit.Test

class TouchpadOutputTest {
    private var time=0L
    private fun output()=TouchpadOutput { time }
    @Test fun buttonBoundariesKeepMovementBeforePressAndBeforeRelease() {
        val o=output()
        o.move(1f,0f,10)
        assertTrue(o.action(Kind.DRAG_START))
        o.move(0f,-2f,10)
        assertTrue(o.action(Kind.DRAG_END))
        o.move(3f,0f,10)
        val start=o.next(); assertEquals(Kind.DRAG_START,start.action)
        assertTrue(start.motion.single().x>0); assertEquals(0f,start.motion.single().y,0f)
        val end=o.next(); assertEquals(Kind.DRAG_END,end.action)
        assertTrue(end.motion.single().y<0); assertEquals(0f,end.motion.single().x,0f)
        val after=o.next(); assertNull(after.action); assertTrue(after.motion.single().x>0)
        assertTrue(o.next().motion.isEmpty())
    }
    @Test fun briefBusySenderCombinesMotionRatherThanDroppingEveryOtherFrame() {
        val o=output()
        repeat(4) { o.move(1f,0f,10); time+=10 }
        val b=TouchpadBuffer(now={time}); b.move(4f,0f,40)
        assertEquals(b.drain().single().x,o.next().motion.single().x,.001f)
    }
    @Test fun oldMotionIsDroppedButButtonReleaseSurvivesAStall() {
        val o=output(); o.action(Kind.DRAG_START); o.next()
        o.move(0f,-5f,10); o.action(Kind.DRAG_END)
        time+=81
        val end=o.next(); assertEquals(Kind.DRAG_END,end.action); assertTrue(end.motion.isEmpty())
        o.move(1f,0f,10); time+=81; assertTrue(o.next().motion.isEmpty())
    }
    @Test fun continuousInputDuringStallKeepsOnlyRecentBoundedMovement() {
        val o=output()
        repeat(30) { o.move(1f,0f,10); time+=10 }
        val recent=o.next().motion.single().x
        assertTrue(recent>0f); assertTrue(recent<40f)
        o.move(2f,0f,10); o.action(Kind.DRAG_START); o.clear()
        assertNull(o.next().action); assertTrue(o.next().motion.isEmpty())
    }
    @Test fun commandQueueIsBoundedAndNavigationDoesNotReplayPendingMovement() {
        val o=output(); o.move(20f,0f,10); o.action(Kind.RECENTS)
        assertTrue(o.next().motion.isEmpty())
        repeat(16) { assertTrue(o.action(Kind.CLICK)) }
        assertFalse(o.action(Kind.CLICK))
        o.clear(); assertTrue(o.action(Kind.CLICK))
    }
}
