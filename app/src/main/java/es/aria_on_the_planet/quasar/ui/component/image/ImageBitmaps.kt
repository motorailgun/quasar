package es.aria_on_the_planet.quasar.ui.component.image

import android.content.Context
import android.graphics.Bitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import es.aria_on_the_planet.quasar.ui.component.image.loader.animate

/**
 * サーバ上の画像 [url] を、Compose の外で使う静止画の [Bitmap] として読む (ホームの画面のショートカットのアイコン等)。
 * 縦横とも [sizePx] 以上になる大きさで読み、アニメーションは止める (先頭のフレーム)。ハードウェアの Bitmap にはしない
 * (Canvas に描き写すため)。読めなければ `null`。キャッシュは画面の表示と同じもの。
 */
suspend fun loadImageBitmap(context: Context, url: String, sizePx: Int): Bitmap? {
    val request = ImageRequest.Builder(context)
        .data(url)
        .size(sizePx)
        .animate(enabled = false)
        .allowHardware(false)
        .build()
    val result = SingletonImageLoader.get(context).execute(request)
    return (result as? SuccessResult)?.image?.toBitmap()
}
