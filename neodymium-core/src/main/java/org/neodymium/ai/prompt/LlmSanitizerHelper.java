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
package org.neodymium.ai.prompt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.neodymium.ai.client.ChatMessage;
import org.neodymium.ai.client.ChatMessage.Role;
import org.neodymium.ai.client.LlmRequest;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.ResponseSchema;
import org.neodymium.ai.client.SutAttachment;
import org.neodymium.ai.executor.SutState;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.util.WireImageOptimizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Helper utility for central outbound LLM request secret masking and response unmasking.
 * Applied centrally at provider dispatch time across all LLM capabilities and call sites.
 *
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
public final class LlmSanitizerHelper
{
    private static final Logger LOGGER = LoggerFactory.getLogger(LlmSanitizerHelper.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern MASKED_TOKEN_PATTERN = Pattern.compile("\\[(?:MASKED_(?:VAR|URL_PASSWORD)_[^\\]]+|REDACTED)\\]");
    private static final String REDACTED_TOKEN = "[REDACTED]";
    private static final String URL_PASSWORD_MASK_PREFIX = "[MASKED_URL_PASSWORD_";
    private static final Pattern ALREADY_MASKED_URL_PASSWORD_PATTERN = Pattern.compile(
        "^(?:(?:\\$\\{[^}]+\\})+|\\[MASKED_(?:VAR|URL_PASSWORD)_[^\\]]+\\]|\\[REDACTED\\])$"
    );
    private static final Pattern URL_CREDENTIALS_PATTERN = Pattern.compile(
        "(?i)\\b([a-z][a-z0-9+.-]*://)(\\[MASKED_VAR_[^\\]]+\\]|[^/\\s?#:@\"'<>\\\\\\[\\]\\x00-\\x1f\\x7f]+):([^/\\s?#@\"'<>\\\\\\x00-\\x1f\\x7f]+)@"
    );

    private LlmSanitizerHelper()
    {
    }

    /**
     * Sanitizes an outbound LLM request by masking sensitive session credentials in the user prompt and SUT DOM state.
     *
     * @param request the raw LLM request
     * @return a SanitizedPayload holding the sanitized prompt text and reverse variable mappings
     */
    public static SanitizedPayload sanitizeRequest(final LlmRequest request)
    {
        if (request == null)
        {
            return new SanitizedPayload(null, null, Map.of());
        }

        final ExecutionContext ctx = ExecutionContext.getActiveContext();
        if (ctx == null || ctx.getSessionData() == null)
        {
            LOGGER.warn("⚠️ [Security Warning] Outbound LLM request dispatched without active ExecutionContext bound to thread. Secret masking skipped.");
            return new SanitizedPayload(redactUrlCredentials(request.userMessage()), null, Map.of());
        }

        final SutState lastState = (SutState) ctx.getTransientData().get(ExecutionContext.KEY_LAST_STATE);
        final DefaultContextSanitizer sanitizer = new DefaultContextSanitizer();
        final Object stepObj = ctx.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
        final PlaybookStep activeStep = stepObj instanceof final PlaybookStep ps ? ps : null;
        final Set<String> knownPlaceholderKeys = collectKnownPlaceholderKeys(ctx.getSessionData(), activeStep);
        final Set<String> baseReversibleKeys = resolveStepReversibleSensitiveKeys(ctx);
        final boolean allowPromptKeyPromotion = allowsPromptSecretPromotion(request);
        final Set<String> matchedPromptKeys = new LinkedHashSet<>();
        final SanitizedPayload basePayload = sanitizer.sanitize(
            request.userMessage(), lastState, ctx.getSessionData(), baseReversibleKeys, matchedPromptKeys, knownPlaceholderKeys, allowPromptKeyPromotion);
        if (allowPromptKeyPromotion)
        {
            recordPromptMaskedSensitiveKeys(ctx, matchedPromptKeys);
        }

        if (request.messages() == null || request.messages().isEmpty())
        {
            return basePayload;
        }

        boolean hasEarlierDistinctUserMessage = false;
        for (final ChatMessage msg : request.messages())
        {
            if (msg.role() == Role.USER && msg.content() != null && !msg.content().equals(request.userMessage()))
            {
                hasEarlierDistinctUserMessage = true;
                break;
            }
        }
        if (!hasEarlierDistinctUserMessage)
        {
            return basePayload;
        }

        // Assign reversible [MASKED_URL_PASSWORD_N] indices strictly in chronological Role.USER order
        // so earlier turns' tokens remain monotonic and never collide when a later user turn adds another URL credential.
        final Map<String, String> chronologicalMaskMap = new LinkedHashMap<>();
        for (final Map.Entry<String, String> entry : basePayload.maskToVariableMap().entrySet())
        {
            if (entry.getKey() != null && !entry.getKey().startsWith(URL_PASSWORD_MASK_PREFIX))
            {
                chronologicalMaskMap.put(entry.getKey(), entry.getValue());
            }
        }
        final Map<String, String> sensitiveMap = ctx.getSessionData().getRawSensitiveData();
        final Set<String> effectiveReversible = resolveStepReversibleSensitiveKeys(ctx);
        String sanitizedLatestUserPrompt = basePayload.sanitizedPrompt();
        for (final ChatMessage msg : request.messages())
        {
            if (msg.role() == Role.USER && msg.content() != null)
            {
                final String varMasked;
                if (effectiveReversible != null)
                {
                    final Set<String> turnMatchedKeys = new LinkedHashSet<>();
                    varMasked = DefaultContextSanitizer.maskPromptPreservingEmbeddedDomRedaction(
                        msg.content(), sensitiveMap, effectiveReversible, turnMatchedKeys, knownPlaceholderKeys, allowPromptKeyPromotion);
                    if (allowPromptKeyPromotion)
                    {
                        recordPromptMaskedSensitiveKeys(ctx, turnMatchedKeys);
                        effectiveReversible.addAll(turnMatchedKeys);
                        for (final String key : turnMatchedKeys)
                        {
                            final String secretVal = sensitiveMap.get(key);
                            if (secretVal != null && !secretVal.isEmpty())
                            {
                                chronologicalMaskMap.put("[MASKED_VAR_" + key + "]", "${" + key + "}");
                            }
                        }
                    }
                }
                else
                {
                    final Set<String> turnMatchedKeys = new LinkedHashSet<>();
                    varMasked = maskSensitiveValues(msg.content(), sensitiveMap, null, turnMatchedKeys, knownPlaceholderKeys);
                    for (final String key : turnMatchedKeys)
                    {
                        final String secretVal = sensitiveMap.get(key);
                        if (secretVal != null && !secretVal.isEmpty())
                        {
                            chronologicalMaskMap.put("[MASKED_VAR_" + key + "]", "${" + key + "}");
                        }
                    }
                }
                final String urlMasked;
                if (effectiveReversible != null)
                {
                    urlMasked = allowPromptKeyPromotion
                        ? DefaultContextSanitizer.maskPromptUrlCredentialsPreservingUntrustedRedaction(varMasked, chronologicalMaskMap)
                        : redactUrlCredentials(varMasked);
                }
                else
                {
                    urlMasked = maskPromptUrlCredentials(varMasked, chronologicalMaskMap);
                }
                if (msg.content().equals(request.userMessage()))
                {
                    sanitizedLatestUserPrompt = urlMasked;
                }
            }
        }
        return new SanitizedPayload(sanitizedLatestUserPrompt, basePayload.sanitizedStateText(), chronologicalMaskMap);
    }

    /**
     * Creates a new LlmRequest replacing the user prompt with the sanitized prompt text,
     * preserving multi-turn messages, tools, and attachments while optimizing binary images for the wire.
     *
     * @param original the original raw LlmRequest
     * @param payload the sanitized payload
     * @return the sanitized LlmRequest
     */
    public static LlmRequest toSanitizedRequest(final LlmRequest original, final SanitizedPayload payload)
    {
        if (original == null || payload == null)
        {
            return original;
        }
        if (payload.sanitizedPrompt() == null
            && (original.messages() == null || original.messages().isEmpty())
            && (original.attachments() == null || original.attachments().isEmpty()))
        {
            return original;
        }

        final ExecutionContext ctx = ExecutionContext.getActiveContext();
        final SessionData sessionData = ctx != null ? ctx.getSessionData() : null;
        final Map<String, String> sensitiveMap = sessionData != null
            ? sessionData.getRawSensitiveData()
            : Map.of();
        final Object stepObj = ctx != null ? ctx.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP) : null;
        final PlaybookStep activeStep = stepObj instanceof final PlaybookStep ps ? ps : null;
        final Set<String> knownPlaceholderKeys = collectKnownPlaceholderKeys(sessionData, activeStep);
        final Set<String> reversibleKeys = resolveStepReversibleSensitiveKeys(ctx);
        final boolean allowPromptKeyPromotion = allowsPromptSecretPromotion(original);
        final MaskingContext untrustedMaskingContext = createMaskingContext(sensitiveMap, reversibleKeys, knownPlaceholderKeys);
        final Map<String, String> urlPasswordToToken = extractUrlPasswordToTokenMap(payload.maskToVariableMap());

        final List<SutAttachment> sanitizedAttachments = sanitizeAttachments(original.attachments(), untrustedMaskingContext, urlPasswordToToken);
        final List<SutAttachment> wireAttachments = WireImageOptimizer.optimize(sanitizedAttachments);

        final List<ChatMessage> updatedMessages;
        if (original.messages() != null && !original.messages().isEmpty())
        {
            updatedMessages = new ArrayList<>();
            for (final ChatMessage msg : original.messages())
            {
                final List<SutAttachment> sanitizedMsgAtts = sanitizeAttachments(msg.attachments(), untrustedMaskingContext, urlPasswordToToken);
                final List<SutAttachment> optimizedMsgAtts = (sanitizedMsgAtts != null && !sanitizedMsgAtts.isEmpty())
                    ? WireImageOptimizer.optimize(sanitizedMsgAtts)
                    : sanitizedMsgAtts;

                String sanitizedContent = msg.content();
                if (msg.role() == Role.USER && sanitizedContent != null && sanitizedContent.equals(original.userMessage())
                    && payload.sanitizedPrompt() != null)
                {
                    sanitizedContent = payload.sanitizedPrompt();
                }
                else if (sanitizedContent != null)
                {
                    if (msg.role() == Role.USER && reversibleKeys != null)
                    {
                        final String domMasked = DefaultContextSanitizer.maskPromptPreservingEmbeddedDomRedaction(
                            sanitizedContent, sensitiveMap, reversibleKeys, null, knownPlaceholderKeys, allowPromptKeyPromotion);
                        if (!allowPromptKeyPromotion)
                        {
                            sanitizedContent = redactUrlCredentials(domMasked, null);
                        }
                        else
                        {
                            final int untrustedIdx = DefaultContextSanitizer.findEmbeddedUntrustedPageIndex(domMasked);
                            if (untrustedIdx < 0)
                            {
                                sanitizedContent = redactUrlCredentials(domMasked, urlPasswordToToken);
                            }
                            else if (untrustedIdx == 0)
                            {
                                sanitizedContent = redactUrlCredentials(domMasked, null);
                            }
                            else
                            {
                                final String prefix = domMasked.substring(0, untrustedIdx);
                                final String suffix = domMasked.substring(untrustedIdx);
                                sanitizedContent = redactUrlCredentials(prefix, urlPasswordToToken)
                                    + redactUrlCredentials(suffix, null);
                            }
                        }
                    }
                    else
                    {
                        sanitizedContent = maskJsonOrTextContent(sanitizedContent, untrustedMaskingContext, urlPasswordToToken);
                    }
                }

                List<ToolCall> sanitizedToolCalls = msg.toolCalls();
                if (sanitizedToolCalls != null && !sanitizedToolCalls.isEmpty())
                {
                    List<ToolCall> updatedCalls = null;
                    for (int i = 0; i < sanitizedToolCalls.size(); i++)
                    {
                        final ToolCall tc = sanitizedToolCalls.get(i);
                        if (tc.arguments() != null && tc.arguments().isObject())
                        {
                            final ObjectNode argsCopy = ((ObjectNode) tc.arguments()).deepCopy();
                            final boolean changed = maskObjectNode(argsCopy, untrustedMaskingContext, urlPasswordToToken, true);
                            if (changed)
                            {
                                if (updatedCalls == null)
                                {
                                    updatedCalls = new ArrayList<>(sanitizedToolCalls);
                                }
                                updatedCalls.set(i, new ToolCall(tc.callId(), tc.toolName(), argsCopy));
                            }
                        }
                    }
                    if (updatedCalls != null)
                    {
                        sanitizedToolCalls = updatedCalls;
                    }
                }

                if (!Objects.equals(sanitizedContent, msg.content())
                    || sanitizedToolCalls != msg.toolCalls()
                    || optimizedMsgAtts != msg.attachments())
                {
                    updatedMessages.add(new ChatMessage(
                        msg.role(),
                        sanitizedContent,
                        sanitizedToolCalls,
                        msg.toolCallId(),
                        msg.toolName(),
                        optimizedMsgAtts
                    ));
                }
                else
                {
                    updatedMessages.add(msg);
                }
            }
        }
        else
        {
            updatedMessages = List.of();
        }

        return new LlmRequest(
            updatedMessages,
            original.tools(),
            wireAttachments,
            original.responseSchema(),
            original.temperature(),
            original.timeoutSeconds(),
            original.reasoningEffort()
        );
    }

