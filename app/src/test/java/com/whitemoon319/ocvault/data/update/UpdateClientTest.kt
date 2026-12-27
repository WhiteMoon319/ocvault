package com.whitemoon319.ocvault.data.update

import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.nio.file.Files

class UpdateClientTest {
    private val apk = ByteArray(170003) { it.toByte() }
    private val release = Release(1, "stable", OFFICIAL_PACKAGE, "2.9.0", 798, "notes", apk.size.toLong(), apk.sha256(), RELEASE_CERT)
    private val bytes = Json.encodeToString(release).encodeToByteArray()
    private val installed = ApkIdentity(OFFICIAL_PACKAGE, "2.8.0", 783, RELEASE_CERT, false)
    private val next = installed.copy(name = "2.9.0", code = 798)
    private val github = GithubRelease("v2.9.0", false, false, "2026-12-01", listOf(
        GithubAsset("update.json", bytes.size.toLong(), "uploaded", "sha256:${bytes.sha256()}"),
        GithubAsset("chisu-2.9.0.apk", release.size, "uploaded", "sha256:${release.sha256}")))

    private class Source(val fetch: suspend (String) -> ByteArray) : PublicFiles {
        val requests = mutableListOf<String>()
        override suspend fun <T> read(url: String, receive: (InputStream, Long) -> T): T {
            requests += url
            val data = fetch(url)
            return receive(data.inputStream(), data.size.toLong())
        }
    }

    private fun expect(reason: UpdateError, action: () -> Unit) {
        val thrown = assertThrows(UpdateFailure::class.java) { action() }
        assertEquals(reason, thrown.reason)
    }

    @Test fun startupAndLaterEachConsumeAFullDayEvenOnFailure() {
        val start = DAY * 20000
        assertTrue(due(true, start, 0, 0))
        assertFalse(due(false, start, 0, 0))
        assertFalse(due(true, start + DAY - 1, start, 0))
        assertTrue(due(true, start + DAY, start, 0))
        assertFalse(due(true, start + DAY, start, start + 1))
        assertTrue(due(true, start + DAY + 1, start, start + 1))
        assertFalse(due(true, start - 1, start, 0))
    }

    @Test fun skipOnlyHidesThisVersionFromAutomaticOffers() {
        assertFalse(release.offer(783, false, 798))
        assertTrue(release.offer(783, true, 798))
        assertTrue(release.copy(versionCode = 799).offer(783, false, 798))
        assertFalse(release.offer(798, true, 0))
        assertFalse(release.offer(800, false, 0))
    }

    @Test fun oldStableUsesVerified783NotThe784BranchTip() {
        val file = GithubAsset("chisu-2.8.0.apk", 5227551, "uploaded", "sha256:b4eb37fddde2ee1eccaf00b08dbf2b141ca8355602134911ad569ba361d84076")
        val old = github.copy(tag_name = "v2.8.0", assets = listOf(file), body = "stable")
        val result = old.read(byteArrayOf())
        assertEquals(783, result.versionCode)
        assertFalse(result.offer(783, true, 0))
        expect(UpdateError.Manifest) { old.copy(assets = listOf(file.copy(digest = null))).read(byteArrayOf()) }
    }

    @Test fun incompleteOrUnsafeFeedIsRejected() {
        listOf(release.copy(schema = 2), release.copy(channel = "beta"), release.copy(packageName = "other"),
            release.copy(versionName = "2.9.0-dev"), release.copy(versionName = "2.09.0"), release.copy(versionCode = 0),
            release.copy(size = 0), release.copy(size = 134217729), release.copy(certificate = "unknown"),
            release.copy(notes = "  "), release.copy(notes = "文".repeat(12000)), release.copy(sha256 = "X".repeat(64)))
            .forEach { expect(UpdateError.Manifest) { it.checked() } }
    }

    @Test fun githubRequiresPublishedStableTagAndMatchingUploadedAssets() {
        assertEquals(release, github.read(bytes))
        for (bad in listOf(github.copy(draft = true), github.copy(prerelease = true), github.copy(published_at = ""),
            github.copy(tag_name = "v2.9.0-rc1"), github.copy(tag_name = "v2.9.1"), github.copy(assets = github.assets.dropLast(1)),
            github.copy(assets = github.assets + github.assets), github.copy(assets = github.assets.map { it.copy(state = "open") }),
            github.copy(assets = github.assets.map { it.copy(size = 1) }))) {
            expect(UpdateError.Manifest) { bad.read(bytes) }
        }
        expect(UpdateError.Manifest) { github.read(bytes + 1) }
    }

