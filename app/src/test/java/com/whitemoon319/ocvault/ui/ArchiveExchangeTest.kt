package com.whitemoon319.ocvault.ui

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.net.*
import com.whitemoon319.ocvault.data.webdav.WebDavClient
import com.whitemoon319.ocvault.ui.article.docxOfAll
import com.whitemoon319.ocvault.ui.quiz.AnswerDrafts
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class ArchiveExchangeTest {
    @Test fun davUsesDecodedPathSegments() {
        val dav = WebDavClient("https://example.invalid/files/My%20Vault/港+口", "", "")
        val path = "oc/person_01.json"
        for (prefix in listOf("/files/My%20Vault/港+口/", "https://example.invalid/files/My Vault/%E6%B8%AF%2B%E5%8F%A3/", "")) {
            assertEquals(path, dav.relPathOf(prefix + path))
        }
        assertEquals("", dav.relPathOf("/files/My Vault/港+口2/$path"))
        assertEquals("", dav.relPathOf("/files/My Vault/港 口/$path"))
    }

    @Test fun wordPreservesParagraphsAndPageBreaks() {
        val content = "甲 & <乙>\r\n\r\n丙\u000c丁\u000c🌙\u0000\n"
        val bytes = docxOfAll(listOf(Article(title = "测试", body = content)))
        val xml = ZipInputStream(bytes.inputStream()).use { zip ->
            while (requireNotNull(zip.nextEntry).name != "word/document.xml") zip.closeEntry()
            zip.readBytes()
        }
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.inputStream())
        assertEquals(5, doc.getElementsByTagName("w:p").length)
        val breaks = doc.getElementsByTagName("w:br")
        assertEquals(2, breaks.length)
        assertEquals("page", breaks.item(0).attributes.getNamedItem("w:type").nodeValue)
        assertTrue(doc.documentElement.textContent.contains("甲 & <乙>"))
        assertTrue(doc.documentElement.textContent.contains("🌙"))
    }

    @Test fun verifyQuizAgainstThisRequestAndKeepHealthyRows() {
        val raw = """{"questions":[
            {"text":"真实","anchor":"沈渡1·身份 ： 船长","difficulty":2.5},
            {"text":"错人","anchor":"沈渡2·身份:船长"},
            {"text":"虚构","anchor":"沈渡1·职业:医生"},
            {"text":"关系","anchor":"沈渡1 → 沈渡2:朋友","difficulty":"中等"},
            {"text":"规则","anchor":"港规:禁火","difficulty":8},
            {"text":"旧题","anchor":"往事:旧港"}, null, {"text":[]}
        ]}"""
        val request = QuizRequest(digest = mapOf("沈渡1·身份" to "商船船长", "沈渡2·身份" to "领航员"),
            relations = listOf(QuizRelation("沈渡1", "沈渡2", "朋友")), rules = listOf("港规：夜间禁火"), asked = listOf("往事:旧港"))
        val result = Json.decodeFromString<QuizResponse>(raw).verifiedAgainst(request)
        assertEquals(listOf("真实", "关系", "规则"), result.questions.map { it.text })
        assertEquals(listOf(3, 3, 5), result.questions.map { it.difficulty })
    }

    @Test fun localQuestionSwitchRetainsOriginalPromptAndPerson() {
        val drafts = AnswerDrafts()
        val old = drafts.current("project", "today", "q1").copy(ocId = "actor")
        drafts.select(old)
        drafts.edit(old, "原稿", "原题", "沈渡")
        val next = drafts.current("project", "today", "q2")
        assertEquals("", drafts[next])
        assertEquals(listOf(old), drafts.unfinished("project", "today"))
        assertEquals(listOf(old), drafts.previousDays("project", "tomorrow"))
        assertTrue(drafts.previousDays("other", "tomorrow").isEmpty())
        assertEquals(AnswerDrafts.Snapshot("原题", "沈渡", "原稿"), drafts.snapshot(old))
    }

    @Test fun differentCustomFieldsAndReorderSurviveTogether() {
        val a = OcField("a", "定位", "船长")
        val b = OcField("b", "故乡", "南岸")
        val base = Oc(projectId = "harbor", fields = listOf(a, b))
        val stored = base.copy(fields = listOf(b.copy(value = "北岸"), a))
        val local = base.copy(fields = listOf(a.copy(value = "船员"), b))
        assertEquals(listOf("北岸", "船员"), stored.mergeEdit(base, local)?.fields?.map { it.value })
        assertNull(stored.mergeEdit(base, base.copy(fields = listOf(a))))
    }
}
