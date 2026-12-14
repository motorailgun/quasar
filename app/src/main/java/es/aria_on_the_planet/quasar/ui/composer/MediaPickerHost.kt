package es.aria_on_the_planet.quasar.ui.composer

import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.ui.component.composer.MediaPickerSheet
import es.aria_on_the_planet.quasar.ui.component.composer.isEmbeddedPhotoPickerAvailable
import kotlinx.coroutines.launch

/** 埋め込みの Photo Picker を使うか (設定 `DeviceSettings.embeddedMediaPicker`。`QuasarAppContent` が提供)。 */
val LocalEmbeddedMediaPicker = staticCompositionLocalOf { false }

/**
 * 設定の「実験的機能」(埋め込みのピッカーのスイッチがある所) を開く。埋め込みのピッカーが開けなかったときのスナックバーの
 * 「設定を開く」に使う。`null` なら出さない (設定の画面へ行けない所: 他アプリからの共有・ギャラリー)。
 */
val LocalOpenMediaPickerSettings = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * [session] にメディアを添付するピッカーを開く関数を返す (投稿画面・クイック投稿バー共通)。
 *
 * 普段は OS 標準の Photo Picker を別画面で開く。設定 ([LocalEmbeddedMediaPicker]) でオンにしていて端末が対応していれば、
 * 埋め込みのピッカーをシートで開く (最初は半分の高さ)。いずれも権限は要らない。
 *
 * 埋め込みのピッカーが開けなかったら、シートを閉じて [snackbarHostState] で知らせる (OS 標準のピッカーに替えるよう促し、
 * 設定を開けるなら「設定を開く」を付ける)。代わりに OS 標準のピッカーを開くことはしない。
 *
 * 埋め込みのシートは別ウィンドウ (ダイアログ) として出るので、この関数を呼ぶ場所のレイアウトには影響しない。
 */
@Composable
fun rememberMediaPicker(session: ComposerSession, snackbarHostState: SnackbarHostState): () -> Unit {
    val state by session.state.collectAsStateWithLifecycle()
    val composer = session.composer
    val limits = state.limits
    // 複数選択は 2 枚以上でしか使えないので、残り 1 枚なら単一選択
    val remaining = limits.maxMediaAttachments - composer.attachments.size
    // contract は覚えておく: rememberLauncherForActivityResult は contract をキーに登録し直すので (equals が無い)、
    // 毎回作ると組み立て直すたびに登録を外して付け直すことになる
    val maxItems = remaining.coerceAtLeast(2)
    val multipleContract = remember(maxItems) { ActivityResultContracts.PickMultipleVisualMedia(maxItems = maxItems) }
    val singleContract = remember { ActivityResultContracts.PickVisualMedia() }
    val pickMultiple = rememberLauncherForActivityResult(multipleContract) { uris -> session.addMedia(uris) }
    val pickSingle = rememberLauncherForActivityResult(singleContract) { uri ->
        if (uri != null) session.addMedia(listOf(uri))
    }
    val useEmbedded = LocalEmbeddedMediaPicker.current && isEmbeddedPhotoPickerAvailable()
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val notifyError = rememberMediaPickerErrorNotifier(snackbarHostState)

    if (sheetOpen && useEmbedded) {
        MediaPickerSheet(
            // 埋め込みのピッカーで選んだもの (content:// の URI) を選択済みとして渡す
            selected = remember { composer.attachments.mapNotNull { it.previewUri?.toUri() }.toSet() },
            maxItems = limits.maxMediaAttachments,
            onSelect = session::addMedia,
            onDeselect = session::removeMedia,
            onDismiss = { sheetOpen = false },
            onError = { error ->
                Log.w("MediaPicker", "Embedded photo picker failed", error)
                // 1 つの失敗で何度も来ることがある (ピッカーのプロセスが落ちると、接続の切断と Binder の死亡の 2 回)
                if (sheetOpen) {
                    sheetOpen = false
                    notifyError()
                }
            },
        )
    }

    return {
        if (useEmbedded) {
            keyboard?.hide()
            sheetOpen = true
        } else {
            // 動画は単独でしか付けられないので、既に画像があれば画像だけ選ばせる
            val type = if (composer.attachments.isEmpty()) {
                ActivityResultContracts.PickVisualMedia.ImageAndVideo
            } else {
                ActivityResultContracts.PickVisualMedia.ImageOnly
            }
            val request = PickVisualMediaRequest(type)
            if (remaining >= 2) pickMultiple.launch(request) else if (remaining == 1) pickSingle.launch(request)
        }
    }
}

/** 埋め込みのピッカーが開けなかったことを [snackbarHostState] に出す関数。設定を開けるなら「設定を開く」を付ける。 */
@Composable
private fun rememberMediaPickerErrorNotifier(snackbarHostState: SnackbarHostState): () -> Unit {
    val scope = rememberCoroutineScope()
    val message = stringResource(R.string.media_picker_failed)
    val actionLabel = stringResource(R.string.media_picker_open_settings)
    val openSettings = LocalOpenMediaPickerSettings.current
    return remember(snackbarHostState, message, actionLabel, openSettings) {
        {
            scope.launch {
                val result = snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = openSettings?.let { actionLabel },
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) openSettings?.invoke()
            }
        }
    }
}
