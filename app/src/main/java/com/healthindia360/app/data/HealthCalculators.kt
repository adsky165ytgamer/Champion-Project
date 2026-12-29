package com.healthindia360.app.data

import kotlin.math.roundToInt

/**
 * Measurement system for [BmiCalculator] and [CalorieCalculator].
 */
enum class MeasurementSystem {
    METRIC,
    IMPERIAL
}

/**
 * Standard adult WHO Body Mass Index category bands.
 */
enum class BmiCategory(
    val label: String,
    val rangeLabel: String,
    val summary: String
) {
    UNDERWEIGHT(
        label = "Underweight",
        rangeLabel = "Below 18.5",
        summary = "Lower than the standard adult reference band."
    ),
    NORMAL(
        label = "Normal weight",
        rangeLabel = "18.5 – 24.9",
        summary = "Within the standard adult reference band."
    ),
    OVERWEIGHT(
        label = "Overweight",
        rangeLabel = "25.0 – 29.9",
        summary = "Above the standard adult reference band."
    ),
    OBESITY(
        label = "Obesity",
        rangeLabel = "30.0 and above",
        summary = "Significantly above the standard adult reference band."
    )
}

data class BmiResult(
    val bmi: Double,
    val category: BmiCategory,
    val normalizedHeightCm: Double,
    val normalizedWeightKg: Double
)

enum class BiologicalSex(val label: String, val mifflinOffset: Int) {
    MALE(label = "Male", mifflinOffset = 5),
    FEMALE(label = "Female", mifflinOffset = -161)
}

enum class CalorieActivityLevel(
    val label: String,
    val shortDescription: String,
    val multiplier: Double
) {
    SEDENTARY(
        label = "Sedentary",
        shortDescription = "Desk-bound with little or no structured exercise",
        multiplier = 1.2
    ),
    LIGHT(
        label = "Light",
        shortDescription = "Light walking or exercise 1–3 days per week",
        multiplier = 1.375
    ),
    MODERATE(
        label = "Moderate",
        shortDescription = "Moderate exercise 3–5 days per week",
        multiplier = 1.55
    ),
    ACTIVE(
        label = "Active",
        shortDescription = "Hard training or physical work 6–7 days per week",
        multiplier = 1.725
    ),
    VERY_ACTIVE(
        label = "Very active",
        shortDescription = "Twice-daily training or physically demanding labor",
        multiplier = 1.9
    )
}

data class CalorieResult(
    val bmrCalories: Int,
    val maintenanceCalories: Int,
    val mildDeficitCalories: Int,
    val mildSurplusCalories: Int,
    val activityLevel: CalorieActivityLevel
)

/**
 * Pure Kotlin Body Mass Index calculator supporting metric (cm / kg) and
 * imperial (feet + inches / pounds) inputs.
 */
object BmiCalculator {

    private const val INCHES_TO_CM = 2.54
    private const val POUNDS_TO_KG = 0.45359237

    fun feetAndInchesToCm(feet: Double, inches: Double): Double? {
        if (!feet.isFinite() || !inches.isFinite()) return null
        if (feet < 0.0 || inches < 0.0) return null
        val totalInches = (feet * 12.0) + inches
        if (totalInches <= 0.0) return null
        return totalInches * INCHES_TO_CM
    }

    fun poundsToKg(pounds: Double): Double? {
        if (!pounds.isFinite() || pounds <= 0.0) return null
        return pounds * POUNDS_TO_KG
    }

    fun calculateMetric(heightCm: Double, weightKg: Double): BmiResult? {
        if (!heightCm.isFinite() || !weightKg.isFinite()) return null
        if (heightCm < 50.0 || heightCm > 280.0) return null
        if (weightKg < 15.0 || weightKg > 400.0) return null

        val heightMeters = heightCm / 100.0
        val rawBmi = weightKg / (heightMeters * heightMeters)
        val roundedBmi = (rawBmi * 10.0).roundToInt() / 10.0
        return BmiResult(
            bmi = roundedBmi,
            category = classify(roundedBmi),
            normalizedHeightCm = (heightCm * 10.0).roundToInt() / 10.0,
            normalizedWeightKg = (weightKg * 10.0).roundToInt() / 10.0
        )
    }

    fun calculateImperial(feet: Double, inches: Double, weightLbs: Double): BmiResult? {
        val heightCm = feetAndInchesToCm(feet, inches) ?: return null
        val weightKg = poundsToKg(weightLbs) ?: return null
        return calculateMetric(heightCm = heightCm, weightKg = weightKg)
    }

    fun classify(bmi: Double): BmiCategory = when {
        bmi < 18.5 -> BmiCategory.UNDERWEIGHT
        bmi < 25.0 -> BmiCategory.NORMAL
        bmi < 30.0 -> BmiCategory.OVERWEIGHT
        else -> BmiCategory.OBESITY
    }
}

/**
 * Pure Kotlin daily calorie estimator based on the Mifflin-St Jeor equation.
 * Intended strictly for general wellness estimation, not clinical nutrition prescription.
 */
object CalorieCalculator {

    fun calculateMetric(
        ageYears: Int,
        heightCm: Double,
        weightKg: Double,
        sex: BiologicalSex,
        activityLevel: CalorieActivityLevel
    ): CalorieResult? {
        if (ageYears !in 13..110) return null
        if (!heightCm.isFinite() || !weightKg.isFinite()) return null
        if (heightCm < 50.0 || heightCm > 280.0) return null
        if (weightKg < 15.0 || weightKg > 400.0) return null

        val bmrRaw = (10.0 * weightKg) + (6.25 * heightCm) - (5.0 * ageYears) + sex.mifflinOffset
        val bmr = bmrRaw.roundToInt().coerceAtLeast(800)
        val maintenance = (bmrRaw * activityLevel.multiplier).roundToInt().coerceAtLeast(bmr)
        val mildDeficit = (maintenance - 350).coerceAtLeast(1200)
        val mildSurplus = maintenance + 300

        return CalorieResult(
            bmrCalories = bmr,
            maintenanceCalories = maintenance,
            mildDeficitCalories = mildDeficit,
            mildSurplusCalories = mildSurplus,
            activityLevel = activityLevel
        )
    }

    fun calculateImperial(
        ageYears: Int,
        feet: Double,
        inches: Double,
        weightLbs: Double,
        sex: BiologicalSex,
        activityLevel: CalorieActivityLevel
    ): CalorieResult? {
        val heightCm = BmiCalculator.feetAndInchesToCm(feet, inches) ?: return null
        val weightKg = BmiCalculator.poundsToKg(weightLbs) ?: return null
        return calculateMetric(
            ageYears = ageYears,
            heightCm = heightCm,
            weightKg = weightKg,
            sex = sex,
            activityLevel = activityLevel
        )
    }
}
