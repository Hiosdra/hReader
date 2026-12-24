package com.hiosdra.hreader.adapter.ai.openrouter

import android.util.Log
import com.hiosdra.hreader.adapter.ai.common.CredibilityPromptBuilder
import com.hiosdra.hreader.adapter.ai.common.CredibilityReportFactory
import com.hiosdra.hreader.adapter.ai.common.CredibilityResponseParser
import com.hiosdra.hreader.core.application.ai.ArticleAiPhase
import com.hiosdra.hreader.core.application.ai.AiModel
import com.hiosdra.hreader.core.application.ai.IncompleteAiResponseException
import com.hiosdra.hreader.core.application.port.out.AiModelCatalog
import com.hiosdra.hreader.core.application.port.out.AiPreferences
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.time.Clock

class ArticleAiServiceSummaryTest {
    private val api = mockk<OpenRouterApiService>()
    private val preferences = mockk<AiPreferences>()
    private val modelCatalog = mockk<AiModelCatalog>()
    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val service = ArticleAiService(
        openRouterApiService = api,
        preferencesManager = preferences,
        credibilityPromptBuilder = CredibilityPromptBuilder(Clock.systemUTC()),
        credibilityResponseParser = CredibilityResponseParser(moshi),
        credibilityReportFactory = CredibilityReportFactory(Clock.systemUTC()),
        aiModelCatalog = modelCatalog,
        moshi = moshi
    )

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any(), any(), any()) } returns 0
        every { Log.e(any(), any()) } returns 0
        every { Log.e(any(), any(), any()) } returns 0
        every { preferences.getOpenRouterApiKey() } returns "test-key"
        coEvery { modelCatalog.getModels(any()) } returns listOf(
            AiModel(
                id = "test/model",
                displayName = "Test",
                description = "",
                contextLength = 1_024,
                isFree = true
            )
        )
    }

    @Test
    fun compactsLongArticlesAndStreamsEachPart() = runBlocking {
        val requests = slot<OpenRouterRequest>()
        coEvery {
            api.chatCompletionStream(any(), any(), any(), capture(requests))
        } returnsMany listOf(
            streamResponse("first part"),
            streamResponse("final overview")
        )
        val progress = mutableListOf<com.hiosdra.hreader.core.application.ai.ArticleAiProgress>()
        val article = (1..250).joinToString(" ") { "Fact $it." }

        val result = service.generateArticleOverview(
            title = "Title",
            content = article,
            modelId = "test/model",
            onProgress = { progress += it }
        ).getOrThrow()

        assertEquals("final overview", result)
        coVerify(exactly = 2) { api.chatCompletionStream(any(), any(), any(), any()) }
        assertTrue(requests.isCaptured)
        assertTrue(requests.captured.stream == true)
        assertTrue(requests.captured.messages.last().content.contains("first part"))
        assertTrue(progress.any { it.phase == ArticleAiPhase.COMPACTING && it.part == 2 })
        assertTrue(progress.any { it.phase == ArticleAiPhase.THINKING })
        assertTrue(
            progress
                .filter { it.phase == ArticleAiPhase.STREAMING }
                .all { it.part == it.totalParts }
        )
        assertTrue(progress.any { it.phase == ArticleAiPhase.STREAMING && it.draft.contains("final overview") })
        assertEquals(ArticleAiPhase.FINALIZING, progress.last().phase)
    }

    @Test
    fun exposesStructuredProviderErrors() = runBlocking {
        coEvery { api.chatCompletionStream(any(), any(), any(), any()) } returns Response.error(
            429,
            "{\"error\":{\"message\":\"rate limited\"}}".toResponseBody("application/json".toMediaType())
        )

        val error = service.generateArticleOverview("Title", "Body", "test/model").exceptionOrNull()

        assertTrue(error is OpenRouterException)
        assertEquals(429, (error as OpenRouterException).code)
        assertTrue(error.message.orEmpty().contains("rate limited"))
    }

    @Test
    fun retriesOnceWithMoreRoomWhenTheAnswerHitsTheLengthLimit() = runBlocking {
        val requests = mutableListOf<OpenRouterRequest>()
        coEvery { api.chatCompletionStream(any(), any(), any(), capture(requests)) } returnsMany listOf(
            streamResponse("Half of the", finishReason = "length"),
            streamResponse("The whole answer.", finishReason = "stop")
        )

        val result = service.generateArticleOverview("Title", "Body", "test/model")

        assertEquals("The whole answer.", result.getOrThrow())
        assertEquals(requests[0].maxTokens * 2, requests[1].maxTokens)
    }

    @Test
    fun rejectsAnAnswerThatIsStillCutOffWithoutAskingForBackgroundRetries() = runBlocking {
        coEvery { api.chatCompletionStream(any(), any(), any(), any()) } answers {
            streamResponse("Half of the", finishReason = "length")
        }

        val error = service.generateArticleOverview("Title", "Body", "test/model").exceptionOrNull()

        assertFalse((error as IncompleteAiResponseException).wasInterrupted)
        coVerify(exactly = 2) { api.chatCompletionStream(any(), any(), any(), any()) }
    }

    @Test
    fun rejectsAnAnswerWhoseStreamEndsEarly() = runBlocking {
        coEvery { api.chatCompletionStream(any(), any(), any(), any()) } returns
            streamResponse("Half of the", finishReason = null, isDone = false)

        val error = service.generateArticleOverview("Title", "Body", "test/model").exceptionOrNull()

        assertTrue((error as IncompleteAiResponseException).wasInterrupted)
    }

    private fun streamResponse(
        content: String,
        finishReason: String? = null,
        isDone: Boolean = true
    ): Response<okhttp3.ResponseBody> {
        val body = buildString {
            append("data: {\"choices\":[{\"delta\":{\"content\":\"")
            append(content)
            append("\"}}]}\n\n")
            finishReason?.let { append("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"$it\"}]}\n\n") }
            if (isDone) append("data: [DONE]\n\n")
        }.toResponseBody("text/event-stream".toMediaType())
        return Response.success(body)
    }
}
