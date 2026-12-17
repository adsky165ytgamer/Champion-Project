package com.healthindia360.app.sync

/**
 * Pure, idempotent, non-destructive Last-Write-Wins (LWW) merge engine.
 * Every record carries a unique [SyncedRecord.id] and [SyncedRecord.updatedAt] epoch timestamp.
 * Local records are never blindly wiped; only strictly newer remote records win.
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

    fun mergeEnvelopes(
        local: SyncPayloadEnvelope,
        remote: SyncPayloadEnvelope
    ): Pair<SyncPayloadEnvelope, Int> {
        val water = mergeByIdAndTimestamp(local.waterEntries, remote.waterEntries)
        val steps = mergeByIdAndTimestamp(local.stepEntries, remote.stepEntries)
        val exercise = mergeByIdAndTimestamp(local.exerciseEntries, remote.exerciseEntries)
        val sleep = mergeByIdAndTimestamp(local.sleepEntries, remote.sleepEntries)
        val bills = mergeByIdAndTimestamp(local.medicineBills, remote.medicineBills)
        val reminders = mergeByIdAndTimestamp(local.medicineReminders, remote.medicineReminders)

        val merged = SyncPayloadEnvelope(
            schemaVersion = SyncPayloadEnvelope.CURRENT_SCHEMA_VERSION,
            userId = local.userId,
            generatedAt = maxOf(local.generatedAt, remote.generatedAt),
            waterEntries = water.merged,
            stepEntries = steps.merged,
            exerciseEntries = exercise.merged,
            sleepEntries = sleep.merged,
            medicineBills = bills.merged,
            medicineReminders = reminders.merged
        )

        val totalApplied = water.appliedRemoteCount +
            steps.appliedRemoteCount +
            exercise.appliedRemoteCount +
            sleep.appliedRemoteCount +
            bills.appliedRemoteCount +
            reminders.appliedRemoteCount

        return merged to totalApplied
    }
}
