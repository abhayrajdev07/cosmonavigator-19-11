package com.cosmotrinity.cosmonavigator.data.testperformance

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TestPerformanceDao {
    @Query("SELECT * FROM test_performance_records WHERE targetExamYear = :year ORDER BY testDate DESC, createdAt DESC")
    fun observeAll(year: Int): Flow<List<TestPerformanceEntity>>

    @Query("SELECT * FROM test_performance_records WHERE targetExamYear = :year AND subjectId = :subjectId ORDER BY testDate DESC, createdAt DESC")
    fun observeSubject(year: Int, subjectId: Int): Flow<List<TestPerformanceEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(record: TestPerformanceEntity): Long

    @Update
    suspend fun update(record: TestPerformanceEntity)

    @Delete
    suspend fun delete(record: TestPerformanceEntity)

    @Query("SELECT * FROM test_performance_records")
    suspend fun getAllForBackup(): List<TestPerformanceEntity>

    @Query("DELETE FROM test_performance_records")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(records: List<TestPerformanceEntity>)
}
