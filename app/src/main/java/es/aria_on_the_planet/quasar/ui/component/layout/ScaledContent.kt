package es.aria_on_the_planet.quasar.ui.component.layout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * [ScaledContent] の外の density。範囲の中から別のウィンドウ (シート・ダイアログ) を開くときに [UnscaledContent] で戻す。
 * 範囲の外では `null`。
 */
private val LocalUnscaledDensity = staticCompositionLocalOf<Density?> { null }

/**
 * [content] だけを [scale] 倍に大きくする (dp・sp とも。`LocalDensity` を差し替える)。ポストの投稿者の行・アクション行の
 * 設定の倍率に使う。中の大きさの比 (アイコンと文字等) は変わらない。
 *
 * 中から別のウィンドウ (︙のメニューのシート等) を開くなら、その中身を [UnscaledContent] で包む。包まないとウィンドウの
 * 中身まで大きくなる (CompositionLocal は別のウィンドウにも引き継がれる)。
 */
@Composable
fun ScaledContent(scale: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val unscaled = LocalUnscaledDensity.current ?: density
    val scaled = remember(density, scale) {
        if (scale == 1f) density else Density(density.density * scale, density.fontScale)
    }
    CompositionLocalProvider(LocalDensity provides scaled, LocalUnscaledDensity provides unscaled, content = content)
}

/** [ScaledContent] の中で、外の大きさに戻す。範囲の外ではそのまま。 */
@Composable
fun UnscaledContent(content: @Composable () -> Unit) {
    val unscaled = LocalUnscaledDensity.current
    if (unscaled == null) {
        content()
    } else {
        CompositionLocalProvider(LocalDensity provides unscaled, LocalUnscaledDensity provides null, content = content)
    }
}
