package es.aria_on_the_planet.quasar.ui.component.composer

import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.ext.SdkExtensions
import android.provider.MediaStore
import android.widget.photopicker.EmbeddedPhotoPickerFeatureInfo
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.photopicker.compose.EmbeddedPhotoPicker
import androidx.photopicker.compose.ExperimentalPhotoPickerComposeApi
import androidx.photopicker.compose.rememberEmbeddedPhotoPickerState
import kotlinx.coroutines.launch

/**
 * 埋め込みの Photo Picker が使えるか (Android 14 以上 + SDK 拡張 15 以上)。使えなければ設定 (実験的機能) のスイッチを
 * グレーアウトし、オンでも OS 標準の Photo Picker (`PickMultipleVisualMedia`) を別画面で開く。
 */
@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
fun isEmbeddedPhotoPickerAvailable(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) >= 15

/**
 * Photo Picker を埋め込んだ下からのシート。最初は半分の高さで開き、引き上げるとピッカーも全体表示
 * (アルバム等のタブ付き) に切り替わる。権限は要らず、選んだメディアだけが読める。
 *
 * 選択はその場で反映する: 選ぶたびに [onSelect]、選択を外すたびに [onDeselect] が呼ばれる。
 * [selected] (既に添付しているもの) は選択済みとして表示する。完了 (Done) で閉じる。
 *
 * NOTE: `androidx.photopicker` は alpha。API が変わったらこのファイルだけで吸収する。
 *
 * 見た目はピッカー側が描くので、こちらから変えられるのはアクセントカラーとダーク / ライトのみ。タブの配置等は変えられない。
 * アクセントカラーは渡さない: 渡さなければピッカーは OS の dynamic color (アプリと同じ配色) で描く。渡すと文字の色を輝度で
 * 決められて (ダークの primary に白文字) 読みにくくなり、範囲外の色 (モノクロのテーマの白・黒) ではセッションが開かない。
 *
 * @param maxItems 選べる最大数 (既に選択済みの分を含む)。
 * @param onError セッションが開けない等。呼び出し側はシートを閉じて知らせる。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalPhotoPickerComposeApi::class)
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@RequiresExtension(extension = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, version = 15)
@Composable
fun MediaPickerSheet(
    selected: Set<Uri>,
    maxItems: Int,
    onSelect: (List<Uri>) -> Unit,
    onDeselect: (List<Uri>) -> Unit,
    onDismiss: () -> Unit,
    onError: (Throwable) -> Unit,
    darkTheme: Boolean = isSystemInDarkTheme(),
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    val scope = rememberCoroutineScope()
    val pickerState = rememberEmbeddedPhotoPickerState(
        initialMediaSelection = selected,
        onUriPermissionGranted = onSelect,
        onUriPermissionRevoked = onDeselect,
        onSelectionComplete = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } },
        onSessionError = onError,
    )
    // シートを引き上げたらピッカーも全体表示 (タブ付き) に、下げたら簡易表示に戻す
    LaunchedEffect(sheetState, pickerState) {
        snapshotFlow { sheetState.currentValue == SheetValue.Expanded }
            .collect { pickerState.isExpanded = it }
    }
    val featureInfo = remember(maxItems, darkTheme) {
        EmbeddedPhotoPickerFeatureInfo.Builder()
            .setMimeTypes(listOf("image/*", "video/*"))
            .setMaxSelectionLimit(maxItems.coerceIn(1, MediaStore.getPickImagesMaxLimit()))
            // ダーク / ライトはアプリ (設定のテーマ) に合わせて明示する (渡さないとダークのシートにライトの面が出た)
            .setThemeNightMode(if (darkTheme) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
            .build()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        EmbeddedPhotoPicker(
            state = pickerState,
            embeddedPhotoPickerFeatureInfo = featureInfo,
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
        )
    }
}

