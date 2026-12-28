package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.data.time.Encounter
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.stampText

@Composable private fun EffectFields(c: DeskContext, point: Focus, effect: Consequence?, update: (Consequence?) -> Unit) {
    val track = c.book.line(point.line)
    val names = c.book.localNames(c.main,track,point.event,c.live)
    Section(track.label() + " · " + tr(R.string.mt_outcome))
    Actions { for ((id,name) in names) Pick(name,effect?.person == id) {
        update(if (id == effect?.person) null else Consequence(id))
    } }
    if (effect == null) return
    Input(effect.injury,tr(R.string.mt_wounds),"injury-${point.line}") { if (it.length <= 2000) update(effect.copy(injury=it)) }
    Pick(tr(R.string.mt_death),effect.death,"death-${point.line}") { update(effect.copy(death=!effect.death)) }
    if (effect.death) Small(tr(R.string.mt_death_note))
    Input(effect.fact,tr(R.string.mt_learned),"fact-${point.line}") { if (it.length <= 2000) update(effect.copy(fact=it)) }
    Input(effect.address,tr(R.string.mt_public_name),"identity-${point.line}") { if (it.length <= 100) update(effect.copy(address=it)) }
    Actions { for ((id,name) in names) if (id != effect.person) Pick(name,effect.peer == id) {
        update(effect.copy(peer=id.takeUnless { effect.peer == id },relation=""))
    } }
    if (effect.peer != null) Input(effect.relation,tr(R.string.mt_local_bond),"edge-${point.line}") {
        if (it.length <= 100) update(effect.copy(relation=it))
    }
}