    /**
     * Unmasks returned LLM response content and tool call arguments by mapping format-preserving placeholders back to variable references.
     *
     * @param response the raw LLM response
     * @param maskMap the reverse variable map ([MASKED_VAR_key] -> ${key})
     * @return the unmasked LlmResponse
     */
    public static LlmResponse unmaskResponse(final LlmResponse response, final Map<String, String> maskMap)
    {
        if (response == null || maskMap == null || maskMap.isEmpty())
        {
            return response;
        }

        // Restore only [MASKED_VAR_*] -> ${var} in free-text content/thinking; keep [MASKED_URL_PASSWORD_N]
        // masked outside ToolCall arguments so raw hardcoded URL passwords never leak into logs, thoughts, or reports.
        String content = response.content();
        if (content != null)
        {
            for (final Map.Entry<String, String> entry : maskMap.entrySet())
            {
                if (entry.getKey() != null && !entry.getKey().startsWith(URL_PASSWORD_MASK_PREFIX))
                {
                    content = content.replace(entry.getKey(), entry.getValue());
                }
            }
        }

        final List<ToolCall> unmaskedToolCalls;
        if (response.hasToolCalls())
        {
            unmaskedToolCalls = new ArrayList<>();
            for (final ToolCall tc : response.toolCalls())
            {
                if (tc.arguments() != null)
                {
                    final JsonNode argsCopy = tc.arguments().deepCopy();
                    final JsonNode unmaskedNode = unmaskJsonNode(argsCopy, maskMap);
                    unmaskedToolCalls.add(new ToolCall(tc.callId(), tc.toolName(), unmaskedNode));
                }
                else
                {
                    unmaskedToolCalls.add(tc);
                }
            }
        }
        else
        {
            unmaskedToolCalls = List.of();
        }

        String thinking = response.thinking();
        if (thinking != null)
        {
            for (final Map.Entry<String, String> entry : maskMap.entrySet())
            {
                if (entry.getKey() != null && !entry.getKey().startsWith(URL_PASSWORD_MASK_PREFIX))
                {
                    thinking = thinking.replace(entry.getKey(), entry.getValue());
                }
            }
        }

        return new LlmResponse(
            content,
            response.tokenUsage(),
            response.modelName(),
            unmaskedToolCalls,
            thinking,
            response.truncated(),
            response.finishReason()
        );
    }

