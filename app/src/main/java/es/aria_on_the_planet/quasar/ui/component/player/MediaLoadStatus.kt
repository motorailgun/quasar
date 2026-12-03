package es.aria_on_the_planet.quasar.ui.component.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import kotlinx.coroutines.delay

/** メディアの読み込みの状態 ([MediaLoadStatus] に渡す)。 */
enum class MediaLoadState { Loaded, Loading, Failed }

/**
 * メディアの上 (中央) に重ねる読み込みの表示。[MediaLoadState.Loading] なら [ContainedLoadingIndicator]、
 * [MediaLoadState.Failed] なら同じ位置・大きさの再読み込みボタン ([onRetry])。
 *
 * キャッシュから一瞬で読めるときに点滅しないよう、読み込み中の表示は [ShowDelayMillis] 待ってから出す。
 * 失敗はすぐ出す (タイムアウトは通信の側で待った後に届く)。
 *
 * @param errorDescription 再読み込みボタンの contentDescription (何が読めなかったか)。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MediaLoadStatus(
    state: MediaLoadState,
    onRetry: () -> Unit,
    errorDescription: String,
    modifier: Modifier = Modifier,
) {
    var loadingShown by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (state == MediaLoadState.Loading) {
            delay(ShowDelayMillis)
            loadingShown = true
        } else {
            loadingShown = false
        }
    }
    val shown = when (state) {
        MediaLoadState.Loading -> if (loadingShown) MediaLoadState.Loading else MediaLoadState.Loaded
        else -> state
    }
    AnimatedContent(
        targetState = shown,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        modifier = modifier,
        label = "MediaLoadStatus",
    ) { target ->
        when (target) {
            MediaLoadState.Loaded -> Box(Modifier)
            MediaLoadState.Loading -> ContainedLoadingIndicator(
                containerColor = MediaOverlayColors.Scrim,
                indicatorColor = MediaOverlayColors.Content,
            )
            MediaLoadState.Failed -> FilledIconButton(
                onClick = onRetry,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MediaOverlayColors.Scrim,
                    contentColor = MediaOverlayColors.Content,
                ),
                // インジケータと同じ大きさにして、「変わった」ように見せる
                modifier = Modifier.size(LoadingIndicatorDefaults.ContainerWidth, LoadingIndicatorDefaults.ContainerHeight),
            ) {
                Icon(Symbols.Outlined.Refresh, contentDescription = errorDescription)
            }
        }
    }
}

/** 読み込み中の表示を出すまでの待ち時間。 */
private const val ShowDelayMillis = 350L
