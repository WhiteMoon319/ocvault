package com.whitemoon319.ocvault.ui.text

/** 文风按功能分表，资源 ID 仍由编译器检查。没有雅言文案的条目回退到白话。 */
internal object LiteraryMap {
    private val map = buildMap<Int, Int> {
        registerArchiveTerms()
        registerFolioTerms()
        registerWorldTerms()
        registerRelationsTerms()
        registerTimelineTerms()
        registerMultilineTerms()
        registerWritingTerms()
        registerRoleplayTerms()
        registerSettingsTerms()
        registerCommonTerms()
    }

    fun litOf(plainId: Int): Int = map[plainId] ?: 0
}
