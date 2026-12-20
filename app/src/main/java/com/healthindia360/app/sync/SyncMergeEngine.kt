package com.healthindia360.app.sync

/**
 * Pure, idempotent, non-destructive Last-Write-Wins (LWW) merge engine with deletion tombstones,
 * exercise routines, and daily goals synchronization.
 */
object SyncMergeEngine {

    data class MergeResult<T : SyncedRecord>(
        val merged: List<T>,
        val appliedRemoteCount: Int
    )

    fun <T : SyncedRecord> mergeByIdAndTimestamp(
        local: List<T>,
        remote: List<T>
    ): MergeResult<T> {
        if (remote.isEmpty()) return MergeResult(local, 0)

        val map = LinkedHashMap<String, T>(local.size + remote.size)
        for (item in local) {
            if (item.id.isNotBlank()) {
                val existing = map[item.id]
                if (existing == null || item.updatedAt > existing.updatedAt) {
                    map[item.id] = item
                }
            }
        }

        var applied = 0
        for (incoming in remote) {
            if (incoming.id.isBlank()) continue
            val current = map[incoming.id]
            if (current == null || incoming.updatedAt > current.updatedAt) {
                map[incoming.id] = incoming
                applied++
            }
        }

        return MergeResult(merged = map.values.toList(), appliedRemoteCount = applied)
    }

    private fun <T : SyncedRecord> applyTombstones(
        namespace: String,
        items: List<T>,
        tombstones: Map<String, Long>
    ): List<T> {
        if (tombstones.isEmpty()) return items
        return items.filter { item ->
            val deletedAt = tombstones[SyncAccountStore.tombstoneKey(namespace, item.id)] ?: 0L
            deletedAt < item.updatedAt
        }
    }

    fun mergeEnvelopes(
        local: SyncPayloadEnvelope,
        remote: SyncPayloadEnvelope
    ): Pair<SyncPayloadEnvelope, Int> {
        val mergedTombstones = LinkedHashMap<String, Long>(local.deletedRecords.size + remote.deletedRecords.size)
        for ((k, v) in local.deletedRecords) {
            if (v > 0L) mergedTombstones[k] = v
        }
        var tombstoneChanges = 0
        for ((k, v) in remote.deletedRecords) {
            val cur = mergedTombstones[k] ?: 0L
            if (v > cur) {
                mergedTombstones[k] = v
                tombstoneChanges++
            }
        }

        val water = mergeByIdAndTimestamp(local.waterEntries, remote.waterEntries)
        val steps = mergeByIdAndTimestamp(local.stepEntries, remote.stepEntries)
        val exercise = mergeByIdAndTimestamp(local.exerciseEntries, remote.exerciseEntries)
        val routines = mergeByIdAndTimestamp(local.exerciseRoutines, remote.exerciseRoutines)
        val sleep = mergeByIdAndTimestamp(local.sleepEntries, remote.sleepEntries)
        val bills = mergeByIdAndTimestamp(local.medicineBills, remote.medicineBills)
        val reminders = mergeByIdAndTimestamp(local.medicineReminders, remote.medicineReminders)

        val finalWater = applyTombstones("water", water.merged, mergedTombstones)
        val finalSteps = applyTombstones("steps", steps.merged, mergedTombstones)
        val finalExercise = applyTombstones("exercise", exercise.merged, mergedTombstones)
        val finalRoutines = applyTombstones("routine", routines.merged, mergedTombstones)
        val finalSleep = applyTombstones("sleep", sleep.merged, mergedTombstones)
        val finalBills = applyTombstones("bill", bills.merged, mergedTombstones)
        val finalReminders = applyTombstones("reminder", reminders.merged, mergedTombstones)

        val localDeletedByRemote =
            (water.merged.size - finalWater.size) +
                (steps.merged.size - finalSteps.size) +
                (exercise.merged.size - finalExercise.size) +
                (routines.merged.size - finalRoutines.size) +
                (sleep.merged.size - finalSleep.size) +
                (bills.merged.size - finalBills.size) +
                (reminders.merged.size - finalReminders.size)

        val localIsPristineEmpty = local.goalsUpdatedAt == 0L && local.totalRecordCount == 0
        val remoteGoalsWin = remote.goalsUpdatedAt > local.goalsUpdatedAt ||
            (localIsPristineEmpty && (remote.totalRecordCount > 0 || remote.goalsUpdatedAt > 0L))
        val goalsChanged = if (remoteGoalsWin) 1 else 0

        val merged = SyncPayloadEnvelope(
            schemaVersion = SyncPayloadEnvelope.CURRENT_SCHEMA_VERSION,
            userId = local.userId,
            generatedAt = maxOf(local.generatedAt, remote.generatedAt),
            waterEntries = finalWater,
            stepEntries = finalSteps,
            exerciseEntries = finalExercise,
            exerciseRoutines = finalRoutines,
            sleepEntries = finalSleep,
            medicineBills = finalBills,
            medicineReminders = finalReminders,
            waterGoalMl = if (remoteGoalsWin) remote.waterGoalMl ?: local.waterGoalMl else local.waterGoalMl ?: remote.waterGoalMl,
            stepsGoal = if (remoteGoalsWin) remote.stepsGoal ?: local.stepsGoal else local.stepsGoal ?: remote.stepsGoal,
            stridePreset = if (remoteGoalsWin) remote.stridePreset ?: local.stridePreset else local.stridePreset ?: remote.stridePreset,
            strideMeters = if (remoteGoalsWin) remote.strideMeters ?: local.strideMeters else local.strideMeters ?: remote.strideMeters,
            sleepGoalHours = if (remoteGoalsWin) remote.sleepGoalHours ?: local.sleepGoalHours else local.sleepGoalHours ?: remote.sleepGoalHours,
            sleepRemindersEnabled = if (remoteGoalsWin) remote.sleepRemindersEnabled ?: local.sleepRemindersEnabled else local.sleepRemindersEnabled ?: remote.sleepRemindersEnabled,
            goalsUpdatedAt = maxOf(local.goalsUpdatedAt, remote.goalsUpdatedAt),
            deletedRecords = mergedTombstones
        )

        val totalApplied = water.appliedRemoteCount +
            steps.appliedRemoteCount +
            exercise.appliedRemoteCount +
            routines.appliedRemoteCount +
            sleep.appliedRemoteCount +
            bills.appliedRemoteCount +
            reminders.appliedRemoteCount +
            localDeletedByRemote +
            tombstoneChanges +
            goalsChanged

        return merged to totalApplied
    }
}
