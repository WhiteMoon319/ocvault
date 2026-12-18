package com.whitemoon319.ocvault.ui.world

import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.GalleryStore
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.roleplay.Hint
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.*

@Composable
internal fun WorldPicture(encoded: String, title: String) = key(encoded) {
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val bytes = Base64.decode(encoded, Base64.NO_WRAP)
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                require(opts.outWidth in 1..720 && opts.outHeight in 1..720)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }
    bitmap?.let { Image(it, title, Modifier.fillMaxWidth().heightIn(max = 300.dp)) }
}

@Composable
internal fun AddPicture(index: WorldIndex, focus: String?, open: (WorldNote) -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val error = tr(R.string.hub_media_fail)
    val label = tr(R.string.hub_image)
    val owner = focus?.takeIf { it in index.entries } ?: index.root.id
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val image = GalleryStore.encode(context, uri)
            if (image == null) Toast.makeText(context, error, Toast.LENGTH_LONG).show()
            else open(WorldNote(projectId = index.project, rootId = index.root.id, ownerId = owner,
                kind = NoteKind.Summary, label = label, image = image))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        TextButton(label, { pick.launch("image/*") })
        Hint(tr(R.string.hub_image_hint))
    }
}

@Composable
internal fun ImportNoteText(append: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val error = tr(R.string.hub_media_fail)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(context.contentResolver.openInputStream(uri)).use { stream ->
                        val buffer = ByteArray(64001)
                        var size = 0
                        while (size < buffer.size) {
                            val got = stream.read(buffer, size, buffer.size - size)
                            if (got < 0) break
                            check(got > 0)
                            size += got
                        }
                        require(size < buffer.size)
                        buffer.decodeToString(endIndex = size, throwOnInvalidSequence = true)
                            .removePrefix("\uFEFF").also { require(it.isNotBlank() && it.length <= 16000 && '\u0000' !in it) }
                    }
                }.getOrNull()
            }
            if (text == null) Toast.makeText(context, error, Toast.LENGTH_LONG).show() else append(text)
        }
    }
    TextButton(tr(R.string.hub_import), { pick.launch(arrayOf("text/plain", "text/markdown")) })
}
