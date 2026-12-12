package com.whitemoon319.ocvault.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class QuizLabelsTest {
    @Test fun handlesExistingNumberedNamesAndBlanks() {
        val actors = listOf("A", "A2", " A ", "", "未命名").mapIndexed { i, name -> i.toString() to name }
        assertEquals(listOf("A", "A2", "A3", "未命名", "未命名2"), quizLabels(actors).values.toList())
    }
}
