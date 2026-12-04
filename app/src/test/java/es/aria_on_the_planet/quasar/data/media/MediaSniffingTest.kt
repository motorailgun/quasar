package es.aria_on_the_planet.quasar.data.media

import es.aria_on_the_planet.quasar.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaSniffingTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun ascii(text: String, padTo: Int = 16) = text.toByteArray(Charsets.ISO_8859_1).copyOf(maxOf(padTo, text.length))

    @Test
    fun mimeDecidesWhenItNamesAKind() {
        assertEquals(MediaType.Image, mediaTypeOfMime("image/apng"))
        assertEquals(MediaType.Image, mediaTypeOfMime("IMAGE/PNG; charset=binary"))
        assertEquals(MediaType.Video, mediaTypeOfMime("video/matroska"))
        assertEquals(MediaType.Audio, mediaTypeOfMime("audio/ogg"))
        assertNull(mediaTypeOfMime("application/octet-stream"))
        assertNull(mediaTypeOfMime("text/html; charset=utf-8"))
        assertNull(mediaTypeOfMime("image/svg+xml"))
        assertNull(mediaTypeOfMime(""))
        assertNull(mediaTypeOfMime(null))
    }

    @Test
    fun magicNumbers() {
        assertEquals(MediaType.Image, mediaTypeOfBytes(ascii("GIF89a")))
        assertEquals(MediaType.Image, mediaTypeOfBytes(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0)))
        assertEquals(MediaType.Image, mediaTypeOfBytes(bytes(0xFF, 0xD8, 0xFF, 0xE0)))
        assertEquals(MediaType.Image, mediaTypeOfBytes(ascii("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ")))
        assertEquals(MediaType.Video, mediaTypeOfBytes(ascii("RIFF\u0000\u0000\u0000\u0000AVI LIST")))
        assertEquals(MediaType.Audio, mediaTypeOfBytes(ascii("RIFF\u0000\u0000\u0000\u0000WAVEfmt ")))
        // Matroska / WebM
        assertEquals(MediaType.Video, mediaTypeOfBytes(bytes(0x1A, 0x45, 0xDF, 0xA3, 0x9F, 0x42)))
        assertEquals(MediaType.Audio, mediaTypeOfBytes(ascii("OggS")))
        assertEquals(MediaType.Audio, mediaTypeOfBytes(ascii("fLaC")))
        assertEquals(MediaType.Audio, mediaTypeOfBytes(ascii("ID3")))
        // MPEG-1 Layer III のフレームの頭
        assertEquals(MediaType.Audio, mediaTypeOfBytes(bytes(0xFF, 0xFB, 0x90, 0x64)))
        assertNull(mediaTypeOfBytes(ascii("<!DOCTYPE html>")))
        assertNull(mediaTypeOfBytes(ByteArray(0)))
    }

    @Test
    fun isoBmffBrands() {
        fun ftyp(brand: String) = ascii("\u0000\u0000\u0000\u0018ftyp$brand")
        assertEquals(MediaType.Video, mediaTypeOfBytes(ftyp("isom")))
        assertEquals(MediaType.Video, mediaTypeOfBytes(ftyp("qt  ")))
        assertEquals(MediaType.Image, mediaTypeOfBytes(ftyp("avif")))
        assertEquals(MediaType.Image, mediaTypeOfBytes(ftyp("heic")))
        assertEquals(MediaType.Audio, mediaTypeOfBytes(ftyp("M4A ")))
    }

    @Test
    fun fileNameExtensions() {
        assertEquals(MediaType.Video, mediaTypeOfFileName("test.mkv"))
        assertEquals(MediaType.Image, mediaTypeOfFileName("bounce_once.png.apng"))
        assertEquals(MediaType.Audio, mediaTypeOfFileName("Song.FLAC"))
        assertNull(mediaTypeOfFileName("archive.zip"))
        assertNull(mediaTypeOfFileName("noextension"))
    }

    @Test
    fun orderIsMimeThenBytesThenFileName() {
        // Misskey は mkv を octet-stream で返す: 中身で決める
        assertEquals(
            MediaType.Video,
            sniffMediaType("application/octet-stream", bytes(0x1A, 0x45, 0xDF, 0xA3), "test.txt"),
        )
        // 中身で分からなければファイル名
        assertEquals(MediaType.Video, sniffMediaType("application/octet-stream", ascii("????"), "test.mkv"))
        // Content-Type が種類を表していればそれ
        assertEquals(MediaType.Image, sniffMediaType("image/apng", bytes(0x1A, 0x45, 0xDF, 0xA3), null))
        assertNull(sniffMediaType("application/zip", ascii("PK"), "a.zip"))
        assertNull(sniffMediaType(null, null, null))
    }

    @Test
    fun contentDispositionFileName() {
        assertEquals("test.mkv", fileNameOfContentDisposition("inline; filename=test.mkv"))
        assertEquals("a b.png", fileNameOfContentDisposition("attachment; filename=\"a b.png\""))
        // filename* を優先する (パーセントエンコードの UTF-8)
        assertEquals(
            "動画.mkv",
            fileNameOfContentDisposition("inline; filename=\"video.mkv\"; filename*=UTF-8''%E5%8B%95%E7%94%BB.mkv"),
        )
        assertNull(fileNameOfContentDisposition("inline"))
        assertNull(fileNameOfContentDisposition(null))
    }

    @Test
    fun contentRangeTotal() {
        assertEquals(4_282_746L, totalSizeOfContentRange("bytes 0-63/4282746"))
        assertNull(totalSizeOfContentRange("bytes 0-63/*"))
        assertNull(totalSizeOfContentRange("garbage"))
        assertNull(totalSizeOfContentRange(null))
    }
}
