package com.cosmotrinity.cosmonavigator.data.testperformance

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "test_performance_records",
    indices = [Index(value = ["targetExamYear", "testDate"]), Index(value = ["subjectId"])]
)
data class TestPerformanceEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val targetExamYear: Int,
    val subjectId: Int? = null,
    val subjectName: String,
    val category: String = "Custom",
    val testTitle: String,
    val testCategory: String = "Mock Test",
    val testType: String = "Objective",
    val testDate: String,
    val testTime: String = "",
    val status: String = "Done",
    val marksObtained: Double? = null,
    val maximumMarks: Double? = null,
    val questionsAsked: Int? = null,
    val questionsAttempted: Int? = null,
    val rank: String = "",
    val highestMarks: Double? = null,
    val lowestMarks: Double? = null,
    val venue: String = "",
    val syllabus: String = "",
    val notes: String = "",
    val attachmentUris: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
