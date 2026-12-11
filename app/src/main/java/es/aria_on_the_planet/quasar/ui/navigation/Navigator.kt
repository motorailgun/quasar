package es.aria_on_the_planet.quasar.ui.navigation

import androidx.compose.runtime.staticCompositionLocalOf
import es.aria_on_the_planet.quasar.domain.model.NotificationType
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.User
import es.aria_on_the_planet.quasar.ui.component.media.MediaClick
import es.aria_on_the_planet.quasar.ui.follows.FollowListTab
import es.aria_on_the_planet.quasar.ui.mediaviewer.MediaViewerArgs
import es.aria_on_the_planet.quasar.ui.personal.PersonalPostList
import es.aria_on_the_planet.quasar.ui.reactions.PostReactionsTab

/**
 * 画面からの遷移の口。画面 (`ProfileScreen` 等) はコールバックで遷移を受けるので、コールバックはここから組み立てる。
 * 実装は `QuasarNavHost` (バックスタックに積む)。デバッグ用ギャラリーは自前の実装を置く。
 */
interface Navigator {
    fun openProfile(user: User)
    /** [statusId] はブーストなら中身の ID ([Post.statusId])。 */
    fun openPost(statusId: String)

    /** [name] は `#` 無し。 */
    fun openHashtag(name: String)
    fun openFollowList(accountId: String, tab: FollowListTab)

    /** 通知のユーザー単位のまとめ ([account] が [posts] にした [type]) の中身。 */
    fun openAccountReactions(account: User, type: NotificationType, posts: List<Post>)

    /** [post] (ブーストなら中身) をブースト / お気に入りにしたユーザーの一覧。 */
    fun openPostReactions(post: Post, tab: PostReactionsTab)

    /**
     * ポスト [statusId] (ブーストなら中身の ID) の編集履歴の版 [index] (古い順の 0 始まり)。[language] はポストの言語
     * (版には言語が無いので、文字の字形を合わせるために渡す)。
     */
    fun openPostHistory(statusId: String, index: Int, language: String?)

    /** 投稿画面 (下書きは共有)。[panelDraft] なら詳細のパネルの下書きを書く。 */
    fun openComposer(panelDraft: Boolean = false)

    /**
     * 添付メディアのタップ。メディアビューアで開く。unknown もビューアで種類を調べ、分からなければそこからブラウザで開く
     * (`UnknownPage`)。開く側の画面のインライン再生は、呼び出し元 (`MediaAttachments`) が止めている。
     */
    fun openMedia(click: MediaClick)

    /** メディアビューア。ポストの添付以外 (プロフィールのアイコン等) はこちらを直接使う。 */
    fun openMediaViewer(args: MediaViewerArgs)
    fun openSettings()

    /** 自分のお気に入り / ブックマーク / 非公開の返信の一覧。 */
    fun openPersonalPosts(list: PersonalPostList)
    fun openFollowRequests()
    fun openSearch()

    /** 使っているアカウントのログインし直し (トークンが使えなくなったとき)。 */
    fun openRelogin()

    /** 今の画面を閉じる (一番下の画面ならアプリを閉じる)。 */
    fun back()
}

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("Navigator is not provided") }
