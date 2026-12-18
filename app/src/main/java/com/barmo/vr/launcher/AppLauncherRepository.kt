package com.barmo.vr.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.barmo.vr.core.db.BarmoDatabase
import com.barmo.vr.core.db.FavoriteAppEntity
import com.barmo.vr.core.db.RecentAppEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Discovers launchable Android apps via PackageManager respecting Android 11+ <queries> visibility.
 * Third-party apps are always launched externally via Intent; never falsely claimed as embedded.
 */
class AppLauncherRepository(
    private val context: Context,
    private val database: BarmoDatabase
) {
    private val pm: PackageManager = context.packageManager

    fun observeFavorites(): Flow<List<FavoriteAppEntity>> = database.favoriteAppDao().observeAll()

    fun observeRecents(): Flow<List<RecentAppEntity>> = database.recentAppDao().observeRecent()

    suspend fun loadLaunchableApps(filterQuery: String = ""): List<AppInfo> =
        withContext(Dispatchers.IO) {
            val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    mainIntent,
                    PackageManager.ResolveInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }

            val q = filterQuery.trim().lowercase()
            resolveInfos
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName) return@mapNotNull null
                    val label = info.loadLabel(pm).toString()
                    if (q.isNotEmpty() && !label.lowercase().contains(q) && !pkg.lowercase().contains(q)) {
                        return@mapNotNull null
                    }
                    AppInfo(
                        packageName = pkg,
                        label = label,
                        icon = try {
                            info.loadIcon(pm)
                        } catch (_: Exception) {
                            null
                        },
                        isFavorite = database.favoriteAppDao().isFavorite(pkg)
                    )
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        }

    suspend fun toggleFavorite(app: AppInfo): Boolean = withContext(Dispatchers.IO) {
        val exists = database.favoriteAppDao().isFavorite(app.packageName)
        if (exists) {
            database.favoriteAppDao().deleteByPackage(app.packageName)
            false
        } else {
            database.favoriteAppDao().insert(FavoriteAppEntity(app.packageName, app.label))
            true
        }
    }

    suspend fun launchExternalApp(packageName: String, label: String): Boolean {
        val launchIntent = pm.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(launchIntent)
        } catch (_: Exception) {
            return false
        }
        withContext(Dispatchers.IO) {
            val prev = database.recentAppDao().getByPackage(packageName)
            database.recentAppDao().upsert(
                RecentAppEntity(
                    packageName = packageName,
                    label = label,
                    lastLaunchedAt = System.currentTimeMillis(),
                    launchCount = (prev?.launchCount ?: 0) + 1
                )
            )
        }
        return true
    }

    companion object {
        val QUICK_PACKAGES = listOf(
            "com.whatsapp" to "WhatsApp",
            "com.google.android.youtube" to "YouTube",
            "com.instagram.android" to "Instagram",
            "com.android.chrome" to "Chrome"
        )
    }
}
