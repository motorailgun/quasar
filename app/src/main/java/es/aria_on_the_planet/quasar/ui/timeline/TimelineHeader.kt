package es.aria_on_the_planet.quasar.ui.timeline

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import es.aria_on_the_planet.quasar.ui.component.blur.SurfaceBlurStyle
import es.aria_on_the_planet.quasar.ui.component.blur.surfaceBlur
import es.aria_on_the_planet.quasar.ui.component.blur.rememberSurfaceBlurStyle
import es.aria_on_the_planet.quasar.R

/**
 * メイン画面の上端に浮かぶヘッダ (Google マップの検索欄・チップ風)。背景は無く、一覧はステータスバーの裏まで描かれる。
 *
 * ```
 * (≡)  [⌂ Home ][🔔][👥][🌐]
 * ```
 *
 * * 左: メニューのボタン (≡)。タップで [onOpenMenu] (画面の左から出るドロワー。[TimelineDrawerSheet])。
 * * 右: カラムの切り替え (Expressive の連結 `ToggleButton`)。全体の後ろに後ろの一覧をぼかしたカプセルを 1 枚敷き
 *   ([hazeState])、未選択のボタンは透明、選択中は primary で塗る。選択中のみラベルを出し、幅はページ位置 (小数) から
 *   決めてスワイプに追従する。選択中のボタンを押したときも [onSelect] を呼ぶ (画面側で一覧を先頭へスクロールする)。
 *   [visibleColumns] が 2 (タブレット表示) なら、見えている隣り合った 2 つを 1 つのまとまりとして塗る
 *   (`[[Home | Notifications] | Local | Global]`)。
 *   [showTabs] が false (タブを画面下のナビゲーションバー [TimelineNavigationBar] に移したとき) なら出さず、≡ だけになる。
 * * [menuVisible] が false なら ≡ も隠す (タブを下に置いて一覧の先頭にいる間。出入りは拡大縮小 + フェード)。
 * * [hidden] なら全体を上へ引っ込める (設定 `hideTimelineTabsOnScroll` で下へスクロールしている間。M3 のトップアプリバーの
 *   スクロールで隠れる動きと同じく縦に動かす)。ずらすだけで大きさ・場所は変えないので、測った高さは変わらない。
 *
 * ステータスバーの部分には読みやすさのための薄いグラデーションを敷く ([StatusBarScrim])。
 */
