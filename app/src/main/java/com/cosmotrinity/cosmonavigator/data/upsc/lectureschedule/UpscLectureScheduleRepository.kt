package com.cosmotrinity.cosmonavigator.data.upsc.lectureschedule

import android.content.Context
import com.cosmotrinity.cosmonavigator.worker.UpscLectureScheduler
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import com.cosmotrinity.cosmonavigator.data.upsc.lecture.UpscLectureDao
import com.cosmotrinity.cosmonavigator.data.upsc.lecture.UpscLectureEntity

class UpscLectureScheduleRepository(
    private val context: Context,
    private val scheduleDao: UpscLectureScheduleDao,
    private val lectureDao: UpscLectureDao
) {
    suspend fun get(subjectId: Int): UpscLectureScheduleEntity? =
        scheduleDao.getBySubjectId(subjectId)



    suspend fun generateRemainingNow(
        subjectId: Int
    ): Pair<UpscLectureScheduleEntity, Int> {

        val current = scheduleDao.getBySubjectId(subjectId)
            ?: error("Configure schedule first.")

        val remaining =
            current.targetLectureCount -
                    current.generatedLectureCount

        val formatter =
            DateTimeFormatter.ofPattern("dd-MM-yyyy")

        var date = LocalDate.parse(
            current.nextLectureDate ?: current.startDate,
            formatter
        )

        val allowed = current.allowedDays()

        val firstNumber =
            lectureDao.getMaxLectureNumber(subjectId) + 1

        val lectures = mutableListOf<UpscLectureEntity>()

        repeat(remaining) { index ->

            date = UpscLectureScheduler.nextEligibleDate(
                date,
                allowed,
                current.skipSunday
            )

            val number = firstNumber + index

            lectures.add(
                UpscLectureEntity(
                    subjectId = subjectId,
                    lectureNumber = number,
                    title = "Lecture $number",
                    scheduledDate = date.format(formatter),
                    isCompleted = false
                )
            )

            date = date.plusDays(1)
        }

        val results = lectureDao.insertLectures(lectures)

        val inserted = results.count { it != -1L }

        val updated = current.copy(
            generatedLectureCount =
                current.generatedLectureCount + inserted,
            isEnabled = false,
            nextLectureDate = date.format(formatter),
            updatedAt = System.currentTimeMillis()
        )

        scheduleDao.update(updated)

        lectureDao.syncSubjectLectureStats(
            subjectId,
            System.currentTimeMillis()
        )

        return updated to inserted
    }


    suspend fun configure(
        subjectId: Int,
        targetLectureCount: Int,
        startDate: String,
        timeMinutes: Int,
        allowedDays: Set<Int>,
        skipSunday: Boolean
    ): UpscLectureScheduleEntity {
        require(targetLectureCount in 1..500) { "Choose between 1 and 500 lectures." }
        require(timeMinutes in 0..1439) { "Invalid lecture time." }
        require(allowedDays.isNotEmpty()) { "Select at least one day." }

        val old = scheduleDao.getBySubjectId(subjectId)
        val generated = old?.generatedLectureCount ?: 0
        require(targetLectureCount >= generated) {
            "Target cannot be lower than the number already auto-generated."
        }

        val draft = UpscLectureScheduleEntity(
            subjectId = subjectId,
            targetLectureCount = targetLectureCount,
            generatedLectureCount = generated,
            startDate = startDate,
            lectureTimeMinutes = timeMinutes,
            allowedDaysCsv = allowedDays.sorted().joinToString(","),
            skipSunday = skipSunday,
            isEnabled = generated < targetLectureCount,
            isPaused = false,
            createdAt = old?.createdAt ?: System.currentTimeMillis()
        )

        val nextDate = if (old != null && generated > 0 && old.nextLectureDate != null) {
            val previousNext = LocalDate.parse(old.nextLectureDate, DateTimeFormatter.ofPattern("dd-MM-yyyy"))
            UpscLectureScheduler.nextEligibleDate(previousNext, allowedDays, skipSunday)
        } else {
            UpscLectureScheduler.firstEligibleDate(draft)
        }
        val nextAt = UpscLectureScheduler.timestampFor(nextDate, timeMinutes)
        val schedule = draft.copy(
            nextLectureDate = nextDate.format(DateTimeFormatter.ofPattern("dd-MM-yyyy")),
            nextRunAtMillis = nextAt,
            updatedAt = System.currentTimeMillis()
        )
        scheduleDao.upsert(schedule)

        if (schedule.isEnabled) {
            UpscLectureScheduler.enqueueInitial(context, subjectId, nextAt)
        } else {
            UpscLectureScheduler.cancel(context, subjectId)
        }
        return schedule
    }

    suspend fun pause(subjectId: Int): UpscLectureScheduleEntity? {
        val current = scheduleDao.getBySubjectId(subjectId) ?: return null
        val paused = current.copy(isPaused = true, updatedAt = System.currentTimeMillis())
        scheduleDao.update(paused)
        UpscLectureScheduler.cancel(context, subjectId)
        return paused
    }

    suspend fun resume(subjectId: Int): UpscLectureScheduleEntity? {
        val current = scheduleDao.getBySubjectId(subjectId) ?: return null
        if (current.generatedLectureCount >= current.targetLectureCount) return current
        val dateText = current.nextLectureDate ?: return current
        val date = LocalDate.parse(dateText, DateTimeFormatter.ofPattern("dd-MM-yyyy"))
        val nextAt = UpscLectureScheduler.timestampFor(date, current.lectureTimeMinutes)
        val resumed = current.copy(
            isEnabled = true,
            isPaused = false,
            nextRunAtMillis = nextAt,
            updatedAt = System.currentTimeMillis()
        )
        scheduleDao.update(resumed)
        UpscLectureScheduler.enqueueInitial(context, subjectId, nextAt)
        return resumed
    }

    suspend fun stop(subjectId: Int): UpscLectureScheduleEntity? {
        val current = scheduleDao.getBySubjectId(subjectId) ?: return null
        val stopped = current.copy(
            isEnabled = false,
            isPaused = false,
            nextRunAtMillis = null,
            updatedAt = System.currentTimeMillis()
        )
        scheduleDao.update(stopped)
        UpscLectureScheduler.cancel(context, subjectId)
        return stopped
    }

    /**
     * Clears this subject's automatic schedule configuration.
     * Existing lecture records are intentionally left untouched.
     */
    suspend fun reset(subjectId: Int) {
        // Cancel queued/running unique work before deleting the schedule record.
        UpscLectureScheduler.cancel(context, subjectId)
        scheduleDao.deleteBySubjectId(subjectId)
    }
}
