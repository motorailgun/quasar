package es.aria_on_the_planet.quasar.ui.component.composer

import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.photopicker.EmbeddedPhotoPickerFeatureInfo
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.photopicker.embedded.compose.EmbeddedPhotoPicker
import androidx.photopicker.embedded.compose.ExperimentalPhotoPickerComposeApi
import androidx.photopicker.embedded.compose.rememberEmbeddedPhotoPickerState
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.domain.model.settings.MediaPickerType
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 最後に出たキーボードの高さ (px、画面の下端から。ナビゲーションバーの分を含む)。0 ならまだ分からない。
 * [MediaPickerPanel] をキーボードと同じ高さで開くために覚えておく (プロセスの間だけ)。
 */
internal object LastKeyboardHeight {
    var px: Int = 0
}

/**
 * [MediaPickerPanel] の開閉と、引き上げた量。
 *
 * パネルはキーボードの代わりに画面の下端に出る。下端から見えている高さ ([insets] の bottom) は、投稿欄が
 * `WindowInsets.ime` と合わせて避ける (キーボードと同じく投稿欄を持ち上げる)。引き上げて全体表示にした分は含めない
 * (投稿欄はパネルに覆われる)。
 *
 * 動き (開閉・引き上げ・指を離した後) はどれも [dragState] の排他の中で動かす。指で掴み直したら止まって指に付く。
 */
@Stable
class MediaPickerPanelState internal constructor(private val scope: CoroutineScope) {
    /** 開いているか (閉じるアニメーションの間も `true`)。 */
    var isOpen by mutableStateOf(false)
        private set

    /** 下端から見えている高さ (px)。0 = 閉じている、[compactHeight] = 開いている。 */
    internal var shown by mutableFloatStateOf(0f)
        private set

    /** 簡易表示の高さから上へ引き上げた量 (px)。0〜[maxExpansion]。 */
    internal var expansion by mutableFloatStateOf(0f)
        private set

    /** ピッカーを全体表示 (タブ・Done 付き) にしているか。 */
    internal var expanded by mutableStateOf(false)
        private set

    /**
     * ピッカーを全体の高さで置いているか。引き上げ始めたときに 1 回だけ大きさを変え、その後は位置だけを動かす
     * (大きさを変えるたびにピッカーのプロセスが描き直すので、毎フレームは変えない)。
     */
    internal var tall by mutableStateOf(false)
        private set

    /** 簡易表示の高さ・全体表示の高さ (px)。[MediaPickerPanel] が測って入れる。 */
    internal var compactHeight = 0f
    internal var fullHeight = 0f
    internal var spec: AnimationSpec<Float> = spring()

    private val maxExpansion get() = (fullHeight - compactHeight).coerceAtLeast(0f)

    /** 全体表示へ引き上げた割合 (0〜1)。後ろの覆いの濃さ。 */
    internal val expansionFraction get() = if (maxExpansion > 0f) (expansion / maxExpansion).coerceIn(0f, 1f) else 0f

    internal val dragState = DraggableState(::dragBy)

    /** 下端でパネルが占めている高さ。投稿欄の配置で `WindowInsets.ime` と合わせる。 */
    val insets: WindowInsets = object : WindowInsets {
        override fun getLeft(density: Density, layoutDirection: LayoutDirection) = 0
        override fun getTop(density: Density) = 0
        override fun getRight(density: Density, layoutDirection: LayoutDirection) = 0
        override fun getBottom(density: Density) = shown.roundToInt()
    }

    /** 開く。高さが決まったら [MediaPickerPanel] が [show] で出す。 */
    fun open() {
        if (isOpen) return
        reset()
        isOpen = true
    }

