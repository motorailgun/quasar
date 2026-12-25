package es.aria_on_the_planet.quasar.ui.component.layout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf

/**
 * この部分が同じウィンドウの中で一番手前にあるか (別の画面・ドロワー・フルの投稿画面等が重なっていない、重なり始めても
 * いない)。覆う側・覆われる側を [ForegroundScope] で包んで伝える。
 *
 * ふつうの部品は後から描いたものに覆われるので気にしなくてよい。ウィンドウより上に描かれるもの (埋め込みのメディアの
 * ピッカーの SurfaceView) は覆っても消えないので、これが `false` になったら自分で消える。
 */
val LocalInForeground = compositionLocalOf { true }

/** [content] が手前にあるのは、外側も手前にあって [inForeground] のときだけ。重なりを作る所で使う。 */
@Composable
fun ForegroundScope(inForeground: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalInForeground provides (LocalInForeground.current && inForeground), content = content)
}
