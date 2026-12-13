package es.aria_on_the_planet.quasar.ui.component.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/*
 * AOSP の設定画面 (Android 16) 風の部品。見出し ([SettingsCategory]) の下に、角丸の面をつなげたまとまり
 * ([SettingsGroup]) で項目を並べる。まとまりの両端だけ大きく角丸、項目の間は小さい角丸 + 隙間。
 */

/** まとまりの両端の角丸。 */
private val GroupCorner = 24.dp
private val GroupShape = RoundedCornerShape(GroupCorner)

/** まとまりの中の項目の角丸 (両端は [GroupShape] で切る)。 */
private val ItemShape = RoundedCornerShape(4.dp)

/** まとまりの見出し (「Brightness」等)。 */
@Composable
fun SettingsCategory(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, top = 24.dp, bottom = 12.dp),
    )
}

/**
 * 見出し + 角丸の面をつなげた項目のまとまり。[content] には下の `Settings*Item` を並べる。
 * 両端の大きな角丸はまとまり全体を切って付けるので、項目は何個でも、条件で出し入れしてもよい。
 */
@Composable
fun SettingsGroup(
    title: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.padding(horizontal = 16.dp)) {
        if (title != null) SettingsCategory(title) else Spacer(Modifier.height(16.dp))
        Column(
            Modifier.clip(GroupShape),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            content = content,
        )
    }
}

/**
 * [SettingsGroup] を [LazyListScope] に並べるもの ([SettingsLazyScaffold] 用)。見出しと項目をそれぞれ別の項目にし、見えている
 * 分だけ組み立てる。見た目は [SettingsGroup] と同じ (まとまりの両端だけ大きく角丸、項目の間は隙間)。[items] が空なら何も出さない。
 *
 * @param key まとまりの中で一意なキー。ほかのまとまりと重ならないよう、まとまりの見出しの [groupKey] を前に付ける。
 */
fun <T> LazyListScope.settingsGroupItems(
    groupKey: String,
    title: String?,
    items: List<T>,
    key: (T) -> Any,
    itemContent: @Composable (T) -> Unit,
) {
    if (items.isEmpty()) return
    item(key = "$groupKey:header", contentType = "settings_category") {
        Box(Modifier.padding(horizontal = 16.dp)) {
            if (title != null) SettingsCategory(title) else Spacer(Modifier.height(16.dp))
        }
    }
    itemsIndexed(items, key = { _, item -> "$groupKey:${key(item)}" }, contentType = { _, _ -> "settings_item" }) { index, item ->
        val first = index == 0
        val last = index == items.lastIndex
        // まとまり全体を GroupShape で切るのと同じになるよう、両端の項目の外側の角だけ大きく切る
        val shape = RoundedCornerShape(
            topStart = if (first) GroupCorner else 0.dp,
            topEnd = if (first) GroupCorner else 0.dp,
            bottomStart = if (last) GroupCorner else 0.dp,
            bottomEnd = if (last) GroupCorner else 0.dp,
        )
        Box(
            Modifier
                .padding(horizontal = 16.dp)
                .padding(top = if (first) 0.dp else ListItemDefaults.SegmentedGap)
                .clip(shape),
        ) {
            itemContent(item)
        }
    }
}

/**
 * ページの末尾の注意書き (AOSP の FooterPreference)。丸い面に入れた情報のアイコンの下に、控えめな色の文。
 * まとまりの外 (面の無い所) に置く。
 */
@Composable
fun SettingsFooter(text: String, modifier: Modifier = Modifier, icon: ImageVector = Symbols.Outlined.Info) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.padding(horizontal = 24.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(colors.tertiaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = colors.onTertiaryContainer, modifier = Modifier.size(24.dp))
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun itemShapes(): ListItemShapes = ListItemDefaults.shapes(shape = ItemShape, selectedShape = ItemShape)

/**
 * 項目の色。オンのスイッチの項目 (checked) も同じ色にする (AOSP と同じく、面の色で選択を示さない)。
 * [contentColor] は題名とアイコンの色 (ログアウト等の取り消せない操作は error)。
 */
@Composable
private fun itemColors(contentColor: Color = Color.Unspecified): ListItemColors {
    val colors = MaterialTheme.colorScheme
    return ListItemDefaults.segmentedColors(
        containerColor = colors.surfaceBright,
        contentColor = contentColor,
        leadingContentColor = contentColor,
        selectedContainerColor = colors.surfaceBright,
        selectedContentColor = colors.onSurface,
        selectedSupportingContentColor = colors.onSurfaceVariant,
        selectedLeadingContentColor = colors.onSurfaceVariant,
        selectedTrailingContentColor = colors.onSurfaceVariant,
    )
}

@Composable
private fun Summary(summary: String?): (@Composable () -> Unit)? = summary?.let { { Text(it) } }

/** 押すと別のページ・ダイアログを開く項目。[icon] はトップの一覧用。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsNavigationItem(
    title: String,
    summary: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    showChevron: Boolean = true,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = itemShapes(),
        colors = itemColors(),
        modifier = modifier,
        enabled = enabled,
        leadingContent = icon?.let { { Icon(it, contentDescription = null) } },
        supportingContent = Summary(summary),
        trailingContent = if (showChevron) {
            { Icon(Symbols.Filled.KeyboardArrowRight, contentDescription = null) }
        } else {
            null
        },
        content = { Text(title) },
    )
}

/**
 * 押すとその場で操作する項目 (ログアウト等)。[destructive] なら題名とアイコンを error 色にする。
 * [below] は補足の下に置くもの (進み具合のバー等)。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsActionItem(
    title: String,
    summary: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    destructive: Boolean = false,
    below: (@Composable () -> Unit)? = null,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = itemShapes(),
        colors = itemColors(contentColor = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified),
        modifier = modifier,
        leadingContent = icon?.let { { Icon(it, contentDescription = null) } },
        supportingContent = if (below == null) {
            Summary(summary)
        } else {
            {
                Column {
                    summary?.let { Text(it) }
                    below()
                }
            }
        },
        content = { Text(title) },
    )
}

/** [SettingsDropdownItem] のメニューの下に、別のまとまりで並べる操作 (一覧から外す等)。 */
class SettingsMenuAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val destructive: Boolean = false,
)

