package es.aria_on_the_planet.quasar.ui.component.composer

import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.photopicker.EmbeddedPhotoPickerFeatureInfo
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.photopicker.embedded.compose.EmbeddedPhotoPicker
import androidx.photopicker.embedded.compose.ExperimentalPhotoPickerComposeApi
import androidx.photopicker.embedded.compose.rememberEmbeddedPhotoPickerState

/**
 * 埋め込みの Photo Picker の中身。入れ物 (下からのシート [MediaPickerSheet] / 下端のパネル [MediaPickerPanel]) に載せて使う。
 * 権限は要らず、選んだメディアだけが読める。
 *
 * 選択はその場で反映する: 選ぶたびに [onSelect]、選択を外すたびに [onDeselect]。[attached] (既に添付しているもの) は
 * 開いたときに選択済みとして出し、開いている間に添付から外されたものはピッカーでも選択を外す。
 *
 * NOTE: `androidx.photopicker` (`photopicker-embedded-compose`) は alpha。API が変わったらこのファイルだけで吸収する。
 *
 * 見た目はピッカー側 (別プロセス) が描くので、こちらから変えられるのはアクセントカラーとダーク / ライトのみ。タブの配置等は
 * 変えられない。アクセントカラーは渡さない: 渡さなければピッカーは OS の dynamic color (アプリと同じ配色) で描く。渡すと
 * 文字の色を輝度で決められて (ダークの primary に白文字) 読みにくくなり、範囲外の色 (モノクロのテーマの白・黒) では
 * セッションが開かない。
 *
 * ピッカーは SurfaceView で、ウィンドウより上 (`setZOrderOnTop`) に出る。Compose の部品は上に重ねられず、角丸の切り抜きも
 * 透明度も効かない。別のウィンドウ (シート) に載せないなら、覆われたら (`LocalInForeground`) 呼び出し側が外す。
 *
 * @param maxItems 選べる最大数 (既に選択済みの分を含む)。
 * @param expanded 全体表示 (アルバム等のタブ・Done 付き) か、簡易表示か。
 * @param collapsedModeScrolling 簡易表示のままグリッドをスクロールさせる (SDK 拡張 23 以上。無い端末では効かない)。既定では
 *   ピッカーは簡易表示のグリッドのスクロールを切り、縦のスワイプをこちらのウィンドウに渡す (シートを引き上げる前提)。
 * @param onDone 完了 (Done) を押した。
 * @param onError セッションが開けない等。1 つの失敗で何度も来ることがある (ピッカーのプロセスが落ちると、接続の切断と
 *   Binder の死亡の 2 回)。
 */
@OptIn(ExperimentalPhotoPickerComposeApi::class)
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@RequiresExtension(extension = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, version = 15)
@Composable
fun EmbeddedMediaPicker(
    attached: Set<Uri>,
    maxItems: Int,
    expanded: Boolean,
    onSelect: (List<Uri>) -> Unit,
    onDeselect: (List<Uri>) -> Unit,
    onDone: () -> Unit,
    onError: (Throwable) -> Unit,
    modifier: Modifier = Modifier,
    collapsedModeScrolling: Boolean = false,
    darkTheme: Boolean = isSystemInDarkTheme(),
) {
    val pickerState = rememberEmbeddedPhotoPickerState(
        initialMediaSelection = remember { attached },
        onUriPermissionGranted = onSelect,
        onUriPermissionRevoked = onDeselect,
        onSelectionComplete = onDone,
        onError = onError,
    )
    // 選んでから添付に入るまでは少しかかる (読み込みが裏で走る) ので、外すのは前に添付にあって今は無いものだけ
    var previousAttached by remember { mutableStateOf(attached) }
    LaunchedEffect(attached) {
        val removed = (previousAttached - attached).filter { it in pickerState.selectedMedia }
        previousAttached = attached
        if (removed.isNotEmpty()) pickerState.deselectUris(removed)
    }
    LaunchedEffect(pickerState, expanded) { pickerState.isExpanded = expanded }
    val featureInfo = remember(maxItems, darkTheme, collapsedModeScrolling) {
        EmbeddedPhotoPickerFeatureInfo.Builder()
            .setMimeTypes(listOf("image/*", "video/*"))
            .setMaxSelectionLimit(maxItems.coerceIn(1, MediaStore.getPickImagesMaxLimit()))
            // ダーク / ライトはアプリ (設定のテーマ) に合わせて明示する (渡さないとダークの面にライトのピッカーが出た)
            .setThemeNightMode(if (darkTheme) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
            .apply {
                if (collapsedModeScrolling && isCollapsedScrollingPhotoPickerAvailable()) {
                    setCollapsedModeScrollingEnabled(true)
                }
            }
            .build()
    }
    EmbeddedPhotoPicker(state = pickerState, embeddedPhotoPickerFeatureInfo = featureInfo, modifier = modifier)
}
