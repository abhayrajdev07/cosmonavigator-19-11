package com.cosmotrinity.cosmonavigator.data.testperformance

import kotlinx.coroutines.flow.Flow

class TestPerformanceRepository(private val dao: TestPerformanceDao) {
    fun observeAll(year: Int): Flow<List<TestPerformanceEntity>> = dao.observeAll(year)
    fun observeSubject(year: Int, subjectId: Int): Flow<List<TestPerformanceEntity>> = dao.observeSubject(year, subjectId)
    suspend fun insert(record: TestPerformanceEntity) = dao.insert(record)
    suspend fun update(record: TestPerformanceEntity) = dao.update(record.copy(updatedAt = System.currentTimeMillis()))
    suspend fun delete(record: TestPerformanceEntity) = dao.delete(record)
}
