package dev.galaxy.airmouse.mobile

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

data class MouseSettings(val enabled: Boolean = true, val speed: Float = 1f, val invertX: Boolean = false, val invertY: Boolean = false, val swapAxes: Boolean = false, val cursorSize: Float = 26f, val shape: Int = 0, val deadzone: Float = 0.035f, val watchSensitivity: Float = 1f)
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("airmouse", Context.MODE_PRIVATE)
    val state = MutableStateFlow(read())
    private fun read() = MouseSettings(prefs.getBoolean("enabled", true), prefs.getFloat("speed", 1f).coerceIn(.25f, 3f), prefs.getBoolean("ix", false), prefs.getBoolean("iy", false), prefs.getBoolean("swap", false), prefs.getFloat("size",26f).coerceIn(16f,48f), prefs.getInt("shape",0).coerceIn(0,2), prefs.getFloat("dead",.035f).coerceIn(.01f,.15f), prefs.getFloat("sensitivity",1f).coerceIn(.3f,3f))
    fun update(s: MouseSettings) {
        prefs.edit().putBoolean("enabled",s.enabled).putFloat("speed",s.speed).putBoolean("ix",s.invertX).putBoolean("iy",s.invertY).putBoolean("swap",s.swapAxes).putFloat("size",s.cursorSize).putInt("shape",s.shape).putFloat("dead",s.deadzone).putFloat("sensitivity",s.watchSensitivity).apply()
        state.value = s
    }
    fun refresh() { state.value = read() }
}

data class ServiceStatus(val running: Boolean = false, val watch: String = "연결 대기", val active: Boolean = false, val dragging: Boolean = false, val battery: Int = -1, val error: String? = null, val latencyMs: Long = 0)
object ServiceBridge {
    val state = MutableStateFlow(ServiceStatus())
    var service: AirMouseService? = null
}
