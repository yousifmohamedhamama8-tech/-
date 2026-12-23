package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        DeviceEntity::class,
        NotificationEventEntity::class,
        TrafficSampleEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class NetControlDatabase : RoomDatabase() {
    abstract fun deviceDao(): DeviceDao
    abstract fun notificationEventDao(): NotificationEventDao
    abstract fun trafficSampleDao(): TrafficSampleDao

    companion object {
        @Volatile
        private var INSTANCE: NetControlDatabase? = null

        fun getInstance(context: Context): NetControlDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NetControlDatabase::class.java,
                    "net_control_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
