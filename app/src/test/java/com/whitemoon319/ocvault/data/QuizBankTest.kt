package com.whitemoon319.ocvault.data

import com.whitemoon319.ocvault.data.model.AnswerLog
import com.whitemoon319.ocvault.data.model.Question
import org.junit.Assert.assertEquals
import org.junit.Test

class QuizBankTest {
    @Test fun renderedAnswersExcludeOriginalTemplates() {
        val custom = listOf(Question(text = "{他}吃什么？"), Question(text = "{name}在哪里？"))
        val logs = listOf(AnswerLog(ocName = "小林", questionText = "小林吃什么？"),
            AnswerLog(questionText = "TA在哪里？"))
        assertEquals(custom.map { it.text }.toSet(), QuizBank.answeredTemplates(custom, logs))
    }
}
