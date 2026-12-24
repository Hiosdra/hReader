package com.hiosdra.hreader.adapter.ai.openrouter

import android.util.Log
import com.hiosdra.hreader.adapter.ai.common.CredibilityReportFactory
import com.hiosdra.hreader.adapter.ai.common.CredibilityPromptBuilder
import com.hiosdra.hreader.adapter.ai.common.CredibilityResponseParser
import com.hiosdra.hreader.adapter.ai.common.stripToPlainText
import com.hiosdra.hreader.core.application.ai.IncompleteAiResponseException
import com.hiosdra.hreader.core.application.ai.ArticleAiPhase
import com.hiosdra.hreader.core.application.ai.ArticleAiProgress
import com.hiosdra.hreader.core.application.ai.ArticleSummaryPart
import com.hiosdra.hreader.core.application.ai.ArticleSummaryPipeline
import com.hiosdra.hreader.core.application.ai.AiProviderException
import com.hiosdra.hreader.core.application.ai.EmptyAiContentException
import com.hiosdra.hreader.core.application.ai.MissingAiApiKeyException
import com.hiosdra.hreader.core.application.port.out.AiModelCatalog
import com.hiosdra.hreader.core.application.port.out.AiPreferences
import com.hiosdra.hreader.core.application.port.out.ArticleAiGateway
import com.hiosdra.hreader.core.domain.model.CredibilityReport
import com.hiosdra.hreader.core.domain.model.CredibilitySource
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.BufferedSource

private const val TAG = "ArticleAiService"
private const val DEFAULT_CONTEXT_LENGTH = 4_096
private const val CREDIBILITY_MAX_OUTPUT_TOKENS = 1_500
private const val CREDIBILITY_TEMPERATURE = 0.2
private const val MAX_PROVIDER_ERROR_LENGTH = 400
private const val LENGTH_RETRY_FACTOR = 2

class OpenRouterException(val code: Int?, message: String) : AiProviderException(code, message)

