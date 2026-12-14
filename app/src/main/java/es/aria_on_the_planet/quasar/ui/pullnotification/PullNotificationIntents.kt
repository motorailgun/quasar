package es.aria_on_the_planet.quasar.ui.pullnotification

import android.content.Context
import android.content.Intent
import es.aria_on_the_planet.quasar.MainActivity
import es.aria_on_the_planet.quasar.data.account.AccountKey

/** Android の通知をタップしたとき (MainActivity の `onNewIntent` / 起動の intent)。 */
const val ActionOpenNotification = "es.aria_on_the_planet.quasar.action.OPEN_NOTIFICATION"

private const val ExtraAccountKey = "es.aria_on_the_planet.quasar.extra.ACCOUNT_KEY"
private const val ExtraTargetKind = "es.aria_on_the_planet.quasar.extra.TARGET_KIND"
private const val ExtraTargetId = "es.aria_on_the_planet.quasar.extra.TARGET_ID"

private const val KindPost = "post"
private const val KindProfile = "profile"
private const val KindNotifications = "notifications"

/** 通知をタップして開くもの: アカウント [key] で [target] を開く。 */
data class NotificationOpenRequest(val key: AccountKey, val target: PullNotificationTarget)

/** アカウント [key] で [target] を開く intent (MainActivity は singleTask なので、開いていれば `onNewIntent` に届く)。 */
fun notificationOpenIntent(context: Context, key: AccountKey, target: PullNotificationTarget): Intent {
    val (kind, id) = when (target) {
        is PullNotificationTarget.Post -> KindPost to target.statusId
        is PullNotificationTarget.Profile -> KindProfile to target.accountId
        PullNotificationTarget.Notifications -> KindNotifications to null
    }
    return Intent(ActionOpenNotification)
        .setClass(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        .putExtra(ExtraAccountKey, key.value)
        .putExtra(ExtraTargetKind, kind)
        .putExtra(ExtraTargetId, id)
}

/**
 * 通知のタップの intent なら開くもの。MainActivity は exported なので他のアプリも投げられるが、できるのはアカウントの
 * 切り替えと、そのアカウントでポスト・プロフィール・通知を開くことだけ (キーは端末内の UUID)。
 */
fun Intent.notificationOpenRequest(): NotificationOpenRequest? {
    if (action != ActionOpenNotification) return null
    val key = getStringExtra(ExtraAccountKey)?.takeIf { it.isNotEmpty() }?.let(::AccountKey) ?: return null
    val id = getStringExtra(ExtraTargetId)?.takeIf { it.isNotEmpty() }
    val target = when (getStringExtra(ExtraTargetKind)) {
        KindPost -> id?.let(PullNotificationTarget::Post)
        KindProfile -> id?.let(PullNotificationTarget::Profile)
        KindNotifications -> PullNotificationTarget.Notifications
        else -> null
    } ?: return null
    return NotificationOpenRequest(key, target)
}
