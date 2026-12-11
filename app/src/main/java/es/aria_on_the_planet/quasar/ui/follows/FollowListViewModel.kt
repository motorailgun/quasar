package es.aria_on_the_planet.quasar.ui.follows

import android.util.Log
import androidx.lifecycle.viewModelScope
import es.aria_on_the_planet.quasar.data.account.AccountContext
import es.aria_on_the_planet.quasar.domain.model.Profile
import es.aria_on_the_planet.quasar.domain.model.User
import es.aria_on_the_planet.quasar.ui.feed.FeedState
import es.aria_on_the_planet.quasar.ui.feed.TabbedFeedViewModel
import es.aria_on_the_planet.quasar.ui.feed.userFeed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** フォロー / フォロワー一覧のタブ。 */
enum class FollowListTab { Following, Followers }

data class FollowListState(
    /** トップバーのタイトル用。取得前 / 失敗時は `null`。 */
    val profile: Profile? = null,
    val following: FeedState<User> = FeedState(),
    val followers: FeedState<User> = FeedState(),
) {
    fun feed(tab: FollowListTab): FeedState<User> = when (tab) {
        FollowListTab.Following -> following
        FollowListTab.Followers -> followers
    }
}

class FollowListViewModel(
    account: AccountContext,
    private val accountId: String,
) : TabbedFeedViewModel<FollowListTab>() {
    private val repository = account.accountRepository

    private val profile = MutableStateFlow<Profile?>(null)

    // max_id はフォロー関係の ID なので、Link ヘッダから得た Page.nextMaxId でページングする
    private val following = userFeed(viewModelScope) { maxId -> repository.fetchFollowing(accountId, maxId) }
    private val followers = userFeed(viewModelScope) { maxId -> repository.fetchFollowers(accountId, maxId) }

    val state: StateFlow<FollowListState> = combine(profile, following.state, followers.state, ::FollowListState)
        .stateIn(viewModelScope, SharingStarted.Eagerly, FollowListState())

    init {
        viewModelScope.launch {
            try {
                profile.value = repository.fetchProfile(accountId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to load profile", e)
            }
        }
    }

    override fun feedOf(tab: FollowListTab) = when (tab) {
        FollowListTab.Following -> following
        FollowListTab.Followers -> followers
    }

    private companion object {
        const val TAG = "FollowListViewModel"
    }
}
