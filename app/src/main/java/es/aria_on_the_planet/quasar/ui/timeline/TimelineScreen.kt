package es.aria_on_the_planet.quasar.ui.timeline

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import es.aria_on_the_planet.quasar.ui.component.layout.ForegroundScope
import es.aria_on_the_planet.quasar.ui.component.layout.DeferredPaddingValues
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Density
import es.aria_on_the_planet.quasar.ui.settings.LocalDisplaySettings
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.rememberHazeState
import es.aria_on_the_planet.quasar.ui.component.blur.LocalSurfaceBlurEnabled
import es.aria_on_the_planet.quasar.ui.component.blur.surfaceBlurSource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.domain.model.settings.TimelineNavigation
import es.aria_on_the_planet.quasar.ui.navigation.LocalNavigator
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.User
import es.aria_on_the_planet.quasar.ui.component.list.scrollToTop
import es.aria_on_the_planet.quasar.ui.notification.NotificationList
import es.aria_on_the_planet.quasar.ui.component.post.PostList
import es.aria_on_the_planet.quasar.ui.composer.DraftStore
import es.aria_on_the_planet.quasar.ui.composer.QuickComposerHost
import es.aria_on_the_planet.quasar.ui.composer.rememberQuickPostBarState
import es.aria_on_the_planet.quasar.ui.component.post.PostCallbacks
import es.aria_on_the_planet.quasar.ui.component.post.rememberPostActionHandler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import es.aria_on_the_planet.quasar.ui.component.list.LoadErrorMessage

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TimelineScreen(
    viewModel: TimelineViewModel,
    drafts: DraftStore,
    accounts: DrawerAccounts? = null,
    showColumnRequests: Flow<ColumnType> = emptyFlow(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    // カラムごとにスクロール位置を保持する
    val listStates = ColumnType.entries.associateWith { rememberLazyListState() }
    // 先頭にいるかを伝える (先頭にいる間だけ、新着で伸びた一覧を最大件数に切り詰める。下を読んでいる最中に切ると、
    // 見ている位置が残った末尾まで引き戻される)。ページの外で見るので、画面外のカラムも最後の位置のまま伝わる
    listStates.forEach { (column, listState) ->
        LaunchedEffect(viewModel, listState) {
            snapshotFlow { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 }
                .collect { viewModel.setAtTop(column, it) }
        }
    }
    val pageSpring = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val pagerState = rememberPagerState(initialPage = state.selected.ordinal) { ColumnType.entries.size }
    val dragging by pagerState.interactionSource.collectIsDraggedAsState()
    val scope = rememberCoroutineScope()
    val navigator = LocalNavigator.current
    val density = LocalDensity.current

    // 画面が前面にある間だけストリーミングで自動更新する
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.stream() }
    }

    // 同時に見せるカラムの数 (ウィンドウの幅と設定で決める。docs/tablet-layout.md)。幅は uiScale を掛けた dp
    val windowWidth = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val visibleColumns = visibleColumnCount(LocalDisplaySettings.current.columnLayout, windowWidth)
    val columnCount = ColumnType.entries.size
    // 見えているカラムの左端。2 カラムでは末尾のページは左端に来ない
    fun startOf(page: Int) = page.coerceAtMost(columnCount - visibleColumns)
    // カラムの切り替えを画面下のナビゲーションバーに置くか (設定)。2 カラムの間は見えている 2 つを示せず、詳細のパネルにも
    // 覆われるので上のヘッダのまま
    val bottomNavigation = visibleColumns == 1 &&
        LocalDisplaySettings.current.timelineNavigation == TimelineNavigation.Bottom

    // タブ (ヘッダ / ナビゲーションバー) でカラムを選んだとき。見えているカラムならその一覧を先頭へ、そうでなければ
    // ずらす量が最小の位置へ移る
    val selectColumn: (ColumnType) -> Unit = { column ->
        val current = startOf(pagerState.currentPage)
        val start = startColumnFor(column.ordinal, current, visibleColumns, columnCount)
        if (start == current && !pagerState.isScrollInProgress) {
            scope.launch { listStates.getValue(column).scrollToTop() }
        } else {
            viewModel.select(ColumnType.entries[start])
            scope.launch { pagerState.animateScrollToPage(start, animationSpec = pageSpring) }
        }
    }

    // 通知のカラムが見えている間 (画面が前面にある間)、先頭を表示していれば読んだことにする (Android の通知を消し、
    // 条件を満たせば Mastodon Web と共有の読んだ位置も送る)
    val notificationsVisible =
        ColumnType.Notifications.ordinal - startOf(pagerState.settledPage) in 0 until visibleColumns
    LaunchedEffect(viewModel, lifecycleOwner, notificationsVisible) {
        if (notificationsVisible) lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.trackNotificationsRead() }
    }

    // スワイプで切り替わったら選択に反映する (ボタンで選んだときは先に select 済み)。1 ⇔ 2 カラムの切り替えでも追従する
    LaunchedEffect(pagerState, visibleColumns) {
        snapshotFlow { startOf(pagerState.settledPage) }.collect { viewModel.select(ColumnType.entries[it]) }
    }

    // 見えているカラムのどれかの取得に失敗したら (一覧が空ならその場に出るので除く) スナックバーで知らせる。
    // ログインし直しで直りうる失敗 (401 / 403) なら「ログインし直す」を付ける
    val error = (startOf(pagerState.settledPage) until startOf(pagerState.settledPage) + visibleColumns)
        .map { state.feedOf(ColumnType.entries[it]) }
        .firstNotNullOfOrNull { feed -> feed.error?.takeIf { feed.items.isNotEmpty() } }
    val reloginLabel = stringResource(R.string.relogin)
    LaunchedEffect(error) {
        if (error == null) return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            error.message,
            actionLabel = reloginLabel.takeIf { error.needsLogin },
            duration = if (error.needsLogin) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) navigator.openRelogin()
    }

    // クイック投稿バー: 下に浮かべ、後ろの一覧をぼかす。ピルを引き上げると同じ画面内でフルの投稿画面に広がる
    val hazeState = rememberHazeState()
    val barState = rememberQuickPostBarState()
    var headerHeight by remember { mutableStateOf(0.dp) }
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // 各カラムの一覧が先頭付近 ([HeaderScrollThreshold] より上) にいるか。タブを下に置くときの ≡・スクロールで隠すヘッダの
    // 出し入れに使う。閾値をまたいだときだけ変わる (スクロールのたびに組み立て直さない)
    val headerThresholdPx = with(density) { HeaderScrollThreshold.roundToPx() }
    val nearTop = ColumnType.entries.associateWith { column ->
        val listState = listStates.getValue(column)
        remember(listState, headerThresholdPx) {
            derivedStateOf {
                // 2 件目以降が先頭なら 1 件分 (最低でも 1 行のポストの高さ) は過ぎている
                listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < headerThresholdPx
            }
        }
    }
    // 一覧が出ていて (読み込み中・失敗・空の表示ではない)、先頭付近にいる / 過ぎているか
    fun listNearTop(column: ColumnType) = state.feedOf(column).items.isNotEmpty() && nearTop.getValue(column).value
    fun listScrolledDown(column: ColumnType) = state.feedOf(column).items.isNotEmpty() && !nearTop.getValue(column).value
    // 一覧を下 (先へ読む向き) へ動かしているか。スクロールで隠すヘッダは、下へ動かしている間は引っ込め、上へ戻したら出す
    // (Chrome・Firefox のアプリのツールバーと同じ)。ページャの中の一覧の nested scroll (指でも fling でも、実際に動いた量) で拾う。
    // 指を置いたまま小さく上下させただけで出入りしないよう、今と逆の向きへ続けてヘッダの高さの半分以上動いたら切り替える
    // (途中で今の向きへ戻ったら数え直す)
    var scrollingDown by remember { mutableStateOf(false) }
    // タブ (上のヘッダ / 下のナビゲーションバー) をスクロールで隠しているか (設定)。下へスクロールしている間は隠し、上へ戻したら
    // 出す (遊びは scrollDirection)。先頭付近 (≡ と同じ閾値) と、一覧が出ていないカラムが見えているときも出す
    val tabsScrolledAway = LocalDisplaySettings.current.hideTimelineTabsOnScroll && scrollingDown &&
        (startOf(pagerState.currentPage) until startOf(pagerState.currentPage) + visibleColumns)
            .all { listScrolledDown(ColumnType.entries[it]) }
    val scrollDirection = remember(density) {
        object : NestedScrollConnection {
            // 今と逆の向きへ続けて動いた量 (px)
            private var travel = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val dy = consumed.y
                if (dy == 0f) return Offset.Zero
                // dy < 0 は一覧が下へ動いた (先へ読んだ)
                val reversing = if (scrollingDown) dy > 0f else dy < 0f
                travel = if (reversing) travel + abs(dy) else 0f
                if (travel >= with(density) { headerHeight.toPx() } / 2) {
                    scrollingDown = !scrollingDown
                    travel = 0f
                }
                return Offset.Zero
            }
        }
    }
    val composer = drafts.current.collectAsStateWithLifecycle().value
    // ドロワーに出すログイン中のアカウント (投稿用に取得しているものを使う)
    val account: User? = composer?.state?.collectAsStateWithLifecycle()?.value?.account
    val followRequestsCount by viewModel.followRequestsCount.collectAsStateWithLifecycle()
    // 返信ボタン: 下書き (返信と通常の投稿で共有) の返信先にしてバーで書き始める
    val onReply: ((Post) -> Unit)? = composer?.let { session ->
        { post ->
            session.startReply(post)
            barState.requestInput()
        }
    }
    // ブーストの長押し: 下書きの引用先にしてバーで書き始める
    val onQuote: ((Post) -> Unit)? = composer?.let { session ->
        { post ->
            session.startQuote(post)
            barState.requestInput()
        }
    }

    // ≡ で左から出るドロワー。開いたまま別の画面へ移って戻ってきたときは閉じているよう、保存しない状態で持つ
    val drawerState = remember { DrawerState(DrawerValue.Closed) }
    // 開いている (開きかけを含む) 間の「戻る」はドロワーを閉じる。ModalNavigationDrawer 自身は「戻る」を受けない
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = drawerState.targetValue == DrawerValue.Open,
        onBackCompleted = { scope.launch { drawerState.close() } },
    )
    // ホームの画面のショートカットで開かれた: ドロワーを閉じてホームのカラムへ (一覧の位置はそのまま)
    LaunchedEffect(showColumnRequests) {
        showColumnRequests.collect { column ->
            drawerState.snapTo(DrawerValue.Closed)
            val start = startOf(column.ordinal)
            viewModel.select(ColumnType.entries[start])
            pagerState.scrollToPage(start)
        }
    }
    // 開くのはボタンだけ (左右のスワイプはカラムの切り替え)。開いている間はスワイプでも閉じられる
    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            TimelineDrawerSheet(
                account = account,
                followRequestsCount = followRequestsCount,
                accounts = accounts?.let { accounts ->
                    // 切り替え・追加はドロワーを閉じてから (切り替えは画面ごと作り直すので閉じるのを待たない)
                    accounts.copy(onAdd = {
                        accounts.onAdd()
                        scope.launch { drawerState.close() }
                    })
                },
                onOpenProfile = { user ->
                    navigator.openProfile(user)
                    scope.launch { drawerState.close() }
                },
                onOpenSettings = {
                    navigator.openSettings()
                    scope.launch { drawerState.close() }
                },
                onOpenPersonalPosts = { list ->
                    navigator.openPersonalPosts(list)
                    scope.launch { drawerState.close() }
                },
                onOpenFollowRequests = {
                    navigator.openFollowRequests()
                    scope.launch { drawerState.close() }
                },
                onOpenSearch = {
                    navigator.openSearch()
                    scope.launch { drawerState.close() }
                },
                // 閉じ切ってから (閉じる動きの間に一覧が縮まないように)
                closed = drawerState.isClosed,
            )
        },
    ) {
        // ドロワーは同じウィンドウの中で上に重なる
        ForegroundScope(drawerState.targetValue == DrawerValue.Closed) {
            QuickComposerHost(
                drafts = drafts,
                hazeState = hazeState,
                snackbarHostState = snackbarHostState,
                barState = barState,
                onMediaClick = navigator::openMedia,
                bottomBar = if (bottomNavigation) {
                    {
                        TimelineNavigationBar(
                            selected = ColumnType.entries[pagerState.targetPage],
                            hazeState = hazeState,
                            onSelect = selectColumn,
                        )
                    }
                } else {
                    null
                },
                bottomBarHidden = bottomNavigation && tabsScrolledAway,
            ) { barSpace ->
                // 一覧の上端はヘッダ (ステータスバーを含む) の分だけ空ける。一覧自体は画面の最上端から描き、スクロールすると
                // ステータスバーやヘッダの裏に入る。タブを下に置くときはステータスバーの分だけ (先頭ではヘッダ (≡) を出さない)
                val topPadding = if (bottomNavigation) statusBarHeight else headerHeight
                // 一覧の下端はバー (と下の余白・ナビゲーションバー) の分だけ空け、最後の項目がバーに隠れないようにする。
                // バーの高さは毎フレーム変わりうるので、一覧が測るときに読む
                val navigationBars = WindowInsets.navigationBars.asPaddingValues()
                val contentPadding = remember(topPadding, navigationBars, barSpace) {
                    DeferredPaddingValues(top = topPadding) { navigationBars.calculateBottomPadding() + barSpace() }
                }
                // トップバーは置かず、ヘッダ (アイコン + タブ) を一覧の上に浮かべる
                Scaffold { _ ->
                    Box(Modifier.fillMaxSize()) {
                        val pageSize = remember(visibleColumns) {
                            if (visibleColumns == 1) PageSize.Fill else ColumnsPageSize(visibleColumns)
                        }
                        val dividerColor = MaterialTheme.colorScheme.outlineVariant
                        HorizontalPager(
                            state = pagerState,
                            // 上下ともヘッダ・バーの後ろまで描き (ぼかしの元)、余白は一覧の contentPadding で取る
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(scrollDirection)
                                .surfaceBlurSource(hazeState, LocalSurfaceBlurEnabled.current),
                            key = { ColumnType.entries[it] },
                            // 2 カラムでは 1 ページを幅の半分にして 2 ページを同時に見せる (スワイプでは 1 カラムずつずれる)
                            pageSize = pageSize,
                            // 指を離した後はテーマの spring で吸着させる (Expressive では少し行き過ぎて戻る)
                            flingBehavior = PagerDefaults.flingBehavior(state = pagerState, snapAnimationSpec = pageSpring),
                        ) { page ->
                            val column = ColumnType.entries[page]
                            // 隣のカラムは指で引き出し始めた時点で読み込む。ボタンで遠くへ飛ぶときに通過するカラムは読まない
                            val start = startOf(pagerState.settledPage)
                            val shouldLoad = dragging || page in start until start + visibleColumns
                            LaunchedEffect(column, shouldLoad) {
                                if (shouldLoad) viewModel.ensureLoaded(column)
                            }
                            ColumnPage(
                                modifier = if (visibleColumns > 1 && page > 0) {
                                    // 並べたカラムの間の区切り線 (左端)
                                    Modifier.drawBehind {
                                        drawLine(dividerColor, Offset.Zero, Offset(0f, size.height), strokeWidth = 1.dp.toPx())
                                    }
                                } else {
                                    Modifier
                                },
                                column = column,
                                state = state,
                                listState = listStates.getValue(column),
                                viewModel = viewModel,
                                topPadding = topPadding,
                                contentPadding = contentPadding,
                                onReply = onReply,
                                onQuote = onQuote,
                            )
                        }
                        StatusBarScrim(Modifier.align(Alignment.TopCenter))
                        TimelineHeader(
                            pagerState = pagerState,
                            visibleColumns = visibleColumns,
                            hazeState = hazeState,
                            onSelect = selectColumn,
                            onOpenMenu = { scope.launch { drawerState.open() } },
                            // タブを下に置くときは ≡ だけで、それも表示中のカラムの一覧が先頭にいる間は出さない (一覧は
                            // ステータスバーのすぐ下から描くので、先頭では ≡ が最初のポストに重なる)
                            showTabs = !bottomNavigation,
                            // 隠すのは、タブを下に置いていて、表示中のカラムの一覧が出ていて (読み込み中・失敗・空の表示では
                            // ドロワーを開く手段が無くなるので出す)、その先頭付近にいるときだけ
                            menuVisible = !(bottomNavigation && listNearTop(ColumnType.entries[pagerState.currentPage])),
                            hidden = !bottomNavigation && tabsScrolledAway,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .onSizeChanged { headerHeight = with(density) { it.height.toDp() } },
                        )
                    }
                }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColumnPage(
    modifier: Modifier,
    column: ColumnType,
    state: TimelineScreenState,
    listState: LazyListState,
    viewModel: TimelineViewModel,
    topPadding: Dp,
    contentPadding: PaddingValues,
    onReply: ((Post) -> Unit)?,
    onQuote: ((Post) -> Unit)?,
) {
    val navigator = LocalNavigator.current
    val feed = state.feedOf(column)
    val pullState = rememberPullToRefreshState()
    val isRefreshing = feed.isRefreshing && feed.items.isNotEmpty()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refresh(column) },
        state = pullState,
        modifier = modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = pullState,
                isRefreshing = isRefreshing,
                // ヘッダの下から出す
                modifier = Modifier.align(Alignment.TopCenter).padding(top = topPadding),
            )
        },
    ) {
        val callbacks = PostCallbacks(
            onUserClick = navigator::openProfile,
            onPostClick = navigator::openPost,
            onMediaClick = navigator::openMedia,
            onVote = viewModel::vote,
            onAction = rememberPostActionHandler(viewModel::performAction),
            onReply = onReply,
            onQuote = onQuote,
            onHashtagClick = navigator::openHashtag,
        )
        val timelineType = column.timeline
        when {
            feed.items.isEmpty() && (feed.isRefreshing || !feed.loaded) ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }

            feed.items.isEmpty() && feed.error != null ->
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    LoadErrorMessage(feed.error, R.string.timeline_error)
                }

            feed.items.isEmpty() ->
                CenteredMessage(stringResource(R.string.column_empty))

            timelineType == null -> NotificationList(
                entries = state.notifications.items,
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = contentPadding,
                isLoadingMore = feed.isLoadingMore,
                onLoadMore = { viewModel.loadMore(column) },
                callbacks = callbacks,
                onAccountReactionsClick = { entry ->
                    navigator.openAccountReactions(entry.account, entry.type, entry.members.mapNotNull { it.post })
                },
            )

            else -> PostList(
                items = state.timelines.getValue(timelineType).items,
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = contentPadding,
                isLoadingMore = feed.isLoadingMore,
                onLoadMore = { viewModel.loadMore(column) },
                callbacks = callbacks,
                onGapClick = { gap -> viewModel.fillGap(column, gap) },
                stickToTop = feed.stickToTop,
            )
        }
    }
}

