package com.squads.app.data.notifications

import com.squads.app.data.ChatActivity
import com.squads.app.data.ChatMessage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class NewMessagesTest {
    private val base = 1_765_000_000_000L

    // The id is the arrival time, as Teams sends it.
    private fun message(
        offset: Long,
        isFromMe: Boolean = false,
        content: String = "Message $offset",
        imageUrls: List<String> = emptyList(),
    ) = ChatMessage(
        id = (base + offset).toString(),
        content = content,
        senderName = "Alice",
        senderId = "8:orgid:alice",
        timestamp = LocalDateTime.of(2026, 12, 18, 10, 0),
        isFromMe = isFromMe,
        imageUrls = imageUrls,
    )

    @Test
    fun `messagesToNotify keeps the messages after the last one handled`() {
        val messages = listOf(message(1), message(2), message(3))
        assertEquals(listOf(messages[2]), messagesToNotify(messages, since = base + 2))
    }

    @Test
    fun `messagesToNotify leaves out my own messages`() {
        val messages = listOf(message(1), message(2, isFromMe = true), message(3))
        assertEquals(listOf(messages[0], messages[2]), messagesToNotify(messages, since = base))
    }

    @Test
    fun `messagesToNotify returns the newest messages, oldest first`() {
        val messages = listOf(message(4), message(1), message(3), message(2))
        assertEquals(listOf(message(3), message(4)), messagesToNotify(messages, since = base, limit = 2))
    }

    @Test
    fun `messagesToNotify orders a message without a time id by its sent time`() {
        val local = message(0).copy(id = "local-1")
        assertEquals(emptyList<ChatMessage>(), messagesToNotify(listOf(local), since = local.position()))
        assertEquals(listOf(local), messagesToNotify(listOf(local), since = local.position() - 1))
    }

    @Test
    fun `chatsToCheck keeps unread chats with a message not handled yet`() {
        val chats =
            listOf(
                ChatActivity("new", isUnread = true, lastMessageAt = base + 10),
                ChatActivity("handled", isUnread = true, lastMessageAt = base + 5),
                ChatActivity("read", isUnread = false, lastMessageAt = base + 10),
            )
        assertEquals(listOf(chats[0]), chatsToCheck(chats, since = { base + 5 }))
    }

    @Test
    fun `chatsToCheck compares each chat with its own last handled message`() {
        val chats =
            listOf(
                ChatActivity("a", isUnread = true, lastMessageAt = base + 10),
                ChatActivity("b", isUnread = true, lastMessageAt = base + 10),
            )
        val since = mapOf("a" to base + 10, "b" to base + 9)
        assertEquals(listOf(chats[1]), chatsToCheck(chats, since = { since.getValue(it) }))
    }

    @Test
    fun `chatsToCheck takes the most recent chats first, up to the limit`() {
        val chats = (1L..5L).map { ChatActivity("chat$it", isUnread = true, lastMessageAt = base + it) }
        assertEquals(listOf("chat5", "chat4"), chatsToCheck(chats, since = { base }, limit = 2).map { it.chatId })
    }

    @Test
    fun `isChannelThread tells channels from chats`() {
        assertTrue(isChannelThread("19:0123abcd@thread.tacv2"))
        assertTrue(isChannelThread("19:0123abcd@thread.skype"))
        // A reply in a channel names its thread after the channel.
        assertTrue(isChannelThread("19:0123abcd@thread.tacv2;messageid=1765000000000"))
        assertFalse(isChannelThread("19:0123abcd@thread.v2"))
        assertFalse(isChannelThread("19:meeting_abcd@thread.v2"))
        assertFalse(isChannelThread("19:aaaa_bbbb@unq.gbl.spaces"))
        assertFalse(isChannelThread("48:notes"))
    }

    @Test
    fun `notificationText is the text of the message`() {
        assertEquals("Hello", notificationText(message(1, content = "  Hello\n")))
    }

    @Test
    fun `notificationText names a photo sent without text`() {
        assertEquals("Sent a photo", notificationText(message(1, content = "", imageUrls = listOf("https://example.com/a.png"))))
    }
}
