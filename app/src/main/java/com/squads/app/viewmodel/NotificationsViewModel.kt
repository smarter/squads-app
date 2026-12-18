package com.squads.app.viewmodel

import androidx.lifecycle.ViewModel
import com.squads.app.data.notifications.ChatNotifications
import com.squads.app.data.notifications.NotificationSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class NotificationsViewModel
    @Inject
    constructor(
        settings: NotificationSettings,
        private val notifications: ChatNotifications,
    ) : ViewModel() {
        val enabled: StateFlow<Boolean> = settings.enabled

        /** True when Android must ask the user before the app may notify. */
        fun needsPermission(): Boolean = notifications.needsPermission()

        /** False when Android would not show a message notification. */
        fun canPost(): Boolean = notifications.canPost()

        fun enable() = notifications.enable()

        fun disable() = notifications.disable()
    }
