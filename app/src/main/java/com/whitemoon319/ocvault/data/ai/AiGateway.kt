package com.whitemoon319.ocvault.data.ai

import android.content.Context
import com.whitemoon319.ocvault.data.net.LintRequest
import com.whitemoon319.ocvault.data.net.LintResponse
import com.whitemoon319.ocvault.data.net.OcApi
import com.whitemoon319.ocvault.data.net.PolishRequest
import com.whitemoon319.ocvault.data.net.PolishResponse
import com.whitemoon319.ocvault.data.net.verifiedAgainst
import com.whitemoon319.ocvault.data.net.QuizRequest
import com.whitemoon319.ocvault.data.net.QuizResponse
import com.whitemoon319.ocvault.data.net.StructureResponse

/**
 * AI 调用的唯一出口。
 *
 * 四个功能（出题 / 拆字段 / 挑刺 / 校对润色）各有两条实现：
 *
 *   · 内置：`OcApi.*` → 自建后端，需要登录，费用由服务端承担
 *   · 自带 key：`OpenAiClient.*` → 直连用户填的 OpenAI 兼容端点
 *
 * 选择依据只有一条：**用户是否打开开关并填了 key**。其余情况一律回落到
 * 内置，因为那条路对普通用户是本就在工作的默认状态，不能因为一个空输入框
 * 就把它变成「必须配置才能用」。
 *
 * 为什么要这一层而不是在 ViewModel 里写 if：
 * 判断散在四个调用点上，就有四种「忘了判断」的可能；而且以后再加第五个
 * AI 功能时，作者很可能只接到其中一条路上。收敛在这里，加功能时只需要
 * 记住一句话：AI 走 AiGateway。
 */
object AiGateway {

    private fun requireToken(token: String?): String =
        token?.takeIf { it.isNotBlank() } ?: throw IllegalStateException("请先登录账号")

    suspend fun quiz(ctx: Context, token: String?, req: QuizRequest): QuizResponse {
        val response = if (AiConfig.isActive()) OpenAiClient.quiz(ctx, req)
            else OcApi.quiz(requireToken(token), req)
        return response.verifiedAgainst(req)
    }

    suspend fun structure(ctx: Context, token: String?, rawText: String): StructureResponse =
        if (AiConfig.isActive()) OpenAiClient.structure(ctx, rawText)
        else OcApi.structure(requireToken(token), rawText)

    suspend fun lint(ctx: Context, token: String?, req: LintRequest, expected: AiConfig.State? = null): LintResponse {
        val config = AiConfig.state.value
        if (expected != null && config != expected) {
            throw com.whitemoon319.ocvault.data.net.ApiException(409, "ai_config_changed", "AI 设置已变化，请重新确认")
        }
        return if (config.useOwnKey && config.hasApiKey) OpenAiClient.lint(ctx, req, expected)
        else OcApi.lint(requireToken(token), req)
    }

    suspend fun polish(ctx: Context, token: String?, req: PolishRequest): PolishResponse =
        if (AiConfig.isActive()) OpenAiClient.polish(ctx, req)
        else OcApi.polish(requireToken(token), req)
}
