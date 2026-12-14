package es.aria_on_the_planet.quasar.ui.reactions

import androidx.lifecycle.viewModelScope
import es.aria_on_the_planet.quasar.data.account.AccountContext
import es.aria_on_the_planet.quasar.domain.model.User
import es.aria_on_the_planet.quasar.ui.feed.FeedState
import es.aria_on_the_planet.quasar.ui.feed.TabbedFeedViewModel
import es.aria_on_the_planet.quasar.ui.feed.userFeed
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** ポストのリアクションしたユーザーの一覧のタブ。 */
enum class PostReactionsTab { Boosts, Favourites }

data class PostReactionsState(
    val boosts: FeedState<User> = FeedState(),
    val favourites: FeedState<User> = FeedState(),
) {
    fun feed(tab: PostReactionsTab): FeedState<User> = when (tab) {
        PostReactionsTab.Boosts -> boosts
        PostReactionsTab.Favourites -> favourites
    }
}

/** [statusId] (ブーストなら中身) をブースト / お気に入りにしたユーザー。 */
class PostReactionsViewModel(
    account: AccountContext,
    private val statusId: String,
) : TabbedFeedViewModel<PostReactionsTab>() {
    private val repository = account.statusRepository

    // max_id はブースト・お気に入りの ID なので、Link ヘッダから得た Page.nextMaxId でページングする
    private val boosts = userFeed(viewModelScope) { maxId -> repository.fetchRebloggedBy(statusId, maxId) }
    private val favourites = userFeed(viewModelScope) { maxId -> repository.fetchFavouritedBy(statusId, maxId) }

    val state: StateFlow<PostReactionsState> = combine(boosts.state, favourites.state, ::PostReactionsState)
        .stateIn(viewModelScope, SharingStarted.Eagerly, PostReactionsState())

    override fun feedOf(tab: PostReactionsTab) = when (tab) {
        PostReactionsTab.Boosts -> boosts
        PostReactionsTab.Favourites -> favourites
    }
}