    /**
     * Masks sensitive values in the provided content using format-preserving placeholders {@code [MASKED_VAR_key]}.
     * Sorts secrets by length descending to prevent partial substring leaks, and protects existing
     * {@code [MASKED_VAR_...]} tokens from recursive self-masking when secret values are substrings of variable keys.
     *
     * @param content the raw text or JSON string to sanitize
     * @param sensitiveMap map of variable keys to raw secret values
     * @return sanitized string with secrets masked, or the original content if null or empty
     */
    public static String maskSensitiveValues(final String content, final Map<String, String> sensitiveMap)
    {
        return maskSensitiveValues(content, sensitiveMap, null, null);
    }

    /**
     * Masks sensitive values in the provided content, emitting reversible {@code [MASKED_VAR_key]}
     * tokens for keys in {@code reversibleKeys} and one-way {@code [REDACTED]} for all other sensitive keys.
     * Passing {@code null} for {@code reversibleKeys} keeps all keys reversible (legacy mode).
     *
     * @param content the raw text or JSON string to sanitize
     * @param sensitiveMap map of variable keys to raw secret values
     * @param reversibleKeys optional set of keys allowed to emit reversible tokens, or {@code null}
     * @return sanitized string with secrets masked
     */
    public static String maskSensitiveValues(
            final String content,
            final Map<String, String> sensitiveMap,
            final Set<String> reversibleKeys)
    {
        return maskSensitiveValues(content, sensitiveMap, reversibleKeys, null);
    }

    static String maskSensitiveValues(
            final String content,
            final Map<String, String> sensitiveMap,
            final Set<String> reversibleKeys,
            final Set<String> matchedKeysOut)
    {
        return maskSensitiveValues(content, sensitiveMap, reversibleKeys, matchedKeysOut, null);
    }

    /**
     * Masks sensitive values in the provided content, emitting reversible {@code [MASKED_VAR_key]}
     * tokens for keys in {@code reversibleKeys} and one-way {@code [REDACTED]} for all other sensitive keys,
     * while preserving known {@code ${var}} placeholders verbatim even when a secret matches a key segment.
     *
     * @param content the raw text or JSON string to sanitize
     * @param sensitiveMap map of variable keys to raw secret values
     * @param reversibleKeys optional set of keys allowed to emit reversible tokens, or {@code null}
     * @param matchedKeysOut optional set collecting reversible keys matched during masking, or {@code null}
     * @param knownPlaceholderKeys optional set of known placeholder keys preserved verbatim inside {@code ${...}}
     * @return sanitized string with secrets masked
     */
    public static String maskSensitiveValues(
            final String content,
            final Map<String, String> sensitiveMap,
            final Set<String> reversibleKeys,
            final Set<String> matchedKeysOut,
            final Set<String> knownPlaceholderKeys)
    {
        if (content == null || content.isEmpty() || sensitiveMap == null || sensitiveMap.isEmpty())
        {
            return content;
        }

        final MaskingContext context = createMaskingContext(sensitiveMap, reversibleKeys, knownPlaceholderKeys);
        return context != null ? context.mask(content, matchedKeysOut) : content;
    }

