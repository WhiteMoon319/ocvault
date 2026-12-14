package com.whitemoon319.ocvault.ui.roleplay

import android.net.Uri
import android.widget.Toast
import com.whitemoon319.ocvault.OcApp
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/** The document picker belongs to the Activity. Writing belongs to the application ViewModel. */
internal class ChatExports(private val app: OcApp, private val scope: CoroutineScope) {
    private val writing = MutableStateFlow(emptySet<String>())
    val active = writing.asStateFlow()

    data class Messages(val changed: String, val success: String, val failure: String)

    fun write(
        id: String, uri: Uri, digest: String, stamp: String, you: String, unnamed: String, messages: Messages,
    ) {
        if (id in writing.value) return
        writing.value += id
        scope.launch {
            val status = try {
                withContext(Dispatchers.IO) {
                    val fresh = app.repo.roleplay.observe(id).first()
                    if (fresh == null || fresh.blocked || fresh.exportDigest(stamp, you, unnamed) != digest)
                        return@withContext messages.changed
                    val output = checkNotNull(app.contentResolver.openOutputStream(uri, "wt"))
                    output.bufferedWriter(Charsets.UTF_8).use { writer ->
                        fresh.writeChatText(stamp, you, unnamed) { writer.write(it); writer.newLine() }
                    }
                    messages.success
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                messages.failure
            } finally {
                writing.value -= id
            }
            Toast.makeText(app, status, Toast.LENGTH_LONG).show()
        }
    }
}
