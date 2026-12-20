package es.aria_on_the_planet.quasar.ui.component.modifier

import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 描いた中身の形 (アイコンの線等) に沿った影を付ける。
 *
 * `Modifier.shadow` / `dropShadow` は渡した Shape の輪郭の影なので、下地の無いアイコンには使えない。中身を [color] で
 * 塗りつぶして [offsetY] ずらし、[radius] でぼかしたものを後ろに敷く (RenderEffect。影は要素の外まで描かれる)。
 */
fun Modifier.contentShadow(
    color: Color,
    radius: Dp,
    offsetY: Dp = 0.dp,
): Modifier = graphicsLayer {
    val blur = radius.toPx()
    val shadow = RenderEffect.createBlurEffect(
        blur,
        blur,
        RenderEffect.createColorFilterEffect(
            BlendModeColorFilter(color.toArgb(), BlendMode.SRC_IN),
            RenderEffect.createOffsetEffect(0f, offsetY.toPx()),
        ),
        Shader.TileMode.DECAL,
    )
    // ずらし 0 の offset は元の中身そのもの。影の上に重ねる
    renderEffect = RenderEffect
        .createBlendModeEffect(shadow, RenderEffect.createOffsetEffect(0f, 0f), BlendMode.SRC_OVER)
        .asComposeRenderEffect()
    clip = false
}
