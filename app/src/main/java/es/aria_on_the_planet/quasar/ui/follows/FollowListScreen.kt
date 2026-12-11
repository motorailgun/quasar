package es.aria_on_the_planet.quasar.ui.follows

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.domain.model.User
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import es.aria_on_the_planet.quasar.ui.component.scaffold.DetailTitleName
import es.aria_on_the_planet.quasar.ui.component.tabs.ConnectedTab
import es.aria_on_the_planet.quasar.ui.feed.UserTabsScaffold

/**
 * フォロー / フォロワー一覧。上端の連結ボタンか左右スワイプ (HorizontalPager) でタブを切り替える。
 * 各タブは開いたときに初めて読み込む。
 */
@Composable
fun FollowListScreen(
    viewModel: FollowListViewModel,
    initialTab: FollowListTab,
    onBack: () -> Unit,
    onUserClick: (User) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    UserTabsScaffold(
        tabs = FollowListTab.entries,
        initialTab = initialTab,
        connectedTab = { it.toConnectedTab() },
        feedOf = { state.feed(it) },
        onTabShown = viewModel::ensureLoaded,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onBack = onBack,
        onUserClick = onUserClick,
        title = {
            state.profile?.let { profile -> DetailTitleName(profile.user.nameOrAcct, profile.user.emojis) }
        },
        subtitle = {
            state.profile?.let { profile -> Text("@${profile.user.screenName}") }
        },
    )
}

@Composable
private fun FollowListTab.toConnectedTab(): ConnectedTab = when (this) {
    FollowListTab.Following ->
        ConnectedTab(stringResource(R.string.follow_list_following), Symbols.Outlined.PersonCheck, Symbols.Filled.PersonCheck)
    FollowListTab.Followers ->
        ConnectedTab(stringResource(R.string.follow_list_followers), Symbols.Outlined.Groups, Symbols.Filled.Groups)
}
