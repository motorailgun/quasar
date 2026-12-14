package es.aria_on_the_planet.quasar.ui.component.layout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * [value] が `null` でなければそれ、`null` なら直前に渡された `null` でない値 (まだ無ければ `null`)。閉じる・消える
 * アニメーションの間も最後の中身を出しておくのに使う。
 *
 * 表示用に覚えるだけなので State にしない (コンポジションの中で snapshot の状態を書かない)。
 */
@Composable
fun <T : Any> rememberLastNonNull(value: T?): T? {
    val last = remember { LastNonNullHolder<T>() }
    if (value != null) last.value = value
    return value ?: last.value
}

private class LastNonNullHolder<T : Any> {
    var value: T? = null
}
