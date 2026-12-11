package es.aria_on_the_planet.quasar.ui.component.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import java.util.Locale

/** [player] が再生中か。`null` なら常に `false`。 */
@Composable
fun rememberIsPlaying(player: Player?): State<Boolean> =
    rememberPlayerState(player, initial = { player?.isPlaying == true }) { state ->
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                state.value = isPlaying
            }
        }
    }

/** [player] が読み込み待ち ([Player.STATE_BUFFERING]、最初の読み込みと再生途中の両方) か。`null` なら常に `false`。 */
@Composable
fun rememberIsBuffering(player: Player?): State<Boolean> =
    rememberPlayerState(player, initial = { player?.playbackState == Player.STATE_BUFFERING }) { state ->
        object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                state.value = playbackState == Player.STATE_BUFFERING
            }
        }
    }

/** 再生中のメディアに音声トラックがあるか (gifv には無い)。トラックが分かるまでは `false`。 */
@Composable
fun rememberHasAudio(player: Player?): State<Boolean> =
    rememberPlayerState(player, initial = { player?.currentTracks?.hasAudio() == true }) { state ->
        object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                state.value = tracks.hasAudio()
            }
        }
    }

/**
 * [player] の値を [State] で持つ。最初は [initial] で読み、[listener] (渡した状態を書き換える) で追従する。
 * [player] が替わったら読み直して付け替える。
 */
@Composable
private fun <T> rememberPlayerState(
    player: Player?,
    initial: () -> T,
    listener: (MutableState<T>) -> Player.Listener,
): State<T> {
    val state = remember(player) { mutableStateOf(initial()) }
    DisposableEffect(player) {
        val playerListener = listener(state)
        player?.addListener(playerListener)
        onDispose { player?.removeListener(playerListener) }
    }
    return state
}

private fun Tracks.hasAudio(): Boolean = containsType(C.TRACK_TYPE_AUDIO)

/** 再生時間の表示 (`m:ss`、1 時間以上は `h:mm:ss`)。負の値は 0 とみなす。 */
fun formatPlaybackTime(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0) / 1000
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds)
    } else {
        "%d:%02d".format(Locale.ROOT, minutes, seconds)
    }
}

/**
 * 全体の長さ (ms)。Player がまだ長さを知らない ([C.TIME_UNSET]) 間は API の `meta` の長さを使う。
 * どちらも無ければ `null`。
 */
fun resolveDurationMs(playerDurationMs: Long, metaDurationSeconds: Double?): Long? = when {
    playerDurationMs != C.TIME_UNSET && playerDurationMs >= 0 -> playerDurationMs
    metaDurationSeconds != null && metaDurationSeconds > 0 -> (metaDurationSeconds * 1000).toLong()
    else -> null
}
