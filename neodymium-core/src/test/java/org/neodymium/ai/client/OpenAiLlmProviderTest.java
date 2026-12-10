/*
 * Neodymium AI — Dual-Licensed: GNU AGPLv3 + Commercial
 *
 * Copyright (c) 2026 Xceptance Software Technologies GmbH
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Alternatively, this program may be used under the terms of a commercial
 * license agreement provided by Xceptance Software Technologies GmbH.
 * For commercial licensing terms, please visit https://www.xceptance.com/
 * or contact support@xceptance.com.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.neodymium.ai.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.langchain4j.exception.RetriableException;
import dev.langchain4j.http.client.HttpClient;
import dev.langchain4j.http.client.HttpClientBuilder;
import dev.langchain4j.http.client.HttpMethod;
import dev.langchain4j.http.client.HttpRequest;
import dev.langchain4j.http.client.SuccessfulHttpResponse;
import dev.langchain4j.http.client.sse.ServerSentEventListener;
import dev.langchain4j.http.client.sse.ServerSentEventParser;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.openai.OpenAiTokenUsage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolDefinition;

/**
 * Hermetic unit and wire-protocol tests for {@link OpenAiLlmProvider}.
 * Validates role-scoped isolation, OpenAI/Mistral/Hetzner wire payload compatibility,
 * keyless self-hosted operation, custom headers, vision gating, tool-call ID normalization,
 * truncation recovery, token metadata extraction, and socket watchdog protection.
 *
 * @author AI-generated: Gemini 4 Carbon
 * @author Xceptance GmbH 2026
 */
