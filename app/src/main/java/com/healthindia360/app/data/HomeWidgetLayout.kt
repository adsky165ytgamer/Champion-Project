package com.healthindia360.app.data

import android.content.Context
import com.healthindia360.app.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/**
 * Canonical identifiers for every customizable widget on the Home canvas.
 */
enum class HomeWidgetId(
    val key: String,
    val title: String,
    val iconRes: Int,
    val defaultCol: Int,
    val defaultRow: Int,
    val defaultColSpan: Int,
    val defaultRowSpan: Int,
    val minColSpan: Int = 1,
    val minRowSpan: Int = 1,
    val maxColSpan: Int = HomeLayoutEngine.GRID_COLUMNS,
    val maxRowSpan: Int = 4
) {
    READINESS_SCORE(
        key = "readiness_score",
        title = "Readiness",
        iconRes = R.drawable.ic_bento_home,
        defaultCol = 0,
        defaultRow = 0,
        defaultColSpan = 4,
        defaultRowSpan = 2
    ),
    NEXT_DUE_DOSE(
        key = "next_due_dose",
        title = "Next dose",
        iconRes = R.drawable.ic_bento_reminder,
        defaultCol = 0,
        defaultRow = 2,
        defaultColSpan = 4,
        defaultRowSpan = 2
    ),
    DOSES(
        key = "doses",
        title = "Doses",
        iconRes = R.drawable.ic_bento_reminder,
        defaultCol = 0,
        defaultRow = 4,
        defaultColSpan = 2,
        defaultRowSpan = 2
    ),
    ACTIVITY(
        key = "activity",
        title = "Activity",
        iconRes = R.drawable.ic_nav_exercise,
        defaultCol = 2,
        defaultRow = 4,
        defaultColSpan = 2,
        defaultRowSpan = 2
    ),
    HYDRATION(
        key = "hydration",
        title = "Hydration",
        iconRes = R.drawable.ic_nav_water,
        defaultCol = 0,
        defaultRow = 6,
        defaultColSpan = 2,
        defaultRowSpan = 2
    ),
    BILLS(
        key = "bills",
        title = "Bills",
        iconRes = R.drawable.ic_bento_bill,
        defaultCol = 2,
        defaultRow = 6,
        defaultColSpan = 2,
        defaultRowSpan = 2
    ),
    SEVEN_DAY_BALANCE(
        key = "seven_day_balance",
        title = "7-day balance",
        iconRes = R.drawable.ic_nav_sleep,
        defaultCol = 0,
        defaultRow = 8,
        defaultColSpan = 4,
        defaultRowSpan = 3
    ),
    ACTIVITY_TABLE(
        key = "activity_table",
        title = "Your Activity Table",
        iconRes = R.drawable.ic_table_chart,
        defaultCol = 0,
        defaultRow = 11,
        defaultColSpan = 4,
        defaultRowSpan = 2
    ),
    TODAY_SCHEDULE(
        key = "today_schedule",
        title = "Today's schedule",
        iconRes = R.drawable.ic_bento_medicine,
        defaultCol = 0,
        defaultRow = 13,
        defaultColSpan = 4,
        defaultRowSpan = 2
    ),
    AI_INSIGHTS(
        key = "ai_insights",
        title = "AI Insights",
        iconRes = R.drawable.ic_nav_insights,
        defaultCol = 0,
        defaultRow = 15,
        defaultColSpan = 4,
        defaultRowSpan = 1
    );

    companion object {
        fun fromKey(key: String): HomeWidgetId? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Persistent grid placement and size for one Home canvas widget.
 */
data class HomeWidgetPlacement(
    val id: HomeWidgetId,
    val col: Int,
    val row: Int,
    val colSpan: Int,
    val rowSpan: Int,
    val visible: Boolean = true
) {
    fun overlaps(other: HomeWidgetPlacement): Boolean {
        if (id == other.id || !visible || !other.visible) return false
        val colOverlap = col < other.col + other.colSpan && col + colSpan > other.col
        val rowOverlap = row < other.row + other.rowSpan && row + rowSpan > other.row
        return colOverlap && rowOverlap
    }

    fun clamped(columns: Int = HomeLayoutEngine.GRID_COLUMNS): HomeWidgetPlacement {
        val safeColSpan = colSpan.coerceIn(id.minColSpan, min(id.maxColSpan, columns))
        val safeRowSpan = rowSpan.coerceIn(id.minRowSpan, id.maxRowSpan)
        val safeCol = col.coerceIn(0, max(0, columns - safeColSpan))
        val safeRow = row.coerceAtLeast(0)
        return copy(
            col = safeCol,
            row = safeRow,
            colSpan = safeColSpan,
            rowSpan = safeRowSpan
        )
    }
}

/**
 * Adaptive display tier derived strictly from a widget's current grid span.
 */
enum class WidgetSizeTier {
    /** 1×1 square tile (~85–110dp): single icon + key metric / compact status. */
    COMPACT_SQUARE,
    /** Horizontal or slim strip (colSpan >= 2, rowSpan == 1): inline icon + metric + quick bar/status. */
    HORIZONTAL_SLIM,
    /** Vertical narrow strip (colSpan == 1, rowSpan >= 2): stacked icon + value + mini bar. */
    VERTICAL_SLIM,
    /** Standard half-width card (colSpan in 2..3, rowSpan >= 2): headline, progress bar, subtitle. */
    MEDIUM,
    /** Full-width expanded card (colSpan >= 4, rowSpan >= 2): full rich details and interactive controls. */
    EXPANDED;

    companion object {
        fun fromSpan(colSpan: Int, rowSpan: Int): WidgetSizeTier = when {
            colSpan <= 1 && rowSpan <= 1 -> COMPACT_SQUARE
            colSpan <= 1 -> VERTICAL_SLIM
            rowSpan <= 1 -> HORIZONTAL_SLIM
            colSpan >= HomeLayoutEngine.GRID_COLUMNS -> EXPANDED
            else -> MEDIUM
        }
    }
}

/**
 * Pure Kotlin layout engine for placing, dragging, resizing, resolving collisions,
 * collapsing conditionally hidden rows, and serializing the Home grid.
 */
object HomeLayoutEngine {
    const val GRID_COLUMNS = 4
    private const val LAYOUT_SCHEMA_VERSION = 1

    fun defaultLayout(): List<HomeWidgetPlacement> =
        HomeWidgetId.entries.map { id ->
            HomeWidgetPlacement(
                id = id,
                col = id.defaultCol,
                row = id.defaultRow,
                colSpan = id.defaultColSpan,
                rowSpan = id.defaultRowSpan,
                visible = true
            )
        }

    /**
     * Ensures all known [HomeWidgetId]s exist once, clamps coordinates inside [GRID_COLUMNS],
     * and resolves any overlapping visible placements deterministically.
     */
    fun normalize(raw: List<HomeWidgetPlacement>): List<HomeWidgetPlacement> {
        val byId = LinkedHashMap<HomeWidgetId, HomeWidgetPlacement>()
        raw.forEach { placement ->
            byId[placement.id] = placement.clamped(GRID_COLUMNS)
        }
        HomeWidgetId.entries.forEach { id ->
            if (!byId.containsKey(id)) {
                byId[id] = HomeWidgetPlacement(
                    id = id,
                    col = id.defaultCol,
                    row = id.defaultRow,
                    colSpan = id.defaultColSpan,
                    rowSpan = id.defaultRowSpan,
                    visible = true
                )
            }
        }
        return resolveCollisions(byId.values.toList(), anchorId = null)
    }

    /**
     * Moves [id] to `(targetCol, targetRow)` (clamped to grid bounds) and pushes colliding
     * visible widgets smoothly downward so nothing overlaps unreadably.
     */
    fun moveWidget(
        current: List<HomeWidgetPlacement>,
        id: HomeWidgetId,
        targetCol: Int,
        targetRow: Int
    ): List<HomeWidgetPlacement> {
        val updated = current.map { p ->
            if (p.id == id) {
                p.copy(col = targetCol, row = targetRow).clamped(GRID_COLUMNS)
            } else {
                p
            }
        }
        return resolveCollisions(updated, anchorId = id)
    }

    /**
     * Resizes [id] to `(targetColSpan, targetRowSpan)` (clamped to `[1..GRID_COLUMNS]` × `[1..4]`),
     * adjusting `col` leftwards if needed to stay inside the grid, and resolves any collisions.
     */
    fun resizeWidget(
        current: List<HomeWidgetPlacement>,
        id: HomeWidgetId,
        targetColSpan: Int,
        targetRowSpan: Int
    ): List<HomeWidgetPlacement> {
        val updated = current.map { p ->
            if (p.id == id) {
                p.copy(colSpan = targetColSpan, rowSpan = targetRowSpan).clamped(GRID_COLUMNS)
            } else {
                p
            }
        }
        return resolveCollisions(updated, anchorId = id)
    }

    /**
     * Toggles visibility of [id]. When restoring a hidden widget, finds a clean slot near
     * its previous position (or first non-overlapping spot) if needed.
     */
    fun setWidgetVisible(
        current: List<HomeWidgetPlacement>,
        id: HomeWidgetId,
        visible: Boolean
    ): List<HomeWidgetPlacement> {
        val updated = current.map { p ->
            if (p.id == id) p.copy(visible = visible) else p
        }
        return if (visible) resolveCollisions(updated, anchorId = id) else updated
    }

    /**
     * Deterministic collision solver:
     * - Anchored widget (the one actively dragged/resized/restored) keeps its exact position.
     * - Remaining visible widgets are sorted top-to-bottom / left-to-right and nudged downward
     *   whenever they intersect an already placed widget.
     */
    fun resolveCollisions(
        items: List<HomeWidgetPlacement>,
        anchorId: HomeWidgetId?
    ): List<HomeWidgetPlacement> {
        val placed = mutableListOf<HomeWidgetPlacement>()
        val resultMap = LinkedHashMap<HomeWidgetId, HomeWidgetPlacement>()

        val visibleSorted = items
            .filter { it.visible }
            .sortedWith(
                compareBy<HomeWidgetPlacement>(
                    { if (it.id == anchorId) -1 else 0 },
                    { it.row },
                    { it.col },
                    { it.id.ordinal }
                )
            )

        for (item in visibleSorted) {
            var candidate = item.clamped(GRID_COLUMNS)
            if (item.id != anchorId) {
                var safety = 0
                while (placed.any { it.overlaps(candidate) } && safety < 120) {
                    val blockerBottom = placed
                        .filter { it.overlaps(candidate) }
                        .maxOf { it.row + it.rowSpan }
                    candidate = candidate.copy(row = blockerBottom)
                    safety++
                }
            } else {
                // Anchor wins its target slot; subsequent items shift cleanly below it.
            }
            placed.add(candidate)
            resultMap[candidate.id] = candidate
        }

        // Hidden items keep their saved coordinates untouched so restoring feels natural.
        items.filter { !it.visible }.forEach { hidden ->
            resultMap[hidden.id] = hidden.clamped(GRID_COLUMNS)
        }

        return HomeWidgetId.entries.mapNotNull { resultMap[it] }
    }

    /**
     * Produces a display-only list with completely empty horizontal rows removed so
     * conditionally absent widgets (like `NEXT_DUE_DOSE` when no dose is due) never leave
     * an awkward blank band — without mutating the user's persisted layout.
     */
    fun compactEmptyRowsForRender(
        items: List<HomeWidgetPlacement>,
        availableIds: Set<HomeWidgetId>
    ): List<HomeWidgetPlacement> {
        val visible = items.filter { it.visible && it.id in availableIds }
        if (visible.isEmpty()) return emptyList()

        val maxRow = visible.maxOf { it.row + it.rowSpan }
        val occupied = BooleanArray(maxRow) { false }
        visible.forEach { p ->
            for (r in p.row until (p.row + p.rowSpan)) {
                if (r in occupied.indices) occupied[r] = true
            }
        }
        val rowMap = IntArray(maxRow + 1)
        var cursor = 0
        for (r in 0 until maxRow) {
            rowMap[r] = cursor
            if (occupied[r]) cursor++
        }
        rowMap[maxRow] = cursor

        return visible.map { p ->
            p.copy(row = rowMap[p.row.coerceIn(0, maxRow)])
        }
    }

    /**
     * Returns total occupied row count for sizing the canvas height smoothly.
     */
    fun totalRows(items: List<HomeWidgetPlacement>, extraTrailingRows: Int = 0): Int {
        if (items.isEmpty()) return max(1, extraTrailingRows)
        return items.maxOf { it.row + it.rowSpan } + extraTrailingRows
    }

    fun toJson(items: List<HomeWidgetPlacement>): String {
        val root = JSONObject()
        root.put("version", LAYOUT_SCHEMA_VERSION)
        val arr = JSONArray()
        items.forEach { p ->
            val obj = JSONObject()
            obj.put("id", p.id.key)
            obj.put("col", p.col)
            obj.put("row", p.row)
            obj.put("colSpan", p.colSpan)
            obj.put("rowSpan", p.rowSpan)
            obj.put("visible", p.visible)
            arr.put(obj)
        }
        root.put("items", arr)
        return root.toString()
    }

    fun fromJson(raw: String?): List<HomeWidgetPlacement> {
        if (raw.isNullOrBlank()) return defaultLayout()
        return runCatching {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("items") ?: return defaultLayout()
            val parsed = mutableListOf<HomeWidgetPlacement>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = HomeWidgetId.fromKey(obj.optString("id")) ?: continue
                parsed.add(
                    HomeWidgetPlacement(
                        id = id,
                        col = obj.optInt("col", id.defaultCol),
                        row = obj.optInt("row", id.defaultRow),
                        colSpan = obj.optInt("colSpan", id.defaultColSpan),
                        rowSpan = obj.optInt("rowSpan", id.defaultRowSpan),
                        visible = obj.optBoolean("visible", true)
                    )
                )
            }
            if (parsed.isEmpty()) defaultLayout() else normalize(parsed)
        }.getOrElse { defaultLayout() }
    }
}

/**
 * Local persistent store for the user's customized Home widget canvas.
 * Follows the same synchronous [SharedPreferences] + [StateFlow] pattern as [UiPreferences]
 * so the Home grid renders in its saved arrangement on frame 1 with zero layout flicker.
 */
class HomeLayoutStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _placements = MutableStateFlow(
        HomeLayoutEngine.fromJson(prefs.getString(KEY_LAYOUT_JSON, null))
    )
    val placements: StateFlow<List<HomeWidgetPlacement>> = _placements.asStateFlow()

    fun saveAll(items: List<HomeWidgetPlacement>) {
        val normalized = HomeLayoutEngine.normalize(items)
        prefs.edit().putString(KEY_LAYOUT_JSON, HomeLayoutEngine.toJson(normalized)).apply()
        _placements.value = normalized
    }

    fun moveWidget(id: HomeWidgetId, targetCol: Int, targetRow: Int) {
        saveAll(HomeLayoutEngine.moveWidget(_placements.value, id, targetCol, targetRow))
    }

    fun resizeWidget(id: HomeWidgetId, targetColSpan: Int, targetRowSpan: Int) {
        saveAll(HomeLayoutEngine.resizeWidget(_placements.value, id, targetColSpan, targetRowSpan))
    }

    fun setWidgetVisible(id: HomeWidgetId, visible: Boolean) {
        saveAll(HomeLayoutEngine.setWidgetVisible(_placements.value, id, visible))
    }

    fun resetToDefault() {
        val defaults = HomeLayoutEngine.defaultLayout()
        prefs.edit().remove(KEY_LAYOUT_JSON).apply()
        _placements.value = defaults
    }

    companion object {
        private const val PREFS_NAME = "healthindia360_home_layout_prefs"
        private const val KEY_LAYOUT_JSON = "home_widget_layout_v1"
    }
}
