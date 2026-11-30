package dev.galaxy.airmouse.core

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class HidReportsTest {
    @Test fun descriptorInputAndOutputSizesMatchEncodedReports() {
        val bytes=HidReports.descriptor
        val input=mutableMapOf<Int,Int>(); val output=mutableMapOf<Int,Int>()
        var at=0; var size=0; var count=0; var id=0; var collections=0
        while(at<bytes.size) {
            val prefix=bytes[at++].toInt() and 255
            val length=when(prefix and 3) { 3 -> 4; else -> prefix and 3 }
            var value=0
            repeat(length) { n -> value=value or ((bytes[at++].toInt() and 255) shl (n*8)) }
            when(prefix and 0xfc) {
                0x74 -> size=value
                0x94 -> count=value
                0x84 -> id=value
                0x80 -> input[id]=input.getOrDefault(id,0)+size*count
                0x90 -> output[id]=output.getOrDefault(id,0)+size*count
                0xa0 -> collections++
                0xc0 -> collections--
            }
            assertTrue(collections>=0)
        }
        assertEquals(0,collections)
        assertEquals(mapOf(1 to 56,2 to 64),input)
        assertEquals(mapOf(2 to 8),output)
        val reset=HidReports().reset()
        for(report in reset) assertEquals(input[report.id],report.bytes.size*8)
    }
    @Test fun mouseUsesSignedLittleEndian16BitRelativeCoordinates() {
        val report=HidReports().encode(Packet(Kind.MOVE,1,x=300f,y=-256f)).single()
        assertEquals(1,report.id); assertArrayEquals(byteArrayOf(0,44,1,0,-1,0,0),report.bytes)
    }
    @Test fun subpixelMotionAccumulatesAndStopClearsIt() {
        val encoder=HidReports()
        assertTrue(encoder.encode(Packet(Kind.MOVE,1,x=.6f)).isEmpty())
        val report=encoder.encode(Packet(Kind.MOVE,1,x=.6f)).single()
        assertEquals(1,ByteBuffer.wrap(report.bytes,1,2).order(ByteOrder.LITTLE_ENDIAN).short.toInt())
        encoder.reset(); assertTrue(encoder.encode(Packet(Kind.MOVE,1,x=.9f)).isEmpty())
    }
    @Test fun clicksHaveBalancedButtonPressesAndDoubleClickHasTwoPairs() {
        val encoder=HidReports()
        assertEquals(listOf(1,0),encoder.encode(Packet(Kind.CLICK,1)).map { it.bytes[0].toInt() })
        assertEquals(listOf(1,0,1,0),encoder.encode(Packet(Kind.DOUBLE_CLICK,1)).map { it.bytes[0].toInt() })
        assertEquals(listOf(2,0),encoder.encode(Packet(Kind.LONG_PRESS,1)).map { it.bytes[0].toInt() })
    }
    @Test fun scrollAccumulatesFractionsAndKeepsBothAxesAndDirection() {
        val encoder=HidReports()
        assertTrue(encoder.encode(Packet(Kind.SCROLL,1,x=20f,y=20f)).isEmpty())
        val report=encoder.encode(Packet(Kind.SCROLL,1,x=20f,y=20f)).single()
        assertEquals(-1,report.bytes[5].toInt()); assertEquals(1,report.bytes[6].toInt())
    }
    @Test fun pinchAndNavigationAlwaysReleaseModifiers() {
        val encoder=HidReports()
        val zoom=encoder.encode(Packet(Kind.ZOOM,1,x=.16f))
        assertEquals(listOf(2,1,2),zoom.map { it.id }); assertEquals(1,zoom.first().bytes[0].toInt())
        assertTrue(zoom[1].bytes[5]>0); assertArrayEquals(ByteArray(8),zoom.last().bytes)
        for((kind,modifier,key) in listOf(Triple(Kind.RECENTS,8,0x2b),Triple(Kind.BACK,4,0x50))) {
            val reports=encoder.encode(Packet(kind,1))
            assertEquals(modifier,reports.first().bytes[0].toInt()); assertEquals(key,reports.first().bytes[2].toInt())
            assertArrayEquals(ByteArray(8),reports.last().bytes)
        }
    }
    @Test fun disconnectReleasesHeldButtonsAndRejectsNonFiniteInput() {
        val encoder=HidReports(); encoder.encode(Packet(Kind.DRAG_START,1))
        val reset=encoder.reset(); assertArrayEquals(ByteArray(7),reset[0].bytes); assertArrayEquals(ByteArray(8),reset[1].bytes)
        assertTrue(encoder.encode(Packet(Kind.MOVE,1,x=Float.NaN)).isEmpty())
    }
    @Test fun dragKeepsLeftButtonInEveryMotionReportUntilExplicitRelease() {
        val encoder=HidReports()
        assertEquals(1,encoder.encode(Packet(Kind.DRAG_START,1)).single().bytes[0].toInt())
        for(y in listOf(-1f,-20f,-80f)) {
            val report=encoder.encode(Packet(Kind.MOVE,1,y=y)).single()
            assertEquals(1,report.bytes[0].toInt())
            assertEquals(y.toInt(),ByteBuffer.wrap(report.bytes,3,2).order(ByteOrder.LITTLE_ENDIAN).short.toInt())
        }
        assertEquals(1,encoder.current(1)!![0].toInt()) // Stationary hold stays pressed.
        assertEquals(0,encoder.encode(Packet(Kind.DRAG_END,1)).first().bytes[0].toInt())
        assertEquals(0,encoder.encode(Packet(Kind.MOVE,1,x=1f)).single().bytes[0].toInt())
    }
}
