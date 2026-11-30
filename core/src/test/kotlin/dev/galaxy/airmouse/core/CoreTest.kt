package dev.galaxy.airmouse.core

import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    @Test fun packetRoundTripAndMalformedInputs() {
        for(kind in Kind.entries) {
            val p=Packet(kind,Long.MIN_VALUE,45,998,12,1.2f,-3.5f,Packet.ACTIVE,72)
            assertEquals(p,Packet.decode(p.encode()))
        }
        assertNull(Packet.decode(ByteArray(3)))
        val p=Packet(Kind.MOVE,1,x=Float.NaN).encode(); assertNull(Packet.decode(p))
        val bad=Packet(Kind.MOVE,1).encode(); bad[0]=0; assertNull(Packet.decode(bad))
        val version=Packet(Kind.MOVE,1).encode(); version[4]=9; assertNull(Packet.decode(version))
        val kind=Packet(Kind.MOVE,1).encode(); kind[5]=127; assertNull(Packet.decode(kind))
    }
    @Test fun gateRejectsReplayOldPacketsOtherSessionsAndNodes() {
        val gate=InputGate(); val now=5_000_000_000L
        gate.hello("watch",Packet(Kind.HELLO,7),now)
        val move=Packet(Kind.MOVE,7,1,now)
        assertTrue(gate.accept("watch",move,now))
        assertFalse(gate.accept("watch",move,now))
        assertFalse(gate.accept("watch",move.copy(sequence=2,time=now-251_000_000),now))
        assertFalse(gate.accept("watch",move.copy(sequence=2,time=now+101_000_000),now))
        assertFalse(gate.accept("other",move.copy(sequence=2),now))
        assertFalse(gate.accept("watch",move.copy(session=8,sequence=2),now))
        assertFalse(gate.hello("other",Packet(Kind.HELLO,99),now+100))
        assertFalse(gate.accept("watch",move.copy(sequence=3,time=now+3_000_000_000),now+3_000_000_000))
    }
    @Test fun movementAndReliableCommandsHaveIndependentSequenceSpaces() {
        val gate=InputGate(); val now=10_000_000_000L
        gate.hello("w",Packet(Kind.HELLO,1),now)
        assertTrue(gate.accept("w",Packet(Kind.MOVE,1,800,now),now))
        val click=Packet(Kind.CLICK,1,1,now)
        assertTrue(gate.accept("w",click,now))
        assertFalse(gate.accept("w",click,now))
        assertTrue(gate.isDuplicateControl("w",click,now))
        assertTrue(gate.accept("w",Packet(Kind.MOVE,1,801,now),now))
    }
    @Test fun sessionRestartResetsSequenceAndRejectsPreviousPackets() {
        val g=InputGate(); val t=1000L
        g.hello("w",Packet(Kind.HELLO,1),t)
        assertTrue(g.accept("w",Packet(Kind.MOVE,1,100,t),t))
        g.hello("w",Packet(Kind.HELLO,2),t)
        assertTrue(g.accept("w",Packet(Kind.MOVE,2,1,t),t))
        assertFalse(g.accept("w",Packet(Kind.MOVE,1,101,t),t))
    }
    @Test fun touchFramesKeepCursorAndVerticalScrollIndependent() {
        val b = TouchpadBuffer()
        b.move(4f, -2f); b.move(1f, 0f); b.scroll(3f)
        assertEquals(listOf(TouchMotion(Kind.MOVE,15f,-6f),TouchMotion(Kind.SCROLL,0f,9f)),b.drain())
        assertTrue(b.drain().isEmpty())
    }
    @Test fun stalledSenderCannotAccumulateAnOldTouchBacklog() {
        val b = TouchpadBuffer()
        b.move(100_000f,-100_000f)
        assertEquals(listOf(TouchMotion(Kind.MOVE,96f,-96f)),b.drain())
        repeat(1000) { b.move(2f,2f); b.drain() }
        assertTrue(b.drain().isEmpty())
    }
    @Test fun disconnectDropsPendingInputAndRejectsNonFiniteValues() {
        val b = TouchpadBuffer()
        b.move(3f,4f); b.scroll(9f); b.clear()
        b.move(Float.NaN,2f); b.move(1f,Float.POSITIVE_INFINITY); b.scroll(Float.NEGATIVE_INFINITY)
        assertTrue(b.drain().isEmpty())
    }
    @Test fun cursorClampsAndPreservesRelativePositionOnRotation() {
        val b=CursorBounds(); b.resize(1080f,2400f); b.move(99_999f,-99_999f)
        assertEquals(1079f,b.x,0f); assertEquals(0f,b.y,0f)
        b.resize(2400f,1080f); assertTrue(b.x>2390); assertEquals(0f,b.y,1f)
        b.move(Float.NaN,Float.POSITIVE_INFINITY); assertTrue(b.x.isFinite())
    }
    @Test fun fasterFingerTravelsFurtherForTheSameDistanceWithoutDrift() {
        fun distance(dt: Long): Float {
            val b=TouchpadBuffer(); var result=0f
            repeat(20) { b.move(3f,0f,dt); result+=b.drain().sumOf { it.x.toDouble() }.toFloat() }
            assertTrue(b.drain().isEmpty()); return result
        }
        assertTrue(distance(5)>distance(100)*3)
    }
    @Test fun accelerationIsIndependentOfInputSamplingFrequency() {
        fun distance(dx: Float,dt: Long,count: Int): Float {
            val b=TouchpadBuffer(); var result=0f
            repeat(count) { b.move(dx,0f,dt); result+=b.drain().single().x }
            return result
        }
        assertEquals(distance(3f,10,40),distance(6f,20,20),.01f)
    }
    @Test fun panAndZoomUseSeparateFiniteFrameBuffers() {
        val b=TouchpadBuffer(); b.scroll(2f,-3f); b.zoom(.1f); b.zoom(.2f)
        val frame=b.drain()
        assertEquals(TouchMotion(Kind.SCROLL,6f,-9f),frame[0])
        assertEquals(Kind.ZOOM,frame[1].kind); assertEquals(.3f,frame[1].x,.001f)
        b.zoom(Float.NaN); b.scroll(Float.POSITIVE_INFINITY,1f)
        assertTrue(b.drain().isEmpty())
        b.zoom(.2f); b.clear(); assertTrue(b.drain().isEmpty())
    }
    @Test fun zoomHasMotionOrderingAndCannotSuppressControlAcknowledgements() {
        val g=InputGate(); val t=1000L; g.hello("w",Packet(Kind.HELLO,1),t)
        assertTrue(g.accept("w",Packet(Kind.ZOOM,1,20,t,x=.1f),t))
        assertFalse(g.accept("w",Packet(Kind.SCROLL,1,19,t),t))
        assertTrue(g.accept("w",Packet(Kind.RECENTS,1,1,t),t))
    }
    @Test fun pinchPathsStayOnScreenAtEveryCornerAndReverseScale() {
        for((w,h) in listOf(1080f to 2400f,2400f to 1080f,600f to 800f)) {
            for(x in listOf(0f,w-1)) for(y in listOf(0f,h-1)) for(z in listOf(-10f,-.2f,.2f,10f)) {
                val p=PinchPlan.create(w,h,x,y,z)!!
                assertTrue(p.cx-maxOf(p.fromRadius,p.toRadius)>=1f)
                assertTrue(p.cx+maxOf(p.fromRadius,p.toRadius)<w)
                assertTrue(p.cy in 1f..h-1f)
                assertEquals(z>0,p.toRadius>p.fromRadius)
            }
        }
        assertNull(PinchPlan.create(1f,1f,0f,0f,.3f))
        assertNull(PinchPlan.create(1080f,2400f,Float.NaN,0f,.3f))
        assertNull(PinchPlan.create(1080f,2400f,10f,10f,0f))
    }
}
