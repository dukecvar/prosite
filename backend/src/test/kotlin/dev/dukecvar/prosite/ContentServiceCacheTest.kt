package dev.dukecvar.prosite

import dev.dukecvar.prosite.db.ContentRepository
import dev.dukecvar.prosite.db.ResumeType
import dev.dukecvar.prosite.web.FakeRepo
import kotlin.test.Test
import kotlin.test.assertEquals

class ContentServiceCacheTest {
    @Test
    fun `a load that races an invalidate does not cache stale rows`() {
        val inner = FakeRepo()
        lateinit var service: ContentService
        var armed = true
        val racing = object : ContentRepository by inner {
            override fun profile() = inner.profile.also {
                if (armed) {
                    armed = false
                    // The writer saves and invalidates while this reader still holds the old row.
                    inner.profile = inner.profile!!.copy(location = "New place")
                    service.invalidate()
                }
            }
        }
        service = ContentService(racing)
        assertEquals("Somewhere", service.userInfo()!!.location)
        assertEquals("New place", service.userInfo()!!.location)
    }

    @Test
    fun `a resume load that races an invalidate does not cache stale rows`() {
        val inner = FakeRepo()
        lateinit var service: ContentService
        var armed = true
        val racing = object : ContentRepository by inner {
            override fun currentResume(type: ResumeType) = inner.currentResume(type).also {
                if (armed) {
                    armed = false
                    inner.resumes = mapOf(ResumeType.brief to it!!.copy(contentMd = "# Newer"))
                    service.invalidate()
                }
            }
        }
        service = ContentService(racing)
        assertEquals("# Brief", service.resume(ResumeType.brief)!!.contentMd)
        assertEquals("# Newer", service.resume(ResumeType.brief)!!.contentMd)
    }
}
