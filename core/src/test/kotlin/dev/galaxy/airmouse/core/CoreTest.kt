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
}
