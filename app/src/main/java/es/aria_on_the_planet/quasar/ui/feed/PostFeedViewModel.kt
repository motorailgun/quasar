package es.aria_on_the_planet.quasar.ui.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.aria_on_the_planet.quasar.data.account.AccountContext
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.PostAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * ポスト一覧 1 つだけの画面 (ハッシュタグ・お気に入り等) の ViewModel。ストリーミングは受けず、PTR と追加読み込みのみ。
 * 自分の編集・削除は一覧に当てる。
 *
 * @param tag 失敗をログに出すときのタグ。
 * @param hidesBlockedPosts ブロック・ミュートしたら、その相手のポストを一覧から除くか。
 * @param newFeed 一覧を作る (引数は viewModelScope)。
 */
abstract class PostFeedViewModel(
    account: AccountContext,
    tag: String,
    hidesBlockedPosts: Boolean,
    newFeed: (CoroutineScope) -> PostFeed,
) : ViewModel() {
    private val posts = newFeed(viewModelScope)

    val state: StateFlow<PostFeedState> = posts.state

    private val interactions = PostInteractions(viewModelScope, account.statusRepository, tag, posts::updatePosts)

    init {
        refresh()
        if (hidesBlockedPosts) {
            viewModelScope.launch {
                account.accountRepository.relationshipChanges.collect(posts::hidePostsBy)
            }
        }
        // 自分の編集・削除を当てる
        viewModelScope.launch {
            account.statusRepository.postChanges.collect(posts::applyChange)
        }
    }

    fun refresh() = posts.refresh()

    fun loadMore() = posts.loadMore()

    suspend fun vote(post: Post, choices: List<Int>): Boolean = interactions.vote(post, choices)

    /** ブースト・お気に入り・ブックマーク (またはその取り消し) を行う。 */
    fun performAction(post: Post, action: PostAction) = interactions.perform(post, action)
}
