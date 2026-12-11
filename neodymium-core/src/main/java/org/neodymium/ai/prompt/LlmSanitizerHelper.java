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
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.neodymium.ai.client.ChatMessage;
import org.neodymium.ai.client.ChatMessage.Role;
import org.neodymium.ai.client.LlmRequest;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.SutAttachment;
import org.neodymium.ai.executor.SutState;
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
    private static final Pattern MASKED_TOKEN_PATTERN = Pattern.compile("\\[MASKED_(?:VAR|URL_PASSWORD)_[^\\]]+\\]");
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
        final ContextSanitizer sanitizer = new DefaultContextSanitizer();
        final SanitizedPayload basePayload = sanitizer.sanitize(request.userMessage(), lastState, ctx.getSessionData());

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
        String sanitizedLatestUserPrompt = basePayload.sanitizedPrompt();
        for (final ChatMessage msg : request.messages())
        {
            if (msg.role() == Role.USER && msg.content() != null)
            {
                final String varMasked = maskSensitiveValues(msg.content(), sensitiveMap);
                final String urlMasked = maskPromptUrlCredentials(varMasked, chronologicalMaskMap);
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
        final Map<String, String> sensitiveMap = (ctx != null && ctx.getSessionData() != null)
            ? ctx.getSessionData().getRawSensitiveData()
            : Map.of();
        final MaskingContext maskingContext = createMaskingContext(sensitiveMap);
        final Map<String, String> urlPasswordToToken = extractUrlPasswordToTokenMap(payload.maskToVariableMap());

        final List<SutAttachment> sanitizedAttachments = sanitizeAttachments(original.attachments(), maskingContext, urlPasswordToToken);
        final List<SutAttachment> wireAttachments = WireImageOptimizer.optimize(sanitizedAttachments);

        final List<ChatMessage> updatedMessages;
        if (original.messages() != null && !original.messages().isEmpty())
        {
            updatedMessages = new ArrayList<>();
            for (final ChatMessage msg : original.messages())
            {
                final List<SutAttachment> sanitizedMsgAtts = sanitizeAttachments(msg.attachments(), maskingContext, urlPasswordToToken);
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
                    sanitizedContent = maskJsonOrTextContent(sanitizedContent, maskingContext, urlPasswordToToken);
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
                            final boolean changed = maskObjectNode(argsCopy, maskingContext, urlPasswordToToken, true);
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
        if (content == null || content.isEmpty() || sensitiveMap == null || sensitiveMap.isEmpty())
        {
            return content;
        }

        final MaskingContext context = createMaskingContext(sensitiveMap);
        return context != null ? context.mask(content) : content;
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
                result = maskSensitiveValues(result, sensitiveMap);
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
     * @param pattern compiled regex pattern alternating existing tokens and quoted secrets
     * @param secretToToken mapping from plaintext secret string to masked token e.g. {@code [MASKED_VAR_key]}
     */
    private record MaskingContext(Pattern pattern, Map<String, String> secretToToken)
    {
        /**
         * Replaces occurrences of secrets in the given content with their corresponding masked tokens,
         * preserving any pre-existing masked tokens without re-masking them.
         *
         * @param content text content to mask
         * @return masked content
         */
        String mask(final String content)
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
                    // Group 1: Pre-existing [MASKED_VAR_...] token - preserve as-is without re-masking substrings
                    matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(1)));
                }
                else
                {
                    // Group 2: Secret value match
                    final String matchedSecret = matcher.group(2);
                    final String token = this.secretToToken.get(matchedSecret);
                    matcher.appendReplacement(sb, Matcher.quoteReplacement(token != null ? token : matchedSecret));
                }
            }
            matcher.appendTail(sb);
            return sb.toString();
        }
    }

    /**
     * Builds an immutable {@link MaskingContext} from the given sensitive map.
     * Secrets are sorted length-descending to ensure longer prefixes match before shorter substrings,
     * with deterministic alphabetical tie-breaking across variable keys.
     *
     * @param sensitiveMap map of variable names to secret values
     * @return compiled masking context, or {@code null} if no non-empty secrets exist
     */
    private static MaskingContext createMaskingContext(final Map<String, String> sensitiveMap)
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

        // Sort by secret length descending so longer substrings match before shorter ones,
        // with deterministic secondary sorting by variable key to break ties identically across JVM runs.
        sortedEntries.sort((a, b) -> {
            final int cmp = Integer.compare(b.getValue().length(), a.getValue().length());
            return cmp != 0 ? cmp : a.getKey().compareTo(b.getKey());
        });

        final Map<String, String> secretToToken = new HashMap<>();
        final List<String> distinctSecrets = new ArrayList<>();
        for (final Map.Entry<String, String> entry : sortedEntries)
        {
            final String secret = entry.getValue();
            if (!secretToToken.containsKey(secret))
            {
                secretToToken.put(secret, "[MASKED_VAR_" + entry.getKey() + "]");
                distinctSecrets.add(secret);
            }
        }

        final StringBuilder patternBuilder = new StringBuilder();
        patternBuilder.append('(').append(MASKED_TOKEN_PATTERN.pattern()).append(")|(");
        for (int i = 0; i < distinctSecrets.size(); i++)
        {
            if (i > 0)
            {
                patternBuilder.append('|');
            }
            patternBuilder.append(Pattern.quote(distinctSecrets.get(i)));
        }
        patternBuilder.append(')');

        final Pattern pattern = Pattern.compile(patternBuilder.toString());
        return new MaskingContext(pattern, secretToToken);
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
        if (content == null || content.isBlank())
        {
            return content;
        }

        final MaskingContext maskingContext = (sensitiveMap != null && !sensitiveMap.isEmpty())
            ? createMaskingContext(sensitiveMap)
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
