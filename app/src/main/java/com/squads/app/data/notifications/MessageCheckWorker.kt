package com.squads.app.data.notifications

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.squads.app.data.HttpException
import com.squads.app.data.SessionExpiredException
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** Looks for new messages while the app is not running. Scheduled by [ChatNotifications]. */
@HiltWorker
class MessageCheckWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val notifications: ChatNotifications,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result =
            try {
                notifications.checkAll()
                Result.success()
            } catch (_: SessionExpiredException) {
                // The lost session has already stopped this job.
                Result.failure()
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                Log.w(TAG, "Message check failed: ${e.summary}")
                if (e.code == 429 || e.code >= 500) Result.retry() else Result.failure()
            } catch (_: IOException) {
                Result.retry()
            } catch (e: Exception) {
                Log.w(TAG, "Message check failed: ${e.javaClass.simpleName}")
                Result.failure()
            }

        private companion object {
            const val TAG = "MessageCheck"
        }
    }
