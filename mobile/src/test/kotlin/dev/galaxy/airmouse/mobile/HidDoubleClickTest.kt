package dev.galaxy.airmouse.mobile

import dev.galaxy.airmouse.core.*
import org.junit.Assert.*
import org.junit.Test
import java.util.PriorityQueue

class HidDoubleClickTest {
    private class Clock {
        var now=0L
        private val work=PriorityQueue<Pair<Long,()->Unit>>(compareBy { it.first })
        fun later(delay: Long,task: ()->Unit) { work.add(now+delay to task) }
        fun advance(to: Long) { while(work.isNotEmpty() && work.peek()!!.first<=to) { val next=work.remove(); now=next.first; next.second() }; now=to }
        fun stall(to: Long) { now=to; while(work.isNotEmpty() && work.peek()!!.first<=now) work.remove().second() }
    }
    private fun reports()=HidReports().encode(Packet(Kind.DOUBLE_CLICK,1))
    @Test fun emitsTwoBalancedClicksWithRealPressAndInterClickGaps() {
        val clock=Clock(); val sent=mutableListOf<Pair<Long,Int>>()
        val player=HidDoubleClick(clock::later,{ sent.add(clock.now to it.bytes[0].toInt()); true },{fail("Unexpected transport failure")},now={clock.now})
        assertTrue(player.start(reports())); assertTrue(player.active)
        assertFalse(player.start(reports()))
        clock.advance(160)
        assertEquals(listOf(0L to 1,35L to 0,125L to 1,160L to 0),sent)
        assertFalse(player.active)
    }
    @Test fun cancellationAndTransportFailureNeverSendALateSecondPress() {
        val clock=Clock(); val sent=mutableListOf<Int>(); var errors=0
        val player=HidDoubleClick(clock::later,{ sent.add(it.bytes[0].toInt()); true },{errors++},now={clock.now})
        player.start(reports()); clock.advance(10); player.cancel(); clock.advance(1000)
        assertEquals(listOf(1),sent); assertFalse(player.active)
        val broken=HidDoubleClick(clock::later,{false},{errors++},now={clock.now})
        assertFalse(broken.start(reports())); assertEquals(1,errors); assertFalse(broken.active)
    }
    @Test fun stalledSchedulerKeepsSpacingInsteadOfFlushingAllReportsAtOnce() {
        val clock=Clock(); val sent=mutableListOf<Pair<Long,Int>>()
        val player=HidDoubleClick(clock::later,{sent.add(clock.now to it.bytes[0].toInt()); true},{fail("Unexpected failure")},now={clock.now})
        player.start(reports()); clock.stall(50)
        assertEquals(listOf(0L to 1,50L to 0),sent)
        clock.advance(175)
        assertEquals(listOf(0L to 1,50L to 0,140L to 1,175L to 0),sent)
    }
    @Test fun expiredSequenceIsCancelledAndReleasesItsLifetime() {
        val clock=Clock(); val sent=mutableListOf<Int>(); var errors=0; var finishes=0
        val player=HidDoubleClick(clock::later,{sent.add(it.bytes[0].toInt()); true},{errors++},{finishes++},{clock.now})
        player.start(reports()); clock.stall(300); clock.advance(1000)
        assertEquals(listOf(1),sent); assertEquals(1,errors); assertEquals(1,finishes); assertFalse(player.active)
    }
}
