package es.aria_on_the_planet.quasar.ui.composer

import es.aria_on_the_planet.quasar.domain.model.DraftAttachment
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.PostDraft
import es.aria_on_the_planet.quasar.domain.model.UploadState
import es.aria_on_the_planet.quasar.domain.model.User
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Instant

class RedraftSubmissionTest {
    private val log = mutableListOf<String>()
    private var failDelete = false
    private var failPublish = false

    /** メディアが外れるまでに「まだ」と答える回数。 */
    private var heldFor = 0

    private fun submission(vararg originalMedia: Pair<String, String>) = RedraftSubmission(
        originalMedia = originalMedia.toMap(),
        delete = {
            log += "delete"
            if (failDelete) throw IOException("delete")
        },
        isMediaAvailable = { id ->
            log += "check $id"
            heldFor-- <= 0
        },
        updateDescription = { id, description -> log += "describe $id=$description" },
        publish = { draft, key ->
            log += "publish ${draft.text} $key"
            if (failPublish) throw IOException("publish")
            post
        },
        wait = { log += "wait $it" },
    )

    private val post = Post(
        "2", User("me", "me", "", "https://e.invalid", "", "", emptyList()), "", Instant.EPOCH, 0, 0, 0, emptyList(),
    )

    private fun attachment(id: String, description: String = "") =
        DraftAttachment(id, null, description, UploadState.Uploaded(id))

    private fun RedraftSubmission.send(vararg attachments: DraftAttachment) =
        runBlocking { submit(PostDraft("x", attachments = attachments.toList()), "k") }

    @Test
    fun deletesThenPublishes() {
        val submission = submission()
        assertFalse(submission.originalDeleted)
        assertEquals(post, submission.send())
        assertEquals(listOf("delete", "publish x k"), log)
        assertTrue(submission.originalDeleted)
    }

    @Test
    fun waitsUntilOriginalMediaIsReleased() {
        heldFor = 2
        submission("1" to "alt").send(attachment("1", "alt"))
        assertEquals(listOf("delete", "check 1", "wait 500", "check 1", "wait 1000", "check 1", "publish x k"), log)
    }

    @Test
    fun onlyKeptOriginalMediaIsWaitedFor() {
        // 外した元の添付 (2) と新しく付けた添付 (9) は待たない
        submission("1" to "", "2" to "").send(attachment("1"), attachment("9", "new"))
        assertEquals(listOf("delete", "check 1", "publish x k"), log)
    }

    @Test
    fun changedDescriptionIsSentAfterRelease() {
        val submission = submission("1" to "old")
        failPublish = true
        assertThrows(IOException::class.java) { submission.send(attachment("1", "new")) }
        assertEquals(listOf("delete", "check 1", "describe 1=new", "publish x k"), log)
        // 送り直しでは同じ代替テキストは送らず、元に戻したらそれを送る
        log.clear()
        assertThrows(IOException::class.java) { submission.send(attachment("1", "new")) }
        assertEquals(listOf("check 1", "publish x k"), log)
        log.clear()
        failPublish = false
        submission.send(attachment("1", "old"))
        assertEquals(listOf("check 1", "describe 1=old", "publish x k"), log)
    }

    @Test
    fun nothingIsPostedWhenDeletionFails() {
        val submission = submission()
        failDelete = true
        assertThrows(IOException::class.java) { submission.send() }
        assertEquals(listOf("delete"), log)
        assertFalse(submission.originalDeleted)
    }

    @Test
    fun givesUpWithoutPostingWhileMediaIsHeldAndResumes() {
        val submission = submission("1" to "")
        heldFor = Int.MAX_VALUE
        assertThrows(AttachmentsHeldException::class.java) { submission.send(attachment("1")) }
        assertFalse(log.any { it.startsWith("publish") })
        assertTrue(submission.originalDeleted)
        // やり直しでは消さずに続きから
        log.clear()
        heldFor = 0
        submission.send(attachment("1"))
        assertEquals(listOf("check 1", "publish x k"), log)
    }
}
