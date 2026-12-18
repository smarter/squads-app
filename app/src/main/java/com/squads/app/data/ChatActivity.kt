package com.squads.app.data

import org.json.JSONArray
import org.json.JSONObject

/** A chat as the chat list describes it: whether it has unread messages, and where its last message sits. */
data class ChatActivity(
    val chatId: String,
    val isUnread: Boolean,
    val lastMessageAt: Long,
)

// 2001-09-09, as epoch milliseconds: a smaller number is not a time.
private const val FIRST_PLAUSIBLE_MILLIS = 1_000_000_000_000L

/**
 * Where a message sits in its chat, as epoch milliseconds. Teams numbers each message with its arrival time,
 * which orders messages better than the time the sender's device wrote. [sentAtMillis] is used when [id] is not such a number.
 */
internal fun messagePosition(
    id: String,
    sentAtMillis: Long,
): Long = id.toLongOrNull()?.takeIf { it >= FIRST_PLAUSIBLE_MILLIS } ?: sentAtMillis

/** Reads the chats of a `users/me` response. Only what the background check needs, so no name is looked up. */
internal fun parseChatActivity(usersMe: String): List<ChatActivity> =
    (JSONObject(usersMe).optJSONArray("chats") ?: JSONArray())
        .objects()
        .filter { !it.optBoolean("isConversationDeleted", false) }
        .map { chat ->
            val last = chat.optJSONObject("lastMessage")
            ChatActivity(
                chatId = chat.str("id"),
                isUnread = !chat.optBoolean("isRead", true),
                lastMessageAt = if (last == null) 0L else messagePosition(last.str("id"), last.sentAtMillis()),
            )
        }.filter { it.chatId.isNotEmpty() }

private fun JSONObject.sentAtMillis(): Long =
    parseTimestamp(
        str("composeTime")
            .ifEmpty { str("composetime") }
            .ifEmpty { str("originalArrivalTime") }
            .ifEmpty { str("originalarrivaltime") },
    ).toEpochMillis()
