package es.aria_on_the_planet.quasar.ui.component.text

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class ContentDirectionTest {
    @Test
    fun unspecifiedBecomesContent() {
        assertEquals(TextDirection.Content, TextStyle().withContentDirection().textDirection)
    }

    @Test
    fun keepsExplicitDirection() {
        assertEquals(TextDirection.Ltr, TextStyle(textDirection = TextDirection.Ltr).withContentDirection().textDirection)
        assertEquals(TextDirection.Rtl, TextStyle(textDirection = TextDirection.Rtl).withContentDirection().textDirection)
    }

    @Test
    fun isolatesInsertedText() {
        assertEquals("\u2068ليلى\u2069", "ليلى".bidiIsolated())
        assertEquals("\u2068\u2069", "".bidiIsolated())
    }
}
