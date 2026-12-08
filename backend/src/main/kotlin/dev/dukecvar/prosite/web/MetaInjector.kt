package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.ContentService
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer

private const val HEAD_MARKER = "<!--app-head-->"
private const val BODY_MARKER = "<!--app-body-->"

/** Escapes text for use in HTML text nodes and double-quoted attributes. */
internal fun escapeHtml(s: String): String = buildString(s.length) {
    for (c in s) when (c) {
        '&' -> append("&amp;")
        '<' -> append("&lt;")
        '>' -> append("&gt;")
        '"' -> append("&quot;")
        '\'' -> append("&#39;")
        else -> append(c)
    }
}

/**
 * Fills the `<!--app-head-->` and `<!--app-body-->` markers of the built index.html with per-route
 * meta tags and (for `/` and `/about`) a prerendered About body for crawlers.
 */
class MetaInjector(
    private val indexHtml: String,
    private val content: ContentService,
    siteUrl: String,
) {
    private val siteUrl = siteUrl.trimEnd('/')
    private val parser = Parser.builder().build()
    private val renderer = HtmlRenderer.builder().escapeHtml(true).sanitizeUrls(true).build()

    private val pageTitles = mapOf(
        "/about" to "About",
        "/resume/brief" to "Brief Resume",
        "/resume/full" to "Full Resume",
        "/projects" to "Projects",
        "/contact" to "Contact",
    )

    fun render(path: String): String {
        val route = normalize(path)
        val info = content.userInfo()
        val name = info?.name ?: "Portfolio"
        val page = pageTitles[route]
        val title = if (page != null) "$page | $name" else name
        val description = if (info != null) {
            (listOf(info.name) + info.titles).filter { it.isNotBlank() }.joinToString(" - ") +
                (if (info.location.isNotBlank()) ", ${info.location}" else "")
        } else {
            "Personal site and resume."
        }
        // Only known routes are reflected into canonical/og:url; unknown paths fall back to the site root.
        val known = route == "/" || page != null || route.startsWith("/projects/")
        val url = if (known && route != "/") siteUrl + route else "$siteUrl/"
        val t = escapeHtml(title)
        val d = escapeHtml(description)
        val u = escapeHtml(url)
        val img = escapeHtml("$siteUrl/img/profile.jpg")
        val head = buildString {
            append("<title>$t</title>\n")
            append("<meta name=\"description\" content=\"$d\">\n")
            append("<meta property=\"og:title\" content=\"$t\">\n")
            append("<meta property=\"og:description\" content=\"$d\">\n")
            append("<meta property=\"og:type\" content=\"website\">\n")
            append("<meta property=\"og:url\" content=\"$u\">\n")
            append("<meta property=\"og:image\" content=\"$img\">\n")
            append("<link rel=\"canonical\" href=\"$u\">")
        }
        val body = if (info != null && (route == "/" || route == "/about")) {
            listOf(info.summaryMd, info.bioMd).filter { it.isNotBlank() }
                .joinToString("\n") { renderer.render(parser.parse(it)) }
        } else {
            ""
        }
        return indexHtml.replace(HEAD_MARKER, head).replace(BODY_MARKER, body)
    }

    private fun normalize(path: String): String {
        val p = path.substringBefore('?').substringBefore('#').trimEnd('/')
        return if (p.isEmpty()) "/" else p
    }
}