/**
 * 一覧をこれだけスクロールしたら、タブを下に置くときは ≡ を出し、スクロールで隠す設定ならヘッダを引っ込める。1 行だけのポスト
 * (いちばん低いポスト、既定の倍率で約 100dp) の 0.8 個分。
 */
private val HeaderScrollThreshold = 80.dp

/** 表示幅を [columns] 等分したページ幅。 */
private class ColumnsPageSize(private val columns: Int) : PageSize {
    override fun Density.calculateMainAxisPageSize(availableSpace: Int, pageSpacing: Int): Int =
        (availableSpace - pageSpacing * (columns - 1)) / columns
}

@Composable
private fun CenteredMessage(message: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(message, style = MaterialTheme.typography.bodyMedium)
    }
}


internal fun ColumnType.icon() = when (this) {
    ColumnType.Home -> Symbols.Outlined.Home
    ColumnType.Notifications -> Symbols.Outlined.Notifications
    ColumnType.Local -> Symbols.Outlined.Groups
    ColumnType.Global -> Symbols.Outlined.Public
}

internal fun ColumnType.label() = when (this) {
    ColumnType.Home -> R.string.timeline_home
    ColumnType.Notifications -> R.string.column_notifications
    ColumnType.Local -> R.string.timeline_local
    ColumnType.Global -> R.string.timeline_global
}
