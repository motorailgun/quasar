package es.aria_on_the_planet.quasar.ui.feed

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import es.aria_on_the_planet.quasar.domain.model.User
import es.aria_on_the_planet.quasar.ui.component.scaffold.backIcon
import es.aria_on_the_planet.quasar.ui.component.scaffold.backLabel
import es.aria_on_the_planet.quasar.ui.component.tabs.ConnectedTab
import es.aria_on_the_planet.quasar.ui.component.tabs.ConnectedTabRow
import es.aria_on_the_planet.quasar.ui.component.user.UserFeedList
import kotlinx.coroutines.launch

/**
 * タブごとのユーザーの一覧の画面 (フォロー / フォロワー、ブースト / お気に入りにしたユーザー)。戻る付きのトップバーの下に
 * 連結ボタンのタブ + [HorizontalPager] で、ボタンでも左右スワイプでも切り替わる。各タブは開いたときに [onTabShown]。
 *
 * @param tabs タブ (enum の全部)。[initialTab] から開く。
 * @param subtitle トップバーの 2 段目。`null` なら 1 段。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T : Enum<T>> UserTabsScaffold(
    tabs: List<T>,
    initialTab: T,
    connectedTab: @Composable (T) -> ConnectedTab,
    feedOf: (T) -> FeedState<User>,
    onTabShown: (T) -> Unit,
    onRefresh: (T) -> Unit,
    onLoadMore: (T) -> Unit,
    onBack: () -> Unit,
    onUserClick: (User) -> Unit,
    title: @Composable () -> Unit,
    subtitle: (@Composable () -> Unit)? = null,
) {
    val pagerState = rememberPagerState(initialPage = tabs.indexOf(initialTab)) { tabs.size }
    val scope = rememberCoroutineScope()
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

    LaunchedEffect(pagerState.targetPage) {
        onTabShown(tabs[pagerState.targetPage])
    }

    Scaffold(
        topBar = {
            val navigationIcon = @Composable {
                IconButton(onClick = onBack) {
                    Icon(backIcon(), backLabel())
                }
            }
            if (subtitle != null) {
                TopAppBar(navigationIcon = navigationIcon, title = title, subtitle = subtitle)
            } else {
                TopAppBar(navigationIcon = navigationIcon, title = title)
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            ConnectedTabRow(
                tabs = tabs.map { connectedTab(it) },
                selectedIndex = pagerState.targetPage,
                onSelect = { index -> scope.launch { pagerState.animateScrollToPage(index, animationSpec = spatialSpec) } },
            )
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f),
                key = { tabs[it] },
            ) { page ->
                val tab = tabs[page]
                UserFeedList(
                    feed = feedOf(tab),
                    onRefresh = { onRefresh(tab) },
                    onLoadMore = { onLoadMore(tab) },
                    onUserClick = onUserClick,
                )
            }
        }
    }
}
