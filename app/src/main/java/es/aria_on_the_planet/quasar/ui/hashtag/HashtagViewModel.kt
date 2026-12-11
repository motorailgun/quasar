package es.aria_on_the_planet.quasar.ui.hashtag

import es.aria_on_the_planet.quasar.data.account.AccountContext
import es.aria_on_the_planet.quasar.ui.feed.PostFeed
import es.aria_on_the_planet.quasar.ui.feed.PostFeedViewModel

/** ハッシュタグ [hashtag] (`#` 無し) のタイムライン。ストリーミングは受けず、PTR と追加読み込みのみ。 */
class HashtagViewModel(
    account: AccountContext,
    val hashtag: String,
) : PostFeedViewModel(
    account = account,
    tag = "HashtagViewModel",
    // ブロック・ミュートしたら、その相手のポストを一覧から除く
    hidesBlockedPosts = true,
    newFeed = { scope -> PostFeed(scope) { maxId -> account.timelineRepository.fetchHashtag(hashtag, maxId) } },
)
