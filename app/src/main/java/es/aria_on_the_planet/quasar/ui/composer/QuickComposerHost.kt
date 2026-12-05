package es.aria_on_the_planet.quasar.ui.composer

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import es.aria_on_the_planet.quasar.domain.model.isEmpty
import es.aria_on_the_planet.quasar.domain.model.settings.ComposerEntry
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import es.aria_on_the_planet.quasar.ui.settings.LocalDisplaySettings
import kotlinx.coroutines.flow.first
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import es.aria_on_the_planet.quasar.ui.component.layout.LocalFloatingPanelInset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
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
import es.aria_on_the_planet.quasar.ui.component.media.MediaClick

/**
 * 画面の下にクイック投稿バーを浮かべ、ピルを引き上げたら同じ画面内でフルの投稿画面 ([ComposerScreen]) に広げる。
 * タイムラインとポスト画面で共通。下書きは [drafts] の今のもの (アカウントごとに 1 つ、両画面で共有)。
 *
 * [content] (後ろの一覧) は画面いっぱいに描き、[hazeState] の source にする (バーがぼかす)。最後の項目がバーに
 * 隠れないよう、一覧の下端の余白に [content] の引数 (バーの高さ + 上下の余白。ナビゲーションバーは含まない) を足す。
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
 * 設定 `DisplaySettings.composerEntry` が投稿ボタンなら、バーの代わりに右下に M3 の FAB (通常の大きさ) を出す
 * ([ComposerEntry.ButtonOpensBar]: 押すとバーが開き、下書きが空でフォーカスが外れたらボタンに戻る。下書きが残っている間は
 * バーのまま / [ComposerEntry.ButtonOpensFullScreen]: 押すとフル画面。下書きが残っていればボタンに印)。
 * [QuickPostBarState.requestInput] (返信・引用) もそれに合わせて、バーを開いてからフォーカス / フル画面を開く。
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
    content: @Composable (barSpace: Dp) -> Unit,
) {
    val session = drafts.current.collectAsStateWithLifecycle().value
    var expanded by rememberSaveable { mutableStateOf(false) }
    var barHeight by remember { mutableStateOf(0.dp) }
    // 下端に置くもの (システムのナビゲーションバーの分を含む) の高さ。無ければ 0
    var bottomBarHeight by remember { mutableStateOf(0.dp) }
    val systemBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // バーを乗せる下端: キーボードと、下端に置くもの (無ければシステムのナビゲーションバー) の高い方
    val bottomInsets = WindowInsets.ime.union(
        if (bottomBar != null) WindowInsets(bottom = bottomBarHeight) else WindowInsets.navigationBars,
    )
    val bottomBarSpace = if (bottomBar != null) (bottomBarHeight - systemBottom).coerceAtLeast(0.dp) else 0.dp
    val density = LocalDensity.current
    // 下端に置くものを引っ込めた割合 (0 = 出ている、1 = 自分の高さ分下へずらして画面の外)。描くとき (graphicsLayer) に読む
    val bottomBarHiddenFraction = animateFloatAsState(
        if (bottomBar != null && bottomBarHidden) 1f else 0f,
        MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "bottomBarHidden",
    )
    val ime = WindowInsets.ime
    // 引っ込めたときにバー (と覆い) を下げる量 (px): 乗せる下端が「キーボードとナビゲーションバーの高い方」から
    // 「キーボードとシステムのナビゲーションバーの高い方」に変わる分
    val barShift: Density.() -> Float = {
        val imeBottom = ime.getBottom(this).toFloat()
        val shift = maxOf(imeBottom, bottomBarHeight.toPx()) - maxOf(imeBottom, systemBottom.toPx())
        shift.coerceAtLeast(0f) * bottomBarHiddenFraction.value
    }

    // 投稿の入口 (設定)。投稿ボタンからバーを開いているか ([ComposerEntry.ButtonOpensBar])
    val entry = LocalDisplaySettings.current.composerEntry
    var barOpen by rememberSaveable { mutableStateOf(false) }
    // 下書きが空か (自動で入れた宛先だけなら空と同じ。バーの「空」と同じ判定)
    val draftEmpty: State<Boolean> = if (session != null) {
        remember(session) { derivedStateOf { session.composer.toDraft().isEmpty || session.composer.isUntouched() } }
    } else {
        remember { mutableStateOf(true) }
    }
    val showBar = session != null && when (entry) {
        ComposerEntry.Bar -> true
        ComposerEntry.ButtonOpensBar -> barOpen || !draftEmpty.value
        ComposerEntry.ButtonOpensFullScreen -> false
    }
    // 返信・引用・投稿ボタンで書き始めるときの行き先
    SideEffect {
        barState.inputHandler = when (entry) {
            ComposerEntry.Bar -> null
            ComposerEntry.ButtonOpensBar -> {
                {
                    barOpen = true
                    // バーが出たら (まだなら出てから) フォーカスする
                    barState.focusText()
                }
            }
            ComposerEntry.ButtonOpensFullScreen -> { { expanded = true } }
        }
    }
    DisposableEffect(barState) { onDispose { barState.inputHandler = null } }
    // 投稿ボタンから開いたバーは、フォーカスが外れて下書きが空になったらボタンに戻す。開いた直後はまだフォーカスが来ていない
    // ので、来るまで ([BarFocusWaitMillis] まで) は待つ。来なかった (一瞬で外れた等) ときに開いたまま残らないよう、待つのは
    // その時間まで
    LaunchedEffect(barOpen, entry, barState) {
        if (entry != ComposerEntry.ButtonOpensBar || !barOpen) return@LaunchedEffect
        withTimeoutOrNull(BarFocusWaitMillis) { snapshotFlow { barState.focused }.first { it } }
        snapshotFlow { !barState.focused && draftEmpty.value }.first { it }
        barOpen = false
    }

    // 投稿ボタンから開いた (空の) バーは「戻る」でボタンに戻す。フォーカスが来る前に押された「戻る」が画面を閉じないように
    // (フォーカスがあればバーが先に受けてフォーカスを外し、空ならそのままボタンに戻る)
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = entry == ComposerEntry.ButtonOpensBar && barOpen && draftEmpty.value && !expanded,
        onBackCompleted = { barOpen = false },
    )

    LaunchedEffect(drafts) {
        drafts.published.collect {
            expanded = false
            barOpen = false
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

    Box(modifier.fillMaxSize()) {
        content((if (session != null) barHeight + BarMargin * 2 else 0.dp) + bottomBarSpace)
        if (showBar) {
            // バーの下 (余白・ナビゲーションバー) と左右の余白は一覧が見えていても押させない。指が少しずれただけで
            // 後ろのポストが開く・スクロールするのを防ぐ。バーより上 (スナックバー・その上の余白) は覆わない
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(end = LocalFloatingPanelInset.current)
                    .widthIn(max = BarMaxWidth)
                    .fillMaxWidth()
                    .graphicsLayer { translationY = barShift() }
                    .blockPointerInput(),
            ) {
                Spacer(Modifier.height(barHeight + BarMargin))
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
                .padding(end = LocalFloatingPanelInset.current)
                // 幅の広い画面 (タブレット) では全幅に伸ばさず中央に置く
                .widthIn(max = BarMaxWidth)
                .fillMaxWidth()
                .graphicsLayer { translationY = barShift() }
                // キーボードが出ているときはその上に乗せる
                .windowInsetsPadding(bottomInsets)
                .padding(horizontal = BarMargin, vertical = BarMargin),
        ) {
            SnackbarHost(snackbarHostState)
            if (session != null) {
                ComposerEntryArea(
                    entry = entry,
                    showBar = showBar,
                    draftEmpty = draftEmpty.value,
                    onButtonClick = barState::requestInput,
                    modifier = Modifier.onSizeChanged { barHeight = with(density) { it.height.toDp() } },
                ) {
                    QuickPostBar(
                        session = session,
                        hazeState = hazeState,
                        onExpand = { expanded = true },
                        snackbarHostState = snackbarHostState,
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
}

/**
 * クイック投稿バー ([bar]) か投稿ボタン (FAB) を出す所。[showBar] でバーを出し入れし、[entry] が投稿ボタンならバーを出していない
 * 間はボタンを右下に出す。大きさは出しているもの (一覧の下端の余白に使う)。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ComposerEntryArea(
    entry: ComposerEntry,
    showBar: Boolean,
    draftEmpty: Boolean,
    onButtonClick: () -> Unit,
    modifier: Modifier = Modifier,
    bar: @Composable () -> Unit,
) {
    Box(modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = showBar,
            enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut(),
        ) {
            bar()
        }
        if (entry != ComposerEntry.Bar) {
            FloatingActionButton(
                onClick = onButtonClick,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    // M3 の FAB の画面の端からの余白 (16dp) に合わせる (外側の余白は BarMargin)
                    .padding(end = FabMargin - BarMargin, bottom = FabMargin - BarMargin)
                    .animateFloatingActionButton(visible = !showBar, alignment = Alignment.BottomEnd),
            ) {
                // フル画面を開く方では、書きかけの下書きがあれば印を付ける
                BadgedBox(badge = { if (entry == ComposerEntry.ButtonOpensFullScreen && !draftEmpty) Badge() }) {
                    Icon(Symbols.Outlined.Edit, contentDescription = stringResource(R.string.compose))
                }
            }
        }
    }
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

/** 投稿ボタンから開いたバーにフォーカスが来るのを待つ上限 (ms)。 */
private const val BarFocusWaitMillis = 1_000L
private val BarMaxWidth = 640.dp
