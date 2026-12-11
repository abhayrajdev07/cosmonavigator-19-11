package com.cosmotrinity.cosmonavigator.data.sundaytimetable

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Independent recurring activities that apply only on Sundays. */
@Entity(
    tableName = "sunday_timetable_activities",
    indices = [Index(value = ["sortOrder"]), Index(value = ["isEnabled"])]
)
data class SundayTimetableEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val title: String,
    val startTimeMinutes: Int,
    /** May exceed 1439 when an activity ends after midnight. */
    val endTimeMinutes: Int,
    val activityType: String = "Self Study",
    val countsAsStudy: Boolean = true,
    val sortOrder: Int = 0,
    val notes: String = "",
    /** New classroom lecture activities are disabled by default. */
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
