package dev.galaxy.airmouse.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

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
    @Test fun stillWristDoesNotAccumulateDrift() {
        val engine=MotionEngine(); val g=Vec3(0.0,0.0,9.81)
        var distance=0.0
        repeat(100_000) { i -> val d=engine.sample(Vec3(.002,-.004,.008),g,1_000_000L+i*10_000_000L); distance+=abs(d.x)+abs(d.y).toDouble() }
        assertEquals(0.0,distance,0.0)
    }
    @Test fun movingWristStopsImmediatelyAndDoesNotJumpAfterPause() {
        val e=MotionEngine(); val g=Vec3(0.0,0.0,9.81)
        repeat(50) { e.sample(Vec3(0.0,0.0,.5),g,1_000_000L+it*10_000_000L) }
        assertEquals(Delta(0f,0f),e.sample(Vec3.ZERO,g,501_000_000L))
        assertEquals(Delta(0f,0f),e.sample(Vec3(0.0,0.0,1.0),g,3_000_000_000L))
    }
    @Test fun yawIsRollIndependentAndVerticalPoseIsSafe() {
        fun run(g: Vec3): Delta {
            val e=MotionEngine(); e.sample(g.unit()*.8,g,1_000_000)
            return e.sample(g.unit()*.8,g,11_000_000)
        }
        val a=run(Vec3(0.0,0.0,9.81)); val b=run(Vec3(9.81,0.0,0.0))
        assertTrue(a.x<0); assertEquals(a.x,b.x,.001f)
        assertEquals(Delta(0f,0f),run(Vec3(0.0,9.81,0.0)))
    }
    @Test fun calibrationRejectsMovementAndCommitsStationaryBias() {
        val c=BiasCalibration(); val bias=Vec3(.01,.02,-.01)
        repeat(100) { assertNull(c.add(Vec3(.8,0.0,0.0),9.81,1_000_000L+it*10_000_000)) }
        var result: Vec3?=null
        repeat(160) { i -> result=c.add(bias,9.81,2_000_000_000L+i*10_000_000) ?: result }
        assertNotNull(result); assertEquals(bias.x,result!!.x,.000001)
    }
    @Test fun cursorClampsAndPreservesRelativePositionOnRotation() {
        val b=CursorBounds(); b.resize(1080f,2400f); b.move(99_999f,-99_999f)
        assertEquals(1079f,b.x,0f); assertEquals(0f,b.y,0f)
        b.resize(2400f,1080f); assertTrue(b.x>2390); assertEquals(0f,b.y,1f)
        b.move(Float.NaN,Float.POSITIVE_INFINITY); assertTrue(b.x.isFinite())
    }
}
