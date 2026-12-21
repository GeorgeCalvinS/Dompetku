package com.example.dompetku.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "budget")
data class Budget(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    var id: Int = 0,

    @ColumnInfo(name = "username")
    var username: String = "",

    @ColumnInfo(name = "category_id")
    var categoryId: String,

    @ColumnInfo(name = "category_name")
    var categoryName: String,

    @ColumnInfo(name = "monthly_limit")
    var monthlyLimit: Double,

    @ColumnInfo(name = "used_amount")
    var usedAmount: Double = 0.0,

    @ColumnInfo(name = "month_year")
    var monthYear: String, // format: yyyy-MM (untuk reset bulanan)

    @ColumnInfo(name = "last_notified_level")
    var lastNotifiedLevel: Int = 0, // 0 = aman, 1 = hampir terlampaui (>=80%), 2 = terlampaui (>=100%)

    @ColumnInfo(name = "is_synced")
    var isSynced: Boolean = false,

    @ColumnInfo(name = "firebase_id")
    var firebaseId: String = "",

    @ColumnInfo(name = "updated_at")
    var updatedAt: Long = System.currentTimeMillis()
)
