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
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.http.client.HttpClientBuilder;
import dev.langchain4j.http.client.HttpClientBuilderLoader;
import dev.langchain4j.http.client.HttpRequest;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.googleai.GeminiThinkingConfig;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import dev.langchain4j.model.googleai.GoogleAiGeminiTokenUsage;
import dev.langchain4j.model.output.FinishReason;
import java.io.IOException;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.prompt.LlmSanitizerHelper;
import org.neodymium.ai.prompt.SanitizedPayload;
import org.neodymium.ai.tool.ToolCall;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Native Google Gemini AI provider backed by LangChain4j.
 * Translates Neodymium requests into standard LangChain4j Gemini interactions,
 * supporting native tool calling, multi-turn messages, and multimodal image attachments.
 *
 * @author AI-generated: Gemini 4 Carbon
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
    private final String role;
    private final String apiKey;
    private final String modelName;
    private final String baseUrl;
    private final boolean includeThoughts;
    private final Map<String, String> customHeaders;
    private final ChatModelFactory modelFactory;
    private final ConcurrentHashMap<String, ChatModel> modelCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> thinkingSignatureCache = new ConcurrentHashMap<>();

    /**
     * Constructs a GeminiLlmProvider with global configuration settings.
     */
    public GeminiLlmProvider()
    {
        this(AiConfiguration.getInstance(), "global");
    }

    /**
     * Constructs a GeminiLlmProvider with role-scoped configuration settings.
     *
     * @param config active AI configuration
     * @param role execution role (e.g., {@code "global"}, {@code "execution"}, {@code "vision"})
     */
    public GeminiLlmProvider(final AiConfiguration config, final String role)
    {
        this.config = config != null ? config : AiConfiguration.getInstance();
        this.role = (role != null && !role.isBlank()) ? role.trim() : "global";
        this.apiKey = LangChain4jLlmSupport.resolveApiKey(
            this.config,
            this.role,
            LangChain4jLlmSupport.PROVIDER_GEMINI,
            null,
            System::getenv
        );

        if (this.apiKey == null || this.apiKey.isBlank())
        {
            throw new IllegalArgumentException("Gemini API key is missing. Please configure neodymium.ai.gemini.apiKey or set GEMINI_API_KEY.");
        }

        this.baseUrl = LangChain4jLlmSupport.resolveGeminiBaseUrl(this.config, this.role);
        this.modelName = LangChain4jLlmSupport.resolveModelName(
            this.config,
            this.role,
            LangChain4jLlmSupport.PROVIDER_GEMINI,
            this.baseUrl,
            LangChain4jLlmSupport.DEFAULT_GEMINI_MODEL
        );
        this.includeThoughts = resolveIncludeThoughts(this.config, this.role);
        this.customHeaders = LangChain4jLlmSupport.resolveCustomHeaders(
            this.config,
            this.role,
            LangChain4jLlmSupport.PROVIDER_GEMINI,
            LOGGER
        );
        this.modelFactory = this::buildChatModel;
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
        this(config, "global", modelName, modelFactory);
    }

    /**
     * Package-private role-scoped constructor for hermetic unit testing.
     *
     * @param config configuration instance to resolve properties from
     * @param role execution role
     * @param modelName model identifier to expose on returned responses
     * @param modelFactory factory used to instantiate or supply {@link ChatModel} instances
     */
    GeminiLlmProvider(
        final AiConfiguration config,
        final String role,
        final String modelName,
        final ChatModelFactory modelFactory
    )
    {
        this.config = config != null ? config : AiConfiguration.getInstance();
        this.role = (role != null && !role.isBlank()) ? role.trim() : "global";
        this.apiKey = "test-key";
        this.baseUrl = LangChain4jLlmSupport.resolveGeminiBaseUrl(this.config, this.role);
        this.modelName = modelName;
        this.includeThoughts = resolveIncludeThoughts(this.config, this.role);
        this.customHeaders = LangChain4jLlmSupport.resolveCustomHeaders(
            this.config,
            this.role,
            LangChain4jLlmSupport.PROVIDER_GEMINI,
            LOGGER
        );
        this.modelFactory = modelFactory != null ? modelFactory : this::buildChatModel;
    }

    private static boolean resolveIncludeThoughts(final AiConfiguration config, final String role)
    {
        final String normRole = LangChain4jLlmSupport.normalizeRole(role);
        if (normRole != null)
        {
            final String roleGemini = LangChain4jLlmSupport.trimToNull(
                config.getProperty("neodymium.ai." + normRole + ".gemini.includeThoughts", null)
            );
            if (roleGemini != null)
            {
                return Boolean.parseBoolean(roleGemini);
            }
            final String roleVal = LangChain4jLlmSupport.trimToNull(
                config.getProperty("neodymium.ai." + normRole + ".includeThoughts", null)
            );
            if (roleVal != null)
            {
                return Boolean.parseBoolean(roleVal);
            }
        }
        return config.isIncludeThoughts();
    }

    ReasoningEffort resolveEffectiveReasoningEffort(final ReasoningEffort requestEffort, final ResponseSchema schema)
    {
        final ReasoningEffort configured = LangChain4jLlmSupport.resolveConfiguredReasoningEffort(
            this.config,
            this.role,
            LangChain4jLlmSupport.PROVIDER_GEMINI,
            schema
        );
        if (configured != null)
        {
            final String normRole = LangChain4jLlmSupport.normalizeRole(this.role);
            final boolean allowDynamicTurnEscalation = LangChain4jLlmSupport.isExecutionSchema(schema)
                && (normRole == null || "execution".equals(normRole));
            if (allowDynamicTurnEscalation
                && configured != ReasoningEffort.OFF
                && requestEffort != null
                && requestEffort.ordinal() > configured.ordinal())
            {
                return requestEffort;
            }
            return configured;
        }

        return requestEffort != null ? requestEffort : ResponseSchema.resolveReasoningEffort(schema);
    }

    private String timeoutRole()
    {
        final String normRole = LangChain4jLlmSupport.normalizeRole(this.role);
        return normRole != null ? normRole : "execution";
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
        final int effectiveTimeoutSeconds = timeoutSeconds > 0 ? timeoutSeconds : this.config.getTimeoutSeconds(timeoutRole());
        final Duration timeout = Duration.ofSeconds(effectiveTimeoutSeconds);

        final GoogleAiGeminiChatModel.GoogleAiGeminiChatModelBuilder builder = GoogleAiGeminiChatModel.builder()
            .apiKey(this.apiKey)
            .modelName(this.modelName != null ? this.modelName : LangChain4jLlmSupport.DEFAULT_GEMINI_MODEL)
            .temperature(temperature)
            .maxOutputTokens(maxOutputTokens)
            .thinkingConfig(buildThinkingConfig(effort, this.includeThoughts))
            .returnThinking(true)
            .sendThinking(true)
            .timeout(timeout)
            .httpClientBuilder(createDecoratedHttpClientBuilder(timeout));

        if (this.baseUrl != null)
        {
            builder.baseUrl(this.baseUrl);
        }
        if (!this.customHeaders.isEmpty())
        {
            builder.customHeaders(this.customHeaders);
        }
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
        return LangChain4jLlmSupport.createWatchdogHttpClientBuilder(
            configuredTimeout,
            delegateBuilder,
            this.config,
            timeoutRole(),
            "Gemini",
            req ->
            {
                final HttpRequest repaired = repairThoughtSignatures(req);
                if (repaired != req && LlmCommunicationLogger.isLoggingActive())
                {
                    LlmCommunicationLogger.getLogger().info("Repaired thought signature in Gemini request body:\n{}\n", repaired.body());
                }
                return repaired;
            },
            LOGGER
        );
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
        final int timeout = timeoutSeconds > 0 ? timeoutSeconds : this.config.getTimeoutSeconds(timeoutRole());
        final ResponseSchema schema = responseSchema != null ? responseSchema : ResponseSchema.TEXT;
        final ReasoningEffort effort = reasoningEffort != null ? reasoningEffort : ResponseSchema.resolveReasoningEffort(schema);
        final boolean isLoggingActive = LlmCommunicationLogger.isLoggingActive();
        final String cacheKey = String.format(Locale.ROOT, "%s:%.2f:%d:%s:%s:%d:%b",
            this.modelName, temp, timeout, schema.name(), effort.name(), maxOutputTokens, isLoggingActive);
        return this.modelCache.computeIfAbsent(cacheKey, k -> this.modelFactory.create(temp, timeout, schema, effort, maxOutputTokens));
    }

    private Map<String, Object> resolveThinkingSignatureAttributes(final List<ToolCall> toolCalls)
    {
        String thinkingSig = null;
        for (final ToolCall tc : toolCalls)
        {
            if (thinkingSig == null && tc.callId() != null)
            {
                thinkingSig = this.thinkingSignatureCache.get(tc.callId());
            }
            if (thinkingSig == null && tc.toolName() != null)
            {
                thinkingSig = this.thinkingSignatureCache.get(tc.toolName());
            }
        }
        final String effectiveSig = (thinkingSig != null && !thinkingSig.isBlank())
            ? thinkingSig
            : "skip_thought_signature_validator";
        return Map.of("thinking_signature", effectiveSig);
    }

    @Override
    public LlmResponse chat(final LlmRequest rawRequest) throws IOException
    {
        final SanitizedPayload sanitizedPayload = LlmSanitizerHelper.sanitizeRequest(rawRequest);
        final LlmRequest request = LlmSanitizerHelper.toSanitizedRequest(rawRequest, sanitizedPayload);

        final ChatRequest chatRequest = LangChain4jLlmSupport.buildChatRequest(
            request,
            MAPPER,
            true,
            false,
            false,
            this::resolveThinkingSignatureAttributes,
            LOGGER
        );

        final ResponseSchema effectiveSchema = request.responseSchema() != null ? request.responseSchema() : ResponseSchema.TEXT;
        final int initialMaxTokens = LangChain4jLlmSupport.resolveInitialMaxOutputTokens(
            this.config,
            this.role,
            LangChain4jLlmSupport.PROVIDER_GEMINI,
            effectiveSchema
        );
        final ReasoningEffort initialEffort = resolveEffectiveReasoningEffort(request.reasoningEffort(), effectiveSchema);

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
        return LlmRetryHelper.executeWithRetry(() ->
        {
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
                final String thinkingSig = aiMsg != null ? (String) aiMsg.attribute("thinking_signature", String.class) : null;
                final List<ToolCall> toolCalls = LangChain4jLlmSupport.parseToolCalls(
                    aiMsg,
                    truncated,
                    MAPPER,
                    (callId, ter) ->
                    {
                        if (thinkingSig != null)
                        {
                            this.thinkingSignatureCache.put(callId, thinkingSig);
                            if (ter.name() != null)
                            {
                                this.thinkingSignatureCache.put(ter.name(), thinkingSig);
                            }
                        }
                    },
                    LOGGER
                );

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

    static ReasoningEffort stepDownReasoningEffort(final ReasoningEffort effort)
    {
        return LangChain4jLlmSupport.stepDownReasoningEffort(effort);
    }

    static TokenUsage combineTokenUsage(final TokenUsage first, final TokenUsage second)
    {
        return LangChain4jLlmSupport.combineTokenUsage(first, second);
    }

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

    @Override
    public Set<LlmCapability> getCapabilities()
    {
        return EnumSet.of(
            LlmCapability.TEXT_ONLY,
            LlmCapability.VISION,
            LlmCapability.VERIFICATION,
            LlmCapability.LINTER
        );
    }
}
