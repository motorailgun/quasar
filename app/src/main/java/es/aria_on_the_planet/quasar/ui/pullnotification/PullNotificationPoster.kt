package es.aria_on_the_planet.quasar.ui.pullnotification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.graphics.createBitmap
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.data.account.AccountKey
import es.aria_on_the_planet.quasar.data.account.StoredAccount
import es.aria_on_the_planet.quasar.domain.model.NotificationType
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.ui.component.image.loadImageBitmap
import es.aria_on_the_planet.quasar.ui.component.text.postPlainText
import kotlinx.coroutines.CancellationException

/**
 * 通知の確認の結果を Android の通知に出す・消す。見た目は X のアプリの通知を元にしている (記憶からなので細部は今後詰める):
 *
 * * 大きいアイコンはした人のアイコン (丸く切る)。ヘッダの補足 (subText) は自分の `@user@host` (複数アカウントの見分け)。
 * * メンションは題名がした人の名前、本文がポスト。それ以外は題名が「〇〇さんがあなたのポストをお気に入りに登録しました」等の文、
 *   本文が対象のポストの抜粋 (CW があれば警告文)。
 * * 同じポストへのお気に入り・ブーストとフォローは 1 つにまとめ、後から来た分も同じ通知に足す (「〇〇さんと他 N 人が…」)。
 * * アカウントごとに Android の通知のグループ (+ まとめの通知) を分け、チャンネルもアカウント × 種類 ([PullNotificationKind])。
 *
 * どの通知を出したかは通知の extras に入れておき、[shown] で読み戻す (読んだ位置まで消す・まとめに足すため)。
 */
class PullNotificationPoster(context: Context) {
    private val context = context.applicationContext
    private val manager = this.context.getSystemService(NotificationManager::class.java)

    /** 通知を出せるか (権限があり、アプリの通知がオフにされていない)。 */
    fun canPost(): Boolean =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            manager.areNotificationsEnabled()

    /**
     * チャンネルを [enabled] (確認をオンにしているアカウント) に合わせる: それぞれのグループ (名前は `@user@host`) と種類ごとの
     * チャンネルを作り、それ以外のアカウントのグループは消す (中の通知も消える。同じ ID で作り直すと、ユーザーが変えた設定は戻る)。
     */
    fun syncChannels(enabled: List<StoredAccount>) {
        val keep = enabled.mapTo(HashSet()) { groupId(it.key) }
        manager.notificationChannelGroups
            .filter { it.id.startsWith(Prefix) && it.id !in keep }
            .forEach { manager.deleteNotificationChannelGroup(it.id) }
        // グループに入っていない古いチャンネル (グループを消し損ねた等) も消す
        manager.notificationChannels
            .filter { it.id.startsWith(Prefix) && it.group !in keep }
            .forEach { manager.deleteNotificationChannel(it.id) }
        enabled.forEach { account ->
            val group = groupId(account.key)
            manager.createNotificationChannelGroup(NotificationChannelGroup(group, account.label))
            manager.createNotificationChannels(
                PullNotificationKind.entries.map { kind ->
                    NotificationChannel(channelId(account.key, kind), context.getString(kind.nameRes), kind.importance)
                        .apply { this.group = group }
                },
            )
        }
    }

    /** アカウント [key] の出ている通知 (まとめの通知は除く)。 */
    fun shown(key: AccountKey): List<ShownPullNotification> = activeOf(key).mapNotNull { it.shownOrNull() }

    /** アカウント [key] の、読んだ位置 [readId] までに入った通知を消す。残りが無くなればまとめの通知も消す。 */
    fun cancelRead(key: AccountKey, readId: String?) {
        val read = shown(key).readUpTo(readId)
        if (read.isEmpty()) return
        read.forEach { manager.cancel(tagOf(key, it.key), NotificationId) }
        val readKeys = read.mapTo(HashSet()) { it.key }
        // 消した直後は activeNotifications にまだ残っていることがあるので、残りは手元で求める
        val remaining = summaryLinesOf(key).filter { it.itemKey !in readKeys }
        updateSummary(key, remaining.firstNotNullOfOrNull { it.label }, remaining)
    }

