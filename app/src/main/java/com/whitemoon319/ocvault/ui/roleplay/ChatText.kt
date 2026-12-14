package com.whitemoon319.ocvault.ui.roleplay

import com.whitemoon319.ocvault.data.repo.Transcript
import com.whitemoon319.ocvault.data.roleplay.usableBy
import java.security.MessageDigest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Stream only the visible story. No archive, IDs, notes, draft or interrupted replies. */
internal fun Transcript.writeChatText(moment: String, you: String, unnamed: String, line: (String) -> Unit) {
    require(!blocked)
    val actor = session.persona.name.ifBlank { unnamed }
    val partner = session.identity.contact?.name?.ifBlank { you } ?: you
    line(session.title.ifBlank { actor })
    line(moment)
    if (session.persona.scene.isNotBlank()) {
        line("")
        line(session.persona.scene)
    }
    for (turn in turns) {
        if (!turn.usableBy(session)) continue
        line("")
        line("【$partner】")
        line(turn.input)
        line("")
        line("【$actor】")
        line(turn.reply)
    }
}

/** Bind the picker result to what was approved without saving chat content in the activity bundle. */
internal fun Transcript.exportDigest(moment: String, you: String, unnamed: String): String {
    val sha = MessageDigest.getInstance("SHA-256")
    // The picker retains the displayed, localized timestamp. Check its underlying
    // values too, even if that same string is passed back after synchronization.
    sha.update(Json.encodeToString(session.anchor).toByteArray())
    sha.update(Json.encodeToString(session.era).toByteArray())
    writeChatText(moment, you, unnamed) {
        sha.update(it.toByteArray(Charsets.UTF_8))
        sha.update(10.toByte())
    }
    return sha.digest().joinToString(".")
}
