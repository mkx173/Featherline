package com.mkx.hrttracker.ui.components

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** A snackbar's message: [text] is read in the app's language when it shows. */
class AppMessage(val isError: Boolean, val text: (Context) -> String)

/**
 * Snackbars for work that can end after its page has gone (Delete on Manage backups): the nav
 * host shows each one on whatever page is open then.
 */
@Singleton
class AppMessages @Inject constructor() {
    // Buffered: one posted while the activity is recreated waits for the next nav host.
    private val channel = Channel<AppMessage>(Channel.BUFFERED)
    val messages: Flow<AppMessage> = channel.receiveAsFlow()

    fun post(message: AppMessage) {
        channel.trySend(message)
    }
}

val LocalAppMessages = staticCompositionLocalOf { AppMessages() }
