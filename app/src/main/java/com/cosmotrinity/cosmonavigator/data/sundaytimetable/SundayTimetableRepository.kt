package com.cosmotrinity.cosmonavigator.data.sundaytimetable

import kotlinx.coroutines.flow.Flow

class SundayTimetableRepository(private val dao: SundayTimetableDao) {
    fun observeActivities(): Flow<List<SundayTimetableEntity>> = dao.observeActivities()

    suspend fun getAllActivities(): List<SundayTimetableEntity> = dao.getAllActivities()

    suspend fun saveActivity(activity: SundayTimetableEntity): Long {
        require(activity.title.isNotBlank()) { "Activity title cannot be empty." }
        require(activity.startTimeMinutes in 0..1439) { "Enter a valid start time." }
        require(activity.endTimeMinutes in 0..1439) { "Enter a valid end time." }

        val normalizedEnd = if (activity.endTimeMinutes <= activity.startTimeMinutes) {
            activity.endTimeMinutes + 1440
        } else activity.endTimeMinutes

        require(normalizedEnd - activity.startTimeMinutes in 1..1440) {
            "Activity duration must be between 1 minute and 24 hours."
        }

        val normalized = activity.copy(
            title = activity.title.trim(),
            endTimeMinutes = normalizedEnd,
            updatedAt = System.currentTimeMillis()
        )
        validateNoOverlap(normalized)

        return if (activity.id == 0) dao.insertActivity(normalized)
        else {
            dao.updateActivity(normalized)
            activity.id.toLong()
        }
    }

    suspend fun setActivityEnabled(activityId: Int, enabled: Boolean) {
        val activity = dao.getActivityById(activityId)
            ?: throw IllegalArgumentException("Sunday activity not found.")
        if (enabled) validateNoOverlap(activity.copy(isEnabled = true))
        dao.setActivityEnabled(activityId, enabled)
    }

    suspend fun deleteActivity(activityId: Int) = dao.deleteActivityById(activityId)

    suspend fun deleteAllActivities() = dao.deleteAllActivities()

    private suspend fun validateNoOverlap(activity: SundayTimetableEntity) {
        if (!activity.isEnabled) return
        val existing = dao.getAllActivities().filter { it.isEnabled && it.id != activity.id }
        for (other in existing) {
            val overlaps = listOf(-1440, 0, 1440).any { shift ->
                activity.startTimeMinutes < other.endTimeMinutes + shift &&
                    activity.endTimeMinutes > other.startTimeMinutes + shift
            }
            require(!overlaps) { "This activity overlaps with ${other.title}." }
        }
    }
}
