package es.aria_on_the_planet.quasar.ui.component.layout

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset

/**
 * 画面の右側を覆っている浮かぶパネル (詳細のパネル、`DetailPanel`) の幅を返す関数。画面の下端に浮かべる部品 (クイック投稿バー) が
 * 覆われていない所に寄せるのに使う。パネルの出入りの間は毎フレーム変わるので、コンポジションでは呼ばず、レイアウトの段階で
 * 読む ([floatingPanelInsetPadding])。パネルの中では 0。
 */
val LocalFloatingPanelInset = compositionLocalOf<() -> Dp> { NoFloatingPanelInset }

/** パネルが無い (覆っていない)。 */
val NoFloatingPanelInset: () -> Dp = { 0.dp }

/** 終わりの側 (右。右から左の言語では左) に [inset] の余白を取る。[inset] はレイアウトの段階で読む (読んでも組み立て直しにならない)。 */
fun Modifier.floatingPanelInsetPadding(inset: () -> Dp): Modifier = layout { measurable, constraints ->
    val end = inset().roundToPx().coerceAtLeast(0)
    val placeable = measurable.measure(constraints.offset(horizontal = -end))
    val width = (placeable.width + end).coerceIn(constraints.minWidth, constraints.maxWidth)
    layout(width, placeable.height) { placeable.placeRelative(0, 0) }
}