    @Test fun mirrorAndGithubHaveIndependentBoundedMetadataReads() = runBlocking<Unit> {
        val primary = Source { bytes }
        assertEquals(release, UpdateClient(primary).latest())
        assertEquals(1, primary.requests.size)
        val fallback = Source { url -> when (url) {
            GITHUB_FEED -> Json.encodeToString(github).encodeToByteArray()
            github.manifest -> bytes
            else -> ByteArray(65537)
        } }
        assertEquals(release, UpdateClient(fallback).latest())
        assertEquals(listOf(primary.requests.single(), GITHUB_FEED, github.manifest), fallback.requests)
    }

    @Test fun archiveAndRunningSignatureMustBothMatchThePinnedCertificate() {
        release.checkIdentity(installed, next)
        for (bad in listOf(next.copy(signer = null), next.copy(signer = "wrong"))) {
            expect(UpdateError.Signature) { release.checkIdentity(installed, bad) }
            expect(UpdateError.Signature) { release.checkIdentity(installed.copy(signer = bad.signer), next) }
        }
    }

    @Test fun wrongPackageVersionNameCodeOrBuildTypeNeverInstalls() {
        expect(UpdateError.Package) { release.checkIdentity(installed, next.copy(pkg = "other")) }
        expect(UpdateError.Package) { release.checkIdentity(installed.copy(pkg = "$OFFICIAL_PACKAGE.dbg"), next) }
        expect(UpdateError.Version) { release.checkIdentity(next, next) }
        for (bad in listOf(next.copy(debug = true), next.copy(code = 797), next.copy(code = 799), next.copy(name = "dev")))
            expect(UpdateError.Version) { release.checkIdentity(installed, bad) }
    }

    @Test fun unknownLengthStillRejectsTruncationTrailingBytesAndWrongHash() {
        for (bad in listOf(apk + 1, apk.copyOf(512))) expect(UpdateError.Size) { release.copyVerified(bad.inputStream(), null) {} }
        expect(UpdateError.Hash) { release.copyVerified(ByteArray(apk.size).inputStream(), null) {} }
    }

    private fun temp(block: suspend (File) -> Unit) = runBlocking<Unit> {
        val dir = Files.createTempDirectory("oc-updates").toFile()
        try { block(dir) } finally { dir.deleteRecursively() }
    }

    @Test fun primaryOutageFallsBackToExactVersionWithProgress() = temp { dir ->
        val source = Source { url -> if (url == release.githubApk) apk else throw IOException() }
        val progress = mutableListOf<Long>()
        val result = UpdateClient(source).download(release, dir, { assertArrayEquals(apk, it.readBytes()) }) { n, backup ->
            if (backup) progress += n
        }
        assertEquals(listOf("https://creat.whitemoon319.top/oc/updates/${release.sha256}.apk", release.githubApk), source.requests)
        assertTrue(progress.size >= 4 && progress.sorted() == progress)
        assertEquals(release.size, progress.last())
        assertArrayEquals(apk, result.readBytes())
        assertEquals("ready", result.parentFile?.name)
    }

    @Test fun mismatchNeverPromotesAPartialFileOrRequeriesLatest() = temp { dir ->
        for (bad in listOf(apk.copyOf(8), ByteArray(apk.size), apk)) {
            val source = Source { bad }
            val error = runCatching {
                UpdateClient(source).download(release, dir, { throw UpdateFailure(UpdateError.Signature) }) { _, _ -> }
            }.exceptionOrNull() as UpdateFailure
            assertEquals(when { bad === apk -> UpdateError.Signature; bad.size == apk.size -> UpdateError.Hash; else -> UpdateError.Size }, error.reason)
            assertEquals(1, source.requests.size)
            assertFalse(dir.walk().any { it.isFile })
        }
    }

    @Test fun cancelledTransferLeavesNothingAndRetryStartsFresh() = temp { dir ->
        val client = UpdateClient(Source { apk })
        val task = CoroutineScope(currentCoroutineContext()).launch {
            client.download(release, dir, { fail() }) { bytes, _ -> if (bytes > 0) cancel() }
        }
        task.join()
        assertTrue(task.isCancelled)
        assertFalse(dir.walk().any { it.isFile })
        val result = client.download(release, dir, {}) { _, _ -> }
        assertArrayEquals(apk, result.readBytes())
    }
}
