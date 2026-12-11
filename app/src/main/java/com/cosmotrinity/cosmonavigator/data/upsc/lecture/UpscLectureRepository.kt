package com.cosmotrinity.cosmonavigator.data.upsc.lecture

import kotlinx.coroutines.flow.Flow

class UpscLectureRepository(
    private val lectureDao: UpscLectureDao
) {
    fun getLecturesBySubject(subjectId: Int): Flow<List<UpscLectureEntity>> =
        lectureDao.getLecturesBySubject(subjectId)

    fun getLectureById(lectureId: Int): Flow<UpscLectureEntity?> =
        lectureDao.getLectureById(lectureId)

    suspend fun generateLectures(subjectId: Int, totalLectures: Int) {
        require(totalLectures >= 0) { "Total lectures cannot be negative." }
        val existingCount = lectureDao.getTotalLectureCount(subjectId)
        if (totalLectures <= existingCount) return

        val newLectures = (existingCount + 1..totalLectures).map { number ->
            UpscLectureEntity(
                subjectId = subjectId,
                lectureNumber = number,
                title = "Lecture $number",
                isCompleted = false
            )
        }
        lectureDao.insertLectures(newLectures)
        lectureDao.syncSubjectLectureStats(subjectId, System.currentTimeMillis())
    }

    /** Adds a single manual lecture after the current highest number. */
    suspend fun addManualLecture(
        subjectId: Int,
        title: String,
        scheduledDate: String = "",
        durationMinutes: Int = 0,
        notes: String = ""
    ): Long {
        require(title.isNotBlank()) { "Lecture title cannot be blank." }
        require(durationMinutes >= 0) { "Duration cannot be negative." }

        val nextNumber = lectureDao.getMaxLectureNumber(subjectId) + 1
        val id = lectureDao.insertLecture(
            UpscLectureEntity(
                subjectId = subjectId,
                lectureNumber = nextNumber,
                title = title.trim(),
                scheduledDate = scheduledDate,
                isCompleted = false,
                durationMinutes = durationMinutes,
                notes = notes.trim()
            )
        )
        lectureDao.syncSubjectLectureStats(subjectId, System.currentTimeMillis())
        return id
    }

    suspend fun updateLecture(lecture: UpscLectureEntity) {
        lectureDao.updateLecture(lecture.copy(updatedAt = System.currentTimeMillis()))
        lectureDao.syncSubjectLectureStats(lecture.subjectId, System.currentTimeMillis())
    }

    suspend fun markLectureCompleted(lecture: UpscLectureEntity, completed: Boolean) {
        updateLecture(
            lecture.copy(
                isCompleted = completed,
                completedAt = if (completed) System.currentTimeMillis() else null
            )
        )
    }

    suspend fun deleteLecture(lectureId: Int, subjectId: Int) {
        lectureDao.deleteAndRenumber(subjectId, lectureId)
        lectureDao.syncSubjectLectureStats(subjectId, System.currentTimeMillis())
    }

    // Backward-compatible overload for existing callers.
    suspend fun deleteLecture(lectureId: Int) {
        val lecture = lectureDao.getLectureSnapshotById(lectureId) ?: return
        deleteLecture(lectureId, lecture.subjectId)
    }

    suspend fun deleteAllLectures(subjectId: Int) {
        lectureDao.deleteLecturesBySubject(subjectId)
        lectureDao.syncSubjectLectureStats(subjectId, System.currentTimeMillis())
    }

    suspend fun getTotalLectureCount(subjectId: Int): Int =
        lectureDao.getTotalLectureCount(subjectId)

    suspend fun getCompletedLectureCount(subjectId: Int): Int =
        lectureDao.getCompletedLectureCount(subjectId)

    suspend fun getPendingLectureCount(subjectId: Int): Int =
        lectureDao.getPendingLectureCount(subjectId)
}