@Composable internal fun MeetingEditor(c: DeskContext, original: Encounter?, close: () -> Unit) {
    val b = c.book
    val line = original?.let { b.line(it.from.line) } ?: c.line
    val second = b.lines.firstOrNull { it != line } ?: return Small(tr(R.string.mt_first))
    var target by remember { mutableStateOf(original?.to?.line ?: second.id) }
    var image by remember { mutableStateOf(original?.projection ?: false) }
    val other = b.line(target)
    var event by remember { mutableStateOf(original?.from?.event?.takeIf { it in line.axis(c.main).events } ?: line.axis(c.main).chronological().lastOrNull()?.let { last -> if (original == null) c.event else last }) }
    var end by remember(target) { mutableStateOf(original?.to?.event?.takeIf { it in other.axis(c.main).events } ?: other.axis(c.main).chronological().lastOrNull()) }
    var title by remember { mutableStateOf(original?.caption.orEmpty()) }
    var left by remember { mutableStateOf(original?.left.orEmpty()) }
    var right by remember(target) { mutableStateOf(original?.right.orEmpty()) }
    if (original == null) Actions {
        Pick(tr(R.string.mt_meet), !image) { image = false }
        Pick(tr(R.string.mt_image), image, "project-image") { image = true }
    }
    Section(line.label())
    EventPicks(line, c.main, event, "link-from") { event = it }
    Section(tr(R.string.mt_target))
    if (original == null) Lines(b,target,"link-to",line.id) { target = it } else Text(other.label())
    EventPicks(other,c.main,end,"link-event") { end = it }
    val start = event ?: return
    val finish = end ?: return
    val a = Focus(line.id,start)
    val z = Focus(other.id,finish)
    val same = original?.from == a && original.to == z
    val audience = b.localNames(c.main,other,finish,c.live)
    var viewers by remember(a,z,image) { mutableStateOf(if (same) original.viewers.intersect(audience.keys) else emptySet()) }
    var fromEffect by remember(a,image) { mutableStateOf(original?.sourceEffect?.takeIf { same }) }
    var toEffect by remember(z,image) { mutableStateOf(original?.targetEffect?.takeIf { same }) }
    var projection: Projection? = null
    var shown = title
    if (image) {
        Small(tr(R.string.mt_readonly))
        val prior = original?.image?.takeIf { same }
        val history = line.axis(c.main).chronological()
        val options = history.take(history.indexOf(start).coerceAtLeast(0))
        val people = b.localNames(c.main,line,start,c.live)
        var subject by remember(a) { mutableStateOf(prior?.subject) }
        var first by remember(a) { mutableStateOf(prior?.range?.firstOrNull()) }
        var expires by remember(z) { mutableStateOf(prior?.expires) }
        val chain = b.studio.links.filter { it.projection && it.to == a && it.id != original?.id && it.image?.expires == null && it.isCurrent(b,c.main) }
        var parent by remember(a,z) { mutableStateOf(prior?.parent) }
        val ref = chain.find { it.id == parent }
        Section(tr(R.string.mt_image_source))
        Actions {
            for ((id,name) in people) Pick(name,subject == id) { first = null; subject = id.takeUnless { it == subject }; parent = null }
            for (e in options) Pick(e.title,first == e) { subject = null; first = e.takeUnless { it == first }; parent = null }
            for (link in chain) Pick(tr(R.string.mt_forward_image) + " · " + link.caption,ref == link) {
                parent = link.id.takeUnless { it == parent }; first = null; subject = null; viewers = emptySet()
            }
        }
        Section(tr(R.string.mt_until_event))
        val targets = other.axis(c.main).chronological()
        Actions { for (e in targets.drop(targets.indexOf(finish) + 1)) Pick(e.title,expires == e) { expires = e.takeUnless { it == expires } } }
        val frozen = first?.let { e -> history.dropWhile { it != e }.takeWhile { it != start } + start }.orEmpty()
        projection = Projection(frozen,subject,people[subject].orEmpty(),expires,emptyMap(),ref?.id)
        if (ref != null) shown = ref.caption
        if (ref == null) Input(title,tr(R.string.mt_public),"meeting") { title = it } else Text(shown)
        Section(tr(R.string.mt_viewers))
        val allowed = if (ref == null) audience else audience.filterKeys { it in ref.viewers }
        Names(c.copyNames(allowed),viewers,"viewer") { viewers = viewers.flip(it) }
        if (viewers.isEmpty()) Small(tr(R.string.mt_author_only))
        if (original?.image?.learned?.isNotEmpty() == true) Small(tr(R.string.mt_reset_image_grants))
    } else {
        Input(title,tr(R.string.mt_public),"meeting") { title = it }
        Input(left,line.label() + " · " + tr(R.string.mt_private),"left") { left = it }
        Input(right,other.label() + " · " + tr(R.string.mt_private),"right") { right = it }
        EffectFields(c,a,fromEffect) { fromEffect = it }
        EffectFields(c,z,toEffect) { toEffect = it }
        val source = fromEffect
        val targetEffect = toEffect
        if (source != null && targetEffect != null) {
            Section(tr(R.string.mt_adopt_effects))
            fun adopt(from: Consequence, to: Consequence, field: Int) = when (field) {
                0 -> to.copy(fact=from.fact)
                1 -> to.copy(address=from.address)
                2 -> to.copy(injury=from.injury)
                else -> to.copy(relation=from.relation)
            }
            val fields = listOf(R.string.mt_learned,R.string.mt_public_name,R.string.mt_wounds,R.string.mt_local_bond)
            for ((i,id) in fields.withIndex()) if (i != 3 || source.peer != null && targetEffect.peer != null) {
                Actions {
                    TextButton(tr(id)+" → "+other.label(),{ toEffect=adopt(source,targetEffect,i) })
                    TextButton(tr(id)+" → "+line.label(),{ fromEffect=adopt(targetEffect,source,i) })
                }
            }
        }
    }
    val candidate = Encounter(original?.id ?: remember { newId() },a,z,image,shown.trim(),
        if (image) "" else left,if (image) "" else right,viewers,projection,
        fromEffect.takeUnless { image },toEffect.takeUnless { image })
    var reviewed by remember(candidate) { mutableStateOf(false) }
    val valid = remember(b,c.main,c.live,candidate) { runCatching { b.reviseLink(c.main,original,candidate).checkMeeting(c.main,c.live,candidate) }.isSuccess }
    Small(line.label() + " · " + stampText(line.axis(c.main).eras,start.stamp) + " → " + other.label() + " · " + stampText(other.axis(c.main).eras,finish.stamp))
    if (!valid && shown.isNotBlank()) Small(tr(R.string.mt_invalid_edit))
    if (!image && candidate.bodyEffects(b).isNotEmpty()) {
        for (effect in candidate.bodyEffects(b)) Small(c.bodyName(effect.body)+" · "+tr(moves.getValue(effect.move))+" · "+effect.note)
        Pick(tr(R.string.mt_effects_checked),reviewed,"review-effects") { reviewed=!reviewed }
    }
    Actions {
        TextButton(tr(R.string.label_cancel),close)
        Apply(if (original == null) R.string.mt_connect else R.string.mt_save_link,"connect",valid && !c.busy && (candidate.bodyEffects(b).isEmpty() || reviewed)) {
            c.vm.projectLines.run(b,close) { it.applyChange(b,c.main,b.reviseLink(c.main,original,candidate)) }
        }
    }
}
