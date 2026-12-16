package es.aria_on_the_planet.quasar.ui.component.composer

import android.os.Build
import android.os.ext.SdkExtensions
import androidx.annotation.ChecksSdkIntAtLeast
import es.aria_on_the_planet.quasar.domain.model.settings.MediaPickerType

// lint (NewApi) に SDK 拡張の版を確かめていることを伝える (`extension` が拡張の SDK、`api` がその版)

/**
 * 埋め込みの Photo Picker が使えるか (Android 14 以上 + SDK 拡張 15 以上)。[MediaPickerType.InApp] の条件。
 */
@ChecksSdkIntAtLeast(api = 15, extension = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
fun isEmbeddedPhotoPickerAvailable(): Boolean = uExtensionVersion() >= 15

/**
 * 埋め込みの Photo Picker を簡易表示のままスクロールさせられるか (`setCollapsedModeScrollingEnabled` と
 * `EmbeddedPhotoPickerUiCustomizationParams`、SDK 拡張 23 以上)。[MediaPickerType.Embedded] の条件。
 */
@ChecksSdkIntAtLeast(api = 23, extension = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
fun isCollapsedScrollingPhotoPickerAvailable(): Boolean = uExtensionVersion() >= 23

/** この端末で [this] が使えるか。 */
fun MediaPickerType.isAvailable(): Boolean = when (this) {
    MediaPickerType.Legacy -> true
    MediaPickerType.InApp -> isEmbeddedPhotoPickerAvailable()
    MediaPickerType.Embedded -> isCollapsedScrollingPhotoPickerAvailable()
}

/**
 * この端末で実際に使う種類。選んだ種類が使えなければ、使えるもののうち近い方 (Embedded → In-app → Legacy) に落とす。
 * 対応しているかは保存せず使うときに調べるので、後から SDK 拡張が上がった端末では選んだ種類がそのまま使われる。
 */
fun MediaPickerType.effective(): MediaPickerType = when {
    isAvailable() -> this
    this == MediaPickerType.Embedded && MediaPickerType.InApp.isAvailable() -> MediaPickerType.InApp
    else -> MediaPickerType.Legacy
}

private fun uExtensionVersion(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    } else {
        0
    }
