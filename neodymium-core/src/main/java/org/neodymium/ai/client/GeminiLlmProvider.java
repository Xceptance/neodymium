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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.Content;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.exception.HttpException;
import dev.langchain4j.exception.RetriableException;
import dev.langchain4j.http.client.HttpClient;
import dev.langchain4j.http.client.HttpClientBuilder;
import dev.langchain4j.http.client.HttpClientBuilderLoader;
import dev.langchain4j.http.client.HttpRequest;
import dev.langchain4j.http.client.SuccessfulHttpResponse;
import dev.langchain4j.http.client.sse.ServerSentEventListener;
import dev.langchain4j.http.client.sse.ServerSentEventParser;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.googleai.GeminiThinkingConfig;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import dev.langchain4j.model.googleai.GoogleAiGeminiTokenUsage;
import dev.langchain4j.model.output.FinishReason;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.neodymium.ai.client.ChatMessage.Role;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.prompt.LlmSanitizerHelper;
import org.neodymium.ai.prompt.SanitizedPayload;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolDefinition;

/**
 * Native Google Gemini AI provider backed by LangChain4j.
 * Translates Neodymium requests into standard LangChain4j Gemini interactions,
 * supporting native tool calling, multi-turn messages, and multimodal image attachments.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public final class GeminiLlmProvider implements LlmProvider
{
    private static final Logger LOGGER = LoggerFactory.getLogger(GeminiLlmProvider.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    static final int MAX_GEMINI_OUTPUT_TOKENS = 65536;

    /**
     * Factory seam for constructing underlying LangChain4j {@link ChatModel} instances.
     */
    @FunctionalInterface
    interface ChatModelFactory
    {
        ChatModel create(
            double temperature,
            int timeoutSeconds,
            ResponseSchema responseSchema,
            ReasoningEffort reasoningEffort,
            int maxOutputTokens
        );
    }

    private final AiConfiguration config;
    private final String apiKey;
    private final String modelName;
    private final boolean includeThoughts;
    private final ChatModelFactory modelFactory;
    private final ConcurrentHashMap<String, ChatModel> modelCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> thinkingSignatureCache = new ConcurrentHashMap<>();

    /**
     * Constructs a GeminiLlmProvider with global configuration settings.
     */
    public GeminiLlmProvider()
    {
        this(null, AiConfiguration.getInstance());
    }

    /**
     * Constructs a GeminiLlmProvider bound to a specific configuration role.
     *
     * @param role   optional configuration role (e.g. "linter", "execution")
     * @param config configuration instance to resolve properties from
     */
    public GeminiLlmProvider(final String role, final AiConfiguration config)
    {
        this.config = config != null ? config : AiConfiguration.getInstance();
        this.apiKey = LlmProviderFactory.resolveRoleApiKey(role, this.config, "gemini", "GEMINI_API_KEY", true);

        if (this.apiKey == null || this.apiKey.isBlank())
        {
            throw new MissingApiKeyException("Gemini API key is missing. Please configure neodymium.ai.gemini.apiKey or set GEMINI_API_KEY.");
        }

        this.modelName = LlmProviderFactory.resolveRoleModel(role, this.config, "gemini", "gemini-3.5-flash-lite", true);
        this.includeThoughts = this.config.isIncludeThoughts();
        this.modelFactory = this::buildChatModel;
    }

    String getModelName()
    {
        return this.modelName;
    }

    String getApiKey()
    {
        return this.apiKey;
    }

    /**
     * Package-private constructor for hermetic unit testing with an injectable {@link ChatModelFactory}.
     *
     * @param config configuration instance to resolve properties from
     * @param modelName model identifier to expose on returned responses
     * @param modelFactory factory used to instantiate or supply {@link ChatModel} instances
     */
    GeminiLlmProvider(final AiConfiguration config, final String modelName, final ChatModelFactory modelFactory)
    {
        this.config = config != null ? config : AiConfiguration.getInstance();
        this.apiKey = "test-key";
        this.modelName = modelName;
        this.includeThoughts = this.config.isIncludeThoughts();
        this.modelFactory = modelFactory != null ? modelFactory : this::buildChatModel;
    }

    /**
     * Builds a GeminiThinkingConfig instance mapped from the specified ReasoningEffort tier.
     */
    private static GeminiThinkingConfig buildThinkingConfig(final ReasoningEffort effort, final boolean includeThoughts)
    {
        final ReasoningEffort effectiveEffort = effort != null ? effort : ReasoningEffort.MEDIUM;
        return switch (effectiveEffort)
        {
            case OFF -> GeminiThinkingConfig.builder().thinkingLevel("MINIMAL").includeThoughts(false).build();
            case LOW -> GeminiThinkingConfig.builder().thinkingLevel("LOW").includeThoughts(includeThoughts).build();
            case MEDIUM -> GeminiThinkingConfig.builder().thinkingLevel("MEDIUM").includeThoughts(includeThoughts).build();
            case HIGH -> GeminiThinkingConfig.builder().thinkingLevel("HIGH").includeThoughts(includeThoughts).build();
        };
    }

    /**
     * Builds a GoogleAiGeminiChatModel with specified temperature, timeout, response schema, reasoning effort, and output cap.
     */
    private ChatModel buildChatModel(
        final double temperature,
        final int timeoutSeconds,
        final ResponseSchema responseSchema,
        final ReasoningEffort reasoningEffort,
        final int maxOutputTokens
    )
    {
        final ReasoningEffort effort = reasoningEffort != null ? reasoningEffort : ResponseSchema.resolveReasoningEffort(responseSchema);

        final int effectiveTimeoutSeconds = timeoutSeconds > 0 ? timeoutSeconds : this.config.getTimeoutSeconds("execution");
        final Duration timeout = Duration.ofSeconds(effectiveTimeoutSeconds);

        final GoogleAiGeminiChatModel.GoogleAiGeminiChatModelBuilder builder = GoogleAiGeminiChatModel.builder()
            .apiKey(this.apiKey)
            .modelName(this.modelName != null ? this.modelName : "gemini-3.5-flash-lite")
            .temperature(temperature)
            .maxOutputTokens(maxOutputTokens)
            .thinkingConfig(buildThinkingConfig(effort, this.includeThoughts))
            .returnThinking(true)
            .sendThinking(true)
            .timeout(timeout)
            .httpClientBuilder(createDecoratedHttpClientBuilder(timeout));

        if (LlmCommunicationLogger.isLoggingActive())
        {
            builder.logRequestsAndResponses(true);
            builder.logger(LlmCommunicationLogger.getLogger());
        }

        return builder.build();
    }

    /**
     * Creates an HttpClientBuilder that intercepts outgoing requests to Gemini and ensures all
     * functionCall parts contain a valid thought_signature, while enforcing a strict watchdog
     * deadline on synchronous socket execution to prevent OpenJDK HttpClientImpl.send() deadlocks.
     */
    HttpClientBuilder createDecoratedHttpClientBuilder(final Duration configuredTimeout)
    {
        return createDecoratedHttpClientBuilder(configuredTimeout, HttpClientBuilderLoader.loadHttpClientBuilder());
    }

    HttpClientBuilder createDecoratedHttpClientBuilder(final Duration configuredTimeout, final HttpClientBuilder delegateBuilder)
    {
        return new HttpClientBuilder()
        {
            private Duration readTimeout = configuredTimeout;

            @Override
            public Duration connectTimeout()
            {
                return delegateBuilder.connectTimeout();
            }

            @Override
            public HttpClientBuilder connectTimeout(final Duration timeout)
            {
                delegateBuilder.connectTimeout(timeout);
                return this;
            }

            @Override
            public Duration readTimeout()
            {
                return delegateBuilder.readTimeout();
            }

            @Override
            public HttpClientBuilder readTimeout(final Duration timeout)
            {
                if (timeout != null)
                {
                    this.readTimeout = timeout;
                }
                delegateBuilder.readTimeout(timeout);
                return this;
            }

            @Override
            public HttpClient build()
            {
                final HttpClient delegate = delegateBuilder.build();
                final Duration effectiveTimeout = (this.readTimeout != null && !this.readTimeout.isZero() && !this.readTimeout.isNegative())
                    ? this.readTimeout
                    : (configuredTimeout != null && !configuredTimeout.isZero() && !configuredTimeout.isNegative()
                        ? configuredTimeout
                        : Duration.ofSeconds(GeminiLlmProvider.this.config.getTimeoutSeconds("execution")));

                return new HttpClient()
                {
                    @Override
                    public SuccessfulHttpResponse execute(final HttpRequest request)
                    {
                        final HttpRequest repairedRequest = repairThoughtSignatures(request);
                        if (repairedRequest != request && LlmCommunicationLogger.isLoggingActive())
                        {
                            LlmCommunicationLogger.getLogger().info("Repaired thought signature in Gemini request body:\n{}\n", repairedRequest.body());
                        }

                        final int bufferSeconds = GeminiLlmProvider.this.config.getLlmWatchdogBufferSeconds();
                        final Duration watchdogDeadline = effectiveTimeout.plusSeconds(bufferSeconds);
                        final CompletableFuture<SuccessfulHttpResponse> future = delegate.executeAsync(repairedRequest);
                        try
                        {
                            return future.get(watchdogDeadline.toMillis(), TimeUnit.MILLISECONDS);
                        }
                        catch (final TimeoutException te)
                        {
                            future.cancel(true);
                            LOGGER.warn("Gemini HTTP call timed out after {}s (watchdog aborted stalled socket; buffer: {}s). URL: {}",
                                watchdogDeadline.toSeconds(), bufferSeconds, request.url());
                            throw new RetriableException(
                                "Gemini HTTP request timed out after " + watchdogDeadline.toSeconds() + " seconds (socket watchdog triggered)", te);
                        }
                        catch (final ExecutionException ee)
                        {
                            final Throwable cause = ee.getCause() != null ? ee.getCause() : ee;
                            if (cause instanceof final HttpException httpEx)
                            {
                                throw httpEx;
                            }
                            if (cause instanceof final RetriableException retriableEx)
                            {
                                throw retriableEx;
                            }
                            if (cause instanceof final RuntimeException runtimeEx)
                            {
                                throw runtimeEx;
                            }
                            throw new RuntimeException("Gemini HTTP call failed: " + cause.getMessage(), cause);
                        }
                        catch (final InterruptedException ie)
                        {
                            future.cancel(true);
                            Thread.currentThread().interrupt();
                            throw new RuntimeException("Gemini HTTP call interrupted", ie);
                        }
                    }

                    @Override
                    public CompletableFuture<SuccessfulHttpResponse> executeAsync(final HttpRequest request)
                    {
                        final HttpRequest repairedRequest = repairThoughtSignatures(request);
                        if (repairedRequest != request && LlmCommunicationLogger.isLoggingActive())
                        {
                            LlmCommunicationLogger.getLogger().info("Repaired thought signature in Gemini request body:\n{}\n", repairedRequest.body());
                        }

                        final int bufferSeconds = GeminiLlmProvider.this.config.getLlmWatchdogBufferSeconds();
                        final Duration watchdogDeadline = effectiveTimeout.plusSeconds(bufferSeconds);
                        final CompletableFuture<SuccessfulHttpResponse> future = delegate.executeAsync(repairedRequest);

                        final CompletableFuture<SuccessfulHttpResponse> watchdogFuture = new CompletableFuture<>();

                        future.whenComplete((res, ex) ->
                        {
                            if (ex != null)
                            {
                                watchdogFuture.completeExceptionally(ex);
                            }
                            else
                            {
                                watchdogFuture.complete(res);
                            }
                        });

                        watchdogFuture.orTimeout(watchdogDeadline.toMillis(), TimeUnit.MILLISECONDS)
                            .whenComplete((res, ex) ->
                            {
                                if (ex instanceof TimeoutException)
                                {
                                    future.cancel(true);
                                    LOGGER.warn("Gemini async HTTP call timed out after {}s (watchdog aborted stalled socket; buffer: {}s). URL: {}",
                                        watchdogDeadline.toSeconds(), bufferSeconds, request.url());
                                }
                                else if (watchdogFuture.isCancelled())
                                {
                                    future.cancel(true);
                                }
                            });

                        return watchdogFuture;
                    }

                    @Override
                    public void execute(final HttpRequest request, final ServerSentEventListener listener)
                    {
                        final HttpRequest repairedRequest = repairThoughtSignatures(request);
                        delegate.execute(repairedRequest, listener);
                    }

                    @Override
                    public void execute(final HttpRequest request, final ServerSentEventParser parser, final ServerSentEventListener listener)
                    {
                        final HttpRequest repairedRequest = repairThoughtSignatures(request);
                        delegate.execute(repairedRequest, parser, listener);
                    }
                };
            }
        };
    }

    /**
     * Inspects outgoing Gemini HTTP request payloads and ensures that every part containing a functionCall
     * has a valid thoughtSignature. If LangChain4j dropped the signature on parallel calls (position > 0),
     * this propagates the turn's existing signature or injects the official Google sentinel
     * "skip_thought_signature_validator".
     */
    static HttpRequest repairThoughtSignatures(final HttpRequest request)
    {
        if (request == null || request.body() == null || request.body().isBlank())
        {
            return request;
        }

        if (!request.body().contains("functionCall"))
        {
            return request;
        }

        try
        {
            final JsonNode rootNode = MAPPER.readTree(request.body());
            if (!(rootNode instanceof final ObjectNode rootObj))
            {
                return request;
            }

            final JsonNode contentsNode = rootObj.get("contents");
            if (contentsNode == null || !contentsNode.isArray())
            {
                return request;
            }

            boolean modified = false;
            for (final JsonNode contentNode : contentsNode)
            {
                if (contentNode instanceof final ObjectNode contentObj)
                {
                    final JsonNode partsNode = contentObj.get("parts");
                    if (partsNode != null && partsNode.isArray())
                    {
                        // 1. Locate any existing thoughtSignature in this content turn
                        String turnSignature = null;
                        for (final JsonNode partNode : partsNode)
                        {
                            if (partNode instanceof final ObjectNode partObj)
                            {
                                final JsonNode sigNode = partObj.has("thoughtSignature")
                                    ? partObj.get("thoughtSignature")
                                    : partObj.get("thought_signature");
                                if (sigNode != null && !sigNode.isNull() && !sigNode.asText().isBlank())
                                {
                                    turnSignature = sigNode.asText();
                                    break;
                                }
                            }
                        }

                        final String fallbackSignature = (turnSignature != null && !turnSignature.isBlank())
                            ? turnSignature
                            : "skip_thought_signature_validator";

                        // 2. Ensure every functionCall part has thoughtSignature populated
                        for (final JsonNode partNode : partsNode)
                        {
                            if (partNode instanceof final ObjectNode partObj && partObj.has("functionCall"))
                            {
                                final JsonNode sigNode = partObj.has("thoughtSignature")
                                    ? partObj.get("thoughtSignature")
                                    : partObj.get("thought_signature");
                                if (sigNode == null || sigNode.isNull() || sigNode.asText().isBlank())
                                {
                                    partObj.put("thoughtSignature", fallbackSignature);
                                    modified = true;
                                }
                            }
                        }
                    }
                }
            }

            if (!modified)
            {
                return request;
            }

            final String updatedBody = rootObj.toString();
            return HttpRequest.builder()
                .method(request.method())
                .url(request.url())
                .headers(request.headers())
                .formDataFields(request.formDataFields())
                .formDataFiles(request.formDataFiles())
                .body(updatedBody)
                .build();
        }
        catch (final Exception e)
        {
            LOGGER.warn("Failed to inspect/repair thought signatures in Gemini request payload: {}", e.getMessage());
            return request;
        }
    }

    /**
     * Resolves appropriate ChatModel for the given temperature, timeout, response schema, reasoning effort, and output cap settings.
     */
    private ChatModel getChatModel(
        final double temperature,
        final int timeoutSeconds,
        final ResponseSchema responseSchema,
        final ReasoningEffort reasoningEffort,
        final int maxOutputTokens
    )
    {
        final double temp = temperature >= 0.0 ? temperature : 0.0;
        final int timeout = timeoutSeconds > 0 ? timeoutSeconds : this.config.getTimeoutSeconds("execution");
        final ResponseSchema schema = responseSchema != null ? responseSchema : ResponseSchema.TEXT;
        final ReasoningEffort effort = reasoningEffort != null ? reasoningEffort : ResponseSchema.resolveReasoningEffort(schema);
        final boolean isLoggingActive = LlmCommunicationLogger.isLoggingActive();
        final String cacheKey = String.format("%s:%.2f:%d:%s:%s:%d:%b",
            this.modelName, temp, timeout, schema.name(), effort.name(), maxOutputTokens, isLoggingActive);
        return this.modelCache.computeIfAbsent(cacheKey, k -> this.modelFactory.create(temp, timeout, schema, effort, maxOutputTokens));
    }

    /**
     * Maps an internal ChatMessage to LangChain4j ChatMessage representation.
     */
    private dev.langchain4j.data.message.ChatMessage toLangChainMessage(
        final ChatMessage msg,
        final List<SutAttachment> attachments,
        final boolean isLastUserMessage
    )
    {
        return switch (msg.role())
        {
            case SYSTEM -> SystemMessage.from(msg.content() != null ? msg.content() : "");
            case USER -> {
                if (isLastUserMessage && attachments != null && !attachments.isEmpty())
                {
                    final List<Content> contents = new ArrayList<>();
                    if (msg.content() != null && !msg.content().isBlank())
                    {
                        contents.add(TextContent.from(msg.content()));
                    }
                    for (final SutAttachment attachment : attachments)
                    {
                        if (attachment.base64Data() != null)
                        {
                            final boolean isImage = attachment.mediaType() != null &&
                                (attachment.mediaType().startsWith("image/") || "screenshot".equalsIgnoreCase(attachment.mediaType()));
                            if (isImage)
                            {
                                final String mimeType = (attachment.mediaType() != null && attachment.mediaType().startsWith("image/"))
                                    ? attachment.mediaType() : "image/png";
                                contents.add(ImageContent.from(attachment.base64Data(), mimeType));
                            }
                            else
                            {
                                try
                                {
                                    final String decoded = new String(Base64.getDecoder().decode(attachment.base64Data()), StandardCharsets.UTF_8);
                                    contents.add(TextContent.from("\n--- Attachment: " + attachment.mediaType() + " ---\n" + decoded));
                                }
                                catch (final Exception e)
                                {
                                    contents.add(TextContent.from("\n--- [Unreadable Attachment: " + attachment.mediaType() + "] ---\n"));
                                }
                            }
                        }
                    }
                    yield UserMessage.from(contents);
                }
                else
                {
                    yield UserMessage.from(msg.content() != null ? msg.content() : "");
                }
            }
            case ASSISTANT -> {
                if (msg.hasToolCalls())
                {
                    final List<ToolExecutionRequest> requests = new ArrayList<>();
                    String thinkingSig = null;
                    for (final ToolCall tc : msg.toolCalls())
                    {
                        final String id = tc.callId() != null ? tc.callId() : tc.toolName();
                        final String args = tc.arguments() != null ? tc.arguments().toString() : "{}";
                        requests.add(ToolExecutionRequest.builder()
                            .id(id)
                            .name(tc.toolName())
                            .arguments(args)
                            .build());
                        if (thinkingSig == null && tc.callId() != null)
                        {
                            thinkingSig = this.thinkingSignatureCache.get(tc.callId());
                        }
                        if (thinkingSig == null && tc.toolName() != null)
                        {
                            thinkingSig = this.thinkingSignatureCache.get(tc.toolName());
                        }
                    }
                    final AiMessage.Builder builder = AiMessage.builder()
                        .toolExecutionRequests(requests);
                    if (msg.content() != null && !msg.content().isBlank())
                    {
                        builder.text(msg.content());
                    }
                    final String effectiveSig = (thinkingSig != null && !thinkingSig.isBlank())
                        ? thinkingSig
                        : "skip_thought_signature_validator";
                    builder.attributes(Map.of("thinking_signature", effectiveSig));
                    yield builder.build();
                }
                else
                {
                    yield AiMessage.from(msg.content() != null ? msg.content() : "");
                }
            }
            case TOOL -> {
                final String id = msg.toolCallId() != null ? msg.toolCallId() : (msg.toolName() != null ? msg.toolName() : "call_1");
                final String name = msg.toolName() != null ? msg.toolName() : "tool";
                final String content = msg.content() != null ? msg.content() : "";
                yield ToolExecutionResultMessage.from(id, name, content);
            }
        };
    }

    @Override
    public LlmResponse chat(final LlmRequest rawRequest) throws IOException
    {
        final SanitizedPayload sanitizedPayload = LlmSanitizerHelper.sanitizeRequest(rawRequest);
        final LlmRequest request = LlmSanitizerHelper.toSanitizedRequest(rawRequest, sanitizedPayload);

        final List<dev.langchain4j.data.message.ChatMessage> lcMessages = new ArrayList<>();
        final List<ChatMessage> sourceMessages = request.messages();

        int lastUserIndex = -1;
        for (int i = sourceMessages.size() - 1; i >= 0; i--)
        {
            if (sourceMessages.get(i).role() == Role.USER)
            {
                lastUserIndex = i;
                break;
            }
        }

        for (int i = 0; i < sourceMessages.size(); i++)
        {
            final ChatMessage msg = sourceMessages.get(i);
            final boolean isLastUser = (i == lastUserIndex);
            lcMessages.add(toLangChainMessage(msg, request.attachments(), isLastUser));
        }

        final List<ToolSpecification> toolSpecifications = new ArrayList<>();
        if (request.tools() != null && !request.tools().isEmpty())
        {
            for (final ToolDefinition td : request.tools())
            {
                final ObjectNode specJson = MAPPER.createObjectNode();
                specJson.put("name", td.name());
                specJson.put("description", td.description());
                specJson.set("parameters", sanitizeSchema(td.parametersSchema().deepCopy()));
                toolSpecifications.add(ToolSpecification.fromJson(specJson.toString()));
            }
        }

        final ChatRequest.Builder requestBuilder = ChatRequest.builder().messages(lcMessages);
        if (!toolSpecifications.isEmpty())
        {
            requestBuilder.toolSpecifications(toolSpecifications);
        }
        final ChatRequest chatRequest = requestBuilder.build();

        final ResponseSchema effectiveSchema = request.responseSchema() != null ? request.responseSchema() : ResponseSchema.TEXT;
        final int initialMaxTokens = this.config.getMaxOutputTokens(effectiveSchema);
        final ReasoningEffort initialEffort = request.reasoningEffort() != null
            ? request.reasoningEffort()
            : ResponseSchema.resolveReasoningEffort(effectiveSchema);

        final int[] firstThoughtsHolder = new int[] { -1 };
        final LlmResponse firstAttempt = executeSingleChatAttempt(
            chatRequest,
            request.temperature(),
            request.timeoutSeconds(),
            effectiveSchema,
            initialEffort,
            initialMaxTokens,
            firstThoughtsHolder
        );

        if (!firstAttempt.isTruncated())
        {
            return LlmSanitizerHelper.unmaskResponse(firstAttempt, sanitizedPayload.maskToVariableMap());
        }

        final int firstThoughts = firstThoughtsHolder[0];
        LOGGER.warn("⚠️ Gemini response truncated because maxOutputTokens ({}) was reached (finishReason: {}, reasoningEffort: {}, thoughtsTokens: {}). Model: {}, Usage: {}",
            initialMaxTokens, firstAttempt.finishReason(), initialEffort, firstThoughts >= 0 ? firstThoughts : "unknown",
            this.modelName, firstAttempt.tokenUsage());

        final int retryMaxTokens = initialMaxTokens >= MAX_GEMINI_OUTPUT_TOKENS
            ? initialMaxTokens
            : (int) Math.min((long) initialMaxTokens * 2L, MAX_GEMINI_OUTPUT_TOKENS);
        final boolean thinkingDominated = firstThoughts >= 0 && firstThoughts >= (initialMaxTokens / 2);
        final ReasoningEffort retryEffort = (thinkingDominated || retryMaxTokens == initialMaxTokens)
            ? stepDownReasoningEffort(initialEffort)
            : initialEffort;

        // If neither maxOutputTokens nor reasoningEffort can be adjusted further, return the truncated response cleanly.
        if (retryMaxTokens == initialMaxTokens && retryEffort == initialEffort)
        {
            LOGGER.warn("⚠️ Gemini truncation recovery skipped: already at maxOutputTokens ({}) and reasoningEffort ({}).",
                initialMaxTokens, initialEffort);
            return LlmSanitizerHelper.unmaskResponse(firstAttempt, sanitizedPayload.maskToVariableMap());
        }

        LOGGER.warn("🔄 Retrying Gemini request once after LENGTH truncation with maxOutputTokens={} (was {}) and reasoningEffort={} (was {}).",
            retryMaxTokens, initialMaxTokens, retryEffort, initialEffort);

        final int[] retryThoughtsHolder = new int[] { -1 };
        final LlmResponse retryAttempt = executeSingleChatAttempt(
            chatRequest,
            request.temperature(),
            request.timeoutSeconds(),
            effectiveSchema,
            retryEffort,
            retryMaxTokens,
            retryThoughtsHolder
        );

        final TokenUsage combinedUsage = combineTokenUsage(firstAttempt.tokenUsage(), retryAttempt.tokenUsage());
        final LlmResponse combinedResponse = new LlmResponse(
            retryAttempt.content(),
            combinedUsage,
            retryAttempt.modelName(),
            retryAttempt.toolCalls(),
            retryAttempt.thinking(),
            retryAttempt.truncated(),
            retryAttempt.finishReason()
        );

        if (combinedResponse.isTruncated())
        {
            LOGGER.warn("⚠️ Gemini retry attempt also truncated at maxOutputTokens ({}) and reasoningEffort ({}) (finishReason: {}, thoughtsTokens: {}).",
                retryMaxTokens, retryEffort, combinedResponse.finishReason(), retryThoughtsHolder[0] >= 0 ? retryThoughtsHolder[0] : "unknown");
        }

        return LlmSanitizerHelper.unmaskResponse(combinedResponse, sanitizedPayload.maskToVariableMap());
    }

    /**
     * Executes a single chat attempt wrapped with transient error retries without unmasking,
     * capturing thoughts token count and truncation metadata.
     */
    private LlmResponse executeSingleChatAttempt(
        final ChatRequest chatRequest,
        final double temperature,
        final int timeoutSeconds,
        final ResponseSchema schema,
        final ReasoningEffort effort,
        final int maxOutputTokens,
        final int[] thoughtsTokensOut
    ) throws IOException
    {
        return LlmRetryHelper.executeWithRetry(() -> {
            try
            {
                final ChatModel activeModel = getChatModel(temperature, timeoutSeconds, schema, effort, maxOutputTokens);
                final ChatResponse response = activeModel.chat(chatRequest);
                final FinishReason finishReason = response.finishReason();
                final boolean truncated = finishReason == FinishReason.LENGTH;
                final String finishReasonName = finishReason != null ? finishReason.name() : null;

                final var usage = response.tokenUsage();
                thoughtsTokensOut[0] = extractThoughtsTokens(usage);

                TokenUsage mappedUsage = null;
                if (usage != null)
                {
                    mappedUsage = TokenUsage.of(
                        usage.inputTokenCount(),
                        usage.outputTokenCount(),
                        usage.totalTokenCount(),
                        extractCachedTokens(usage)
                    );
                }

                final AiMessage aiMsg = response.aiMessage();
                final List<ToolCall> toolCalls = new ArrayList<>();
                if (aiMsg != null && aiMsg.hasToolExecutionRequests())
                {
                    final String thinkingSig = (String) aiMsg.attribute("thinking_signature", String.class);
                    for (final ToolExecutionRequest ter : aiMsg.toolExecutionRequests())
                    {
                        final JsonNode argsNode;
                        if (ter.arguments() != null && !ter.arguments().isBlank())
                        {
                            try
                            {
                                argsNode = MAPPER.readTree(ter.arguments());
                            }
                            catch (final Exception parseEx)
                            {
                                if (truncated)
                                {
                                    LOGGER.debug("Skipping partial tool-call arguments on truncated Gemini response for '{}': {}",
                                        ter.name(), parseEx.getMessage());
                                    continue;
                                }
                                throw parseEx;
                            }
                        }
                        else
                        {
                            argsNode = MAPPER.createObjectNode();
                        }
                        final String callId = (ter.id() != null && !ter.id().isBlank())
                            ? ter.id()
                            : (ter.name() + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
                        if (!truncated && thinkingSig != null)
                        {
                            this.thinkingSignatureCache.put(callId, thinkingSig);
                            this.thinkingSignatureCache.put(ter.name(), thinkingSig);
                        }
                        toolCalls.add(new ToolCall(callId, ter.name(), argsNode));
                    }
                }

                final String thinking = (aiMsg != null && aiMsg.thinking() != null && !aiMsg.thinking().isBlank())
                    ? aiMsg.thinking()
                    : null;
                final String content = (aiMsg != null && aiMsg.text() != null) ? aiMsg.text() : "";
                return new LlmResponse(content, mappedUsage, this.modelName, toolCalls, thinking, truncated, finishReasonName);
            }
            catch (final Exception e)
            {
                throw new IOException("Failed to execute Gemini chat request: " + e.getMessage(), e);
            }
        });
    }

    /**
     * Steps down reasoning effort by one tier to reserve output token headroom on truncation retries.
     */
    static ReasoningEffort stepDownReasoningEffort(final ReasoningEffort effort)
    {
        if (effort == null)
        {
            return ReasoningEffort.LOW;
        }
        return switch (effort)
        {
            case HIGH -> ReasoningEffort.MEDIUM;
            case MEDIUM -> ReasoningEffort.LOW;
            case LOW, OFF -> ReasoningEffort.OFF;
        };
    }

    /**
     * Sums token metrics across initial and retry attempts so total billed usage is preserved.
     */
    static TokenUsage combineTokenUsage(final TokenUsage first, final TokenUsage second)
    {
        if (first == null)
        {
            return second;
        }
        if (second == null)
        {
            return first;
        }
        return new TokenUsage(
            first.inputTokenCount() + second.inputTokenCount(),
            first.outputTokenCount() + second.outputTokenCount(),
            first.totalTokenCount() + second.totalTokenCount(),
            first.cachedTokenCount() + second.cachedTokenCount()
        );
    }

    /**
     * Extracts thinking/thoughts token count from a vendor token usage object when available,
     * returning {@code -1} if unsupported or unset.
     */
    int extractThoughtsTokens(final Object usage)
    {
        if (usage == null)
        {
            return -1;
        }
        if (usage instanceof GoogleAiGeminiTokenUsage geminiUsage)
        {
            final Integer thoughts = geminiUsage.thoughtsTokenCount();
            return thoughts != null ? thoughts.intValue() : -1;
        }
        try
        {
            final Method method = usage.getClass().getMethod("thoughtsTokenCount");
            final Object result = method.invoke(usage);
            if (result instanceof Number number)
            {
                return number.intValue();
            }
        }
        catch (final Exception e)
        {
            // Silent fallback
        }
        return -1;
    }

    int extractCachedTokens(final Object usage)
    {
        if (usage == null)
        {
            return 0;
        }
        if (usage instanceof GoogleAiGeminiTokenUsage geminiUsage)
        {
            final Integer cached = geminiUsage.cachedContentTokenCount();
            return cached != null ? cached.intValue() : 0;
        }
        try
        {
            final Method method = usage.getClass().getMethod("cachedContentTokenCount");
            final Object result = method.invoke(usage);
            if (result instanceof Number number)
            {
                return number.intValue();
            }
        }
        catch (final Exception e)
        {
            // Silent fallback
        }
        return 0;
    }

    private static JsonNode sanitizeSchema(final JsonNode node)
    {
        if (node == null)
        {
            return null;
        }
        if (node.isObject())
        {
            final ObjectNode obj = (ObjectNode) node;
            if ("array".equalsIgnoreCase(obj.path("type").asText()) && !obj.has("items"))
            {
                obj.putObject("items").put("type", "string");
            }
            obj.fields().forEachRemaining(entry -> sanitizeSchema(entry.getValue()));
        }
        else if (node.isArray())
        {
            for (final JsonNode child : node)
            {
                sanitizeSchema(child);
            }
        }
        return node;
    }

    @Override
    public Set<LlmCapability> getCapabilities()
    {
        return EnumSet.of(
            LlmCapability.TEXT_ONLY,
            LlmCapability.VISION,
            LlmCapability.EXECUTION,
            LlmCapability.VERIFICATION,
            LlmCapability.LINTER
        );
    }
}
