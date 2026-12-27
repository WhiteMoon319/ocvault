package com.whitemoon319.ocvault.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.File

@Suppress("DEPRECATION")
private fun PackageInfo.identity(): ApkIdentity {
    val signers = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures
    val code = if (Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong()
    return ApkIdentity(packageName, versionName, code, signers?.singleOrNull()?.toByteArray()?.sha256(),
        ((applicationInfo?.flags ?: 0) and (ApplicationInfo.FLAG_DEBUGGABLE or ApplicationInfo.FLAG_TEST_ONLY)) != 0)
}

@Suppress("DEPRECATION")
internal class AndroidInstaller(private val app: Context) {
    val directory = File(app.cacheDir, "updates")
    private val packages get() = app.packageManager
    private val flags get() = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    fun inspect(release: Release, file: File) {
        val info = packages.getPackageArchiveInfo(file.absolutePath, flags) ?: throw UpdateFailure(UpdateError.Signature)
        release.checkIdentity(packages.getPackageInfo(app.packageName, flags).identity(), info.identity())
    }

    fun allowed() = packages.canRequestPackageInstalls()
    fun permission() = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${app.packageName}".toUri())

    // Only the private verified subdirectory is shared. Recheck after a permission round-trip or cache eviction.
    fun intent(release: Release): Intent {
        val file = File(directory, "ready/${release.sha256}.apk")
        verify(file.isFile, UpdateError.Storage)
        file.inputStream().use { release.copyVerified(it, null) {} }
        inspect(release, file)
        verify(allowed(), UpdateError.Permission)
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.updates", file)
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
