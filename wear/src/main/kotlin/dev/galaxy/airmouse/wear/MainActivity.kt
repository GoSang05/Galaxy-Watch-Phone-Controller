package dev.galaxy.airmouse.wear

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.wear.compose.material3.MaterialTheme

class MainActivity : ComponentActivity() {
    private lateinit var controller: WatchController
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = WatchController(this)
        setContent {
            val state by controller.state.collectAsState()
            MaterialTheme { TouchpadScreen(state, controller::move, controller::scroll, controller::action,controller::zoom) }
        }
    }
    override fun onResume() {
        super.onResume(); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        controller.resume()
    }
    override fun onPause() {
        controller.pause(); window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onPause()
    }
    override fun onDestroy() { controller.destroy(); super.onDestroy() }
}