public class OpenAiLlmProviderTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final List<String> MANAGED_PROPERTIES = List.of(
        "neodymium.ai.provider",
        "neodymium.ai.model",
        "neodymium.ai.apiKey",
        "neodymium.ai.baseUrl",
        "neodymium.ai.reasoningEffort",
        "neodymium.ai.thinkingLevel",
        "neodymium.ai.maxOutputTokens",
        "neodymium.ai.llm.watchdogBufferSeconds",
        "neodymium.ai.openai.apiKey",
        "neodymium.ai.openai.apiKeyRequired",
        "neodymium.ai.openai.model",
        "neodymium.ai.openai.baseUrl",
        "neodymium.ai.openai.vision",
        "neodymium.ai.openai.reasoningEffort",
        "neodymium.ai.openai.sendReasoningEffort",
        "neodymium.ai.openai.useMaxCompletionTokens",
        "neodymium.ai.openai.sendMaxTokens",
        "neodymium.ai.openai.sendTemperature",
        "neodymium.ai.openai.maxOutputTokens",
        "neodymium.ai.openai.maxOutputTokensCeiling",
        "neodymium.ai.openai.headers.X-Gateway-Key",
        "neodymium.ai.openai.headers.x-gateway-key",
        "neodymium.ai.openai.headers.X-Bad-Header",
        "neodymium.ai.openai.headers.X-Unresolved-Header",
        "neodymium.ai.openai.strictToolCallIds",
        "neodymium.ai.llm.maxRetries",
        "neodymium.ai.llm.initialRetryDelayMs",
        "neodymium.ai.linter.provider",
        "neodymium.ai.linter.model",
        "neodymium.ai.linter.baseUrl",
        "neodymium.ai.linter.apiKey",
        "neodymium.ai.linter.headers.X-Gateway-Key",
        "neodymium.ai.linter.sendTemperature",
        "neodymium.ai.linter.useMaxCompletionTokens",
        "neodymium.ai.vision.maxOutputTokens"
    );

    private String previousOpenAiKey;

    @BeforeEach
    public void setUp()
    {
        this.previousOpenAiKey = System.getProperty("neodymium.ai.openai.apiKey");
        clearManagedProperties();
    }

    @AfterEach
    public void tearDown()
    {
        clearManagedProperties();
        if (this.previousOpenAiKey != null)
        {
            System.setProperty("neodymium.ai.openai.apiKey", this.previousOpenAiKey);
        }
        AiConfiguration.resetInstance();
        ExecutionContext.setActiveContext(null);
    }

    private static void clearManagedProperties()
    {
        for (final String prop : MANAGED_PROPERTIES)
        {
            System.clearProperty(prop);
        }
        AiConfiguration.resetInstance();
    }

    @Test
    public void testCapabilitiesDeclarationAndVisionGating()
    {
        System.setProperty("neodymium.ai.openai.apiKey", "mock-openai-key");
        AiConfiguration.resetInstance();
        final OpenAiLlmProvider defaultProvider = new OpenAiLlmProvider();
        final Set<LlmCapability> defaultCaps = defaultProvider.getCapabilities();

        assertNotNull(defaultCaps, "Capabilities should not be null.");
        assertTrue(defaultCaps.contains(LlmCapability.TEXT_ONLY), "Should support TEXT_ONLY.");
        assertTrue(defaultCaps.contains(LlmCapability.VISION), "Should support VISION by default.");
        assertTrue(defaultCaps.contains(LlmCapability.VERIFICATION), "Should support VERIFICATION.");
        assertTrue(defaultCaps.contains(LlmCapability.LINTER), "Should support LINTER.");

        System.setProperty("neodymium.ai.openai.vision", "false");
        AiConfiguration.resetInstance();
        final OpenAiLlmProvider textOnlyProvider = new OpenAiLlmProvider();
        assertFalse(textOnlyProvider.getCapabilities().contains(LlmCapability.VISION),
            "VISION capability must be excluded when neodymium.ai.openai.vision=false.");
        assertTrue(textOnlyProvider.getCapabilities().contains(LlmCapability.TEXT_ONLY));
    }

    @Test
    public void testMissingApiKeyThrowsExceptionUnlessApiKeyRequiredFalse()
    {
        System.setProperty("neodymium.ai.openai.apiKey", "");
        System.setProperty("neodymium.ai.apiKey", "${GEMINI_API_KEY}");
        AiConfiguration.resetInstance();

        assertThrows(IllegalArgumentException.class, () ->
            new OpenAiLlmProvider(AiConfiguration.getInstance(), "global", env -> null, null, null),
            "Missing API key must throw IllegalArgumentException when apiKeyRequired=true.");

        // Also ensure GEMINI_API_KEY in environment never leaks into OpenAI provider
        System.setProperty("neodymium.ai.provider", "openai");
        AiConfiguration.resetInstance();
        assertThrows(IllegalArgumentException.class, () ->
            new OpenAiLlmProvider(
                AiConfiguration.getInstance(),
                "global",
                env -> "GEMINI_API_KEY".equals(env) ? "leaked-gemini-secret" : null,
                null,
                null
            ),
            "GEMINI_API_KEY must not satisfy OpenAiLlmProvider API key check.");

        // Keyless self-hosted endpoint works when apiKeyRequired=false
        System.setProperty("neodymium.ai.openai.apiKeyRequired", "false");
        System.setProperty("neodymium.ai.openai.baseUrl", "http://hetzner-vllm.internal:8000/v1");
        System.setProperty("neodymium.ai.openai.model", "gpm-instruct");
        AiConfiguration.resetInstance();

        final CapturingHttpClient http = new CapturingHttpClient();
        http.enqueueJson(chatCompletionJson("gpm-instruct", "Ready", "stop", 12, 4, 0, 0, null, null));

        final OpenAiLlmProvider keylessProvider = new OpenAiLlmProvider(
            AiConfiguration.getInstance(),
            "global",
            env -> null,
            null,
            http.asBuilder()
        );
        assertNull(keylessProvider.getResolvedApiKey());
        assertEquals("gpm-instruct", keylessProvider.getResolvedModelName());
        assertEquals("http://hetzner-vllm.internal:8000/v1", keylessProvider.getResolvedBaseUrl());
    }

    @Test
    public void testRoleIsolationPreventsGeminiModelAndKeyLeak()
    {
        System.setProperty("neodymium.ai.provider", "gemini");
        System.setProperty("neodymium.ai.model", "gemini-3.8-flash");
        System.setProperty("neodymium.ai.apiKey", "global-gemini-key");
        System.setProperty("neodymium.ai.linter.provider", "openai-compatible");
        System.setProperty("neodymium.ai.linter.baseUrl", "https://api.mistral.ai/v1");
        System.setProperty("neodymium.ai.linter.model", "mistral-large-latest");
        AiConfiguration.resetInstance();

        final OpenAiLlmProvider linterProvider = new OpenAiLlmProvider(
            AiConfiguration.getInstance(),
            "linter",
            env -> "OPENAI_API_KEY".equals(env) ? "mistral-compat-env-key" : null,
            null,
            null
        );

        assertEquals("https://api.mistral.ai/v1", linterProvider.getResolvedBaseUrl());
        assertEquals("mistral-large-latest", linterProvider.getResolvedModelName());
        assertEquals("mistral-compat-env-key", linterProvider.getResolvedApiKey());

        // Also verify shipped gemini-* model in ai.properties is ignored when switching global provider=openai
        System.setProperty("neodymium.ai.provider", "openai");
        System.setProperty("neodymium.ai.model", "gemini-3.8-flash");
        System.setProperty("neodymium.ai.openai.apiKey", "sk-openai");
        AiConfiguration.resetInstance();

        final OpenAiLlmProvider globalOpenAi = new OpenAiLlmProvider(
            AiConfiguration.getInstance(),
            "global",
            env -> null,
            null,
            null
        );
        assertEquals("gpt-4o", globalOpenAi.getResolvedModelName(),
            "Shipped gemini-* global model must not leak into non-Google OpenAI endpoint.");

        // Global Gemini thinkingLevel must NOT leak into a role-scoped OpenAI provider
        System.setProperty("neodymium.ai.provider", "gemini");
        System.setProperty("neodymium.ai.thinkingLevel", "HIGH");
        System.setProperty("neodymium.ai.linter.provider", "openai");
        System.setProperty("neodymium.ai.linter.apiKey", "sk-linter");
        AiConfiguration.resetInstance();

        final OpenAiLlmProvider isolatedEffortLinter = new OpenAiLlmProvider(
            AiConfiguration.getInstance(),
            "linter",
            env -> null,
            null,
            null
        );
        assertEquals(ReasoningEffort.OFF,
            isolatedEffortLinter.resolveEffectiveReasoningEffort(ReasoningEffort.HIGH, ResponseSchema.LINTER),
            "Global Gemini thinkingLevel must not leak into role-scoped OpenAiLlmProvider.");

        // Google's OpenAI-compatible endpoint accepts GEMINI_API_KEY
        System.clearProperty("neodymium.ai.linter.apiKey");
        System.clearProperty("neodymium.ai.apiKey");
        System.setProperty("neodymium.ai.provider", "openai");
        System.setProperty("neodymium.ai.openai.baseUrl", "https://generativelanguage.googleapis.com/v1beta/openai/");
        System.setProperty("neodymium.ai.model", "gemini-2.5-flash");
        System.clearProperty("neodymium.ai.openai.apiKey");
        AiConfiguration.resetInstance();

        final OpenAiLlmProvider googleCompat = new OpenAiLlmProvider(
            AiConfiguration.getInstance(),
            "global",
            env -> "GEMINI_API_KEY".equals(env) ? "gem-compat-secret" : null,
            null,
            null
        );
        assertEquals("gem-compat-secret", googleCompat.getResolvedApiKey());
        assertEquals("gemini-2.5-flash", googleCompat.getResolvedModelName());
    }

    @Test
    public void testNonTransientErrorOnPort5000IsNotFalselyRetriedAndHeadersDeduplicateCaseInsensitively()
    {
        System.setProperty("neodymium.ai.provider", "openai");
        System.setProperty("neodymium.ai.openai.baseUrl", "http://vllm.internal:5000/v1");
        System.setProperty("neodymium.ai.openai.apiKey", "sk-port-5000");
        System.setProperty("neodymium.ai.llm.maxRetries", "3");
        System.setProperty("neodymium.ai.llm.initialRetryDelayMs", "1");
        System.setProperty("neodymium.ai.openai.headers.x-gateway-key", "lower-provider");
        System.setProperty("neodymium.ai.linter.headers.X-Gateway-Key", "upper-role-override");
        System.setProperty("neodymium.ai.openai.headers.X-Unresolved-Header", "Bearer ${MISSING_ENV}");
        AiConfiguration.resetInstance();

        final int[] attempts = new int[] { 0 };
        final OpenAiLlmProvider failingProvider = new OpenAiLlmProvider(
            AiConfiguration.getInstance(),
            "linter",
            env -> null,
            (temp, timeout, schema, effort, maxTokens) -> new ChatModel()
            {
                @Override
                public ChatResponse chat(final ChatRequest request)
                {
                    attempts[0]++;
                    throw new IllegalArgumentException("HTTP 400 Bad Request: invalid parameter");
                }
            },
            null
        );

        final LlmRequest req = new LlmRequest("Sys", "User", List.of(), ResponseSchema.TEXT, 0.0, 10);
        final IOException thrown = assertThrows(IOException.class, () -> failingProvider.chat(req));
        assertEquals(1, attempts[0],
            "Port :5000 in baseUrl must not cause non-transient HTTP 400 errors to match '500' and retry.");
        assertTrue(thrown.getMessage().contains("http://vllm.internal:5000/v1"));

        final Map<String, String> headers = LangChain4jLlmSupport.resolveCustomHeaders(
            AiConfiguration.getInstance(),
            "linter",
            "openai",
            null
        );
        assertEquals(Map.of("X-Gateway-Key", "upper-role-override"), headers,
            "Role header must replace provider header case-insensitively and skip embedded unresolved placeholders.");
    }

    @Test
    public void testDefaultWirePayloadOmitsReasoningEffortSanitizesToolsAndNormalizesToolIds() throws Exception
    {
        System.setProperty("neodymium.ai.provider", "openai");
        System.setProperty("neodymium.ai.openai.baseUrl", "https://api.mistral.ai/v1");
        System.setProperty("neodymium.ai.openai.model", "mistral-large-latest");
        System.setProperty("neodymium.ai.openai.apiKey", "mistral-secret");
        System.setProperty("neodymium.ai.openai.headers.X-Gateway-Key", "hetzner-gw-1");
        System.setProperty("neodymium.ai.openai.headers.X-Bad-Header", "bad\r\nvalue");
        AiConfiguration.resetInstance();

        final CapturingHttpClient http = new CapturingHttpClient();
        // Return a tool call without an ID to verify 9-char alphanumeric fallback ID generation
        http.enqueueJson(chatCompletionJson(
            "mistral-large-latest",
            "",
            "tool_calls",
            100,
            25,
            40,
            0,
            "Thinking trace from model",
            "[{\"type\":\"function\",\"function\":{\"name\":\"click_element\",\"arguments\":\"{\\\"selector\\\":\\\"#login\\\"}\"}}]"
        ));

        final OpenAiLlmProvider provider = new OpenAiLlmProvider(
            AiConfiguration.getInstance(),
            "execution",
            env -> null,
            null,
            http.asBuilder()
        );

        // Build tool definition with an array lacking "items" to test schema sanitization
        final ObjectNode paramsSchema = MAPPER.createObjectNode();
        paramsSchema.put("type", "object");
        final ObjectNode props = paramsSchema.putObject("properties");
        props.putObject("tags").put("type", "array");
        final ToolDefinition toolDef = new ToolDefinition("click_element", "Clicks target", paramsSchema);

        // Include multi-turn history with 36-char synthetic UUID toolCallId (as produced by Action/AgentToolLoopStep)
        // to test paired 9-char alphanumeric wire ID normalization for Mistral compatibility
        final String syntheticUuid = "550e8400-e29b-41d4-a716-446655440000";
        final ObjectNode prevArgs = MAPPER.createObjectNode().put("selector", "#open");
        final List<ChatMessage> messages = List.of(
            ChatMessage.system("System prompt"),
            ChatMessage.user("Open menu"),
            ChatMessage.assistant(List.of(new ToolCall(syntheticUuid, "open_menu", prevArgs))),
            ChatMessage.tool(syntheticUuid, "open_menu", "{\"ok\":true}"),
            ChatMessage.user("Now click login")
        );

        final LlmRequest request = new LlmRequest(
            messages,
            List.of(toolDef),
            List.of(),
            ResponseSchema.ACTIONS,
            0.0,
            30,
            ReasoningEffort.HIGH
        );

        final LlmResponse response = provider.chat(request);

        assertEquals(1, http.requests.size());
        final HttpRequest sent = http.requests.get(0);
        assertTrue(sent.url().startsWith("https://api.mistral.ai/v1/chat/completions"));
        assertEquals(List.of("hetzner-gw-1"), sent.headers().get("X-Gateway-Key"));
        assertNull(sent.headers().get("X-Bad-Header"), "Headers containing CR/LF must be rejected.");

        final JsonNode body = MAPPER.readTree(sent.body());
        assertEquals("mistral-large-latest", body.path("model").asText());
        assertFalse(body.has("reasoning_effort"),
            "reasoning_effort must be omitted by default for OpenAI-compatible endpoints.");
        assertTrue(body.has("max_tokens"), "max_tokens should be sent by default.");
        assertFalse(body.has("max_completion_tokens"));

        // Verify array schema sanitization added "items": {"type": "string"}
        final JsonNode itemsNode = body.at("/tools/0/function/parameters/properties/tags/items");
        assertEquals("string", itemsNode.path("type").asText(), "Array schema without items must be sanitized.");

        // Verify historical assistant tool_call id and tool message tool_call_id match and are 9-char alphanumeric
        final String assistantHistoryCallId = body.at("/messages/2/tool_calls/0/id").asText();
        final String toolResultHistoryCallId = body.at("/messages/3/tool_call_id").asText();
        assertEquals(assistantHistoryCallId, toolResultHistoryCallId);
        assertTrue(assistantHistoryCallId.matches("^[a-zA-Z0-9]{9}$"),
            "Fallback tool_call_id must be 9-char alphanumeric for Mistral compatibility, got: " + assistantHistoryCallId);

        // Verify response mapping: 9-char alphanumeric callId, cached tokens, thinking text
        assertEquals(1, response.toolCalls().size());
        assertTrue(response.toolCalls().get(0).callId().matches("^[a-zA-Z0-9]{9}$"));
        assertEquals("#login", response.toolCalls().get(0).arguments().path("selector").asText());
        assertEquals(40, response.tokenUsage().cachedTokenCount());
        assertEquals("Thinking trace from model", response.thinking());
    }

    @Test
    public void testOptInReasoningEffortMaxCompletionTokensOmittedTemperatureKeylessAndVisionDisabled() throws Exception
    {
        System.setProperty("neodymium.ai.provider", "openai");
        System.setProperty("neodymium.ai.openai.baseUrl", "http://hetzner-gpu.local:8080/v1");
        System.setProperty("neodymium.ai.openai.model", "o3-mini");
        System.setProperty("neodymium.ai.openai.apiKeyRequired", "false");
        System.setProperty("neodymium.ai.openai.reasoningEffort", "medium");
        System.setProperty("neodymium.ai.openai.useMaxCompletionTokens", "true");
        System.setProperty("neodymium.ai.openai.sendTemperature", "false");
        System.setProperty("neodymium.ai.openai.vision", "false");
        AiConfiguration.resetInstance();

        final CapturingHttpClient http = new CapturingHttpClient();
        http.enqueueJson(chatCompletionJson("o3-mini", "Verified", "stop", 50, 15, 0, 5, null, null));

        final OpenAiLlmProvider provider = new OpenAiLlmProvider(
            AiConfiguration.getInstance(),
            "global",
            env -> null,
            null,
            http.asBuilder()
        );

        final String pngBase64 = Base64.getEncoder().encodeToString(new byte[] { 1, 2, 3, 4 });
        final String logBase64 = Base64.getEncoder().encodeToString("console error line".getBytes(StandardCharsets.UTF_8));
        final LlmRequest request = new LlmRequest(
            "System",
            "Check page",
            List.of(
                new SutAttachment("image/png", "screen.png", pngBase64),
                new SutAttachment("text/plain", "console.log", logBase64)
            ),
            ResponseSchema.ASSERTION,
            0.0,
            30
        );

        final LlmResponse response = provider.chat(request);
        assertEquals("Verified", response.content());

        final HttpRequest sent = http.requests.get(0);
        assertNull(sent.headers().get("Authorization"),
            "Keyless endpoint must not send an Authorization header.");

        final JsonNode body = MAPPER.readTree(sent.body());
        assertEquals("medium", body.path("reasoning_effort").asText());
        assertTrue(body.has("max_completion_tokens"), "max_completion_tokens must be sent when enabled.");
        assertFalse(body.has("max_tokens"), "max_tokens must be omitted when useMaxCompletionTokens=true.");
        assertFalse(body.has("temperature"), "temperature must be omitted when sendTemperature=false.");
        assertFalse(sent.body().contains("image_url"), "Image attachments must be omitted when vision=false.");
        assertTrue(sent.body().contains("console error line"), "Text attachments must still be included when vision=false.");
    }

    @Test
    public void testTruncationRecoveryDoublesMaxTokensStepsDownReasoningAndCombinesUsage() throws Exception
    {
        System.setProperty("neodymium.ai.openai.apiKey", "sk-test");
        System.setProperty("neodymium.ai.openai.model", "gpt-4o");
        System.setProperty("neodymium.ai.openai.maxOutputTokens", "1024");
        System.setProperty("neodymium.ai.openai.maxOutputTokensCeiling", "4096");
        System.setProperty("neodymium.ai.openai.reasoningEffort", "high");
        AiConfiguration.resetInstance();

        final CapturingHttpClient http = new CapturingHttpClient();
        // First attempt truncates with reasoning-dominated output (600 reasoning tokens >= 1024 / 2)
        http.enqueueJson(chatCompletionJson("gpt-4o", "{\"partial\":", "length", 200, 1024, 50, 600, null, null));
        // Second attempt succeeds with doubled max_tokens=2048 and stepped-down reasoning_effort=medium
        http.enqueueJson(chatCompletionJson("gpt-4o", "{\"status\":\"ok\"}", "stop", 200, 120, 50, 40, null, null));

        final OpenAiLlmProvider provider = new OpenAiLlmProvider(
            AiConfiguration.getInstance(),
            "global",
            env -> null,
            null,
            http.asBuilder()
        );

        final LlmRequest request = new LlmRequest("Sys", "Run", List.of(), ResponseSchema.TEXT, 0.0, 30);
        final LlmResponse response = provider.chat(request);

        assertEquals(2, http.requests.size(), "Truncated response must trigger one recovery retry.");
        final JsonNode firstBody = MAPPER.readTree(http.requests.get(0).body());
        final JsonNode secondBody = MAPPER.readTree(http.requests.get(1).body());

        assertEquals(1024, firstBody.path("max_tokens").asInt());
        assertEquals("high", firstBody.path("reasoning_effort").asText());
        assertEquals(2048, secondBody.path("max_tokens").asInt());
        assertEquals("medium", secondBody.path("reasoning_effort").asText());

        assertFalse(response.isTruncated());
        assertEquals("{\"status\":\"ok\"}", response.content());
        assertEquals(400, response.tokenUsage().inputTokenCount());
        assertEquals(1144, response.tokenUsage().outputTokenCount());
        assertEquals(100, response.tokenUsage().cachedTokenCount());
    }

    @Test
    public void testTokenMetadataExtractionAndWatchdogTimeout()
    {
        System.setProperty("neodymium.ai.openai.apiKey", "sk-test");
        System.setProperty("neodymium.ai.llm.watchdogBufferSeconds", "0");
        AiConfiguration.resetInstance();

        final OpenAiLlmProvider provider = new OpenAiLlmProvider();
        final OpenAiTokenUsage richUsage = OpenAiTokenUsage.builder()
            .inputTokenCount(500)
            .outputTokenCount(200)
            .totalTokenCount(700)
            .inputTokensDetails(OpenAiTokenUsage.InputTokensDetails.builder().cachedTokens(125).build())
            .outputTokensDetails(OpenAiTokenUsage.OutputTokensDetails.builder().reasoningTokens(80).build())
            .build();
        assertEquals(125, provider.extractCachedTokens(richUsage));
        assertEquals(80, provider.extractReasoningTokens(richUsage));
        assertEquals(0, provider.extractCachedTokens(null));
        assertEquals(-1, provider.extractReasoningTokens(null));

        final CompletableFuture<SuccessfulHttpResponse> stalledFuture = new CompletableFuture<>();
        final HttpClient stalledDelegate = new HttpClient()
        {
            @Override
            public SuccessfulHttpResponse execute(final HttpRequest request)
            {
                throw new UnsupportedOperationException();
            }

            @Override
            public CompletableFuture<SuccessfulHttpResponse> executeAsync(final HttpRequest request)
            {
                return stalledFuture;
            }

            @Override
            public void execute(final HttpRequest request, final ServerSentEventListener listener)
            {
            }

            @Override
            public void execute(final HttpRequest request, final ServerSentEventParser parser, final ServerSentEventListener listener)
            {
            }
        };

        final HttpClientBuilder mockBuilder = new SimpleHttpClientBuilder(stalledDelegate);
        final HttpClient watchdogClient = provider.createDecoratedHttpClientBuilder(Duration.ofMillis(80), mockBuilder)
            .readTimeout(Duration.ofMillis(80))
            .build();

        final HttpRequest dummyReq = HttpRequest.builder()
            .method(HttpMethod.POST)
            .url("https://api.openai.com/v1/chat/completions")
            .body("{}")
            .build();

        final RetriableException ex = assertThrows(RetriableException.class, () -> watchdogClient.execute(dummyReq));
        assertTrue(ex.getMessage().contains("socket watchdog triggered"));
        assertTrue(stalledFuture.isCancelled());
    }

    @Test
    public void testDirectRoleBooleanOptionsMaxTokensAndDomainHostValidation() throws Exception
    {
        assertTrue(LangChain4jLlmSupport.urlMatchesDomain("https://api.mistral.ai/v1", "mistral.ai"));
        assertFalse(LangChain4jLlmSupport.urlMatchesDomain("https://mistral.ai.evil.example/v1", "mistral.ai"));
        assertFalse(LangChain4jLlmSupport.urlMatchesDomain("https://evil.example/v1?ref=googleapis.com", "googleapis.com"));

        System.setProperty("neodymium.ai.linter.provider", "openai");
        System.setProperty("neodymium.ai.linter.apiKey", "sk-linter");
        System.setProperty("neodymium.ai.linter.model", "o3-mini");
        System.setProperty("neodymium.ai.linter.sendTemperature", "false");
        System.setProperty("neodymium.ai.linter.useMaxCompletionTokens", "true");
        System.setProperty("neodymium.ai.vision.maxOutputTokens", "3072");
        AiConfiguration.resetInstance();

        final CapturingHttpClient linterHttp = new CapturingHttpClient();
        linterHttp.enqueueJson(chatCompletionJson("o3-mini", "{\"valid\":true}", "stop", 50, 20, 0, 0, null, null));
        final OpenAiLlmProvider linterProvider = new OpenAiLlmProvider(
            AiConfiguration.getInstance(),
            "linter",
            env -> null,
            null,
            linterHttp.asBuilder()
        );
        linterProvider.chat(new LlmRequest("Sys", "Lint", List.of(), ResponseSchema.LINTER, 0.2, 30));

        final JsonNode linterBody = MAPPER.readTree(linterHttp.requests.get(0).body());
        assertFalse(linterBody.has("temperature"), "Direct role neodymium.ai.linter.sendTemperature=false must be honored.");
        assertTrue(linterBody.has("max_completion_tokens"), "Direct role neodymium.ai.linter.useMaxCompletionTokens=true must be honored.");

        final CapturingHttpClient visionHttp = new CapturingHttpClient();
        visionHttp.enqueueJson(chatCompletionJson("gpt-4o", "ok", "stop", 50, 10, 0, 0, null, null));
        final OpenAiLlmProvider visionProvider = new OpenAiLlmProvider(
            AiConfiguration.getInstance(),
            "vision",
            env -> "OPENAI_API_KEY".equals(env) ? "sk-vision" : null,
            null,
            visionHttp.asBuilder()
        );
        visionProvider.chat(new LlmRequest("Sys", "Inspect", List.of(), ResponseSchema.ACTIONS, 0.0, 30));

        final JsonNode visionBody = MAPPER.readTree(visionHttp.requests.get(0).body());
        assertEquals(3072, visionBody.path("max_tokens").asInt(),
            "Role-scoped neodymium.ai.vision.maxOutputTokens must override schema default.");

        // Truncated tool call with blank tool name recovers on retry, and JSON "null" arguments coalesce to {}
        final CapturingHttpClient truncToolHttp = new CapturingHttpClient();
        truncToolHttp.enqueueJson(chatCompletionJson(
            "gpt-4o",
            null,
            "length",
            80,
            1024,
            0,
            0,
            null,
            "[{\"id\":\"call_part\",\"type\":\"function\",\"function\":{\"name\":\"\",\"arguments\":\"\"}}]"
        ));
        truncToolHttp.enqueueJson(chatCompletionJson(
            "gpt-4o",
            null,
            "tool_calls",
            80,
            25,
            0,
            0,
            null,
            "[{\"id\":\"call_ok\",\"type\":\"function\",\"function\":{\"name\":\"refresh\",\"arguments\":\"null\"}}]"
        ));
        final OpenAiLlmProvider truncToolProvider = new OpenAiLlmProvider(
            AiConfiguration.getInstance(),
            "global",
            env -> "OPENAI_API_KEY".equals(env) ? "sk-trunc" : null,
            null,
            truncToolHttp.asBuilder()
        );
        final LlmResponse recoveredToolResp = truncToolProvider.chat(
            new LlmRequest("Sys", "Refresh page", List.of(), ResponseSchema.TEXT, 0.0, 30)
        );
        assertEquals(2, truncToolHttp.requests.size(),
            "Truncated tool call with blank function.name must trigger recovery retry instead of throwing.");
        assertEquals(1, recoveredToolResp.toolCalls().size());
        assertEquals("refresh", recoveredToolResp.toolCalls().get(0).toolName());
        assertTrue(recoveredToolResp.toolCalls().get(0).arguments().isObject(),
            "JSON 'null' tool arguments must coalesce to an empty ObjectNode.");
    }

    private static String chatCompletionJson(
        final String model,
        final String content,
        final String finishReason,
        final int promptTokens,
        final int completionTokens,
        final int cachedTokens,
        final int reasoningTokens,
        final String reasoningContent,
        final String rawToolCallsJsonArray
    )
    {
        final ObjectNode root = MAPPER.createObjectNode();
        root.put("id", "chatcmpl-test");
        root.put("object", "chat.completion");
        root.put("created", 1700000000L);
        root.put("model", model);

        final ObjectNode choice = root.putArray("choices").addObject();
        choice.put("index", 0);
        choice.put("finish_reason", finishReason);

        final ObjectNode message = choice.putObject("message");
        message.put("role", "assistant");
        if (content != null)
        {
            message.put("content", content);
        }
        if (reasoningContent != null)
        {
            message.put("reasoning_content", reasoningContent);
        }
        if (rawToolCallsJsonArray != null)
        {
            try
            {
                message.set("tool_calls", MAPPER.readTree(rawToolCallsJsonArray));
            }
            catch (final Exception e)
            {
                throw new RuntimeException(e);
            }
        }

        final ObjectNode usage = root.putObject("usage");
        usage.put("prompt_tokens", promptTokens);
        usage.put("completion_tokens", completionTokens);
        usage.put("total_tokens", promptTokens + completionTokens);
        usage.putObject("prompt_tokens_details").put("cached_tokens", cachedTokens);
        usage.putObject("completion_tokens_details").put("reasoning_tokens", reasoningTokens);

        return root.toString();
    }

    private static final class SimpleHttpClientBuilder implements HttpClientBuilder
    {
        private final HttpClient client;
        private Duration connectTimeout;
        private Duration readTimeout;

        SimpleHttpClientBuilder(final HttpClient client)
        {
            this.client = client;
        }

        @Override
        public Duration connectTimeout()
        {
            return this.connectTimeout;
        }

        @Override
        public HttpClientBuilder connectTimeout(final Duration timeout)
        {
            this.connectTimeout = timeout;
            return this;
        }

        @Override
        public Duration readTimeout()
        {
            return this.readTimeout;
        }

        @Override
        public HttpClientBuilder readTimeout(final Duration timeout)
        {
            this.readTimeout = timeout;
            return this;
        }

        @Override
        public HttpClient build()
        {
            return this.client;
        }
    }

    private static final class CapturingHttpClient implements HttpClient
    {
        final List<HttpRequest> requests = new ArrayList<>();
        private final Queue<String> responseBodies = new ConcurrentLinkedQueue<>();

        void enqueueJson(final String json)
        {
            this.responseBodies.add(json);
        }

        HttpClientBuilder asBuilder()
        {
            return new SimpleHttpClientBuilder(this);
        }

        @Override
        public SuccessfulHttpResponse execute(final HttpRequest request)
        {
            return executeAsync(request).join();
        }

        @Override
        public CompletableFuture<SuccessfulHttpResponse> executeAsync(final HttpRequest request)
        {
            this.requests.add(request);
            final String body = this.responseBodies.poll();
            final SuccessfulHttpResponse response = SuccessfulHttpResponse.builder()
                .statusCode(200)
                .headers(Map.of("Content-Type", List.of("application/json")))
                .body(body != null ? body : "{}")
                .build();
            return CompletableFuture.completedFuture(response);
        }

        @Override
        public void execute(final HttpRequest request, final ServerSentEventListener listener)
        {
        }

        @Override
        public void execute(final HttpRequest request, final ServerSentEventParser parser, final ServerSentEventListener listener)
        {
        }
    }
}
