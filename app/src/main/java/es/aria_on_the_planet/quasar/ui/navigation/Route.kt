package es.aria_on_the_planet.quasar.ui.navigation

import androidx.navigation3.runtime.NavKey
import es.aria_on_the_planet.quasar.domain.model.NotificationType
import es.aria_on_the_planet.quasar.ui.follows.FollowListTab
import es.aria_on_the_planet.quasar.ui.mediaviewer.MediaViewerArgs
import es.aria_on_the_planet.quasar.ui.personal.PersonalPostList
import es.aria_on_the_planet.quasar.ui.reactions.PostReactionsTab
import kotlinx.serialization.Serializable

/**
 * 画面 (Navigation 3 のキー)。引数は画面を開き直す (プロセスの再生成からの復元を含む) のに要る最小限にする
 * (`rememberNavBackStack` が保存する)。
 */
@Serializable
sealed interface Route : NavKey {
    /** メイン画面 (タイムライン)。ログイン中のルート。 */
    @Serializable data object Timeline : Route

    /** ログイン (サーバを入力して OAuth)。ログインしていないときのルート。 */
    @Serializable data object Login : Route

    /** 使っているアカウントにログインし直す (設定のトップから。トークンが無効になったとき等)。 */
    @Serializable data object Relogin : Route

    /** プロフィール。[accountId] は接続中サーバ内の ID。 */
    @Serializable data class Profile(val accountId: String) : Route

    @Serializable data class FollowList(val accountId: String, val tab: FollowListTab) : Route

    /** ハッシュタグのタイムライン。[name] は `#` 無し。 */
    @Serializable data class Hashtag(val name: String) : Route

    /**
     * 通知のユーザー単位のまとめの中身: [accountId] が [statusIds] のポストにした [type] (お気に入り / ブースト)。
     * [statusIds] は通知と同じ新しい順。
     */
    @Serializable data class AccountReactions(
        val accountId: String,
        val type: NotificationType,
        val statusIds: List<String>,
    ) : Route

    /** 自分のお気に入り / ブックマーク / 非公開の返信の一覧 (ドロワーから)。 */
    @Serializable data class PersonalPosts(val list: PersonalPostList) : Route

    /** 検索 (ドロワーから)。 */
    @Serializable data object Search : Route

    /** 自分へのフォローリクエストの一覧 (ドロワーから)。 */
    @Serializable data object FollowRequests : Route

    /** ポストの詳細。ブーストなら中身の ID。 */
    @Serializable data class Post(val statusId: String) : Route

    /** ポストをブースト / お気に入りにしたユーザーの一覧。[statusId] はブーストなら中身の ID。 */
    @Serializable data class PostReactions(val statusId: String, val tab: PostReactionsTab) : Route

    /**
     * ポストの編集履歴の版。[statusId] はブーストなら中身の ID、[index] は最初に出す版 (古い順の 0 始まり)、[language] は
     * ポストの言語 (版には無いので開くときに渡す)。
     */
    @Serializable data class PostHistory(val statusId: String, val index: Int, val language: String? = null) : Route

    /**
     * 他のアプリから共有された URL・`@user@domain` ([query]) を接続中サーバで引いている途中。引けたら行き先の画面
     * (ポスト・プロフィール・ハッシュタグ) に置き換わる。
     */
    @Serializable data class OpenLink(val query: String) : Route

    /**
     * 投稿画面 (クイック投稿バーの無い画面からの返信用)。下書きは共有。[panelDraft] なら詳細のパネルの下書き
     * (パネルの中の画面から開いたとき)。
     */
    @Serializable data class Composer(val panelDraft: Boolean = false) : Route

    /** メディアビューア (下の画面に重ねて表示する)。 */
    @Serializable data class MediaViewer(val args: MediaViewerArgs) : Route

    /** 設定のページ。 */
    @Serializable data object Settings : Route
    @Serializable data object SettingsDisplay : Route
    @Serializable data object SettingsAnimation : Route
    @Serializable data object SettingsTimelines : Route
    @Serializable data object SettingsNotifications : Route
    @Serializable data object SettingsPostMenu : Route
    @Serializable data object SettingsPosting : Route
    @Serializable data object SettingsConfirmations : Route
    @Serializable data object SettingsExperimental : Route
    @Serializable data object SettingsTranslation : Route
    @Serializable data object SettingsUnknownMedia : Route
    @Serializable data object SettingsLicenses : Route

    /** ライセンスの本文。[id] は `LicensedComponent.id` (Maven の依存なら `group:artifact`)。 */
    @Serializable data class SettingsLicense(val id: String) : Route
}
