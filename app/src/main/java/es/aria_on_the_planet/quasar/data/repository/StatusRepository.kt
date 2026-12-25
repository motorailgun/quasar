package es.aria_on_the_planet.quasar.data.repository

import es.aria_on_the_planet.quasar.data.cache.CachePolicy
import es.aria_on_the_planet.quasar.data.cache.EntityCache
import es.aria_on_the_planet.quasar.data.mapper.toDomain
import es.aria_on_the_planet.quasar.data.mapper.toEditFormParams
import es.aria_on_the_planet.quasar.data.mapper.toFormParams
import es.aria_on_the_planet.quasar.data.remote.MastodonApi
import es.aria_on_the_planet.quasar.data.remote.MastodonApiException
import es.aria_on_the_planet.quasar.data.session.Session
import es.aria_on_the_planet.quasar.domain.model.Page
import es.aria_on_the_planet.quasar.domain.model.Poll
import es.aria_on_the_planet.quasar.domain.model.PostAction
import es.aria_on_the_planet.quasar.domain.model.PostActionType
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.PostDraft
import es.aria_on_the_planet.quasar.domain.model.PostVersion
import es.aria_on_the_planet.quasar.domain.model.StatusSource
import es.aria_on_the_planet.quasar.domain.model.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** 1 つのポストと、その前後のスレッド。 */
data class PostThread(
    /** 古い順。 */
    val ancestors: List<Post>,
    val post: Post,
    /** リプライ (孫以降も含む)。親子関係は [Post.inReplyToId] で辿る。 */
    val descendants: List<Post>,
)

/** 自分の操作 (編集・削除) で変わったポスト。 */
sealed interface PostChange {
    /** [post] に書き換えた。 */
    data class Edited(val post: Post) : PostChange

    /** [statusId] を削除した。 */
    data class Deleted(val statusId: String) : PostChange
}

/** キャッシュから組み立てたスレッド。[isPostFresh] なら本体は取り直さなくてよい。 */
data class CachedThread(val thread: PostThread, val isPostFresh: Boolean)

/**
 * ポストの取得・操作。取得・操作の結果はキャッシュ ([cache]) にも書く。操作 (お気に入り等) は成功した応答だけを書く。
 */
