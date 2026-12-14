package es.aria_on_the_planet.quasar.ui.pullnotification

import android.content.Context
import android.util.Log
import es.aria_on_the_planet.quasar.data.account.AccountKey
import es.aria_on_the_planet.quasar.data.account.StoredAccount
import es.aria_on_the_planet.quasar.data.account.StoredAccounts
import es.aria_on_the_planet.quasar.data.notification.NotificationMarkers
import es.aria_on_the_planet.quasar.data.notification.NotificationReadStore
import es.aria_on_the_planet.quasar.data.settings.AccountSettingsStore
import es.aria_on_the_planet.quasar.data.settings.DeviceSettingsStore
import es.aria_on_the_planet.quasar.domain.model.settings.NotificationCheckInterval
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 設定 (アカウントごとのオン / オフ・端末共通の間隔) とアカウントの一覧に合わせて、確認の予定 ([PullNotificationWorker]) と
 * Android の通知チャンネル ([PullNotificationPoster.syncChannels]) を整える。アプリの起動からずっと見る。
 *
 * * どれかのアカウントがオンなら予定を入れ (間隔を変えたら入れ直す)、全部オフ・ログアウトなら外す。
 * * オフにした (・ログアウトした) アカウントのチャンネルは消し (中の通知も消える)、出した通知の基準も消す (次にオンにしたときに
 *   その間の通知をまとめて出さない)。オンにしたら、その時点の一番新しい通知を基準にする。
 */
class PullNotificationScheduler(
    private val context: Context,
    private val accounts: StateFlow<StoredAccounts>,
    private val deviceSettings: DeviceSettingsStore,
    private val accountSettings: (AccountKey) -> AccountSettingsStore,
    private val readStore: (AccountKey) -> NotificationReadStore,
    private val markersOf: (StoredAccount) -> NotificationMarkers,
    private val poster: PullNotificationPoster,
    private val scope: CoroutineScope,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start() {
        scope.launch {
            val enabledAccounts = accounts.map { it.accounts }.distinctUntilChanged().flatMapLatest { list ->
                if (list.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    combine(list.map { account -> accountSettings(account.key).loaded.map { account to it.pullNotifications } }) {
                        it.toList()
                    }
                }
            }
            combine(enabledAccounts, deviceSettings.loaded.map { it.notificationCheckInterval }) { all, interval -> all to interval }
                .distinctUntilChanged()
                .collect { (all, interval) -> apply(all, interval) }
        }
    }

    private fun apply(all: List<Pair<StoredAccount, Boolean>>, interval: NotificationCheckInterval) {
        val enabled = all.filter { it.second }.map { it.first }
        poster.syncChannels(enabled)
        all.filterNot { it.second }.forEach { (account, _) ->
            readStore(account.key).update { if (it.notifiedId == null) it else it.copy(notifiedId = null) }
        }
        enabled.filter { readStore(it.key).state.notifiedId == null }.forEach(::setBaseline)
        if (enabled.isEmpty()) {
            PullNotificationWorker.cancel(context)
        } else {
            PullNotificationWorker.schedule(context, interval)
        }
    }

    private fun setBaseline(account: StoredAccount) {
        scope.launch {
            try {
                PullNotificationChecker.setBaseline(readStore(account.key), markersOf(account))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 次の確認でまたやる
                Log.w(TAG, "Setting the notification baseline failed: ${e.javaClass.simpleName}")
            }
        }
    }

    private companion object {
        const val TAG = "PullNotificationScheduler"
    }
}
