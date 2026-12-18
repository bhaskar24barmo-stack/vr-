package com.barmo.vr.core.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteAppDao {
    @Query("SELECT * FROM favorite_apps ORDER BY label ASC")
    fun observeAll(): Flow<List<FavoriteAppEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: FavoriteAppEntity)

    @Query("DELETE FROM favorite_apps WHERE packageName = :packageName")
    suspend fun deleteByPackage(packageName: String)

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_apps WHERE packageName = :packageName)")
    suspend fun isFavorite(packageName: String): Boolean
}

@Dao
interface RecentAppDao {
    @Query("SELECT * FROM recent_apps ORDER BY lastLaunchedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 12): Flow<List<RecentAppEntity>>

    @Query("SELECT * FROM recent_apps WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): RecentAppEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RecentAppEntity)
}

@Dao
interface WorkspaceDao {
    @Query("SELECT * FROM workspaces ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<WorkspaceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WorkspaceEntity): Long

    @Delete
    suspend fun delete(entity: WorkspaceEntity)
}
