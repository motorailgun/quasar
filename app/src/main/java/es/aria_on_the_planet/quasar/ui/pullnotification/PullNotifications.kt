package es.aria_on_the_planet.quasar.ui.pullnotification

import es.aria_on_the_planet.quasar.data.notification.NotificationReadState
import es.aria_on_the_planet.quasar.domain.model.Notification
import es.aria_on_the_planet.quasar.domain.model.NotificationType
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.User
import es.aria_on_the_planet.quasar.ui.feed.MastodonIdComparator
import java.time.Instant

/*
 * 通知の定期的な確認 (Android の通知に出すもの) の判断。どれも純粋関数 (PullNotificationsTest)。
 */

/** 新しい方の ID (`null` は無いものとして扱う)。 */
fun newerId(a: String?, b: String?): String? = when {
    a == null -> b
    b == null -> a
    MastodonIdComparator.compare(a, b) >= 0 -> a
    else -> b
}

/** [id] が [than] より新しいか ([than] が `null` なら新しい)。 */
fun isNewer(id: String, than: String?): Boolean = than == null || MastodonIdComparator.compare(id, than) > 0

/** 読んだ位置: サーバの読んだ位置 (Mastodon Web 等と共有) と Quasar の中で読んだ位置の新しい方。 */
val NotificationReadState.readId: String? get() = newerId(localReadId, serverReadId)

/**
 * Android の通知に出す通知 (新しい順)。読んだ位置と、前に出した通知 (または確認を始めたときの基準) のどちらよりも新しいもの。
 * [fetched] は新しい順。
 */
fun notificationsToShow(fetched: List<Notification>, state: NotificationReadState): List<Notification> {
    val since = newerId(state.readId, state.notifiedId)
    return fetched.filter { isNewer(it.id, since) }
}

/**
 * Android の通知 1 つ分。同じポストへのお気に入り・ブーストと、フォローは 1 つにまとめる (X の形)。
 *
 * @param key アカウントの中で一意 (通知の tag に使う)。同じポストへの同じ種類は同じキーなので、後の確認で出し直すと前のものを置き換える。
 * @param accounts した人 (新しい順・重複なし)。
 * @param latestId まとめた中で一番新しい通知の ID。読んだ位置がこれ以上になったら消す。
 */
data class PullNotificationItem(
    val key: String,
    val type: NotificationType,
    val accounts: List<User>,
    val post: Post?,
    val latestId: String,
    val latestAt: Instant,
) {
    /** した人の数。 */
    val accountCount: Int get() = accounts.size
}

/** [fetched] (新しい順) を Android の通知の単位にまとめる (新しい順)。 */
fun groupForSystem(fetched: List<Notification>): List<PullNotificationItem> {
    val groups = LinkedHashMap<String, MutableList<Notification>>()
    fetched.forEach { groups.getOrPut(itemKeyOf(it)) { ArrayList() }.add(it) }
    return groups.map { (key, members) ->
        val latest = members.first()
        PullNotificationItem(
            key = key,
            type = latest.type,
            accounts = members.map { it.account }.distinctBy { it.inServerId },
            post = latest.post,
            latestId = latest.id,
            latestAt = latest.createdAt,
        )
    }
}

private fun itemKeyOf(notification: Notification): String {
    val statusId = notification.post?.statusId
    return when (notification.type) {
        NotificationType.Favourite, NotificationType.Reblog ->
            if (statusId != null) "${notification.type.name.lowercase()}:$statusId" else "n:${notification.id}"
        NotificationType.Follow -> "follow"
        else -> "n:${notification.id}"
    }
}

/**
 * 既に出ている同じキーの通知 ([shown]) に [item] を足したもの。した人の数は前の分と合わせて数える (同じ人は 1 人)。
 * 名前・アイコンは [item] の一番新しい人。
 */
fun PullNotificationItem.accountIdsWith(shown: ShownPullNotification?): List<String> =
    (accounts.map { it.inServerId } + shown?.accountIds.orEmpty()).distinct()

/** 出ている Android の通知のうち、この確認で見るもの (通知の extras に入れておいたもの)。 */
data class ShownPullNotification(
    val key: String,
    val latestId: String,
    val accountIds: List<String>,
)

/** 読んだ位置 [readId] までに入った (= 消す) 通知。 */
fun List<ShownPullNotification>.readUpTo(readId: String?): List<ShownPullNotification> =
    if (readId == null) emptyList() else filter { !isNewer(it.latestId, readId) }

/** タップしたときに開くもの。 */
sealed interface PullNotificationTarget {
    data class Post(val statusId: String) : PullNotificationTarget
    data class Profile(val accountId: String) : PullNotificationTarget

    /** 通知のカラム (複数の人のフォロー・まとめの通知)。 */
    data object Notifications : PullNotificationTarget
}

/** [item] をタップしたときに開くもの。 */
fun PullNotificationItem.target(accountCount: Int = this.accountCount): PullNotificationTarget = when (type) {
    NotificationType.Follow, NotificationType.FollowRequest ->
        if (accountCount == 1) PullNotificationTarget.Profile(accounts.first().inServerId) else PullNotificationTarget.Notifications
    else -> post?.let { PullNotificationTarget.Post(it.statusId) }
        ?: PullNotificationTarget.Profile(accounts.first().inServerId)
}

/** 通知の種類ごとの Android の通知チャンネル (アカウントごとに 1 組)。 */
enum class PullNotificationKind {
    Mention,
    Quote,
    Reblog,
    Favourite,
    Follow,
    FollowRequest,
    Status,
    Poll,
    Update,
    Other,
}

val NotificationType.pullKind: PullNotificationKind
    get() = when (this) {
        NotificationType.Mention -> PullNotificationKind.Mention
        NotificationType.Quote -> PullNotificationKind.Quote
        NotificationType.Reblog -> PullNotificationKind.Reblog
        NotificationType.Favourite -> PullNotificationKind.Favourite
        NotificationType.Follow -> PullNotificationKind.Follow
        NotificationType.FollowRequest -> PullNotificationKind.FollowRequest
        NotificationType.Status -> PullNotificationKind.Status
        NotificationType.Poll -> PullNotificationKind.Poll
        NotificationType.Update, NotificationType.QuotedUpdate -> PullNotificationKind.Update
        NotificationType.Unknown -> PullNotificationKind.Other
    }

/** 表示名からカスタム絵文字 (`:shortcode:`) を除いたもの (Android の通知では画像にできない)。空なら acct。 */
fun User.plainName(): String {
    val shortcodes = emojis.mapTo(HashSet()) { it.shortcode }
    val name = ShortcodePattern.replace(displayName) { if (it.groupValues[1] in shortcodes) " " else it.value }
        .replace(Whitespace, " ")
        .trim()
    return name.ifEmpty { screenName }
}

private val ShortcodePattern = Regex(":([a-zA-Z0-9_]+):")
private val Whitespace = Regex("\\s+")
