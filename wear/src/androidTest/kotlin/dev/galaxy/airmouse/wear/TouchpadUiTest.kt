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
    private val pans = mutableListOf<Offset>()
    private val zooms = mutableListOf<Float>()
    private val actions = mutableListOf<Kind>()
    private fun show(ready: Boolean = true) {
        compose.setContent {
            MaterialTheme { TouchpadScreen(WatchState(ready=ready), { x,y,_ -> moves.add(Offset(x,y)) }, { x,y -> pans.add(Offset(x,y)); scrolls.add(y) }, { actions.add(it) }, { zooms.add(it) }) }
        }
    }
    @Test fun wholeScreenIsOneTouchpadWithoutScrollbar() {
        show()
        val root = compose.onNodeWithTag("touch-surface").fetchSemanticsNode().boundsInRoot
        val pad = compose.onNodeWithTag("touchpad").fetchSemanticsNode().boundsInRoot
        assertEquals(root, pad)
        compose.onNodeWithTag("scrollbar").assertDoesNotExist()
        compose.onNodeWithTag("open-menu").assertDoesNotExist()
        compose.onNodeWithText("다음 기기").assertDoesNotExist()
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
    @Test fun twoFingerHoldScrollsInBothDirectionsWithoutClicks() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput {
            down(0, Offset(width*.4f,height*.65f))
            down(1, Offset(width*.6f,height*.65f))
            advanceEventTime(700)
            moveBy(0, Offset(0f,-height*.25f))
            moveBy(1, Offset(0f,-height*.25f))
            up(1); up(0)
        }
        compose.waitForIdle()
        assertTrue("Two fingers moving upward scroll down the page",scrolls.sum()>0)
        assertTrue(moves.isEmpty()); assertTrue(actions.isEmpty())
        scrolls.clear()
        compose.onNodeWithTag("touchpad").performTouchInput {
            down(0, Offset(width*.4f,height*.35f))
            down(1, Offset(width*.6f,height*.35f))
            moveBy(0, Offset(0f,height*.25f))
            moveBy(1, Offset(0f,height*.25f))
            up(0); up(1)
        }
        compose.waitForIdle()
        assertTrue("Two fingers moving downward scroll up the page",scrolls.sum()<0)
        assertTrue(moves.isEmpty()); assertTrue(actions.isEmpty())
    }
    @Test fun liftingOneFingerStopsScrollWithoutCursorTailOrClick() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput {
            down(0, Offset(width*.4f,height*.6f))
            down(1, Offset(width*.6f,height*.6f))
            moveBy(0, Offset(0f,-height*.2f))
            moveBy(1, Offset(0f,-height*.2f))
            up(1)
        }
        compose.waitForIdle()
        val before = scrolls.sum()
        assertTrue(before>0)
        compose.onNodeWithTag("touchpad").performTouchInput { moveBy(0,Offset(40f,40f)); up(0) }
        compose.waitForIdle()
        assertEquals(before,scrolls.sum(),.001f)
        assertTrue(moves.isEmpty()); assertTrue(actions.isEmpty())
        compose.onNodeWithTag("touchpad").performTouchInput { swipe(Offset(width*.3f,height*.5f),Offset(width*.7f,height*.5f),300) }
        compose.waitForIdle()
        assertTrue(moves.sumOf { it.x.toDouble() }>0)
        assertTrue(actions.isEmpty())
    }
    @Test fun twoFingerHorizontalPanScrollsWithoutClickOrCursorMovement() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput {
            down(0,Offset(width*.35f,height*.5f))
            down(1,Offset(width*.55f,height*.5f))
            advanceEventTime(800)
            updatePointerTo(0,Offset(width*.5f,height*.5f))
            updatePointerTo(1,Offset(width*.7f,height*.5f))
            move()
            up(0); up(1)
        }
        compose.waitForIdle()
        assertEquals(0f,scrolls.sum(),.001f); assertTrue(moves.isEmpty()); assertTrue(actions.isEmpty())
        assertTrue(pans.sumOf { it.x.toDouble() }<0); assertTrue(zooms.isEmpty())
    }
    @Test fun addingSecondFingerDuringCursorDragSwitchesToScrollWithoutJump() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput {
            down(0,Offset(width*.3f,height*.6f))
            moveBy(0,Offset(width*.2f,0f))
        }
        compose.waitForIdle()
        val cursorEvents = moves.size
        assertTrue(cursorEvents>0)
        compose.onNodeWithTag("touchpad").performTouchInput {
            down(1,Offset(width*.65f,height*.6f))
            moveBy(0,Offset(0f,-height*.2f))
            moveBy(1,Offset(0f,-height*.2f))
            up(0); up(1)
        }
        compose.waitForIdle()
        assertEquals(cursorEvents,moves.size)
        assertTrue(scrolls.sum()>0); assertTrue(actions.isEmpty())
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
        assertTrue(pans.sumOf { it.x.toDouble() }<0)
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
    @Test fun pinchOutAndInZoomWithoutMovingOrScrolling() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput {
            down(0,Offset(width*.4f,height*.5f)); down(1,Offset(width*.6f,height*.5f))
            updatePointerTo(0,Offset(width*.2f,height*.5f)); updatePointerTo(1,Offset(width*.8f,height*.5f)); move()
            up(0); up(1)
        }
        compose.waitForIdle()
        assertTrue(zooms.sum()>0); assertTrue(moves.isEmpty()); assertTrue(pans.isEmpty()); assertTrue(actions.isEmpty())
        zooms.clear()
        compose.onNodeWithTag("touchpad").performTouchInput {
            down(0,Offset(width*.2f,height*.5f)); down(1,Offset(width*.8f,height*.5f))
            updatePointerTo(0,Offset(width*.4f,height*.5f)); updatePointerTo(1,Offset(width*.6f,height*.5f)); move()
            up(1); up(0)
        }
        compose.waitForIdle()
        assertTrue(zooms.sum()<0); assertTrue(moves.isEmpty()); assertTrue(pans.isEmpty()); assertTrue(actions.isEmpty())
    }
    @Test fun diagonalPanIncludesBothAxesAndNeverPinches() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput {
            down(0,Offset(width*.3f,height*.6f)); down(1,Offset(width*.5f,height*.6f))
            updatePointerTo(0,Offset(width*.45f,height*.4f)); updatePointerTo(1,Offset(width*.65f,height*.4f)); move()
            up(0); up(1)
        }
        compose.waitForIdle()
        assertTrue(pans.sumOf { it.x.toDouble() }<0); assertTrue(pans.sumOf { it.y.toDouble() }>0)
        assertTrue(zooms.isEmpty()); assertTrue(moves.isEmpty()); assertTrue(actions.isEmpty())
    }
    @Test fun bottomEdgeUpAndHoldOpensRecentAppsOnceWithoutClickOrScroll() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput {
            down(Offset(width*.5f,height*.96f))
            moveTo(Offset(width*.5f,height*.65f),100)
            advanceEventTime(450)
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf(Kind.RECENTS),actions)
        assertTrue(moves.isEmpty()); assertTrue(pans.isEmpty()); assertTrue(zooms.isEmpty())
    }
    @Test fun rightEdgeLeftSwipeGoesBackWithoutCursorOrClick() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput {
            swipe(Offset(width*.97f,height*.5f),Offset(width*.55f,height*.5f),250)
        }
        compose.waitForIdle()
        assertEquals(listOf(Kind.BACK),actions)
        assertTrue(moves.isEmpty()); assertTrue(pans.isEmpty()); assertTrue(zooms.isEmpty())
    }
    @Test fun interiorLeftSwipeStillMovesCursorWithoutBack() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput {
            swipe(Offset(width*.7f,height*.5f),Offset(width*.3f,height*.5f),250)
        }
        compose.waitForIdle()
        assertTrue(moves.sumOf { it.x.toDouble() }<0)
        assertTrue(actions.isEmpty()); assertTrue(pans.isEmpty()); assertTrue(zooms.isEmpty())
    }
    @Test fun bottomEdgeQuickSwipeDoesNotOpenRecentAppsOrClick() {
        show()
        compose.onNodeWithTag("touchpad").performTouchInput {
            swipe(Offset(width*.5f,height*.96f),Offset(width*.5f,height*.65f),180)
        }
        compose.waitForIdle()
        assertTrue(actions.isEmpty()); assertTrue(moves.isEmpty()); assertTrue(pans.isEmpty())
    }
}
