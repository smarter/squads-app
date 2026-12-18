package com.squads.app.data.notifications

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.squads.app.auth.AuthManager
import com.squads.app.data.HttpException
import com.squads.app.data.TeamsApiClient
import com.squads.app.data.TrouterClient
import com.squads.app.data.messagePosition
import com.squads.app.data.repository.ChatRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Notifies new chat messages. Two sources tell it about them:
 * - Trouter announces each message at once, but only while the app runs and stays connected
 * - a background job reads the chat list every 15 minutes, for the rest of the time
 *
 * Both end in [checkChat], which remembers per chat the last message handled, so none is notified twice.
 */
@Singleton
class ChatNotifications
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val settings: NotificationSettings,
        private val notifier: MessageNotifier,
        private val api: TeamsApiClient,
        private val chatRepository: ChatRepository,
        private val trouterClient: TrouterClient,
        private val authManager: AuthManager,
    ) {
        private val workManager get() = WorkManager.getInstance(context)
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        // One check at a time: two that overlap would both find the same message new.
        private val checkLock = Mutex()
        private val announced = Channel<TrouterClient.Event.NewMessage>(Channel.UNLIMITED)

        @Volatile
        private var appVisible = false

        @Volatile
        private var shownChatId: String? = null

        /** Starts listening. Called once, when the app process starts. */
        fun start() {
            if (settings.enabled.value) notifier.createChannel()
            scope.launch { authManager.isAuthenticated.collect { onSession(it) } }
            scope.launch {
                trouterClient.events.collect { if (it is TrouterClient.Event.NewMessage) onAnnounced(it) }
            }
            scope.launch { notifyAnnounced() }
            scope.launch { cancelWhenRead() }
        }

        fun needsPermission(): Boolean = notifier.needsPermission()

        fun canPost(): Boolean = notifier.canPost()

        fun enable() {
            notifier.createChannel()
            settings.enable(System.currentTimeMillis())
            schedule()
        }

        fun disable() {
            settings.disable()
            workManager.cancelUniqueWork(PERIODIC_WORK)
            notifier.cancelAll()
        }

        fun onAppVisible(visible: Boolean) {
            appVisible = visible
            shownChatId?.let { seen(it) }
        }

        fun onChatShown(chatId: String) {
            shownChatId = chatId
            seen(chatId)
        }

        fun onChatHidden(chatId: String) {
            if (shownChatId != chatId) return
            shownChatId = null
            seen(chatId)
        }

        /** The background check: reads the chat list, and notifies the unread messages that came since the last look. */
        suspend fun checkAll() {
            if (!canNotify()) return
            val chats = api.getChatActivity()
            notifier.cancelRead(chats.filterNot { it.isUnread }.mapTo(HashSet()) { it.chatId }, LIST_LAG_MS)
            for (chat in chatsToCheck(chats, settings::since)) {
                checkChat(chat.chatId, listedAt = chat.lastMessageAt)
            }
        }

        private fun onSession(authenticated: Boolean) {
            if (!authenticated) {
                // Also reached at each start without a session, where there is nothing to stop.
                if (settings.enabled.value) workManager.cancelUniqueWork(PERIODIC_WORK)
                notifier.cancelAll()
                settings.clearSession()
            } else if (settings.enabled.value && !authManager.isDemoMode) {
                settings.startSession(System.currentTimeMillis())
                schedule()
            }
        }

        private fun schedule() {
            workManager.enqueueUniquePeriodicWork(
                PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<MessageCheckWorker>(CHECK_PERIOD_MINUTES, TimeUnit.MINUTES)
                    // The app is open when this is first asked for, and Trouter tells it about messages.
                    .setInitialDelay(CHECK_PERIOD_MINUTES, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build(),
            )
        }

        private fun canNotify(): Boolean =
            settings.enabled.value && authManager.isAuthenticated.value && !authManager.isDemoMode && notifier.canPost()

        private fun isOnScreen(chatId: String): Boolean = appVisible && shownChatId == chatId

        // What the user looks at needs no notification, shown or still to come.
        private fun seen(chatId: String) {
            if (!settings.enabled.value) return
            settings.markSeen(chatId, System.currentTimeMillis())
            notifier.cancel(chatId)
        }

        private fun onAnnounced(event: TrouterClient.Event.NewMessage) {
            if (!settings.enabled.value || isChannelThread(event.chatId)) return
            announced.trySend(event)
        }

        private suspend fun notifyAnnounced() {
            for (first in announced) {
                // The chat service may need a moment before it returns the message. The wait also gathers a burst.
                delay(ANNOUNCE_DELAY_MS)
                val events = mutableListOf(first)
                while (true) events += announced.tryReceive().getOrNull() ?: break
                val now = System.currentTimeMillis()
                for ((chatId, ofChat) in events.groupBy { it.chatId }) {
                    // Only what was just announced: older messages of the chat may have been read elsewhere.
                    val from = ofChat.minOf { messagePosition(it.messageId, now - ANNOUNCE_SLACK_MS) } - 1
                    try {
                        checkChat(chatId, from = from, announced = true)
                    } catch (e: Exception) {
                        // A lost session throws a CancellationException, which must not end this loop.
                        currentCoroutineContext().ensureActive()
                        Log.w(TAG, "Could not check an announced message: ${describe(e)}")
                    }
                }
            }
        }

        /**
         * Notifies the messages of [chatId] that are after [from] and after the last one handled.
         * [listedAt] is the position the chat list gives for the last message, when the check comes from that list.
         */
        private suspend fun checkChat(
            chatId: String,
            from: Long = 0L,
            listedAt: Long = 0L,
            announced: Boolean = false,
        ) {
            checkLock.withLock {
                if (!canNotify()) return
                if (isOnScreen(chatId)) {
                    seen(chatId)
                    return
                }
                var chat = chatRepository.chat(chatId)
                // Trouter also announces threads that are not chats. Only the chat list tells them apart.
                if (chat == null && announced) {
                    chat = chatRepository.refreshChats().firstOrNull { it.id == chatId } ?: return
                }
                val messages = api.getChatMessages(chatId, pageSize = PAGE_SIZE)
                // Without my own id, my own messages would look like someone else's.
                if (api.myUserId.value.isNullOrEmpty()) return
                val fresh = messagesToNotify(messages, maxOf(settings.since(chatId), from))
                // The list may count a message that is not shown, such as a call: without this, each check would load the chat again.
                settings.markSeen(chatId, maxOf(messages.maxOfOrNull { it.position() } ?: 0L, listedAt))
                if (fresh.isEmpty() || isOnScreen(chatId)) return
                notifier.show(chatId, chat?.title, isGroup = chat?.isOneOnOne == false, fresh)
            }
        }

        // While the app runs, the chat list in Room follows the server. A chat that turns read there was read,
        // here or on another device. Only the change counts: at start, the list is as old as the last visit.
        @OptIn(ExperimentalCoroutinesApi::class)
        private suspend fun cancelWhenRead() {
            var unread = emptySet<String>()
            settings.enabled
                .flatMapLatest { enabled -> if (enabled) chatRepository.observeChats() else emptyFlow() }
                .collect { chats ->
                    val stillUnread = chats.filter { it.isUnread }.mapTo(HashSet()) { it.id }
                    (unread - stillUnread).forEach { notifier.cancel(it) }
                    unread = stillUnread
                }
        }

        private fun describe(e: Exception): String = (e as? HttpException)?.summary ?: e.javaClass.simpleName

        private companion object {
            const val TAG = "ChatNotifications"
            const val PERIODIC_WORK = "message-check"

            // The shortest period WorkManager allows.
            const val CHECK_PERIOD_MINUTES = 15L
            const val PAGE_SIZE = 20
            const val ANNOUNCE_DELAY_MS = 300L

            // How far back to look when an announcement does not say where its message sits.
            const val ANNOUNCE_SLACK_MS = 60_000L

            // The chat list can call a chat read for a while after a message arrived in it.
            const val LIST_LAG_MS = 30_000L
        }
    }
