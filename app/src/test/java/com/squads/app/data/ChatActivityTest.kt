package com.squads.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ChatActivityTest {
    private fun usersMe(vararg chats: JSONObject): String = JSONObject().put("chats", JSONArray(chats.toList())).toString()

    private fun chat(
        id: String,
        isRead: Boolean,
        lastMessage: JSONObject? = null,
    ): JSONObject = JSONObject().put("id", id).put("isRead", isRead).put("lastMessage", lastMessage)

    @Test
    fun `messagePosition is the message id when it is a time`() {
        assertEquals(1_765_000_000_123L, messagePosition("1765000000123", sentAtMillis = 5L))
    }

    @Test
    fun `messagePosition falls back to the sent time`() {
        assertEquals(5L, messagePosition("", sentAtMillis = 5L))
        assertEquals(5L, messagePosition("local-42", sentAtMillis = 5L))
        // A small number is a counter, not a time.
        assertEquals(5L, messagePosition("42", sentAtMillis = 5L))
    }

    @Test
    fun `parseChatActivity reads the read state and the last message`() {
        val body =
            usersMe(
                chat("19:a@thread.v2", isRead = false, lastMessage = JSONObject().put("id", "1765000000123")),
                chat("19:b@unq.gbl.spaces", isRead = true, lastMessage = JSONObject().put("id", "1765000000456")),
            )
        assertEquals(
            listOf(
                ChatActivity("19:a@thread.v2", isUnread = true, lastMessageAt = 1_765_000_000_123L),
                ChatActivity("19:b@unq.gbl.spaces", isUnread = false, lastMessageAt = 1_765_000_000_456L),
            ),
            parseChatActivity(body),
        )
    }

    @Test
    fun `parseChatActivity uses the compose time of a last message without an id`() {
        val body =
            usersMe(chat("19:a@thread.v2", isRead = false, lastMessage = JSONObject().put("composeTime", "2026-12-18T10:00:00.000Z")))
        assertEquals(1_797_588_000_000L, parseChatActivity(body).single().lastMessageAt)
    }

    @Test
    fun `parseChatActivity gives a chat without a message the position zero`() {
        assertEquals(0L, parseChatActivity(usersMe(chat("19:a@thread.v2", isRead = true))).single().lastMessageAt)
    }

    @Test
    fun `parseChatActivity counts a chat without a read state as read`() {
        val body = usersMe(JSONObject().put("id", "19:a@thread.v2"))
        assertEquals(false, parseChatActivity(body).single().isUnread)
    }

    @Test
    fun `parseChatActivity leaves out deleted chats and chats without an id`() {
        val body =
            usersMe(
                chat("19:gone@thread.v2", isRead = false).put("isConversationDeleted", true),
                JSONObject().put("isRead", false),
            )
        assertEquals(emptyList<ChatActivity>(), parseChatActivity(body))
    }

    @Test
    fun `parseChatActivity returns nothing without a chat list`() {
        assertEquals(emptyList<ChatActivity>(), parseChatActivity("{}"))
    }
}
