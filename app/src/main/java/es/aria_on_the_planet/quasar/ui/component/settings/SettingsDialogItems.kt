package es.aria_on_the_planet.quasar.ui.component.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.ui.component.dialog.ChoiceDialog

/**
 * 選択肢から 1 つ選ぶ項目 (AOSP の「Screen timeout」の形)。説明文に今の値を出し、押すとラジオボタンのダイアログ。
 * 選んだ時点で決まり、ダイアログを閉じる。
 *
 * @param label 選択肢の表示名。
 * @param description 選択肢の補足 (ダイアログの中だけ)。
 * @param optionEnabled 選択肢を選べるか (選べないものはダイアログでグレーアウト)。
 * @param icon 左のアイコン (実験的機能のページ等、アイコンを並べるページで)。
 */
@Composable
fun <T> SettingsChoiceItem(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    description: (@Composable (T) -> String?)? = null,
    optionEnabled: (T) -> Boolean = { true },
    icon: ImageVector? = null,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsNavigationItem(
        title = title,
        summary = label(selected),
        onClick = { open = true },
        modifier = modifier,
        icon = icon,
        enabled = enabled,
    )
    if (open) {
        ChoiceDialog(
            title = title,
            groups = listOf(options),
            selected = selected,
            label = label,
            description = description,
            enabled = optionEnabled,
            onSelect = {
                open = false
                onSelect(it)
            },
            onDismiss = { open = false },
        )
    }
}

/**
 * 連続値の項目。説明文に今の値を出し、押すとスライダーのダイアログ。OK で決まる (動かしている間は反映しない)。
 *
 * @param steps 両端を除く刻みの数 (`Slider` と同じ)。0 なら連続。
 * @param valueLabel 値の表示 (説明文とダイアログ)。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSliderItem(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueLabel: @Composable (Float) -> String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsNavigationItem(
        title = title,
        summary = valueLabel(value),
        onClick = { open = true },
        modifier = modifier,
        enabled = enabled,
    )
    if (open) {
        val slider = rememberSliderState(value = value, steps = steps, trackRange = valueRange)
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                Column {
                    Text(valueLabel(slider.value), style = MaterialTheme.typography.titleMedium)
                    Slider(state = slider, onValueChange = { slider.value = it })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    open = false
                    onValueChange(slider.value)
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}
