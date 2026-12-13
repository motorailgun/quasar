package es.aria_on_the_planet.quasar.debug

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.chrisbanes.haze.rememberHazeState
import es.aria_on_the_planet.quasar.ui.component.layout.DeferredPaddingValues
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.settings.TimelineNavigation
import es.aria_on_the_planet.quasar.ui.settings.LocalDisplaySettings
import es.aria_on_the_planet.quasar.ui.timeline.ColumnType
import es.aria_on_the_planet.quasar.ui.timeline.TimelineNavigationBar
import es.aria_on_the_planet.quasar.ui.component.blur.LocalSurfaceBlurEnabled
import es.aria_on_the_planet.quasar.ui.component.blur.surfaceBlurSource
import es.aria_on_the_planet.quasar.ui.component.composer.MentionSearch
import es.aria_on_the_planet.quasar.ui.component.post.PostCallbacks
import es.aria_on_the_planet.quasar.ui.component.post.PostList
import es.aria_on_the_planet.quasar.ui.component.scaffold.DetailScaffold
import es.aria_on_the_planet.quasar.ui.composer.ComposerScreen
import es.aria_on_the_planet.quasar.ui.composer.QuickComposerHost
import es.aria_on_the_planet.quasar.ui.composer.rememberQuickPostBarState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.aria_on_the_planet.quasar.ui.feed.TimelineItem
import es.aria_on_the_planet.quasar.ui.navigation.LocalNavigator
import kotlinx.coroutines.delay

/**
 * クイック投稿バーを一覧の上に浮かべる (見た目・位置・当たり判定の確認用)。本物と同じ [QuickComposerHost] で組む。
 * 下書きは本物の ComposerSession (ギャラリーのアカウントの DraftStore) だが、サーバは `.invalid` なのでアカウント・
 * 上限・絵文字は取れず (アイコンは取得前のプレースホルダ)、送信も失敗する。ピルを引き上げるとフルの投稿画面
 * ([ComposerScreen]) を重ねる。
 *
 * `@` のメンションの補完は、一覧のポストの投稿者・ブーストした人から引く (表示名か acct に含まれれば。少し待たせて
 * 通信の代わりにする)。
 *
 * 設定のタイムラインのタブの位置が下 (`--es timeline_navigation Bottom`) なら、タイムラインと同じナビゲーションバーを
 * 下に置く (選択は手元だけ。バーとの重なり・キーボードとの位置の確認用)。
 *
 * 返信ボタンは本物と同じく下書きの返信先にして書き始める (投稿の入口の設定ごとの行き先の確認用)。
 */
@Composable
internal fun QuickPostBarGallery(posts: List<Post>, onBack: () -> Unit) {
    val navigator = LocalNavigator.current
    val account = rememberGalleryAccount()
    LaunchedEffect(account) { account.draftStore.open() }
    val hazeState = rememberHazeState()
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val mentionSearch: MentionSearch = remember(posts) {
        val users = posts.flatMap { listOfNotNull(it.author, it.boostedBy) }.distinctBy { it.inServerId }
        val search: MentionSearch = { query ->
            delay(FakeSearchDelayMillis)
            users.filter { it.screenName.contains(query, ignoreCase = true) || it.displayName.contains(query, ignoreCase = true) }
        }
        search
    }
    var column by remember { mutableStateOf(ColumnType.Home) }
    val barState = rememberQuickPostBarState()
    val session = account.draftStore.current.collectAsStateWithLifecycle().value
    val onReply: ((Post) -> Unit)? = session?.let {
        { post ->
            it.startReply(post)
            barState.requestInput()
        }
    }
    QuickComposerHost(
        drafts = account.draftStore,
        hazeState = hazeState,
        snackbarHostState = snackbarHostState,
        barState = barState,
        onMediaClick = navigator::openMedia,
        mentionSearch = mentionSearch,
        bottomBar = if (LocalDisplaySettings.current.timelineNavigation == TimelineNavigation.Bottom) {
            { TimelineNavigationBar(selected = column, hazeState = hazeState, onSelect = { column = it }) }
        } else {
            null
        },
    ) { barSpace ->
        DetailScaffold(
            onBack = onBack,
            listState = listState,
            isRefreshing = false,
            onRefresh = {},
            title = { Text(stringResource(GalleryScenario.QuickPostBar.title)) },
        ) {
            PostList(
                items = posts.map(TimelineItem::PostItem),
                state = listState,
                contentPadding = remember(barSpace) { DeferredPaddingValues(bottom = barSpace) },
                callbacks = PostCallbacks(onMediaClick = navigator::openMedia, onReply = onReply),
                modifier = Modifier.fillMaxSize().surfaceBlurSource(hazeState, LocalSurfaceBlurEnabled.current),
            )
        }
    }
}

private const val FakeSearchDelayMillis = 300L
