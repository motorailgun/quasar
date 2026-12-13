package es.aria_on_the_planet.quasar.ui.component.text

import androidx.compose.ui.text.AnnotatedString
import es.aria_on_the_planet.quasar.domain.model.CustomEmoji
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class EmojiAnnotatedStringTest {
    private val blobcat = CustomEmoji("blobcat", "https://e/blobcat.png", "https://e/blobcat_s.png")

    @Test
    fun replacesKnownShortcodeWithInlineContent() {
        val result = AnnotatedString("hi :blobcat: there").replaceEmojiShortcodes(listOf(blobcat))
        // alternateText として元の shortcode は残る
        assertEquals("hi :blobcat: there", result.text)
        val inline = result.getStringAnnotations(0, result.length)
            .filter { it.tag == "androidx.compose.foundation.text.inlineContent" }
        assertEquals(listOf("emoji:blobcat"), inline.map { it.item })
        assertEquals(3, inline.single().start)
        assertEquals(12, inline.single().end)
    }

    @Test
    fun leavesUnknownShortcodeUntouched() {
        val source = AnnotatedString("time 12:30:00 :unknown:")
        assertSame(source, source.replaceEmojiShortcodes(listOf(blobcat)))
    }

    @Test
    fun simplifiesMastodonLinkSpans() {
        val html = """<a href="https://example.com/very/long"><span class="invisible">https://</span><span class="ellipsis">example.com/ve</span><span class="invisible">ry/long</span></a>"""
        assertEquals(
            """<a href="https://example.com/very/long">example.com/ve…</a>""",
            simplifyMastodonHtml(html),
        )
    }

    @Test
    fun removesQuoteInlineFallback() {
        val html = """<p class="quote-inline">RE: <a href="https://e/@a/1"><span class="invisible">https://</span><span class="ellipsis">e/@a/1</span></a></p><p>body</p>"""
        assertEquals("<p>body</p>", simplifyMastodonHtml(html))

        // Misskey 由来
        val misskey = """本文<br><br><span class="quote-inline">RE: <a href="https://m/notes/1">https://m/notes/1</a></span>"""
        assertEquals("本文", simplifyMastodonHtml(misskey))
    }

    @Test
    fun keepsBlankLineBetweenParagraphs() {
        assertEquals("<p>a<br><br>b<br>c</p>", simplifyMastodonHtml("<p>a</p><p>b<br>c</p>"))
        assertEquals("<p>a<br><br>b</p>", simplifyMastodonHtml("<p>a</p>\n<p class=\"x\">b</p>"))
        // 引用のフォールバックを除いた後に残る段落は 1 つ
        val quoted = """<p class="quote-inline">RE: <a href="https://e/@a/1">e/@a/1</a></p><p>a</p><p>b</p>"""
        assertEquals("<p>a<br><br>b</p>", simplifyMastodonHtml(quoted))
    }

    @Test
    fun copyKeepsFullUrls() {
        val html = """<p>see <a href="https://example.com/very/long"><span class="invisible">https://</span><span class="ellipsis">example.com/ve</span><span class="invisible">ry/long</span></a></p><p>next</p>"""
        assertEquals(
            """<p>see <a href="https://example.com/very/long">https://example.com/very/long</a><br><br>next</p>""",
            mastodonHtmlForCopy(html),
        )
        // 引用のフォールバックは除く
        val quoted = """<p class="quote-inline">RE: <a href="https://e/@a/1">e/@a/1</a></p><p>body</p>"""
        assertEquals("<p>body</p>", mastodonHtmlForCopy(quoted))
    }

    @Test
    fun postHasTextIgnoresTagsAndQuoteFallback() {
        assertEquals(false, postHasText(""))
        assertEquals(false, postHasText("<p></p>"))
        assertEquals(false, postHasText("<p> <br>\n</p>"))
        // 引用のフォールバックだけ (引用だけのポスト)
        assertEquals(false, postHasText("""<p class="quote-inline">RE: <a href="https://e/@a/1">e/@a/1</a></p>"""))
        assertEquals(true, postHasText("<p>a</p>"))
        assertEquals(true, postHasText("""<p class="quote-inline">RE: x</p><p>body</p>"""))
        // 全角スペース・文字参照は文字 (postPlainText も残す)
        assertEquals(true, postHasText("<p>　</p>"))
        assertEquals(true, postHasText("<p>&nbsp;</p>"))
        // 属性の中の文字は数えない
        assertEquals(false, postHasText("""<a href="https://e/x"></a>"""))
    }

    @Test
    fun keepsCodeBlockWhitespace() {
        // Pleroma / Akkoma のコードブロック。改行は <br>、空白は &#160;、タブは 8 桁の区切りまで、最後の改行は落とす
        val html = "<p>stats:</p><pre><code> Year\tN\n  2019:\t 2\n</code></pre><p>after</p>"
        val sp = "&#160;"
        assertEquals(
            "<p>stats:<br><br><tt><tt>${sp}Year${sp.repeat(3)}N<br>${sp.repeat(2)}2019:${sp}${sp}2</tt></tt><br><br>after</p>",
            simplifyMastodonHtml(html),
        )
    }

    @Test
    fun codeBlockKeepsTagsAndCountsEntitiesAsOneColumn() {
        // タグの中の空白は触らない。文字参照は 1 桁。<br> で桁は 0 に戻る
        val html = "<pre><span class=\"k\">a&amp;b</span>\tc<br>d\te</pre>"
        val sp = "&#160;"
        assertEquals(
            """<p><tt><span class="k">a&amp;b</span>${sp.repeat(5)}c<br>d${sp.repeat(7)}e</tt></p>""",
            simplifyMastodonHtml(html),
        )
    }

    @Test
    fun codeBlockDropsNewlineAfterOpeningTag() {
        assertEquals("<p><tt>x</tt></p>", simplifyMastodonHtml("<pre>\nx\n</pre>"))
    }

    @Test
    fun inlineCodeIsMonospace() {
        assertEquals("<p>run <tt>ls -l</tt></p>", simplifyMastodonHtml("""<p>run <code class="x">ls -l</code></p>"""))
    }

    @Test
    fun copyKeepsCodeBlockTabs() {
        assertEquals(
            "<p>a<br><br><tt><code>x\ty&#160;&#160;z<br>w</code></tt></p>",
            mastodonHtmlForCopy("<p>a</p><pre><code>x\ty  z\nw\n</code></pre>"),
        )
    }

    @Test
    fun onlyHtmlWhitespaceIsTrimmable() {
        assertEquals(listOf(true, true, true, true, true), listOf(' ', '\t', '\n', '\r', '\u000C').map { it.isHtmlWhitespace() })
        // 全角スペースで揃えた行頭・コードブロックの字下げは削らない
        assertEquals(false, '\u3000'.isHtmlWhitespace())
        assertEquals(false, '\u00A0'.isHtmlWhitespace())
    }
}
