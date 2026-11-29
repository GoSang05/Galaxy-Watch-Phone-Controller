package dev.galaxy.airmouse.wear

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.wear.compose.material3.MaterialTheme
import dev.galaxy.airmouse.core.Kind
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Pure screen tests: input callbacks are recorded, never sent to the user's phone. */
class TouchpadUiTest {
    @get:Rule val compose = createComposeRule()
    private val moves = mutableListOf<Offset>()
    private val scrolls = mutableListOf<Float>()
    private val actions = mutableListOf<Kind>()
    private fun show(ready: Boolean = true) {
        compose.setContent {
            MaterialTheme { TouchpadScreen(WatchState(ready=ready), { x,y -> moves.add(Offset(x,y)) }, { scrolls.add(it) }, { actions.add(it) }) }
        }
    }
    @Test fun screenIsSplitIntoPhysicalThreeQuartersAndOneQuarter() {
        show()
        val root = compose.onNodeWithTag("touch-surface").fetchSemanticsNode().boundsInRoot
        val pad = compose.onNodeWithTag("touchpad").fetchSemanticsNode().boundsInRoot
        val bar = compose.onNodeWithTag("scrollbar").fetchSemanticsNode().boundsInRoot
        assertEquals(root.width*.75f,pad.width,1f)
        assertEquals(root.width*.25f,bar.width,1f)
        assertEquals(pad.right,bar.left,1f)
        assertEquals(root.height,pad.height,1f)
        assertEquals(root.height,bar.height,1f)
    }
    @Test fun padSwipeMovesCursorWithoutClicksOrScroll() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput { swipe(Offset(width*.3f,height*.5f),Offset(width*.7f,height*.55f),300) }
        compose.waitForIdle()
        assertTrue(moves.sumOf { it.x.toDouble() } > 0)
        assertTrue(scrolls.isEmpty()); assertTrue(actions.isEmpty())
    }
    @Test fun scrollbarSwipeOnlyProducesVerticalScroll() {
        show()
        compose.onNodeWithTag("scrollbar").performTouchInput { swipe(Offset(width*.5f,height*.65f),Offset(width*.5f,height*.35f),300) }
        compose.waitForIdle()
        assertTrue(scrolls.sum() < 0)
        assertTrue(moves.isEmpty()); assertTrue(actions.isEmpty())
    }
    @Test fun crossingTheDividerKeepsTheGestureOnItsStartingSurface() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput { swipe(Offset(width*.6f,height*.5f),Offset(width*1.2f,height*.5f),300) }
        compose.waitForIdle()
        assertTrue(moves.sumOf { it.x.toDouble() } > 0)
        assertTrue(scrolls.isEmpty()); assertTrue(actions.isEmpty())
    }
    @Test fun singleAndDoubleTapsAreNotBothSent() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput { click(center) }
        compose.waitUntil(2000) { actions.size==1 }
        assertEquals(listOf(Kind.CLICK),actions)
        actions.clear()
        compose.onNodeWithTag("touchpad").performTouchInput { doubleClick(center) }
        compose.waitUntil(2000) { actions.isNotEmpty() }
        assertEquals(listOf(Kind.DOUBLE_CLICK),actions)
    }
    @Test fun disconnectedScreenDoesNotEmitInput() {
        show(false)
        compose.onNodeWithTag("touchpad").performTouchInput { swipe(Offset(width*.3f,height*.5f),Offset(width*.7f,height*.5f),300); click(center) }
        compose.onNodeWithTag("scrollbar").performTouchInput { swipe(Offset(width*.5f,height*.65f),Offset(width*.5f,height*.35f),300) }
        compose.waitForIdle()
        assertTrue(moves.isEmpty()); assertTrue(scrolls.isEmpty()); assertTrue(actions.isEmpty())
    }
}
