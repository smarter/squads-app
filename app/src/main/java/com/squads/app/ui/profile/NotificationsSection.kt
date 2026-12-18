package com.squads.app.ui.profile

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.squads.app.viewmodel.NotificationsViewModel

@Composable
fun NotificationsSection(viewModel: NotificationsViewModel = hiltViewModel()) {
    val enabled by viewModel.enabled.collectAsState()
    val context = LocalContext.current
    var permissionRefused by remember { mutableStateOf(false) }
    // Android can block the notifications behind the switch. The user changes that outside the app,
    // so look again each time this page comes back.
    var blocked by remember { mutableStateOf(!viewModel.canPost()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        blocked = !viewModel.canPost()
        if (!viewModel.needsPermission()) permissionRefused = false
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            permissionRefused = !granted
            if (granted) {
                viewModel.enable()
                blocked = !viewModel.canPost()
            }
        }

    Column(modifier = Modifier.padding(horizontal = 24.dp)) {
        Text(
            "Notifications",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("New chat messages", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "At once while Squads is open. Otherwise Squads checks about every 15 minutes, " +
                        "and less often when the phone is idle.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(16.dp))
            Switch(
                checked = enabled,
                onCheckedChange = { checked ->
                    when {
                        !checked -> viewModel.disable()
                        viewModel.needsPermission() -> permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else -> {
                            viewModel.enable()
                            blocked = !viewModel.canPost()
                        }
                    }
                },
            )
        }
        // Android stops asking after two refusals, so a refusal also gets the way to the settings.
        if (if (enabled) blocked else permissionRefused) {
            Spacer(Modifier.height(4.dp))
            Text(
                "Notifications are off for Squads in the Android settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            TextButton(
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                },
                // Line the label up with the text above: the button pads it by 12dp.
                modifier = Modifier.offset(x = (-12).dp),
            ) {
                Text("Open Android settings")
            }
        }
    }
}
