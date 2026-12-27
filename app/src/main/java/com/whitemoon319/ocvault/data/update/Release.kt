package com.whitemoon319.ocvault.data.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.security.MessageDigest

internal const val OFFICIAL_PACKAGE = "com.whitemoon319.ocvault"
internal const val RELEASE_CERT = "0fe306f66bc438b541986a90259634dccc271dae8eb31506514983f6446c6d75"
internal const val HOME = "https://github.com/WhiteMoon319/ocvault"
internal const val GITHUB_FEED = "https://api.github.com/repos/WhiteMoon319/ocvault/releases/latest"
internal const val DAY = 86_400_000L
internal val stableName = Regex("(0|[1-9][0-9]{0,8})(\\.(0|[1-9][0-9]{0,8})){2}")
private val digest = Regex("[0-9a-f]{64}")
internal fun ByteArray.sha256() = MessageDigest.getInstance("SHA-256").digest(this).hex()
internal fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

internal enum class UpdateError { Network, Manifest, Size, Hash, Package, Version, Signature, Storage, Permission, Installer }
internal class UpdateFailure(val reason: UpdateError) : IOException()
internal fun verify(ok: Boolean, error: UpdateError) { if (!ok) throw UpdateFailure(error) }

@Serializable
internal data class Release(
    val schema: Int, val channel: String, val packageName: String, val versionName: String,
    val versionCode: Int, val notes: String, val size: Long, val sha256: String, val certificate: String,
) {
    val githubApk get() = "$HOME/releases/download/v$versionName/chisu-$versionName.apk"
    fun checked(): Release {
        verify(schema == 1 && channel == "stable" && stableName.matches(versionName) &&
            versionCode in 1..2_100_000_000 && packageName == OFFICIAL_PACKAGE && certificate == RELEASE_CERT &&
            size in 1..128L * 1024 * 1024 && digest.matches(sha256) && notes.isNotBlank() &&
            notes.encodeToByteArray().size <= 32000, UpdateError.Manifest)
        return this
    }
    fun offer(current: Int, manual: Boolean, skipped: Int) = versionCode > current && (manual || versionCode != skipped)
}

internal fun due(enabled: Boolean, now: Long, lastAttempt: Long, later: Long) =
    enabled && now > 0 && (lastAttempt <= 0 || now - lastAttempt >= DAY) && (later <= 0 || now - later >= DAY)

internal data class ApkIdentity(val pkg: String, val name: String?, val code: Long, val signer: String?, val debug: Boolean)
internal fun Release.checkIdentity(installed: ApkIdentity, apk: ApkIdentity) {
    checked()
    verify(installed.pkg == OFFICIAL_PACKAGE && apk.pkg == installed.pkg, UpdateError.Package)
    verify(!apk.debug && apk.name == versionName && apk.code == versionCode.toLong() && apk.code > installed.code, UpdateError.Version)
    verify(installed.signer == RELEASE_CERT && apk.signer == RELEASE_CERT, UpdateError.Signature)
}

@Serializable internal data class GithubAsset(val name: String, val size: Long, val state: String, val digest: String? = null)
@Serializable internal data class GithubRelease(
    val tag_name: String, val draft: Boolean, val prerelease: Boolean, val published_at: String,
    val assets: List<GithubAsset>, val body: String? = null,
) {
    private val name get() = tag_name.removePrefix("v")
    val manifest get() = "$HOME/releases/download/$tag_name/update.json"
    private fun asset(file: String) = assets.singleOrNull { it.name == file }?.takeIf { it.state == "uploaded" }
        ?: throw UpdateFailure(UpdateError.Manifest)
    fun validateTag() = verify(!draft && !prerelease && published_at.isNotBlank() && tag_name.startsWith("v") &&
        stableName.matches(name), UpdateError.Manifest)
    fun read(bytes: ByteArray): Release {
        validateTag()
        val apk = asset("chisu-$name.apk")
        // Last release before update.json. Only the verified 783 artifact is recognized.
        if (name == "2.8.0" && assets.none { it.name == "update.json" }) {
            val hash = "b4eb37fddde2ee1eccaf00b08dbf2b141ca8355602134911ad569ba361d84076"
            verify(apk.size == 5227551L && apk.digest == "sha256:$hash", UpdateError.Manifest)
            return Release(1, "stable", OFFICIAL_PACKAGE, name, 783, body.orEmpty(), apk.size, hash, RELEASE_CERT).checked()
        }
        val meta = asset("update.json")
        verify(meta.size == bytes.size.toLong() && meta.digest == "sha256:${bytes.sha256()}", UpdateError.Manifest)
        val m = parseManifest(bytes)
        verify(m.versionName == name && m.size == apk.size && apk.digest == "sha256:${m.sha256}", UpdateError.Manifest)
        return m
    }
}

internal fun parseManifest(bytes: ByteArray) = Json.decodeFromString<Release>(bytes.decodeToString(throwOnInvalidSequence = true)).checked()
