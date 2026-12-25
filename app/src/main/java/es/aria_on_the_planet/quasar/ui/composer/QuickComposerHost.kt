package es.aria_on_the_planet.quasar.ui.composer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.animateFloatingActionButton
import es.aria_on_the_planet.quasar.domain.model.settings.ComposerEntry
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import es.aria_on_the_planet.quasar.ui.settings.LocalDisplaySettings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import es.aria_on_the_planet.quasar.ui.component.layout.LocalFloatingPanelInset
import es.aria_on_the_planet.quasar.ui.component.layout.floatingPanelInsetPadding
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.HazeState
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.ui.component.composer.MentionSearch
import es.aria_on_the_planet.quasar.ui.component.layout.ForegroundScope
import es.aria_on_the_planet.quasar.ui.component.media.MediaClick

/**
 * 画面の下にクイック投稿バーを浮かべ、ピルを引き上げたら同じ画面内でフルの投稿画面 ([ComposerScreen]) に広げる。
 * タイムラインとポスト画面で共通。下書きは [drafts] の今のもの (アカウントごとに 1 つ、両画面で共有)。
 *
 * [content] (後ろの一覧) は画面いっぱいに描き、[hazeState] の source にする (バーがぼかす)。最後の項目がバーに
 * 隠れないよう、一覧の下端の余白に [content] の引数 (バーの高さ + 上下の余白。ナビゲーションバーは含まない) を足す。
 * 引数は高さを返す関数で、バーの伸び縮み・ピルのドラッグの間は毎フレーム変わるので、コンポジションでは呼ばず、測る段階で
 * 読む ([es.aria_on_the_planet.quasar.ui.component.layout.DeferredPaddingValues] を一覧の `contentPadding` にする)。
 *
 * 投稿できたら ([DraftStore.published]) フル画面を閉じる。送信エラーはフル画面を開いていなければ
 * [snackbarHostState] (バーの上) に出す。
 *
 * [mentionSearch] は `@user` の補完の候補を引く口。`null` なら下書きのサーバに問い合わせる (ギャラリーが差し替える)。
 *
 * [bottomBar] は画面の下端に置くもの (タイムラインのナビゲーションバー)。システムのナビゲーションバーの分は自分で
 * 取る (裏まで描く) 前提で、バーはその上 (キーボードが出ていればキーボードの上) に乗る。[content] の引数にはその高さ
 * (システムのナビゲーションバーを除いた分) も足す。フル画面はこれも覆う。
 *
 * [bottomBarHidden] なら [bottomBar] を下へ引っ込め (自分の高さ分ずらす。大きさは変えない)、バーもその分下がって
 * システムのナビゲーションバーの上に乗る (キーボードが出ていればキーボードの上のまま)。[content] の引数は変えない
 * (一覧の下端の余白が変わって一覧が動かないように)。
 *
 * 設定 `DisplaySettings.composerEntry` が投稿ボタンなら、バーの代わりに右下に M3 の FAB (通常の大きさ) を出す。バーを出すか・
 * ボタンを出すか・[QuickPostBarState.requestInput] (返信・引用) をどこへ送るかは [ComposerEntryState] が決める。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun QuickComposerHost(
    drafts: DraftStore,
    hazeState: HazeState,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    barState: QuickPostBarState = rememberQuickPostBarState(),
    onMediaClick: (MediaClick) -> Unit = {},
    mentionSearch: MentionSearch? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    bottomBarHidden: Boolean = false,
    content: @Composable (barSpace: () -> Dp) -> Unit,
) {
    val session = drafts.current.collectAsStateWithLifecycle().value
    var expanded by rememberSaveable { mutableStateOf(false) }
    var barHeight by remember { mutableStateOf(0.dp) }
    // 下端に置くもの (システムのナビゲーションバーの分を含む) の高さ。無ければ 0
    var bottomBarHeight by remember { mutableStateOf(0.dp) }
    val systemBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // メディアのピッカー。キーボードの代わりに下端に出るものなら、バーはキーボードと同じくその上に乗る
    val mediaPicker = if (session != null) rememberMediaPicker(session, snackbarHostState) else null
    // 下端のキーボード (またはピッカー)
    val ime = WindowInsets.ime.union(mediaPicker?.bottomInsets ?: WindowInsets(0))
    // バーを乗せる下端: キーボード (ピッカー) と、下端に置くもの (無ければシステムのナビゲーションバー) の高い方
    val bottomInsets = ime.union(
        if (bottomBar != null) WindowInsets(bottom = bottomBarHeight) else WindowInsets.navigationBars,
    )
    val density = LocalDensity.current
    // 下端に置くものを引っ込めた割合 (0 = 出ている、1 = 自分の高さ分下へずらして画面の外)。描くとき (graphicsLayer) に読む
    val bottomBarHiddenFraction = animateFloatAsState(
        if (bottomBar != null && bottomBarHidden) 1f else 0f,
        MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "bottomBarHidden",
    )
    // 引っ込めたときにバー (と覆い) を下げる量 (px): 乗せる下端が「キーボードとナビゲーションバーの高い方」から
    // 「キーボードとシステムのナビゲーションバーの高い方」に変わる分
    val barShift: Density.() -> Float = {
        val imeBottom = ime.getBottom(this).toFloat()
        val shift = maxOf(imeBottom, bottomBarHeight.toPx()) - maxOf(imeBottom, systemBottom.toPx())
        shift.coerceAtLeast(0f) * bottomBarHiddenFraction.value
    }

    // 投稿の入口 (設定): バー / 投稿ボタン、書き始めの行き先
    val entryState = rememberComposerEntryState(
        entry = LocalDisplaySettings.current.composerEntry,
        session = session,
        barState = barState,
        fullScreenOpen = expanded,
        onOpenFullScreen = { expanded = true },
    )

    LaunchedEffect(drafts) {
        drafts.published.collect {
            expanded = false
            entryState.closeBar()
        }
    }
    if (session != null) {
        val draftState by session.state.collectAsStateWithLifecycle()
        // フル画面は自分のスナックバーに出す
        val postError = draftState.error?.takeUnless { expanded }
            ?.let { stringResource(R.string.composer_post_failed, it) }
        LaunchedEffect(postError) {
            if (postError != null) {
                snackbarHostState.showSnackbar(postError)
                session.errorShown()
            }
        }
    }

    // 一覧の下端の余白。バーの高さはアニメーションの間毎フレーム変わるので、読むのは測る段階 (一覧の contentPadding) だけ
    val hasBar by rememberUpdatedState(session != null)
    val hasBottomBar by rememberUpdatedState(bottomBar != null)
    val currentSystemBottom by rememberUpdatedState(systemBottom)
    val barSpace: () -> Dp = remember {
        {
            val bar = if (hasBar) barHeight + BarMargin * 2 else 0.dp
            val bottomBarSpace = if (hasBottomBar) (bottomBarHeight - currentSystemBottom).coerceAtLeast(0.dp) else 0.dp
            bar + bottomBarSpace
        }
    }

    val panelInset = LocalFloatingPanelInset.current
    Box(modifier.fillMaxSize()) {
        content(barSpace)
        if (entryState.showBar) {
            // バーの下 (余白・ナビゲーションバー) と左右の余白は一覧が見えていても押させない。指が少しずれただけで
            // 後ろのポストが開く・スクロールするのを防ぐ。バーより上 (スナックバー・その上の余白) は覆わない
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .floatingPanelInsetPadding(panelInset)
                    .widthIn(max = BarMaxWidth)
                    .fillMaxWidth()
                    .graphicsLayer { translationY = barShift() }
                    .blockPointerInput(),
            ) {
                Spacer(Modifier.deferredHeight { (barHeight + BarMargin).roundToPx() })
                Spacer(Modifier.windowInsetsBottomHeight(bottomInsets))
            }
        }
        // 覆い (上) より後に置いて、タップを受けられるようにする。キーボードが出ている間はその裏に隠れる
        if (bottomBar != null) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { bottomBarHeight = with(density) { it.height.toDp() } }
                    .graphicsLayer { translationY = size.height * bottomBarHiddenFraction.value },
            ) {
                bottomBar()
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                // 右側を詳細のパネルが覆っている間は、覆われていない所の中央に寄せる
                .floatingPanelInsetPadding(panelInset)
                // 幅の広い画面 (タブレット) では全幅に伸ばさず中央に置く
                .widthIn(max = BarMaxWidth)
                .fillMaxWidth()
                .graphicsLayer { translationY = barShift() }
                // キーボードが出ているときはその上に乗せる
                .windowInsetsPadding(bottomInsets)
                .padding(horizontal = BarMargin, vertical = BarMargin),
        ) {
            SnackbarHost(snackbarHostState)
            if (session != null && mediaPicker != null) {
                ComposerEntryArea(
                    state = entryState,
                    modifier = Modifier.onSizeChanged { barHeight = with(density) { it.height.toDp() } },
                ) {
                    QuickPostBar(
                        session = session,
                        hazeState = hazeState,
                        onExpand = { expanded = true },
                        mediaPicker = mediaPicker,
                        barState = barState,
                        onMediaClick = onMediaClick,
                        mentionSearch = mentionSearch ?: session::searchMentions,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // バーが下から伸びるようにフルの投稿画面を出す (下書きは共有、閉じるとバーに戻る)
        AnimatedVisibility(
            visible = expanded && session != null,
            enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut(),
        ) {
            session?.let {
                ForegroundScope(transition.targetState == EnterExitState.Visible) {
                    ComposerScreen(
                        session = it,
                        onClose = { expanded = false },
                        onFinish = {
                            expanded = false
                            drafts.finish()
                        },
                        keepDraftOnClose = true,
                        mentionSearch = mentionSearch ?: it::searchMentions,
                    )
                }
            }
        }
        // バーのメディアのピッカー (下端に置くもの・バーの下の覆いより上)。フル画面はバーを覆う
        ForegroundScope(!expanded) { mediaPicker?.Content() }
    }
}

/**
 * クイック投稿バー ([bar]) か投稿ボタン (FAB) を出す所。どちらを出すかは [state]。大きさは出しているもの (一覧の下端の余白に使う)。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ComposerEntryArea(
    state: ComposerEntryState,
    modifier: Modifier = Modifier,
    bar: @Composable () -> Unit,
) {
    Box(modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = state.showBar,
            enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut(),
        ) {
            bar()
        }
        if (state.entry != ComposerEntry.Bar) {
            FloatingActionButton(
                onClick = state::startInput,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    // M3 の FAB の画面の端からの余白 (16dp) に合わせる (外側の余白は BarMargin)
                    .padding(end = FabMargin - BarMargin, bottom = FabMargin - BarMargin)
                    .animateFloatingActionButton(visible = state.showButton, alignment = Alignment.BottomEnd),
            ) {
                // フル画面を開く方では、書きかけの下書きがあれば印を付ける
                BadgedBox(badge = { if (state.showDraftBadge) Badge() }) {
                    Icon(Symbols.Outlined.Edit, contentDescription = stringResource(R.string.compose))
                }
            }
        }
    }
}

/** 高さを測る段階で [height] (px) にする (毎フレーム変わる高さでも組み立て直しにならない)。 */
private fun Modifier.deferredHeight(height: Density.() -> Int): Modifier = layout { measurable, constraints ->
    val h = height().coerceIn(constraints.minHeight, constraints.maxHeight)
    val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
    layout(placeable.width, h) { placeable.place(0, 0) }
}

/** 触れても何も起きない領域にする (後ろの兄弟には届かず、親にも消費済みで渡す)。 */
private fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        do {
            val event = awaitPointerEvent()
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}

private val BarMargin = 12.dp
private val FabMargin = 16.dp

private val BarMaxWidth = 640.dp
