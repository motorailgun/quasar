package es.aria_on_the_planet.quasar.ui.timeline

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import dev.chrisbanes.haze.HazeState
import es.aria_on_the_planet.quasar.ui.component.blur.rememberSurfaceBlurStyle
import es.aria_on_the_planet.quasar.ui.component.blur.surfaceBlur
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols

/**
 * タイムラインのカラムを切り替える画面下のナビゲーションバー (設定 `DisplaySettings.timelineNavigation` が Bottom の
 * 1 カラムのとき。上のヘッダには ≡ だけが残る)。
 *
 * M3 Expressive の `ShortNavigationBar` (高さ 64dp、アイコンの下にラベル)。背景はヘッダ・クイック投稿バーと同じく
 * 後ろの一覧をぼかし ([hazeState])、システムのナビゲーションバーの裏まで描く。選択中は塗りのアイコン。
 * 選択中の項目を押したときも [onSelect] を呼ぶ (画面側で一覧を先頭へスクロールする)。
 * 設定 `hideTimelineTabsOnScroll` で下へスクロールしている間は、置き場所の `QuickComposerHost(bottomBarHidden)` が下へ引っ込める。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TimelineNavigationBar(
    selected: ColumnType,
    hazeState: HazeState,
    onSelect: (ColumnType) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 色味はクイック投稿バーと同じ (M3 のナビゲーションバーの既定の面の色も surfaceContainer)
    val blurStyle = rememberSurfaceBlurStyle(MaterialTheme.colorScheme.surfaceContainer)
    ShortNavigationBar(
        modifier = modifier.surfaceBlur(hazeState, blurStyle),
        containerColor = Color.Transparent,
    ) {
        ColumnType.entries.forEach { column ->
            val isSelected = column == selected
            ShortNavigationBarItem(
                selected = isSelected,
                onClick = { onSelect(column) },
                icon = { Icon(if (isSelected) column.selectedIcon() else column.icon(), contentDescription = null) },
                label = { Text(stringResource(column.label()), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

private fun ColumnType.selectedIcon() = when (this) {
    ColumnType.Home -> Symbols.Filled.Home
    ColumnType.Notifications -> Symbols.Filled.Notifications
    ColumnType.Local -> Symbols.Filled.Groups
    ColumnType.Global -> Symbols.Filled.Public
}