@Composable
fun TimelineHeader(
    pagerState: PagerState,
    visibleColumns: Int,
    hazeState: HazeState,
    onSelect: (ColumnType) -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier,
    showTabs: Boolean = true,
    menuVisible: Boolean = true,
    hidden: Boolean = false,
) {
    val blurStyle = rememberSurfaceBlurStyle()
    val motion = MaterialTheme.motionScheme
    // 引っ込めた割合 (0 = 出ている、1 = 自分の高さ分だけ上へずらして画面の外)。大きさは変えない (一覧の上端の余白が
    // ヘッダの高さで決まるので、隠しても一覧が動かないように)
    val hiddenFraction by animateFloatAsState(if (hidden) 1f else 0f, motion.defaultSpatialSpec(), label = "headerHidden")
    Row(
        modifier = modifier
            .graphicsLayer { translationY = -size.height * hiddenFraction }
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedVisibility(
            visible = menuVisible,
            enter = fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec()),
            exit = fadeOut(motion.defaultEffectsSpec()) + scaleOut(motion.defaultSpatialSpec()),
        ) {
            MenuButton(hazeState = hazeState, blurStyle = blurStyle, onClick = onOpenMenu)
        }
        if (showTabs) {
            Spacer(Modifier.width(10.dp))
            ColumnTabs(
                pagerState = pagerState,
                visibleColumns = visibleColumns,
                hazeState = hazeState,
                blurStyle = blurStyle,
                onSelect = onSelect,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** ステータスバーの裏に敷く薄いグラデーション (一覧が裏に入ってもアイコンが読めるように)。 */
@Composable
fun StatusBarScrim(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.surface
    Box(
        modifier
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .background(Brush.verticalGradient(listOf(color.copy(alpha = 0.85f), color.copy(alpha = 0f)))),
    )
}

private fun Modifier.blurredSurface(hazeState: HazeState, style: SurfaceBlurStyle, shape: Shape): Modifier = this
    .clip(shape)
    .surfaceBlur(hazeState, style)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MenuButton(hazeState: HazeState, blurStyle: SurfaceBlurStyle, onClick: () -> Unit) {
    // ぼかしの面 (形の変わらない円) を下に敷き、ボタン自体は透明な IconButton (押すと Expressive の形に変わる)
    Box(
        Modifier
            .size(IconButtonDefaults.smallContainerSize())
            .shadow(HeaderShadowElevation, CircleShape)
            .blurredSurface(hazeState, blurStyle, CircleShape),
    ) {
        IconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(IconButtonDefaults.smallContainerSize()),
        ) {
            Icon(Symbols.Outlined.Menu, contentDescription = stringResource(R.string.open_menu))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColumnTabs(
    pagerState: PagerState,
    visibleColumns: Int,
    hazeState: HazeState,
    blurStyle: SurfaceBlurStyle,
    onSelect: (ColumnType) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 見えているカラムの左端。ページ幅が表示幅より狭い (2 カラム) と、末尾のページは左端に来ない
    val start = pagerState.targetPage.coerceAtMost(ColumnType.entries.size - visibleColumns)
    val selected = start until start + visibleColumns
    val colors = MaterialTheme.colorScheme
    // 連結ボタンは押下・選択で形が変わるので、ぼかしはボタンごとではなく全体の後ろに 1 枚 (形の変わらないカプセル) 敷く。
    // 未選択のボタンは透明にして、この面を見せる
    Layout(
        content = {
            ColumnType.entries.forEachIndexed { index, type ->
                val checked = index in selected
                val label = stringResource(type.label())
                ToggleButton(
                    checked = checked,
                    onCheckedChange = { onSelect(type) },
                    modifier = Modifier
                        .height(ToggleButtonDefaults.MinHeight)
                        .semantics { role = Role.RadioButton },
                    shapes = columnTabShapes(index, selected),
                    colors = ToggleButtonDefaults.colors(
                        containerColor = Color.Transparent,
                        contentColor = colors.onSurface,
                        checkedContainerColor = colors.primary,
                        checkedContentColor = colors.onPrimary,
                    ),
                ) {
                    Icon(type.icon(), contentDescription = if (checked) null else label, modifier = Modifier.size(ToggleButtonDefaults.IconSize))
                    // 4 カラムでは等幅にラベルが収まらないので、選択中のみラベルを出して幅を広げる
                    if (checked) {
                        Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        modifier = modifier
            .height(ToggleButtonDefaults.MinHeight)
            // 一覧の上に浮いて見えるよう軽い影を付ける (視認性のため)
            .shadow(HeaderShadowElevation, CircleShape)
            // 選択中のボタンはカプセルの高さいっぱいに塗る (内側に寄せない)
            .blurredSurface(hazeState, blurStyle, CircleShape),
    ) { measurables, constraints ->
        // スワイプ中も指に合わせて幅が移るよう、ページの位置 (小数) から各ボタンの重みを決める。位置は毎フレーム変わるので、
        // 組み立て (composition) ではなくここ (測る段階) で読む
        val position = pagerState.currentPage + pagerState.currentPageOffsetFraction
        val weights = measurables.indices.map { 1f + (SelectedWeight - 1f) * columnCloseness(it, position, visibleColumns) }
        val gap = ButtonGroupDefaults.ConnectedSpaceBetween.roundToPx()
        val available = (constraints.maxWidth - gap * (measurables.size - 1)).coerceAtLeast(0)
        val totalWeight = weights.sum()
        // 端数は累積で丸めて、幅の合計をちょうど available にする
        var accumulated = 0f
        var previousEdge = 0
        val placeables = measurables.mapIndexed { index, measurable ->
            accumulated += weights[index]
            val edge = (available * accumulated / totalWeight).roundToInt()
            val width = edge - previousEdge
            previousEdge = edge
            measurable.measure(Constraints.fixed(width, constraints.maxHeight))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            var x = 0
            placeables.forEach {
                it.placeRelative(x, 0)
                x += it.width + gap
            }
        }
    }
}

/**
 * タブの形。見えているカラムが 2 つ以上なら、選択中のまとまりの外側だけを丸め、まとまりの中で接する角は締める
 * (隣り合う 2 つが 1 つのボタンに見えるように)。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun columnTabShapes(index: Int, selected: IntRange): ToggleButtonShapes {
    val base = when (index) {
        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
        ColumnType.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
    }
    if (selected.first == selected.last || index !in selected) return base
    val start = if (index == selected.first) CircleCorner else GroupInnerCorner
    val end = if (index == selected.last) CircleCorner else GroupInnerCorner
    return ToggleButtonShapes(
        shape = base.shape,
        pressedShape = base.pressedShape,
        checkedShape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end),
    )
}

private val CircleCorner = CornerSize(50)
private val GroupInnerCorner = CornerSize(6.dp)

private const val SelectedWeight = 1.8f
private val HeaderShadowElevation: Dp = 8.dp
