package com.vitube.app.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.ViTubeApp
import com.vitube.app.data.NewVideos
import com.vitube.app.ui.LocalSnackbar

/** Bell for a subscribed channel: get a notification when it uploads. */
@Composable
fun BellButton(channelId: String, channelName: String) {
    val app = ViTubeApp.instance
    val lib by app.library.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val sub = lib.subscriptions.firstOrNull { it.id == channelId } ?: return
    fun set(on: Boolean) {
        app.library.setBell(channelId, on)
        NewVideos.schedule(context)
        snackbar(if (on) "You'll be notified when $channelName uploads" else "Notifications off for $channelName")
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) set(true) else snackbar("Allow notifications for ViTube to use the bell")
    }
    IconButton(onClick = {
        if (sub.notify) set(false)
        else if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else set(true)
    }) {
        if (sub.notify) Icon(Icons.Default.NotificationsActive, "Notifications on", tint = MaterialTheme.colorScheme.primary)
        else Icon(Icons.Outlined.NotificationsNone, "Notify me about new videos")
    }
}
