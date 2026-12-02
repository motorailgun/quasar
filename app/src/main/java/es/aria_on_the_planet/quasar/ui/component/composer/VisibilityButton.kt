package es.aria_on_the_planet.quasar.ui.component.composer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.domain.model.PostVisibility
import es.aria_on_the_planet.quasar.ui.component.post.descriptionRes
import es.aria_on_the_planet.quasar.ui.component.post.labelRes
import es.aria_on_the_planet.quasar.ui.component.post.selectorIcon

/**
 * 公開範囲のボタン (X の「Everyone can reply」の位置)。押すと選択メニューを出す。
 *
 * @param compact `true` ならアイコンだけ (クイック投稿バーなど幅の狭い所用)。
 */
@Composable
fun VisibilityButton(
    visibility: PostVisibility,
    onChange: (PostVisibility) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = stringResource(visibility.labelRes)
    Box(modifier) {
        TextButton(
            onClick = { expanded = true },
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 8.dp),
            modifier = Modifier.semantics { stateDescription = label },
        ) {
            Icon(visibility.selectorIcon, contentDescription = stringResource(R.string.composer_visibility))
            if (!compact) {
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelLarge)
                Icon(Symbols.Filled.ArrowDropDown, contentDescription = null)
            }
        }
        VisibilityMenu(
            expanded = expanded,
            selected = visibility,
            onSelect = {
                expanded = false
                onChange(it)
            },
            onDismiss = { expanded = false },
        )
    }
}

/**
 * 公開範囲を選ぶメニュー (Expressive のまとまりのあるメニュー)。各項目は公開範囲のアイコン + 名前 + 補足で、選んでいるものは
 * 選択中の項目 (色付きの面) として出す。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VisibilityMenu(
    expanded: Boolean,
    selected: PostVisibility,
    onSelect: (PostVisibility) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = PostVisibility.entries
    DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
            options.forEachIndexed { index, visibility ->
                SelectableDropdownMenuItem(
                    selected = visibility == selected,
                    onClick = { onSelect(visibility) },
                    text = { Text(stringResource(visibility.labelRes)) },
                    supportingText = { Text(stringResource(visibility.descriptionRes)) },
                    shapes = MenuDefaults.itemShape(index, options.size),
                    leadingIcon = { Icon(visibility.selectorIcon, contentDescription = null) },
                    selectedLeadingIcon = { Icon(visibility.selectorIcon, contentDescription = null) },
                )
            }
        }
    }
}
