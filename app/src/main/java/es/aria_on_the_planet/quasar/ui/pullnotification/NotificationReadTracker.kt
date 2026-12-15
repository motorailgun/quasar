package es.aria_on_the_planet.quasar.ui.pullnotification

import android.util.Log
import es.aria_on_the_planet.quasar.data.account.AccountKey
import es.aria_on_the_planet.quasar.data.notification.NotificationMarkers
import es.aria_on_the_planet.quasar.data.notification.NotificationReadState
import es.aria_on_the_planet.quasar.data.notification.NotificationReadStore
import es.aria_on_the_planet.quasar.data.remote.MastodonApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow

/** 通知のカラムの今の様子: 一覧の先頭を表示しているか ([atTop]) と、一覧の一番新しい通知の ID ([newestId]。無ければ `null`)。 */
data class NotificationReadPosition(val atTop: Boolean, val newestId: String?)

/**
 * 通知のカラムで読んだ位置を手元 ([NotificationReadStore]) とサーバ (`/api/v1/markers`。Mastodon Web と共有) に書く。
 * 条件は Mastodon Web に合わせ、カラムが見えていて一覧の先頭を表示しているときの一番新しい通知までを読んだことにする。
 *
 * * 手元の値はその都度進め、その位置までの Android の通知を消す (裏の確認もこれより古いものは出さない)。
 * * サーバに送るのは、カラムを開いたとき (開いている間に先頭に来たときも) に 1 回だけで、前に送ってから [MarkerInterval] 以上
 *   経っているときだけ (頻繁に送らない。Web も 5 分おき)。開いたときにまずサーバの値を読み、それより進んでいなければ送らない。
 *
 * @param now 今の時刻 (ミリ秒)。
 */
class NotificationReadTracker(
    private val key: AccountKey,
    private val markers: NotificationMarkers,
    private val store: NotificationReadStore,
    private val poster: PullNotificationPoster,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /**
     * カラムが見えている間 (画面が前面にある間) ずっと呼んでおく ([position] を collect する)。呼び出し側のコルーチンが
     * キャンセルされたら (カラムが隠れた・裏に回った) 終わる。次に見えたらまた呼ぶ (= 開いた)。
     */
    suspend fun trackWhileVisible(position: Flow<NotificationReadPosition>) {
        refreshServerReadId()
        var pendingSend = true
        var cancelledUpTo: String? = null
        position.collect { (atTop, newestId) ->
            if (!atTop || newestId == null) return@collect
            val state = store.update { it.copy(localReadId = newerId(it.localReadId, newestId)) }
            if (state.readId != cancelledUpTo) {
                cancelledUpTo = state.readId
                poster.cancelRead(key, state.readId)
            }
            if (pendingSend) {
                pendingSend = false
                val localReadId = state.localReadId
                if (localReadId != null && shouldSendMarker(state, now())) send(localReadId)
            }
        }
    }

    private suspend fun refreshServerReadId() {
        try {
            val serverReadId = markers.readId()
            store.update { it.copy(serverReadId = newerId(it.serverReadId, serverReadId)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 読めなければ前に知った値で決める
            Log.w(TAG, "Reading the notification marker failed: ${e.javaClass.simpleName}")
        }
    }

    private suspend fun send(lastReadId: String) {
        try {
            val saved = markers.save(lastReadId)
            store.update {
                it.copy(serverReadId = newerId(it.serverReadId, newerId(saved, lastReadId)), markerSentAtMillis = now())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 409 (同時に書かれた) を含め、次に開いたときに送り直す (手元の値は進めてあるので、裏の確認には効いている)
            val code = (e as? MastodonApiException)?.let { " (HTTP ${it.code})" }.orEmpty()
            Log.w(TAG, "Saving the notification marker failed: ${e.javaClass.simpleName}$code")
        }
    }

    companion object {
        private const val TAG = "NotificationReadTracker"

        /** サーバに読んだ位置を送る最短の間隔 (ミリ秒)。 */
        const val MarkerInterval = 5 * 60 * 1000L

        /**
         * サーバに読んだ位置を送るか: 手元で読んだ位置がサーバの値より進んでいて、前に送ってから [MarkerInterval] 以上経っている
         * (端末の時計が戻っていても送る)。
         */
        fun shouldSendMarker(state: NotificationReadState, nowMillis: Long): Boolean {
            val local = state.localReadId ?: return false
            if (!isNewer(local, state.serverReadId)) return false
            val elapsed = nowMillis - state.markerSentAtMillis
            return elapsed >= MarkerInterval || elapsed < 0
        }
    }
}
