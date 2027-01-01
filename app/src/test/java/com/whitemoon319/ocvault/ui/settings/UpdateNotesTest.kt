package com.whitemoon319.ocvault.ui.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.*
import org.junit.Test

class UpdateNotesTest {
    private fun notes(s: String) = renderNotes(s, Color.Blue, Color.Gray) { error("opened while rendering") }

    @Test fun releaseFormatting() {
        val r = notes("## 雾港\n\n> **灯**还亮着\n\n- `APK`\n- *正文*\n\n3. 三\n4. 四")
        assertEquals("雾港\n\n│  灯还亮着\n\n•  APK\n•  正文\n\n3. 三\n4. 四", r.text)
        assertEquals(2, r.spanStyles.count { it.item.fontWeight == FontWeight.Bold })
    }

    @Test fun onlyExplicitHttpsLinksAreActive() {
        val r = notes("[说明](https://github.com/WhiteMoon319/ocvault) [本机](file:///a) ![封面](https://example.org/i) [其他](intent:abc)")
        assertEquals("说明 本机 封面 其他", r.text)
        val link = r.getLinkAnnotations(0, r.length).single()
        assertEquals("说明", r.text.substring(link.start, link.end))
    }

    @Test fun plainAndLiteralText() {
        assertEquals("Release A", notes("Release A").text)
        assertEquals("**原样**", notes("```\n**原样**\n```").text)
        assertEquals("*原样*", notes("\\*原样\\*").text)
    }
}
