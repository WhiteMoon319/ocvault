package com.whitemoon319.ocvault.data.model

import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WorldFileTest {
    private fun stage(bytes: ByteArray) = WorldFile.stage("project_1", "world_01", "world_02",
        "/:图册.pdf", bytes.inputStream(), ByteArrayOutputStream())

    @Test fun multipartVerificationBindsBytesOrderAndOwner() = runBlocking {
        val bytes = "%PDF-".toByteArray() + ByteArray(WorldFile.BLOCK * 2) { it.toByte() }
        val file = stage(bytes)
        assertTrue(file.pdf)
        assertEquals("图册.pdf", file.name)
        val chunks = mutableMapOf<String, WorldPart>()
        file.split(bytes.inputStream()) { chunks[it.id] = it }
        assertEquals(3, chunks.size)
        val out = ByteArrayOutputStream()
        assertTrue(file.verify(out) { chunks[it] })
        assertArrayEquals(bytes, out.toByteArray())
        assertFalse(file.copy(projectId = "project_2").verify(out) { chunks[it] })
        assertFalse(file.copy(digest = "a".repeat(64)).verify(out) { chunks[it] })
        assertFalse(file.verify(out) { chunks[file.partId(1)] })
        assertFalse(file.verify(out) { chunks[it]?.copy(data = "AA==") })
        chunks.remove(file.partId(2))
        assertFalse(file.verify(out) { chunks[it] })
    }

    @Test fun boundsAreEnforced() {
        assertTrue(runCatching { stage(byteArrayOf()) }.isFailure)
        assertTrue(runCatching { stage(ByteArray(WorldFile.LIMIT+1)) }.isFailure)
        assertFalse(stage(byteArrayOf(1)).pdf)
    }
}
