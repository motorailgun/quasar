package es.aria_on_the_planet.quasar.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.aria_on_the_planet.quasar.di.AppContainer
import es.aria_on_the_planet.quasar.domain.model.settings.DisplaySettings
import es.aria_on_the_planet.quasar.ui.component.blur.LocalSurfaceBlurEnabled
import es.aria_on_the_planet.quasar.ui.component.blur.BackdropBlurHost
import es.aria_on_the_planet.quasar.ui.component.blur.rememberPowerSaveMode
import es.aria_on_the_planet.quasar.ui.component.dialog.ActionConfirmationHost
import es.aria_on_the_planet.quasar.ui.component.layout.LocalKeyboardHeight
import es.aria_on_the_planet.quasar.ui.component.layout.rememberKeyboardHeight
import es.aria_on_the_planet.quasar.ui.component.link.rememberNewTaskUriHandler
import es.aria_on_the_planet.quasar.ui.component.player.LocalInlinePlayback
import es.aria_on_the_planet.quasar.ui.component.post.LocalHiddenPostMenuItems
import es.aria_on_the_planet.quasar.ui.component.player.rememberInlinePlayback
import es.aria_on_the_planet.quasar.ui.component.time.LocalNow
import es.aria_on_the_planet.quasar.ui.component.time.rememberTickingNow
import es.aria_on_the_planet.quasar.ui.composer.LocalMediaPickerType
import es.aria_on_the_planet.quasar.ui.settings.LocalDisplaySettings
import es.aria_on_the_planet.quasar.ui.theme.QuasarTheme
import es.aria_on_the_planet.quasar.ui.theme.SyncWindowBackground

/**
 * Activity の setContent の最上位 (アプリ本体の MainActivity とデバッグ用ギャラリー)。テーマと端末共通の設定 (表示・ポストのメニューの項目・確認・メディアのピッカー)・表示用の現在時刻 ([LocalNow])・外部リンクの開き方 ([LocalUriHandler]) を提供し、
 * 操作の前の確認のダイアログ ([ActionConfirmationHost]) を出す。メニューの背景のぼかしの元 ([BackdropBlurHost]) も置く。ウィンドウの背景もテーマに合わせる ([SyncWindowBackground])。
 * 端末共通の設定の読み込み前は中身を描かない (既定値で描いてから切り替わらないように。普通は最初のフレームまでに読み終わる)。
 * アカウントごとの設定は待たない (ログアウト中も同じに動く)。
 * 表示設定の UI・文字の倍率は [LocalDensity] を差し替えて効かせる ([scaledBy])。
 *
 * @param display 表示設定を上書きする (デバッグ用ギャラリーが adb の extra で上書きする)。
 */
@Composable
fun QuasarAppContent(
    container: AppContainer,
    display: (DisplaySettings) -> DisplaySettings = { it },
    content: @Composable () -> Unit,
) {
    val settings by container.deviceSettings.settings.collectAsStateWithLifecycle()
    val playback = rememberInlinePlayback(container.okHttpClient)
    val now by rememberTickingNow()
    val keyboardHeight = rememberKeyboardHeight()
    QuasarTheme {
        SyncWindowBackground()
        val loaded = settings
        if (loaded != null) {
            val displaySettings = display(loaded.display)
            CompositionLocalProvider(
                LocalDensity provides LocalDensity.current.scaledBy(displaySettings),
                LocalDisplaySettings provides displaySettings,
                LocalInlinePlayback provides playback,
                LocalNow provides now,
                LocalUriHandler provides rememberNewTaskUriHandler(),
                LocalHiddenPostMenuItems provides loaded.hiddenPostMenuItems,
                LocalMediaPickerType provides loaded.mediaPickerType,
                LocalKeyboardHeight provides keyboardHeight,
            ) {
                // 設定とバッテリーセーバーから決まる。バッテリーセーバー中はどちらもぼかさない
                val blurAllowed = !rememberPowerSaveMode()
                CompositionLocalProvider(LocalSurfaceBlurEnabled provides (displaySettings.surfaceBlur && blurAllowed)) {
                    BackdropBlurHost(enabled = displaySettings.menuBlur && blurAllowed) {
                        ActionConfirmationHost(loaded.confirmations, content)
                    }
                }
            }
        }
    }
}

/**
 * 端末の density に表示設定の倍率を掛けたもの。dp・sp ともに [DisplaySettings.uiScale] 倍、sp はさらに
 * [DisplaySettings.fontScale] 倍 (端末の文字サイズの設定はそのまま残る)。
 */
private fun Density.scaledBy(display: DisplaySettings): Density =
    if (display.uiScale == 1f && display.fontScale == 1f) this
    else Density(density * display.uiScale, fontScale * display.fontScale)
