package dev.capcap.mobile.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import dev.capcap.mobile.core.model.Cue
import dev.capcap.mobile.core.model.CueTracks
import dev.capcap.mobile.core.model.ProjectOptions
import dev.capcap.mobile.core.ui.EmptyState
import dev.capcap.mobile.core.ui.ErrorState
import dev.capcap.mobile.engine.CAPTION_COLORS
import kotlinx.coroutines.delay

/** Player plus an observable position, so only readers of the position redraw while playing. */
@Stable
class Playback(val player: ExoPlayer) {
    var position by mutableLongStateOf(0L)
        private set
    var duration by mutableLongStateOf(0L)
        private set
    var playing by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    fun seekTo(ms: Long) {
        val target = ms.coerceIn(0L, if (duration > 0) duration else Long.MAX_VALUE)
        player.seekTo(target)
        position = target
    }

    fun togglePlay() {
        if (player.mediaItemCount == 0) return
        if (playing) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) seekTo(0)
            player.play()
        }
        playing = wantsToPlay()
    }

    fun refresh() {
        if (player.mediaItemCount == 0) {
            playing = false
            return
        }
        position = player.currentPosition
        duration = player.duration.coerceAtLeast(0)
        playing = wantsToPlay()
    }

    private fun wantsToPlay(): Boolean =
        player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE

    fun reset() {
        position = 0
        duration = 0
        playing = false
        error = null
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun rememberPlayback(uri: String): Playback {
    val context = LocalContext.current
    val playback = remember { Playback(ExoPlayer.Builder(context).build()) }
    DisposableEffect(playback) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                playback.error = "Không phát được video. Hãy thử lại hoặc chọn lại video."
            }
        }
        playback.player.addListener(listener)
        onDispose {
            playback.player.removeListener(listener)
            playback.player.release()
        }
    }
    LaunchedEffect(playback, uri) {
        playback.reset()
        if (uri.isEmpty()) {
            playback.player.clearMediaItems()
        } else {
            playback.player.setMediaItem(MediaItem.fromUri(uri))
            playback.player.prepare()
        }
    }
    LaunchedEffect(playback) {
        while (true) {
            playback.refresh()
            delay(100)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { playback.player.pause() }
    return playback
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun VideoPreview(
    playback: Playback,
    hasVideo: Boolean,
    cues: List<Cue>,
    options: ProjectOptions,
    onPickVideo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (!hasVideo) {
            EmptyState("Chưa có video", "Chọn video cho dự án này.", "Chọn video", onPickVideo)
        } else {
            AndroidView(
                factory = {
                    PlayerView(it).apply {
                        player = playback.player
                        useController = false
                    }
                },
                modifier = Modifier.matchParentSize()
            )
            Box(
                Modifier.matchParentSize().clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Phát hoặc dừng",
                    onClick = playback::togglePlay
                )
            )
            if (options.burnSubtitles) CaptionLayer(playback, cues, options, Modifier.matchParentSize())
            playback.error?.let { message ->
                ErrorState(message, onRetry = {
                    playback.error = null
                    playback.player.prepare()
                }, modifier = Modifier.padding(16.dp))
            }
        }
    }
}

@Composable
private fun CaptionLayer(playback: Playback, cues: List<Cue>, options: ProjectOptions, modifier: Modifier) {
    val text by remember(playback, cues) { derivedStateOf { CueTracks.textAt(cues, playback.position) } }
    if (text.isEmpty()) return
    val alignment = when (options.captionPosition) {
        1 -> Alignment.Center
        2 -> Alignment.TopCenter
        else -> Alignment.BottomCenter
    }
    Box(modifier.padding(horizontal = 16.dp, vertical = 20.dp), contentAlignment = alignment) {
        Text(
            text,
            color = Color(CAPTION_COLORS[options.captionColor]),
            fontSize = (options.captionSize / 2.2f).sp,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
            modifier = if (options.captionBackground) {
                Modifier.background(Color(0xCC000000)).padding(horizontal = 6.dp, vertical = 2.dp)
            } else {
                Modifier
            }
        )
    }
}
