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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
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
import dev.langchain4j.model.googleai.GoogleAiGeminiTokenUsage;
import dev.langchain4j.model.output.FinishReason;
import dev.langchain4j.model.output.TokenUsage;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;


/**
 * Unit tests for {@link GeminiLlmProvider}.
 * Validates constructor validation, system property resolution, and capability set declarations.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public class GeminiLlmProviderTest
{
    private String previousKey;

    @BeforeEach
    public void setUp()
    {
        this.previousKey = System.getProperty("neodymium.ai.gemini.apiKey");
    }

    @AfterEach
    public void tearDown()
    {
        if (this.previousKey != null)
        {
            System.setProperty("neodymium.ai.gemini.apiKey", this.previousKey);
        }
        else
        {
            System.clearProperty("neodymium.ai.gemini.apiKey");
        }
        System.clearProperty("neodymium.ai.maxOutputTokens");
        System.clearProperty("neodymium.ai.linter.maxOutputTokens");
        System.clearProperty("neodymium.ai.assertion.maxOutputTokens");
        AiConfiguration.resetInstance();
        ExecutionContext.setActiveContext(null);
    }

    @Test
    public void testCapabilitiesDeclaration()
    {
        System.setProperty("neodymium.ai.gemini.apiKey", "mock-gemini-key");
        final GeminiLlmProvider provider = new GeminiLlmProvider();
        final Set<LlmCapability> capabilities = provider.getCapabilities();

        assertNotNull(capabilities, "Capabilities should not be null.");
        assertTrue(capabilities.contains(LlmCapability.TEXT_ONLY), "Should support TEXT_ONLY.");
        assertTrue(capabilities.contains(LlmCapability.VISION), "Should support VISION.");
        assertTrue(capabilities.contains(LlmCapability.VERIFICATION), "Should support VERIFICATION.");
        assertTrue(capabilities.contains(LlmCapability.LINTER), "Should support LINTER.");
    }

    @Test
    public void testMissingApiKeyThrowsException()
    {
        System.setProperty("neodymium.ai.gemini.apiKey", "");
        System.setProperty("neodymium.ai.apiKey", "");
        AiConfiguration.resetInstance();
        final String envKey = System.getenv("GEMINI_API_KEY");
        if (envKey == null || envKey.isBlank())
        {
            assertThrows(IllegalArgumentException.class, () -> {
                new GeminiLlmProvider();
            }, "Missing API key should throw IllegalArgumentException.");
        }
    }

    @Test
    public void testIncludeThoughtsConfiguration()
    {
        System.setProperty("neodymium.ai.gemini.apiKey", "mock-gemini-key");
        try
        {
            System.setProperty("neodymium.ai.gemini.includeThoughts", "true");
            AiConfiguration.resetInstance();
            assertTrue(AiConfiguration.getInstance().isIncludeThoughts(), "isIncludeThoughts should be true when configured.");
            final GeminiLlmProvider providerWithThoughts = new GeminiLlmProvider();
            assertNotNull(providerWithThoughts, "Provider should initialize with includeThoughts=true.");
        }
        finally
        {
            System.clearProperty("neodymium.ai.gemini.includeThoughts");
            AiConfiguration.resetInstance();
        }
    }

    @Test
    public void testRepairThoughtSignaturesPropagatesTurnSignatureToParallelCalls() throws Exception
    {
        final String requestJson = """
            {
              "contents": [
                {
                  "role": "model",
                  "parts": [
                    {
                      "functionCall": {
                        "name": "browser_query_dom",
                        "args": {"selector": "#test"}
                      },
                      "thoughtSignature": "valid_signature_123"
                    },
                    {
                      "functionCall": {
                        "name": "browser_scroll",
                        "args": {"direction": "down"}
                      }
                    },
                    {
                      "functionCall": {
                        "name": "browser_click",
                        "args": {"target": "btn"}
                      }
                    }
                  ]
                }
              ]
            }
            """;

        final HttpRequest request = HttpRequest.builder()
            .method(HttpMethod.POST)
            .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5:generateContent")
            .body(requestJson)
            .build();

        final HttpRequest repaired = GeminiLlmProvider.repairThoughtSignatures(request);
        assertNotNull(repaired);
        assertNotNull(repaired.body());

        final ObjectMapper mapper = new ObjectMapper();
        final JsonNode root = mapper.readTree(repaired.body());
        final JsonNode parts = root.get("contents").get(0).get("parts");

        assertEquals("valid_signature_123", parts.get(0).get("thoughtSignature").asText());
        assertEquals("valid_signature_123", parts.get(1).get("thoughtSignature").asText(),
            "Sibling tool call at index 1 must inherit the turn's thoughtSignature.");
        assertEquals("valid_signature_123", parts.get(2).get("thoughtSignature").asText(),
            "Sibling tool call at index 2 (parallel call) must inherit the turn's thoughtSignature.");
    }

    @Test
    public void testRepairThoughtSignaturesInjectsSentinelWhenNoSignaturePresent() throws Exception
    {
        final String requestJson = """
            {
              "contents": [
                {
                  "role": "model",
                  "parts": [
                    {
                      "functionCall": {
                        "name": "browser_click",
                        "args": {"target": "btn"}
                      }
                    }
                  ]
                }
              ]
            }
            """;

        final HttpRequest request = HttpRequest.builder()
            .method(HttpMethod.POST)
            .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5:generateContent")
            .body(requestJson)
            .build();

        final HttpRequest repaired = GeminiLlmProvider.repairThoughtSignatures(request);
        assertNotNull(repaired);

        final ObjectMapper mapper = new ObjectMapper();
        final JsonNode root = mapper.readTree(repaired.body());
        final JsonNode parts = root.get("contents").get(0).get("parts");

        assertEquals("skip_thought_signature_validator", parts.get(0).get("thoughtSignature").asText(),
            "Missing signature must fallback to Google's skip_thought_signature_validator sentinel.");
    }

    @Test
    public void testRepairThoughtSignaturesIgnoresNonFunctionCallRequests()
    {
        final String requestJson = """
            {
              "contents": [
                {
                  "role": "user",
                  "parts": [
                    {"text": "Hello world"}
                  ]
                }
              ]
            }
            """;

        final HttpRequest request = HttpRequest.builder()
            .method(HttpMethod.POST)
            .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5:generateContent")
            .body(requestJson)
            .build();

        final HttpRequest repaired = GeminiLlmProvider.repairThoughtSignatures(request);
        assertSame(request, repaired, "Non-functionCall requests should be returned unmodified without overhead.");
    }

    @Test
    public void testExtractCachedTokens()
    {
        System.setProperty("neodymium.ai.gemini.apiKey", "mock-gemini-key");
        final GeminiLlmProvider provider = new GeminiLlmProvider();

        // 1. Null usage returns 0
        assertEquals(0, provider.extractCachedTokens(null), "Null token usage must return 0 cached tokens.");

        // 2. GoogleAiGeminiTokenUsage with cached tokens returns expected count
        final GoogleAiGeminiTokenUsage usageWithCache = GoogleAiGeminiTokenUsage.builder()
            .inputTokenCount(100)
            .outputTokenCount(50)
            .totalTokenCount(150)
            .cachedContentTokenCount(75)
            .build();
        assertEquals(75, provider.extractCachedTokens(usageWithCache),
            "GoogleAiGeminiTokenUsage with cached content should return exact cached count.");

        // 3. GoogleAiGeminiTokenUsage with null cached tokens returns 0
        final GoogleAiGeminiTokenUsage usageWithoutCache = GoogleAiGeminiTokenUsage.builder()
            .inputTokenCount(100)
            .outputTokenCount(50)
            .totalTokenCount(150)
            .cachedContentTokenCount(null)
            .build();
        assertEquals(0, provider.extractCachedTokens(usageWithoutCache),
            "GoogleAiGeminiTokenUsage with null cached content should return 0.");

        // 4. Standard LangChain4j TokenUsage without cached count returns 0
        final TokenUsage standardUsage = new TokenUsage(100, 50, 150);
        assertEquals(0, provider.extractCachedTokens(standardUsage),
            "Standard TokenUsage without cachedContentTokenCount should return 0.");
    }

    @Test
    public void testWatchdogTimeoutAbortsStalledSocket()
    {
        System.setProperty("neodymium.ai.gemini.apiKey", "mock-gemini-key");
        System.setProperty("neodymium.ai.llm.watchdogBufferSeconds", "0");
        AiConfiguration.resetInstance();
        try
        {
            final GeminiLlmProvider provider = new GeminiLlmProvider();
            final CompletableFuture<SuccessfulHttpResponse> stalledFuture = new CompletableFuture<>();

            final HttpClient mockDelegate = new HttpClient()
            {
                @Override
                public SuccessfulHttpResponse execute(final HttpRequest request)
                {
                    throw new UnsupportedOperationException("Synchronous execute should not be called by watchdog");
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

            final HttpClientBuilder mockDelegateBuilder = new HttpClientBuilder()
            {
                private Duration readTimeout;
                private Duration connectTimeout;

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
                    return mockDelegate;
                }
            };

            // Configure small 100ms timeout
            final HttpClient decoratedClient = provider.createDecoratedHttpClientBuilder(Duration.ofMillis(100), mockDelegateBuilder)
                .readTimeout(Duration.ofMillis(100))
                .build();

            final HttpRequest dummyRequest = HttpRequest.builder()
                .method(HttpMethod.POST)
                .url("https://generativelanguage.googleapis.com/v1beta/test")
                .body("{}")
                .build();

            final RetriableException thrown = assertThrows(RetriableException.class, () ->
            {
                decoratedClient.execute(dummyRequest);
            });

            assertTrue(thrown.getMessage().contains("socket watchdog triggered"),
                "Exception message must indicate socket watchdog triggered.");
            assertTrue(stalledFuture.isCancelled(),
                "Stalled underlying future must be forcibly cancelled upon watchdog timeout.");
        }
        finally
        {
            System.clearProperty("neodymium.ai.llm.watchdogBufferSeconds");
            AiConfiguration.resetInstance();
        }
    }

    @Test
    public void testAsyncWatchdogTimeoutAbortsStalledSocket()
    {
        System.setProperty("neodymium.ai.gemini.apiKey", "mock-gemini-key");
        System.setProperty("neodymium.ai.llm.watchdogBufferSeconds", "0");
        AiConfiguration.resetInstance();
        try
        {
            final GeminiLlmProvider provider = new GeminiLlmProvider();
            final CompletableFuture<SuccessfulHttpResponse> stalledFuture = new CompletableFuture<>();

            final HttpClient mockDelegate = new HttpClient()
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

            final HttpClientBuilder mockDelegateBuilder = new HttpClientBuilder()
            {
                private Duration readTimeout;
                private Duration connectTimeout;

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
                    return mockDelegate;
                }
            };

            final HttpClient decoratedClient = provider.createDecoratedHttpClientBuilder(Duration.ofMillis(100), mockDelegateBuilder)
                .readTimeout(Duration.ofMillis(100))
                .build();

            final HttpRequest dummyRequest = HttpRequest.builder()
                .method(HttpMethod.POST)
                .url("https://generativelanguage.googleapis.com/v1beta/test")
                .body("{}")
                .build();

            final CompletableFuture<SuccessfulHttpResponse> asyncFuture = decoratedClient.executeAsync(dummyRequest);

            final ExecutionException ee = assertThrows(ExecutionException.class, () ->
            {
                asyncFuture.get(500, TimeUnit.MILLISECONDS);
            });

            assertInstanceOf(TimeoutException.class, ee.getCause(),
                "Async future must fail exceptionally with TimeoutException.");
            assertTrue(stalledFuture.isCancelled(),
                "Underlying stalled socket future must be cancelled on async watchdog timeout.");
        }
        finally
        {
            System.clearProperty("neodymium.ai.llm.watchdogBufferSeconds");
            AiConfiguration.resetInstance();
        }
    }

    @Test
    public void testWatchdogSuccessfulExecutionWithinDeadline()
    {
        System.setProperty("neodymium.ai.gemini.apiKey", "mock-gemini-key");
        final GeminiLlmProvider provider = new GeminiLlmProvider();

        final SuccessfulHttpResponse expectedResponse = SuccessfulHttpResponse.builder()
            .statusCode(200)
            .body("{}".getBytes())
            .build();

        final HttpClient mockDelegate = new HttpClient()
        {
            @Override
            public SuccessfulHttpResponse execute(final HttpRequest request)
            {
                return expectedResponse;
            }

            @Override
            public CompletableFuture<SuccessfulHttpResponse> executeAsync(final HttpRequest request)
            {
                return CompletableFuture.completedFuture(expectedResponse);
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

        final HttpClientBuilder mockDelegateBuilder = new HttpClientBuilder()
        {
            @Override
            public Duration connectTimeout()
            {
                return Duration.ofSeconds(5);
            }

            @Override
            public HttpClientBuilder connectTimeout(final Duration timeout)
            {
                return this;
            }

            @Override
            public Duration readTimeout()
            {
                return Duration.ofSeconds(5);
            }

            @Override
            public HttpClientBuilder readTimeout(final Duration timeout)
            {
                return this;
            }

            @Override
            public HttpClient build()
            {
                return mockDelegate;
            }
        };

        final HttpClient decoratedClient = provider.createDecoratedHttpClientBuilder(Duration.ofSeconds(10), mockDelegateBuilder)
            .build();

        final HttpRequest dummyRequest = HttpRequest.builder()
            .method(HttpMethod.POST)
            .url("https://generativelanguage.googleapis.com/v1beta/test")
            .body("{}")
            .build();

        final SuccessfulHttpResponse response = decoratedClient.execute(dummyRequest);
        assertSame(expectedResponse, response, "Response must match expected on successful execution.");
    }

    @Test
    public void testExtractThoughtsTokens()
    {
        System.setProperty("neodymium.ai.gemini.apiKey", "mock-gemini-key");
        final GeminiLlmProvider provider = new GeminiLlmProvider();

        assertEquals(-1, provider.extractThoughtsTokens(null));

        final GoogleAiGeminiTokenUsage withThoughts = GoogleAiGeminiTokenUsage.builder()
            .inputTokenCount(100)
            .outputTokenCount(50)
            .totalTokenCount(7950)
            .thoughtsTokenCount(7800)
            .build();
        assertEquals(7800, provider.extractThoughtsTokens(withThoughts));

        final GoogleAiGeminiTokenUsage withoutThoughts = GoogleAiGeminiTokenUsage.builder()
            .inputTokenCount(100)
            .outputTokenCount(50)
            .totalTokenCount(150)
            .thoughtsTokenCount(null)
            .build();
        assertEquals(-1, provider.extractThoughtsTokens(withoutThoughts));

        final TokenUsage standardUsage = new TokenUsage(100, 50, 150);
        assertEquals(-1, provider.extractThoughtsTokens(standardUsage));
    }

    @Test
    public void testMaxOutputTokensOverridesPropagatedToModelFactory() throws Exception
    {
        System.setProperty("neodymium.ai.linter.maxOutputTokens", "20000");
        System.setProperty("neodymium.ai.maxOutputTokens", "12000");
        AiConfiguration.resetInstance();
        ExecutionContext.setActiveContext(new ExecutionContext(new SessionData()));

        final List<Integer> recordedMaxTokens = new ArrayList<>();
        final GeminiLlmProvider provider = new GeminiLlmProvider(
            AiConfiguration.getInstance(),
            "gemini-3.8-flash",
            (temp, timeout, schema, effort, maxOutputTokens) -> {
                recordedMaxTokens.add(maxOutputTokens);
                return new ChatModel()
                {
                    @Override
                    public ChatResponse chat(final ChatRequest request)
                    {
                        return ChatResponse.builder()
                            .aiMessage(AiMessage.from("{\"findings\":[]}"))
                            .finishReason(FinishReason.STOP)
                            .tokenUsage(new TokenUsage(50, 10, 60))
                            .build();
                    }
                };
            }
        );

        final LlmResponse linterResp = provider.chat(new LlmRequest("sys", "usr", List.of(), ResponseSchema.LINTER, 0.0, 30));
        assertFalse(linterResp.isTruncated());
        assertEquals("STOP", linterResp.finishReason());

        final LlmResponse judgeResp = provider.chat(new LlmRequest("sys", "usr", List.of(), ResponseSchema.JUDGE, 0.0, 30));
        assertFalse(judgeResp.isTruncated());

        assertEquals(List.of(20000, 12000), recordedMaxTokens,
            "Role override (20000) and global override (12000) must reach ChatModelFactory and use separate cache keys.");
    }

    @Test
    public void testLengthTruncationWithoutThinkingDominanceRetriesWithDoubledCapAndCombinesUsage() throws Exception
    {
        AiConfiguration.resetInstance();
        ExecutionContext.setActiveContext(new ExecutionContext(new SessionData()));

        final List<ReasoningEffort> recordedEfforts = new ArrayList<>();
        final List<Integer> recordedMaxTokens = new ArrayList<>();

        final GeminiLlmProvider provider = new GeminiLlmProvider(
            AiConfiguration.getInstance(),
            "gemini-3.8-flash",
            (temp, timeout, schema, effort, maxOutputTokens) -> {
                recordedEfforts.add(effort);
                recordedMaxTokens.add(maxOutputTokens);
                return new ChatModel()
                {
                    @Override
                    public ChatResponse chat(final ChatRequest request)
                    {
                        if (maxOutputTokens == 16384)
                        {
                            return ChatResponse.builder()
                                .aiMessage(AiMessage.from("{\"findings\":[{\"stepIndex\":1"))
                                .finishReason(FinishReason.LENGTH)
                                .tokenUsage(GoogleAiGeminiTokenUsage.builder()
                                    .inputTokenCount(100)
                                    .outputTokenCount(16000)
                                    .thoughtsTokenCount(1000)
                                    .totalTokenCount(17100)
                                    .build())
                                .build();
                        }
                        return ChatResponse.builder()
                            .aiMessage(AiMessage.from("{\"findings\":[]}"))
                            .finishReason(FinishReason.STOP)
                            .tokenUsage(GoogleAiGeminiTokenUsage.builder()
                                .inputTokenCount(100)
                                .outputTokenCount(40)
                                .thoughtsTokenCount(900)
                                .totalTokenCount(1040)
                                .build())
                            .build();
                    }
                };
            }
        );

        final LlmResponse result = provider.chat(
            new LlmRequest("sys", "usr", List.of(), ResponseSchema.LINTER, 0.0, 30, ReasoningEffort.MEDIUM));

        assertEquals(List.of(16384, 32768), recordedMaxTokens,
            "Truncated LINTER call must retry with doubled maxOutputTokens using an uncached ChatModel.");
        assertEquals(List.of(ReasoningEffort.MEDIUM, ReasoningEffort.MEDIUM), recordedEfforts,
            "Non-thinking-dominated truncation must preserve original ReasoningEffort.");
        assertFalse(result.isTruncated());
        assertEquals("STOP", result.finishReason());
        assertEquals("{\"findings\":[]}", result.content());
        assertNotNull(result.tokenUsage());
        assertEquals(200, result.tokenUsage().inputTokenCount());
        assertEquals(16040, result.tokenUsage().outputTokenCount());
        assertEquals(18140, result.tokenUsage().totalTokenCount());
    }

    @Test
    public void testLengthTruncationWithThinkingDominanceStepsDownReasoningEffort() throws Exception
    {
        AiConfiguration.resetInstance();
        ExecutionContext.setActiveContext(new ExecutionContext(new SessionData()));

        final List<ReasoningEffort> recordedEfforts = new ArrayList<>();
        final List<Integer> recordedMaxTokens = new ArrayList<>();

        final GeminiLlmProvider provider = new GeminiLlmProvider(
            AiConfiguration.getInstance(),
            "gemini-3.8-flash",
            (temp, timeout, schema, effort, maxOutputTokens) -> {
                recordedEfforts.add(effort);
                recordedMaxTokens.add(maxOutputTokens);
                return new ChatModel()
                {
                    @Override
                    public ChatResponse chat(final ChatRequest request)
                    {
                        if (recordedMaxTokens.size() == 1)
                        {
                            return ChatResponse.builder()
                                .aiMessage(AiMessage.from("{\"findings\":["))
                                .finishReason(FinishReason.LENGTH)
                                .tokenUsage(GoogleAiGeminiTokenUsage.builder()
                                    .inputTokenCount(200)
                                    .outputTokenCount(300)
                                    .thoughtsTokenCount(15800)
                                    .totalTokenCount(16300)
                                    .build())
                                .build();
                        }
                        return ChatResponse.builder()
                            .aiMessage(AiMessage.from("{\"findings\":[]}"))
                            .finishReason(FinishReason.STOP)
                            .tokenUsage(GoogleAiGeminiTokenUsage.builder()
                                .inputTokenCount(200)
                                .outputTokenCount(50)
                                .thoughtsTokenCount(1200)
                                .totalTokenCount(1450)
                                .build())
                            .build();
                    }
                };
            }
        );

        final LlmResponse result = provider.chat(
            new LlmRequest("sys", "usr", List.of(), ResponseSchema.LINTER, 0.0, 30, ReasoningEffort.MEDIUM));

        assertEquals(List.of(16384, 32768), recordedMaxTokens);
        assertEquals(List.of(ReasoningEffort.MEDIUM, ReasoningEffort.LOW), recordedEfforts,
            "Thinking-dominated LENGTH truncation must step down ReasoningEffort from MEDIUM to LOW on retry.");
        assertFalse(result.isTruncated());
        assertEquals("STOP", result.finishReason());
    }

    @Test
    public void testLengthTruncationOnBothAttemptsStopsAfterOneRetryAndSurfacesTruncated() throws Exception
    {
        AiConfiguration.resetInstance();
        ExecutionContext.setActiveContext(new ExecutionContext(new SessionData()));

        final List<Integer> recordedMaxTokens = new ArrayList<>();
        final GeminiLlmProvider provider = new GeminiLlmProvider(
            AiConfiguration.getInstance(),
            "gemini-3.8-flash",
            (temp, timeout, schema, effort, maxOutputTokens) -> {
                recordedMaxTokens.add(maxOutputTokens);
                return new ChatModel()
                {
                    @Override
                    public ChatResponse chat(final ChatRequest request)
                    {
                        return ChatResponse.builder()
                            .aiMessage(AiMessage.from("{\"partial\":"))
                            .finishReason(FinishReason.LENGTH)
                            .tokenUsage(new TokenUsage(50, maxOutputTokens, 50 + maxOutputTokens))
                            .build();
                    }
                };
            }
        );

        final LlmResponse result = provider.chat(
            new LlmRequest("sys", "usr", List.of(), ResponseSchema.JUDGE, 0.0, 30, ReasoningEffort.MEDIUM));

        assertEquals(List.of(8192, 16384), recordedMaxTokens, "Provider must stop after one retry.");
        assertTrue(result.isTruncated(), "Final truncated LlmResponse must expose truncated=true.");
        assertEquals("LENGTH", result.finishReason());
        assertNotNull(result.tokenUsage());
        assertEquals(100, result.tokenUsage().inputTokenCount());
        assertEquals(8192 + 16384, result.tokenUsage().outputTokenCount());
    }

    @Test
    public void testLengthTruncationAtMaxCeilingAndOffEffortSkipsRetry() throws Exception
    {
        System.setProperty("neodymium.ai.linter.maxOutputTokens", "65536");
        AiConfiguration.resetInstance();
        ExecutionContext.setActiveContext(new ExecutionContext(new SessionData()));

        final List<Integer> recordedMaxTokens = new ArrayList<>();
        final GeminiLlmProvider provider = new GeminiLlmProvider(
            AiConfiguration.getInstance(),
            "gemini-3.8-flash",
            (temp, timeout, schema, effort, maxOutputTokens) -> {
                recordedMaxTokens.add(maxOutputTokens);
                return new ChatModel()
                {
                    @Override
                    public ChatResponse chat(final ChatRequest request)
                    {
                        return ChatResponse.builder()
                            .aiMessage(AiMessage.from("{\"partial\":"))
                            .finishReason(FinishReason.LENGTH)
                            .tokenUsage(new TokenUsage(50, 65536, 65586))
                            .build();
                    }
                };
            }
        );

        final LlmResponse result = provider.chat(
            new LlmRequest("sys", "usr", List.of(), ResponseSchema.LINTER, 0.0, 30, ReasoningEffort.OFF));

        assertEquals(List.of(65536), recordedMaxTokens,
            "No retry should occur when already at Gemini max ceiling (65536) and ReasoningEffort.OFF.");
        assertTrue(result.isTruncated());
        assertEquals("LENGTH", result.finishReason());
    }

    @Test
    public void testLengthTruncationWithMalformedPartialToolCallRecoversOnRetry() throws Exception
    {
        AiConfiguration.resetInstance();
        ExecutionContext.setActiveContext(new ExecutionContext(new SessionData()));

        final List<Integer> recordedMaxTokens = new ArrayList<>();
        final GeminiLlmProvider provider = new GeminiLlmProvider(
            AiConfiguration.getInstance(),
            "gemini-3.8-flash",
            (temp, timeout, schema, effort, maxOutputTokens) -> {
                recordedMaxTokens.add(maxOutputTokens);
                return new ChatModel()
                {
                    @Override
                    public ChatResponse chat(final ChatRequest request)
                    {
                        if (maxOutputTokens == 8192)
                        {
                            final ToolExecutionRequest partialCall = ToolExecutionRequest.builder()
                                .id("call_1")
                                .name("click")
                                .arguments("{\"target\":\"#unterminated")
                                .build();
                            return ChatResponse.builder()
                                .aiMessage(AiMessage.from(List.of(partialCall)))
                                .finishReason(FinishReason.LENGTH)
                                .tokenUsage(new TokenUsage(40, 8192, 8232))
                                .build();
                        }
                        final ToolExecutionRequest validCall = ToolExecutionRequest.builder()
                            .id("call_2")
                            .name("click")
                            .arguments("{\"target\":\"#btn\"}")
                            .build();
                        return ChatResponse.builder()
                            .aiMessage(AiMessage.from(List.of(validCall)))
                            .finishReason(FinishReason.STOP)
                            .tokenUsage(new TokenUsage(40, 20, 60))
                            .build();
                    }
                };
            }
        );

        final LlmResponse result = provider.chat(
            new LlmRequest("sys", "usr", List.of(), ResponseSchema.TEXT, 0.0, 30, ReasoningEffort.HIGH));

        assertEquals(List.of(8192, 16384), recordedMaxTokens);
        assertFalse(result.isTruncated());
        assertEquals(1, result.toolCalls().size());
        assertEquals("#btn", result.toolCalls().get(0).arguments().path("target").asText());
    }

    @Test
    public void testRoleScopedMaxOutputTokensAndReasoningEffortAppliedWhilePreservingExecutionEscalation() throws Exception
    {
        try
        {
            System.setProperty("neodymium.ai.vision.maxOutputTokens", "4096");
            System.setProperty("neodymium.ai.vision.reasoningEffort", "HIGH");
            System.setProperty("neodymium.ai.execution.reasoningEffort", "LOW");
            System.setProperty("neodymium.ai.execution.maxOutputTokens", "5120");
            System.setProperty("neodymium.ai.assertion.maxOutputTokens", "24576");
            System.setProperty("neodymium.ai.judge.maxOutputTokens", "12288");
            AiConfiguration.resetInstance();
            ExecutionContext.setActiveContext(new ExecutionContext(new SessionData()));

            final List<Integer> visionMaxTokens = new ArrayList<>();
            final List<ReasoningEffort> visionEfforts = new ArrayList<>();
            final GeminiLlmProvider visionProvider = new GeminiLlmProvider(
                AiConfiguration.getInstance(),
                "vision",
                "gemini-3.8-flash",
                (temp, timeout, schema, effort, maxOutputTokens) ->
                {
                    visionMaxTokens.add(maxOutputTokens);
                    visionEfforts.add(effort);
                    return new ChatModel()
                    {
                        @Override
                        public ChatResponse chat(final ChatRequest request)
                        {
                            return ChatResponse.builder()
                                .aiMessage(AiMessage.from("ok"))
                                .finishReason(FinishReason.STOP)
                                .tokenUsage(new TokenUsage(10, 5, 15))
                                .build();
                        }
                    };
                }
            );

            // AgentToolLoopStep passes LOW for turn 1, but vision capability override configures HIGH and 4096 tokens
            visionProvider.chat(new LlmRequest("sys", "usr", List.of(), ResponseSchema.TEXT, 0.0, 30, ReasoningEffort.LOW));
            assertEquals(List.of(4096), visionMaxTokens);
            assertEquals(List.of(ReasoningEffort.HIGH), visionEfforts);

            // Execution role honors LOW on turn 1 while still allowing dynamic escalation to HIGH on retry turns,
            // and never lets execution.maxOutputTokens / execution.reasoningEffort override JUDGE or ASSERTION calls
            final List<ReasoningEffort> execEfforts = new ArrayList<>();
            final List<Integer> execMaxTokens = new ArrayList<>();
            final GeminiLlmProvider execProvider = new GeminiLlmProvider(
                AiConfiguration.getInstance(),
                "execution",
                "gemini-3.8-flash",
                (temp, timeout, schema, effort, maxOutputTokens) ->
                {
                    execEfforts.add(effort);
                    execMaxTokens.add(maxOutputTokens);
                    return new ChatModel()
                    {
                        @Override
                        public ChatResponse chat(final ChatRequest request)
                        {
                            return ChatResponse.builder()
                                .aiMessage(AiMessage.from("ok"))
                                .finishReason(FinishReason.STOP)
                                .tokenUsage(new TokenUsage(10, 5, 15))
                                .build();
                        }
                    };
                }
            );
            execProvider.chat(new LlmRequest("sys", "usr", List.of(), ResponseSchema.TEXT, 0.0, 30, ReasoningEffort.LOW));
            execProvider.chat(new LlmRequest("sys", "usr", List.of(), ResponseSchema.TEXT, 0.0, 30, ReasoningEffort.HIGH));
            execProvider.chat(new LlmRequest("sys", "usr", List.of(), ResponseSchema.JUDGE, 0.0, 30));
            execProvider.chat(new LlmRequest("sys", "usr", List.of(), ResponseSchema.ASSERTION, 0.0, 30));
            assertEquals(
                List.of(ReasoningEffort.LOW, ReasoningEffort.HIGH, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH),
                execEfforts
            );
            assertEquals(List.of(5120, 5120, 12288, 24576), execMaxTokens);

            // Global/provider-level Gemini reasoningEffort applies to 6-arg ASSERTION calls without mis-escalating to MEDIUM
            System.clearProperty("neodymium.ai.execution.reasoningEffort");
            System.setProperty("neodymium.ai.gemini.reasoningEffort", "LOW");
            AiConfiguration.resetInstance();
            final List<ReasoningEffort> globalAssertionEfforts = new ArrayList<>();
            final GeminiLlmProvider globalProvider = new GeminiLlmProvider(
                AiConfiguration.getInstance(),
                "global",
                "gemini-3.8-flash",
                (temp, timeout, schema, effort, maxOutputTokens) ->
                {
                    globalAssertionEfforts.add(effort);
                    return new ChatModel()
                    {
                        @Override
                        public ChatResponse chat(final ChatRequest request)
                        {
                            return ChatResponse.builder()
                                .aiMessage(AiMessage.from("ok"))
                                .finishReason(FinishReason.STOP)
                                .tokenUsage(new TokenUsage(10, 5, 15))
                                .build();
                        }
                    };
                }
            );
            globalProvider.chat(new LlmRequest("sys", "usr", List.of(), ResponseSchema.ASSERTION, 0.0, 30));
            assertEquals(List.of(ReasoningEffort.LOW), globalAssertionEfforts);
        }
        finally
        {
            System.clearProperty("neodymium.ai.vision.maxOutputTokens");
            System.clearProperty("neodymium.ai.vision.reasoningEffort");
            System.clearProperty("neodymium.ai.execution.reasoningEffort");
            System.clearProperty("neodymium.ai.execution.maxOutputTokens");
            System.clearProperty("neodymium.ai.assertion.maxOutputTokens");
            System.clearProperty("neodymium.ai.judge.maxOutputTokens");
            System.clearProperty("neodymium.ai.gemini.reasoningEffort");
            AiConfiguration.resetInstance();
        }
    }
}