/**
 * 選択肢から 1 つ選ぶ項目のドロップダウン版。右端に今の値と ▾ を出し、行を押すとそこからメニュー (Expressive の
 * まとまりのあるメニュー。選んでいるものに ✓)。[SettingsChoiceItem] (ダイアログ) と違って選択肢の補足は出せない。
 *
 * @param menuLabel メニューの中の選択肢の表示名 (既定は [label])。
 * @param action 選択肢の下に並べる操作。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> SettingsDropdownItem(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    menuLabel: @Composable (T) -> String = label,
    action: SettingsMenuAction? = null,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    SegmentedListItem(
        onClick = { expanded = true },
        shapes = itemShapes(),
        colors = itemColors(),
        modifier = modifier,
        trailingContent = {
            // メニューは右端の値から出す
            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label(selected), style = MaterialTheme.typography.bodyMedium)
                    Icon(Symbols.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
                    val groups = if (action == null) 1 else 2
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, groups)) {
                        options.forEachIndexed { index, option ->
                            SelectableDropdownMenuItem(
                                selected = option == selected,
                                onClick = {
                                    expanded = false
                                    onSelect(option)
                                },
                                text = { Text(menuLabel(option)) },
                                shapes = MenuDefaults.itemShape(index, options.size),
                                // ✓ の分を空けて、選んでいないものの文字の位置を揃える
                                leadingIcon = { Spacer(Modifier.size(24.dp)) },
                                selectedLeadingIcon = { Icon(Symbols.Filled.Check, contentDescription = null) },
                            )
                        }
                    }
                    if (action != null) {
                        Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                        DropdownMenuGroup(shapes = MenuDefaults.groupShape(1, groups)) {
                            val color = if (action.destructive) MaterialTheme.colorScheme.error else Color.Unspecified
                            DropdownMenuItem(
                                text = { Text(action.label) },
                                onClick = {
                                    expanded = false
                                    action.onClick()
                                },
                                leadingIcon = { Icon(action.icon, contentDescription = null) },
                                colors = MenuDefaults.itemColors(textColor = color, leadingIconColor = color),
                            )
                        }
                    }
                }
            }
        },
        content = { Text(title) },
    )
}

/** オン / オフの項目。行のどこを押しても切り替わる。[icon] は項目が何か (メニューの項目等) を絵で示したいとき。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsSwitchItem(
    title: String,
    summary: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        shapes = itemShapes(),
        colors = itemColors(),
        modifier = modifier,
        enabled = enabled,
        leadingContent = icon?.let { { Icon(it, contentDescription = null) } },
        supportingContent = Summary(summary),
        trailingContent = { SettingsSwitch(checked, onCheckedChange = null, enabled = enabled) },
        content = { Text(title) },
    )
}

/**
 * 左右に分かれた項目 (AOSP の「Adaptive brightness」の形)。左側 (題名) を押すと詳細のページ ([onClick])、
 * 縦線の右のスイッチで全体のオン / オフ。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsSplitSwitchItem(
    title: String,
    summary: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = itemShapes(),
        colors = itemColors(),
        modifier = modifier,
        supportingContent = Summary(summary),
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Symbols.Filled.KeyboardArrowRight, contentDescription = null)
                VerticalDivider(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .height(40.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                SettingsSwitch(checked, onCheckedChange)
            }
        },
        content = { Text(title) },
    )
}

/** AOSP と同じく、つまみに ✓ / ✕ を出すスイッチ。 */
@Composable
fun SettingsSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = {
            Icon(
                if (checked) Symbols.Filled.Check else Symbols.Filled.Close,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
            )
        },
    )
}
