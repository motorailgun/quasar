package es.aria_on_the_planet.quasar.ui.component.layout

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity

/** 最後に出し終えたキーボードの高さ。[rememberKeyboardHeight] が書く。 */
class KeyboardHeight {
    /** 画面の下端からの高さ (px、ナビゲーションバーの分を含む)。0 ならまだ出ていない (分からない)。 */
    var px: Int = 0
        internal set
}

/** キーボードと同じ高さのものを代わりに出すための、最後のキーボードの高さ (`QuasarAppContent` が提供)。 */
val LocalKeyboardHeight = staticCompositionLocalOf { KeyboardHeight() }

/** キーボードの高さを覚え続ける。Activity の最上位で 1 つ作る。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberKeyboardHeight(): KeyboardHeight {
    val height = remember { KeyboardHeight() }
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val target = WindowInsets.imeAnimationTarget
    LaunchedEffect(height, density, ime, target) {
        snapshotFlow { ime.getBottom(density) to target.getBottom(density) }.collect { (current, target) ->
            // 出し入れの途中の値は覚えない
            if (current > 0 && current == target) height.px = current
        }
    }
    return height
}
