package es.aria_on_the_planet.quasar.ui.composer

import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.ui.component.composer.EmbeddedMediaPicker
import es.aria_on_the_planet.quasar.ui.component.composer.MediaPickerPanel
import es.aria_on_the_planet.quasar.ui.component.composer.MediaPickerPanelState
import es.aria_on_the_planet.quasar.ui.component.composer.MediaPickerSheet
import es.aria_on_the_planet.quasar.ui.component.composer.effective
import es.aria_on_the_planet.quasar.ui.component.composer.isEmbeddedPhotoPickerAvailable
import es.aria_on_the_planet.quasar.ui.component.layout.LocalInForeground
import es.aria_on_the_planet.quasar.domain.model.settings.MediaPickerType
import kotlinx.coroutines.launch

/** メディアのピッカーの種類 (設定 `DeviceSettings.mediaPickerType`。`QuasarAppContent` が提供)。使えない種類のこともある ([effective])。 */
val LocalMediaPickerType = staticCompositionLocalOf { MediaPickerType.InApp }

/**
 * 設定の「実験的機能」(埋め込みのピッカーのスイッチがある所) を開く。埋め込みのピッカーが開けなかったときのスナックバーの
 * 「設定を開く」に使う。`null` なら出さない (設定の画面へ行けない所: 他アプリからの共有・ギャラリー)。
 */
val LocalOpenMediaPickerSettings = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * 投稿欄 1 つ分のメディアのピッカー ([rememberMediaPicker] で作る)。種類 ([MediaPickerType]) ごとの違いはこの実装の中だけにあり、
 * 投稿欄はどの種類かを知らない。投稿欄は次の 2 つをする:
 *
 * * 画面いっぱいの入れ物の、投稿欄より後 (上) に [Content] を置く。
 * * 下端を避けるとき、キーボード (`WindowInsets.ime`) と [bottomInsets] を合わせる。
 */
@Stable
interface MediaPicker {
    /** キーボードの代わりに下端に出ているか。この間は、キーボードが閉じても入力中として扱う。 */
    val replacesKeyboard: Boolean get() = false

    /** 下端で占めている高さ。 */
    val bottomInsets: WindowInsets get() = NoInsets

    /** 開く。もう開いていれば何もしない。 */
    fun open()

    /** 開いている間、この画面に描くもの (OS 標準のピッカーのように別画面なら何も無い)。 */
    @Composable
    fun Content() = Unit
}

private val NoInsets = WindowInsets(0)

/**
 * [session] にメディアを添付するピッカーを作る (投稿画面・クイック投稿バー共通)。種類は設定 ([LocalMediaPickerType]) のうち、
 * この端末で使えるもの ([effective])。いずれも権限は要らない。
 *
 * 埋め込みのピッカーが開けなかったら、閉じて [snackbarHostState] で知らせる (OS 標準のピッカーに替えるよう促し、設定を
 * 開けるなら「設定を開く」を付ける)。代わりに OS 標準のピッカーを開くことはしない。
 */
@Composable
fun rememberMediaPicker(session: ComposerSession, snackbarHostState: SnackbarHostState): MediaPicker =
    when (LocalMediaPickerType.current.effective()) {
        MediaPickerType.Legacy -> rememberSystemMediaPicker(session)
        MediaPickerType.InApp -> rememberSheetMediaPicker(session, rememberMediaPickerErrorNotifier(snackbarHostState))
        MediaPickerType.Embedded -> rememberPanelMediaPicker(session, rememberMediaPickerErrorNotifier(snackbarHostState))
    }

/** [MediaPickerType.Legacy]: OS 標準の Photo Picker を別画面で開く。 */
@Composable
private fun rememberSystemMediaPicker(session: ComposerSession): MediaPicker {
    val state by session.state.collectAsStateWithLifecycle()
    val composer = session.composer
    // 複数選択は 2 枚以上でしか使えないので、残り 1 枚なら単一選択
    val remaining = state.limits.maxMediaAttachments - composer.attachments.size
    // contract は覚えておく: rememberLauncherForActivityResult は contract をキーに登録し直すので (equals が無い)、
    // 毎回作ると組み立て直すたびに登録を外して付け直すことになる
    val maxItems = remaining.coerceAtLeast(2)
    val multipleContract = remember(maxItems) { ActivityResultContracts.PickMultipleVisualMedia(maxItems = maxItems) }
    val singleContract = remember { ActivityResultContracts.PickVisualMedia() }
    val pickMultiple = rememberLauncherForActivityResult(multipleContract) { uris -> session.addMedia(uris) }
    val pickSingle = rememberLauncherForActivityResult(singleContract) { uri ->
        if (uri != null) session.addMedia(listOf(uri))
    }
    val launch by rememberUpdatedState {
        // 動画は単独でしか付けられないので、既に画像があれば画像だけ選ばせる
        val type = if (composer.attachments.isEmpty()) {
            ActivityResultContracts.PickVisualMedia.ImageAndVideo
        } else {
            ActivityResultContracts.PickVisualMedia.ImageOnly
        }
        val request = PickVisualMediaRequest(type)
        if (remaining >= 2) pickMultiple.launch(request) else if (remaining == 1) pickSingle.launch(request)
    }
    return remember {
        object : MediaPicker {
            override fun open() = launch()
        }
    }
}

