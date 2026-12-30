package com.exmore.app.v11.ui

import com.exmore.app.v11.NeoTransition
import com.exmore.app.v11.neoSwipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class NeoInteractiveMotionTest {
    @Test fun everyEffectHasTwoContinuouslyChangingFrames() {
        val midpoints = NeoTransition.entries.map { style ->
            for (direction in listOf(-1f, 1f)) {
                val start = neoPageFrames(style, 0f, direction)
                val quarter = neoPageFrames(style, .25f, direction)
                val half = neoPageFrames(style, .5f, direction)
                val end = neoPageFrames(style, 1f, direction)
                assertEquals(NeoNavigationFrame(), start.outgoing)
                assertEquals(0f, start.incoming.alpha, 0f)
                assertNotEquals(quarter, half)
                assertEquals(0f, end.outgoing.alpha, 0f)
                assertEquals(NeoNavigationFrame(), end.incoming)
            }
            neoPageFrames(style, .5f, 1f)
        }
        assertEquals(6, midpoints.distinct().size)
        val flip = neoPageFrames(NeoTransition.FLIP, .5f, 1f)
        assertEquals(-42.5f, flip.outgoing.rotationY, 0f)
        assertEquals(42.5f, flip.incoming.rotationY, 0f)
        assertEquals(-42.5f, neoPageFrames(NeoTransition.FLIP, .5f, -1f).incoming.rotationY, 0f)
    }

    @Test fun gesturesCanReverseAndCancelWithoutChangingDate() = runBlocking {
        val motion = NeoInteractiveMotion("November")
        val commits = mutableListOf<Long>()
        assertTrue(motion.begin())
        motion.seek("December", .3f, 1f, 1L)
        assertEquals("November", motion.base)
        assertEquals("December", motion.target)
        assertEquals(.3f, motion.progress, 0f)
        motion.seek("November", 0f, -1f, -1L)
        assertNull(motion.target)
        motion.seek("October", .2f, -1f, -1L)
        assertEquals("October", motion.target)
        motion.release(false)
        motion.finish(0) { commits.add(it) }
        assertEquals("November", motion.base)
        assertNull(motion.target)
        assertTrue(commits.isEmpty())
        assertFalse(motion.busy)
    }

    @Test fun completionAndButtonsCommitExactlyOnce() = runBlocking {
        val motion = NeoInteractiveMotion(0)
        val commits = mutableListOf<Long>()
        motion.begin()
        motion.seek(1, .4f, 1f, 1)
        motion.release(true)
        assertFalse(motion.begin())
        motion.finish(0) { commits.add(it) }
        motion.finish(0) { commits.add(it) }
        assertEquals(1, motion.base)
        motion.button(0, -1f, -1)
        motion.finish(0) { commits.add(it) }
        assertEquals(0, motion.base)
        assertEquals(listOf(1L, -1L), commits)
    }

    @Test fun externalNavigationSupersedesAnInterruptedSwipe() = runBlocking {
        val motion = NeoInteractiveMotion(0)
        motion.begin()
        motion.seek(1, .7f, 1f, 1)
        motion.release(true)
        motion.synchronize(7, 1f, true)
        motion.finish(0) { fail("External navigation must not commit the old swipe") }
        assertEquals(7, motion.base)
        assertFalse(motion.busy)
        motion.synchronize(4, -1f, false)
        assertEquals(4, motion.base)
        assertNull(motion.target)
    }

    @Test fun directionAndProgressUsePhysicalDragDistance() {
        for (rtl in listOf(false, true)) {
            for (distance in listOf(-100f, 100f)) {
                val step = neoSwipeStep(distance, 64f, rtl)!!
                assertEquals(if (distance < 0f) 1f else -1f, neoMotionDirection(step, rtl), 0f)
                assertEquals(.25f, neoDragProgress(distance, 400f), 0f)
            }
        }
        assertNull(neoSwipeStep(32f, 64f, false))
        assertEquals(1f, neoDragProgress(500f, 400f), 0f)
    }
}
