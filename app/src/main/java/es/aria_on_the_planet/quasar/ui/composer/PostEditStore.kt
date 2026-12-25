package es.aria_on_the_planet.quasar.ui.composer

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import es.aria_on_the_planet.quasar.data.repository.StatusRepository
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.QuoteState
import es.aria_on_the_planet.quasar.domain.model.quotable
import es.aria_on_the_planet.quasar.ui.component.post.OwnPostActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 自分のポストの編集・削除の失敗 (Toast で知らせる)。 */
sealed interface PostEditFailure {
    val message: String

    data class EditLoad(override val message: String) : PostEditFailure
    data class Delete(override val message: String) : PostEditFailure
}

/**
 * 自分のポストの編集・削除をアカウントごとに 1 つ持つ (`AccountUiContext.postEditStore`)。どの画面のポストのメニューからでも同じ流れになるよう、
 * 編集の投稿欄 ([editor]) は画面ではなくここが持ち、`QuasarNavHost` が全画面の上に重ねて出す ([PostEditorHost])。
 * 書きかけの投稿 ([DraftStore]) とは別。プロセスが終わると消える。ポストのメニューの口 ([OwnPostActions]) もこれで、
 * `QuasarNavHost` が提供する。
 *
 * 保存・削除の結果は `StatusRepository.postChanges` に流れ、各画面の一覧はそれで差し替える・除く。
 *
 * @param create 編集用の投稿欄を作る (`AccountUiContext.composerSession`)。3 つ目の引数は保存できたときに呼ぶ。
 */
class PostEditStore(
    private val statusRepository: StatusRepository,
    private val create: (CoroutineScope, EditTarget, (Post) -> Unit) -> ComposerSession,
) : OwnPostActions {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _editor = MutableStateFlow<ComposerSession?>(null)

    /** 編集中の投稿欄。編集していなければ `null`。 */
    val editor: StateFlow<ComposerSession?> = _editor.asStateFlow()

    /** 編集の準備 (原文の取得)・削除の最中のポスト。その間は次の操作を受けない。Main でだけ書く。 */
    override var busyStatusId: String? by mutableStateOf(null)
        private set

    private val _failures = MutableSharedFlow<PostEditFailure>(extraBufferCapacity = 8)
    val failures: SharedFlow<PostEditFailure> = _failures.asSharedFlow()

    /** [post] (自分のポスト) の編集を始める。原文 (HTML ではない本文) を取ってから投稿欄を開く。 */
    override fun edit(post: Post) = open(post) { null }

    /**
     * [post] (自分のポスト) の「削除して再編集」を始める。編集と同じ投稿欄を開くだけで、元のポストは送信したときに消す
     * ([RedraftSubmission])。新しいポストになるので、編集と違って返信先・引用先も引き継ぐ。
     */
    override fun redraft(post: Post) = open(post) {
        val replyId = post.inReplyToId
        val quoteId = post.quote?.takeIf { it.state == QuoteState.Accepted || it.state == QuoteState.Pending }?.postId
        // 消された・見られなくなったもの (404) は返らない。そのまま送ると元のポストを消した後で断られるので、ここで外す
        val posts = statusRepository.fetchPosts(listOfNotNull(replyId, quoteId).distinct())
        val replyTo = posts.firstOrNull { it.statusId == replyId }
        val quote = posts.firstOrNull { it.statusId == quoteId }?.takeIf { it.quotable }
        RedraftContext(
            replyTo = replyTo,
            quote = quote,
            contextLost = (replyId != null && replyTo == null) || (post.quote != null && quote == null),
        )
    }

    /** 原文を取って投稿欄を開く。[redraftContext] が `null` を返せば編集、そうでなければ「削除して再編集」。 */
    private fun open(post: Post, redraftContext: suspend () -> RedraftContext?) {
        if (busyStatusId != null || _editor.value != null) return
        busyStatusId = post.statusId
        scope.launch {
            try {
                val source = statusRepository.fetchSource(post.statusId)
                lateinit var editor: ComposerSession
                // ブーストとして載っていたものでも、編集するのは中身
                val target = EditTarget(post.copy(id = post.statusId, boostedBy = null), source, redraftContext())
                editor = create(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), target) {
                    if (_editor.value === editor) close()
                }
                _editor.value = editor
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to load the post source", e)
                _failures.tryEmit(PostEditFailure.EditLoad(e.message ?: e.toString()))
            } finally {
                busyStatusId = null
            }
        }
    }

    /** 編集をやめる (保存した後も)。 */
    fun close() {
        _editor.value?.close()
        _editor.value = null
    }

    /** 編集・削除の最中のものも含めて止める (ログアウト)。以後は使わない。 */
    fun dispose() {
        scope.cancel()
        close()
    }

    /** [post] (自分のポスト) を削除する。確認は呼び出し側で済ませてから呼ぶ。 */
    override fun delete(post: Post) {
        if (busyStatusId != null) return
        busyStatusId = post.statusId
        scope.launch {
            try {
                statusRepository.delete(post.statusId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to delete the post", e)
                _failures.tryEmit(PostEditFailure.Delete(e.message ?: e.toString()))
            } finally {
                busyStatusId = null
            }
        }
    }

    private companion object {
        const val TAG = "PostEditStore"
    }
}
