/*
 *  This file is part of Track & Graph
 *
 *  Track & Graph is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Track & Graph is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with Track & Graph.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.samco.trackandgraph.releasenotes

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.samco.trackandgraph.downloader.DownloadResult
import com.samco.trackandgraph.downloader.FileDownloader
import com.samco.trackandgraph.localisation.AppLocaleProvider
import com.samco.trackandgraph.remoteconfig.FakeRemoteConfigProvider
import com.samco.trackandgraph.remoteconfig.testRemoteConfig
import com.samco.trackandgraph.storage.FakeFileCache
import com.samco.trackandgraph.storage.FakePrefsPersistenceProvider
import com.samco.trackandgraph.versionprovider.FakeVersionProvider
import io.github.z4kn4fein.semver.toVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.net.URI
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class ReleaseNotesRepositoryTest {
    private val persistence = FakePrefsPersistenceProvider()
    private val versions = FakeVersionProvider("10.5.0".toVersion())
    private val cache = FakeFileCache()
    private val downloader = AnnouncementDownloader()
    private val config = FakeRemoteConfigProvider()
    private var preferredLocales = listOf(Locale.ENGLISH)
    private val locales = object : AppLocaleProvider {
        override fun getPreferredLocales() = preferredLocales
    }
    private val dispatcher = UnconfinedTestDispatcher()
    private val json = Json { ignoreUnknownKeys = false }
    private val metadata = persistence.getDataStoreForPath("release-notes/metadata")
    private var repository = newRepository()

    private fun newRepository() = ReleaseNotesRepositoryImpl(
        dispatcher, persistence, versions, downloader, json, cache, config, locales,
    )

    @Before fun setUp() {
        metadata.setPreference("last_seen", "10.4.0")
        downloader.index = index()
    }

    private fun entry(minimum: String, release: String? = null, path: String = "news/en.md") = """
        {"minAppVersion":"$minimum",
         ${release?.let { "\"appReleaseVersion\":\"$it\"," } ?: ""}
         "locales":{"en":"$path","de":"${path.removeSuffix("en.md")}de.md"}}
    """.trimIndent()

    private fun index(extra: String = "") = """
        {"changelogs":{"10.4.0":{"en":"10.4.0/en.md"}},"announcements":{
          "1":${entry("10.4.0", "10.4.0", "10.4.0/en.md")},
          "2":${entry("10.5.0", "10.5.0", "10.5.0/en.md")},
          "3":${entry("10.5.0", path = "graphs/en.md")},
          "4":${entry("10.6.0", "10.6.0", "10.6.0/en.md")},
          "5":${entry("10.4.0", path = "functions/en.md")}$extra}}
    """.trimIndent()

    private suspend fun seen() = metadata.data.first()[stringSetPreferencesKey("seen_revisions")].orEmpty()
    private suspend fun initialized() = metadata.data.first()[booleanPreferencesKey("announcements_initialized")] == true

    @Test fun `migration preserves unseen releases and includes independent content`() = runTest {
        val notes = repository.getNewReleaseNotes()
        assertEquals(listOf(5L, 3L, 2L), notes.map { it.revision })
        assertNull(notes[0].version)
        assertEquals("10.5.0".toVersion(), notes.last().version)
        assertEquals(setOf("1"), seen())
        assertTrue(initialized())
    }

    @Test fun `configured root relocates both index and relative content URLs`() = runTest {
        config.remoteConfig = testRemoteConfig.copy(
            changelogsRoot = "https://example.com/announcements",
        )
        assertEquals(listOf(5L, 3L, 2L), repository.getNewReleaseNotes().map { it.revision })
        assertEquals(listOf(
            "https://example.com/announcements/index.json",
            "https://example.com/announcements/functions/en.md",
            "https://example.com/announcements/graphs/en.md",
            "https://example.com/announcements/10.5.0/en.md",
        ), downloader.requests.map { it.first.toString() })
    }

    @Test fun `same installed and acknowledged version still checks for general announcements`() = runTest {
        metadata.setPreference("last_seen", "10.5.0")
        assertEquals(listOf(5L, 3L), repository.getNewReleaseNotes().map { it.revision })
        assertEquals(1, downloader.requests.count { it.first.path == "/index.json" })
    }

    @Test fun `new installation baselines eligible entries but not future releases`() = runTest {
        val freshPersistence = FakePrefsPersistenceProvider()
        repository = ReleaseNotesRepositoryImpl(dispatcher, freshPersistence, versions,
            downloader, json, cache, config, locales)
        assertTrue(repository.getNewReleaseNotes().isEmpty())
        val stored = freshPersistence.getDataStoreForPath("release-notes/metadata").data.first()
        assertEquals(setOf("1", "2", "3", "5"), stored[stringSetPreferencesKey("seen_revisions")])
        assertEquals(listOf("/index.json"), downloader.requests.map { it.first.path })
    }

    @Test fun `initial network failure does not initialize migration`() = runTest {
        downloader.index = null
        assertTrue(repository.getNewReleaseNotes().isEmpty())
        assertFalse(initialized())
        downloader.index = index()
        repository = newRepository()
        assertEquals(listOf(5L, 3L, 2L), repository.getNewReleaseNotes().map { it.revision })
    }

    @Test fun `fresh installation offline retries its baseline on next startup`() = runTest {
        val fresh = FakePrefsPersistenceProvider()
        fun repo() = ReleaseNotesRepositoryImpl(dispatcher, fresh, versions, downloader,
            json, cache, config, locales)
        downloader.index = null
        assertTrue(repo().getNewReleaseNotes().isEmpty())
        assertNull(fresh.getDataStoreForPath("release-notes/metadata").data.first()[booleanPreferencesKey("announcements_initialized")])
        downloader.index = index()
        assertTrue(repo().getNewReleaseNotes().isEmpty())
        downloader.index = index(",\"6\":${entry("10.5.0", path = "later/en.md")}")
        assertEquals(listOf(6L), repo().getNewReleaseNotes().map { it.revision })
    }

    @Test fun `acknowledgement stores only displayed revisions and keeps skipped future revision unseen`() = runTest {
        val notes = repository.getNewReleaseNotes()
        repository.registerSeenReleaseNotes(notes.map { it.revision }.toSet() + 4L + 999L)
        assertEquals(setOf("1", "2", "3", "5"), seen())
        assertTrue(repository.getNewReleaseNotes().isEmpty())
        versions.setCurrentVersion("10.6.0".toVersion())
        repository = newRepository()
        assertEquals(listOf(4L), repository.getNewReleaseNotes().map { it.revision })
    }

    @Test fun `acknowledgement can cover only part of the snapshot`() = runTest {
        repository.getNewReleaseNotes()
        repository.registerSeenReleaseNotes(setOf(3))
        assertEquals(listOf(5L, 2L), repository.getNewReleaseNotes().map { it.revision })
        repository = newRepository()
        assertEquals(listOf(5L, 2L), repository.getNewReleaseNotes().map { it.revision })
    }

    @Test fun `loads exactly once per process including concurrent callers`() = runTest {
        val first = async { repository.getNewReleaseNotes() }
        val second = async { repository.getNewReleaseNotes() }
        assertEquals(first.await(), second.await())
        downloader.index = index(",\"6\":${entry("10.5.0")}")
        assertEquals(first.await(), repository.getNewReleaseNotes())
        assertEquals(1, downloader.requests.count { it.first.path == "/index.json" })
    }

    @Test fun `failed process check is not polled again`() = runTest {
        downloader.index = null
        repository.getNewReleaseNotes()
        downloader.index = index()
        assertTrue(repository.getNewReleaseNotes().isEmpty())
        assertEquals(1, downloader.requests.size)
    }

    @Test fun `new revision appears next startup without app update`() = runTest {
        val initial = repository.getNewReleaseNotes()
        repository.registerSeenReleaseNotes(initial.map { it.revision }.toSet())
        downloader.index = index(",\"6\":${entry("10.5.0", path = "new/en.md")}")
        repository = newRepository()
        assertEquals(listOf(6L), repository.getNewReleaseNotes().map { it.revision })
    }

    @Test fun `editing existing announcement does not prompt again`() = runTest {
        repository.registerSeenReleaseNotes(repository.getNewReleaseNotes().map { it.revision }.toSet())
        downloader.body = "Corrected Markdown"
        repository = newRepository()
        assertTrue(repository.getNewReleaseNotes().isEmpty())
    }

    @Test fun `failed individual content retries next startup and is never acknowledged`() = runTest {
        downloader.failedPaths += "/graphs/en.md"
        val notes = repository.getNewReleaseNotes()
        assertEquals(listOf(5L, 2L), notes.map { it.revision })
        repository.registerSeenReleaseNotes(notes.map { it.revision }.toSet())
        assertFalse("3" in seen())
        downloader.failedPaths.clear()
        repository = newRepository()
        assertEquals(listOf(3L), repository.getNewReleaseNotes().map { it.revision })
    }

    @Test fun `only selected locale is downloaded and English is fallback`() = runTest {
        preferredLocales = listOf(Locale.GERMAN)
        assertTrue(repository.getNewReleaseNotes().all { it.text.endsWith("de.md") })
        assertFalse(downloader.requests.any { it.first.path.endsWith("en.md") })
        preferredLocales = listOf(Locale.FRENCH)
        repository = newRepository()
        assertTrue(repository.getNewReleaseNotes().all { it.text.endsWith("en.md") })
    }

    @Test fun `ETag 304 reuses validated index and selected Markdown cache`() = runTest {
        val first = repository.getNewReleaseNotes()
        downloader.useCache = true
        downloader.requests.clear()
        repository = newRepository()
        assertEquals(first, repository.getNewReleaseNotes())
        assertTrue(downloader.requests.all { it.second == "etag" })
    }

    @Test fun `offline startup can show previously downloaded unseen content`() = runTest {
        val first = repository.getNewReleaseNotes()
        downloader.offline = true
        repository = newRepository()
        assertEquals(first, repository.getNewReleaseNotes())
    }

    @Test fun `changed content path does not reuse another URLs ETag`() = runTest {
        repository.getNewReleaseNotes()
        downloader.index = index().replace("graphs/en.md", "graphs/new-en.md")
        repository = newRepository()
        repository.getNewReleaseNotes()
        assertEquals(null, downloader.requests.last { it.first.path == "/graphs/new-en.md" }.second)
    }

    @Test fun `invalid feeds never initialize seen state or replace valid cache`() = runTest {
        val invalid = listOf(
            "bad json", "{\"changelogs\":{}}",
            index().replace("\"3\":", "\"0\":"),
            index().replace("\"3\":", "\"9223372036854775808\":"),
            index().replace("graphs/en.md", "../en.md"),
            index().replace("graphs/en.md", "https://other.com/en.md"),
            index().replace("\"minAppVersion\":\"10.5.0\"", "\"minAppVersion\":\"invalid\""),
        )
        for (bad in invalid) {
            downloader.index = bad
            repository = newRepository()
            assertTrue(repository.getNewReleaseNotes().isEmpty())
            assertFalse(initialized())
            assertNull(cache.getFile("release-notes/index/https://changelogs.com/index.json"))
        }
    }

    @Test fun `corrupt update preserves existing cache`() = runTest {
        repository.getNewReleaseNotes()
        val key = "release-notes/index/https://changelogs.com/index.json"
        val previous = cache.getFile(key)!!.data.toList()
        downloader.index = "bad json"
        repository = newRepository()
        assertTrue(repository.getNewReleaseNotes().isEmpty())
        assertEquals(previous, cache.getFile(key)!!.data.toList())
    }

    @Test fun `missing app version and remote configuration leave migration untouched`() = runTest {
        versions.setCurrentVersion(null)
        assertTrue(repository.getNewReleaseNotes().isEmpty())
        assertFalse(initialized())
        versions.setCurrentVersion("10.5.0".toVersion())
        config.remoteConfig = null
        repository = newRepository()
        assertTrue(repository.getNewReleaseNotes().isEmpty())
        assertFalse(initialized())
    }

    @Test fun `cancellation propagates and does not initialize state`() = runTest {
        downloader.cancel = true
        try {
            repository.getNewReleaseNotes()
            fail("Expected cancellation")
        } catch (_: CancellationException) {
            assertFalse(initialized())
        }
    }

    @Serializable private data class LegacyIndex(val changelogs: Map<String, Map<String, String>>)

    @Test fun `released production parser still reads extended index`() {
        val legacy = Json { ignoreUnknownKeys = true }.decodeFromString<LegacyIndex>(index())
        assertEquals(mapOf("en" to "10.4.0/en.md"), legacy.changelogs["10.4.0"])
    }
}

private class AnnouncementDownloader : FileDownloader {
    var index: String? = null
    var body: String? = null
    var useCache = false
    var offline = false
    var cancel = false
    val failedPaths = mutableSetOf<String>()
    val requests = mutableListOf<Pair<URI, String?>>()

    override suspend fun downloadFileWithETag(url: URI, ifNoneMatch: String?): DownloadResult? {
        requests += url to ifNoneMatch
        if (cancel) throw CancellationException("Cancelled")
        if (offline || url.path in failedPaths) return null
        if (useCache) return DownloadResult.UseCache
        val content = if (url.path.endsWith("/index.json")) index else body ?: url.path
        return content?.let { DownloadResult.Downloaded(it.toByteArray(), "etag") }
    }
    override suspend fun downloadFileToString(url: URI): String? = error("Unexpected download")
    override suspend fun downloadFileToBytes(url: URI): ByteArray? = error("Unexpected download")
}
