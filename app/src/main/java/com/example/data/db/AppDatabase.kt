package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.dao.TrafficDao
import com.example.data.model.TrafficRecord
import com.example.data.model.TrafficSession

@Database(
    entities = [TrafficSession::class, TrafficRecord::class],
    version = 2,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun trafficDao(): TrafficDao

    companion object {
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "UPDATE traffic_records SET vehicleCode = 'COMBI', vehicleDisplayName = 'Combi' " +
                        "WHERE vehicleCode = 'CUSTER'"
                )
                db.execSQL(
                    "UPDATE traffic_records SET vehicleCode = 'MICROBUS', vehicleDisplayName = 'Microbús' " +
                        "WHERE vehicleCode = 'BUS'"
                )
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "traffic_control.db"
                ).addMigrations(MIGRATION_1_2).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
