package com.squads.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.squads.app.data.notifications.ChatNotifications
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class SquadsApplication :
    Application(),
    SingletonImageLoader.Factory,
    Configuration.Provider {
    @Inject lateinit var imageLoader: ImageLoader

    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var chatNotifications: ChatNotifications

    override fun onCreate() {
        super.onCreate()
        chatNotifications.start()
    }

    override fun newImageLoader(context: android.content.Context): ImageLoader = imageLoader

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()
}
