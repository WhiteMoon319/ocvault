package com.whitemoon319.ocvault.ui.project

import android.util.Base64
import androidx.room.withTransaction
import com.whitemoon319.ocvault.BuildConfig
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.ProjectLineStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** Import is opt-in. Each edit goes to a fresh project, never to the sample or another book. */
internal data class ExampleCopy(val id: String, val speaker: String, val reply: String)

internal suspend fun copyExample(app: OcApp, index: Int): ExampleCopy = withContext(Dispatchers.IO) {
    val source = app.assets.open("folio_samples.json").bufferedReader().use { JSONArray(it.readText()).getJSONObject(index) }
    fun image(name: String) = app.assets.open("folio_$name.jpg").use { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }
    val pid = "folio-demo-$index-${newId()}"
    val project = Project(id = pid, name = source.getString("name"), summary = source.getString("genre"),
        colorArgb = Binding.entries[index].color)
    val people = source.getJSONArray("cast").let { cast -> List(cast.length()) { i ->
        val entry = cast.getJSONObject(i)
        val picture = entry.optString("img") == "p0"
        Oc.blank(pid).copy(name = entry.getString("name"), role = entry.getString("role"), subtitle = entry.getString("desc"),
            avatar = if (picture) image("face") else "", gallery = if (picture) listOf(image("p0")) else emptyList())
    } }
    val lines = source.getJSONArray("lines")
    fun event(line: Int, pos: Int): TimelineEvent {
        val item = lines.getJSONObject(line).getJSONArray("items").getJSONObject(pos)
        return TimelineEvent(title = item.getString("name"), stamp = Stamp(Timeline.DEFAULT_ERA_ID, 1, 1, pos + 1),
            action = item.getString("desc"), note = item.getString("when"))
    }
    val axis = Timeline(projectId = pid, events = List(lines.getJSONObject(0).getJSONArray("items").length()) { event(0, it) })
    val repo = app.repo
    app.db.withTransaction {
        repo.saveProject(project)
        for (person in people.asReversed()) repo.saveOc(person)
        val places = source.getJSONArray("world")
        for (i in places.length() - 1 downTo 0) {
            val data = places.getJSONObject(i)
            repo.saveWorld(WorldEntry(projectId = pid, title = data.getString("name"), category = data.getString("kind"), content = data.getString("text")))
        }
        val edges = source.getJSONArray("ties")
        for (i in 0 until edges.length()) {
            val edge = edges.getJSONArray(i)
            repo.saveRelation(Relation(projectId = pid, fromId = people[edge.getInt(0)].id, toId = people[edge.getInt(1)].id,
                direction = RelationDirection.Undirected).withTypes(listOf(edge.getString(2))))
        }
        val chapters = source.getJSONArray("chap")
        for (i in chapters.length() - 1 downTo 0) {
            val row = chapters.getJSONObject(i)
            repo.saveArticle(Article(projectId = pid, title = row.getString("title"), body = row.getString("body"), order = i), countWords = false)
        }
        repo.saveTimeline(axis)
        if (BuildConfig.MULTI_TIMELINE) {
            val store = ProjectLineStore(app.db, repo.uid)
            val fork = store.fork(store.load(pid), axis, axis.events.first(), false, lines.getJSONObject(1).getString("name"))
            val branch = store.event(fork, null, event(1, 1))
            if (index != 1) store.select(branch, branch.main.id)
        }
    }
    val opening = source.getJSONArray("chat").getJSONObject(0)
    ExampleCopy(pid, people[opening.getInt("who")].id, opening.getString("text"))
}