class ArticleAiService(
    private val openRouterApiService: OpenRouterApiService,
    private val preferencesManager: AiPreferences,
    private val credibilityPromptBuilder: CredibilityPromptBuilder,
    private val credibilityResponseParser: CredibilityResponseParser,
    private val credibilityReportFactory: CredibilityReportFactory,
    private val aiModelCatalog: AiModelCatalog,
    moshi: Moshi
) : ArticleAiGateway {
    private val streamAdapter = moshi.adapter(OpenRouterStreamResponse::class.java)
    private val errorAdapter = moshi.adapter(OpenRouterErrorEnvelope::class.java)
    private val summaryPipeline = ArticleSummaryPipeline()

    private fun apiKeyOrNull(): String? = preferencesManager.getOpenRouterApiKey().takeIf { it.isNotBlank() }

    override suspend fun generateArticleOverview(
        title: String,
        content: String,
        modelId: String,
        onProgress: suspend (ArticleAiProgress) -> Unit
    ): Result<String> = generateSummary(title, content, modelId, onProgress, isArticleSummary = false)

    override suspend fun generateArticleSummary(
        title: String,
        content: String,
        modelId: String,
        onProgress: suspend (ArticleAiProgress) -> Unit
    ): Result<String> = generateSummary(title, content, modelId, onProgress, isArticleSummary = true)

    private suspend fun generateSummary(
        title: String,
        content: String,
        modelId: String,
        onProgress: suspend (ArticleAiProgress) -> Unit,
        isArticleSummary: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        onProgress(ArticleAiProgress(ArticleAiPhase.PREPARING))
        val plainText = stripToPlainText(content)
        if (plainText.isBlank()) {
            return@withContext Result.failure(EmptyAiContentException())
        }
        if (apiKeyOrNull() == null) {
            return@withContext Result.failure(MissingAiApiKeyException())
        }

        Log.d(TAG, "Generating overview with model: $modelId")
        onProgress(ArticleAiProgress(ArticleAiPhase.LOADING_MODEL))
        val contextLength = resolveContextLength(modelId)
        summaryPipeline.generate(
            title = stripToPlainText(title).trim(),
            content = plainText,
            modelId = modelId,
            contextLength = contextLength,
            onProgress = onProgress,
            isArticleSummary = isArticleSummary
        ) { part, onDelta ->
            answerPart(part, modelId, onDelta)
        }
    }

    override suspend fun analyzeCredibility(
        source: CredibilitySource,
        modelId: String
    ): Result<CredibilityReport> = withContext(Dispatchers.IO) {
        val prompt = credibilityPromptBuilder.buildText(source)
            ?: return@withContext Result.failure(EmptyAiContentException())

        Log.d(TAG, "Analyzing credibility with model: $modelId")

        val request = OpenRouterRequest(
            model = modelId,
            messages = listOf(
                ChatMessage(role = "system", content = prompt.systemMessage),
                ChatMessage(role = "user", content = prompt.userMessage)
            ),
            maxTokens = CREDIBILITY_MAX_OUTPUT_TOKENS,
            temperature = CREDIBILITY_TEMPERATURE,
            responseFormat = ResponseFormat.JsonObject
        )

        val firstAttempt = executeChat(request)
        val chatResult = firstAttempt.exceptionOrNull()
            ?.takeIf(::isUnsupportedResponseFormat)
            ?.let {
                Log.i(TAG, "Model $modelId rejected response_format, retrying without it")
                executeChat(request.copy(responseFormat = null))
            }
            ?: firstAttempt
        chatResult.mapCatching { raw ->
            val parsed = credibilityResponseParser.parse(raw)
            credibilityReportFactory.create(parsed, modelId, prompt.contentTruncated)
        }.onFailure { Log.e(TAG, "Credibility analysis failed", it) }
    }

    private suspend fun resolveContextLength(modelId: String): Int = try {
        aiModelCatalog.getModels()
            .firstOrNull { it.id == modelId }
            ?.contextLength
            ?.takeIf { it > 0 }
            ?: DEFAULT_CONTEXT_LENGTH
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Could not load context length for model $modelId", e)
        DEFAULT_CONTEXT_LENGTH
    }

    private suspend fun executeChat(request: OpenRouterRequest): Result<String> {
        val apiKey = apiKeyOrNull() ?: return Result.failure(MissingAiApiKeyException())
        return try {
            val response = openRouterApiService.chatCompletion(
                authorization = "Bearer $apiKey",
                request = request
            )

            if (!response.isSuccessful) {
                val providerMessage = response.errorBody()?.string()
                    ?.let(::providerErrorMessage)
                    ?.takeIf(String::isNotBlank)
                val message = "API call failed: ${response.code()} - ${providerMessage ?: response.message()}"
                Log.e(TAG, message)
                return Result.failure(OpenRouterException(response.code(), message))
            }

            val body = response.body()
            val apiError = body?.error
            if (apiError != null) {
                Log.e(TAG, "API Error: ${apiError.message}")
                return Result.failure(OpenRouterException(null, "AI Error: ${apiError.message}"))
            }

            val content = body?.choices?.firstOrNull()?.message?.content
            if (content.isNullOrBlank()) {
                return Result.failure(OpenRouterException(null, "The model returned an empty response."))
            }
            Result.success(content)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Chat completion failed", e)
            Result.failure(e)
        }
    }

    private suspend fun answerPart(
        part: ArticleSummaryPart,
        modelId: String,
        onDelta: suspend (String) -> Unit
    ): Result<String> {
        val request = createSummaryRequest(part, modelId)
        val answer = executeChatStreaming(request, onDelta).getOrElse { return Result.failure(it) }
        val usable = answer.text.isNotBlank() && (!answer.reachedLengthLimit || !part.isFinalPart)
        if (usable) return Result.success(answer.text)

        val longerRequest = request.copy(maxTokens = request.maxTokens * LENGTH_RETRY_FACTOR)
        val retried = executeChatStreaming(longerRequest) {}.getOrElse { return Result.failure(it) }
        return if (retried.text.isBlank() || retried.reachedLengthLimit) {
            Result.failure(IncompleteAiResponseException(wasInterrupted = false))
        } else {
            Result.success(retried.text)
        }
    }

    private suspend fun executeChatStreaming(
        request: OpenRouterRequest,
        onDelta: suspend (String) -> Unit
    ): Result<StreamedAnswer> {
        val apiKey = apiKeyOrNull() ?: return Result.failure(MissingAiApiKeyException())
        return try {
            val response = openRouterApiService.chatCompletionStream(
                authorization = "Bearer $apiKey",
                request = request.copy(stream = true)
            )
            if (!response.isSuccessful) {
                val providerMessage = response.errorBody()?.string()
                    ?.let(::providerErrorMessage)
                    ?.takeIf(String::isNotBlank)
                val message = "API call failed: ${response.code()} - ${providerMessage ?: response.message()}"
                Log.e(TAG, message)
                return Result.failure(OpenRouterException(response.code(), message))
            }

            val body = response.body()
                ?: return Result.failure(OpenRouterException(null, "The model returned an empty response."))
            val answer = body.use { readStream(it.source(), onDelta) }
            when {
                answer.wasInterrupted -> Result.failure(IncompleteAiResponseException(wasInterrupted = true))
                answer.wasFiltered -> Result.failure(IncompleteAiResponseException(wasInterrupted = false))
                answer.text.isBlank() && !answer.reachedLengthLimit ->
                    Result.failure(OpenRouterException(null, "The model returned an empty response."))
                else -> Result.success(answer)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Streaming chat completion failed", e)
            Result.failure(e)
        }
    }

    private suspend fun readStream(source: BufferedSource, onDelta: suspend (String) -> Unit): StreamedAnswer {
        val content = StringBuilder()
        var finishReason: String? = null
        var isDone = false
        while (true) {
            val line = source.readUtf8Line() ?: break
            if (line.isBlank() || line.startsWith(":")) continue
            val payload = line.removePrefix("data:").trim()
            if (payload.isBlank()) continue
            if (payload == "[DONE]") {
                isDone = true
                break
            }

            val chunk = streamAdapter.fromJson(payload)
                ?: throw OpenRouterException(null, "The AI provider returned an invalid stream chunk.")
            chunk.error?.let { error ->
                throw OpenRouterException(null, "AI Error: ${error.message}")
            }
            val choice = chunk.choices.firstOrNull()
            choice?.finishReason?.let { finishReason = it }
            val delta = choice?.delta?.content.orEmpty()
            if (delta.isNotEmpty()) {
                content.append(delta)
                onDelta(delta)
            }
        }
        return StreamedAnswer(content.toString(), finishReason, isDone)
    }

    private class StreamedAnswer(val text: String, private val finishReason: String?, private val isDone: Boolean) {
        val reachedLengthLimit: Boolean get() = finishReason == "length"
        val wasFiltered: Boolean get() = finishReason == "content_filter"
        val wasInterrupted: Boolean get() = finishReason == "error" || (finishReason == null && !isDone)
    }

    private fun providerErrorMessage(raw: String): String {
        val parsed = runCatching { errorAdapter.fromJson(raw)?.error?.message }.getOrNull()
        return (parsed ?: raw.trim()).take(MAX_PROVIDER_ERROR_LENGTH)
    }

    private fun isUnsupportedResponseFormat(error: Throwable): Boolean {
        val openRouterError = error as? OpenRouterException ?: return false
        if (openRouterError.code?.let { it == 400 || it == 404 || it == 422 } == true) return true
        val message = openRouterError.message.orEmpty().lowercase()
        return "response_format" in message || "json mode" in message
    }

    private fun createSummaryRequest(part: ArticleSummaryPart, modelId: String): OpenRouterRequest =
        OpenRouterRequest(
            model = modelId,
            messages = listOf(
                ChatMessage(role = "system", content = part.systemPrompt),
                ChatMessage(role = "user", content = part.userPrompt)
            ),
            maxTokens = part.maxOutputTokens,
            temperature = 0.2,
            stream = true
        )
}
