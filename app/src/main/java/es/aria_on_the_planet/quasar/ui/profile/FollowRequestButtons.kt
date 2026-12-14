package es.aria_on_the_planet.quasar.ui.profile

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ButtonGroupScope
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols

/**
 * フォローリクエストへの承認 (塗り) / 拒否 (枠線) のボタン。Expressive の [ButtonGroup] で、押した方が膨らみ隣が縮む。
 * プロフィールの [FollowRequestCard] と、フォローリクエストの一覧の行の右端 ([compact] = アイコンだけ) で使う。
 *
 * @param answering 返事の送信中 (`true` = 承認、`false` = 拒否、`null` = 送信していない)。送信中はもう片方を無効にし、
 *   押した方は色を保ったまま (押しても何もしない) アイコンを [LoadingIndicator] にする。
 * @param onAnswer 承認 (`true`) / 拒否 (`false`)。送信中には呼ばない。拒否の確認は呼び出し側で行う。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FollowRequestButtons(
    answering: Boolean?,
    onAnswer: (accept: Boolean) -> Unit,
    compact: Boolean = false,
) {
    val acceptInteraction = remember { MutableInteractionSource() }
    val rejectInteraction = remember { MutableInteractionSource() }
    val acceptLabel = stringResource(R.string.profile_follow_request_accept)
    val rejectLabel = stringResource(R.string.profile_follow_request_reject)
    ButtonGroup(
        // 2 つだけなので溢れない (必須の引数なので標準のものを渡しておく)
        overflowIndicator = { ButtonGroupDefaults.OverflowIndicator(it) },
    ) {
        answerItem(accept = true, answering, acceptLabel, acceptInteraction, compact, onAnswer)
        answerItem(accept = false, answering, rejectLabel, rejectInteraction, compact, onAnswer)
    }
}

/** 承認 ([accept]) / 拒否のボタン 1 つ。溢れたときのメニューの項目も持つ。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun ButtonGroupScope.answerItem(
    accept: Boolean,
    answering: Boolean?,
    label: String,
    interaction: MutableInteractionSource,
    compact: Boolean,
    onAnswer: (accept: Boolean) -> Unit,
) {
    val idle = answering == null
    customItem(
        buttonGroupContent = {
            val onClick = { if (idle) onAnswer(accept) }
            // 押した方は送信中も色を保つ (もう片方だけ無効にする)
            val enabled = answering != !accept
            val loading = answering == accept
            val modifier = Modifier.animateWidth(interaction)
            val icon = if (accept) Symbols.Filled.Check else Symbols.Outlined.Close
            when {
                compact && accept -> FilledIconButton(
                    onClick = onClick,
                    enabled = enabled,
                    shapes = IconButtonDefaults.shapes(),
                    interactionSource = interaction,
                    modifier = modifier,
                ) { AnswerIcon(icon, label, loading) }
                compact -> OutlinedIconButton(
                    onClick = onClick,
                    enabled = enabled,
                    shapes = IconButtonDefaults.shapes(),
                    interactionSource = interaction,
                    modifier = modifier,
                ) { AnswerIcon(icon, label, loading) }
                accept -> Button(
                    onClick = onClick,
                    enabled = enabled,
                    shapes = ButtonDefaults.shapes(),
                    interactionSource = interaction,
                    modifier = modifier,
                ) { AnswerContent(icon, label, loading) }
                else -> OutlinedButton(
                    onClick = onClick,
                    enabled = enabled,
                    shapes = ButtonDefaults.shapes(),
                    interactionSource = interaction,
                    modifier = modifier,
                ) { AnswerContent(icon, label, loading) }
            }
        },
        menuContent = { menu ->
            DropdownMenuItem(
                text = { Text(label) },
                onClick = {
                    menu.dismiss()
                    onAnswer(accept)
                },
                enabled = idle,
            )
        },
    )
}

/** ボタンの中身。送信中は前のアイコンを [LoadingIndicator] に替える (幅が変わらないよう文字は残す)。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AnswerContent(icon: ImageVector, label: String, loading: Boolean) {
    if (loading) {
        LoadingIndicator(Modifier.size(ButtonDefaults.IconSize), color = LocalContentColor.current)
    } else {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    }
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
    Text(label)
}

/** アイコンだけのボタン ([FollowRequestButtons] の `compact`) の中身。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AnswerIcon(icon: ImageVector, label: String, loading: Boolean) {
    if (loading) {
        LoadingIndicator(Modifier.size(24.dp), color = LocalContentColor.current)
    } else {
        Icon(icon, contentDescription = label)
    }
}
