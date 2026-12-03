package es.aria_on_the_planet.quasar.data.media

import es.aria_on_the_planet.quasar.domain.model.MediaType
import java.net.URLDecoder

/**
 * 取ってきたファイルの種類を、応答の Content-Type・先頭のバイト列・ファイル名 (Content-Disposition) から決める。
 * 種類の分からない (`type: unknown`) 添付を表示するため ([UnknownMediaResolver])。
 *
 * 決め方は Content-Type (`image/`・`video/`・`audio/` で始まるもの) → 先頭のバイト列 → ファイル名の拡張子の順。
 * Misskey はブラウザで安全に出せない形式 (mkv 等) を `application/octet-stream` で返すので、そのときは中身で決める。
 * 表示できない形式 (SVG 等) と、どれでも分からないものは `null`。
 */
fun sniffMediaType(contentType: String?, head: ByteArray?, fileName: String?): MediaType? =
    mediaTypeOfMime(contentType) ?: head?.let(::mediaTypeOfBytes) ?: fileName?.let(::mediaTypeOfFileName)

/** Content-Type (引数等は無視) から。`application/octet-stream` 等、種類を表さないものは `null`。 */
fun mediaTypeOfMime(contentType: String?): MediaType? {
    val mime = contentType?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    if (mime in UndisplayableMimeTypes) return null
    return when (mime.substringBefore('/')) {
        "image" -> MediaType.Image
        "video" -> MediaType.Video
        "audio" -> MediaType.Audio
        else -> null
    }
}

/** 先頭のバイト列 (マジックナンバー) から。先頭 [SniffBytes] バイトあれば足りる。 */
fun mediaTypeOfBytes(head: ByteArray): MediaType? {
    fun at(offset: Int, vararg bytes: Int) =
        head.size >= offset + bytes.size && bytes.indices.all { head[offset + it].toInt() and 0xFF == bytes[it] }
    fun ascii(offset: Int, text: String) = at(offset, *text.map { it.code }.toIntArray())
    return when {
        ascii(0, "GIF8") -> MediaType.Image
        at(0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> MediaType.Image
        at(0, 0xFF, 0xD8, 0xFF) -> MediaType.Image
        ascii(0, "BM") && head.size >= 14 -> MediaType.Image
        ascii(0, "RIFF") && ascii(8, "WEBP") -> MediaType.Image
        ascii(0, "RIFF") && ascii(8, "AVI ") -> MediaType.Video
        ascii(0, "RIFF") && ascii(8, "WAVE") -> MediaType.Audio
        ascii(4, "ftyp") -> mediaTypeOfFtypBrand(head.copyOfRange(8, minOf(12, head.size)).decodeToString())
        // EBML (Matroska / WebM)
        at(0, 0x1A, 0x45, 0xDF, 0xA3) -> MediaType.Video
        ascii(0, "OggS") -> MediaType.Audio
        ascii(0, "fLaC") -> MediaType.Audio
        ascii(0, "ID3") -> MediaType.Audio
        // MPEG オーディオのフレームの同期 (11 ビットの 1) + レイヤが 0 でない
        head.size >= 2 && head[0].toInt() and 0xFF == 0xFF && head[1].toInt() and 0xE0 == 0xE0 &&
            head[1].toInt() and 0x06 != 0 -> MediaType.Audio
        else -> null
    }
}

/** ISO BMFF (`ftyp`) の major brand から。画像 (AVIF / HEIF)・音声 (M4A) 以外は動画。 */
private fun mediaTypeOfFtypBrand(brand: String): MediaType = when (brand.lowercase()) {
    "avif", "avis", "heic", "heix", "hevc", "hevx", "mif1", "msf1" -> MediaType.Image
    "m4a ", "m4b ", "m4p " -> MediaType.Audio
    else -> MediaType.Video
}

/** ファイル名の拡張子から (Mastodon が受け付ける拡張子 + Misskey でよく付くもの)。 */
fun mediaTypeOfFileName(fileName: String): MediaType? {
    if ('.' !in fileName) return null
    return when (fileName.substringAfterLast('.').lowercase()) {
        "jpg", "jpeg", "png", "apng", "gif", "webp", "avif", "heic", "heif", "bmp" -> MediaType.Image
        "mp4", "m4v", "mov", "webm", "mkv", "avi", "ogv", "3gp" -> MediaType.Video
        "mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac" -> MediaType.Audio
        else -> null
    }
}

/**
 * Content-Disposition のファイル名。`filename*` (RFC 5987、`UTF-8''...` のパーセントエンコード) を優先し、無ければ `filename`
 * (引用符はあってもなくてもよい)。無ければ `null`。
 */
fun fileNameOfContentDisposition(header: String?): String? {
    if (header == null) return null
    val params = header.split(';').drop(1).associate { part ->
        part.substringBefore('=').trim().lowercase() to part.substringAfter('=', "").trim()
    }
    params["filename*"]?.let { value ->
        val encoded = value.substringAfter("''", "")
        if (encoded.isNotEmpty()) {
            runCatching { URLDecoder.decode(encoded.replace("+", "%2B"), Charsets.UTF_8) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }
    }
    return params["filename"]?.removeSurrounding("\"")?.takeIf { it.isNotBlank() }
}

/** Content-Range (`bytes 0-63/4282746`) のファイル全体の大きさ。分からなければ (`*`・読めない) `null`。 */
fun totalSizeOfContentRange(header: String?): Long? =
    header?.substringAfterLast('/', "")?.trim()?.toLongOrNull()?.takeIf { it >= 0 }

/** 種類を調べるために読む先頭のバイト数。 */
const val SniffBytes = 64

/** 種類 (`image/` 等) は合っているが表示できないもの。 */
private val UndisplayableMimeTypes = setOf("image/svg+xml")
