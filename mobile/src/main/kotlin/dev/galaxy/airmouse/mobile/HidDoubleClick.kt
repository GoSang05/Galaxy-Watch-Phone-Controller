package dev.galaxy.airmouse.mobile

import dev.galaxy.airmouse.core.HidReport

/** Four real button transitions, spaced from the actual preceding transmission.
 * A delayed UI thread must not flush all four reports in one Bluetooth interval.
 */
internal class HidDoubleClick(
    private val later: (Long,()->Unit)->Unit,
    private val transmit: (HidReport)->Boolean,
    private val failed: ()->Unit,
    private val finished: ()->Unit = {},
    private val now: ()->Long = {System.nanoTime()/1_000_000L},
) {
    var active=false; private set
    private var generation=0L
    fun start(reports: List<HidReport>): Boolean {
        if(active || reports.size!=4) return false
        active=true
        val token=++generation
        val startedAt=now()
        val gaps=longArrayOf(35,90,35)
        fun step(index: Int): Boolean {
            if(!active || token!=generation) return false
            if(now()-startedAt>250) { cancel(); failed(); return false }
            if(!transmit(reports[index])) { cancel(); failed(); return false }
            if(index==3) { active=false; finished() }
            else later(gaps[index]) { step(index+1) }
            return true
        }
        return step(0)
    }
    fun cancel() { generation++; val wasActive=active; active=false; if(wasActive) finished() }
}
