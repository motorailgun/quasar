package es.aria_on_the_planet.quasar.ui.shortcut

import es.aria_on_the_planet.quasar.data.account.AccountKey
import es.aria_on_the_planet.quasar.data.account.StoredEmoji
import es.aria_on_the_planet.quasar.data.account.StoredProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountShortcutsTest {
    private fun profile(displayName: String, vararg emojis: String) = StoredProfile(
        acct = "alice",
        displayName = displayName,
        avatarUrl = "",
        avatarStaticUrl = "",
        emojis = emojis.map { StoredEmoji(it, "", "") },
    )

    @Test
    fun nameDropsKnownShortcodes() {
        assertEquals("Alice", shortcutName(profile(":blob: Alice :cat:", "blob", "cat")))
        assertEquals("Alice and Bob", shortcutName(profile("Alice:blob:and  Bob", "blob")))
        // 絵文字に無いもの (12:30 等) は残す
        assertEquals("Alice :unknown:", shortcutName(profile("Alice :unknown:", "blob")))
    }

    @Test
    fun blankNameFallsBackToTheAcct() {
        assertEquals("@alice", shortcutName(profile("")))
        assertEquals("@alice", shortcutName(profile(" :blob: ", "blob")))
    }

    @Test
    fun shortcutIdRoundTrips() {
        val key = AccountKey("0f8e3a1c-uuid")
        assertEquals(key, accountKeyOfShortcutId(accountShortcutId(key)))
        assertNull(accountKeyOfShortcutId("something-else"))
        assertNull(accountKeyOfShortcutId("account-home:"))
    }
}
