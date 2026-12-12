package com.whitemoon319.ocvault.ui

import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.ui.article.ArticleMentions
import org.junit.Assert.assertEquals
import org.junit.Test

class ArticleMentionsTest {
    private val short = Oc(id = "a", projectId = "p", name = "林")
    private val long = short.copy(id = "b", name = "林照夜")
    private val twin = long.copy(id = "c")
    private val article = Article(projectId = "p", body = "@林照夜，@林照夜。")

    @Test fun longestNameWinsWithinProject() {
        val refs = ArticleMentions(listOf(short, long, twin.copy(projectId = "other")), "p")
        assertEquals(listOf("b"), refs.resolve(article).linkedOcIds)
        assertEquals(article.body, refs.unlink(article, short).body)
        assertEquals("林照夜，林照夜。", refs.unlink(article, long).body)
    }

    @Test fun ambiguousNamesRequireExplicitSelection() {
        val refs = ArticleMentions(listOf(short, long, twin), "p")
        assertEquals(article, refs.resolve(article))
        val picked = article.copy(linkedOcIds = listOf("c"))
        assertEquals(picked, refs.resolve(picked))
        assertEquals(picked, refs.unlink(article.copy(linkedOcIds = listOf("b", "c")), long))
    }

    @Test fun handlesAdjacentMentionsAndTrailingMarker() {
        val refs = ArticleMentions(listOf(short, long), "p")
        val linked = refs.resolve(article.copy(body = "@林@林照夜@"))
        assertEquals(listOf("a", "b"), linked.linkedOcIds)
        assertEquals("林@林照夜@", refs.unlink(linked, short).body)
    }
}
