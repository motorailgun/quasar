package es.aria_on_the_planet.quasar.ui.component.composer

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.domain.model.settings.MediaPickerType
import es.aria_on_the_planet.quasar.ui.component.layout.LocalKeyboardHeight
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** [MediaPickerPanel] の止まる位置。 */
internal enum class MediaPickerPanelValue { Hidden, Compact, Expanded }

/**
 * [MediaPickerPanel] の開閉と位置。位置は [AnchoredDraggableState] (M3 のシートと同じ仕組み) が持つ。
 *
 * パネルはキーボードの代わりに画面の下端に出る。下端から見えている高さ ([insets] の bottom) は、投稿欄が
 * `WindowInsets.ime` と合わせて避ける (キーボードと同じく投稿欄を持ち上げる)。引き上げて全体表示にした分は含めない
 * (投稿欄はパネルに覆われる)。
 */
@Stable
class MediaPickerPanelState(private val scope: CoroutineScope) {
    /** 開いているか (閉じるアニメーションの間も `true`)。 */
    var isOpen by mutableStateOf(false)
        private set

    /** 位置 = 全体表示の上端から下へずれた量 (px)。開くたびに作り直す (前の位置・動きを引き継がない)。 */
    internal var anchored by mutableStateOf(AnchoredDraggableState(MediaPickerPanelValue.Hidden))
        private set

    /** パネルを置く所の下で、親がもう避けている高さ (px。詳細のパネルのカードの下の余白等)。 */
    internal var consumedBottom by mutableIntStateOf(0)

    /** 全体表示・簡易表示の高さ (px)。測るまでは 0。 */
    internal val fullHeight: Float get() = positionOf(MediaPickerPanelValue.Hidden)
    internal val compactHeight: Float get() = fullHeight - positionOf(MediaPickerPanelValue.Compact)

    /** 下端から見えている高さ (px)。毎フレーム変わるので、レイアウト・描画の段階で読む。 */
    internal val visibleHeight: Float
        get() = anchored.offset.let { if (it.isNaN()) 0f else (fullHeight - it).coerceAtLeast(0f) }

    /** 全体表示 (タブ・Done 付き) か。動き始めに切り替わる (動いている間に中身が並び替わる)。 */
    internal val expanded by derivedStateOf { anchored.targetValue == MediaPickerPanelValue.Expanded }

    /**
     * ピッカーを全体の高さで置いているか。簡易表示より引き上げている間だけで、その間は位置だけを動かす (大きさを変えるたびに
     * ピッカーのプロセスが描き直すので、毎フレームは変えない)。
     */
    internal val tall by derivedStateOf { visibleHeight > compactHeight + 0.5f }

    /** 全体表示へ引き上げた割合 (0〜1)。後ろの覆いの濃さ。 */
    internal val expansionFraction: Float
        get() {
            val range = fullHeight - compactHeight
            return if (range > 0f) ((visibleHeight - compactHeight) / range).coerceIn(0f, 1f) else 0f
        }

    /**
     * 下端でパネルが占めている高さ。投稿欄の配置で `WindowInsets.ime` と合わせる。インセットは画面の下端から測るもので、
     * 避ける側は親が避けた分を引くので、その分を足しておく。
     */
    val insets: WindowInsets = object : WindowInsets {
        override fun getLeft(density: Density, layoutDirection: LayoutDirection) = 0
        override fun getTop(density: Density) = 0
        override fun getRight(density: Density, layoutDirection: LayoutDirection) = 0
        override fun getBottom(density: Density): Int {
            if (!isOpen) return 0
            val height = minOf(visibleHeight, compactHeight).roundToInt()
            return if (height > 0) height + consumedBottom else 0
        }
    }

    /** 開く。高さが決まったら [MediaPickerPanel] が出す。 */
    fun open() {
        if (isOpen) return
        anchored = AnchoredDraggableState(MediaPickerPanelValue.Hidden)
        isOpen = true
    }

