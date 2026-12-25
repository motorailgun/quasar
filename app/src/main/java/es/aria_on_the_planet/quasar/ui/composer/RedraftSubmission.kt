package es.aria_on_the_planet.quasar.ui.composer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.PostDraft
import es.aria_on_the_planet.quasar.domain.model.UploadState
import kotlinx.coroutines.delay

/** 元のポストは消えたが、その添付がまだ元のポストから外れていない (待っても新しいポストに付けられなかった)。 */
class AttachmentsHeldException : Exception("Attachments are still held by the deleted post")

/**
 * 「削除して再編集」の送信の段取り: 元のポストを消す → 引き継ぐ添付が元のポストから外れるのを待つ → 投稿する。
 *
 * * 投稿済みのメディアは、元のポストを消すまで新しいポストに付けられない (なので投稿より先に消す)。しかも外れるのはサーバの
 *   裏の処理 (Sidekiq) なので、削除の応答の直後ではまだ付けられない。4.3 以降はエラーになるが、3.5 は添付の無いポストが
 *   黙って投稿されるので、必ず外れたことを確かめてから送る。
 * * 途中で失敗したら [submit] をもう一度呼べば続きから行う (消し終えていたら消さない)。
 * * 引き継ぐ添付の代替テキストも、元のポストに付いている間は変えられないので、外れてから反映する。
 *
 * 通信は関数で受け取るので、偽物でテストできる (`RedraftSubmissionTest`)。
 *
 * @param originalMedia 元のポストの添付 (メディアの ID → 代替テキスト)。
 * @param isMediaAvailable メディアが新しいポストに付けられる (どのポストにも付いていない) か。
 */
class RedraftSubmission(
    originalMedia: Map<String, String>,
    private val delete: suspend () -> Unit,
    private val isMediaAvailable: suspend (mediaId: String) -> Boolean,
    private val updateDescription: suspend (mediaId: String, description: String) -> Unit,
    private val publish: suspend (PostDraft, idempotencyKey: String) -> Post,
    private val wait: suspend (millis: Long) -> Unit = { delay(it) },
) {
    /** 元の添付の、サーバにある代替テキスト。 */
    private val descriptions = originalMedia.toMutableMap()

    /** 元のポストを消し終えたか (この後は、投稿するまで中身がこの下書きにしか無い)。snapshot の状態。 */
    var originalDeleted by mutableStateOf(false)
        private set

    /** 元のポストの添付か (代替テキストは [submit] で反映する)。 */
    fun isOriginalMedia(mediaId: String): Boolean = mediaId in descriptions

    suspend fun submit(draft: PostDraft, idempotencyKey: String): Post {
        if (!originalDeleted) {
            delete()
            originalDeleted = true
        }
        draft.attachments.forEach { attachment ->
            val mediaId = (attachment.state as? UploadState.Uploaded)?.mediaId ?: return@forEach
            val current = descriptions[mediaId] ?: return@forEach
            awaitAvailable(mediaId)
            if (attachment.description != current) {
                updateDescription(mediaId, attachment.description)
                descriptions[mediaId] = attachment.description
            }
        }
        return publish(draft, idempotencyKey)
    }

    private suspend fun awaitAvailable(mediaId: String) {
        repeat(MaxPolls) { attempt ->
            if (isMediaAvailable(mediaId)) return
            wait(((attempt + 1) * PollStepMillis).coerceAtMost(MaxPollMillis))
        }
        if (!isMediaAvailable(mediaId)) throw AttachmentsHeldException()
    }

    private companion object {
        /** 0.5 秒から 0.5 秒ずつ延ばし、3 秒で頭打ち。合計でおよそ 40 秒待つ。 */
        const val MaxPolls = 16
        const val PollStepMillis = 500L
        const val MaxPollMillis = 3000L
    }
}
