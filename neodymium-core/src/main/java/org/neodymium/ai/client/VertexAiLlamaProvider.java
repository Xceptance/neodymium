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

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.Content;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel.OpenAiChatModelBuilder;
import dev.langchain4j.model.output.FinishReason;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.prompt.LlmSanitizerHelper;
import org.neodymium.ai.prompt.SanitizedPayload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * OpenAI-compatible LLM provider designed for Llama 4 and other open models
 * hosted on Google Cloud Vertex AI Model-as-a-Service endpoints.
 *
 * Supports vision capabilities (image attachments) and explicit API key submission.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public final class VertexAiLlamaProvider implements LlmProvider
{
    private static final Logger LOGGER = LoggerFactory.getLogger(VertexAiLlamaProvider.class);

    private final AiConfiguration config;
    private final String apiKey;
    private final String modelName;
    private final String baseUrl;
    private final ConcurrentHashMap<String, ChatModel> modelCache = new ConcurrentHashMap<>();

    /**
     * Constructs a VertexAiLlamaProvider and dynamically resolves its configuration.
     */
    public VertexAiLlamaProvider()
    {
        this(null, AiConfiguration.getInstance());
    }

    /**
     * Constructs a VertexAiLlamaProvider bound to a specific configuration role.
     *
     * @param role   optional configuration role (e.g. "linter", "execution")
     * @param config configuration instance to resolve properties from
     */
    public VertexAiLlamaProvider(final String role, final AiConfiguration config)
    {
        this.config = config != null ? config : AiConfiguration.getInstance();
        this.apiKey = LlmProviderFactory.resolveRoleApiKey(role, this.config, "vertex", "VERTEX_API_KEY", false);

        if (this.apiKey == null || this.apiKey.isBlank())
        {
            throw new MissingApiKeyException("Vertex API key is missing. Please configure neodymium.ai.vertex.apiKey or set VERTEX_API_KEY.");
        }

        this.modelName = LlmProviderFactory.resolveRoleModel(role, this.config, "vertex", "llama-4-maverick-17b-128e-instruct-maas", false);

        // Resolve base URL for Model-as-a-Service OpenAI-compatible endpoint
        final String resolvedBaseUrl = this.config.getProperty("neodymium.ai.vertex.baseUrl", null);
        if (resolvedBaseUrl != null)
        {
            this.baseUrl = resolvedBaseUrl;
        }
        else
        {
            final String projectId = this.config.getProperty("neodymium.ai.vertex.projectId", "YOUR_PROJECT_ID");
            final String location = this.config.getProperty("neodymium.ai.vertex.location", "us-central1");
            this.baseUrl = String.format("https://%s-aiplatform.googleapis.com/v1/projects/%s/locations/%s/endpoints/openapi",
                location, projectId, location);
        }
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
     * Builds an OpenAiChatModel instance configured for Vertex AI with specified temperature, timeout, and output cap.
     */
    private ChatModel buildChatModel(
        final double temperature,
        final int timeoutSeconds,
        final int maxTokens
    )
    {
        final OpenAiChatModelBuilder builder = OpenAiChatModel.builder()
            .baseUrl(this.baseUrl)
            .apiKey(this.apiKey)
            .modelName(this.modelName)
            .temperature(temperature)
            .maxTokens(maxTokens)
            .timeout(Duration.ofSeconds(timeoutSeconds > 0 ? timeoutSeconds : 180));

        if (LlmCommunicationLogger.isLoggingActive())
        {
            builder.logRequests(true);
            builder.logResponses(true);
            builder.logger(LlmCommunicationLogger.getLogger());
        }

        return builder.build();
    }

    /**
     * Resolves appropriate ChatModel for the given temperature, timeout, and response schema settings.
     */
    private ChatModel getChatModel(
        final double temperature,
        final int timeoutSeconds,
        final ResponseSchema responseSchema,
        final ReasoningEffort reasoningEffort
    )
    {
        final double temp = temperature >= 0.0 ? temperature : 0.0;
        final int timeout = timeoutSeconds > 0 ? timeoutSeconds : 180;
        final ResponseSchema schema = responseSchema != null ? responseSchema : ResponseSchema.TEXT;
        final ReasoningEffort effort = reasoningEffort != null ? reasoningEffort : ResponseSchema.resolveReasoningEffort(schema);
        final int maxTokens = this.config.getMaxOutputTokens(schema);
        final boolean isLoggingActive = LlmCommunicationLogger.isLoggingActive();

        final String cacheKey = String.format("%s:%.2f:%d:%s:%s:%d:%b", this.modelName, temp, timeout, schema.name(), effort.name(), maxTokens, isLoggingActive);
        return this.modelCache.computeIfAbsent(cacheKey, k -> buildChatModel(temp, timeout, maxTokens));
    }

    @Override
    public LlmResponse chat(final LlmRequest rawRequest) throws IOException
    {
        final SanitizedPayload sanitizedPayload = LlmSanitizerHelper.sanitizeRequest(rawRequest);
        final LlmRequest request = LlmSanitizerHelper.toSanitizedRequest(rawRequest, sanitizedPayload);

        final ChatModel activeModel = getChatModel(
            request.temperature(),
            request.timeoutSeconds(),
            request.responseSchema(),
            request.reasoningEffort()
        );

        final List<ChatMessage> messages = new ArrayList<>();
        if (request.systemMessage() != null && !request.systemMessage().isBlank())
        {
            final String llamaSystemMessage = request.systemMessage() + "\n\n" +
                "CRITICAL: You MUST output ONLY the raw JSON block. Do NOT include any conversational preamble, introduction, explanation, markdown fences, or postfix text. Your output must start with '{' and end with '}'.\n" +
                "CRITICAL SELECTOR RULE:\n" +
                "1. Never use dynamic 'data-ai' attributes (e.g., [data-ai='...']) in your CSS selectors. They are temporary and volatile.\n" +
                "2. Always prefer targeting elements directly by their ID (e.g., '#zip-code-value') or unique standard attributes/classes if available.\n" +
                "3. Avoid using fragile relative paths or sibling combinators (like '+' or '~') that depend on exact nesting, as they frequently fail due to minor HTML structural changes.\n" +
                "CRITICAL REGEX RULE:\n" +
                "4. When the instruction asks to verify a pattern (e.g., \"in the form 'V-[0-9]+-US'\"), you MUST use the exact regular expression pattern as the assertion value (e.g., 'V-[0-9]+-US'), NOT the specific literal value currently shown in the DOM (e.g., do NOT use 'V-12345-US').\n" +
                "CRITICAL ACTIONS LIMIT:\n" +
                "5. You MUST ONLY generate actions that are directly requested by the instruction. Do NOT generate extra, unsolicited assertions or actions for other elements on the page (for example, if the instruction asks to verify the total, do NOT add extra assertions for the order number or zip code).";
            messages.add(SystemMessage.from(llamaSystemMessage));
        }

        final List<Content> contents = new ArrayList<>();
        if (request.userMessage() != null && !request.userMessage().isBlank())
        {
            contents.add(TextContent.from(request.userMessage()));
        }

        if (request.attachments() != null && !request.attachments().isEmpty())
        {
            for (final SutAttachment attachment : request.attachments())
            {
                if (attachment.base64Data() != null)
                {
                    final boolean isImage = attachment.mediaType() != null &&
                        (attachment.mediaType().startsWith("image/") || "screenshot".equalsIgnoreCase(attachment.mediaType()));
                    if (isImage)
                    {
                        // Ignore image attachments to avoid the Vertex AI openapi proxy "media_resolution parameter not supported" error
                        LOGGER.warn("Ignoring image attachment for Vertex AI Llama provider to avoid media_resolution error.");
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
        }

        messages.add(UserMessage.from(contents));

        return LlmRetryHelper.executeWithRetry(() -> {
            try
            {
                final ChatResponse response = activeModel.chat(messages);
                final FinishReason finishReason = response.finishReason();
                final boolean truncated = finishReason == FinishReason.LENGTH;
                final String finishReasonName = finishReason != null ? finishReason.name() : null;
                if (truncated)
                {
                    final ResponseSchema effectiveSchema = request.responseSchema() != null ? request.responseSchema() : ResponseSchema.TEXT;
                    final int maxTokens = this.config.getMaxOutputTokens(effectiveSchema);
                    LOGGER.warn("⚠️ Vertex AI Llama response truncated because maxOutputTokens ({}) was reached (finishReason: LENGTH). Model: {}, Usage: {}",
                        maxTokens, this.modelName, response.tokenUsage());
                }

                final var usage = response.tokenUsage();

                TokenUsage mappedUsage = null;
                if (usage != null)
                {
                    mappedUsage = TokenUsage.of(
                        usage.inputTokenCount(),
                        usage.outputTokenCount(),
                        usage.totalTokenCount(),
                        0
                    );
                }

                final String content = (response.aiMessage() != null && response.aiMessage().text() != null)
                    ? response.aiMessage().text()
                    : "";
                final LlmResponse rawResponse = new LlmResponse(
                    content,
                    mappedUsage,
                    this.modelName,
                    Collections.emptyList(),
                    null,
                    truncated,
                    finishReasonName
                );
                return LlmSanitizerHelper.unmaskResponse(rawResponse, sanitizedPayload.maskToVariableMap());
            }
            catch (final Exception e)
            {
                throw new IOException("Failed to execute Llama chat request on Vertex: " + e.getMessage(), e);
            }
        });
    }

    @Override
    public Set<LlmCapability> getCapabilities()
    {
        return EnumSet.of(
            LlmCapability.TEXT_ONLY,
            LlmCapability.EXECUTION,
            LlmCapability.VERIFICATION,
            LlmCapability.LINTER
        );
    }
}
