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
    @Test fun wholeScreenIsOneTouchpadWithoutScrollbar() {
        show()
        val root = compose.onNodeWithTag("touch-surface").fetchSemanticsNode().boundsInRoot
        val pad = compose.onNodeWithTag("touchpad").fetchSemanticsNode().boundsInRoot
        assertEquals(root, pad)
        compose.onNodeWithTag("scrollbar").assertDoesNotExist()
    }
    @Test fun padSwipeMovesCursorWithoutClicksOrScroll() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput { swipe(Offset(width*.3f,height*.5f),Offset(width*.7f,height*.55f),300) }
        compose.waitForIdle()
        assertTrue(moves.sumOf { it.x.toDouble() } > 0)
        assertTrue(scrolls.isEmpty()); assertTrue(actions.isEmpty())
    }
    @Test fun doubleTapHoldDragOnlyScrollsAndReleaseRestoresMovement() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput {
            click(center)
            advanceEventTime(100)
            down(center)
            // Holding the second tap must not turn into a long press.
            advanceEventTime(700)
            moveBy(Offset(0f, -height * .25f))
            advanceEventTime(700)
            moveBy(Offset(0f, -height * .1f))
            up()
        }
        compose.waitForIdle()
        assertTrue("Upward hold drag must scroll down the page", scrolls.sum() > 0)
        assertTrue(moves.isEmpty()); assertTrue(actions.isEmpty())
        scrolls.clear()
        compose.onNodeWithTag("touchpad").performTouchInput {
            click(center)
            advanceEventTime(100)
            down(center)
            moveBy(Offset(0f, height * .25f))
            up()
        }
        compose.waitForIdle()
        assertTrue("Downward hold drag must scroll up the page", scrolls.sum() < 0)
        assertTrue(moves.isEmpty()); assertTrue(actions.isEmpty())
        compose.onNodeWithTag("touchpad").performTouchInput {
            swipe(Offset(width*.3f,height*.5f),Offset(width*.7f,height*.5f),300)
        }
        compose.waitForIdle()
        assertTrue(moves.sumOf { it.x.toDouble() } > 0)
        assertTrue(actions.isEmpty())
    }
    @Test fun formerScrollbarAreaNowMovesCursor() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput {
            swipe(Offset(width*.85f,height*.4f),Offset(width*.85f,height*.7f),300)
        }
        compose.waitForIdle()
        assertTrue(moves.sumOf { it.y.toDouble() } > 0)
        assertTrue(scrolls.isEmpty()); assertTrue(actions.isEmpty())
    }
    @Test fun horizontalDoubleTapDragDoesNotMoveOrClick() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput {
            click(center)
            advanceEventTime(100)
            down(center)
            moveBy(Offset(width * .25f, 0f))
            up()
        }
        compose.waitForIdle()
        assertTrue(moves.isEmpty()); assertTrue(actions.isEmpty())
        assertEquals(0f, scrolls.sum(), .001f)
    }
    @Test fun longPressStillWorks() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput { longClick(center) }
        compose.waitForIdle()
        assertEquals(listOf(Kind.LONG_PRESS), actions)
        assertTrue(moves.isEmpty()); assertTrue(scrolls.isEmpty())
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
        compose.onNodeWithTag("touchpad").performTouchInput {
            doubleClick(center)
            advanceEventTime(100)
            down(center)
            moveBy(Offset(0f, -height * .25f))
            up()
        }
        compose.waitForIdle()
        assertTrue(moves.isEmpty()); assertTrue(scrolls.isEmpty()); assertTrue(actions.isEmpty())
    }
}
