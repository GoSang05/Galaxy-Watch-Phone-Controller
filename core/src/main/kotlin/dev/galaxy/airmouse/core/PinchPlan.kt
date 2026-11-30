package dev.galaxy.airmouse.core

import kotlin.math.*

/** Two simultaneous symmetric strokes, kept inside the display even at a corner. */
data class PinchPlan(val cx: Float,val cy: Float,val fromRadius: Float,val toRadius: Float) {
    companion object {
        fun create(width: Float,height: Float,x: Float,y: Float,logScale: Float): PinchPlan? {
            if(listOf(width,height,x,y,logScale).any { !it.isFinite() } || min(width,height)<20f) return null
            val from=min(width,height)*.18f
            val to=(from*exp(logScale.coerceIn(-.7f,.7f))).coerceIn(4f,min(width,height)*.4f)
            if(abs(to-from)<1f) return null
            val radius=max(from,to)+2f
            return PinchPlan(x.coerceIn(radius,width-radius),y.coerceIn(2f,height-2f),from,to)
        }
    }
}
