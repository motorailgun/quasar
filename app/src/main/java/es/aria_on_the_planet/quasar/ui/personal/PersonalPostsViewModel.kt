package es.aria_on_the_planet.quasar.ui.personal

import es.aria_on_the_planet.quasar.data.account.AccountContext
import es.aria_on_the_planet.quasar.ui.feed.PostFeed
import es.aria_on_the_planet.quasar.ui.feed.PostFeedViewModel

/** ログイン中のユーザー自身のポストの一覧 (ドロワーから開く)。 */
enum class PersonalPostList { Favourites, Bookmarks, PrivateMentions }

/**
 * [list] の一覧。どれも `max_id` が項目の ID ではないので Link ヘッダの次ページでたどる ([PostFeed.linked])。
 * ストリーミングは受けず、PTR と追加読み込みのみ。ここでお気に入り・ブックマークを外しても一覧からは消さない
 * (プロフィールのタブ・Mastodon Web と同じ)。
 */
class PersonalPostsViewModel(
    account: AccountContext,
    val list: PersonalPostList,
) : PostFeedViewModel(
    account = account,
    tag = "PersonalPostsViewModel",
    hidesBlockedPosts = false,
    newFeed = { scope ->
        PostFeed.linked(scope) { maxId ->
            when (list) {
                PersonalPostList.Favourites -> account.accountRepository.fetchFavourites(maxId, PageSize)
                PersonalPostList.Bookmarks -> account.accountRepository.fetchBookmarks(maxId, PageSize)
                PersonalPostList.PrivateMentions -> account.timelineRepository.fetchConversations(maxId)
            }
        }
    },
)

private const val PageSize = 40