    /**
     * Collects known placeholder variable names from {@link SessionData} and optionally the active
     * {@link PlaybookStep} so unexpanded {@code ${var}} references are preserved verbatim even if a
     * secret's value happens to equal a variable name segment (e.g., {@code user.password = "password"}).
     *
     * @param data active session data, or {@code null}
     * @param step optional active playbook step
     * @return set of known placeholder variable keys
     */
    public static Set<String> collectKnownPlaceholderKeys(final SessionData data, final PlaybookStep step)
    {
        if (data == null)
        {
            return Collections.emptySet();
        }
        final Set<String> keys = new LinkedHashSet<>();
        for (final String k : data.getStaticEntries().keySet())
        {
            if (k != null && !k.isBlank())
            {
                keys.add(k);
            }
        }
        for (final String k : data.getDynamicEntries().keySet())
        {
            if (k != null && !k.isBlank())
            {
                keys.add(k);
            }
        }
        final Map<String, String> rawSensitive = data.getRawSensitiveData();
        if (rawSensitive != null)
        {
            for (final String k : rawSensitive.keySet())
            {
                if (k != null && !k.isBlank())
                {
                    keys.add(k);
                }
            }
        }
        if (step != null)
        {
            keys.addAll(SanitizationContext.forStep(step, data).getAllowlistedVariables());
        }
        return keys;
    }

    /**
     * Resolves the set of sensitive variable keys eligible for reversible {@code [MASKED_VAR_key]}
     * tokens for the active {@link PlaybookStep} in {@code ctx}, or {@code null} if no active
     * {@link PlaybookStep} is bound (legacy unscoped behavior).
     *
     * @param ctx active execution context
     * @return set of step-referenced and prompt-matched sensitive keys, or {@code null} if unscoped
     */
    public static Set<String> resolveStepReversibleSensitiveKeys(final ExecutionContext ctx)
    {
        if (ctx == null || ctx.getSessionData() == null)
        {
            return null;
        }
        final Object stepObj = ctx.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
        if (!(stepObj instanceof final PlaybookStep step))
        {
            return null;
        }
        final SanitizationContext sanitizationCtx = SanitizationContext.forStep(step, ctx.getSessionData());
        final Set<String> keys = new LinkedHashSet<>(sanitizationCtx.getReferencedSensitiveKeys());
        final Object promptMaskedObj = ctx.getTransientData().get(ExecutionContext.KEY_PROMPT_MASKED_SENSITIVE_VARS);
        if (promptMaskedObj instanceof final Set<?> promptSet)
        {
            for (final Object k : promptSet)
            {
                if (k instanceof final String s && !s.isEmpty())
                {
                    keys.add(s);
                }
            }
        }
        return keys;
    }

    private static boolean allowsPromptSecretPromotion(final LlmRequest request)
    {
        if (request == null || request.responseSchema() == null)
        {
            return true;
        }
        final ResponseSchema schema = request.responseSchema();
        return schema != ResponseSchema.JUDGE
            && schema != ResponseSchema.ASSERTION
            && schema != ResponseSchema.LINTER;
    }

    @SuppressWarnings("unchecked")
    private static void recordPromptMaskedSensitiveKeys(final ExecutionContext ctx, final Set<String> matchedKeys)
    {
        if (ctx == null || matchedKeys == null || matchedKeys.isEmpty())
        {
            return;
        }
        final Set<String> stored = (Set<String>) ctx.getTransientData().computeIfAbsent(
            ExecutionContext.KEY_PROMPT_MASKED_SENSITIVE_VARS,
            k -> ConcurrentHashMap.newKeySet()
        );
        stored.addAll(matchedKeys);
    }

    /**
     * Masks raw sensitive session variable values and redacts inline URL userinfo passwords
     * in human-facing log, warning, and exception strings.
     *
     * @param content the text to mask
     * @param sessionData active session data carrying sensitive keys, or {@code null}
     * @return the masked text, or the original text if {@code content} is null/empty
     */
    public static String maskSensitiveForDisplay(final String content, final SessionData sessionData)
    {
        if (content == null || content.isEmpty())
        {
            return content;
        }
        String result = content;
        if (sessionData != null)
        {
            final Map<String, String> sensitiveMap = sessionData.getRawSensitiveData();
            if (sensitiveMap != null && !sensitiveMap.isEmpty())
            {
                final Set<String> knownPlaceholderKeys = collectKnownPlaceholderKeys(sessionData, null);
                result = maskSensitiveValues(result, sensitiveMap, null, null, knownPlaceholderKeys);
            }
        }
        return redactUrlCredentials(result);
    }

    /**
     * Redacts inline URL credentials ({@code scheme://user:password@host}) by replacing the password segment
     * with {@code [REDACTED]}, while preserving passwords that are already masked ({@code [MASKED_...]},
     * {@code [REDACTED]}) or unexpanded variable placeholders ({@code ${...}}).
     *
     * @param content the text content to scan
     * @return content with unmasked inline URL passwords redacted
     */
    public static String redactUrlCredentials(final String content)
    {
        return redactUrlCredentials(content, null);
    }

