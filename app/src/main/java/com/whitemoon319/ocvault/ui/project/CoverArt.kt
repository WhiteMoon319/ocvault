package com.whitemoon319.ocvault.ui.project

import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.GalleryStore
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class CoverArt(val image: ImageBitmap, val accent: Color)

/** Imported projects can carry malformed image data. Check dimensions before allocation. */
@Composable
internal fun coverArt(encoded: String): CoverArt? {
    if (encoded.isBlank() || encoded.length > GalleryStore.MAX_BYTES * 4 / 3) return null
    return key(encoded) { decodedArt(encoded) }
}

@Composable
private fun decodedArt(encoded: String): CoverArt? {
    val art by produceState<CoverArt?>(null) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val bytes = Base64.decode(encoded, Base64.NO_WRAP)
                val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
                require(size.outWidth in 1..720 && size.outHeight in 1..720)
                val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                var red = 0
                var green = 0
                var blue = 0
                for (i in 0..7) for (j in 0..7) {
                    val pixel = bitmap.getPixel(bitmap.width * (2 * i + 1) / 16, bitmap.height * (2 * j + 1) / 16)
                    red += (pixel shr 16) and 255
                    green += (pixel shr 8) and 255
                    blue += pixel and 255
                }
                // Darken the sampled colour to keep the white label readable.
                val divisor = maxOf(64, maxOf(red, green, blue) / 110 + 1)
                CoverArt(bitmap.asImageBitmap(), Color(red / divisor, green / divisor, blue / divisor))
            }.getOrNull()
        }
    }
    return art
}

@Composable
internal fun CoverChooser(binding: Binding, image: String, change: (Binding, String) -> Unit, busy: (Boolean) -> Unit,
    autoPick: Boolean = false, consumed: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val failed = tr(R.string.hub_media_fail)
    var loading by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            loading = true
            busy(true)
            try {
                val next = GalleryStore.encode(context, uri)
                if (next == null) Toast.makeText(context, failed, Toast.LENGTH_SHORT).show()
                else change(binding, next)
            } finally {
                loading = false
                busy(false)
            }
        }
    }
    LaunchedEffect(autoPick) {
        if (autoPick) { consumed(); pick.launch("image/*") }
    }
    BindingPicker(binding.takeIf { image.isBlank() }) { if (!loading) change(it, "") }
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        coverArt(image)?.let {
            Image(it.image, null, Modifier.size(40.dp, 60.dp), contentScale = ContentScale.Crop)
        }
        TextButton(tr(R.string.paper_photo), { pick.launch("image/*") }, enabled = !loading)
    }
    Text(tr(R.string.paper_photo_hint), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
}
