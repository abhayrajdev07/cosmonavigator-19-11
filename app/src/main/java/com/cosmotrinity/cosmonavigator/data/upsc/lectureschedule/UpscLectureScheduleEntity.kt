package com.cosmotrinity.cosmonavigator.data.upsc.lectureschedule

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.Index
import com.cosmotrinity.cosmonavigator.data.upsc.subject.UpscSubjectEntity

@Entity(
    tableName = "upsc_lecture_schedules",
    foreignKeys = [
        ForeignKey(
            entity = UpscSubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("subjectId")]
)
data class UpscLectureScheduleEntity(
    @PrimaryKey
    val subjectId: Int,
    val targetLectureCount: Int,
    val generatedLectureCount: Int = 0,
    val startDate: String,
    // Minutes after midnight, e.g. 08:30 = 510.
    val lectureTimeMinutes: Int,
    // java.time.DayOfWeek values: Monday=1 ... Sunday=7.
    val allowedDaysCsv: String = "1,2,3,4,5,6",
    val skipSunday: Boolean = true,
    val isEnabled: Boolean = true,
    val isPaused: Boolean = false,
    val nextLectureDate: String? = null,
    val nextRunAtMillis: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun allowedDays(): Set<Int> =
        allowedDaysCsv.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
}