/** [MediaPickerType.InApp]: 埋め込みのピッカーを下からのシート (別ウィンドウ) で開く。 */
@Composable
private fun rememberSheetMediaPicker(session: ComposerSession, notifyError: () -> Unit): MediaPicker {
    val keyboard = LocalSoftwareKeyboardController.current
    val open = rememberSaveable { mutableStateOf(false) }
    return remember(session, keyboard, notifyError, open) { SheetMediaPicker(session, open, { keyboard?.hide() }, notifyError) }
}

private class SheetMediaPicker(
    private val session: ComposerSession,
    openState: MutableState<Boolean>,
    private val hideKeyboard: () -> Unit,
    private val notifyError: () -> Unit,
) : MediaPicker {
    private var isOpen by openState

    override fun open() {
        hideKeyboard()
        isOpen = true
    }

    @Composable
    override fun Content() {
        if (!isOpen) return
        MediaPickerSheet(onDismiss = { isOpen = false }) { expanded, close ->
            SessionMediaPicker(
                session = session,
                expanded = expanded,
                onDone = close,
                onError = {
                    if (isOpen) {
                        isOpen = false
                        notifyError()
                    }
                },
            )
        }
    }
}

/** [MediaPickerType.Embedded]: 埋め込みのピッカーを、キーボードの代わりに画面の下端のパネルで開く。 */
@Composable
private fun rememberPanelMediaPicker(session: ComposerSession, notifyError: () -> Unit): MediaPicker {
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val panel = remember(session) { MediaPickerPanelState(scope) }
    return remember(session, keyboard, notifyError, panel) { PanelMediaPicker(session, panel, { keyboard?.hide() }, notifyError) }
}

private class PanelMediaPicker(
    private val session: ComposerSession,
    private val panel: MediaPickerPanelState,
    private val hideKeyboard: () -> Unit,
    private val notifyError: () -> Unit,
) : MediaPicker {
    override val replacesKeyboard: Boolean get() = panel.isOpen
    override val bottomInsets: WindowInsets get() = panel.insets

    override fun open() {
        hideKeyboard()
        panel.open()
    }

    @Composable
    override fun Content() {
        // ピッカーはウィンドウより上に描かれるので、別の画面・ドロワー等に覆われ始めたらその場で外して閉じる
        val inForeground = LocalInForeground.current
        LaunchedEffect(inForeground) {
            if (!inForeground) panel.close(animate = false)
        }
        if (!inForeground || !panel.isOpen) return
        MediaPickerPanel(panel) { expanded ->
            SessionMediaPicker(
                session = session,
                expanded = expanded,
                collapsedModeScrolling = true,
                onDone = { panel.close() },
                onError = {
                    if (panel.isOpen) {
                        panel.close(animate = false)
                        notifyError()
                    }
                },
            )
        }
    }
}

/** [session] の添付とつながった埋め込みのピッカー (シート・パネルの中身)。[onError] は 1 つの失敗で何度も来ることがある。 */
@Composable
private fun SessionMediaPicker(
    session: ComposerSession,
    expanded: Boolean,
    onDone: () -> Unit,
    onError: () -> Unit,
    collapsedModeScrolling: Boolean = false,
) {
    // lint のための確かめ。種類は使えるもの (effective) に落としてあるので、実際には常に満たす
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !isEmbeddedPhotoPickerAvailable()) return
    val state by session.state.collectAsStateWithLifecycle()
    val attachments = session.composer.attachments
    EmbeddedMediaPicker(
        // 埋め込みのピッカーで選んだもの (content:// の URI) を選択済みとして渡す
        attached = remember(attachments) { attachments.mapNotNull { it.previewUri?.toUri() }.toSet() },
        maxItems = state.limits.maxMediaAttachments,
        expanded = expanded,
        collapsedModeScrolling = collapsedModeScrolling,
        onSelect = session::addMedia,
        onDeselect = session::removeMedia,
        onDone = onDone,
        onError = { error ->
            Log.w("MediaPicker", "Embedded photo picker failed", error)
            onError()
        },
        modifier = Modifier.fillMaxSize(),
    )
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
