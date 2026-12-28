package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.webdav.DavException
import com.whitemoon319.ocvault.data.webdav.DavFiles
import com.whitemoon319.ocvault.data.webdav.WebDavClient
import okhttp3.HttpUrl.Companion.toHttpUrl

/** The only network destination is a distinct, single atomic WebDAV object chosen by the author. */
internal class TrialSync(private val dav: DavFiles) {
    companion object {
        const val path = "chisu-treaty-alpha1.json"
        fun connect(address: String, user: String, password: String): TrialSync {
            val url = address.trim().toHttpUrl()
            require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
                url.query == null && url.fragment == null)
            return TrialSync(WebDavClient(url.toString(), user, password, TrialArchive.limit))
        }
    }

    private suspend fun fetch(): Pair<TrialBook, String>? {
        val (bytes, etag) = dav.getVersioned(path) ?: return null
        if (etag == null || !etag.matches(Regex("\"[^\"\\r\\n]+\""))) throw DavException(409, "Strong ETag required")
        return TrialArchive.decode(bytes) to etag
    }

    suspend fun preview(local: TrialBook): Plan {
        val remote = fetch()
        val next = local.merge(remote?.first ?: local)
        TrialArchive.encode(next)
        return Plan(local, next, remote)
    }

    inner class Plan(val local: TrialBook, val next: TrialBook, private val remote: Pair<TrialBook, String>?) {
        val uploads get() = remote?.first != next
        suspend fun confirm(): TrialBook {
            if (uploads) {
                val bytes = TrialArchive.encode(next)
                dav.put(path, bytes, ifMatch = remote?.second, createOnly = remote == null)
            }
            // Re-read even after a no-op. A 2xx alone does not prove the contents were committed.
            if (fetch()?.first != next) throw TrialConflict()
            return next
        }
    }
}
