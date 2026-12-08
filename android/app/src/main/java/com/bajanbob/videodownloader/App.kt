package com.bajanbob.videodownloader

import android.app.Application
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Unpacks yt-dlp (with its Python runtime) and ffmpeg once, in the background. */
class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** null = still starting, "" = ready, otherwise the error. */
    val engineError = MutableStateFlow<String?>(null)

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            try {
                YoutubeDL.getInstance().init(this@App)
                FFmpeg.getInstance().init(this@App)
                engineError.value = ""
            } catch (e: Throwable) {
                engineError.value = e.message ?: e.toString()
            }
        }
    }
}
