package es.aria_on_the_planet.quasar.ui.component.layout

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Stable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * 下端の余白を使うとき (LazyColumn なら測る段階) に [bottom] で求める [PaddingValues]。[bottom] は毎フレーム変わる状態
 * (クイック投稿バーの高さ) を読んでよい。コンポジションでは読まないので、変わっても組み立て直しにならず、測り直すだけ。
 * 同じものを使い続けるよう `remember` して渡す (`equals` は同一性)。
 */
@Stable
class DeferredPaddingValues(
    private val top: Dp = 0.dp,
    private val bottom: () -> Dp,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = 0.dp

    override fun calculateTopPadding(): Dp = top

    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = 0.dp

    override fun calculateBottomPadding(): Dp = bottom()
}
