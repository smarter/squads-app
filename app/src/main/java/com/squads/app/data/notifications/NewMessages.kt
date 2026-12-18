package com.squads.app.data.notifications

import com.squads.app.data.ChatActivity
import com.squads.app.data.ChatMessage
import com.squads.app.data.messagePosition
import com.squads.app.data.toEpochMillis

// Shown per chat, and checked per background run: enough to be useful, and a bound on the requests.
internal const val MAX_NOTIFIED_MESSAGES = 6
internal const val MAX_CHATS_PER_CHECK = 10

internal fun ChatMessage.position(): Long = messagePosition(id, timestamp.toEpochMillis())

/** The messages of a chat to notify: from someone else, and after [since]. Oldest first, the newest [limit] only. */
internal fun messagesToNotify(
    messages: List<ChatMessage>,
    since: Long,
    limit: Int = MAX_NOTIFIED_MESSAGES,
): List<ChatMessage> =
    messages
        .filter { !it.isFromMe && it.position() > since }
        .sortedBy { it.position() }
        .takeLast(limit)

/** The chats whose messages are worth loading: unread, with a message after the last one already handled. */
internal fun chatsToCheck(
    chats: List<ChatActivity>,
    since: (chatId: String) -> Long,
    limit: Int = MAX_CHATS_PER_CHECK,
): List<ChatActivity> =
    chats
        .filter { it.isUnread && it.lastMessageAt > since(it.chatId) }
        .sortedByDescending { it.lastMessageAt }
        .take(limit)

/** True for a channel of a team. Channels are far busier than chats, and Teams itself only notifies their mentions. */
internal fun isChannelThread(threadId: String): Boolean = "@thread.tacv2" in threadId || "@thread.skype" in threadId

/** One line of text for a message, as the chat list shows it. */
internal fun notificationText(message: ChatMessage): String =
    when {
        message.content.isNotBlank() -> message.content.trim()
        message.imageUrls.isNotEmpty() -> "Sent a photo"
        else -> ""
    }
