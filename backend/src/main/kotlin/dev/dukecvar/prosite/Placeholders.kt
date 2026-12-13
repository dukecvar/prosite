package dev.dukecvar.prosite

/** Substitutes `{{email}}` and `{{phone}}` in content text, per viewer. */
object Placeholders {
    const val HIDDEN = "Verify to view"

    private val pattern = Regex("""\{\{\s*(email|phone)\s*\}\}""")

    fun fill(text: String, email: String?, phone: String?): String =
        pattern.replace(text) { m ->
            (if (m.groupValues[1] == "email") email else phone) ?: HIDDEN
        }
}