    /**
     * 閉じる。[animate] なら下へ引っ込めてから、そうでなければすぐ (キーボードが出てパネルと入れ替わったとき・
     * 投稿欄ごと閉じるとき)。
     */
    fun close(animate: Boolean = true) {
        if (!isOpen) return
        scope.launch {
            dragState.drag(MutatePriority.PreventUserInput) {
                if (animate) {
                    val startShown = shown
                    val startExpansion = expansion
                    animate(1f, 0f, animationSpec = spec) { progress, _ ->
                        shown = startShown * progress
                        expansion = startExpansion * progress
                    }
                }
                reset()
                isOpen = false
            }
        }
    }

    /** 開いた直後に出す。[slide] なら下から伸ばし、そうでなければすぐ (キーボードが出ていて、その裏から現れるとき)。 */
    internal suspend fun show(slide: Boolean) {
        dragState.drag(MutatePriority.Default) {
            if (slide) {
                animate(shown, compactHeight, animationSpec = spec) { value, _ -> shown = value }
            } else {
                shown = compactHeight
            }
        }
    }

    /** 全体表示 ⇔ 簡易表示 (持ち手のタップ)。 */
    internal fun toggleExpanded() {
        scope.launch { settleExpansion(if (expanded) 0f else maxExpansion) }
    }

    /** 指の移動 ([delta] は下向きが正)。上へは全体表示へ引き上げ、簡易表示から下へは閉じる方へ引き下げる。 */
    private fun dragBy(delta: Float) {
        var up = -delta
        if (up > 0f) {
            // 引き下げていた分を先に戻してから引き上げる
            val restore = minOf(up, compactHeight - shown).coerceAtLeast(0f)
            shown += restore
            up -= restore
            if (up > 0f) {
                tall = true
                expansion = (expansion + up).coerceAtMost(maxExpansion)
            }
        } else {
            val collapse = minOf(-up, expansion)
            expansion -= collapse
            up += collapse
            if (up < 0f) shown = (shown + up).coerceAtLeast(0f)
        }
    }

    /** 指を離したとき ([velocity] は下向きが正、px/s)。 */
    internal suspend fun settle(velocity: Float) {
        when {
            expansion > 0f -> {
                val toExpanded = velocity < -FlingVelocity ||
                    (velocity <= FlingVelocity && expansion > maxExpansion / 2)
                settleExpansion(if (toExpanded) maxExpansion else 0f)
            }
            shown < compactHeight -> {
                val dismiss = velocity > FlingVelocity || compactHeight - shown > compactHeight / 3
                if (dismiss) {
                    close()
                } else {
                    dragState.drag(MutatePriority.Default) {
                        animate(shown, compactHeight, animationSpec = spec) { value, _ -> shown = value }
                    }
                }
            }
            else -> if (expanded) settleExpansion(maxExpansion)
        }
    }

    private suspend fun settleExpansion(target: Float) {
        dragState.drag(MutatePriority.Default) {
            val toExpanded = target > 0f
            if (toExpanded) tall = true
            // ピッカーの表示は動き始めに切り替える (動いている間に中身が並び替わる)
            expanded = toExpanded
            shown = compactHeight
            animate(expansion, target, animationSpec = spec) { value, _ -> expansion = value }
            if (!toExpanded) tall = false
        }
    }

    private fun reset() {
        shown = 0f
        expansion = 0f
        expanded = false
        tall = false
    }

    private companion object {
        const val FlingVelocity = 1500f
    }
}

