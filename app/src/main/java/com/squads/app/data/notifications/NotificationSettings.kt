package com.squads.app.data.notifications

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** The notification switch, and for each chat the last message already shown or seen. */
@Singleton
class NotificationSettings
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val prefs = context.getSharedPreferences("squads_notifications", Context.MODE_PRIVATE)

        private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, false))
        val enabled: StateFlow<Boolean> = _enabled

        /** Turns notifications on from [now]: what arrived before is never notified. */
        fun enable(now: Long) {
            prefs.edit {
                putBoolean(KEY_ENABLED, true)
                putLong(KEY_STARTED_AT, now)
            }
            _enabled.value = true
        }

        fun disable() {
            prefs.edit { putBoolean(KEY_ENABLED, false) }
            _enabled.value = false
        }

        /** Gives a session that has no start yet the start [now], so its older unread messages stay silent. */
        fun startSession(now: Long) {
            if (prefs.getLong(KEY_STARTED_AT, 0L) == 0L) prefs.edit { putLong(KEY_STARTED_AT, now) }
        }

        /** Messages of [chatId] at or before this position are not notified. */
        fun since(chatId: String): Long = maxOf(prefs.getLong(KEY_STARTED_AT, 0L), prefs.getLong(SEEN_PREFIX + chatId, 0L))

        /** Records that the messages of [chatId] up to [position] were shown or seen. Never moves back. */
        fun markSeen(
            chatId: String,
            position: Long,
        ) {
            if (position > prefs.getLong(SEEN_PREFIX + chatId, 0L)) prefs.edit { putLong(SEEN_PREFIX + chatId, position) }
        }

        /** Forgets the account's chats. The switch stays: it is a choice for the phone, not for the account. */
        fun clearSession() {
            val keys = prefs.all.keys.filter { it != KEY_ENABLED }
            if (keys.isEmpty()) return
            prefs.edit { keys.forEach { remove(it) } }
        }

        private companion object {
            const val KEY_ENABLED = "enabled"
            const val KEY_STARTED_AT = "started_at"
            const val SEEN_PREFIX = "seen:"
        }
    }
