package es.aria_on_the_planet.quasar.data.settings

import android.app.UiModeManager
import android.content.Context
import es.aria_on_the_planet.quasar.domain.model.settings.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/**
 * 設定のテーマ ([ThemeMode]) をアプリの night mode として OS に設定する (`UiModeManager.setApplicationNightMode`、API 31+)。
 * Configuration の uiMode ごと変わるので、Compose (`isSystemInDarkTheme`) だけでなく、Compose が描く前のウィンドウの背景
 * (`values-night` のテーマ)・システムバーのアイコンの色 (`enableEdgeToEdge`)・埋め込みの Photo Picker も揃う。
 * 変わると Activity は作り直される (端末のダークテーマを切り替えたときと同じ)。
 *
 * OS は値を覚えているので、次の起動では設定の読み込みを待たずに最初から正しいテーマで開く。保存の元は設定 (DataStore) で、
 * 起動時に OS の値とずれていたら (データの削除等) 設定に合わせる。
 */
fun syncThemeMode(context: Context, settings: DeviceSettingsStore, scope: CoroutineScope) {
    val uiModeManager = context.getSystemService(UiModeManager::class.java) ?: return
    settings.loaded
        .map { it.display.themeMode.nightMode }
        .distinctUntilChanged()
        // 今の値を読む API は無いので起動時にも 1 回設定する。結果の Configuration が変わらなければ Activity は作り直されない
        .onEach(uiModeManager::setApplicationNightMode)
        .launchIn(scope)
}

private val ThemeMode.nightMode: Int
    get() = when (this) {
        ThemeMode.System -> UiModeManager.MODE_NIGHT_AUTO
        ThemeMode.Light -> UiModeManager.MODE_NIGHT_NO
        ThemeMode.Dark -> UiModeManager.MODE_NIGHT_YES
    }
