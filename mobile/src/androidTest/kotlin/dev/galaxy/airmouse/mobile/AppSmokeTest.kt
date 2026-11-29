package dev.galaxy.airmouse.mobile

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppSmokeTest {
    @Test fun settingsPersistAndActivityLaunches() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val store=SettingsStore(context)
        val original=store.state.value
        try {
            val expected=original.copy(speed=1.75f,invertX=true,shape=2,cursorSize=32f)
            store.update(expected)
            assertEquals(expected,SettingsStore(context).state.value)
            val intent=Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val activity=instrumentation.startActivitySync(intent)
            instrumentation.waitForIdleSync()
            assertNotNull(activity)
            instrumentation.runOnMainSync { activity.finish() }
        } finally { store.update(original) }
    }
}