    /** アカウント [key] の通知を全部消す。 */
    fun cancelAll(key: AccountKey) {
        activeOf(key).forEach { manager.cancel(it.tag, it.id) }
    }

    /** [account] の [items] (新しい順) を出す。出ている同じキーの通知は置き換え、した人の数は前の分と合わせる。 */
    suspend fun post(account: StoredAccount, items: List<PullNotificationItem>) {
        if (items.isEmpty() || !canPost()) return
        val shownByKey = shown(account.key).associateBy { it.key }
        val posted = ArrayList<SummaryLine>()
        // 古い方から出す (同じ時刻に出ると後に出したものが上に来る)
        for (item in items.asReversed()) {
            val previous = shownByKey[item.key]
            val accountIds = item.accountIdsWith(previous)
            val notification = build(account, item, accountIds, replacing = previous != null)
            try {
                manager.notify(tagOf(account.key, item.key), NotificationId, notification)
            } catch (e: SecurityException) {
                // 確認の途中で権限を取り消された
                Log.w(TAG, "Posting a notification failed: ${e.javaClass.simpleName}")
                return
            }
            posted += SummaryLine(item.key, titleOf(item, accountIds.size), item.latestAt.toEpochMilli(), account.label)
        }
        // 出した直後は activeNotifications にまだ無いことがあるので、手元で合わせる
        val postedKeys = posted.mapTo(HashSet()) { it.itemKey }
        updateSummary(account.key, account.label, summaryLinesOf(account.key).filter { it.itemKey !in postedKeys } + posted)
    }

