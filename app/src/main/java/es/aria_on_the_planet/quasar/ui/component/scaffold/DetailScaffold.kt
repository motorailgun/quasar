package es.aria_on_the_planet.quasar.ui.component.scaffold

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.size
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import es.aria_on_the_planet.quasar.ui.component.player.MediaOverlayColors
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.aria_on_the_planet.quasar.ui.feed.LoadError
import es.aria_on_the_planet.quasar.domain.model.CustomEmoji
import es.aria_on_the_planet.quasar.ui.component.text.EmojiText
import es.aria_on_the_planet.quasar.ui.component.list.LoadErrorMessage

/**
 * 詳細画面 (プロフィール・ポスト等) 共通の骨組み。
 * 戻るボタン付きのトップバー (M3 のタイトル + サブタイトル) と pull-to-refresh を持ち、[listState] の先頭から
 * [revealTitleAfterIndex] 番目のアイテムが画面外に出たら、タイトル・サブタイトルを [revealedTitle] / [revealedSubtitle] に切り替える。
 *
 * @param title 通常時のタイトル。
 * @param subtitle 通常時のサブタイトル。`null` なら出さない (タイトルだけ)。
 * @param revealedTitle スクロール後のタイトル。`null` なら切り替えない (常に [title] / [subtitle])。
 * @param revealedSubtitle スクロール後のサブタイトル。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScaffold(
    onBack: () -> Unit,
    listState: LazyListState,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    revealTitleAfterIndex: Int = 0,
    title: @Composable () -> Unit = {},
    subtitle: (@Composable () -> Unit)? = null,
    revealedTitle: (@Composable () -> Unit)? = null,
    revealedSubtitle: (@Composable () -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val revealIndex by rememberUpdatedState(revealTitleAfterIndex)
    val scrolledPast by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex > revealIndex }
    }
    DetailScaffold(
        onBack = onBack,
        titleRevealed = scrolledPast,
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
        title = title,
        subtitle = subtitle,
        revealedTitle = revealedTitle,
        revealedSubtitle = revealedSubtitle,
        content = content,
    )
}

/**
 * [DetailScaffold] の、タイトルを切り替えるかを呼び出し側が決める版 (一覧が 1 本ではない画面向け)。
 *
 * @param titleRevealed `true` なら [revealedTitle] / [revealedSubtitle] を出す。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DetailScaffold(
    onBack: () -> Unit,
    titleRevealed: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit = {},
    subtitle: (@Composable () -> Unit)? = null,
    revealedTitle: (@Composable () -> Unit)? = null,
    revealedSubtitle: (@Composable () -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val showRevealed = revealedTitle != null && titleRevealed

    Scaffold(
        modifier = modifier,
        topBar = {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(backIcon(), backLabel())
                }
            },
            title = {
                SwitchingTitle(showRevealed, label = "detailTitle") { revealed ->
                    if (revealed) revealedTitle?.invoke() else title()
                }
            },
            subtitle = {
                SwitchingTitle(showRevealed, label = "detailSubtitle") { revealed ->
                    if (revealed) revealedSubtitle?.invoke() else subtitle?.invoke()
                }
            },
        )
        },
    ) { padding ->
        DetailRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            content = content,
        )
    }
}

/**
 * [DetailScaffold] の、トップバーを中身の上に重ねる版 (タイトル・サブタイトルはスクロール後の [revealedTitle] / [revealedSubtitle] だけ) (プロフィールのヘッダ画像をバーの裏まで描く用)。
 * 中身は画面の上端 (ステータスバーの裏) から描き、バーの面の濃さは [barAlpha] (0 = 透明、1 = 不透明。引数はバーの高さ (px)。
 * 描画時に読む) で決める。
 * 透明な間は戻るボタンに丸い下地 ([MediaOverlayColors]) を敷き、画像の上でも読めるようにする。
 *
 * @param actions バーの右端。引数はバーの濃さ ([OverlayBarIconButton] に渡すと戻るボタンと同じ見た目になる)。
 * @param content 引数はバーの高さ (ステータスバー込み)。中身はこの分を上端の余白・畳み切ったときの位置に使う。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OverlayDetailScaffold(
    onBack: () -> Unit,
    titleRevealed: Boolean,
    barAlpha: (barHeightPx: Float) -> Float,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    revealedTitle: (@Composable () -> Unit)? = null,
    revealedSubtitle: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.(barAlpha: () -> Float) -> Unit = {},
    content: @Composable BoxScope.(barHeight: Dp) -> Unit,
) {
    // バーの高さ (px)。面・戻るボタンの濃さを描画時に決めるのに使う (レイアウトには Scaffold の余白を使う)
    var barHeightPx by remember { mutableFloatStateOf(0f) }
    val alpha = { barAlpha(barHeightPx) }
    val surface = MaterialTheme.colorScheme.surface
    val showRevealed = revealedTitle != null && titleRevealed
    // 中身は Scaffold の余白を当てずに全面へ描き、トップバーはその上に重なる
    Scaffold(
        modifier = modifier,
        topBar = {
                TopAppBar(
                    modifier = Modifier
                        .onSizeChanged { barHeightPx = it.height.toFloat() }
                        .drawBehind { drawRect(surface.copy(alpha = alpha())) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                    navigationIcon = {
                        OverlayBarIconButton(backIcon(), backLabel(), alpha, onBack)
                    },
                    actions = { actions(alpha) },
                    title = {
                        SwitchingTitle(showRevealed, label = "detailTitle") { revealed ->
                            if (revealed) revealedTitle?.invoke()
                        }
                    },
                    subtitle = {
                        SwitchingTitle(showRevealed, label = "detailSubtitle") { revealed ->
                            if (revealed) revealedSubtitle?.invoke()
                        }
                    },
                )
        },
    ) { padding ->
        val barHeight = padding.calculateTopPadding()
        DetailRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
            indicatorTopPadding = barHeight,
        ) {
            content(barHeight)
        }
    }
}

/**
 * [OverlayDetailScaffold] のバーのボタン。バーが透明 ([barAlpha] が 0) な間は丸い下地 ([MediaOverlayColors]) を敷き、
 * 不透明になるにつれて下地を消して色を通常のアイコンへ寄せる。
 */
