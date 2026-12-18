package com.barmo.vr.workspace

import com.barmo.vr.core.db.BarmoDatabase
import com.barmo.vr.core.db.WorkspaceEntity
import com.barmo.vr.windows.VirtualWindow
import com.barmo.vr.windows.WindowType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Serializes and restores virtual window layouts using Room Database.
 */
class WorkspaceManager(private val database: BarmoDatabase) {

    fun observeWorkspaces(): Flow<List<WorkspaceEntity>> = database.workspaceDao().observeAll()

    suspend fun saveWorkspace(name: String, windows: List<VirtualWindow>): Long =
        withContext(Dispatchers.IO) {
            val arr = JSONArray()
            windows.forEach { w ->
                arr.put(
                    JSONObject().apply {
                        put("id", w.id)
                        put("type", w.type.name)
                        put("title", w.title)
                        put("x", w.x.toDouble())
                        put("y", w.y.toDouble())
                        put("widthPx", w.widthPx)
                        put("heightPx", w.heightPx)
                        put("payloadUrl", w.payloadUrl ?: "")
                        put("zIndex", w.zIndex)
                        put("isMinimized", w.isMinimized)
                    }
                )
            }
            database.workspaceDao().upsert(
                WorkspaceEntity(
                    name = name.ifBlank { "Workspace" },
                    layoutJson = arr.toString(),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

    fun parseLayout(layoutJson: String): List<VirtualWindow> {
        val result = mutableListOf<VirtualWindow>()
        val arr = JSONArray(layoutJson)
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val type = try {
                WindowType.valueOf(obj.getString("type"))
            } catch (_: Exception) {
                WindowType.BROWSER
            }
            result.add(
                VirtualWindow(
                    id = obj.optString("id"),
                    type = type,
                    title = obj.optString("title", type.name),
                    x = obj.optDouble("x", 80.0).toFloat(),
                    y = obj.optDouble("y", 100.0).toFloat(),
                    widthPx = obj.optInt("widthPx", 580),
                    heightPx = obj.optInt("heightPx", 400),
                    payloadUrl = obj.optString("payloadUrl").ifBlank { null },
                    zIndex = obj.optInt("zIndex", i + 1),
                    isMinimized = obj.optBoolean("isMinimized", false)
                )
            )
        }
        return result
    }

    suspend fun deleteWorkspace(entity: WorkspaceEntity) = withContext(Dispatchers.IO) {
        database.workspaceDao().delete(entity)
    }
}
