package es.aria_on_the_planet.quasar.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.domain.model.settings.AccountSettings
import es.aria_on_the_planet.quasar.domain.model.settings.NotificationCheckInterval
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import es.aria_on_the_planet.quasar.ui.component.settings.SettingsChoiceItem
import es.aria_on_the_planet.quasar.ui.component.settings.SettingsFooter
import es.aria_on_the_planet.quasar.ui.component.settings.SettingsGroup
import es.aria_on_the_planet.quasar.ui.component.settings.SettingsNavigationItem
import es.aria_on_the_planet.quasar.ui.component.settings.SettingsScaffold
import es.aria_on_the_planet.quasar.ui.component.settings.SettingsSwitchItem

/**
 * 通知 (アカウントの設定): 新しい通知を定期的に確認して Android の通知に出すか (このアカウント) と、確認する間隔 (全アカウント共通)。
 * オンにするときに通知の権限を求め、断られたらオンにしない。権限が無い・アプリの通知がオフなら、Android の設定を開く項目を出す。
 */
@Composable
fun NotificationSettingsPage(
    settings: AccountSettings,
    update: UpdateAccountSettings,
    interval: NotificationCheckInterval,
    updateInterval: (NotificationCheckInterval) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var canPost by remember { mutableStateOf(canPostNotifications(context)) }
    // 権限を断られた (二度目以降は Android がダイアログを出さずに断る) ら、オフのままでも Android の設定を開く項目を出す
    var denied by remember { mutableStateOf(false) }
    // Android の設定から戻ったとき (許可を変えたかもしれない) に読み直す
    LifecycleResumeEffect(Unit) {
        canPost = canPostNotifications(context)
        onPauseOrDispose {}
    }
    val contract = remember { ActivityResultContracts.RequestPermission() }
    val permission = rememberLauncherForActivityResult(contract) { granted ->
        canPost = canPostNotifications(context)
        denied = !granted
        if (granted) update { it.copy(pullNotifications = true) }
    }
    SettingsScaffold(title = stringResource(R.string.settings_notifications), onBack = onBack) {
        SettingsGroup(title = null) {
            SettingsSwitchItem(
                title = stringResource(R.string.settings_pull_notifications),
                summary = stringResource(R.string.settings_pull_notifications_summary),
                checked = settings.pullNotifications,
                onCheckedChange = { checked ->
                    when {
                        !checked -> update { it.copy(pullNotifications = false) }
                        hasNotificationPermission(context) -> update { it.copy(pullNotifications = true) }
                        else -> permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
            )
            SettingsChoiceItem(
                title = stringResource(R.string.settings_pull_interval),
                options = NotificationCheckInterval.entries,
                selected = interval,
                label = { intervalLabel(it) },
                onSelect = updateInterval,
                enabled = settings.pullNotifications,
            )
            if ((settings.pullNotifications || denied) && !canPost) {
                SettingsNavigationItem(
                    title = stringResource(R.string.settings_pull_notifications_blocked),
                    summary = stringResource(R.string.settings_pull_notifications_blocked_summary),
                    icon = Symbols.Outlined.Notifications,
                    onClick = { openAppNotificationSettings(context) },
                )
            }
            SettingsNavigationItem(
                title = stringResource(R.string.settings_pull_channels),
                summary = stringResource(R.string.settings_pull_channels_summary),
                onClick = { openAppNotificationSettings(context) },
                enabled = settings.pullNotifications,
            )
        }
        SettingsFooter(stringResource(R.string.settings_pull_notifications_footer))
    }
}

@Composable
private fun intervalLabel(interval: NotificationCheckInterval): String {
    val minutes = interval.minutes.toInt()
    return if (minutes % 60 == 0) {
        pluralStringResource(R.plurals.settings_pull_interval_hours, minutes / 60, minutes / 60)
    } else {
        pluralStringResource(R.plurals.settings_pull_interval_minutes, minutes, minutes)
    }
}

private fun hasNotificationPermission(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

/** 通知を出せるか (権限があり、Android の設定でアプリの通知がオフにされていない)。 */
private fun canPostNotifications(context: Context): Boolean =
    hasNotificationPermission(context) && NotificationManagerCompat.from(context).areNotificationsEnabled()

/** Android の設定のこのアプリの通知のページ (チャンネルの一覧もここ)。 */
private fun openAppNotificationSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}
