package es.aria_on_the_planet.quasar.ui.component.text

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.fromHtml
import es.aria_on_the_planet.quasar.domain.model.CustomEmoji

private val ShortcodeRegex = Regex(""":([A-Za-z0-9_]+):""")

internal const val EmojiInlineIdPrefix = "emoji:"

/**
 * この文字列中の `:shortcode:` のうち [emojis] に存在するものを inline content に置き換える。
 * 元のスタイルやリンクは保持される。
 */
internal fun AnnotatedString.replaceEmojiShortcodes(emojis: List<CustomEmoji>): AnnotatedString {
    if (emojis.isEmpty()) return this
    val known = emojis.mapTo(HashSet()) { it.shortcode }
    val matches = ShortcodeRegex.findAll(text).filter { it.groupValues[1] in known }.toList()
    if (matches.isEmpty()) return this
    val source = this
    return buildAnnotatedString {
        var last = 0
        for (match in matches) {
            append(source.subSequence(last, match.range.first))
            appendInlineContent(EmojiInlineIdPrefix + match.groupValues[1], match.value)
            last = match.range.last + 1
        }
        append(source.subSequence(last, source.length))
    }
}

/**
 * 引用に対応していないクライアント向けの「RE: <リンク>」。引用は別途表示するので取り除く。
 * Mastodon は `<p class="quote-inline">`、Misskey 由来は `<br><br><span class="quote-inline">` で来る。
 */
private val QuoteInlineRegex = Regex(
    """(?:<br\s*/?>\s*)*<(p|span) class="quote-inline">.*?</\1>""",
    RegexOption.DOT_MATCHES_ALL,
)
private val InvisibleSpanRegex = Regex("""<span class="invisible">[^<]*</span>""")
private val EllipsisSpanRegex = Regex("""<span class="ellipsis">([^<]*)</span>""")

/**
 * 段落の切れ目。`AnnotatedString.fromHtml` (`FROM_HTML_MODE_COMPACT`) は段落の間に改行を 1 つしか入れず空行が消えるので、
 * `<br><br>` にして空行を残す (Mastodon は本文の空行で段落を分ける)。
 */
private val ParagraphBreakRegex = Regex("""</p>\s*<p(?:\s[^>]*)?>""")

private val PreRegex = Regex("""<pre(?:\s[^>]*)?>(.*?)</pre\s*>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
private val CodeOpenRegex = Regex("""<code(?:\s[^>]*)?>""", RegexOption.IGNORE_CASE)
private val CodeCloseRegex = Regex("""</code\s*>""", RegexOption.IGNORE_CASE)

/** `<pre>` の中身の断片: タグ / 文字参照 / 文字の並び / 参照になっていない `&`。 */
private val HtmlPieceRegex = Regex("""<[^>]*>|&#?[A-Za-z0-9]+;|[^<&]+|&""")
private val BrTagRegex = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)

/** `<pre>` の最後の改行 (`foo\n</code></pre>` の `\n`)。ブラウザでは空行にならないので落とす。 */
private val PreTrailingNewlineRegex = Regex("""\r?\n((?:</[^>]+>)*)$""")

/** `<pre>` の中のタブの桁の区切り (端末・ブラウザの既定と同じ 8 桁)。 */
private const val PreTabWidth = 8

private const val NbspEntity = "&#160;"

/**
 * `<pre>` (コードブロック) を `Html.fromHtml` で崩れない形にする。Android の `Html` は `<pre>` を知らず、空白・改行を
 * どこでも 1 つの空白にまとめるので、中身の改行を `<br>`、空白を `&#160;` (まとめられない) にし、等幅の `<tt>` で包んだ
 * 段落にする。[expandTabs] ならタブを [PreTabWidth] 桁の区切りまでの空白にする (Android のタブ位置は 20px 刻みで列が
 * 揃わない)。コピー用はタブのまま残す。画面より広い行はそのまま折り返す (横スクロールはしない)。
 */