    private suspend fun build(
        account: StoredAccount,
        item: PullNotificationItem,
        accountIds: List<String>,
        replacing: Boolean,
    ): Notification {
        val count = accountIds.size
        val title = titleOf(item, count)
        val text = textOf(item)
        val builder = Notification.Builder(context, channelId(account.key, item.type.pullKind))
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(android.R.color.system_accent1_600))
            .setContentTitle(title)
            .setSubText(account.label)
            .setWhen(item.latestAt.toEpochMilli())
            .setShowWhen(true)
            .setCategory(Notification.CATEGORY_SOCIAL)
            .setAutoCancel(true)
            .setGroup(groupId(account.key))
            .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
            // まとめた通知に人が足されたときは鳴らし直さない
            .setOnlyAlertOnce(replacing)
            .setContentIntent(openIntent(account.key, item.target(count), tagOf(account.key, item.key)))
            .addExtras(
                android.os.Bundle().apply {
                    putString(ExtraAccount, account.key.value)
                    putString(ExtraItemKey, item.key)
                    putString(ExtraLatestId, item.latestId)
                    putStringArray(ExtraAccountIds, accountIds.toTypedArray())
                },
            )
        if (text != null) {
            builder.setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
        }
        avatarOf(item)?.let(builder::setLargeIcon)
        return builder.build()
    }

    /** 題名。メンションはした人の名前、それ以外は文。 */
    private fun titleOf(item: PullNotificationItem, count: Int): String {
        val name = item.accounts.first().plainName()
        val others = count - 1
        val resources = context.resources
        return when (item.type) {
            NotificationType.Mention -> name
            NotificationType.Favourite ->
                if (others > 0) resources.getQuantityString(R.plurals.notification_favourite_group, others, name, others)
                else context.getString(R.string.notification_favourite, name)
            NotificationType.Reblog ->
                if (others > 0) resources.getQuantityString(R.plurals.notification_reblog_group, others, name, others)
                else context.getString(R.string.notification_reblog, name)
            NotificationType.Follow ->
                if (others > 0) resources.getQuantityString(R.plurals.notification_follow_group, others, name, others)
                else context.getString(R.string.notification_follow, name)
            NotificationType.FollowRequest -> context.getString(R.string.notification_follow_request, name)
            NotificationType.Status -> context.getString(R.string.notification_status, name)
            NotificationType.Poll -> context.getString(R.string.notification_poll)
            NotificationType.Update -> context.getString(R.string.notification_update, name)
            NotificationType.Quote -> context.getString(R.string.notification_quote, name)
            NotificationType.QuotedUpdate -> context.getString(R.string.notification_quoted_update, name)
            NotificationType.Unknown -> context.getString(R.string.notification_unknown, name)
        }
    }

    /** 本文。ポストがあればその抜粋、フォローは相手の `@acct`。 */
    private fun textOf(item: PullNotificationItem): String? {
        item.post?.let { return excerptOf(it) }
        return when (item.type) {
            NotificationType.Follow, NotificationType.FollowRequest ->
                if (item.accountCount == 1) "@${item.accounts.first().screenName}" else null
            else -> null
        }
    }

    private fun excerptOf(post: Post): String? {
        post.contentWarning?.let { return it }
        val text = postPlainText(post.text).trim()
        return when {
            text.isNotEmpty() -> text
            post.mediaAttachments.isNotEmpty() -> context.getString(R.string.pull_notification_media_only)
            else -> null
        }
    }

    /** した人 (一番新しい人) のアイコンを丸く切ったもの。読めなければ `null` (アプリのアイコンだけになる)。 */
    private suspend fun avatarOf(item: PullNotificationItem): Bitmap? {
        val size = context.resources.getDimensionPixelSize(android.R.dimen.notification_large_icon_width)
        val bitmap = try {
            loadImageBitmap(context, item.accounts.first().iconStaticUrl, size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Loading an avatar failed: ${e.javaClass.simpleName}")
            null
        } ?: return null
        return bitmap.circleCropped(size)
    }

    /** まとめの通知の 1 行 (出ている通知 1 つ分)。 */
    private class SummaryLine(val itemKey: String, val title: CharSequence, val whenMillis: Long, val label: String?)

    /** アカウント [key] の出ている通知 (まとめの通知は除く) の行。 */
    private fun summaryLinesOf(key: AccountKey): List<SummaryLine> = activeOf(key).mapNotNull { sbn ->
        val shown = sbn.shownOrNull() ?: return@mapNotNull null
        val extras = sbn.notification.extras
        SummaryLine(
            itemKey = shown.key,
            title = extras.getCharSequence(Notification.EXTRA_TITLE) ?: "",
            whenMillis = sbn.notification.`when`,
            label = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
        )
    }

    /**
     * アカウント [key] のまとめの通知 (グループの見出し) を [lines] (出ている通知) で出し直す。中身は題名を新しい順に並べたもの。
     * 出ている通知が無ければ消す。
     */
    private fun updateSummary(key: AccountKey, label: String?, lines: List<SummaryLine>) {
        val summaryTag = summaryTagOf(key)
        if (lines.isEmpty()) {
            manager.cancel(summaryTag, NotificationId)
            return
        }
        val style = Notification.InboxStyle()
        lines.sortedByDescending { it.whenMillis }.take(MaxSummaryLines).forEach { style.addLine(it.title) }
        val title = context.resources.getQuantityString(R.plurals.pull_notification_summary, lines.size, lines.size)
        val summary = Notification.Builder(context, channelId(key, PullNotificationKind.Other))
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(android.R.color.system_accent1_600))
            .setContentTitle(title)
            .setSubText(label)
            .setStyle(style.setSummaryText(label))
            .setCategory(Notification.CATEGORY_SOCIAL)
            .setAutoCancel(true)
            .setGroup(groupId(key))
            .setGroupSummary(true)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
            .setContentIntent(openIntent(key, PullNotificationTarget.Notifications, summaryTag))
            .build()
        try {
            manager.notify(summaryTag, NotificationId, summary)
        } catch (e: SecurityException) {
            Log.w(TAG, "Posting the summary failed: ${e.javaClass.simpleName}")
        }
    }

    private fun openIntent(key: AccountKey, target: PullNotificationTarget, tag: String): PendingIntent =
        PendingIntent.getActivity(
            context,
            tag.hashCode(),
            notificationOpenIntent(context, key, target),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun activeOf(key: AccountKey): List<StatusBarNotification> {
        val prefix = "$Prefix${key.value}:"
        return manager.activeNotifications.filter { it.tag?.startsWith(prefix) == true }
    }

    private fun StatusBarNotification.shownOrNull(): ShownPullNotification? {
        val extras = notification.extras
        val itemKey = extras.getString(ExtraItemKey) ?: return null
        val latestId = extras.getString(ExtraLatestId) ?: return null
        return ShownPullNotification(itemKey, latestId, extras.getStringArray(ExtraAccountIds)?.toList().orEmpty())
    }

    private companion object {
        const val TAG = "PullNotificationPoster"

        /** チャンネル・グループの ID と通知の tag の頭 (後ろにアカウントのキー)。 */
        const val Prefix = "pull:"

        /** 通知の ID (どれも tag で区別する)。 */
        const val NotificationId = 1

        const val MaxSummaryLines = 5

        const val ExtraAccount = "es.aria_on_the_planet.quasar.pull.ACCOUNT"
        const val ExtraItemKey = "es.aria_on_the_planet.quasar.pull.ITEM_KEY"
        const val ExtraLatestId = "es.aria_on_the_planet.quasar.pull.LATEST_ID"
        const val ExtraAccountIds = "es.aria_on_the_planet.quasar.pull.ACCOUNT_IDS"

        fun groupId(key: AccountKey) = "$Prefix${key.value}"

        fun channelId(key: AccountKey, kind: PullNotificationKind) = "$Prefix${key.value}:${kind.name.lowercase()}"

        fun tagOf(key: AccountKey, itemKey: String) = "$Prefix${key.value}:$itemKey"

        fun summaryTagOf(key: AccountKey) = "$Prefix${key.value}:summary"
    }
}

