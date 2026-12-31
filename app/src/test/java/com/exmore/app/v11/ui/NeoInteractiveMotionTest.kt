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
    @Test fun retainedLayersMatchTheFinalAnimatedFrameAfterCommitInEveryEffect() = runBlocking {
        for (style in NeoTransition.entries) for (sign in listOf(-1f, 1f)) {
            val motion = NeoInteractiveMotion("base")
            // These represent retained graphicsLayer blocks from before recomposition.
            val outgoing = { motion.frameFor("base", style, true) }
            val incoming = { motion.frameFor("next", style, true) }
            val commits = mutableListOf<Long>()
            assertTrue(motion.begin())
            motion.seek("next", 1f, sign, 1L)
            val finalFrame = incoming()
            assertEquals(NeoNavigationFrame(), finalFrame)
            assertEquals(0f, outgoing().alpha, 0f)
            motion.release(true)
            motion.finish(0) {
                // Check even before the parent's navigation callback completes.
                assertEquals(finalFrame, incoming())
                assertEquals(0f, outgoing().alpha, 0f)
                commits.add(it)
            }
            assertEquals(finalFrame, incoming())
            assertEquals(0f, outgoing().alpha, 0f)
            assertEquals(listOf(1L), commits)
        }
    }

    @Test fun retainedLayersMatchCancellationAndIgnoreAReversedTarget() = runBlocking {
        for (style in NeoTransition.entries) for (sign in listOf(-1f, 1f)) {
            val motion = NeoInteractiveMotion(0)
            assertTrue(motion.begin())
            motion.seek(1, .5f, sign, 1)
            val baseLayer = { motion.frameFor(0, style, true) }
            val abandonedLayer = { motion.frameFor(1, style, true) }
            motion.seek(-1, .4f, -sign, -1)
            assertEquals(0f, abandonedLayer().alpha, 0f)
            val reversedLayer = { motion.frameFor(-1, style, true) }
            assertEquals(neoPageFrames(style, .4f, -sign).incoming, reversedLayer())
            motion.release(false)
            motion.finish(0) { fail("Canceled swipe must not commit") }
            assertEquals(neoPageFrames(style, 0f, -sign).outgoing, baseLayer())
            assertEquals(0f, reversedLayer().alpha, 0f)
            assertEquals(0f, abandonedLayer().alpha, 0f)
        }
    }

    @Test fun buttonsReducedMotionAndExternalTargetUseTheSameKeyedLayers() = runBlocking {
        for (style in NeoTransition.entries) for (sign in listOf(-1f, 1f)) {
            val motion = NeoInteractiveMotion(0)
            motion.button(1, sign, 1)
            assertEquals(NeoNavigationFrame(), motion.frameFor(0, style, false))
            assertEquals(0f, motion.frameFor(1, style, false).alpha, 0f)
            motion.finish(0) { assertEquals(1L, it) }
            assertEquals(NeoNavigationFrame(), motion.frameFor(1, style, true))
            assertEquals(0f, motion.frameFor(0, style, true).alpha, 0f)
            motion.begin()
            motion.seek(2, .6f, sign, 1)
            val before = motion.frameFor(2, style, true)
            motion.synchronize(2, sign, true)
            assertEquals(before, motion.frameFor(2, style, true))
            motion.finish(0) { fail("Externally selected target must not commit twice") }
            assertEquals(NeoNavigationFrame(), motion.frameFor(2, style, true))
            assertEquals(0f, motion.frameFor(1, style, true).alpha, 0f)
        }
    }
}
