package com.cosmotrinity.cosmonavigator.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.cosmotrinity.cosmonavigator.data.CosmoDatabase
import com.cosmotrinity.cosmonavigator.data.upsc.lecture.UpscLectureEntity
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class UpscLectureGenerationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val subjectId = inputData.getInt("subjectId", -1)
        if (subjectId <= 0) return Result.failure()

        return try {
            val db = CosmoDatabase.getDatabase(applicationContext)
            val scheduleDao = db.upscLectureScheduleDao()
            val lectureDao = db.upscLectureDao()
            val schedule = scheduleDao.getBySubjectId(subjectId) ?: return Result.success()

            if (!schedule.isEnabled || schedule.isPaused) return Result.success()
            if (schedule.generatedLectureCount >= schedule.targetLectureCount) {
                scheduleDao.update(
                    schedule.copy(isEnabled = false, nextLectureDate = null, nextRunAtMillis = null,
                        updatedAt = System.currentTimeMillis())
                )
                return Result.success()
            }

            val scheduledAt = schedule.nextRunAtMillis ?: return Result.failure()
            val now = System.currentTimeMillis()
            if (now < scheduledAt) {
                UpscLectureScheduler.enqueueFollowingRun(applicationContext, subjectId, scheduledAt)
                return Result.success()
            }

            val dateText = schedule.nextLectureDate ?: return Result.failure()
            val nextNumber = lectureDao.getMaxLectureNumber(subjectId) + 1
            val insertedId = lectureDao.insertLecture(
                UpscLectureEntity(
                    subjectId = subjectId,
                    lectureNumber = nextNumber,
                    title = "Lecture $nextNumber",
                    scheduledDate = dateText,
                    isCompleted = false
                )
            )

            // A unique-index conflict should never overwrite an existing record.
            if (insertedId == -1L) return Result.retry()

            lectureDao.syncSubjectLectureStats(subjectId, System.currentTimeMillis())
            val generated = schedule.generatedLectureCount + 1

            val currentDate = LocalDate.parse(
                dateText,
                DateTimeFormatter.ofPattern("dd-MM-yyyy")
            )
            val nextDate = UpscLectureScheduler.nextEligibleDate(
                currentDate.plusDays(1),
                schedule.allowedDays(),
                schedule.skipSunday
            )
            val nextAt = UpscLectureScheduler.timestampFor(
                nextDate,
                schedule.lectureTimeMinutes
            )
            scheduleDao.recordGeneratedOccurrence(
                subjectId = subjectId,
                generatedCount = generated,
                nextDate = nextDate.format(DateTimeFormatter.ofPattern("dd-MM-yyyy")),
                nextRunAt = nextAt,
                updatedAt = System.currentTimeMillis()
            )
            scheduleDao.markCompletedIfTargetReached(subjectId, System.currentTimeMillis())

            // Re-read so a concurrent pause or stop is never overwritten.
            val latest = scheduleDao.getBySubjectId(subjectId) ?: return Result.success()
            if (latest.generatedLectureCount < latest.targetLectureCount &&
                latest.isEnabled && !latest.isPaused
            ) {
                UpscLectureScheduler.enqueueFollowingRun(applicationContext, subjectId, nextAt)
            }

            Result.success()
        } catch (error: Exception) {
            Result.retry()
        }
    }
}
