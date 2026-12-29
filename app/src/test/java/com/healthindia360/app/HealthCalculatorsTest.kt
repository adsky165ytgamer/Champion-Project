package com.healthindia360.app

import com.healthindia360.app.data.BiologicalSex
import com.healthindia360.app.data.BmiCalculator
import com.healthindia360.app.data.BmiCategory
import com.healthindia360.app.data.CalorieActivityLevel
import com.healthindia360.app.data.CalorieCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthCalculatorsTest {

    @Test
    fun `bmi metric calculation returns expected value and category`() {
        val result = BmiCalculator.calculateMetric(heightCm = 170.0, weightKg = 68.0)
        assertNotNull(result)
        assertEquals(23.5, result!!.bmi, 0.05)
        assertEquals(BmiCategory.NORMAL, result.category)
    }

    @Test
    fun `bmi imperial calculation matches equivalent metric value`() {
        val imperial = BmiCalculator.calculateImperial(feet = 5.0, inches = 10.0, weightLbs = 170.0)
        assertNotNull(imperial)
        assertEquals(24.4, imperial!!.bmi, 0.1)
        assertEquals(BmiCategory.NORMAL, imperial.category)
    }

    @Test
    fun `bmi category bands classify boundaries accurately`() {
        assertEquals(BmiCategory.UNDERWEIGHT, BmiCalculator.classify(18.4))
        assertEquals(BmiCategory.NORMAL, BmiCalculator.classify(18.5))
        assertEquals(BmiCategory.NORMAL, BmiCalculator.classify(24.9))
        assertEquals(BmiCategory.OVERWEIGHT, BmiCalculator.classify(25.0))
        assertEquals(BmiCategory.OVERWEIGHT, BmiCalculator.classify(29.9))
        assertEquals(BmiCategory.OBESITY, BmiCalculator.classify(30.0))
    }

    @Test
    fun `bmi rejects invalid and out of range inputs`() {
        assertNull(BmiCalculator.calculateMetric(heightCm = 0.0, weightKg = 65.0))
        assertNull(BmiCalculator.calculateMetric(heightCm = 170.0, weightKg = -10.0))
        assertNull(BmiCalculator.calculateMetric(heightCm = 320.0, weightKg = 70.0))
        assertNull(BmiCalculator.calculateImperial(feet = 0.0, inches = 0.0, weightLbs = 150.0))
        assertNull(BmiCalculator.calculateImperial(feet = 5.0, inches = 6.0, weightLbs = 0.0))
    }

    @Test
    fun `calorie calculator applies mifflin st jeor and activity multipliers`() {
        val sedentaryMale = CalorieCalculator.calculateMetric(
            ageYears = 30,
            heightCm = 175.0,
            weightKg = 70.0,
            sex = BiologicalSex.MALE,
            activityLevel = CalorieActivityLevel.SEDENTARY
        )
        val activeMale = CalorieCalculator.calculateMetric(
            ageYears = 30,
            heightCm = 175.0,
            weightKg = 70.0,
            sex = BiologicalSex.MALE,
            activityLevel = CalorieActivityLevel.ACTIVE
        )
        val sedentaryFemale = CalorieCalculator.calculateMetric(
            ageYears = 30,
            heightCm = 175.0,
            weightKg = 70.0,
            sex = BiologicalSex.FEMALE,
            activityLevel = CalorieActivityLevel.SEDENTARY
        )

        assertNotNull(sedentaryMale)
        assertNotNull(activeMale)
        assertNotNull(sedentaryFemale)
        // Male BMR = 10*70 + 6.25*175 - 5*30 + 5 = 1648.75 -> 1649
        assertEquals(1649, sedentaryMale!!.bmrCalories)
        assertEquals(1979, sedentaryMale.maintenanceCalories)
        assertTrue(activeMale!!.maintenanceCalories > sedentaryMale.maintenanceCalories)
        assertTrue(sedentaryMale.bmrCalories > sedentaryFemale!!.bmrCalories)
    }

    @Test
    fun `calorie calculator supports imperial inputs and validates age`() {
        val valid = CalorieCalculator.calculateImperial(
            ageYears = 28,
            feet = 5.0,
            inches = 7.0,
            weightLbs = 150.0,
            sex = BiologicalSex.FEMALE,
            activityLevel = CalorieActivityLevel.MODERATE
        )
        assertNotNull(valid)
        assertTrue(valid!!.maintenanceCalories in 1600..2600)

        assertNull(
            CalorieCalculator.calculateMetric(
                ageYears = 5,
                heightCm = 120.0,
                weightKg = 25.0,
                sex = BiologicalSex.MALE,
                activityLevel = CalorieActivityLevel.LIGHT
            )
        )
    }
}
