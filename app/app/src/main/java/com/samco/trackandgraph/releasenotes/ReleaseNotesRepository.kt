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
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.samco.trackandgraph.data.di.IODispatcher
import com.samco.trackandgraph.downloader.DownloadResult
import com.samco.trackandgraph.downloader.FileDownloader
import com.samco.trackandgraph.localisation.AppLocaleProvider
import com.samco.trackandgraph.localisation.selectLocalizedValue
import com.samco.trackandgraph.remoteconfig.RemoteConfigProvider
import com.samco.trackandgraph.storage.FileCache
import com.samco.trackandgraph.storage.PrefsPersistenceProvider
import com.samco.trackandgraph.versionprovider.VersionProvider
import io.github.z4kn4fein.semver.Version
import io.github.z4kn4fein.semver.toVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.net.URI
import javax.inject.Inject

data class ReleaseNote(
    val revision: Long,
    val version: Version?,
    val text: String,
)

interface ReleaseNotesRepository {
    suspend fun getNewReleaseNotes(): List<ReleaseNote>
    suspend fun registerSeenReleaseNotes(revisions: Set<Long>)
}

class ReleaseNotesRepositoryImpl @Inject constructor(
    @IODispatcher private val io: CoroutineDispatcher,
    persistenceProvider: PrefsPersistenceProvider,
    private val versionProvider: VersionProvider,
    private val downloader: FileDownloader,
    private val json: Json,
    private val fileCache: FileCache,
    private val remoteConfigProvider: RemoteConfigProvider,
    private val appLocaleProvider: AppLocaleProvider,
) : ReleaseNotesRepository {
    private val metadataStore = persistenceProvider.getDataStore("$RELEASE_NOTES_DATA_ROOT/metadata")
    private val mutex = Mutex()

    // The singleton repository takes one snapshot per process, even if navigation recreates a VM.
    // Failures are retried on the next startup, without polling while the dialog is open.
    private var sessionNotes: List<ReleaseNote>? = null

    override suspend fun getNewReleaseNotes(): List<ReleaseNote> = withContext(io) {
        mutex.withLock {
            sessionNotes?.let { return@withLock it }
            val notes = safely { loadNewReleaseNotes() } ?: emptyList()
            sessionNotes = notes
            notes
        }
    }

    private suspend fun loadNewReleaseNotes(): List<ReleaseNote> {
        val current = versionProvider.getCurrentVersion() ?: return emptyList()
        val config = remoteConfigProvider.getRemoteConfiguration() ?: return emptyList()
        val root = config.changelogsRoot.trimEnd('/') + "/"
        val feed = downloadIndex(root) ?: return emptyList()
        val eligible = feed.filter { it.minAppVersion <= current }
        val metadata = metadataStore.data.first()

        if (metadata[INITIALIZED_KEY] != true) {
            val legacyVersion = metadata[LAST_SEEN_KEY]?.toVersion()
            // Only app-release entries can inherit the legacy version acknowledgement.
            // Fresh installs baseline currently eligible content, leaving future releases unseen.
            val baseline = if (legacyVersion == null) eligible else feed.filter {
                it.appReleaseVersion != null && it.appReleaseVersion <= legacyVersion
            }
            metadataStore.edit {
                it[SEEN_REVISIONS_KEY] = (it[SEEN_REVISIONS_KEY] ?: emptySet()) +
                    baseline.map { entry -> entry.revision.toString() }
                it[INITIALIZED_KEY] = true
            }
        }

        val seen = metadataStore.data.first()[SEEN_REVISIONS_KEY] ?: emptySet()
        return eligible.filter { it.revision.toString() !in seen }
            .sortedByDescending { it.revision }
            .mapNotNull { entry ->
                // One failed Markdown download must not acknowledge it or hide other news.
                safely {
                    val selected = entry.locales.selectLocalizedValue(appLocaleProvider.getPreferredLocales())
                        ?: return@safely null
                    val url = URI(root).resolve(selected.value)
                    val bytes = downloadBytes(url, "$RELEASE_NOTES_DATA_ROOT/content/$url")
                        ?: return@safely null
                    ReleaseNote(entry.revision, entry.appReleaseVersion, bytes.toString(Charsets.UTF_8))
                }
            }
    }

    override suspend fun registerSeenReleaseNotes(revisions: Set<Long>) = withContext(io) {
        mutex.withLock {
            // Acknowledge only the successfully loaded entries supplied by the displayed dialog.
            val shown = sessionNotes.orEmpty().filter { it.revision in revisions }
                .map { it.revision.toString() }.toSet()
            if (shown.isNotEmpty()) safely {
                metadataStore.edit {
                    it[SEEN_REVISIONS_KEY] = (it[SEEN_REVISIONS_KEY] ?: emptySet()) + shown
                }
                sessionNotes = sessionNotes.orEmpty().filter { it.revision.toString() !in shown }
            }
        }
        Unit
    }

    private suspend fun downloadIndex(root: String): List<Announcement>? {
        val url = URI(root).resolve("index.json")
        val key = "$RELEASE_NOTES_DATA_ROOT/index/$url"
        val cached = fileCache.getFile(key)
        return when (val result = downloader.downloadFileWithETag(url, cached?.etag)) {
            is DownloadResult.Downloaded -> {
                // Validate before replacing a usable cache or initializing seen-state.
                val feed = parseIndex(result.data)
                fileCache.storeFile(key, result.data, result.etag)
                feed
            }
            DownloadResult.UseCache, null -> cached?.let { parseIndex(it.data) }
        }
    }

    private fun parseIndex(bytes: ByteArray): List<Announcement> {
        val index = json.decodeFromString<ReleaseNotesIndex>(bytes.toString(Charsets.UTF_8))
        return index.announcements.map { (revision, entry) ->
            require(revision.matches(Regex("[1-9][0-9]*"))) { "Invalid announcement revision" }
            val id = revision.toLong() // Also rejects values outside the persisted Long range.
            val minimum = entry.minAppVersion.toVersion()
            val release = entry.appReleaseVersion?.toVersion()
            require(release == null || release == minimum) { "Release must match minimum app version" }
            require("en" in entry.locales) { "English announcement content is required" }
            entry.locales.values.forEach { path ->
                val uri = URI(path)
                require(!uri.isAbsolute && uri.rawAuthority == null && uri.query == null &&
                    uri.fragment == null && !uri.path.startsWith('/') &&
                    uri.path.endsWith(".md") && '\\' !in path &&
                    uri.path.split('/').none { it == ".." || it == "." }) {
                    "Announcement must reference a relative Markdown path"
                }
            }
            Announcement(id, minimum, release, entry.locales)
        }
    }

    private suspend fun downloadBytes(url: URI, key: String): ByteArray? {
        val cached = fileCache.getFile(key)
        return when (val result = downloader.downloadFileWithETag(url, cached?.etag)) {
            is DownloadResult.Downloaded -> {
                fileCache.storeFile(key, result.data, result.etag)
                result.data
            }
            DownloadResult.UseCache, null -> cached?.data
        }
    }

    private suspend fun <T> safely(block: suspend () -> T): T? = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Timber.e(error)
        null
    }

    @Serializable
    private data class ReleaseNotesIndex(
        // Recognized for strict debug parsing; the unified feed is the only runtime source.
        val changelogs: Map<String, Map<String, String>>,
        val announcements: Map<String, AnnouncementData>,
    )

    @Serializable
    private data class AnnouncementData(
        val minAppVersion: String,
        val appReleaseVersion: String? = null,
        val locales: Map<String, String>,
    )

    private data class Announcement(
        val revision: Long,
        val minAppVersion: Version,
        val appReleaseVersion: Version?,
        val locales: Map<String, String>,
    )

    companion object {
        private const val RELEASE_NOTES_DATA_ROOT = "release-notes"
        private val LAST_SEEN_KEY = stringPreferencesKey("last_seen")
        private val INITIALIZED_KEY = booleanPreferencesKey("announcements_initialized")
        private val SEEN_REVISIONS_KEY = stringSetPreferencesKey("seen_revisions")
    }
}
