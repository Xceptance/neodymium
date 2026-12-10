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

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.http.client.HttpClientBuilder;
import dev.langchain4j.http.client.HttpClientBuilderLoader;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiTokenUsage;
import dev.langchain4j.model.output.FinishReason;
import java.io.IOException;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.prompt.LlmSanitizerHelper;
import org.neodymium.ai.prompt.SanitizedPayload;
import org.neodymium.ai.tool.ToolCall;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * OpenAI-compatible LLM provider backed by LangChain4j {@link OpenAiChatModel}.
 * Supports OpenAI as well as OpenAI-compatible vendors (Mistral, Hetzner/vLLM/GPM,
 * Ollama, OpenRouter, enterprise gateways) with role-scoped isolation, native multi-turn
 * tool calling, multimodal vision gating, opt-in reasoning effort, custom headers,
 * truncation recovery, and socket watchdog protection.
 *
 * @author AI-generated: Gemini 4 Carbon
 * @author Xceptance GmbH 2026
 */
public final class OpenAiLlmProvider implements LlmProvider
{
    private static final Logger LOGGER = LoggerFactory.getLogger(OpenAiLlmProvider.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    static final int DEFAULT_MAX_OPENAI_OUTPUT_TOKENS_CEILING = 32768;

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
    private final boolean visionEnabled;
    private final boolean useMaxCompletionTokens;
    private final boolean sendMaxTokens;
    private final boolean sendTemperature;
    private final boolean forceStrictToolCallIds;
    private final Map<String, String> customHeaders;
    private final ChatModelFactory modelFactory;
    private final HttpClientBuilder delegateHttpClientBuilder;
    private final ConcurrentHashMap<String, ChatModel> modelCache = new ConcurrentHashMap<>();

    /**
     * Constructs an OpenAiLlmProvider with global configuration resolution.
     */
    public OpenAiLlmProvider()
    {
        this(AiConfiguration.getInstance(), "global");
    }

    /**
     * Constructs an OpenAiLlmProvider with role-scoped configuration resolution.
     *
     * @param config active AI configuration
     * @param role execution role (e.g., {@code "global"}, {@code "execution"}, {@code "vision"}, {@code "linter"})
     */
    public OpenAiLlmProvider(final AiConfiguration config, final String role)
    {
        this(config, role, System::getenv, null, null);
    }

    /**
     * Package-private constructor for hermetic unit testing with injectable environment lookup,
     * {@link ChatModelFactory}, and {@link HttpClientBuilder}.
     */
    OpenAiLlmProvider(
        final AiConfiguration config,
        final String role,
        final Function<String, String> envLookup,
        final ChatModelFactory modelFactory,
        final HttpClientBuilder delegateHttpClientBuilder
    )
    {
        this.config = config != null ? config : AiConfiguration.getInstance();
        this.role = (role != null && !role.isBlank()) ? role.trim() : "global";
        final Function<String, String> effectiveEnv = Objects.requireNonNull(envLookup, "envLookup must not be null");

        this.baseUrl = LangChain4jLlmSupport.resolveOpenAiBaseUrl(this.config, this.role);
        this.apiKey = LangChain4jLlmSupport.resolveApiKey(
            this.config,
            this.role,
            LangChain4jLlmSupport.PROVIDER_OPENAI,
            this.baseUrl,
            effectiveEnv
        );

        final boolean apiKeyRequired = LangChain4jLlmSupport.isOpenAiApiKeyRequired(this.config, this.role);
        if (apiKeyRequired && (this.apiKey == null || this.apiKey.isBlank()))
        {
            throw new IllegalArgumentException(
                "OpenAI-compatible API key is missing for baseUrl '" + this.baseUrl
                + "'. Please configure neodymium.ai.openai.apiKey, set OPENAI_API_KEY, "
                + "or set neodymium.ai.openai.apiKeyRequired=false for unauthenticated self-hosted endpoints."
            );
        }

        this.modelName = LangChain4jLlmSupport.resolveModelName(
            this.config,
            this.role,
            LangChain4jLlmSupport.PROVIDER_OPENAI,
            this.baseUrl,
            LangChain4jLlmSupport.DEFAULT_OPENAI_MODEL
        );
        this.visionEnabled = resolveBooleanOption("vision", true);
        this.useMaxCompletionTokens = resolveBooleanOption("useMaxCompletionTokens", false);
        this.sendMaxTokens = resolveBooleanOption("sendMaxTokens", true);
        this.sendTemperature = resolveBooleanOption("sendTemperature", true);
        this.forceStrictToolCallIds = resolveBooleanOption(
            "strictToolCallIds",
            LangChain4jLlmSupport.urlMatchesDomain(this.baseUrl, "mistral.ai")
        );
        this.customHeaders = LangChain4jLlmSupport.resolveCustomHeaders(
            this.config,
            this.role,
            LangChain4jLlmSupport.PROVIDER_OPENAI,
            LOGGER
        );
        this.delegateHttpClientBuilder = delegateHttpClientBuilder;
        this.modelFactory = modelFactory != null ? modelFactory : this::buildChatModel;
    }

    String getResolvedModelName()
    {
        return this.modelName;
    }

    String getResolvedBaseUrl()
    {
        return this.baseUrl;
    }

    String getResolvedApiKey()
    {
        return this.apiKey;
    }

    private String timeoutRole()
    {
        final String normRole = LangChain4jLlmSupport.normalizeRole(this.role);
        return normRole != null ? normRole : "execution";
    }

    private boolean resolveBooleanOption(final String optionName, final boolean defaultValue)
    {
        final String normRole = LangChain4jLlmSupport.normalizeRole(this.role);
        if (normRole != null)
        {
            final String roleOpenAiVal = LangChain4jLlmSupport.trimToNull(
                this.config.getProperty("neodymium.ai." + normRole + ".openai." + optionName, null)
            );
            if (roleOpenAiVal != null)
            {
                return Boolean.parseBoolean(roleOpenAiVal);
            }
            final String roleVal = LangChain4jLlmSupport.trimToNull(
                this.config.getProperty("neodymium.ai." + normRole + "." + optionName, null)
            );
            if (roleVal != null)
            {
                return Boolean.parseBoolean(roleVal);
            }
        }
        final String providerVal = LangChain4jLlmSupport.trimToNull(
            this.config.getProperty("neodymium.ai.openai." + optionName, null)
        );
        if (providerVal != null)
        {
            return Boolean.parseBoolean(providerVal);
        }
        return defaultValue;
    }

    /**
     * Resolves the effective reasoning effort for OpenAI-compatible calls.
     * Unlike native Gemini, generic OpenAI-compatible endpoints (Mistral, vLLM/Hetzner, {@code gpt-4o})
     * reject unsolicited {@code reasoning_effort} fields with HTTP 400, so {@code reasoning_effort}
     * is omitted ({@link ReasoningEffort#OFF}) unless explicitly opted in via configuration.
     */
    ReasoningEffort resolveEffectiveReasoningEffort(final ReasoningEffort requestEffort, final ResponseSchema schema)
    {
        final ReasoningEffort configured = LangChain4jLlmSupport.resolveConfiguredReasoningEffort(
            this.config,
            this.role,
            LangChain4jLlmSupport.PROVIDER_OPENAI,
            schema
        );
        if (configured != null)
        {
            return configured;
        }

        if (resolveBooleanOption("sendReasoningEffort", false))
        {
            return requestEffort != null ? requestEffort : ResponseSchema.resolveReasoningEffort(schema);
        }

        return ReasoningEffort.OFF;
    }

    private int resolveInitialMaxOutputTokens(final ResponseSchema schema)
    {
        return LangChain4jLlmSupport.resolveInitialMaxOutputTokens(
            this.config,
            this.role,
            LangChain4jLlmSupport.PROVIDER_OPENAI,
            schema
        );
    }

    private int resolveMaxOutputTokensCeiling(final int initialMaxTokens)
    {
        final int configuredCeiling = this.config.getInt(
            "neodymium.ai.openai.maxOutputTokensCeiling",
            DEFAULT_MAX_OPENAI_OUTPUT_TOKENS_CEILING
        );
        final int effectiveCeiling = configuredCeiling > 0 ? configuredCeiling : DEFAULT_MAX_OPENAI_OUTPUT_TOKENS_CEILING;
        return Math.max(initialMaxTokens, effectiveCeiling);
    }

    HttpClientBuilder createDecoratedHttpClientBuilder(final Duration configuredTimeout)
    {
        final HttpClientBuilder baseBuilder = this.delegateHttpClientBuilder != null
            ? this.delegateHttpClientBuilder
            : HttpClientBuilderLoader.loadHttpClientBuilder();
        return createDecoratedHttpClientBuilder(configuredTimeout, baseBuilder);
    }

    HttpClientBuilder createDecoratedHttpClientBuilder(final Duration configuredTimeout, final HttpClientBuilder delegateBuilder)
    {
        return LangChain4jLlmSupport.createWatchdogHttpClientBuilder(
            configuredTimeout,
            delegateBuilder,
            this.config,
            timeoutRole(),
            "OpenAI",
            null,
            LOGGER
        );
    }

    /**
     * Builds an {@link OpenAiChatModel} instance with configured compatibility settings, watchdog HTTP client,
     * single-layer retry delegation ({@code maxRetries=0}), and optional custom headers.
     */
    private ChatModel buildChatModel(
        final double temperature,
        final int timeoutSeconds,
        final ResponseSchema responseSchema,
        final ReasoningEffort reasoningEffort,
        final int maxTokens
    )
    {
        final int effectiveTimeoutSeconds = timeoutSeconds > 0 ? timeoutSeconds : this.config.getTimeoutSeconds(timeoutRole());
        final Duration timeout = Duration.ofSeconds(effectiveTimeoutSeconds);

        final ReasoningEffort effort = reasoningEffort != null ? reasoningEffort : ReasoningEffort.OFF;
        final String effortString = switch (effort)
        {
            case OFF -> null;
            case LOW -> "low";
            case MEDIUM -> "medium";
            case HIGH -> "high";
        };

        final OpenAiChatModel.OpenAiChatModelBuilder builder = OpenAiChatModel.builder()
            .baseUrl(this.baseUrl)
            .modelName(this.modelName)
            .maxRetries(0)
            .returnThinking(true)
            .timeout(timeout)
            .httpClientBuilder(createDecoratedHttpClientBuilder(timeout));

        if (this.apiKey != null && !this.apiKey.isBlank())
        {
            builder.apiKey(this.apiKey);
        }

        if (this.sendTemperature)
        {
            builder.temperature(temperature);
        }

        if (this.sendMaxTokens && maxTokens > 0)
        {
            if (this.useMaxCompletionTokens)
            {
                builder.maxCompletionTokens(maxTokens);
            }
            else
            {
                builder.maxTokens(maxTokens);
            }
        }

        if (effortString != null)
        {
            builder.reasoningEffort(effortString);
        }

        if (!this.customHeaders.isEmpty())
        {
            builder.customHeaders(this.customHeaders);
        }

        if (LlmCommunicationLogger.isLoggingActive())
        {
            builder.logRequests(true);
            builder.logResponses(true);
            builder.logger(LlmCommunicationLogger.getLogger());
        }

        return builder.build();
    }

    private ChatModel getChatModel(
        final double temperature,
        final int timeoutSeconds,
        final ResponseSchema responseSchema,
        final ReasoningEffort reasoningEffort,
        final int maxTokens
    )
    {
        final double temp = temperature >= 0.0 ? temperature : 0.0;
        final int timeout = timeoutSeconds > 0 ? timeoutSeconds : this.config.getTimeoutSeconds(timeoutRole());
        final ResponseSchema schema = responseSchema != null ? responseSchema : ResponseSchema.TEXT;
        final ReasoningEffort effort = reasoningEffort != null ? reasoningEffort : ReasoningEffort.OFF;
        final int effectiveMaxTokens = this.sendMaxTokens ? maxTokens : 0;
        final boolean isLoggingActive = LlmCommunicationLogger.isLoggingActive();
        final String cacheKey = String.format(
            Locale.ROOT,
            "%s:%s:%.2f:%b:%d:%s:%s:%d:%b:%b",
            this.baseUrl,
            this.modelName,
            temp,
            this.sendTemperature,
            timeout,
            schema.name(),
            effort.name(),
            effectiveMaxTokens,
            this.useMaxCompletionTokens,
            isLoggingActive
        );
        return this.modelCache.computeIfAbsent(cacheKey, k -> this.modelFactory.create(temp, timeout, schema, effort, effectiveMaxTokens));
    }

    @Override
    public LlmResponse chat(final LlmRequest rawRequest) throws IOException
    {
        final SanitizedPayload sanitizedPayload = LlmSanitizerHelper.sanitizeRequest(rawRequest);
        final LlmRequest request = LlmSanitizerHelper.toSanitizedRequest(rawRequest, sanitizedPayload);

        final ChatRequest chatRequest = LangChain4jLlmSupport.buildChatRequest(
            request,
            MAPPER,
            this.visionEnabled,
            true,
            this.forceStrictToolCallIds,
            null,
            LOGGER
        );

        final ResponseSchema effectiveSchema = request.responseSchema() != null ? request.responseSchema() : ResponseSchema.TEXT;
        final int initialMaxTokens = resolveInitialMaxOutputTokens(effectiveSchema);
        final ReasoningEffort initialEffort = resolveEffectiveReasoningEffort(request.reasoningEffort(), effectiveSchema);

        final int[] firstReasoningHolder = new int[] { -1 };
        final LlmResponse firstAttempt = executeSingleChatAttempt(
            chatRequest,
            request.temperature(),
            request.timeoutSeconds(),
            effectiveSchema,
            initialEffort,
            initialMaxTokens,
            firstReasoningHolder
        );

        if (!firstAttempt.isTruncated())
        {
            return LlmSanitizerHelper.unmaskResponse(firstAttempt, sanitizedPayload.maskToVariableMap());
        }

        final int firstReasoning = firstReasoningHolder[0];
        LOGGER.warn("⚠️ OpenAI-compatible response truncated because maxOutputTokens ({}) was reached (finishReason: {}, reasoningEffort: {}, reasoningTokens: {}). Model: {}, BaseUrl: {}, Usage: {}",
            this.sendMaxTokens ? initialMaxTokens : "server-default", firstAttempt.finishReason(), initialEffort,
            firstReasoning >= 0 ? firstReasoning : "unknown", this.modelName, this.baseUrl, firstAttempt.tokenUsage());

        if (!this.sendMaxTokens)
        {
            return LlmSanitizerHelper.unmaskResponse(firstAttempt, sanitizedPayload.maskToVariableMap());
        }

        final int ceiling = resolveMaxOutputTokensCeiling(initialMaxTokens);
        final int retryMaxTokens = initialMaxTokens >= ceiling
            ? initialMaxTokens
            : (int) Math.min((long) initialMaxTokens * 2L, ceiling);
        final boolean reasoningDominated = firstReasoning >= 0 && firstReasoning >= (initialMaxTokens / 2);
        final ReasoningEffort retryEffort = (reasoningDominated || retryMaxTokens == initialMaxTokens)
            ? LangChain4jLlmSupport.stepDownReasoningEffort(initialEffort)
            : initialEffort;

        if (retryMaxTokens == initialMaxTokens && retryEffort == initialEffort)
        {
            LOGGER.warn("⚠️ OpenAI-compatible truncation recovery skipped: already at maxOutputTokens ({}) and reasoningEffort ({}).",
                initialMaxTokens, initialEffort);
            return LlmSanitizerHelper.unmaskResponse(firstAttempt, sanitizedPayload.maskToVariableMap());
        }

        LOGGER.warn("🔄 Retrying OpenAI-compatible request once after LENGTH truncation with maxOutputTokens={} (was {}) and reasoningEffort={} (was {}).",
            retryMaxTokens, initialMaxTokens, retryEffort, initialEffort);

        final int[] retryReasoningHolder = new int[] { -1 };
        final LlmResponse retryAttempt = executeSingleChatAttempt(
            chatRequest,
            request.temperature(),
            request.timeoutSeconds(),
            effectiveSchema,
            retryEffort,
            retryMaxTokens,
            retryReasoningHolder
        );

        final TokenUsage combinedUsage = LangChain4jLlmSupport.combineTokenUsage(firstAttempt.tokenUsage(), retryAttempt.tokenUsage());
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
            LOGGER.warn("⚠️ OpenAI-compatible retry attempt also truncated at maxOutputTokens ({}) and reasoningEffort ({}) (finishReason: {}, reasoningTokens: {}).",
                retryMaxTokens, retryEffort, combinedResponse.finishReason(), retryReasoningHolder[0] >= 0 ? retryReasoningHolder[0] : "unknown");
        }

        return LlmSanitizerHelper.unmaskResponse(combinedResponse, sanitizedPayload.maskToVariableMap());
    }