@Composable
fun OverlayBarIconButton(
    icon: ImageVector,
    contentDescription: String?,
    barAlpha: () -> Float,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        val onSurface = MaterialTheme.colorScheme.onSurface
        Box(
            Modifier
                .size(36.dp)
                .drawBehind {
                    drawCircle(MediaOverlayColors.Scrim.copy(alpha = MediaOverlayColors.Scrim.alpha * (1f - barAlpha())))
                },
            contentAlignment = Alignment.Center,
        ) {
            // 色は描画時に混ぜる (スクロールのたびに組み直さない)
            Icon(
                icon,
                contentDescription,
                modifier = Modifier
                    // SrcIn をアイコンの形だけに効かせるため、先に別のレイヤに描く
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            lerp(MediaOverlayColors.Content, onSurface, barAlpha()),
                            blendMode = BlendMode.SrcIn,
                        )
                    },
            )
        }
    }
}

/** 詳細画面の pull-to-refresh (Expressive の LoadingIndicator)。トップバーの下にタブ等を挟む画面でも使う。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DetailRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    indicatorTopPadding: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val pullState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = pullState,
                isRefreshing = isRefreshing,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = indicatorTopPadding),
            )
        },
        content = content,
    )
}

/**
 * トップバーのタイトルに出す表示名 (カスタム絵文字入り・1 行で省略)。文字の大きさ・色はトップバーのタイトルの既定に任せる。
 * 補足 (@acct・件数等) はトップバーの `subtitle` に渡す。
 */
@Composable
fun DetailTitleName(name: String, emojis: List<CustomEmoji>) {
    EmojiText(text = name, emojis = emojis, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/**
 * トップバーのタイトル・サブタイトルの欄の中身を、[revealed] に応じてフェードで切り替える。欄の高さも追従する
 * (サブタイトルが出るとタイトルが上へ滑る)。
 */
@Composable
private fun SwitchingTitle(revealed: Boolean, label: String, content: @Composable (revealed: Boolean) -> Unit) {
    AnimatedContent(
        targetState = revealed,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = label,
    ) { content(it) }
}

/** 初回読み込み中の全面表示。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DetailLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
}

/** 読み込みの失敗の全面表示 (文言は [format]、401 / 403 なら「ログインし直す」も。[LoadErrorMessage])。 */
@Composable
fun DetailMessage(error: LoadError, @StringRes format: Int) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        LoadErrorMessage(error, format)
    }
}
