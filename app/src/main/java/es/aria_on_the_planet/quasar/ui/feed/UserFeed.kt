package es.aria_on_the_planet.quasar.ui.feed

import androidx.lifecycle.ViewModel
import es.aria_on_the_planet.quasar.domain.model.Page
import es.aria_on_the_planet.quasar.domain.model.User
import kotlinx.coroutines.CoroutineScope

/**
 * ユーザーの一覧 (フォロー / フォロワー・リアクションしたユーザー・フォローリクエスト・検索のアカウント)。同じユーザーは
 * 1 回だけ並べる。`max_id` はユーザーの ID ではない (フォロー関係の ID・Link ヘッダ・検索の offset) ので、[fetchPage] が
 * 返す [Page.nextMaxId] でページングする。
 */
fun userFeed(scope: CoroutineScope, fetchPage: suspend (maxId: String?) -> Page<User>): PagedFeed<User, User> =
    PagedFeed<User, User>(
        scope = scope,
        append = appendDistinct(idOf = { it.inServerId }),
        fetchPage = fetchPage,
    )

/** タブごとに [PagedFeed] を持つ ViewModel。タブを指定した読み込みの口をまとめる。 */
abstract class TabbedFeedViewModel<K> : ViewModel() {
    /** [tab] の一覧。まだ無ければ (検索する前等) `null`。 */
    protected abstract fun feedOf(tab: K): PagedFeed<*, *>?

    /** タブを開いたときに呼ぶ。読み込み済みなら何もしない。 */
    fun ensureLoaded(tab: K) {
        feedOf(tab)?.ensureLoaded()
    }

    fun refresh(tab: K) {
        feedOf(tab)?.refresh()
    }

    fun loadMore(tab: K) {
        feedOf(tab)?.loadMore()
    }
}