    private LlmResponse executeSingleChatAttempt(
        final ChatRequest chatRequest,
        final double temperature,
        final int timeoutSeconds,
        final ResponseSchema schema,
        final ReasoningEffort effort,
        final int maxTokens,
        final int[] reasoningTokensOut
    ) throws IOException
    {
        try
        {
            return LlmRetryHelper.executeWithRetry(() ->
            {
                try
                {
                    final ChatModel activeModel = getChatModel(temperature, timeoutSeconds, schema, effort, maxTokens);
                    final ChatResponse response = activeModel.chat(chatRequest);
                    final FinishReason finishReason = response.finishReason();
                    final boolean truncated = finishReason == FinishReason.LENGTH;
                    final String finishReasonName = finishReason != null ? finishReason.name() : null;

                    final var usage = response.tokenUsage();
                    reasoningTokensOut[0] = extractReasoningTokens(usage);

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
                    final List<ToolCall> toolCalls = LangChain4jLlmSupport.parseToolCalls(
                        aiMsg,
                        truncated,
                        MAPPER,
                        null,
                        LOGGER
                    );
                    final String thinking = (aiMsg != null && aiMsg.thinking() != null && !aiMsg.thinking().isBlank())
                        ? aiMsg.thinking()
                        : null;
                    final String content = (aiMsg != null && aiMsg.text() != null) ? aiMsg.text() : "";
                    return new LlmResponse(content, mappedUsage, this.modelName, toolCalls, thinking, truncated, finishReasonName);
                }
                catch (final IOException ioEx)
                {
                    throw ioEx;
                }
                catch (final Exception e)
                {
                    throw new IOException(e.getMessage(), e);
                }
            });
        }
        catch (final IOException e)
        {
            throw new IOException("Failed to execute OpenAI-compatible chat request (" + this.baseUrl + "): " + e.getMessage(), e);
        }
    }

