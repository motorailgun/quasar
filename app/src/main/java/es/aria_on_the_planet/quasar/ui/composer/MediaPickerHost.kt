package es.aria_on_the_planet.quasar.ui.composer

import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.ui.component.composer.LastKeyboardHeight
import es.aria_on_the_planet.quasar.ui.component.composer.MediaPickerPanel
import es.aria_on_the_planet.quasar.ui.component.composer.MediaPickerPanelState
import es.aria_on_the_planet.quasar.ui.component.composer.MediaPickerSheet
import es.aria_on_the_planet.quasar.ui.component.composer.effective
import es.aria_on_the_planet.quasar.ui.component.composer.isCollapsedScrollingPhotoPickerAvailable
import es.aria_on_the_planet.quasar.ui.component.composer.isEmbeddedPhotoPickerAvailable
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
 * 投稿欄 1 つ分のメディアのピッカー ([rememberMediaPicker] で作る)。開き方は設定 ([LocalMediaPickerType]) の種類のうち、
 * この端末で使えるもの ([effective]):
 *
 * * [MediaPickerType.Legacy]: OS 標準の Photo Picker を別画面で開く。
 * * [MediaPickerType.InApp]: 埋め込みのピッカーを下からのシート ([MediaPickerSheet]、別ウィンドウ) で開く。[rememberMediaPicker] が描く。
 * * [MediaPickerType.Embedded]: 埋め込みのピッカーをキーボードの代わりに画面の下端のパネルで開く ([MediaPickerPanelSlot] が描く)。
 *   投稿欄は [panelInsets] を `WindowInsets.ime` と合わせて避け、パネルの上に乗る。
 */
@Stable
class MediaPicker internal constructor(
    internal val session: ComposerSession,
    internal val panel: MediaPickerPanelState,
) {
    internal var type = MediaPickerType.Legacy
    internal var openSystemPicker: () -> Unit = {}
    internal var openSheet: () -> Unit = {}
    internal var hideKeyboard: () -> Unit = {}
    internal var notifyError: () -> Unit = {}

    /** 埋め込みのピッカーのパネルを開いているか。 */
    val isPanelOpen: Boolean get() = panel.isOpen

    /** 下端でパネルが占めている高さ。投稿欄の配置で `WindowInsets.ime` と合わせる。 */
    val panelInsets: WindowInsets get() = panel.insets

    /** ピッカーを開く。シート・パネルならキーボードを閉じてから出す。 */
    fun open() {
        when (type.effective()) {
            MediaPickerType.Legacy -> openSystemPicker()
            MediaPickerType.InApp -> {
                hideKeyboard()
                openSheet()
            }
            MediaPickerType.Embedded -> {
                hideKeyboard()
                panel.open()
            }
        }
    }
}

/**
 * [session] にメディアを添付するピッカーを作る (投稿画面・クイック投稿バー共通)。In-app のシートはここで描く (別ウィンドウなので
 * 呼び出す場所のレイアウトには影響しない)。Embedded のパネルは呼び出し側が [MediaPickerPanelSlot] で画面の下端に置く。
 *
 * 埋め込みのピッカー (シート・パネル) が開けなかったら、閉じて [snackbarHostState] で知らせる (OS 標準のピッカーに替えるよう
 * 促し、設定を開けるなら「設定を開く」を付ける)。代わりに OS 標準のピッカーを開くことはしない。
 */
@Composable
fun rememberMediaPicker(session: ComposerSession, snackbarHostState: SnackbarHostState): MediaPicker {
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
    val type = LocalMediaPickerType.current
    val keyboard = LocalSoftwareKeyboardController.current
    val notifyError = rememberMediaPickerErrorNotifier(snackbarHostState)
    val scope = rememberCoroutineScope()
    val picker = remember(session) { MediaPicker(session, MediaPickerPanelState(scope)) }
    var sheetOpen by rememberSaveable { mutableStateOf(false) }

    // 版の確かめ (SDK_INT と SDK 拡張) は lint のため。種類 (effective) が使えるものに落としてあるので実際には常に満たす
    if (sheetOpen && type.effective() == MediaPickerType.InApp &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && isEmbeddedPhotoPickerAvailable()
    ) {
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

    SideEffect {
        picker.type = type
        picker.openSheet = { sheetOpen = true }
        picker.hideKeyboard = { keyboard?.hide() }
        picker.notifyError = notifyError
        picker.openSystemPicker = {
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
    return picker
}

/**
 * [picker] の埋め込みのパネル ([MediaPickerType.Embedded]) を置く所。投稿欄の画面いっぱいに、投稿欄より後 (上) に置く。パネルを開いていなくても置いておく
 * (キーボードの高さを覚え、キーボードが出たらパネルを閉じる)。
 *
 * パネルとキーボードは入れ替わる: パネルを開くとキーボードを閉じ (パネルはキーボードの裏にすぐ出る)、パネルを開いている間に
 * キーボードが出たら (本文欄のタップ等)、出し終えたところでパネルを閉じる。高さは揃えてあるので投稿欄は動かない。
 *
 * [enabled] が `false` になったら (投稿欄ごと閉じ始めた・バーの上にフル画面を開いた)、その場でピッカーを外して閉じる。
 * ピッカーは Compose の切り抜き・透明度が効かず、ウィンドウより上に描かれるので、閉じていく画面の上に残って見えてしまう。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaPickerPanelSlot(picker: MediaPicker, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val panel = picker.panel
    LaunchedEffect(enabled, panel) {
        if (!enabled) panel.close(animate = false)
    }
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val imeTarget = WindowInsets.imeAnimationTarget
    LaunchedEffect(panel, density) {
        var targetShown: Boolean? = null
        var closeWhenShown = false
        snapshotFlow { ime.getBottom(density) to imeTarget.getBottom(density) }.collect { (current, target) ->
            val shown = target > 0
            // 出し終えたキーボードの高さを覚える (パネルを同じ高さで開く)
            if (shown && current == target) LastKeyboardHeight.px = current
            // キーボードが出始めたら、出し終えたところでパネルを閉じる (出し始めに閉じると投稿欄が一度下がる)
            if (shown && targetShown == false) closeWhenShown = true
            if (!shown) closeWhenShown = false
            targetShown = shown
            if (closeWhenShown && current == target) {
                closeWhenShown = false
                panel.close(animate = false)
            }
        }
    }
    if (enabled && panel.isOpen &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && isCollapsedScrollingPhotoPickerAvailable()
    ) {
        val session = picker.session
        val state by session.state.collectAsStateWithLifecycle()
        val attachments = session.composer.attachments
        // 埋め込みのピッカーで選んだもの (content:// の URI) を選択済みとして渡す
        val attached = remember(attachments) { attachments.mapNotNull { it.previewUri?.toUri() }.toSet() }
        MediaPickerPanel(
            state = panel,
            attached = attached,
            maxItems = state.limits.maxMediaAttachments,
            onSelect = session::addMedia,
            onDeselect = session::removeMedia,
            onDone = { panel.close() },
            onError = { error ->
                Log.w("MediaPicker", "Embedded photo picker failed", error)
                // 1 つの失敗で何度も来ることがある (ピッカーのプロセスが落ちると、接続の切断と Binder の死亡の 2 回)
                if (panel.isOpen) {
                    panel.close(animate = false)
                    picker.notifyError()
                }
            },
            modifier = modifier,
        )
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
