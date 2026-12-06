package es.aria_on_the_planet.quasar.ui.shortcut

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import kotlin.math.min
import kotlin.math.roundToInt

/** adaptive icon の 1 枚の大きさ (dp)。この中央の [AdaptiveIconVisibleDp] がランチャーの形で切り抜かれて見える。 */
internal const val AdaptiveIconDp = 108f

/** adaptive icon の見える範囲 (dp)。 */
internal const val AdaptiveIconVisibleDp = 72f

/**
 * ショートカットのアイコン (adaptive icon、一辺 [sizePx] = 108dp)。[colors] の primaryContainer の面に、[avatar] があれば
 * 見える範囲 (中央の 72dp) いっぱいに、無ければ [fallback] のグリフを onPrimaryContainer で描く。形 (円・角丸等) は
 * ランチャーが切り抜くので、ここでは四角のまま描く。tint はショートカットのアイコンに効かないので、色は描き込む。
 */
internal fun accountShortcutIcon(sizePx: Int, colors: ColorScheme, avatar: Bitmap?, fallback: ImageVector): IconCompat {
    val bitmap = createBitmap(sizePx, sizePx)
    val canvas = Canvas(bitmap)
    canvas.drawColor(colors.primaryContainer.toArgb())
    val visible = sizePx * AdaptiveIconVisibleDp / AdaptiveIconDp
    val inset = (sizePx - visible) / 2
    if (avatar != null) {
        canvas.drawBitmap(avatar, centerSquare(avatar), RectF(inset, inset, sizePx - inset, sizePx - inset), Paint(Paint.FILTER_BITMAP_FLAG))
    } else {
        // Material の指針どおり、グリフは見える範囲の半分の大きさ
        val glyph = visible / 2
        val start = (sizePx - glyph) / 2
        canvas.drawImageVector(fallback, RectF(start, start, start + glyph, start + glyph), colors.onPrimaryContainer.toArgb())
    }
    return IconCompat.createWithAdaptiveBitmap(bitmap)
}

/** 見える範囲 (72dp) に描くアイコンの画像を読むときの大きさ (px)。 */
internal fun avatarSizePx(iconSizePx: Int): Int = (iconSizePx * AdaptiveIconVisibleDp / AdaptiveIconDp).roundToInt()

/** [bitmap] の中央の正方形 (縦長・横長の画像は中央で切る)。 */
private fun centerSquare(bitmap: Bitmap): Rect {
    val side = min(bitmap.width, bitmap.height)
    val left = (bitmap.width - side) / 2
    val top = (bitmap.height - side) / 2
    return Rect(left, top, left + side, top + side)
}

/**
 * [vector] (Material Symbols。`Symbols.kt`) を Compose の外で [bounds] に [color] 一色で描く。グループの移動・回転・拡大は
 * 当てるが、切り抜き (clipPath)・パスごとの色と透明度は見ない (Symbols は黒一色のパスだけ)。
 */
internal fun Canvas.drawImageVector(vector: ImageVector, bounds: RectF, color: Int) {
    val matrix = Matrix().apply {
        setRectToRect(RectF(0f, 0f, vector.viewportWidth, vector.viewportHeight), bounds, Matrix.ScaleToFit.CENTER)
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.FILL
    }
    drawGroup(vector.root, matrix, paint)
}

private fun Canvas.drawGroup(group: VectorGroup, parent: Matrix, paint: Paint) {
    // Compose の VectorGroup と同じ順: 移動 + 中心 → 回転 → 拡大 → 中心を戻す
    val matrix = Matrix(parent).apply {
        preTranslate(group.translationX + group.pivotX, group.translationY + group.pivotY)
        preRotate(group.rotation)
        preScale(group.scaleX, group.scaleY)
        preTranslate(-group.pivotX, -group.pivotY)
    }
    for (node in group) {
        when (node) {
            is VectorGroup -> drawGroup(node, matrix, paint)
            is VectorPath -> {
                val path = node.pathData.toPath().asAndroidPath()
                path.fillType = if (node.pathFillType == PathFillType.EvenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
                path.transform(matrix)
                drawPath(path, paint)
            }
        }
    }
}
