package dev.galaxy.airmouse.mobile

import android.accessibilityservice.AccessibilityService
import android.graphics.*
import android.view.*
import dev.galaxy.airmouse.core.CursorBounds

class CursorOverlay(private val service: AccessibilityService) {
    val bounds = CursorBounds()
    private val wm = service.getSystemService(WindowManager::class.java)
    private var attached = false
    var settings = MouseSettings()
        set(value) { field = value; view.invalidate() }
    var dragging = false
    private val view = object : View(service) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            val unit = settings.cursorSize * resources.displayMetrics.density / 26f
            canvas.save(); canvas.translate(bounds.x, bounds.y); canvas.scale(unit, unit)
            val color = if (dragging) Color.rgb(255, 192, 104) else Color.rgb(128, 216, 255)
            paint.strokeWidth = 2f; paint.color = Color.BLACK; paint.style = Paint.Style.STROKE
            when (settings.shape) {
                1 -> {
                    canvas.drawCircle(0f,0f,10f,paint)
                    paint.color = color; paint.style = Paint.Style.FILL; canvas.drawCircle(0f,0f,8f,paint)
                    paint.color = Color.WHITE; canvas.drawCircle(0f,0f,2f,paint)
                }
                2 -> {
                    paint.strokeWidth=5f; canvas.drawLine(-12f,0f,12f,0f,paint); canvas.drawLine(0f,-12f,0f,12f,paint)
                    paint.strokeWidth=2f; paint.color=color; canvas.drawLine(-12f,0f,12f,0f,paint); canvas.drawLine(0f,-12f,0f,12f,paint)
                }
                else -> {
                    val path = Path().apply { moveTo(0f,0f); lineTo(3f,25f); lineTo(9f,18f); lineTo(15f,29f); lineTo(20f,26f); lineTo(14f,15f); lineTo(24f,15f); close() }
                    paint.style=Paint.Style.FILL; paint.color=color; canvas.drawPath(path,paint)
                    paint.style=Paint.Style.STROKE; paint.color=Color.WHITE; canvas.drawPath(path,paint)
                }
            }
            canvas.restore()
        }
    }
    fun resize() {
        val r = wm.currentWindowMetrics.bounds
        bounds.resize(r.width().toFloat(),r.height().toFloat()); view.invalidate()
    }
    fun show() {
        if (attached) return
        resize()
        val params = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            setFitInsetsTypes(0)
            title = "Air Mouse cursor"
        }
        wm.addView(view,params); attached=true
    }
    fun move(dx: Float, dy: Float) { bounds.move(dx,dy); view.postInvalidateOnAnimation() }
    fun redraw() { view.postInvalidateOnAnimation() }
    fun hide() { if (attached) { wm.removeView(view); attached=false } }
}
