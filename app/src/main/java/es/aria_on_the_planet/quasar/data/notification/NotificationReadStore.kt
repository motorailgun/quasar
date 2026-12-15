package es.aria_on_the_planet.quasar.data.notification

import android.content.Context
import android.content.SharedPreferences
import es.aria_on_the_planet.quasar.data.account.AccountKey
import java.io.File

/**
 * アカウント 1 つ分の、通知をどこまで読んだか・どこまで Android の通知に出したか ([NotificationReadState])。
 * アカウントごとの SharedPreferences のファイル (`notification_read_<AccountKey>`) に置く。機密情報は無い。
 *
 * 画面 (通知のカラム) と裏の確認 (`PullNotificationWorker`) が同じものを使うので、`AppContainer` がキーごとに 1 つ持つ。
 * 値の大小 (ID の比較) はここでは見ない。書き換えは [update] でまとめて行う (同時に書いても片方が消えない)。
 */
class NotificationReadStore(context: Context, key: AccountKey) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(fileName(key), Context.MODE_PRIVATE)

    @Volatile
    private var cached: NotificationReadState = read()

    /** 今の値。 */
    val state: NotificationReadState get() = cached

    /** [transform] で書き換える。変わらなければ書かない。 */
    fun update(transform: (NotificationReadState) -> NotificationReadState): NotificationReadState = synchronized(this) {
        val before = cached
        val after = transform(before)
        if (after != before) {
            cached = after
            prefs.edit().apply {
                putOrRemove(KeyLocalRead, after.localReadId)
                putOrRemove(KeyServerRead, after.serverReadId)
                putOrRemove(KeyNotified, after.notifiedId)
                putLong(KeyMarkerSentAt, after.markerSentAtMillis)
            }.apply()
        }
        after
    }

    private fun read() = NotificationReadState(
        localReadId = prefs.getString(KeyLocalRead, null),
        serverReadId = prefs.getString(KeyServerRead, null),
        notifiedId = prefs.getString(KeyNotified, null),
        markerSentAtMillis = prefs.getLong(KeyMarkerSentAt, 0L),
    )

    private fun SharedPreferences.Editor.putOrRemove(key: String, value: String?) {
        if (value == null) remove(key) else putString(key, value)
    }

    companion object {
        private const val FilePrefix = "notification_read_"
        private const val KeyLocalRead = "local_read_id"
        private const val KeyServerRead = "server_read_id"
        private const val KeyNotified = "notified_id"
        private const val KeyMarkerSentAt = "marker_sent_at"

        private fun fileName(key: AccountKey) = FilePrefix + key.value

        /** アカウント [key] のファイルを消す (ログアウト。消す前に [NotificationReadStore] を使い終えておく)。 */
        fun delete(context: Context, key: AccountKey) {
            context.applicationContext.deleteSharedPreferences(fileName(key))
        }

        /** ファイルのあるアカウントのキー (ログアウトの途中で終わって残ったものを消すのに使う)。 */
        fun accountNames(context: Context): List<String> {
            val directory = File(context.applicationContext.dataDir, "shared_prefs")
            return directory.listFiles().orEmpty().map { it.name }
                .filter { it.startsWith(FilePrefix) && it.endsWith(".xml") }
                .map { it.removePrefix(FilePrefix).removeSuffix(".xml") }
        }
    }
}

/**
 * 通知をどこまで読んだか・出したか。ID はどれも通知の ID (Mastodon の通知の ID は数値の文字列)。
 *
 * @param localReadId Quasar の通知のカラムで読んだ位置 (先頭を見ていたときの一番新しい通知)。サーバに送る前でも裏の確認は
 *   これより古いものを出さない (送るのは 5 分おき)。
 * @param serverReadId サーバの読んだ位置 (`/api/v1/markers` の `notifications`) として最後に知った値 (読んだか送ったもの)。
 * @param notifiedId Android の通知に出した一番新しい通知の ID。確認をオンにしたときは、その時点の一番新しい通知
 *   (それより前のものは出さない)。`null` ならまだ基準が無い。
 * @param markerSentAtMillis 最後にサーバに読んだ位置を送った時刻 (端末の時計のミリ秒。送っていなければ 0)。
 */
data class NotificationReadState(
    val localReadId: String? = null,
    val serverReadId: String? = null,
    val notifiedId: String? = null,
    val markerSentAtMillis: Long = 0L,
)
