package es.aria_on_the_planet.quasar.ui.pullnotification

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import es.aria_on_the_planet.quasar.QuasarApplication
import es.aria_on_the_planet.quasar.domain.model.settings.NotificationCheckInterval
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * 通知の定期的な確認 (WorkManager の定期実行。最短 15 分、Doze 等で遅れる)。アプリ全体で 1 つで、確認をオンにしている
 * アカウントを順に見る ([PullNotificationChecker])。アプリが前面にある間は何もしない (通知はアプリの中で見える)。
 * 失敗しても次の回に任せる (再試行しない)。
 *
 * プロセスが終わっていれば、このためだけに起きる (`QuasarApplication.onCreate` が先に `AppContainer` を作る)。
 */
class PullNotificationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (isAppInForeground()) return Result.success()
        val container = (applicationContext as QuasarApplication).container
        container.pullNotificationChecker.checkAll()
        return Result.success()
    }

    private suspend fun isAppInForeground(): Boolean = withContext(Dispatchers.Main) {
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    }

    companion object {
        private const val UniqueName = "pull-notifications"

        /** [interval] ごとに確認する (既に予定があれば間隔だけ変える)。 */
        fun schedule(context: Context, interval: NotificationCheckInterval) {
            val request = PeriodicWorkRequestBuilder<PullNotificationWorker>(interval.minutes, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UniqueName, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        /** 確認をやめる (どのアカウントもオフ)。 */
        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UniqueName)
        }
    }
}