    private static String redactUrlCredentials(final String content, final Map<String, String> urlPasswordToToken)
    {
        if (content == null || content.isEmpty() || !content.contains("://") || !content.contains("@"))
        {
            return content;
        }

        final Matcher matcher = URL_CREDENTIALS_PATTERN.matcher(content);
        if (!matcher.find())
        {
            return content;
        }

        matcher.reset();
        final StringBuilder sb = new StringBuilder(content.length());
        while (matcher.find())
        {
            final String scheme = matcher.group(1);
            final String username = matcher.group(2);
            final String password = matcher.group(3);
            if (isAlreadyMaskedUrlPassword(password))
            {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0)));
            }
            else
            {
                final String replacementToken = (urlPasswordToToken != null)
                    ? urlPasswordToToken.getOrDefault(password, "[REDACTED]")
                    : "[REDACTED]";
                matcher.appendReplacement(sb, Matcher.quoteReplacement(scheme + username + ":" + replacementToken + "@"));
            }
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /**
     * Masks inline URL credentials ({@code scheme://user:password@host}) in trusted user prompt text using
     * reversible indexed tokens ({@code [MASKED_URL_PASSWORD_1]}, etc.) recorded in {@code maskToValueMap},
     * while preserving already-masked tokens and {@code ${...}} placeholders.
     *
     * @param content the trusted user prompt text to scan
     * @param maskToValueMap mutable reverse mapping receiving {@code [MASKED_URL_PASSWORD_N] -> rawPassword}
     * @return prompt text with unmasked inline URL passwords replaced by reversible tokens
     */
    public static String maskPromptUrlCredentials(final String content, final Map<String, String> maskToValueMap)
    {
        if (content == null || content.isEmpty() || maskToValueMap == null || !content.contains("://") || !content.contains("@"))
        {
            return content;
        }

        final Matcher matcher = URL_CREDENTIALS_PATTERN.matcher(content);
        if (!matcher.find())
        {
            return content;
        }

        final Map<String, String> passwordToToken = new HashMap<>();
        int nextIndex = 1;
        for (final Map.Entry<String, String> entry : maskToValueMap.entrySet())
        {
            final String key = entry.getKey();
            if (key != null && key.startsWith(URL_PASSWORD_MASK_PREFIX) && key.endsWith("]"))
            {
                passwordToToken.put(entry.getValue(), key);
                final String numPart = key.substring(URL_PASSWORD_MASK_PREFIX.length(), key.length() - 1);
                try
                {
                    final int idx = Integer.parseInt(numPart);
                    if (idx >= nextIndex)
                    {
                        nextIndex = idx + 1;
                    }
                }
                catch (final NumberFormatException ignored)
                {
                }
            }
        }

        matcher.reset();
        final StringBuilder sb = new StringBuilder(content.length());
        while (matcher.find())
        {
            final String scheme = matcher.group(1);
            final String username = matcher.group(2);
            final String password = matcher.group(3);
            if (isAlreadyMaskedUrlPassword(password))
            {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0)));
            }
            else
            {
                String token = passwordToToken.get(password);
                if (token == null)
                {
                    token = URL_PASSWORD_MASK_PREFIX + nextIndex++ + "]";
                    passwordToToken.put(password, token);
                    maskToValueMap.put(token, password);
                }
                matcher.appendReplacement(sb, Matcher.quoteReplacement(scheme + username + ":" + token + "@"));
            }
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private static boolean isAlreadyMaskedUrlPassword(final String password)
    {
        return password != null && ALREADY_MASKED_URL_PASSWORD_PATTERN.matcher(password).matches();
    }

    private static Map<String, String> extractUrlPasswordToTokenMap(final Map<String, String> maskToValueMap)
    {
        if (maskToValueMap == null || maskToValueMap.isEmpty())
        {
            return Map.of();
        }
        Map<String, String> result = null;
        for (final Map.Entry<String, String> entry : maskToValueMap.entrySet())
        {
            final String token = entry.getKey();
            final String rawPass = entry.getValue();
            if (token != null && token.startsWith(URL_PASSWORD_MASK_PREFIX) && token.endsWith("]")
                && rawPass != null && !rawPass.isEmpty())
            {
                if (result == null)
                {
                    result = new HashMap<>();
                }
                result.putIfAbsent(rawPass, token);
            }
        }
        return result != null ? result : Map.of();
    }

    private static List<SutAttachment> sanitizeAttachments(
        final List<SutAttachment> attachments,
        final MaskingContext maskingContext,
        final Map<String, String> urlPasswordToToken)
    {
        if (attachments == null || attachments.isEmpty())
        {
            return attachments;
        }

        List<SutAttachment> updated = null;
        for (int i = 0; i < attachments.size(); i++)
        {
            final SutAttachment att = attachments.get(i);
            if (att.base64Data() != null && att.mediaType() != null && !att.mediaType().startsWith("image/"))
            {
                try
                {
                    final String decoded = new String(Base64.getDecoder().decode(att.base64Data()), StandardCharsets.UTF_8);
                    final String sanitized = applyTextMasking(decoded, maskingContext, urlPasswordToToken);
                    if (!sanitized.equals(decoded))
                    {
                        if (updated == null)
                        {
                            updated = new ArrayList<>(attachments);
                        }
                        final String encoded = Base64.getEncoder().encodeToString(sanitized.getBytes(StandardCharsets.UTF_8));
                        updated.set(i, new SutAttachment(att.mediaType(), att.filePath(), encoded));
                    }
                }
                catch (final Exception ignored)
                {
                    // Preserve original attachment if decoding fails
                }
            }
        }
        return updated != null ? updated : attachments;
    }

    private static String applyTextMasking(
        final String content,
        final MaskingContext maskingContext,
        final Map<String, String> urlPasswordToToken)
    {
        if (content == null || content.isEmpty())
        {
            return content;
        }
        final String masked = maskingContext != null ? maskingContext.mask(content) : content;
        return redactUrlCredentials(masked, urlPasswordToToken);
    }

    private static JsonNode unmaskJsonNode(final JsonNode node, final Map<String, String> maskMap)
    {
        if (node == null)
        {
            return null;
        }
        if (node.isObject())
        {
            final ObjectNode obj = (ObjectNode) node;
            final List<String> fieldNames = new ArrayList<>();
            final Iterator<String> it = obj.fieldNames();
            while (it.hasNext())
            {
                fieldNames.add(it.next());
            }
            for (final String key : fieldNames)
            {
                final JsonNode child = obj.get(key);
                if (child.isTextual())
                {
                    final String original = child.asText();
                    final String unmasked = replaceAllMaskTokens(original, maskMap);
                    if (!unmasked.equals(original))
                    {
                        obj.put(key, unmasked);
                    }
                }
                else if (child.isObject() || child.isArray())
                {
                    unmaskJsonNode(child, maskMap);
                }
            }
            return obj;
        }
        if (node.isArray())
        {
            final ArrayNode arr = (ArrayNode) node;
            for (int i = 0; i < arr.size(); i++)
            {
                final JsonNode element = arr.get(i);
                if (element.isTextual())
                {
                    final String original = element.asText();
                    final String unmasked = replaceAllMaskTokens(original, maskMap);
                    if (!unmasked.equals(original))
                    {
                        arr.set(i, arr.textNode(unmasked));
                    }
                }
                else if (element.isObject() || element.isArray())
                {
                    unmaskJsonNode(element, maskMap);
                }
            }
            return arr;
        }
        return node;
    }

    private static String replaceAllMaskTokens(final String input, final Map<String, String> maskMap)
    {
        String result = input;
        // Pass 1: expand [MASKED_URL_PASSWORD_*] tokens first in case a hardcoded URL password contained an
        // inner [MASKED_VAR_*] substring that needs to be unmasked in Pass 2.
        for (final Map.Entry<String, String> entry : maskMap.entrySet())
        {
            if (entry.getKey() != null && entry.getKey().startsWith(URL_PASSWORD_MASK_PREFIX))
            {
                result = result.replace(entry.getKey(), entry.getValue());
            }
        }
        // Pass 2: expand remaining [MASKED_VAR_*] -> ${var} tokens.
        for (final Map.Entry<String, String> entry : maskMap.entrySet())
        {
            if (entry.getKey() != null && !entry.getKey().startsWith(URL_PASSWORD_MASK_PREFIX))
            {
                result = result.replace(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }

    /**
     * Immutable compilation context holding the pre-compiled regex pattern and secret-to-token map
     * for masking sensitive values across multiple calls and JSON AST traversal without recompiling.
     *
     * @param pattern compiled regex pattern alternating existing tokens, {@code ${...}} placeholders,
     *                boundary-delimited secrets, and fallback one-way redaction patterns
     * @param secretToToken mapping from plaintext secret string to masked token e.g. {@code [MASKED_VAR_key]}
     * @param secretToReversibleKey mapping from boundary-delimited secret string to its reversible key name
     * @param protectedPlaceholderKeys known variable keys whose {@code ${key}} placeholder syntax is preserved verbatim
     */
    private record MaskingContext(
            Pattern pattern,
            Map<String, String> secretToToken,
            Map<String, String> secretToReversibleKey,
            Set<String> protectedPlaceholderKeys)
    {
        /**
         * Replaces occurrences of secrets in the given content with their corresponding masked tokens,
         * preserving any pre-existing masked or redacted tokens and known {@code ${var}} placeholders
         * without re-masking them.
         *
         * @param content text content to mask
         * @return masked content
         */
        String mask(final String content)
        {
            return mask(content, null);
        }

        String mask(final String content, final Set<String> matchedKeysOut)
        {
            if (content == null || content.isEmpty())
            {
                return content;
            }

            final Matcher matcher = this.pattern.matcher(content);
            final StringBuilder sb = new StringBuilder();
            while (matcher.find())
            {
                if (matcher.group(1) != null)
                {
                    // Group 1: Pre-existing [MASKED_VAR_...] or [REDACTED] token - preserve as-is
                    matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(1)));
                }
                else if (matcher.group(2) != null)
                {
                    // Group 2: ${...} span — preserve known ${var} keys verbatim; mask secrets inside unknown ${...}
                    final String fullToken = matcher.group(0);
                    final String placeholderKey = matcher.group(2);
                    if (this.secretToToken.containsKey(fullToken))
                    {
                        final String token = this.secretToToken.get(fullToken);
                        if (matchedKeysOut != null && this.secretToReversibleKey != null)
                        {
                            final String key = this.secretToReversibleKey.get(fullToken);
                            if (key != null)
                            {
                                matchedKeysOut.add(key);
                            }
                        }
                        matcher.appendReplacement(sb, Matcher.quoteReplacement(token != null ? token : fullToken));
                    }
                    else if (this.protectedPlaceholderKeys != null && this.protectedPlaceholderKeys.contains(placeholderKey))
                    {
                        matcher.appendReplacement(sb, Matcher.quoteReplacement(fullToken));
                    }
                    else
                    {
                        final String maskedInner = mask(placeholderKey, matchedKeysOut);
                        matcher.appendReplacement(sb, Matcher.quoteReplacement("${" + maskedInner + "}"));
                    }
                }
                else if (matcher.group(3) != null)
                {
                    // Group 3: Boundary-delimited secret match (reversible for referenced keys, [REDACTED] otherwise)
                    final String matchedSecret = matcher.group(3);
                    final String token = this.secretToToken.get(matchedSecret);
                    if (matchedKeysOut != null && this.secretToReversibleKey != null)
                    {
                        final String key = this.secretToReversibleKey.get(matchedSecret);
                        if (key != null)
                        {
                            matchedKeysOut.add(key);
                        }
                    }
                    matcher.appendReplacement(sb, Matcher.quoteReplacement(token != null ? token : matchedSecret));
                }
                else
                {
                    // Group 4: Non-trivial or encoding-delimited fallback secret -> strictly one-way [REDACTED]
                    matcher.appendReplacement(sb, REDACTED_TOKEN);
                }
            }
            matcher.appendTail(sb);
            return sb.toString();
        }
    }

    /**
     * Checks whether a sensitive secret value is non-trivial enough to justify unconditional
     * one-way {@code [REDACTED]} scrubbing when concatenated or URL/escape-delimited.
     * Short purely numeric values (e.g. a 4-digit PIN like {@code "9017"}) require explicit boundaries
     * so unrelated numbers (e.g. order IDs or SKUs) are not corrupted mid-number.
     *
     * @param secret raw secret value
     * @return {@code true} if the secret is at least 8 chars, or at least 6 chars with a non-digit character
     */
    static boolean isNonTrivialSecret(final String secret)
    {
        if (secret == null || secret.isEmpty())
        {
            return false;
        }
        final int len = secret.length();
        if (len >= 8)
        {
            return true;
        }
        if (len >= 6)
        {
            for (int i = 0; i < len; )
            {
                final int cp = secret.codePointAt(i);
                if (!Character.isDigit(cp))
                {
                    return true;
                }
                i += Character.charCount(cp);
            }
        }
        return false;
    }

    /**
     * Builds an immutable {@link MaskingContext} from the given sensitive map with Unicode
     * alphanumeric edge boundaries for reversible {@code [MASKED_VAR_key]} tokens and
     * unconditional / encoding-delimited one-way {@code [REDACTED]} fallback scrubbing for
     * concatenated or escaped secrets.
     *
     * @param sensitiveMap map of variable names to secret values
     * @param reversibleKeys optional set of keys producing reversible {@code [MASKED_VAR_key]} tokens,
     *                       or {@code null} to treat all keys as reversible
     * @param knownPlaceholderKeys optional set of known variable names preserved verbatim inside {@code ${...}}
     * @return compiled masking context, or {@code null} if no non-empty secrets exist
     */
    private static MaskingContext createMaskingContext(
            final Map<String, String> sensitiveMap,
            final Set<String> reversibleKeys,
            final Set<String> knownPlaceholderKeys)
    {
        if (sensitiveMap == null || sensitiveMap.isEmpty())
        {
            return null;
        }

        final List<Map.Entry<String, String>> sortedEntries = new ArrayList<>();
        for (final Map.Entry<String, String> entry : sensitiveMap.entrySet())
        {
            if (entry.getValue() != null && !entry.getValue().isEmpty())
            {
                sortedEntries.add(entry);
            }
        }

        if (sortedEntries.isEmpty())
        {
            return null;
        }

        // Sort by secret length descending, preferring reversible keys on ties, then alphabetically by key.
        sortedEntries.sort((a, b) -> {
            final int cmp = Integer.compare(b.getValue().length(), a.getValue().length());
            if (cmp != 0)
            {
                return cmp;
            }
            if (reversibleKeys != null)
            {
                final boolean aRev = reversibleKeys.contains(a.getKey());
                final boolean bRev = reversibleKeys.contains(b.getKey());
                if (aRev != bRev)
                {
                    return aRev ? -1 : 1;
                }
            }
            return a.getKey().compareTo(b.getKey());
        });

        final Map<String, String> secretToToken = new HashMap<>();
        final Map<String, String> secretToReversibleKey = new HashMap<>();
        final List<String> distinctSecrets = new ArrayList<>();
        for (final Map.Entry<String, String> entry : sortedEntries)
        {
            final String secret = entry.getValue();
            if (!secretToToken.containsKey(secret))
            {
                final boolean isReversible = reversibleKeys == null || reversibleKeys.contains(entry.getKey());
                secretToToken.put(secret, isReversible ? "[MASKED_VAR_" + entry.getKey() + "]" : REDACTED_TOKEN);
                if (isReversible)
                {
                    secretToReversibleKey.put(secret, entry.getKey());
                }
                distinctSecrets.add(secret);
            }
        }

        final Set<String> protectedPlaceholderKeys = new LinkedHashSet<>();
        for (final String key : sensitiveMap.keySet())
        {
            if (key != null && !key.isBlank())
            {
                protectedPlaceholderKeys.add(key);
            }
        }
        if (reversibleKeys != null)
        {
            for (final String key : reversibleKeys)
            {
                if (key != null && !key.isBlank())
                {
                    protectedPlaceholderKeys.add(key);
                }
            }
        }
        if (knownPlaceholderKeys != null)
        {
            for (final String key : knownPlaceholderKeys)
            {
                if (key != null && !key.isBlank())
                {
                    protectedPlaceholderKeys.add(key);
                }
            }
        }

        final StringBuilder patternBuilder = new StringBuilder();
        patternBuilder.append('(').append(MASKED_TOKEN_PATTERN.pattern()).append(")|\\$\\{([^{}]+)\\}|(");
        for (int i = 0; i < distinctSecrets.size(); i++)
        {
            if (i > 0)
            {
                patternBuilder.append('|');
            }
            patternBuilder.append(wrapWithAlphanumericBoundaries(distinctSecrets.get(i)));
        }
        patternBuilder.append(')');

        final List<String> fallbackPatterns = new ArrayList<>();
        for (final String secret : distinctSecrets)
        {
            if (isNonTrivialSecret(secret))
            {
                fallbackPatterns.add(Pattern.quote(secret));
            }
            else if (Character.isLetterOrDigit(secret.codePointAt(0)))
            {
                fallbackPatterns.add(wrapWithEncodingLeftBoundary(secret));
            }
        }
        if (!fallbackPatterns.isEmpty())
        {
            patternBuilder.append("|(");
            for (int i = 0; i < fallbackPatterns.size(); i++)
            {
                if (i > 0)
                {
                    patternBuilder.append('|');
                }
                patternBuilder.append(fallbackPatterns.get(i));
            }
            patternBuilder.append(')');
        }

        final Pattern pattern = Pattern.compile(patternBuilder.toString());
        return new MaskingContext(pattern, secretToToken, secretToReversibleKey, Collections.unmodifiableSet(protectedPlaceholderKeys));
    }

    private static String wrapWithAlphanumericBoundaries(final String secret)
    {
        final StringBuilder sb = new StringBuilder();
        final int firstCp = secret.codePointAt(0);
        final int lastCp = secret.codePointBefore(secret.length());
        if (Character.isLetterOrDigit(firstCp))
        {
            sb.append("(?<![\\p{L}\\p{N}])");
        }
        sb.append(Pattern.quote(secret));
        if (Character.isLetterOrDigit(lastCp))
        {
            sb.append("(?![\\p{L}\\p{N}])");
        }
        return sb.toString();
    }

    private static String wrapWithEncodingLeftBoundary(final String secret)
    {
        final StringBuilder sb = new StringBuilder();
        sb.append("(?:(?<=%[0-9A-Fa-f]{2})|(?<=\\\\[nrtbf\"'\\\\])|(?<=\\\\u[0-9A-Fa-f]{4}))");
        sb.append(Pattern.quote(secret));
        final int lastCp = secret.codePointBefore(secret.length());
        if (Character.isLetterOrDigit(lastCp))
        {
            sb.append("(?![\\p{L}\\p{N}])");
        }
        return sb.toString();
    }

    /**
     * Sanitizes sensitive values within text or structured JSON content.
     * If the content is valid JSON (object or array), values inside JSON string literals are masked
     * while preserving JSON syntax without corrupting boolean, numeric, or structural literals.
     * Non-JSON or malformed content falls back to pattern-based text masking.
     * Inline URL credentials are also redacted even when {@code sensitiveMap} is empty.
     *
     * @param content the raw string or JSON payload
     * @param sensitiveMap map of variable names to secret values
     * @return masked content with valid JSON preserved where applicable
     */
    public static String maskJsonOrTextContent(final String content, final Map<String, String> sensitiveMap)
    {
        return maskJsonOrTextContent(content, sensitiveMap, (Set<String>) null);
    }

    /**
     * Sanitizes sensitive values within text or structured JSON content using optional step-scoped reversibility.
     * Keys in {@code reversibleKeys} emit {@code [MASKED_VAR_key]}, while unreferenced sensitive keys emit
     * one-way {@code [REDACTED]}.
     *
     * @param content the raw string or JSON payload
     * @param sensitiveMap map of variable names to secret values
     * @param reversibleKeys optional set of reversible keys, or {@code null} for legacy all-reversible mode
     * @return masked content with valid JSON preserved where applicable
     */
    public static String maskJsonOrTextContent(
            final String content,
            final Map<String, String> sensitiveMap,
            final Set<String> reversibleKeys)
    {
        return maskJsonOrTextContent(content, sensitiveMap, reversibleKeys, null);
    }

    /**
     * Sanitizes sensitive values within text or structured JSON content using optional step-scoped reversibility
     * while preserving known {@code ${var}} placeholder references verbatim.
     *
     * @param content the raw string or JSON payload
     * @param sensitiveMap map of variable names to secret values
     * @param reversibleKeys optional set of reversible keys, or {@code null} for legacy all-reversible mode
     * @param knownPlaceholderKeys optional set of known variable names preserved verbatim inside {@code ${...}}
     * @return masked content with valid JSON preserved where applicable
     */
    public static String maskJsonOrTextContent(
            final String content,
            final Map<String, String> sensitiveMap,
            final Set<String> reversibleKeys,
            final Set<String> knownPlaceholderKeys)
    {
        if (content == null || content.isBlank())
        {
            return content;
        }

        final MaskingContext maskingContext = (sensitiveMap != null && !sensitiveMap.isEmpty())
            ? createMaskingContext(sensitiveMap, reversibleKeys, knownPlaceholderKeys)
            : null;
        return maskJsonOrTextContent(content, maskingContext, null);
    }

    private static String maskJsonOrTextContent(
        final String content,
        final MaskingContext maskingContext,
        final Map<String, String> urlPasswordToToken)
    {
        if (content == null || content.isBlank())
        {
            return content;
        }

        int sepIndex = content.lastIndexOf("\n\n");
        while (sepIndex != -1)
        {
            final String leadingPart = content.substring(0, sepIndex);
            final String trimmedLeading = leadingPart.trim();
            if ((trimmedLeading.startsWith("{") && trimmedLeading.endsWith("}")) || (trimmedLeading.startsWith("[") && trimmedLeading.endsWith("]")))
            {
                final String maskedLeading = maskJsonString(leadingPart, maskingContext, urlPasswordToToken);
                if (maskedLeading != null)
                {
                    final String trailingPart = content.substring(sepIndex + 2);
                    return maskedLeading + "\n\n" + applyTextMasking(trailingPart, maskingContext, urlPasswordToToken);
                }
            }
            sepIndex = content.lastIndexOf("\n\n", sepIndex - 1);
        }

        final String trimmed = content.trim();
        if ((trimmed.startsWith("{") && trimmed.endsWith("}")) || (trimmed.startsWith("[") && trimmed.endsWith("]")))
        {
            final String masked = maskJsonString(content, maskingContext, urlPasswordToToken);
            if (masked != null)
            {
                return masked;
            }
        }

        return applyTextMasking(content, maskingContext, urlPasswordToToken);
    }

    private static String maskJsonString(
        final String jsonContent,
        final MaskingContext maskingContext,
        final Map<String, String> urlPasswordToToken)
    {
        try
        {
            // In-place AST mutation is safe here because readTree produces a freshly parsed,
            // locally scoped JsonNode tree, avoiding an unnecessary deepCopy allocation.
            final JsonNode tree = MAPPER.readTree(jsonContent);
            if (tree.isObject())
            {
                final ObjectNode obj = (ObjectNode) tree;
                final boolean modified = maskObjectNode(obj, maskingContext, urlPasswordToToken, false);
                return modified ? MAPPER.writeValueAsString(obj) : jsonContent;
            }
            else if (tree.isArray())
            {
                final ArrayNode arr = (ArrayNode) tree;
                final boolean modified = maskArrayNode(arr, maskingContext, urlPasswordToToken, false);
                return modified ? MAPPER.writeValueAsString(arr) : jsonContent;
            }
        }
        catch (final Exception ignored)
        {
            // Fall back to text masking if JSON parsing or serialization fails
        }
        return null;
    }

    private static boolean maskObjectNode(
        final ObjectNode objectNode,
        final MaskingContext context,
        final Map<String, String> urlPasswordToToken,
        final boolean maskToolInputFields)
    {
        boolean changed = false;
        final List<String> fieldNames = new ArrayList<>();
        final Iterator<String> it = objectNode.fieldNames();
        while (it.hasNext())
        {
            fieldNames.add(it.next());
        }

        for (final String key : fieldNames)
        {
            final JsonNode child = objectNode.get(key);
            if (child.isTextual())
            {
                final String original = child.asText();
                String masked = applyTextMasking(original, context, urlPasswordToToken);
                if (urlPasswordToToken != null && !urlPasswordToToken.isEmpty()
                    && (SessionData.isSensitiveKey(key)
                        || (maskToolInputFields && ("text".equals(key) || "value".equals(key)))))
                {
                    final String urlPassToken = urlPasswordToToken.get(masked);
                    if (urlPassToken != null)
                    {
                        masked = urlPassToken;
                    }
                }
                if (!masked.equals(original))
                {
                    objectNode.put(key, masked);
                    changed = true;
                }
            }
            else if (child.isObject())
            {
                if (maskObjectNode((ObjectNode) child, context, urlPasswordToToken, maskToolInputFields))
                {
                    changed = true;
                }
            }
            else if (child.isArray())
            {
                if (maskArrayNode((ArrayNode) child, context, urlPasswordToToken, maskToolInputFields))
                {
                    changed = true;
                }
            }
        }
        return changed;
    }

    private static boolean maskArrayNode(
        final ArrayNode arrayNode,
        final MaskingContext context,
        final Map<String, String> urlPasswordToToken,
        final boolean maskToolInputFields)
    {
        boolean changed = false;
        for (int i = 0; i < arrayNode.size(); i++)
        {
            final JsonNode element = arrayNode.get(i);
            if (element.isTextual())
            {
                final String original = element.asText();
                final String masked = applyTextMasking(original, context, urlPasswordToToken);
                if (!masked.equals(original))
                {
                    arrayNode.set(i, arrayNode.textNode(masked));
                    changed = true;
                }
            }
            else if (element.isObject())
            {
                if (maskObjectNode((ObjectNode) element, context, urlPasswordToToken, maskToolInputFields))
                {
                    changed = true;
                }
            }
            else if (element.isArray())
            {
                if (maskArrayNode((ArrayNode) element, context, urlPasswordToToken, maskToolInputFields))
                {
                    changed = true;
                }
            }
        }
        return changed;
    }
}