/**
 * Photo Picker を埋め込んだ、キーボードの代わりに画面の下端に出るパネル (メディアのピッカーの種類 [MediaPickerType.Embedded])。投稿欄は [MediaPickerPanelState.insets] で
 * パネルの上に乗るので、選びながら投稿欄 (添付の並び) が見える。親いっぱいに置く (パネル自体は下端に寄せて描く)。
 *
 * 高さは最後に出たキーボードの高さ ([LastKeyboardHeight]。まだ分からなければ画面の 40%)。キーボードが出ていれば
 * その裏にすぐ出し (キーボードが引っ込むと現れる)、出ていなければ下から伸ばす。上端の持ち手を引き上げる (またはタップ) と
 * ピッカーも全体表示 (アルバム等のタブ・Done 付き) になり、画面を覆う。簡易表示から引き下げると閉じる。「戻る」でも閉じる。
 *
 * 選択はその場で反映する: 選ぶたびに [onSelect]、選択を外すたびに [onDeselect]。[attached] (既に添付しているもの) は
 * 開いたときに選択済みとして出し、開いている間に添付から外されたものはピッカーでも選択を外す。完了 (Done) で [onDone]。
 *
 * ピッカーは別のプロセスが描く SurfaceView で、ウィンドウより上 (`setZOrderOnTop`) に出る。Compose の部品は上に
 * 重ねられず、角丸の切り抜きも効かない。タッチもシステムがピッカーへ直に送る。
 *
 * **簡易表示のままグリッドをスクロールさせる** (`setCollapsedModeScrollingEnabled(true)`、SDK 拡張 23 以上): ピッカー
 * (MediaProvider の photopicker) は既定では簡易表示 (`isExpanded = false`) のグリッドのスクロールを切り、縦のスワイプを
 * `SurfaceControlViewHost.transferTouchGestureToHost()` でこちらのウィンドウに渡す (下からのシートを引き上げる前提)。
 * キーボードの代わりに出すパネルでは引き上げずに選びたいので、この設定でピッカーの中でスクロールさせる。全体表示で
 * グリッドが先頭にあるときの下向きのスワイプは設定に関わらず渡してくるが、受けない (持ち手で操作する)。
 *
 * NOTE: `androidx.photopicker` (`photopicker-embedded-compose`) は alpha。API が変わったらこのファイルだけで吸収する。
 *
 * 見た目はピッカー側が描くので、こちらから変えられるのはアクセントカラーとダーク / ライトのみ。タブの配置等は変えられない。
 * アクセントカラーは渡さない: 渡さなければピッカーは OS の dynamic color (アプリと同じ配色) で描く。渡すと文字の色を輝度で
 * 決められて (ダークの primary に白文字) 読みにくくなり、範囲外の色 (モノクロのテーマの白・黒) ではセッションが開かない。
 *
 * @param maxItems 選べる最大数 (既に選択済みの分を含む)。
 * @param onError セッションが開けない等。呼び出し側はパネルを閉じて知らせる。
 */
