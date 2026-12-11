package es.aria_on_the_planet.quasar.ui.reactions

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.domain.model.User
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import es.aria_on_the_planet.quasar.ui.component.tabs.ConnectedTab
import es.aria_on_the_planet.quasar.ui.feed.UserTabsScaffold

/**
 * ポストをブースト / お気に入りにしたユーザーの一覧。上端の連結ボタンか左右スワイプ (HorizontalPager) でタブを
 * 切り替える。各タブは開いたときに初めて読み込む。
 */
@Composable
fun PostReactionsScreen(
    viewModel: PostReactionsViewModel,
    initialTab: PostReactionsTab,
    onBack: () -> Unit,
    onUserClick: (User) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    PostReactionsContent(
        state = state,
        initialTab = initialTab,
        onTabShown = viewModel::ensureLoaded,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onBack = onBack,
        onUserClick = onUserClick,
    )
}

/** [PostReactionsScreen] の中身 (ViewModel を持たない。デバッグ用ギャラリーからも使う)。 */
@Composable
fun PostReactionsContent(
    state: PostReactionsState,
    initialTab: PostReactionsTab,
    onTabShown: (PostReactionsTab) -> Unit,
    onRefresh: (PostReactionsTab) -> Unit,
    onLoadMore: (PostReactionsTab) -> Unit,
    onBack: () -> Unit,
    onUserClick: (User) -> Unit,
) {
    UserTabsScaffold(
        tabs = PostReactionsTab.entries,
        initialTab = initialTab,
        connectedTab = { it.toConnectedTab() },
        feedOf = state::feed,
        onTabShown = onTabShown,
        onRefresh = onRefresh,
        onLoadMore = onLoadMore,
        onBack = onBack,
        onUserClick = onUserClick,
        title = { Text(stringResource(R.string.post_reactions_title)) },
    )
}

@Composable
private fun PostReactionsTab.toConnectedTab(): ConnectedTab = when (this) {
    PostReactionsTab.Boosts -> ConnectedTab(stringResource(R.string.post_boosts), Symbols.Outlined.Repeat, Symbols.Filled.Repeat)
    PostReactionsTab.Favourites -> ConnectedTab(stringResource(R.string.post_reactions), Symbols.Outlined.Star, Symbols.Filled.Star)
}
