package es.aria_on_the_planet.quasar.data.media

import android.util.Log
import es.aria_on_the_planet.quasar.domain.model.MediaAttachment
import es.aria_on_the_planet.quasar.domain.model.NetworkCost
import es.aria_on_the_planet.quasar.domain.model.settings.UnknownMediaSettings
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** [UnknownMediaResolver.resolve] の結果。 */
sealed interface UnknownMediaResult {
    /** 種類が分かった。[media] は種類と読む URL を差し替えたもの。 */
    data class Resolved(val media: MediaAttachment) : UnknownMediaResult

    /** 投稿元のファイルが上限 ([limitBytes]) より大きいので読まない。 */
    data class TooLarge(val sizeBytes: Long, val limitBytes: Long) : UnknownMediaResult

    /** 分からなかった (取り直しも直接の読み込みもできない・しない)。 */
    data object Unresolved : UnknownMediaResult
}

/**
 * 種類の分からない (`type: unknown`) 添付メディアの種類を調べる。Mastodon はリモートの添付を取ってこられなかったとき
 * (相手の `mediaType` が受け付ける一覧に無い = Misskey の APNG・mkv 等、取得の失敗、大きさ・解像度の上限) に unknown のまま残す。
 *
 * 1. 接続中のサーバー: unknown の `url` は `/media_proxy/:id/original` で、そこへのリクエストでサーバーが取り直す。取れれば
 *    ファイルへリダイレクトされ、サーバー側の種類も直る (APNG はこれで画像になる。中身で判定し直すため)。HEAD で十分。
 * 2. 投稿元のサーバー ([UnknownMediaSettings.fetchRemote] のときだけ。実験的機能): `remote_url` に HEAD し、Content-Type・
 *    大きさ・ファイル名を見る。種類か大きさが分からなければ先頭の [SniffBytes] バイトを Range で取って中身で決める。
 *    大きさが分からない・上限 (従量制でない / 従量制 / データセーバー中で別) を超えるものは読まない。
 *
 * どちらのリクエストにも認証情報は付けない (アプリ共通の OkHttp はトークンを付けない)。
 */
class UnknownMediaResolver(okHttpClient: OkHttpClient) {
    // サーバーは取り直しを終えてから応答するので、読み取りのタイムアウトを長めにする
    private val serverClient = okHttpClient.newBuilder().readTimeout(30, TimeUnit.SECONDS).build()
    private val remoteClient = okHttpClient

    /** @param cost 今のネットワーク (投稿元から読むときの上限を決める。[UnknownMediaSettings.maxSizeBytes])。 */
    suspend fun resolve(
        media: MediaAttachment,
        settings: UnknownMediaSettings,
        cost: NetworkCost,
    ): UnknownMediaResult = withContext(Dispatchers.IO) {
        media.url?.let { url -> fromServer(media, url) }?.let { return@withContext it }
        val remoteUrl = media.remoteUrl?.takeIf { settings.fetchRemote } ?: return@withContext UnknownMediaResult.Unresolved
        fromRemote(media, remoteUrl, settings.maxSizeBytes(cost))
    }

    private fun fromServer(media: MediaAttachment, url: String): UnknownMediaResult? {
        val (finalUrl, type) = runCatching {
            serverClient.newCall(Request.Builder().url(url).head().build()).execute().use { response ->
                if (!response.isSuccessful) return null
                response.request.url.toString() to mediaTypeOfMime(response.header("Content-Type"))
            }
        }.getOrElse { e ->
            Log.i(Tag, "server re-fetch failed: ${e.javaClass.simpleName}")
            return null
        }
        type ?: return null
        Log.i(Tag, "resolved by the server: $type")
        return UnknownMediaResult.Resolved(media.copy(type = type, url = finalUrl))
    }

    private fun fromRemote(media: MediaAttachment, url: String, limitBytes: Long): UnknownMediaResult {
        // HEAD を受け付けないサーバーもあるので、失敗しても Range の GET で続ける
        val head = runCatching {
            remoteClient.newCall(Request.Builder().url(url).head().build()).execute().use { response ->
                response.takeIf { it.isSuccessful }?.let(::Probe)
            }
        }.getOrNull()
        var size = head?.length
        var type = mediaTypeOfMime(head?.contentType)
        var finalUrl = head?.finalUrl ?: url
        if (type == null || size == null) {
            val range = runCatching { readHead(url) }.getOrElse { e ->
                Log.i(Tag, "remote probe failed: ${e.javaClass.simpleName}")
                null
            }
            size = size ?: range?.length
            type = type ?: sniffMediaType(range?.contentType, range?.bytes, range?.fileName ?: head?.fileName)
            finalUrl = range?.finalUrl ?: finalUrl
        }
        // 大きさが分からなければ上限を守れないので読まない
        if (size == null || type == null) {
            Log.i(Tag, "remote: unresolved (size known: ${size != null}, type: $type)")
            return UnknownMediaResult.Unresolved
        }
        if (size > limitBytes) {
            Log.i(Tag, "remote: over the size limit")
            return UnknownMediaResult.TooLarge(size, limitBytes)
        }
        Log.i(Tag, "resolved from the remote: $type")
        // 接続中のサーバーの url (取り直せなかった media_proxy) は読めないので、投稿元だけにする
        return UnknownMediaResult.Resolved(media.copy(type = type, url = finalUrl, remoteUrl = finalUrl))
    }

    /** 先頭 [SniffBytes] バイトだけを取る。Range を無視して全体を返すサーバーでも、先頭だけ読んで閉じる。 */
    private fun readHead(url: String): Probe? {
        val request = Request.Builder().url(url).header("Range", "bytes=0-${SniffBytes - 1}").build()
        return remoteClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val bytes = response.body.source().let { source ->
                source.request(SniffBytes.toLong())
                val available = minOf(source.buffer.size, SniffBytes.toLong())
                source.buffer.readByteArray(available)
            }
            Probe(response, bytes)
        }
    }

    /** 応答から読んだもの。[length] はファイル全体の大きさ (部分の応答なら Content-Range から)。 */
    private class Probe(response: Response, val bytes: ByteArray? = null) {
        val finalUrl = response.request.url.toString()
        val contentType = response.header("Content-Type")
        val fileName = fileNameOfContentDisposition(response.header("Content-Disposition"))
        val length = if (response.code == HttpPartialContent) {
            totalSizeOfContentRange(response.header("Content-Range"))
        } else {
            response.header("Content-Length")?.toLongOrNull()?.takeIf { it >= 0 }
        }
    }

    private companion object {
        const val Tag = "UnknownMedia"
        const val HttpPartialContent = 206
    }
}