private fun String.preformatBlocks(expandTabs: Boolean): String = replace(PreRegex) { match ->
    val inner = match.groupValues[1]
        .removePrefix("\r\n").removePrefix("\n") // HTML でも開始タグ直後の改行は無視される
        .replace(PreTrailingNewlineRegex, "$1")
    buildString {
        append("<p><tt>")
        var column = 0
        for (piece in HtmlPieceRegex.findAll(inner)) {
            val s = piece.value
            when {
                s.startsWith("<") -> {
                    append(s)
                    if (BrTagRegex.matches(s)) column = 0
                }
                s.startsWith("&") -> {
                    append(s)
                    column++
                }
                else -> for (c in s) when (c) {
                    '\n' -> {
                        append("<br>")
                        column = 0
                    }
                    '\r' -> Unit
                    '\t' -> {
                        val next = (column / PreTabWidth + 1) * PreTabWidth
                        if (expandTabs) repeat(next - column) { append(NbspEntity) } else append('\t')
                        column = next
                    }
                    ' ' -> {
                        append(NbspEntity)
                        column++
                    }
                    else -> {
                        append(c)
                        column++
                    }
                }
            }
        }
        append("</tt></p>")
    }
}

/**
 * Mastodon の HTML を表示用に整形する。
 * URL 短縮表示用の invisible / ellipsis span の処理、引用のフォールバック段落の除去、コードブロック (`<pre>`) の空白・改行を
 * 残して等幅に、文中の `<code>` を等幅 (`<tt>`) に、段落の切れ目を空行にする。
 */
internal fun simplifyMastodonHtml(html: String): String = html
    .replace(QuoteInlineRegex, "")
    .replace(InvisibleSpanRegex, "")
    .replace(EllipsisSpanRegex, "$1…")
    .preformatBlocks(expandTabs = true)
    .replace(CodeOpenRegex, "<tt>")
    .replace(CodeCloseRegex, "</tt>")
    .replace(ParagraphBreakRegex, "<br><br>")

private val ShortenedUrlSpanRegex = Regex("""<span class="(?:invisible|ellipsis)">([^<]*)</span>""")

/**
 * コピー用に Mastodon の HTML を整形する。[simplifyMastodonHtml] と違い、短縮表示の URL は省略せず全体を残す
 * (invisible / ellipsis の span を外して中身をつなげる)。
 */
internal fun mastodonHtmlForCopy(html: String): String = html
    .replace(QuoteInlineRegex, "")
    .replace(ShortenedUrlSpanRegex, "$1")
    .preformatBlocks(expandTabs = false)
    .replace(ParagraphBreakRegex, "<br><br>")

/**
 * ポストの本文 (HTML) のプレーンテキスト (コピー用)。リンクは表示上の文字列、URL は省略しない。
 * コードブロックの空白は `&#160;` にして残しているので、普通の空白に戻す。
 */
fun postPlainText(html: String): String = AnnotatedString.fromHtml(mastodonHtmlForCopy(html)).text
    .trim { it.isHtmlWhitespace() }
    .replace('\u00A0', ' ')

/**
 * ポストの本文 (HTML) に文字があるか ([postPlainText] が空でないかの軽い判定)。一覧の全ポストのメニューで呼ぶので
 * HTML の変換はせず、タグの外に HTML の空白以外の文字があるかだけを見る (引用のフォールバックは除いてから)。
 * 文字参照 (`&nbsp;` 等) は文字として数える。
 */
fun postHasText(html: String): Boolean {
    val body = if ("quote-inline" in html) html.replace(QuoteInlineRegex, "") else html
    var inTag = false
    for (c in body) {
        when {
            inTag -> if (c == '>') inTag = false
            c == '<' -> inTag = true
            !c.isHtmlWhitespace() -> return true
        }
    }
    return false
}

/**
 * HTML の空白 (半角の空白・タブ・改行・CR・FF)。本文の前後で削ってよいのはこれだけ。Kotlin の `isWhitespace` は全角スペース
 * (U+3000) や NBSP も含むが、それらは字下げ・位置揃え (全角スペースで揃えた表、コードブロック) に使われるので残す。
 */
internal fun Char.isHtmlWhitespace(): Boolean =
    this == ' ' || this == '\t' || this == '\n' || this == '\r' || this == '\u000C'