class StatusRepository(
    private val session: Session,
    private val api: MastodonApi,
    private val cache: EntityCache,
) {
    private val changes = MutableSharedFlow<PostChange>(extraBufferCapacity = 16)

    /** 最近取った編集履歴 (ステータス ID → 版の一覧)。版の一覧のシートから版の画面を開くときに取り直さないため。 */
    private val histories = object : LinkedHashMap<String, List<PostVersion>>(MaxCachedHistories, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<PostVersion>>) = size > MaxCachedHistories
    }

    /** 自分の編集・削除で変わったポスト。各画面の一覧の差し替え・削除に使う (どの画面から操作したかに関わらず)。 */
    val postChanges: SharedFlow<PostChange> = changes.asSharedFlow()

    private val republished = MutableSharedFlow<Post>(extraBufferCapacity = 16)

    /** 「削除して再編集」で投稿し直した新しいポスト (元のポストの削除は [postChanges] に流れる)。 */
    val redrafts: SharedFlow<Post> = republished.asSharedFlow()

    /**
     * [statusId] のスレッドを取得する。[post] (キャッシュの本体) を渡すと本体は取らず、スレッド (`/context`) だけを取る。
     * 消された・見られなくなったポスト (404 / 410) はキャッシュからも消して投げ直す。
     */
    suspend fun fetchThread(statusId: String, post: Post? = null): PostThread = coroutineScope {
        val version = cache.issue()
        try {
            val status = if (post == null) async { api.status(session.serverUrl, session.accessToken, statusId) } else null
            val context = async { api.statusContext(session.serverUrl, session.accessToken, statusId) }.await()
            val fetched = status?.await()
            fetched?.let { cache.putStatuses(listOf(it), version) }
            cache.putContext(statusId, context, version)
            PostThread(
                ancestors = context.ancestors.map { it.toDomain() },
                post = fetched?.toDomain() ?: requireNotNull(post),
                descendants = context.descendants.map { it.toDomain() },
            )
        } catch (e: MastodonApiException) {
            if (e.code == 404 || e.code == 410) cache.deleteStatus(statusId)
            throw e
        }
    }

    /**
     * キャッシュにある [statusId] のスレッド。本体が無ければ `null`。スレッドの並びが無い (タイムラインで見ただけ) なら
     * 本体だけ、並びの中でキャッシュから消えたポストは飛ばす。
     */
    suspend fun cachedThread(statusId: String): CachedThread? = withContext(Dispatchers.Default) {
        val post = cache.status(statusId) ?: return@withContext null
        val ids = cache.context(statusId)?.value
        val others = ids?.let { cache.statuses(it.ancestors + it.descendants) }.orEmpty()
        fun posts(ids: List<String>?) = ids.orEmpty().mapNotNull { others[it]?.value?.toDomain() }
        CachedThread(
            thread = PostThread(posts(ids?.ancestors), post.value.toDomain(), posts(ids?.descendants)),
            isPostFresh = post.isFresh(CachePolicy.StatusTtlMillis),
        )
    }

    /** [statusId] の版の一覧 (古い順。最後が今の版)。取ったものはプロセス内で覚えておく ([cachedHistory])。 */
    suspend fun fetchHistory(statusId: String): List<PostVersion> {
        val versions = api.statusHistory(session.serverUrl, session.accessToken, statusId)
            .map { it.toDomain() }
            .sortedBy { it.createdAt }
        synchronized(histories) { histories[statusId] = versions }
        return versions
    }

    /** 最近 [fetchHistory] で取った [statusId] の版の一覧。無ければ `null`。 */
    fun cachedHistory(statusId: String): List<PostVersion>? = synchronized(histories) { histories[statusId] }

    /**
     * [statusIds] のポストを 1 件ずつ取得し、同じ順で返す (同時に [MaxParallelFetches] 件まで)。
     * 消された・見られなくなったポスト (404) は飛ばす。それ以外の失敗 (401 / 403 = ログインし直しが要る、通信エラー・5xx 等)
     * は投げる。
     */
    suspend fun fetchPosts(statusIds: List<String>): List<Post> = coroutineScope {
        val permits = Semaphore(MaxParallelFetches)
        val version = cache.issue()
        val statuses = statusIds.map { id ->
            async {
                permits.withPermit {
                    try {
                        api.status(session.serverUrl, session.accessToken, id)
                    } catch (e: MastodonApiException) {
                        if (e.code == 404) null else throw e
                    }
                }
            }
        }.awaitAll().filterNotNull()
        cache.putStatuses(statuses, version)
        statuses.map { it.toDomain() }
    }

    /** [statusId] をブーストしたアカウント。`max_id` はブーストの ID なので [Page.nextMaxId] を使う。 */
    suspend fun fetchRebloggedBy(statusId: String, maxId: String? = null): Page<User> =
        fetchReactors(statusId, "reblogged_by", maxId)

    /** [statusId] をお気に入りにしたアカウント。`max_id` はお気に入りの ID なので [Page.nextMaxId] を使う。 */
    suspend fun fetchFavouritedBy(statusId: String, maxId: String? = null): Page<User> =
        fetchReactors(statusId, "favourited_by", maxId)

    private suspend fun fetchReactors(statusId: String, reaction: String, maxId: String?): Page<User> =
        cache.fetchLinkedAccounts { api.statusReactors(session.serverUrl, session.accessToken, statusId, reaction, maxId) }

    /** キャッシュにある [statusIds] のポスト (ID → 値)。無いものは含まない。 */
    suspend fun cachedPosts(statusIds: List<String>): Map<String, CacheHit<Post>> = withContext(Dispatchers.Default) {
        cache.statuses(statusIds).mapValues { (_, cached) ->
            CacheHit(cached.value.toDomain(), cached.isFresh(CachePolicy.StatusTtlMillis))
        }
    }

    /** [statusId] の投票 [pollId] に投票して更新後の [Poll] を返す。 */
    suspend fun vote(statusId: String, pollId: String, choices: List<Int>): Poll {
        val version = cache.issue()
        val poll = api.votePoll(session.serverUrl, session.accessToken, pollId, choices)
        cache.updatePoll(statusId, poll, version)
        return poll.toDomain()
    }

    /**
     * [statusId] のポストに [action] を行い、更新後のポストを返す。
     * ブーストの応答はブースト自体の Status だが、[toDomain] で中身の件数・状態が取り出される。
     */
    suspend fun perform(statusId: String, action: PostAction): Post {
        val version = cache.issue()
        return api.statusAction(session.serverUrl, session.accessToken, statusId, action.endpoint)
            .also { cache.putStatuses(listOf(it), version) }
            .toDomain()
    }

    /**
     * [draft] を投稿し、作成されたポストを返す。
     * 同じ [idempotencyKey] での再送は二重に投稿されない (通信エラー後の再試行用)。
     */
    suspend fun publish(draft: PostDraft, idempotencyKey: String): Post {
        val version = cache.issue()
        return api.postStatus(session.serverUrl, session.accessToken, draft.toFormParams(), idempotencyKey)
            .also { cache.putStatuses(listOf(it), version) }
            .toDomain()
    }

    /** 自分のポストの編集前の原文 (本文・CW)。 */
    suspend fun fetchSource(statusId: String): StatusSource {
        val dto = api.statusSource(session.serverUrl, session.accessToken, statusId)
        return StatusSource(text = dto.text, contentWarning = dto.spoilerText)
    }

    /** 自分のポスト [statusId] を [draft] の内容に書き換え、更新後のポストを返す (公開範囲・返信先は変わらない)。 */
    suspend fun edit(statusId: String, draft: PostDraft): Post {
        val version = cache.issue()
        return api.editStatus(session.serverUrl, session.accessToken, statusId, draft.toEditFormParams())
            .also { cache.putStatuses(listOf(it), version) }
            .toDomain()
            .also { changes.tryEmit(PostChange.Edited(it)) }
    }

    /** 「削除して再編集」の新しいポストを投稿する ([redrafts] にも流す)。 */
    suspend fun publishRedraft(draft: PostDraft, idempotencyKey: String): Post =
        publish(draft, idempotencyKey).also { republished.tryEmit(it) }

    /**
     * 自分のポスト [statusId] を削除する。
     *
     * @param allowMissing 既に無くても (404) 成功とみなす (応答を受け取れなかった削除のやり直し等)。
     */
    suspend fun delete(statusId: String, allowMissing: Boolean = false) {
        try {
            api.deleteStatus(session.serverUrl, session.accessToken, statusId)
        } catch (e: MastodonApiException) {
            if (!allowMissing || e.code != 404) throw e
        }
        cache.deleteStatus(statusId)
        changes.tryEmit(PostChange.Deleted(statusId))
    }
}

private const val MaxParallelFetches = 4

private const val MaxCachedHistories = 8

private val PostAction.endpoint: String
    get() = when (type) {
        PostActionType.Boost -> if (undo) "unreblog" else "reblog"
        PostActionType.Favourite -> if (undo) "unfavourite" else "favourite"
        PostActionType.Bookmark -> if (undo) "unbookmark" else "bookmark"
    }

/** [poll] と同じ ID の投票を、引用先も含めて差し替える。 */
fun Post.withPoll(poll: Poll): Post {
    val quoted = quote?.post
    return copy(
        poll = if (this.poll?.id == poll.id) poll else this.poll,
        quote = if (quoted != null) quote.copy(post = quoted.withPoll(poll)) else quote,
    )
}
