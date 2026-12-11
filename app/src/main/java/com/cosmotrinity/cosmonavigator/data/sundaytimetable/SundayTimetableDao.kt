package com.cosmotrinity.cosmonavigator.data.sundaytimetable

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SundayTimetableDao {
    @Query("SELECT * FROM sunday_timetable_activities ORDER BY startTimeMinutes ASC, sortOrder ASC")
    fun observeActivities(): Flow<List<SundayTimetableEntity>>

    @Query("SELECT * FROM sunday_timetable_activities ORDER BY startTimeMinutes ASC, sortOrder ASC")
    suspend fun getAllActivities(): List<SundayTimetableEntity>

    @Query("SELECT * FROM sunday_timetable_activities WHERE id = :activityId LIMIT 1")
    suspend fun getActivityById(activityId: Int): SundayTimetableEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActivity(activity: SundayTimetableEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActivities(activities: List<SundayTimetableEntity>)

    @Update
    suspend fun updateActivity(activity: SundayTimetableEntity)

    @Delete
    suspend fun deleteActivity(activity: SundayTimetableEntity)

    @Query("DELETE FROM sunday_timetable_activities WHERE id = :activityId")
    suspend fun deleteActivityById(activityId: Int)

    @Query("DELETE FROM sunday_timetable_activities")
    suspend fun deleteAllActivities()

    @Query("UPDATE sunday_timetable_activities SET isEnabled = :enabled, updatedAt = :updatedAt WHERE id = :activityId")
    suspend fun setActivityEnabled(activityId: Int, enabled: Boolean, updatedAt: Long = System.currentTimeMillis())
}
