package com.barmo.vr.launcher

import android.graphics.drawable.Drawable

data class AppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isFavorite: Boolean = false,
    val lastLaunchedAt: Long = 0L
)
