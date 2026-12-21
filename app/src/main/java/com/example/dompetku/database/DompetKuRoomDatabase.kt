package com.example.dompetku.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [Budget::class], version = 1, exportSchema = false)
abstract class DompetKuRoomDatabase : RoomDatabase() {

    abstract fun budgetDao(): BudgetDAO

    companion object {
        @Volatile
        private var INSTANCE: DompetKuRoomDatabase? = null

        @JvmStatic
        fun getDatabase(context: Context): DompetKuRoomDatabase {
            if (INSTANCE == null) {
                synchronized(DompetKuRoomDatabase::class.java) {
                    if (INSTANCE == null) {
                        INSTANCE = Room.databaseBuilder(
                            context.applicationContext,
                            DompetKuRoomDatabase::class.java,
                            "dompetku_db"
                        ).fallbackToDestructiveMigration(true)
                            .build()
                    }
                }
            }
            return INSTANCE as DompetKuRoomDatabase
        }
    }
}
