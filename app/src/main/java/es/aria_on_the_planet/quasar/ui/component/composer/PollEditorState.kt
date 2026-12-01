package es.aria_on_the_planet.quasar.ui.component.composer

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import es.aria_on_the_planet.quasar.domain.model.PollDraft
import kotlin.time.Duration

/**
 * 投稿欄の投票の入力状態 ([ComposerState.poll])。選択肢は本文と同じく欄ごとの [TextFieldState] で持ち、
 * 送るときに [toDraft] で [PollDraft] にする。
 */
@Stable
class PollEditorState(draft: PollDraft = PollDraft()) {
    /**
     * 選択肢 1 つ。[key] は端末内で振る番号で、一覧の並び ([androidx.compose.runtime.key]) に使う
     * (途中の選択肢を消しても、後ろの欄の文字・カーソルが前の欄にずれない)。
     */
    class Option(val key: Long, val text: TextFieldState)

    private var nextKey = 0L

    val options = mutableStateListOf<Option>().apply { draft.options.forEach { add(newOption(it)) } }
    var expiresIn: Duration by mutableStateOf(draft.expiresIn)
    var multiple: Boolean by mutableStateOf(draft.multiple)

    fun addOption() {
        options += newOption("")
    }

    fun removeOption(key: Long) {
        options.removeAll { it.key == key }
    }

    /** スナップショットから読むので、`derivedStateOf` 等の中で使えば入力に追従する。 */
    fun toDraft(): PollDraft = PollDraft(
        options = options.map { it.text.text.toString() },
        expiresIn = expiresIn,
        multiple = multiple,
    )

    private fun newOption(text: String) = Option(nextKey++, TextFieldState(text))
}
