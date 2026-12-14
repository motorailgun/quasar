package es.aria_on_the_planet.quasar.ui.pullnotification

import android.util.Log
import es.aria_on_the_planet.quasar.data.account.AccountKey
import es.aria_on_the_planet.quasar.data.account.StoredAccount
import es.aria_on_the_planet.quasar.data.notification.NotificationMarkers
import es.aria_on_the_planet.quasar.data.notification.NotificationReadStore
import es.aria_on_the_planet.quasar.data.remote.MastodonApiException
import kotlinx.coroutines.CancellationException

/**
 * 通知の確認 1 回分 ([PullNotificationWorker] が呼ぶ)。確認をオンにしているアカウントごとに:
 *
 * 1. サーバの読んだ位置 (Mastodon Web 等と共有) を読み、手元の値 ([NotificationReadStore]) を進める。
 * 2. 読んだ位置 (サーバと Quasar の中の新しい方) までに入った Android の通知を消す (Web で読んだら消える)。
 * 3. 読んだ位置と前に出した通知のどちらよりも新しい通知 (v1、最大 40 件) を Android の通知に出す。
 *
 * 確認を始めたばかり (出した通知の基準が無い) なら、今の一番新しい通知を基準にするだけで出さない (前からある未読を
 * まとめて出さない)。使っていないアカウントの依存 (キャッシュの DB) は作らない。
 */
class PullNotificationChecker(
    private val accounts: () -> List<StoredAccount>,
    private val isEnabled: suspend (AccountKey) -> Boolean,
    private val readStore: (AccountKey) -> NotificationReadStore,
    private val markersOf: (StoredAccount) -> NotificationMarkers,
    private val poster: PullNotificationPoster,
) {
    suspend fun checkAll() {
        if (!poster.canPost()) return
        accounts().forEach { account ->
            if (!isEnabled(account.key)) return@forEach
            try {
                check(account)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 通信の失敗・トークンの無効等。次の確認でまたやる (トークン・本文はログに出さない)
                val code = (e as? MastodonApiException)?.let { " (HTTP ${it.code})" }.orEmpty()
                Log.w(TAG, "Checking notifications failed: ${e.javaClass.simpleName}$code")
            }
        }
    }

    private suspend fun check(account: StoredAccount) {
        val store = readStore(account.key)
        val markers = markersOf(account)
        val serverReadId = markers.readId()
        val state = store.update { it.copy(serverReadId = newerId(it.serverReadId, serverReadId)) }
        poster.cancelRead(account.key, state.readId)
        if (state.notifiedId == null) {
            setBaseline(store, markers)
            return
        }
        val fetched = markers.newerThan(newerId(state.readId, state.notifiedId))
        val toShow = notificationsToShow(fetched, state)
        if (toShow.isEmpty()) return
        poster.post(account, groupForSystem(toShow).take(MaxItemsPerCheck))
        store.update { it.copy(notifiedId = newerId(it.notifiedId, toShow.first().id)) }
    }

    companion object {
        private const val TAG = "PullNotificationChecker"

        /** 1 回の確認で出す Android の通知の数の上限 (それより古いものは出さない。読めば消えるまとめの通知にも数えない)。 */
        const val MaxItemsPerCheck = 10

        /**
         * 確認を始めたときの基準: 今の一番新しい通知 (無ければ読んだ位置)。これより前の通知は出さない。
         * 読めなければ基準は無いまま (次の確認でまたやる)。
         */
        suspend fun setBaseline(store: NotificationReadStore, markers: NotificationMarkers) {
            val newest = markers.newerThan(null, limit = 1).firstOrNull()?.id
            store.update { state ->
                if (state.notifiedId != null) state else state.copy(notifiedId = newerId(newest, state.readId) ?: NoNotifications)
            }
        }

        /** 通知が 1 件も無いときの基準 (どの ID よりも古い)。 */
        private const val NoNotifications = "0"
    }
}
