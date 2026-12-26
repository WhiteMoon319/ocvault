package com.whitemoon319.ocvault.ui.article

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.whitemoon319.ocvault.data.model.*

/** Navigation-entry scope. Keep the original versions for stale checks without putting prose in the Bundle. */
internal class WritingDialogs : ViewModel() {
    val pendingOc = mutableStateOf<String?>(null)
    val sceneEdit = mutableStateOf<Pair<ChapterScene?, ChapterScene>?>(null)
    val pendingEdit = mutableStateOf<Pair<Timeline, PendingEvent?>?>(null)
    val chapterOpen = mutableStateOf(false)
    val trashed = mutableStateOf(false)
    val saving = mutableStateOf(false)
    val seed = mutableStateOf<Article?>(null)
    val editing = mutableStateOf<Article?>(null)
    val outlineChapter = mutableStateOf<Pair<Article, Boolean>?>(null)
    val note = mutableStateOf<Pair<StoryWork, WorkPlan>?>(null)
    val clue = mutableStateOf<Pair<StoryWork, WorkClue>?>(null)
    val summary = mutableStateOf<StoryWork?>(null)
    val details = mutableStateOf<StoryWork?>(null)
    val event = mutableStateOf<Pair<TimelineEvent, Boolean>?>(null)
    val form = mutableStateOf<Pair<Article, Article>?>(null)
    val attachment = mutableStateOf<Pair<Article, Article>?>(null)
    val removingVolume = mutableStateOf<Pair<String, Set<String>>?>(null)
    val pendingWork = mutableStateOf<String?>(null)
}

@Composable
internal fun writingDialogs(owner: String): WritingDialogs =
    viewModel(key = "writing:$owner")

internal typealias WorkUpdate = (StoryWork, () -> Unit, (StoryWork) -> StoryWork) -> Unit

@Composable
internal fun saveFailure(): () -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val text = com.whitemoon319.ocvault.ui.text.tr(com.whitemoon319.ocvault.R.string.work_changed)
    return { android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_LONG).show() }
}
