package com.whitemoon319.ocvault.ui.article

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.whitemoon319.ocvault.data.model.Article

/** Editor callbacks run on the main thread, in ArticleWriter's mutex order. The last
 * queued text, including a preview flush, is what the next undo must be compared to. */
internal class ArticleSaves {
    var committed by mutableStateOf<Article?>(null)
        private set
    var target by mutableStateOf<Article?>(null)
        private set
    private var sequence = 0L

    fun reset(saved: Article?) {
        sequence++
        committed = saved
        target = saved
    }

    fun submit(
        next: Article, preview: Boolean,
        write: (Article, (Article?) -> Unit) -> Unit,
        current: () -> Article?,
        finishPreview: () -> Unit,
        accept: (Article) -> Unit,
        recover: (Article) -> Unit,
    ) {
        // A preview still checks the live row under the writer lock when the text is clean.
        if (!preview && next == target) return
        val request = ++sequence
        target = next
        write(next) { saved ->
            if (preview) finishPreview()
            if (saved != null) committed = saved
            if (request == sequence) {
                target = committed
                val latest = current()
                if (saved == null) recover(latest ?: next)
                else if (latest == next) accept(saved)
            }
        }
    }
}
