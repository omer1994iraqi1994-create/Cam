package com.example.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R

object Routes {
    const val DASHBOARD = "dashboard"
    const val LIVE = "live"
    const val ARCHIVE = "archive"
    const val EVENTS = "events"
    const val SETTINGS = "settings"
    const val ADD_CAMERA = "add_camera"
    const val ADD_CAMERA_WITH_TAB = "add_camera?tab={tab}&editId={editId}"
    const val CAMERA_CONTROL = "camera_control/{cameraId}"
    const val REMOTE_ACCESS = "remote_access"
    const val SECURITY_USERS = "security_users"
    const val BARCODE_LINK = "barcode_link"

    fun addCamera(tab: Int = 2, editId: Long = -1L): String =
        "add_camera?tab=$tab&editId=$editId"

    fun cameraControl(cameraId: Long): String =
        "camera_control/$cameraId"
}

enum class MainTab(
    val route: String,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DASHBOARD(Routes.DASHBOARD, R.string.nav_dashboard, Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
    LIVE(Routes.LIVE, R.string.nav_live, Icons.Filled.Videocam, Icons.Outlined.Videocam, "nav_live"),
    ARCHIVE(Routes.ARCHIVE, R.string.nav_archive, Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary, "nav_archive"),
    EVENTS(Routes.EVENTS, R.string.nav_events, Icons.Filled.NotificationsActive, Icons.Outlined.Notifications, "nav_events"),
    SETTINGS(Routes.SETTINGS, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
}
