package com.healthindia360.app.data

/**
 * Domain models for On-Device AI Daily Insights.
 * All processing stays 100% on-device across the 4 local trackers.
 */

enum class WellnessPillar(val key: String, val label: String, val targetTab: Int) {
    WATER("water", "Water", 0),
    STEPS("steps", "Steps", 1),
    EXERCISE("exercise", "Exercise", 2),
    SLEEP("sleep", "Sleep", 3);

    companion object {
        fun fromKey(key: String): WellnessPillar =
            entries.firstOrNull { it.key == key } ?: WATER
    }
}

enum class InsightSource(val label: String) {
    GEMINI_AI("Gemini AI"),
    ON_DEVICE_AI("On-Device AI"),
    LOCAL_ENGINE("Local Engine")
}

data class DayBalancePoint(
    val dateKey: String,
    val dayLabel: String,
    val waterRatio: Float,
    val stepsRatio: Float,
    val exerciseRatio: Float,
    val sleepRatio: Float
) {
    val activePillars: Int
        get() = listOf(waterRatio, stepsRatio, exerciseRatio, sleepRatio).count { it >= 0.5f }
}

data class DailyWellnessSnapshot(
    val dateKey: String,
    val waterTotalMl: Int,
    val waterGoalMl: Int,
    val stepsTotal: Int,
    val stepsGoal: Int,
    val stepsDistanceKm: Double,
    val exerciseMinutes: Int,
    val exerciseGoalMinutes: Int = ExerciseDefaults.DEFAULT_GOAL_MINUTES / 2, // 30 min daily target
    val exerciseCount: Int,
    val routineCount: Int,
    val lastExerciseType: String? = null,
    val sleepMinutes: Int,
    val sleepRoundedHalfHours: Double,
    val sleepSevenDayAvgHalfHours: Double,
    val sleepGoalHours: Double,
    val sleepConsistencyLabel: String
)

data class PillarScores(
    val water: Int = 0,
    val steps: Int = 0,
    val exercise: Int = 0,
    val sleep: Int = 0
)

data class InsightRecommendation(
    val id: String,
    val pillar: WellnessPillar,
    val title: String,
    val guidance: String,
    val actionLabel: String,
    val targetTab: Int,
    val priority: Int,
    val impactLabel: String = "",
    val whyNote: String = "",
    val coachPrompt: String = "",
    val progressRatio: Float = 0f
)

data class InsightsReport(
    val readinessScore: Int = 0,
    val statusLabel: String = "Fresh Start",
    val headline: String = "Log your first water, walk, workout, or sleep entry to unlock tailored guidance.",
    val pillarScores: PillarScores = PillarScores(),
    val recommendations: List<InsightRecommendation> = emptyList(),
    val source: InsightSource = InsightSource.LOCAL_ENGINE,
    val generatedAt: String = "",
    val windowDays: Int = ReadinessPipeline.WINDOW_DAYS,
    val averageRatio: Double = 0.0
)
