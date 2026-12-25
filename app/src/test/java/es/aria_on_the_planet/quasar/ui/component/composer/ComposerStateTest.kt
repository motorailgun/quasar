package es.aria_on_the_planet.quasar.ui.component.composer

import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.PostDraft
import es.aria_on_the_planet.quasar.domain.model.PostVisibility
import es.aria_on_the_planet.quasar.domain.model.User
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class ComposerStateTest {
    private fun post(id: String) = Post(
        id, User("a", "alice", "", "https://e.invalid", "", "", emptyList()), "", Instant.EPOCH, 0, 0, 0, emptyList(),
        contentWarning = "target cw", visibility = PostVisibility.Direct,
    )

    @Test
    fun restoredReplyKeepsTheDraftAsWritten() {
        val draft = PostDraft("@alice hi", visibility = PostVisibility.Unlisted)
        val state = ComposerState()
        state.load(draft)
        state.restoreContext(replyTo = post("1"), quote = post("2"))
        // 返信ボタンと違い、返信先の公開範囲・CW・宛先に合わせて書き換えない
        assertEquals(draft.copy(inReplyToId = "1", quotedStatusId = "2"), state.toDraft())
        state.cancelReply()
        state.cancelQuote()
        assertEquals(draft, state.toDraft())
    }
}