@OptIn(ExperimentalPhotoPickerComposeApi::class)
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@RequiresExtension(extension = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, version = 23)
@Composable
fun MediaPickerPanel(
    state: MediaPickerPanelState,
    attached: Set<Uri>,
    maxItems: Int,
    onSelect: (List<Uri>) -> Unit,
    onDeselect: (List<Uri>) -> Unit,
    onDone: () -> Unit,
    onError: (Throwable) -> Unit,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = isSystemInDarkTheme(),
) {
    val pickerState = rememberEmbeddedPhotoPickerState(
        initialMediaSelection = remember { attached },
        onUriPermissionGranted = onSelect,
        onUriPermissionRevoked = onDeselect,
        onSelectionComplete = onDone,
        onError = onError,
    )
    // 開いている間に添付から外されたもの (投稿欄の ✕) は、ピッカーでも選択を外す。選んでから添付に入るまでは少し
    // かかる (読み込みが裏で走る) ので、前に添付にあって今は無いものだけ
    var previousAttached by remember { mutableStateOf(attached) }
    LaunchedEffect(attached) {
        val removed = (previousAttached - attached).filter { it in pickerState.selectedMedia }
        previousAttached = attached
        if (removed.isNotEmpty()) pickerState.deselectUris(removed)
    }
    LaunchedEffect(pickerState) {
        snapshotFlow { state.expanded }.collect { pickerState.isExpanded = it }
    }
    val featureInfo = remember(maxItems, darkTheme) {
        EmbeddedPhotoPickerFeatureInfo.Builder()
            .setMimeTypes(listOf("image/*", "video/*"))
            .setMaxSelectionLimit(maxItems.coerceIn(1, MediaStore.getPickImagesMaxLimit()))
            // 簡易表示のままスクロールさせる (上記)
            .setCollapsedModeScrollingEnabled(true)
            // ダーク / ライトはアプリ (設定のテーマ) に合わせて明示する (渡さないとダークの面にライトのピッカーが出た)
            .setThemeNightMode(if (darkTheme) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
            .build()
    }

    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = state.isOpen,
        onBackCompleted = { state.close() },
    )

    val density = LocalDensity.current
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val statusBarTop = WindowInsets.statusBars.getTop(density)
    val ime = WindowInsets.ime
    BoxWithConstraints(modifier.fillMaxSize()) {
        val maxHeight = constraints.maxHeight.toFloat()
        // 開いたときの高さのまま (開いている間にキーボードの高さを覚え直しても変えない)
        val compactHeight = remember(maxHeight) {
            val minHeight = with(density) { MinCompactHeight.toPx() }
            val keyboard = LastKeyboardHeight.px.toFloat().takeIf { it > 0f } ?: (maxHeight * DefaultHeightFraction)
            keyboard.coerceIn(minOf(minHeight, maxHeight * MaxHeightFraction), maxHeight * MaxHeightFraction)
        }
        val fullHeight = (maxHeight - statusBarTop).coerceAtLeast(compactHeight)
        SideEffect {
            state.compactHeight = compactHeight
            state.fullHeight = fullHeight
            state.spec = spec
        }
        val currentCompact by rememberUpdatedState(compactHeight)
        LaunchedEffect(state) {
            state.compactHeight = currentCompact
            // キーボードが出ていればその裏にすぐ出す (キーボードが引っ込むと現れ、投稿欄は動かない)
            val keyboardShown = ime.getBottom(density) >= currentCompact * 0.8f
            state.show(slide = !keyboardShown)
        }

        // 全体表示の後ろの覆い。押すと簡易表示に戻す
        if (state.tall) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = state.expansionFraction }
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = ScrimAlpha))
                    .then(
                        if (state.expanded) {
                            Modifier.pointerInput(state) { detectTapGestures { state.toggleExpanded() } }
                        } else {
                            Modifier
                        },
                    ),
            )
        }
        val height = if (state.tall) fullHeight else compactHeight
        val panelColor = MaterialTheme.colorScheme.surfaceContainerLow
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(with(density) { height.toDp() })
                // 大きさは変えずに位置だけ動かす (ピッカーの SurfaceView も描かれた位置に付いてくる)
                .graphicsLayer { translationY = height - (state.shown + state.expansion) }
                .background(panelColor, RoundedCornerShape(topStart = CornerRadius, topEnd = CornerRadius)),
        ) {
            PanelHandle(state)
            EmbeddedPhotoPicker(
                state = pickerState,
                embeddedPhotoPickerFeatureInfo = featureInfo,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            // ジェスチャーナビゲーションの持ち手にピッカーの下端 (Done 等) が重ならないように
            Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

/** 上端の持ち手。引き上げると全体表示、引き下げると簡易表示 → 閉じる。タップで全体表示 ⇔ 簡易表示。 */
@Composable
private fun PanelHandle(state: MediaPickerPanelState) {
    val description = stringResource(if (state.expanded) R.string.media_picker_collapse else R.string.media_picker_expand)
    Box(
        Modifier
            .fillMaxWidth()
            .height(HandleHeight)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
                onClick(label = description) { state.toggleExpanded(); true }
            }
            .draggable(
                state = state.dragState,
                orientation = Orientation.Vertical,
                onDragStopped = { velocity -> state.settle(velocity) },
            )
            .clickable(interactionSource = null, indication = null) { state.toggleExpanded() },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(width = 32.dp, height = 4.dp)
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), CircleShape),
        )
    }
}

private val HandleHeight = 24.dp
private val CornerRadius = 28.dp
private val MinCompactHeight = 240.dp
private const val DefaultHeightFraction = 0.4f
private const val MaxHeightFraction = 0.6f
private const val ScrimAlpha = 0.32f
