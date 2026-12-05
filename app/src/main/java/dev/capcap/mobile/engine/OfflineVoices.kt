package dev.capcap.mobile.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

object OfflineVoices {
    /** Names of installed Vietnamese voices that work without network, best quality first. */
    suspend fun list(context: Context): List<String> = withTimeoutOrNull(10_000) {
        suspendCancellableCoroutine { continuation ->
            val handler = Handler(Looper.getMainLooper())
            var engine: TextToSpeech? = null
            engine = TextToSpeech(context.applicationContext) { status ->
                // Posted so that [engine] is assigned even when the callback is immediate.
                handler.post {
                    val voices = if (status == TextToSpeech.SUCCESS) {
                        engine?.voices.orEmpty()
                            .filter {
                                it.locale.language == "vi" && !it.isNetworkConnectionRequired &&
                                    it.features?.contains("notInstalled") != true
                            }
                            .sortedByDescending { it.quality }
                            .map { it.name }
                    } else {
                        emptyList()
                    }
                    engine?.shutdown()
                    if (continuation.isActive) continuation.resume(voices)
                }
            }
            continuation.invokeOnCancellation { handler.post { engine?.shutdown() } }
        }
    } ?: emptyList()
}