    int extractCachedTokens(final Object usage)
    {
        if (usage == null)
        {
            return 0;
        }
        if (usage instanceof final OpenAiTokenUsage openAiUsage)
        {
            final OpenAiTokenUsage.InputTokensDetails details = openAiUsage.inputTokensDetails();
            if (details != null && details.cachedTokens() != null)
            {
                return details.cachedTokens().intValue();
            }
            return 0;
        }
        try
        {
            final Method detailsMethod = usage.getClass().getMethod("inputTokensDetails");
            final Object details = detailsMethod.invoke(usage);
            if (details != null)
            {
                final Method cachedMethod = details.getClass().getMethod("cachedTokens");
                final Object cached = cachedMethod.invoke(details);
                if (cached instanceof final Number number)
                {
                    return number.intValue();
                }
            }
        }
        catch (final Exception e)
        {
            // Silent fallback
        }
        return 0;
    }

    int extractReasoningTokens(final Object usage)
    {
        if (usage == null)
        {
            return -1;
        }
        if (usage instanceof final OpenAiTokenUsage openAiUsage)
        {
            final OpenAiTokenUsage.OutputTokensDetails details = openAiUsage.outputTokensDetails();
            if (details != null && details.reasoningTokens() != null)
            {
                return details.reasoningTokens().intValue();
            }
            return -1;
        }
        try
        {
            final Method detailsMethod = usage.getClass().getMethod("outputTokensDetails");
            final Object details = detailsMethod.invoke(usage);
            if (details != null)
            {
                final Method reasoningMethod = details.getClass().getMethod("reasoningTokens");
                final Object reasoning = reasoningMethod.invoke(details);
                if (reasoning instanceof final Number number)
                {
                    return number.intValue();
                }
            }
        }
        catch (final Exception e)
        {
            // Silent fallback
        }
        return -1;
    }

    @Override
    public Set<LlmCapability> getCapabilities()
    {
        if (this.visionEnabled)
        {
            return EnumSet.of(
                LlmCapability.TEXT_ONLY,
                LlmCapability.VISION,
                LlmCapability.VERIFICATION,
                LlmCapability.LINTER
            );
        }
        return EnumSet.of(
            LlmCapability.TEXT_ONLY,
            LlmCapability.VERIFICATION,
            LlmCapability.LINTER
        );
    }
}
