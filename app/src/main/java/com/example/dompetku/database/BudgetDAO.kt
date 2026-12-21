package com.example.dompetku.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface BudgetDAO {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(budget: Budget): Long

    @Update
    suspend fun update(budget: Budget)

    @Delete
    suspend fun delete(budget: Budget)

    @Query("SELECT * FROM budget WHERE username = :username ORDER BY category_name ASC")
    suspend fun selectAllByUser(username: String): MutableList<Budget>

    @Query("SELECT * FROM budget WHERE username = :username AND category_id = :categoryId LIMIT 1")
    suspend fun getBudgetByCategory(username: String, categoryId: String): Budget?

    // Hanya menandai "synced" bila baris TIDAK berubah sejak dikirim (updated_at sama).
    // Kalau user mengedit / pemakaian berubah saat proses sync berjalan, baris tetap "belum sync".
    @Query("UPDATE budget SET is_synced = 1, firebase_id = :firebaseId WHERE id = :id AND updated_at = :updatedAt")
    suspend fun markAsSynced(id: Int, firebaseId: String, updatedAt: Long): Int

    @Query("UPDATE budget SET last_notified_level = :level WHERE id = :id")
    suspend fun updateNotificationLevel(id: Int, level: Int)

    // Reset bulanan: semua budget yang month_year-nya BUKAN bulan berjalan di-nol-kan.
    @Query("UPDATE budget SET used_amount = 0.0, last_notified_level = 0, month_year = :newMonthYear, is_synced = 0, updated_at = :updatedAt WHERE username = :username AND month_year != :newMonthYear")
    suspend fun resetOutdatedBudgets(username: String, newMonthYear: String, updatedAt: Long): Int
}
