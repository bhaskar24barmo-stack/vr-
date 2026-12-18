package com.barmo.vr.core.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        FavoriteAppEntity::class,
        RecentAppEntity::class,
        WorkspaceEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class BarmoDatabase : RoomDatabase() {
    abstract fun favoriteAppDao(): FavoriteAppDao
    abstract fun recentAppDao(): RecentAppDao
    abstract fun workspaceDao(): WorkspaceDao

    companion object {
        @Volatile
        private var INSTANCE: BarmoDatabase? = null

        fun getInstance(context: Context): BarmoDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    BarmoDatabase::class.java,
                    "barmo_vr.db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
