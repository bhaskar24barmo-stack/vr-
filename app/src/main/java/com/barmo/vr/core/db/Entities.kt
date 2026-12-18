package com.barmo.vr.core.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "favorite_apps")
data class FavoriteAppEntity(
    @PrimaryKey val packageName: String,
    val label: String,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "recent_apps")
data class RecentAppEntity(
    @PrimaryKey val packageName: String,
    val label: String,
    val lastLaunchedAt: Long = System.currentTimeMillis(),
    val launchCount: Int = 1
)

@Entity(tableName = "workspaces")
data class WorkspaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val layoutJson: String,
    val updatedAt: Long = System.currentTimeMillis()
)
