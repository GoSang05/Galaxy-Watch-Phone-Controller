package dev.galaxy.airmouse.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class HidReport(val id: Int,val bytes: ByteArray)

/** USB HID report descriptor and encoders, independent of Android Bluetooth.
 * Report 1: buttons, signed 16-bit relative X/Y, wheel, Consumer AC Pan.
 * Report 2: standard 8-byte keyboard, only used for navigation/zoom shortcuts.
 */
class HidReports {
    private var buttons=0
    private var x=0f; private var y=0f; private var wheel=0f; private var pan=0f; private var zoom=0f
    private fun mouse(dx: Int=0,dy: Int=0,vertical: Int=0,horizontal: Int=0)=HidReport(1,
        ByteBuffer.allocate(7).order(ByteOrder.LITTLE_ENDIAN).put(buttons.toByte()).putShort(dx.toShort()).putShort(dy.toShort()).put(vertical.toByte()).put(horizontal.toByte()).array())
    private fun keyboard(modifier: Int=0,key: Int=0)=HidReport(2,byteArrayOf(modifier.toByte(),0,key.toByte(),0,0,0,0,0))
    private fun shortcut(modifier: Int,key: Int)=listOf(keyboard(modifier,key),keyboard())
    fun reset(): List<HidReport> { buttons=0; x=0f; y=0f; wheel=0f; pan=0f; zoom=0f; return listOf(mouse(),keyboard()) }
    fun current(id: Int): ByteArray? = when(id) { 1 -> mouse().bytes; 2 -> keyboard().bytes; else -> null }
    fun encode(p: Packet): List<HidReport> {
        if(!p.x.isFinite() || !p.y.isFinite()) return emptyList()
        return when(p.kind) {
            Kind.MOVE -> {
                x+=p.x.coerceIn(-512f,512f); y+=p.y.coerceIn(-512f,512f)
                val dx=x.toInt(); val dy=y.toInt(); x-=dx; y-=dy
                if(dx==0 && dy==0) emptyList() else listOf(mouse(dx,dy))
            }
            Kind.CLICK,Kind.DOUBLE_CLICK,Kind.LONG_PRESS -> buildList {
                repeat(if(p.kind==Kind.DOUBLE_CLICK) 2 else 1) {
                    buttons=if(p.kind==Kind.LONG_PRESS) 2 else 1; add(mouse()); buttons=0; add(mouse())
                }
            }
            Kind.SCROLL -> {
                // A standard HID wheel unit is one notch. Retain fractional notches.
                pan+=p.x/40f; wheel-=p.y/40f
                val dx=pan.toInt().coerceIn(-127,127); val dy=wheel.toInt().coerceIn(-127,127)
                pan-=dx; wheel-=dy
                if(dx==0 && dy==0) emptyList() else listOf(mouse(vertical=dy,horizontal=dx))
            }
            Kind.ZOOM -> {
                zoom+=p.x.coerceIn(-.7f,.7f)
                val steps=(zoom/.08f).toInt().coerceIn(-8,8)
                if(steps==0) emptyList() else {
                    zoom-=steps*.08f
                    listOf(keyboard(1),mouse(vertical=steps),keyboard())
                }
            }
            Kind.RECENTS -> shortcut(8,0x2b) // Windows+Tab
            Kind.BACK -> shortcut(4,0x50) // Alt+Left
            Kind.HOME -> shortcut(8,0x07) // Windows+D
            Kind.DRAG_START -> { buttons=1; listOf(mouse()) }
            Kind.DRAG_END,Kind.STOP -> reset()
            else -> emptyList()
        }
    }
    companion object {
        val descriptor: ByteArray = intArrayOf(
            0x05,0x01,0x09,0x02,0xa1,0x01,0x85,0x01,0x09,0x01,0xa1,0x00,
            0x05,0x09,0x19,0x01,0x29,0x05,0x15,0x00,0x25,0x01,0x75,0x01,0x95,0x05,0x81,0x02,
            0x75,0x03,0x95,0x01,0x81,0x03,
            0x05,0x01,0x09,0x30,0x09,0x31,0x16,0x01,0x80,0x26,0xff,0x7f,0x75,0x10,0x95,0x02,0x81,0x06,
            0x09,0x38,0x15,0x81,0x25,0x7f,0x75,0x08,0x95,0x01,0x81,0x06,
            0x05,0x0c,0x0a,0x38,0x02,0x81,0x06,0xc0,0xc0,
            0x05,0x01,0x09,0x06,0xa1,0x01,0x85,0x02,
            0x05,0x07,0x19,0xe0,0x29,0xe7,0x15,0x00,0x25,0x01,0x75,0x01,0x95,0x08,0x81,0x02,
            0x75,0x08,0x95,0x01,0x81,0x03,
            0x05,0x08,0x19,0x01,0x29,0x05,0x75,0x01,0x95,0x05,0x91,0x02,
            0x75,0x03,0x95,0x01,0x91,0x03,
            0x05,0x07,0x19,0x00,0x29,0x65,0x15,0x00,0x25,0x65,0x75,0x08,0x95,0x06,0x81,0x00,0xc0,
        ).map { it.toByte() }.toByteArray()
    }
}
