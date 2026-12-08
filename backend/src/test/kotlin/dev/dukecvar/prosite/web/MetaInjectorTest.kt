package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.ContentService
import dev.dukecvar.prosite.db.ProfileRow
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val INDEX =
    "<html><head><meta charset=\"utf-8\"><!--app-head--></head><body><div id=\"root\"><!--app-body--></div></body></html>"

private fun injector(repo: FakeRepo = FakeRepo()) =
    MetaInjector(INDEX, ContentService(repo), "https://site.example")

class MetaInjectorTest {
    @Test
    fun `render sets title and og tags for resume brief`() {
        val html = injector().render("/resume/brief")
        assertContains(html, "<title>Brief Resume | Duke Cvar</title>")
        assertContains(html, "<meta property=\"og:title\" content=\"Brief Resume | Duke Cvar\">")
        assertContains(html, "<meta property=\"og:url\" content=\"https://site.example/resume/brief\">")
        assertContains(html, "<link rel=\"canonical\" href=\"https://site.example/resume/brief\">")
        assertContains(html, "<meta property=\"og:image\" content=\"https://site.example/img/profile.jpg\">")
        assertContains(html, "<meta property=\"og:type\" content=\"website\">")
        assertContains(html, "<meta name=\"description\"")
        assertFalse(html.contains("<!--app-head-->"))
        assertFalse(html.contains("<!--app-body-->"))
        assertContains(html, "<div id=\"root\"></div>")
    }

    @Test
    fun `render prerenders about body for about and root only`() {
        val repo = FakeRepo(profile = FakeRepo().profile!!.copy(bioMd = "**bold bio**", summaryMd = "summary text"))
        val inj = injector(repo)
        val about = inj.render("/about")
        assertContains(about, "<title>About | Duke Cvar</title>")
        assertContains(about, "<strong>bold bio</strong>")
        assertContains(about, "summary text")
        assertTrue(inj.render("/").contains("<strong>bold bio</strong>"))
        assertFalse(inj.render("/projects").contains("bold bio"))
        assertContains(inj.render("/nope"), "<title>Duke Cvar</title>")
    }

    @Test
    fun `render escapes quotes and script tags in name and bio`() {
        val evil = FakeRepo().profile!!.copy(
            name = "Duke \"<script>x</script>\"",
            titles = listOf("</script><img src=x onerror=alert(1)>"),
            bioMd = "hi <script>alert(1)</script> and </script>",
            summaryMd = "<b onclick=\"x\">s</b>",
        )
        val html = injector(FakeRepo(profile = evil)).render("/about")
        assertFalse(html.contains("<script"), html)
        assertFalse(html.contains("</script"), html)
        assertFalse(html.contains("<img"), html)
        assertFalse(html.contains("<b onclick"), html)
        assertContains(html, "content=\"About | Duke &quot;&lt;script&gt;x&lt;/script&gt;&quot;\"")
    }

    @Test
    fun `render output never contains email or phone`() {
        val p: ProfileRow = FakeRepo().profile!!
        val inj = injector()
        for (path in listOf("/", "/about", "/resume/brief", "/contact", "/nope")) {
            val html = inj.render(path)
            assertFalse(html.contains(p.email), path)
            assertFalse(html.contains(p.phone), path)
        }
    }

    @Test
    fun `render without profile gives generic shell and no prerender`() {
        val html = injector(FakeRepo(profile = null)).render("/about")
        assertContains(html, "<title>")
        assertContains(html, "<div id=\"root\"></div>")
    }
}
