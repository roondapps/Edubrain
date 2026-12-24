package com.edubrain.mobile.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Tv
import androidx.compose.ui.graphics.vector.ImageVector

const val SETTINGS_ROUTE = "settings"

/** Menu utama EDU BRAIN. Settings dibuka dari bilah atas. */
enum class Destination(val route: String, val label: String, val icon: ImageVector) {
    Create("create", "Create", Icons.Filled.Create),
    Projects("projects", "Projects", Icons.Filled.Folder),
    Video("video", "Video", Icons.Filled.MovieCreation),
    Assets("assets", "Assets", Icons.Filled.Image),
    Channel("channel", "Channel", Icons.Filled.Tv),
    Business("business", "Business", Icons.Filled.Business),
}

fun titleForRoute(route: String?): String =
    if (route == SETTINGS_ROUTE) "Settings"
    else Destination.entries.firstOrNull { it.route == route }?.label ?: "EDU BRAIN"