/** チャンネルの名前。 */
private val PullNotificationKind.nameRes: Int
    get() = when (this) {
        PullNotificationKind.Mention -> R.string.pull_channel_mention
        PullNotificationKind.Quote -> R.string.pull_channel_quote
        PullNotificationKind.Reblog -> R.string.pull_channel_reblog
        PullNotificationKind.Favourite -> R.string.pull_channel_favourite
        PullNotificationKind.Follow -> R.string.pull_channel_follow
        PullNotificationKind.FollowRequest -> R.string.pull_channel_follow_request
        PullNotificationKind.Status -> R.string.pull_channel_status
        PullNotificationKind.Poll -> R.string.pull_channel_poll
        PullNotificationKind.Update -> R.string.pull_channel_update
        PullNotificationKind.Other -> R.string.pull_channel_other
    }

/** チャンネルを作るときの重要度 (作った後はユーザーが変える。アプリからは変えられない)。メンションだけ画面の上に出す。 */
private val PullNotificationKind.importance: Int
    get() = when (this) {
        PullNotificationKind.Mention -> NotificationManager.IMPORTANCE_HIGH
        PullNotificationKind.Update, PullNotificationKind.Other -> NotificationManager.IMPORTANCE_LOW
        else -> NotificationManager.IMPORTANCE_DEFAULT
    }

private fun Bitmap.circleCropped(size: Int): Bitmap {
    val output = createBitmap(size, size)
    val scale = size.toFloat() / minOf(width, height)
    val shader = BitmapShader(this, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        setLocalMatrix(
            android.graphics.Matrix().apply {
                setScale(scale, scale)
                postTranslate((size - width * scale) / 2f, (size - height * scale) / 2f)
            },
        )
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
    Canvas(output).drawCircle(size / 2f, size / 2f, size / 2f, paint)
    return output
}
