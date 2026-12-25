package es.aria_on_the_planet.quasar.ui.component.composer

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * ウィンドウにフォーカスが無いときに入力欄をタップしたら、フォーカスが戻るのを待ってからキーボードを出す Modifier。
 *
 * 埋め込みのメディアのピッカー (Embedded のパネル) に触ると、入力のフォーカスがピッカーのウィンドウに移る。Compose の入力欄は
 * フォーカスを持ったままなので、タップでキーボードを出そうとするが、その時点ではこちらのウィンドウにフォーカスが戻っておらず
 * 要求が無視される (1 回目のタップではキーボードが出ず、2 回目で出る。A17 QPR1 のエミュレーターで確認)。なのでフォーカスが
 * 戻ったところで出し直す。タップは消費しない (カーソルの移動等は入力欄がそのまま行う)。
 */
@Composable
internal fun Modifier.showKeyboardAfterWindowRefocus(enabled: Boolean): Modifier {
    if (!enabled) return this
    val windowInfo = LocalWindowInfo.current
    val keyboard = LocalSoftwareKeyboardController.current
    return pointerInput(windowInfo, keyboard) {
        coroutineScope {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val focusedElsewhere = !windowInfo.isWindowFocused
                waitForUpOrCancellation(PointerEventPass.Initial) ?: return@awaitEachGesture
                if (!focusedElsewhere) return@awaitEachGesture
                launch {
                    snapshotFlow { windowInfo.isWindowFocused }.first { it }
                    keyboard?.show()
                }
            }
        }
    }
}
