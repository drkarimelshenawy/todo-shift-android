package com.exmore.app.licensing

import android.content.Intent
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.view.View
import com.exmore.app.ExMoreLicenseRuntime
import com.exmore.app.R
import com.exmore.app.v11.*
import com.exmore.app.widget.*
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** No shadow: an unauthenticated local install must not expose widget business data. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class UnlicensedBoundaryTest {
    @Test fun missingLicenseFailsClosedAndPreservesStoredTasks() {
        val c = RuntimeEnvironment.getApplication()
        val runtime = V11Runtime(c)
        val old = runtime.start()
        val task = TaskV11("private", "Private fixture", date = "2026-11-10")
        runtime.saveIfCurrent(old, old.copy(tasks = listOf(task)))
        assertFalse(ExMoreLicenseRuntime.active(c))
        assertTrue(neoWidgetProtected(c, tasks = true))
        val factory = TasksWidgetFactory(c, Intent())
        factory.onCreate()
        factory.onDataSetChanged()
        assertEquals(0, factory.getCount())
        assertNull(factory.getViewAt(0))
        assertEquals(listOf(task), runtime.start().tasks)
    }

    @Test fun missingLicenseHidesCalendarGridEvenWithoutPrivacyPreferences() {
        val c = RuntimeEnvironment.getApplication()
        assertFalse(ExMoreLicenseRuntime.active(c))
        val view = NeoCalendarWidgetRenderer.build(c,13,YearMonth.of(2026,11),V11Database(),300,400)
            .apply(c,FrameLayout(c))
        val grid = view.findViewById<LinearLayout>(R.id.widget_grid)
        assertEquals(View.GONE,grid.visibility)
        assertEquals(0,grid.childCount)
    }
}
