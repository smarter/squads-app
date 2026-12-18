package com.squads.app.data.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.squads.app.MainActivity
import com.squads.app.R
import com.squads.app.data.ChatMessage
import com.squads.app.data.toEpochMillis
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Shows one Android notification per chat, and removes it. Decides nothing about which messages deserve one. */
@Singleton
class MessageNotifier
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val manager = NotificationManagerCompat.from(context)

        fun createChannel() {
            manager.createNotificationChannel(
                NotificationChannelCompat
                    .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setName("Messages")
                    .setDescription("New chat messages")
                    .build(),
            )
        }

        /** True when Android asks the user before this app may notify, and the user has not said yes. */
        fun needsPermission(): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

        /** False when Android would drop a message notification: no permission, or turned off in the system settings. */
        fun canPost(): Boolean {
            if (needsPermission() || !manager.areNotificationsEnabled()) return false
            val channel = manager.getNotificationChannelCompat(CHANNEL_ID)
            return channel == null || channel.importance != NotificationManagerCompat.IMPORTANCE_NONE
        }

        /**
         * Adds [messages] to the notification of [chatId], or shows a new one. [title] is the chat's name;
         * without it, the senders' names stand for the chat.
         */
        @SuppressLint("MissingPermission")
        fun show(
            chatId: String,
            title: String?,
            isGroup: Boolean,
            messages: List<ChatMessage>,
        ) {
            // This is the permission check lint asks for. Lint does not look inside it, hence the annotation.
            if (messages.isEmpty() || needsPermission()) return
            val shown = manager.activeNotifications.firstOrNull { it.tag == chatId && it.id == MESSAGE_ID }
            // Messages the user has not opened yet stay in the notification, above the new ones.
            val style =
                shown?.let { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(it.notification) }
                    ?: NotificationCompat.MessagingStyle(Person.Builder().setName("You").build())
            style.setGroupConversation(isGroup)
            style.setConversationTitle(title?.takeIf { isGroup })
            for (message in messages) {
                val sender =
                    Person
                        .Builder()
                        .setName(message.senderName.ifBlank { title ?: "Unknown" })
                        .setKey(message.senderObjectId.ifEmpty { null })
                        .build()
                style.addMessage(notificationText(message), message.timestamp.toEpochMillis(), sender)
            }
            val last = messages.last()
            val notification =
                NotificationCompat
                    .Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(ContextCompat.getColor(context, R.color.ic_launcher_background))
                    .setStyle(style)
                    // For the places that do not draw the style, such as a watch.
                    .setContentTitle(title ?: last.senderName)
                    .setContentText(notificationText(last))
                    .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                    .setWhen(last.timestamp.toEpochMillis())
                    .setContentIntent(openChatIntent(chatId))
                    .setAutoCancel(true)
                    .build()
            manager.notify(chatId, MESSAGE_ID, notification)
        }

        fun cancel(chatId: String) = manager.cancel(chatId, MESSAGE_ID)

        fun cancelAll() = shownChats().forEach { manager.cancel(it.tag, MESSAGE_ID) }

        /**
         * Removes the notifications of the chats in [readChatIds]. One shown less than [minAgeMs] ago stays:
         * the chat list can lag behind a message that has just arrived, and still call its chat read.
         */
        fun cancelRead(
            readChatIds: Set<String>,
            minAgeMs: Long,
            now: Long = System.currentTimeMillis(),
        ) {
            shownChats()
                .filter { it.tag in readChatIds && now - it.postTime >= minAgeMs }
                .forEach { manager.cancel(it.tag, MESSAGE_ID) }
        }

        private fun shownChats() = manager.activeNotifications.filter { it.id == MESSAGE_ID && it.tag != null }

        private fun openChatIntent(chatId: String): PendingIntent {
            val intent =
                Intent(context, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_OPEN_CHAT_ID, chatId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            // Extras do not tell two pending intents apart, so each chat needs its own request code.
            return PendingIntent.getActivity(
                context,
                chatId.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private companion object {
            const val CHANNEL_ID = "messages"
            const val MESSAGE_ID = 1
        }
    }