    /**
     * 閉じる。[animate] なら下へ引っ込めてから ([MediaPickerPanel] が見えなくなったところで閉じる)、そうでなければすぐ
     * (キーボードと入れ替わったとき・画面に覆われたとき)。
     */
    fun close(animate: Boolean = true) {
        if (!isOpen) return
        if (animate) moveTo(MediaPickerPanelValue.Hidden) else isOpen = false
    }

    /** 全体表示 ⇔ 簡易表示 (持ち手・覆いのタップ)。 */
    internal fun toggleExpanded() =
        moveTo(if (expanded) MediaPickerPanelValue.Compact else MediaPickerPanelValue.Expanded)

    private fun moveTo(value: MediaPickerPanelValue) {
        scope.launch { anchored.animateTo(value, PanelSpec) }
    }

    private fun positionOf(value: MediaPickerPanelValue): Float =
        anchored.anchors.positionOf(value).let { if (it.isNaN()) 0f else it }
}

/**
 * メディアのピッカー ([EmbeddedMediaPicker]) を載せる、キーボードの代わりに画面の下端に出るパネル (種類
 * [MediaPickerType.Embedded])。投稿欄は [MediaPickerPanelState.insets] でパネルの上に乗るので、選びながら投稿欄 (添付の並び) が
 * 見える。開いている間だけ、親いっぱいに置く (パネル自体は下端に寄せて描く)。
 *
 * 高さは最後に出たキーボードの高さ ([LocalKeyboardHeight]。まだ分からなければ画面の 40%)。キーボードが出ていれば
 * その裏にすぐ出し (キーボードが引っ込むと現れる)、出ていなければ下から伸ばす。上端の持ち手を引き上げる (またはタップ) と
 * ピッカーも全体表示になり、画面を覆う。簡易表示から引き下げると閉じる。「戻る」・キーボードが出たときも閉じる。
 *
 * ピッカーは簡易表示のままスクロールさせる (`collapsedModeScrolling`)。全体表示でグリッドが先頭にあるときの下向きのスワイプは
 * 設定に関わらずこちらに渡されるが、受けない (持ち手で操作する)。
 *
 * M3 のシート (`BottomSheetScaffold`) を使わないのは、シートが全体の高さのまま位置だけをずらすため、簡易表示でピッカーの
 * 下側 (グリッドの末尾) が画面の外に出て見られないから。
 *
 * @param picker 中身。引数は全体表示にするか。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaPickerPanel(
    state: MediaPickerPanelState,
    modifier: Modifier = Modifier,
    picker: @Composable (expanded: Boolean) -> Unit,
) {
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = state.isOpen,
        onBackCompleted = { state.close() },
    )
    CloseWhenKeyboardShown(state)

    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val keyboardHeight = LocalKeyboardHeight.current
    var consumed by remember { mutableStateOf(WindowInsets(0)) }
    BoxWithConstraints(modifier.fillMaxSize().onConsumedWindowInsetsChanged { consumed = it }) {
        val maxHeight = constraints.maxHeight.toFloat()
        val consumedBottom = consumed.getBottom(density)
        // 開いたときの高さのまま (開いている間にキーボードの高さを覚え直しても変えない)
        val compactHeight = remember(maxHeight, consumedBottom) {
            val limit = maxHeight * MaxHeightFraction
            // キーボードの高さは画面の下端から。ここの下端 (親が避けた後) からの高さにする
            val keyboard = (keyboardHeight.px - consumedBottom).toFloat().takeIf { it > 0f }
            (keyboard ?: (maxHeight * DefaultHeightFraction)).coerceIn(minOf(with(density) { MinCompactHeight.toPx() }, limit), limit)
        }
        val statusBarTop = WindowInsets.statusBars.exclude(consumed).getTop(density)
        val fullHeight = (maxHeight - statusBarTop).coerceAtLeast(compactHeight)
        val anchored = state.anchored
        SideEffect {
            state.consumedBottom = consumedBottom
            anchored.updateAnchors(
                DraggableAnchors {
                    MediaPickerPanelValue.Expanded at 0f
                    MediaPickerPanelValue.Compact at fullHeight - compactHeight
                    MediaPickerPanelValue.Hidden at fullHeight
                },
                newTarget = anchored.targetValue,
            )
        }
        LaunchedEffect(anchored) {
            // キーボードが出ていればその裏にすぐ出す (キーボードが引っ込むと現れ、投稿欄は動かない)
            if (ime.getBottom(density) - state.consumedBottom >= state.compactHeight * 0.8f) {
                anchored.snapTo(MediaPickerPanelValue.Compact)
            } else {
                anchored.animateTo(MediaPickerPanelValue.Compact, PanelSpec)
            }
        }
        // 引き下げた・引っ込めた: 一度見えてから見えなくなったら閉じる
        LaunchedEffect(anchored) {
            snapshotFlow { state.visibleHeight > 0f }.dropWhile { !it }.first { !it }
            state.close(animate = false)
        }

        // 全体表示の後ろの覆い。押すと簡易表示に戻す
        if (state.tall) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = state.expansionFraction }
                    .background(BottomSheetDefaults.ScrimColor)
                    .pointerInput(state) { detectTapGestures { if (state.expanded) state.toggleExpanded() } },
            )
        }
        val height = if (state.tall) fullHeight else compactHeight
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(with(density) { height.toDp() })
                // 大きさは変えずに位置だけ動かす (ピッカーの SurfaceView も描かれた位置に付いてくる)
                .graphicsLayer { translationY = (height - state.visibleHeight).coerceAtLeast(0f) }
                .background(BottomSheetDefaults.ContainerColor, BottomSheetDefaults.ExpandedShape),
        ) {
            PanelHandle(state)
            Box(Modifier.fillMaxWidth().weight(1f)) { picker(state.expanded) }
            // ジェスチャーナビゲーションの持ち手にピッカーの下端 (Done 等) が重ならないように
            Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

/**
 * 開いている間にキーボードが出たら (本文欄のタップ等)、出し終えたところでパネルを閉じる。高さは揃えてあるので投稿欄は
 * 動かない (出し始めに閉じると投稿欄が一度下がる)。開いたときに引っ込んでいく途中のキーボードでは閉じない。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CloseWhenKeyboardShown(state: MediaPickerPanelState) {
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val imeTarget = WindowInsets.imeAnimationTarget
    LaunchedEffect(state, density) {
        snapshotFlow { imeTarget.getBottom(density) }.first { it == 0 }
        snapshotFlow { ime.getBottom(density) to imeTarget.getBottom(density) }
            .first { (current, target) -> target > 0 && current == target }
        state.close(animate = false)
    }
}

/** 上端の持ち手。引き上げると全体表示、引き下げると簡易表示 → 閉じる。タップで全体表示 ⇔ 簡易表示。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PanelHandle(state: MediaPickerPanelState) {
    Box(
        Modifier
            .fillMaxWidth()
            .anchoredDraggable(
                state = state.anchored,
                orientation = Orientation.Vertical,
                flingBehavior = AnchoredDraggableDefaults.flingBehavior(state.anchored, animationSpec = PanelSpec),
            )
            .clickable(
                interactionSource = null,
                indication = null,
                onClickLabel = stringResource(if (state.expanded) R.string.media_picker_collapse else R.string.media_picker_expand),
                role = Role.Button,
                onClick = state::toggleExpanded,
            ),
        contentAlignment = Alignment.Center,
    ) {
        BottomSheetDefaults.DragHandle()
    }
}

/** 弾まないばね。行き過ぎると、簡易表示に止まるときに一瞬だけ全体の高さになってピッカーが描き直す。 */
private val PanelSpec: AnimationSpec<Float> = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)
private val MinCompactHeight = 240.dp
private const val DefaultHeightFraction = 0.4f
private const val MaxHeightFraction = 0.6f
