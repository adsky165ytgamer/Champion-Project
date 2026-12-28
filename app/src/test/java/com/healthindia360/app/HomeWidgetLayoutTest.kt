package com.healthindia360.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.healthindia360.app.data.HomeLayoutEngine
import com.healthindia360.app.data.HomeLayoutStore
import com.healthindia360.app.data.HomeWidgetId
import com.healthindia360.app.data.WidgetSizeTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HealthIndia360App::class)
class HomeWidgetLayoutTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("healthindia360_home_layout_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun defaultLayoutHasAllWidgetsInsideGridWithoutOverlaps() {
        val defaults = HomeLayoutEngine.defaultLayout()
        assertEquals(HomeWidgetId.entries.size, defaults.size)
        for (i in defaults.indices) {
            val a = defaults[i]
            assertTrue("Widget ${a.id} out of column bounds", a.col >= 0 && a.col + a.colSpan <= HomeLayoutEngine.GRID_COLUMNS)
            for (j in i + 1 until defaults.size) {
                assertFalse("Widgets ${a.id} and ${defaults[j].id} overlap", a.overlaps(defaults[j]))
            }
        }
    }

    @Test
    fun moveAndResizeDownTo1x1ResolveCollisionsWithoutOverlaps() {
        val base = HomeLayoutEngine.defaultLayout()
        val moved = HomeLayoutEngine.moveWidget(base, HomeWidgetId.BILLS, targetCol = 0, targetRow = 0)
        val bills = moved.first { it.id == HomeWidgetId.BILLS }
        assertEquals(0, bills.col)
        assertEquals(0, bills.row)
        assertNoOverlaps(moved)

        val resized = HomeLayoutEngine.resizeWidget(moved, HomeWidgetId.READINESS_SCORE, targetColSpan = 1, targetRowSpan = 1)
        val readiness = resized.first { it.id == HomeWidgetId.READINESS_SCORE }
        assertEquals(1, readiness.colSpan)
        assertEquals(1, readiness.rowSpan)
        assertEquals(WidgetSizeTier.COMPACT_SQUARE, WidgetSizeTier.fromSpan(readiness.colSpan, readiness.rowSpan))
        assertNoOverlaps(resized)

        // Attempt to resize out of grid bounds clamps safely.
        val clamped = HomeLayoutEngine.resizeWidget(resized, HomeWidgetId.ACTIVITY, targetColSpan = 9, targetRowSpan = 9)
        val activity = clamped.first { it.id == HomeWidgetId.ACTIVITY }
        assertTrue(activity.col + activity.colSpan <= HomeLayoutEngine.GRID_COLUMNS)
        assertTrue(activity.rowSpan <= HomeWidgetId.ACTIVITY.maxRowSpan)
        assertNoOverlaps(clamped)
    }

    @Test
    fun hideRestoreAndConditionalRowCompactionPreserveSavedPositions() {
        val base = HomeLayoutEngine.defaultLayout()
        val withoutNextDose = HomeLayoutEngine.compactEmptyRowsForRender(
            base,
            availableIds = HomeWidgetId.entries.toSet() - HomeWidgetId.NEXT_DUE_DOSE
        )
        val dosesRendered = withoutNextDose.first { it.id == HomeWidgetId.DOSES }
        assertEquals(2, dosesRendered.row)

        val hidden = HomeLayoutEngine.setWidgetVisible(base, HomeWidgetId.BILLS, false)
        assertFalse(hidden.first { it.id == HomeWidgetId.BILLS }.visible)
        val restored = HomeLayoutEngine.setWidgetVisible(hidden, HomeWidgetId.BILLS, true)
        assertTrue(restored.first { it.id == HomeWidgetId.BILLS }.visible)
        assertNoOverlaps(restored)
    }

    @Test
    fun homeLayoutStorePersistsAcrossInstancesAndResetsCleanly() {
        val store1 = HomeLayoutStore(context)
        store1.resizeWidget(HomeWidgetId.HYDRATION, targetColSpan = 1, targetRowSpan = 1)
        store1.moveWidget(HomeWidgetId.HYDRATION, targetCol = 3, targetRow = 0)
        store1.setWidgetVisible(HomeWidgetId.AI_INSIGHTS, visible = false)

        val store2 = HomeLayoutStore(context)
        val reloaded = store2.placements.value
        val hydration = reloaded.first { it.id == HomeWidgetId.HYDRATION }
        assertEquals(3, hydration.col)
        assertEquals(0, hydration.row)
        assertEquals(1, hydration.colSpan)
        assertEquals(1, hydration.rowSpan)
        assertFalse(reloaded.first { it.id == HomeWidgetId.AI_INSIGHTS }.visible)

        store2.resetToDefault()
        assertEquals(HomeLayoutEngine.defaultLayout(), store2.placements.value)
    }

    @Test
    fun corruptedJsonFallsBackSafelyToDefaultLayout() {
        assertEquals(HomeLayoutEngine.defaultLayout(), HomeLayoutEngine.fromJson("{broken json"))
        assertEquals(HomeLayoutEngine.defaultLayout(), HomeLayoutEngine.fromJson(""))
        assertEquals(HomeLayoutEngine.defaultLayout(), HomeLayoutEngine.fromJson(null))
    }

    @Test
    fun sizeTiersMapAllSupportedSpans() {
        assertEquals(WidgetSizeTier.COMPACT_SQUARE, WidgetSizeTier.fromSpan(1, 1))
        assertEquals(WidgetSizeTier.HORIZONTAL_SLIM, WidgetSizeTier.fromSpan(2, 1))
        assertEquals(WidgetSizeTier.HORIZONTAL_SLIM, WidgetSizeTier.fromSpan(4, 1))
        assertEquals(WidgetSizeTier.VERTICAL_SLIM, WidgetSizeTier.fromSpan(1, 2))
        assertEquals(WidgetSizeTier.MEDIUM, WidgetSizeTier.fromSpan(2, 2))
        assertEquals(WidgetSizeTier.EXPANDED, WidgetSizeTier.fromSpan(4, 2))
    }

    private fun assertNoOverlaps(items: List<com.healthindia360.app.data.HomeWidgetPlacement>) {
        val visible = items.filter { it.visible }
        for (i in visible.indices) {
            for (j in i + 1 until visible.size) {
                assertFalse("Widgets ${visible[i].id} and ${visible[j].id} overlap", visible[i].overlaps(visible[j]))
            }
        }
    }
}
