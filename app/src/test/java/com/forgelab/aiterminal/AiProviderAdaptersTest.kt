package com.forgelab.aiterminal

import com.forgelab.aiterminal.ai.AiCodingService
import com.forgelab.aiterminal.ai.AnthropicAdapter
import com.forgelab.aiterminal.ai.ChatTurn
import com.forgelab.aiterminal.ai.GoogleGeminiAdapter
import com.forgelab.aiterminal.ai.OpenAiCompatibleAdapter
import com.forgelab.aiterminal.data.model.AiProviderConfig
import com.forgelab.aiterminal.data.model.ProviderType
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AiProviderAdaptersTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun openAiAdapterSendsBearerAndParsesUsage() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"choices":[{"message":{"content":"OK"}}],"usage":{"prompt_tokens":5,"completion_tokens":2,"total_tokens":7}}"""
            )
        )
        val cfg = AiProviderConfig(
            name = "TestOpenAI",
            type = ProviderType.OPENAI_COMPATIBLE,
            baseUrl = server.url("/v1").toString().trimEnd('/'),
            endpoint = "/chat/completions",
            modelId = "gpt-4o-mini",
            streamingSupported = false
        )
        val res = OpenAiCompatibleAdapter().complete(cfg, "sk-test-123", listOf(ChatTurn("user", "hi")))
        val recorded = server.takeRequest()
        assertEquals("Bearer sk-test-123", recorded.getHeader("Authorization"))
        assertEquals("OK", res.content)
        assertEquals(7, res.tokenUsage?.totalTokens)
    }

    @Test
    fun geminiAdapterSendsGoogleKeyHeader() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"candidates":[{"content":{"parts":[{"text":"Gemini OK"}]}}],"usageMetadata":{"promptTokenCount":4,"candidatesTokenCount":3,"totalTokenCount":7}}"""
            )
        )
        val cfg = AiProviderConfig(
            name = "TestGemini",
            type = ProviderType.GOOGLE_GEMINI,
            baseUrl = server.url("/v1beta").toString().trimEnd('/'),
            endpoint = "/models/{model}:generateContent",
            modelId = "gemini-2.5-flash",
            streamingSupported = false
        )
        val res = GoogleGeminiAdapter().complete(cfg, "AIza-test", listOf(ChatTurn("user", "hi")))
        val recorded = server.takeRequest()
        assertEquals("AIza-test", recorded.getHeader("x-goog-api-key"))
        assertTrue(recorded.path!!.contains("/models/gemini-2.5-flash:generateContent"))
        assertEquals("Gemini OK", res.content)
    }

    @Test
    fun anthropicAdapterSendsApiKeyAndVersion() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"content":[{"type":"text","text":"Claude OK"}],"usage":{"input_tokens":3,"output_tokens":2}}"""
            )
        )
        val cfg = AiProviderConfig(
            name = "TestAnthropic",
            type = ProviderType.ANTHROPIC,
            baseUrl = server.url("/v1").toString().trimEnd('/'),
            endpoint = "/messages",
            modelId = "claude-3-7-sonnet-latest",
            streamingSupported = false
        )
        val res = AnthropicAdapter().complete(cfg, "ant-key", listOf(ChatTurn("user", "hi")))
        val recorded = server.takeRequest()
        assertEquals("ant-key", recorded.getHeader("x-api-key"))
        assertEquals("2023-06-01", recorded.getHeader("anthropic-version"))
        assertEquals("Claude OK", res.content)
    }

    @Test
    fun destructiveCommandDetectorFlagsRmRf() {
        assertTrue(AiCodingService.isPotentiallyDestructive("rm -rf /workspace/old"))
        assertFalse(AiCodingService.isPotentiallyDestructive("ls -la /home/forgelab"))
    }
}
