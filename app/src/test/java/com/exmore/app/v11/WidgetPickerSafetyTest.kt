package com.exmore.app.v11

import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import com.exmore.app.R
import com.exmore.app.widget.NeoCalendarWidgetRenderer
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WidgetPickerSafetyTest {
    @Test fun pickerPreviewsInflateInAHostWithoutWidgetData() {
        val ctx = RuntimeEnvironment.getApplication()
        val previews = listOf(
            R.layout.widget_calendar_preview to R.layout.widget_calendar_v2,
            R.layout.widget_tasks_preview to R.layout.widget_tasks,
            R.layout.widget_today_preview to R.layout.neo4_widget_summary,
            R.layout.widget_finance_preview to R.layout.neo4_widget_summary,
        )
        for ((layout, liveLayout) in previews) {
            assertNotEquals(liveLayout, layout)
            val preview = RemoteViews(ctx.packageName, layout).apply(ctx, FrameLayout(ctx)) as android.widget.LinearLayout
            assertTrue((preview.getChildAt(1) as TextView).text.isNotBlank())
        }
    }

    @Test fun fourCalendarPaintLayersStayBelowTwoMiBForAnyHostSize() {
        val sizes = listOf(0, 160, 300, 450, 1200, Int.MAX_VALUE)
        for (w in sizes) for (h in sizes) {
            val layers = 4 * NeoCalendarWidgetRenderer.rasterWidth(w) *
                NeoCalendarWidgetRenderer.rasterHeight(h) * 4
            assertTrue(layers in 1 until 2 * 1024 * 1024)
        }
    }
}
