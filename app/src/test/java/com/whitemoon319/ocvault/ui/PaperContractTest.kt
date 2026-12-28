package com.whitemoon319.ocvault.ui

import com.whitemoon319.ocvault.data.model.Project
import kotlinx.serialization.json.Json
import com.whitemoon319.ocvault.ui.project.Binding
import com.whitemoon319.ocvault.ui.theme.design.DesignLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class PaperContractTest {
    @Test fun storedThemeUpgrade() {
        assertEquals(setOf("Shujian", "Miuix"), DesignLanguage.entries.map { it.name }.toSet())
        listOf(null, "", "Material3", "Shujian", "invalid").forEach { value ->
            assertEquals(DesignLanguage.Shujian, DesignLanguage.fromStorage(value))
        }
        assertEquals(DesignLanguage.Miuix, DesignLanguage.fromStorage("Miuix"))
    }

    @Test fun coverSurvivesArgbStorage() {
        Binding.entries.forEach {
            assertEquals(it, Binding.forColor(it.color))
            assertEquals(it, Binding.forColor(it.color.toInt().toLong()))
        }
        assertEquals(Binding.Hills, Binding.forColor(0xFF3F6B58))
    }

    @Test fun coversAreOptionalAndSurviveRenaming() {
        val codec = Json { encodeDefaults = true }
        val old = codec.decodeFromString(Project.serializer(), """{"id":"a","name":"山水"}""")
        assertEquals("", old.coverImage)
        assertEquals(false, codec.encodeToString(Project.serializer(), old).contains("coverImage"))
        val next = requireNotNull(old.copy(coverImage = "abc").renamed("山水", "山水集"))
        val saved = codec.encodeToString(Project.serializer(), next)
        assertEquals("abc", codec.decodeFromString(Project.serializer(), saved).coverImage)
    }
}
