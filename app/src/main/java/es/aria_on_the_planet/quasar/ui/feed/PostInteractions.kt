package es.aria_on_the_planet.quasar.ui.feed

import android.util.Log
import es.aria_on_the_planet.quasar.data.repository.StatusRepository
import es.aria_on_the_planet.quasar.data.repository.withPoll
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.PostAction
import kotlinx.coroutines.CoroutineScope

/**
 * ポスト一覧を持つ ViewModel の投票とブースト・お気に入り・ブックマークの口 (画面の `PostCallbacks` の `onVote` /
 * `onAction` に渡すもの)。どちらも結果を [update] で画面の状態に当てる。中身は [submitVote] と [PostActionController]。
 *
 * @param scope viewModelScope。画面を閉じても送信と反映を完了させる。
 * @param tag 失敗をログに出すときのタグ。
 * @param update 読み込み済みの全ポストに変換をかける。同じポストが複数の一覧 (カラム・引用先等) に載っていても全てに当てる。
 */
class PostInteractions(
    private val scope: CoroutineScope,
    private val statusRepository: StatusRepository,
    tag: String,
    private val update: ((Post) -> Post) -> Unit,
) {
    private val actions = PostActionController(
        scope = scope,
        send = { statusId, action -> statusRepository.perform(statusId, action) },
        update = update,
        onError = { message, error -> Log.w(tag, message, error) },
    )

    /** [post] の投票に [choices] で投票する。成功したら全ポストの同じ投票を差し替える。 */
    suspend fun vote(post: Post, choices: List<Int>): Boolean =
        scope.submitVote(statusRepository, post, choices) { poll -> update { it.withPoll(poll) } }

    /** ブースト・お気に入り・ブックマーク (またはその取り消し) を行う。 */
    fun perform(post: Post, action: PostAction) = actions.perform(post, action)
}
