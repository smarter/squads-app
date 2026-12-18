package com.squads.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.squads.app.data.calendar.CalendarSyncScheduler
import com.squads.app.data.notifications.ChatNotifications
import com.squads.app.ui.SquadsApp
import com.squads.app.ui.theme.SquadsTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var calendarSync: CalendarSyncScheduler

    @Inject lateinit var chatNotifications: ChatNotifications

    // The chat of the notification the user tapped, until the app has opened it.
    private val chatToOpen = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A restored activity gets its first intent again, and its pages are restored anyway.
        if (savedInstanceState == null) openChatFrom(intent)

        setContent {
            val chatId by chatToOpen.collectAsState()
            SquadsTheme {
                SquadsApp(chatToOpen = chatId, onChatOpened = { chatToOpen.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openChatFrom(intent)
    }

    override fun onStart() {
        super.onStart()
        calendarSync.onAppStart()
        chatNotifications.onAppVisible(true)
    }

    override fun onStop() {
        chatNotifications.onAppVisible(false)
        super.onStop()
    }

    private fun openChatFrom(intent: Intent) {
        // Opening the app from the recent apps list sends the intent of the notification again.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.getStringExtra(EXTRA_OPEN_CHAT_ID)?.takeIf { it.isNotEmpty() }?.let { chatToOpen.value = it }
    }

    companion object {
        const val EXTRA_OPEN_CHAT_ID = "com.squads.app.OPEN_CHAT_ID"
    }
}
