package dev.dukecvar.prosite

import kotlin.test.Test
import kotlin.test.assertEquals

class PlaceholdersTest {
    @Test
    fun `fills email and phone with optional spaces`() {
        assertEquals("Mail a@b.co or 555", Placeholders.fill("Mail {{email}} or {{ phone }}", "a@b.co", "555"))
    }

    @Test
    fun `null values become the hidden text`() {
        assertEquals("Mail Verify to view or Verify to view", Placeholders.fill("Mail {{email}} or {{ phone }}", null, null))
    }

    @Test
    fun `text without placeholders is unchanged`() {
        assertEquals("plain text", Placeholders.fill("plain text", "a@b.co", "555"))
    }

    @Test
    fun `names are case sensitive and exact`() {
        val s = "{{EMAIL}} {{emailx}}"
        assertEquals(s, Placeholders.fill(s, "a@b.co", "555"))
    }

    @Test
    fun `values containing dollar or backslash are inserted literally`() {
        assertEquals("x \$1\\2", Placeholders.fill("x {{email}}", "\$1\\2", null))
    }
}
