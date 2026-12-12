package es.aria_on_the_planet.quasar.ui.component.poll

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedToggleButton
import androidx.compose.material3.OutlinedToggleButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.domain.model.Poll
import es.aria_on_the_planet.quasar.ui.component.text.EmojiText
import kotlinx.coroutines.launch
import es.aria_on_the_planet.quasar.ui.component.time.LocalNow

private val OptionShape = RoundedCornerShape(8.dp)
private val OptionMinHeight = 40.dp
/** 選んだ選択肢 (複数選択) の先頭のチェック。 */
private val SelectedCheckSize = 18.dp

/**
 * 投票。終了済み・投票済み・投票不可 ([onVote] が `null`) の場合は結果を、それ以外は選択肢を表示する。
 *
 * @param onVote 選んだ選択肢のインデックスで投票する。成功したら `true`。
 *   単一選択は選択肢のタップで即投票、複数選択は選んでから「Vote」で投票する。
 * @param language 選択肢の言語 (ポストの `language`。[EmojiText] の同名の引数)。
 */
@Composable
fun PollView(
    poll: Poll,
    modifier: Modifier = Modifier,
    onVote: (suspend (List<Int>) -> Boolean)? = null,
    language: String? = null,
) {
    val showResults = poll.expired || poll.voted || onVote == null
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showResults) {
            PollResults(poll, language)
        } else {
            PollChoices(poll, onVote, language)
        }
        PollFooter(poll)
    }
}

@Composable
private fun PollResults(poll: Poll, language: String?) {
    val locale = LocalConfiguration.current.locales[0]
    val fractions = poll.fractions()
    val leading = poll.leadingOptions()
    poll.options.forEachIndexed { index, option ->
        val fraction = fractions[index]
        val isLeading = index in leading
        val own = index in poll.ownVotes
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = OptionMinHeight),
                contentAlignment = Alignment.CenterStart,
            ) {
                // 得票率のバー (0% でも存在が分かるよう最小幅を持たせる)
                Box(Modifier.matchParentSize()) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((fraction ?: 0f).coerceIn(0.015f, 1f))
                            .clip(OptionShape)
                            .background(
                                if (isLeading) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                            ),
                    )
                }
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EmojiText(
                        text = option.title,
                        emojis = poll.emojis,
                        postContent = true,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (isLeading) FontWeight.Bold else FontWeight.Normal,
                        ),
                        color = if (isLeading) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false),
                        language = language,
                    )
                    if (own) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Symbols.Filled.CheckCircle,
                            contentDescription = stringResource(R.string.poll_your_choice),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            if (fraction != null) {
                Text(
                    text = formatPercent(fraction, locale),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (isLeading) FontWeight.Bold else FontWeight.Normal,
                    ),
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .padding(start = 12.dp)
                        .width(52.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PollChoices(poll: Poll, onVote: suspend (List<Int>) -> Boolean, language: String?) {
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable(poll.id) { mutableStateOf(emptyList<Int>()) }
    var submitting by remember(poll.id) { mutableStateOf(false) }
    var failed by remember(poll.id) { mutableStateOf(false) }

    fun submit(choices: List<Int>) {
        submitting = true
        failed = false
        scope.launch {
            failed = !onVote(choices)
            submitting = false
        }
    }

    // ボタンは最小のタッチ領域 (48dp) まで上下に見えない余白を足すので、結果の行 (40dp) より間が広く見える。
    // 選択肢どうしの間隔を結果と揃えるため外す (押せる範囲は見た目どおりの 40dp になる)
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        // 文字色はボタンの色 (colors) に任せる (送信中の無効の色もボタンが決める)。選択肢は既定の onSurfaceVariant
        // ではなく primary。選んだもの (複数選択) は投稿欄の「複数選択」のチップ (FilterChip) と同じ secondaryContainer の
        // 塗り + 先頭のチェック。形と輪郭は選んでも変えない (ボタンの既定は角が変わり、輪郭が消える)
        val colorScheme = MaterialTheme.colorScheme
        val buttonColors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary)
        val toggleColors = OutlinedToggleButtonDefaults.colors(
            contentColor = colorScheme.primary,
            checkedContainerColor = colorScheme.secondaryContainer,
            checkedContentColor = colorScheme.onSecondaryContainer,
        )
        val toggleShapes = ToggleButtonShapes(
            shape = ToggleButtonDefaults.shape,
            pressedShape = ToggleButtonDefaults.pressedShape,
            checkedShape = ToggleButtonDefaults.shape,
        )
        poll.options.forEachIndexed { index, option ->
            val label: @Composable () -> Unit = {
                EmojiText(
                    text = option.title,
                    emojis = poll.emojis,
                    postContent = true,
                    style = MaterialTheme.typography.labelLarge,
                    language = language,
                )
            }
            if (poll.multiple) {
                OutlinedToggleButton(
                    checked = index in selected,
                    onCheckedChange = { checked -> selected = if (checked) selected + index else selected - index },
                    enabled = !submitting,
                    shapes = toggleShapes,
                    colors = toggleColors,
                    border = ButtonDefaults.outlinedButtonBorder(enabled = !submitting),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = OptionMinHeight),
                ) {
                    if (index in selected) {
                        Icon(Symbols.Filled.Check, contentDescription = null, modifier = Modifier.size(SelectedCheckSize))
                        Spacer(Modifier.width(8.dp))
                    }
                    label()
                }
            } else {
                OutlinedButton(
                    onClick = { submit(listOf(index)) },
                    enabled = !submitting,
                    colors = buttonColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = OptionMinHeight),
                ) { label() }
            }
        }
        if (poll.multiple) {
            Button(
                onClick = { submit(selected.sorted()) },
                enabled = selected.isNotEmpty() && !submitting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.poll_vote))
            }
        }
    }
    if (failed) {
        Text(
            text = stringResource(R.string.poll_vote_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun PollFooter(poll: Poll) {
    val count = if (poll.multiple && poll.votersCount != null) {
        pluralStringResource(R.plurals.poll_voters, poll.votersCount, poll.votersCount)
    } else {
        pluralStringResource(R.plurals.poll_votes, poll.votesCount, poll.votesCount)
    }
    val state = when {
        poll.expired -> stringResource(R.string.poll_final_results)
        poll.expiresAt != null -> when (val left = timeLeft(poll.expiresAt, LocalNow.current)) {
            is TimeLeft.Days -> pluralStringResource(R.plurals.poll_days_left, left.value, left.value)
            is TimeLeft.Hours -> pluralStringResource(R.plurals.poll_hours_left, left.value, left.value)
            is TimeLeft.Minutes -> pluralStringResource(R.plurals.poll_minutes_left, left.value, left.value)
            TimeLeft.Ended -> stringResource(R.string.poll_final_results)
        }
        else -> null
    }
    Text(
        text = listOfNotNull(count, state).joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp),
    )
}
