package com.cosmotrinity.cosmonavigator.worker

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.cosmotrinity.cosmonavigator.data.upsc.lectureschedule.UpscLectureScheduleEntity
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

object UpscLectureScheduler {
    private const val DATE_PATTERN = "dd-MM-yyyy"

    fun uniqueWorkName(subjectId: Int) = "upsc_lecture_schedule_$subjectId"

    fun firstEligibleDate(schedule: UpscLectureScheduleEntity): LocalDate {
        val start = LocalDate.parse(schedule.startDate, DateTimeFormatter.ofPattern(DATE_PATTERN))
        return nextEligibleDate(start, schedule.allowedDays(), schedule.skipSunday)
    }

    fun nextEligibleDate(
        from: LocalDate,
        allowedDays: Set<Int>,
        skipSunday: Boolean
    ): LocalDate {
        var date = from
        repeat(14) {
            val day = date.dayOfWeek.value
            if (day in allowedDays && !(skipSunday && day == 7)) return date
            date = date.plusDays(1)
        }
        error("No eligible scheduling day was selected.")
    }

    fun timestampFor(date: LocalDate, minutesAfterMidnight: Int): Long {
        val time = LocalTime.of(minutesAfterMidnight / 60, minutesAfterMidnight % 60)
        return date.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    fun enqueueInitial(context: Context, subjectId: Int, runAtMillis: Long) {
        enqueue(context, subjectId, runAtMillis, ExistingWorkPolicy.REPLACE)
    }

    fun enqueueFollowingRun(context: Context, subjectId: Int, runAtMillis: Long) {
        enqueue(context, subjectId, runAtMillis, ExistingWorkPolicy.APPEND_OR_REPLACE)
    }

    private fun enqueue(
        context: Context,
        subjectId: Int,
        runAtMillis: Long,
        policy: ExistingWorkPolicy
    ) {
        val delay = (runAtMillis - System.currentTimeMillis()).coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<UpscLectureGenerationWorker>()
            .setInputData(androidx.work.workDataOf("subjectId" to subjectId))
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .addTag(uniqueWorkName(subjectId))
            .build()

        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(uniqueWorkName(subjectId), policy, request)
    }

    fun cancel(context: Context, subjectId: Int) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(uniqueWorkName(subjectId))
    }
}
