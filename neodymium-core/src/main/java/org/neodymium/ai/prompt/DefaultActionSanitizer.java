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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.model.DomFeatureVector;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.model.SessionData.DataEntry;
import org.neodymium.ai.prompt.SelectorQuoteHelper.Span;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolCallFieldWalker;
import org.neodymium.ai.tool.ToolCallFieldWalker.FieldMeta;
import org.neodymium.ai.tool.ToolCallFieldWalker.FieldRole;
import org.neodymium.util.Neodymium;

/**
 * Default implementation of {@link ActionSanitizer}.
 * Sanitizes executed {@link Action}s, {@link ToolCall}s, and text content using strict step-scoped
 * variable allowlists when a {@link SanitizationContext} is supplied, linear word/number/percent-encoded
 * URL boundary checks, quote-aware selector span matching via {@link SelectorQuoteHelper}, and one-way
 * {@code [REDACTED]} scrubbing for unreferenced or store-excluded secrets.
 *
 * @author AI-generated: GPT-5.4
 * @author Xceptance GmbH 2026
 */
public final class DefaultActionSanitizer implements ActionSanitizer
{
    private static final String REDACTED_TOKEN = "[REDACTED]";
    private static final String SENSITIVE_SENTINEL = "[SENSITIVE_VALUE]";
    private static final int MIN_UNSCOPED_NON_SECRET_LEN = 4;
    private static final int MAX_DOM_DIGIT_SPLICE_SECRET_LEN = 6;

    private record Candidate(String key, String rawValue, boolean sensitive, boolean redactOnly, boolean explicitStepVar)
    {
        String replacement()
        {
            return this.redactOnly ? REDACTED_TOKEN : "${" + this.key + "}";
        }
    }

    /**
     * Constructs a default {@link DefaultActionSanitizer}.
     */
    public DefaultActionSanitizer()
    {
    }

    /**
     * Checks whether the characters immediately preceding {@code pos} form an ASCII percent-encoded
     * non-alphanumeric delimiter ({@code %3D}, {@code %2F}, {@code %20}, or double-encoded {@code %253D}).
     *
     * @param text string to inspect
     * @param pos  start index of a candidate token or placeholder
     * @return true if a percent-encoded non-alphanumeric delimiter immediately precedes {@code pos}
     */
    public static boolean isPercentEncodedDelimiterBefore(final String text, final int pos)
    {
        if (text == null || pos < 3 || pos > text.length())
        {
            return false;
        }
        if (text.charAt(pos - 3) == '%')
        {
            final int code = decodeHexAscii(text, pos - 2);
            if (code == '%' && decodeHexByte(text, pos) >= 0)
            {
                return false;
            }
            return code >= 0 && !Character.isLetterOrDigit(code);
        }
        if (pos >= 5 && text.startsWith("%25", pos - 5))
        {
            final int code = decodeHexAscii(text, pos - 2);
            if (code == '%' && decodeHexByte(text, pos) >= 0)
            {
                return false;
            }
            return code >= 0 && !Character.isLetterOrDigit(code);
        }
        return false;
    }

    /**
     * Checks whether the characters starting at {@code pos} form an ASCII percent-encoded
     * alphanumeric character ({@code %41}, {@code %30}, or double-encoded {@code %2541}).
     *
     * @param text string to inspect
     * @param pos  start index immediately after a candidate token or placeholder
     * @return true if a percent-encoded alphanumeric byte immediately follows {@code pos}
     */
    public static boolean isPercentEncodedAlnumAt(final String text, final int pos)
    {
        if (text == null || pos < 0 || pos + 3 > text.length() || text.charAt(pos) != '%')
        {
            return false;
        }
        int hexStart = pos + 1;
        if (pos + 5 <= text.length() && text.startsWith("%25", pos))
        {
            hexStart = pos + 3;
        }
        final int code = decodeHexAscii(text, hexStart);
        return code >= 0 && Character.isLetterOrDigit(code);
    }

    static boolean isPercentEncodedHexAt(final String text, final int hexStart)
    {
        return decodeHexByte(text, hexStart) >= 0;
    }

    static boolean isBackslashEscapeDelimiterBefore(final String text, final int pos)
    {
        if (text == null || pos < 2 || pos > text.length())
        {
            return false;
        }
        final char prev = text.charAt(pos - 1);
        if ((prev == 'n' || prev == 'r' || prev == 't' || prev == 'b' || prev == 'f')
            && hasOddBackslashRunEndingAt(text, pos - 2))
        {
            return true;
        }
        if (pos >= 6
            && text.charAt(pos - 5) == 'u'
            && hasOddBackslashRunEndingAt(text, pos - 6))
        {
            final int hiByte = decodeHexByte(text, pos - 4);
            final int loByte = decodeHexByte(text, pos - 2);
            if (hiByte >= 0 && loByte >= 0)
            {
                final int codePoint = (hiByte << 8) | loByte;
                return !Character.isLetterOrDigit(codePoint);
            }
        }
        return false;
    }

    private static boolean hasOddBackslashRunEndingAt(final String text, final int idx)
    {
        if (idx < 0 || text.charAt(idx) != '\\')
        {
            return false;
        }
        int count = 0;
        int p = idx;
        while (p >= 0 && text.charAt(p) == '\\')
        {
            count++;
            p--;
        }
        return (count & 1) == 1;
    }

    private static int decodeHexAscii(final String text, final int hexStart)
    {
        final int code = decodeHexByte(text, hexStart);
        return code >= 0 && code < 128 ? code : -1;
    }

    private static int decodeHexByte(final String text, final int hexStart)
    {
        if (hexStart < 0 || hexStart + 2 > text.length())
        {
            return -1;
        }
        final int hi = decodeAsciiHexDigit(text.charAt(hexStart));
        final int lo = decodeAsciiHexDigit(text.charAt(hexStart + 1));
        if (hi < 0 || lo < 0)
        {
            return -1;
        }
        return (hi << 4) | lo;
    }

    private static int decodeAsciiHexDigit(final char c)
    {
        if (c >= '0' && c <= '9')
        {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f')
        {
            return 10 + (c - 'a');
        }
        if (c >= 'A' && c <= 'F')
        {
            return 10 + (c - 'A');
        }
        return -1;
    }

    /**
     * Sanitizes an executed action. If {@link Action#getStepInstruction()} or {@link Action#getSubStepInstruction()}
     * contains {@code ${...}} placeholders, applies strict step-scoped sanitization; otherwise falls back to
     * boundary-safe legacy sanitization across eligible session variables.
     *
     * @param rawAction the raw executed action
     * @param data      the active session variables container
     * @return the sanitized and parameterized {@link Action} instance
     */
    @Override
    public Action sanitize(final Action rawAction, final SessionData data)
    {
        if (rawAction == null || data == null)
        {
            return rawAction;
        }
        final String stepInstr = rawAction.getStepInstruction();
        final String subInstr = rawAction.getSubStepInstruction();
        final boolean hasStepTemplate = stepInstr != null
            && stepInstr.contains("${")
            && !SanitizationContext.isSyntheticSubstepsHeader(stepInstr);
        final boolean hasSubTemplate = subInstr != null && subInstr.contains("${");
        final SanitizationContext derived;
        if (hasStepTemplate || hasSubTemplate)
        {
            final List<String> templates = new ArrayList<>(2);
            if (stepInstr != null && !stepInstr.isBlank() && !SanitizationContext.isSyntheticSubstepsHeader(stepInstr))
            {
                templates.add(stepInstr);
            }
            if (subInstr != null && !subInstr.isBlank() && !subInstr.equals(stepInstr))
            {
                templates.add(subInstr);
            }
            derived = SanitizationContext.fromTemplates(templates, data, true);
        }
        else
        {
            derived = SanitizationContext.unscoped(data);
        }
        return sanitize(rawAction, data, derived);
    }

    /**
     * Sanitizes an executed action under an explicit {@link SanitizationContext}.
     *
     * @param rawAction the raw executed action
     * @param data      the active session variables container
     * @param context   step-scoped sanitization context (or {@code null} to derive one)
     * @return the sanitized and parameterized {@link Action} instance
     */
    public Action sanitize(final Action rawAction, final SessionData data, final SanitizationContext context)
    {
        if (rawAction == null || data == null)
        {
            return rawAction;
        }
        final SanitizationContext effectiveCtx = context != null ? context : SanitizationContext.unscoped(data);
        final Action prepared = propagateNavigateTargetIfMissing(rawAction);
        final List<Candidate> baseCandidates = buildCandidates(data, effectiveCtx, Collections.emptySet(), false);
        final Action walked = ToolCallFieldWalker.walkAction(prepared, (value, role, meta) ->
            sanitizeFieldValue(value, role, meta, data, effectiveCtx, false, baseCandidates));
        return propagateNavigateTargetIfMissing(walked);
    }

    /**
     * Scrubs only sensitive session values (from {@link SessionData#getRawSensitiveData()}) in the given action
     * while preserving already-resolved non-sensitive values and action metadata.
     *
     * @param rawAction the action to scrub
     * @param data      the active session data container identifying sensitive credentials
     * @return the action with sensitive credential literals replaced by placeholders
     */
    public Action sanitizeSensitiveOnly(final Action rawAction, final SessionData data)
    {
        if (rawAction == null || data == null)
        {
            return rawAction;
        }
        final SanitizationContext unscoped = SanitizationContext.unscoped(data);
        final List<Candidate> baseCandidates = buildCandidates(data, unscoped, Collections.emptySet(), true);
        return ToolCallFieldWalker.walkAction(rawAction, (value, role, meta) ->
            sanitizeFieldValue(value, role, meta, data, unscoped, true, baseCandidates));
    }

    /**
     * Sanitizes a {@link ToolCall} under an explicit {@link SanitizationContext} across all nested arguments.
     *
     * @param call    the tool call to sanitize
     * @param data    the active session variables container
     * @param context step-scoped sanitization context
     * @return sanitized {@link ToolCall}
     */
    public ToolCall sanitizeToolCall(final ToolCall call, final SessionData data, final SanitizationContext context)
    {
        if (call == null || data == null)
        {
            return call;
        }
        final SanitizationContext effectiveCtx = context != null ? context : SanitizationContext.unscoped(data);
        final List<Candidate> baseCandidates = buildCandidates(data, effectiveCtx, Collections.emptySet(), false);
        return ToolCallFieldWalker.walkToolCall(call, (value, role, meta) ->
            sanitizeFieldValue(value, role, meta, data, effectiveCtx, false, baseCandidates));
    }

    /**
     * Scrubs only sensitive session values in a {@link ToolCall} while leaving resolved non-sensitive
     * values untouched.
     *
     * @param call the tool call to scrub
     * @param data the active session data container
     * @return scrubbed {@link ToolCall}
     */
    public ToolCall sanitizeSensitiveOnly(final ToolCall call, final SessionData data)
    {
        if (call == null || data == null)
        {
            return call;
        }
        final SanitizationContext unscoped = SanitizationContext.unscoped(data);
        final List<Candidate> baseCandidates = buildCandidates(data, unscoped, Collections.emptySet(), true);
        return ToolCallFieldWalker.walkToolCall(call, (value, role, meta) ->
            sanitizeFieldValue(value, role, meta, data, unscoped, true, baseCandidates));
    }

    /**
     * Scrubs only secrets (parameterizing allowed step secrets and redacting unreferenced secrets to
     * {@code [REDACTED]}) in an {@link Action} under an explicit {@link SanitizationContext} without touching
     * non-sensitive literals.
     *
     * @param rawAction action to scrub
     * @param data      session data container
     * @param context   step-scoped sanitization context
     * @return secret-scrubbed {@link Action}
     */
    public Action sanitizeSecretsOnly(final Action rawAction, final SessionData data, final SanitizationContext context)
    {
        if (rawAction == null || data == null)
        {
            return rawAction;
        }
        if (context == null || !context.strictStepScoped())
        {
            return sanitizeSensitiveOnly(rawAction, data);
        }
        final List<Candidate> baseCandidates = buildStepSecretsOnlyCandidates(data, context, Collections.emptySet());
        return ToolCallFieldWalker.walkAction(rawAction, (value, role, meta) ->
            sanitizeFieldValue(value, role, meta, data, context, true, baseCandidates));
    }

    /**
     * Scrubs only secrets in a {@link ToolCall} under an explicit {@link SanitizationContext} without touching
     * non-sensitive literals.
     *
     * @param call    tool call to scrub
     * @param data    session data container
     * @param context step-scoped sanitization context
     * @return secret-scrubbed {@link ToolCall}
     */
    public ToolCall sanitizeSecretsOnly(final ToolCall call, final SessionData data, final SanitizationContext context)
    {
        if (call == null || data == null)
        {
            return call;
        }
        if (context == null || !context.strictStepScoped())
        {
            return sanitizeSensitiveOnly(call, data);
        }
        final List<Candidate> baseCandidates = buildStepSecretsOnlyCandidates(data, context, Collections.emptySet());
        return ToolCallFieldWalker.walkToolCall(call, (value, role, meta) ->
            sanitizeFieldValue(value, role, meta, data, context, true, baseCandidates));
    }

    /**
     * Scrubs only secrets in a free-form text string under an explicit {@link SanitizationContext} without
     * parameterizing non-sensitive literals.
     *
     * @param input   input text
     * @param data    session data container
     * @param context step-scoped sanitization context
     * @return secret-scrubbed string
     */
    public String sanitizeSecretsOnlyText(final String input, final SessionData data, final SanitizationContext context)
    {
        if (input == null || input.isEmpty() || data == null)
        {
            return input;
        }
        final SanitizationContext effectiveCtx = context != null ? context : SanitizationContext.unscoped(data);
        final List<Candidate> baseCandidates = effectiveCtx.strictStepScoped()
            ? buildStepSecretsOnlyCandidates(data, effectiveCtx, Collections.emptySet())
            : buildCandidates(data, effectiveCtx, Collections.emptySet(), true);
        final FieldMeta meta = new FieldMeta("", "text", false, false, null, false, false);
        return sanitizeFieldValue(input, FieldRole.PROSE, meta, data, effectiveCtx, true, baseCandidates);
    }

    /**
     * Scrubs only secrets inside text, accessible name, classes, and attributes of a {@link DomFeatureVector}
     * without altering structural DOM tags, roles, or non-sensitive DOM text.
     *
     * @param vector  DOM feature vector to sanitize (may be null)
     * @param data    session data container
     * @param context step-scoped sanitization context
     * @return sanitized {@link DomFeatureVector}
     */
    public DomFeatureVector sanitizeDomFeatureVector(
            final DomFeatureVector vector,
            final SessionData data,
            final SanitizationContext context)
    {
        if (vector == null || data == null)
        {
            return vector;
        }
        final SanitizationContext effectiveCtx = context != null ? context : SanitizationContext.unscoped(data);
        final List<Candidate> baseCandidates = effectiveCtx.strictStepScoped()
            ? buildStepSecretsOnlyCandidates(data, effectiveCtx, Collections.emptySet())
            : buildCandidates(data, effectiveCtx, Collections.emptySet(), true);
        return ToolCallFieldWalker.walkDomFeatureVector(vector, (value, role, meta) ->
            sanitizeFieldValue(value, role, meta, data, effectiveCtx, true, baseCandidates));
    }

    /**
     * Sanitizes raw text content against {@link SessionData} variables.
     *
     * @param input the raw input string
     * @param data  the session data variable container
     * @return the sanitized string
     */
    public String sanitizeText(final String input, final SessionData data)
    {
        return sanitizeText(input, data, SanitizationContext.unscoped(data), Collections.emptySet());
    }

    /**
     * Sanitizes raw text content against {@link SessionData} variables, excluding specified variable keys.
     *
     * @param input        the raw input string
     * @param data         the session data variable container
     * @param excludedVars variable names that must not be used for replacement
     * @return the sanitized string
     */
    public String sanitizeText(final String input, final SessionData data, final Set<String> excludedVars)
    {
        return sanitizeText(input, data, SanitizationContext.unscoped(data), excludedVars);
    }

    /**
     * Sanitizes raw text content under an explicit {@link SanitizationContext}.
     *
     * @param input   the raw input string
     * @param data    the session data variable container
     * @param context step-scoped sanitization context
     * @return the sanitized string
     */
    public String sanitizeText(final String input, final SessionData data, final SanitizationContext context)
    {
        return sanitizeText(input, data, context, Collections.emptySet());
    }

    /**
     * Sanitizes raw text content under an explicit {@link SanitizationContext}, excluding specified keys.
     *
     * @param input        the raw input string
     * @param data         the session data variable container
     * @param context      step-scoped sanitization context
     * @param excludedVars variable names that must not be used for replacement
     * @return the sanitized string
     */
    public String sanitizeText(
            final String input,
            final SessionData data,
            final SanitizationContext context,
            final Set<String> excludedVars)
    {
        if (input == null || input.isEmpty() || data == null)
        {
            return input;
        }
        final SanitizationContext effectiveCtx = context != null ? context : SanitizationContext.unscoped(data);
        final Set<String> effectiveExcluded = excludedVars != null ? excludedVars : Collections.emptySet();
        final List<Candidate> baseCandidates = buildCandidates(data, effectiveCtx, effectiveExcluded, false);
        final FieldMeta meta = new FieldMeta("", "text", false, false, null, false, false);
        return sanitizeFieldValue(input, FieldRole.PROSE, meta, data, effectiveCtx, false, baseCandidates);
    }

    private String sanitizeFieldValue(
            final String input,
            final FieldRole role,
            final FieldMeta meta,
            final SessionData data,
            final SanitizationContext ctx,
            final boolean sensitiveOnly,
            final List<Candidate> prebuiltCandidates)
    {
        if (input == null || input.isEmpty() || meta.isVariableNameField())
        {
            return input;
        }

        final String storeTarget = meta.storeTargetVar();
        if (meta.isStoreValueField() && storeTarget != null && !storeTarget.isBlank())
        {
            final String trimmedTarget = storeTarget.trim();
            final DataEntry targetEntry = data.getEntry(trimmedTarget);
            final boolean targetIsSensitive = SessionData.isSensitiveKey(trimmedTarget)
                || (targetEntry != null && targetEntry.sensitive());
            if (targetIsSensitive
                && !REDACTED_TOKEN.equals(input)
                && !SENSITIVE_SENTINEL.equals(input)
                && !isPureDefinedPlaceholder(input, trimmedTarget, data))
            {
                return REDACTED_TOKEN;
            }
        }

        final Set<String> excluded = storeTarget != null && !storeTarget.isBlank()
            ? Set.of(storeTarget.trim())
            : Collections.emptySet();
        final List<Candidate> candidates = excluded.isEmpty()
            ? prebuiltCandidates
            : buildCandidatesWithStoreRedaction(data, ctx, excluded, storeTarget, meta.storeLiteralValue(), sensitiveOnly);
        final boolean fieldSecretsOnly = sensitiveOnly || role == FieldRole.SKIP;
        final boolean mayNeedSpliceUnwind = !fieldSecretsOnly && ctx.strictStepScoped() && input.contains("${") && data != null;
        if ((candidates == null || candidates.isEmpty()) && !mayNeedSpliceUnwind)
        {
            return input;
        }

        final Map<String, String> rawSensitiveData = mayNeedSpliceUnwind ? data.getRawSensitiveData() : Collections.emptyMap();
        final Set<String> storedVariableNames = mayNeedSpliceUnwind ? data.getStoredVariableNames() : Collections.emptySet();
        final List<Span> selectorSpans = role == FieldRole.SELECTOR
            ? SelectorQuoteHelper.findValueSpans(input)
            : Collections.emptyList();
        final List<Span> structuralSelectorSpans = role == FieldRole.SELECTOR
            ? SelectorQuoteHelper.findStructuralEnumAttributeSpans(input)
            : Collections.emptyList();

        return applyCandidatesSinglePass(
            input,
            role,
            selectorSpans,
            structuralSelectorSpans,
            candidates,
            ctx,
            rawSensitiveData,
            storedVariableNames,
            fieldSecretsOnly);
    }

    private static boolean isPureDefinedPlaceholder(
            final String input,
            final String storeTarget,
            final SessionData data)
    {
        final String trimmed = input != null ? input.trim() : "";
        if (trimmed.isEmpty() || !trimmed.startsWith("${"))
        {
            return false;
        }
        int pos = 0;
        final int len = trimmed.length();
        while (pos < len)
        {
            if (!trimmed.startsWith("${", pos))
            {
                return false;
            }
            final int closeIdx = trimmed.indexOf('}', pos + 2);
            if (closeIdx <= pos + 2)
            {
                return false;
            }
            final String key = trimmed.substring(pos + 2, closeIdx).trim();
            if (key.isEmpty() || (!key.equals(storeTarget) && data.getEntry(key) == null))
            {
                return false;
            }
            pos = closeIdx + 1;
        }
        return true;
    }

    private static List<Candidate> buildCandidatesWithStoreRedaction(
            final SessionData data,
            final SanitizationContext ctx,
            final Set<String> excluded,
            final String storeTargetVar,
            final String storeLiteralValue,
            final boolean sensitiveOnly)
    {
        final List<Candidate> filtered = sensitiveOnly && ctx.strictStepScoped()
            ? buildStepSecretsOnlyCandidates(data, ctx, excluded)
            : buildCandidates(data, ctx, excluded, sensitiveOnly);
        if (storeTargetVar == null || storeTargetVar.isBlank() || data == null)
        {
            return filtered;
        }
        final String trimmedTarget = storeTargetVar.trim();
        final DataEntry storeEntry = data.getEntry(trimmedTarget);
        final boolean isSensitive = SessionData.isSensitiveKey(trimmedTarget)
            || (storeEntry != null && storeEntry.sensitive());
        final List<Candidate> combined = new ArrayList<>(filtered);
        if (isSensitive && storeEntry != null)
        {
            final Object rawVal = data.get(trimmedTarget);
            final String strVal = rawVal != null ? String.valueOf(rawVal)
                : (storeEntry.value() != null ? String.valueOf(storeEntry.value()) : null);
            if (strVal != null
                && !strVal.isEmpty()
                && !SENSITIVE_SENTINEL.equals(strVal)
                && !REDACTED_TOKEN.equals(strVal)
                && meetsMinLengthAndNonBoolean(strVal))
            {
                combined.add(new Candidate(trimmedTarget, strVal, true, true, false));
            }
        }
        if (isSensitive
            && storeLiteralValue != null
            && !storeLiteralValue.isEmpty()
            && !SENSITIVE_SENTINEL.equals(storeLiteralValue)
            && !REDACTED_TOKEN.equals(storeLiteralValue)
            && !isPureDefinedPlaceholder(storeLiteralValue, trimmedTarget, data)
            && meetsMinLengthAndNonBoolean(storeLiteralValue)
            && !hasSensitiveCandidateWithRawValue(combined, storeLiteralValue))
        {
            combined.add(new Candidate(trimmedTarget, storeLiteralValue, true, true, false));
        }
        if (ctx.strictStepScoped())
        {
            final Map<String, String> rawSensitive = data.getRawSensitiveData();
            if (rawSensitive != null && !rawSensitive.isEmpty())
            {
                for (final Map.Entry<String, String> sensEntry : rawSensitive.entrySet())
                {
                    final String sKey = sensEntry.getKey();
                    final String sVal = sensEntry.getValue();
                    if (!isEligibleStoreRedactSecret(sKey, sVal, excluded))
                    {
                        continue;
                    }
                    if (!hasSensitiveCandidateWithRawValue(combined, sVal)
                        && !hasNonExcludedAllowedValue(data, ctx, excluded, sVal, sensitiveOnly))
                    {
                        combined.add(new Candidate(sKey, sVal, true, true, false));
                    }
                }
            }
        }
        return combined.size() == filtered.size() ? filtered : sortCandidates(combined);
    }

    private static boolean isEligibleStoreRedactSecret(
            final String key,
            final String value,
            final Set<String> excluded)
    {
        if (key == null || key.isBlank() || excluded.contains(key) || value == null || value.isEmpty())
        {
            return false;
        }
        if (SENSITIVE_SENTINEL.equals(value) || REDACTED_TOKEN.equals(value))
        {
            return false;
        }
        return meetsMinLengthAndNonBoolean(value);
    }

    private static boolean meetsMinLengthAndNonBoolean(final String value)
    {
        final String trimmed = value.trim();
        return trimmed.length() >= MIN_UNSCOPED_NON_SECRET_LEN
            && !"true".equalsIgnoreCase(trimmed)
            && !"false".equalsIgnoreCase(trimmed);
    }

    private static boolean hasSensitiveCandidateWithRawValue(final List<Candidate> candidates, final String rawValue)
    {
        for (final Candidate candidate : candidates)
        {
            if (candidate.sensitive() && rawValue.equals(candidate.rawValue()))
            {
                return true;
            }
        }
        return false;
    }

    private static boolean hasNonExcludedAllowedValue(
            final SessionData data,
            final SanitizationContext ctx,
            final Set<String> excluded,
            final String targetValue,
            final boolean sensitiveOnly)
    {
        for (final String allowedKey : ctx.allowedVariables())
        {
            if (excluded.contains(allowedKey))
            {
                continue;
            }
            final DataEntry entry = data.getEntry(allowedKey);
            if ((entry == null || !entry.sensitive()) && (sensitiveOnly || !ctx.explicitStepVariables().contains(allowedKey)))
            {
                continue;
            }
            final Object rawVal = data.get(allowedKey);
            final String resolved = rawVal != null ? String.valueOf(rawVal)
                : (entry != null && entry.value() != null ? String.valueOf(entry.value()) : null);
            if (targetValue.equals(resolved))
            {
                return true;
            }
        }
        return false;
    }

    private static String applyCandidatesSinglePass(
            final String text,
            final FieldRole role,
            final List<Span> selectorSpans,
            final List<Span> structuralSelectorSpans,
            final List<Candidate> candidates,
            final SanitizationContext ctx,
            final Map<String, String> rawSensitiveData,
            final Set<String> storedVariableNames,
            final boolean fieldSecretsOnly)
    {
        final StringBuilder result = new StringBuilder(text.length());
        final int len = text.length();
        final int urlAuthorityEnd = role == FieldRole.URL ? findUrlAuthorityEnd(text) : 0;
        int i = 0;
        boolean modified = false;
        boolean unwoundAny = false;

        while (i < len)
        {
            if (text.startsWith("${", i))
            {
                final int closeIdx = text.indexOf('}', i + 2);
                if (closeIdx > i + 2 && isValidPlaceholderKey(text, i + 2, closeIdx))
                {
                    final String placeholderKey = text.substring(i + 2, closeIdx);
                    final String unwoundSecret = !fieldSecretsOnly
                        ? tryUnwindProvenWireSplice(
                            text, i, closeIdx + 1, placeholderKey, rawSensitiveData, storedVariableNames, ctx)
                        : null;
                    if (unwoundSecret != null)
                    {
                        result.append(unwoundSecret);
                        i = closeIdx + 1;
                        modified = true;
                        unwoundAny = true;
                        continue;
                    }
                    result.append(text, i, closeIdx + 1);
                    i = closeIdx + 1;
                    continue;
                }
            }

            final Candidate matched = candidates != null && !candidates.isEmpty()
                ? findBestCandidateAt(
                    text, i, role, selectorSpans, structuralSelectorSpans, urlAuthorityEnd, candidates, ctx, fieldSecretsOnly)
                : null;
            if (matched != null)
            {
                result.append(matched.replacement());
                i += matched.rawValue().length();
                modified = true;
            }
            else
            {
                result.append(text.charAt(i));
                i++;
            }
        }

        final String firstPass = modified ? result.toString() : text;
        if (unwoundAny && !fieldSecretsOnly && candidates != null && !candidates.isEmpty())
        {
            final List<Span> unwoundSelectorSpans = role == FieldRole.SELECTOR
                ? SelectorQuoteHelper.findValueSpans(firstPass)
                : Collections.emptyList();
            final List<Span> unwoundStructuralSpans = role == FieldRole.SELECTOR
                ? SelectorQuoteHelper.findStructuralEnumAttributeSpans(firstPass)
                : Collections.emptyList();
            return applyCandidatesSinglePass(
                firstPass,
                role,
                unwoundSelectorSpans,
                unwoundStructuralSpans,
                candidates,
                ctx,
                Collections.emptyMap(),
                Collections.emptySet(),
                fieldSecretsOnly);
        }
        return firstPass;
    }

    private static String tryUnwindProvenWireSplice(
            final String text,
            final int start,
            final int end,
            final String key,
            final Map<String, String> rawSensitiveData,
            final Set<String> storedVariableNames,
            final SanitizationContext ctx)
    {
        if (!ctx.strictStepScoped()
            || ctx.allowedVariables().contains(key)
            || (storedVariableNames != null && storedVariableNames.contains(key))
            || rawSensitiveData == null
            || rawSensitiveData.isEmpty())
        {
            return null;
        }
        final String rawVal = rawSensitiveData.get(key);
        if (rawVal == null || rawVal.isEmpty())
        {
            return null;
        }
        final boolean startsAlnum = Character.isLetterOrDigit(rawVal.charAt(0));
        final boolean endsAlnum = Character.isLetterOrDigit(rawVal.charAt(rawVal.length() - 1));
        final boolean leftNotDelimiterEscape = !isPercentEncodedDelimiterBefore(text, start)
            && !isBackslashEscapeDelimiterBefore(text, start);
        final boolean leftAlnumSplice = startsAlnum
            && start > 0
            && Character.isLetterOrDigit(text.charAt(start - 1))
            && leftNotDelimiterEscape;
        final boolean rightAlnumSplice = endsAlnum
            && end < text.length()
            && (Character.isLetterOrDigit(text.charAt(end)) || isPercentEncodedAlnumAt(text, end));
        if (!leftAlnumSplice && !rightAlnumSplice)
        {
            return null;
        }

        int tokStart = start;
        while (tokStart > 0
            && Character.isLetterOrDigit(text.charAt(tokStart - 1))
            && !isPercentEncodedDelimiterBefore(text, tokStart)
            && !isBackslashEscapeDelimiterBefore(text, tokStart))
        {
            tokStart--;
        }
        int tokEnd = end;
        while (tokEnd < text.length() && Character.isLetterOrDigit(text.charAt(tokEnd)))
        {
            tokEnd++;
        }
        final String unwoundToken = text.substring(tokStart, start) + rawVal + text.substring(end, tokEnd);
        if (unwoundToken.length() > rawVal.length()
            && containsBoundedLiteralToken(ctx.stepTemplates(), unwoundToken))
        {
            return rawVal;
        }

        final boolean leftDigitSplice = start > 0 && isAsciiDigit(text.charAt(start - 1)) && leftNotDelimiterEscape;
        final boolean rightDigitSplice = end < text.length() && isAsciiDigit(text.charAt(end));
        if (rawVal.length() <= MAX_DOM_DIGIT_SPLICE_SECRET_LEN
            && isAllAsciiDigits(rawVal)
            && leftDigitSplice
            && rightDigitSplice)
        {
            return rawVal;
        }
        return null;
    }

    private static boolean isAsciiDigit(final char c)
    {
        return c >= '0' && c <= '9';
    }

    private static boolean isAllAsciiDigits(final String s)
    {
        if (s == null || s.isEmpty())
        {
            return false;
        }
        for (int i = 0; i < s.length(); i++)
        {
            if (!isAsciiDigit(s.charAt(i)))
            {
                return false;
            }
        }
        return true;
    }

    private static boolean containsBoundedLiteralToken(final List<String> templates, final String token)
    {
        if (templates == null || templates.isEmpty() || token == null || token.isEmpty())
        {
            return false;
        }
        final int tokenLen = token.length();
        final boolean startsAlnum = Character.isLetterOrDigit(token.charAt(0));
        final boolean endsAlnum = Character.isLetterOrDigit(token.charAt(tokenLen - 1));
        for (final String template : templates)
        {
            if (template == null || template.length() < tokenLen)
            {
                continue;
            }
            int fromIdx = 0;
            while (fromIdx <= template.length() - tokenLen)
            {
                final int idx = template.indexOf(token, fromIdx);
                if (idx < 0)
                {
                    break;
                }
                final int tEnd = idx + tokenLen;
                final boolean leftOk = !startsAlnum
                    || idx == 0
                    || (!Character.isLetterOrDigit(template.charAt(idx - 1))
                        && !(template.charAt(idx - 1) == '%' && isPercentEncodedHexAt(template, idx)))
                    || isPercentEncodedDelimiterBefore(template, idx)
                    || isBackslashEscapeDelimiterBefore(template, idx);
                final boolean rightOk = !endsAlnum
                    || tEnd == template.length()
                    || (!Character.isLetterOrDigit(template.charAt(tEnd)) && !isPercentEncodedAlnumAt(template, tEnd));
                if (leftOk && rightOk)
                {
                    return true;
                }
                fromIdx = idx + 1;
            }
        }
        return false;
    }

    private static int findUrlAuthorityEnd(final String text)
    {
        final int authorityStart;
        final int schemeSep = text.indexOf("://");
        if (schemeSep >= 0)
        {
            authorityStart = schemeSep + 3;
        }
        else if (text.startsWith("//"))
        {
            authorityStart = 2;
        }
        else
        {
            return 0;
        }
        for (int i = authorityStart; i < text.length(); i++)
        {
            final char c = text.charAt(i);
            if (c == '/' || c == '?' || c == '#')
            {
                return i;
            }
        }
        return text.length();
    }

    private static boolean isValidPlaceholderKey(final String text, final int start, final int end)
    {
        for (int pos = start; pos < end; pos++)
        {
            final char c = text.charAt(pos);
            if (!Character.isLetterOrDigit(c) && c != '_' && c != '.' && c != '-')
            {
                return false;
            }
        }
        return end > start;
    }

    private static Candidate findBestCandidateAt(
            final String text,
            final int pos,
            final FieldRole role,
            final List<Span> selectorSpans,
            final List<Span> structuralSelectorSpans,
            final int urlAuthorityEnd,
            final List<Candidate> candidates,
            final SanitizationContext ctx,
            final boolean fieldSecretsOnly)
    {
        final int remaining = text.length() - pos;
        for (final Candidate candidate : candidates)
        {
            if (fieldSecretsOnly && !candidate.sensitive() && !candidate.redactOnly())
            {
                continue;
            }
            final String rawVal = candidate.rawValue();
            final int valLen = rawVal.length();
            if (valLen > remaining || !text.startsWith(rawVal, pos))
            {
                continue;
            }

            if (!isCandidateLengthEligible(candidate, role, ctx))
            {
                continue;
            }

            if (!candidate.sensitive() && ctx.strictStepScoped() && candidate.explicitStepVar())
            {
                final String trimmedVal = rawVal.trim();
                final boolean isBool = "true".equalsIgnoreCase(trimmedVal) || "false".equalsIgnoreCase(trimmedVal);
                final boolean isShortUnder4 = trimmedVal.length() < MIN_UNSCOPED_NON_SECRET_LEN;
                if (isShortUnder4 || isBool)
                {
                    if (text.contains("${" + candidate.key() + "}"))
                    {
                        continue;
                    }
                    if (role == FieldRole.URL && !text.equals(rawVal) && pos < urlAuthorityEnd)
                    {
                        continue;
                    }
                    if (role == FieldRole.DATA && (trimmedVal.length() < 3 || isBool) && !text.equals(rawVal))
                    {
                        continue;
                    }
                }
            }

            if (role == FieldRole.SELECTOR)
            {
                if (SelectorQuoteHelper.isWithinSpan(structuralSelectorSpans, pos, pos + valLen))
                {
                    continue;
                }
                final boolean exactSpanMatch = SelectorQuoteHelper.matchesExactValueSpan(selectorSpans, pos, pos + valLen);
                final boolean secretTokenLeak = candidate.sensitive()
                    && passesAlnumBoundaries(text, pos, valLen, candidate);
                if (!exactSpanMatch && !secretTokenLeak)
                {
                    continue;
                }
            }
            else if (!passesAlnumBoundaries(text, pos, valLen, candidate))
            {
                continue;
            }

            return candidate;
        }
        return null;
    }

    private static boolean isCandidateLengthEligible(
            final Candidate candidate,
            final FieldRole role,
            final SanitizationContext ctx)
    {
        final String rawVal = candidate.rawValue();
        if (candidate.sensitive())
        {
            if (candidate.redactOnly())
            {
                return true;
            }
            if (ctx.strictStepScoped() && ctx.explicitStepVariables().contains(candidate.key()))
            {
                return true;
            }
            return meetsMinLengthAndNonBoolean(rawVal);
        }
        if (ctx.strictStepScoped() && candidate.explicitStepVar())
        {
            return role != FieldRole.PROSE || meetsMinLengthAndNonBoolean(rawVal);
        }
        return meetsMinLengthAndNonBoolean(rawVal);
    }

    private static boolean passesAlnumBoundaries(
            final String text,
            final int pos,
            final int valLen,
            final Candidate candidate)
    {
        if (pos > 0 && text.charAt(pos - 1) == '%' && isPercentEncodedHexAt(text, pos))
        {
            return false;
        }
        final String rawVal = candidate.rawValue();
        final boolean startsAlnum = Character.isLetterOrDigit(rawVal.charAt(0));
        final boolean endsAlnum = Character.isLetterOrDigit(rawVal.charAt(valLen - 1));
        if (startsAlnum
            && pos > 0
            && Character.isLetterOrDigit(text.charAt(pos - 1))
            && !isPercentEncodedDelimiterBefore(text, pos)
            && !isBackslashEscapeDelimiterBefore(text, pos))
        {
            return false;
        }
        final int end = pos + valLen;
        if (endsAlnum
            && end < text.length()
            && (Character.isLetterOrDigit(text.charAt(end)) || isPercentEncodedAlnumAt(text, end)))
        {
            return false;
        }
        return true;
    }

    private static List<Candidate> buildStepSecretsOnlyCandidates(
            final SessionData data,
            final SanitizationContext ctx,
            final Set<String> excludedVars)
    {
        final Map<String, Candidate> byKey = new LinkedHashMap<>();
        for (final String key : ctx.sensitiveAllowedVariables())
        {
            if (excludedVars.contains(key))
            {
                continue;
            }
            final DataEntry entry = data.getEntry(key);
            if (entry == null || entry.value() == null)
            {
                continue;
            }
            final Object resolved = data.get(key);
            final String strVal = resolved != null ? String.valueOf(resolved) : String.valueOf(entry.value());
            addCandidateIfValid(byKey, key, strVal, true, false, ctx.explicitStepVariables().contains(key), excludedVars);
        }
        for (final Map.Entry<String, String> entry : ctx.redactOnlySecrets().entrySet())
        {
            final String key = entry.getKey();
            if (!byKey.containsKey(key))
            {
                addCandidateIfValid(byKey, key, entry.getValue(), true, true, false, excludedVars);
            }
        }
        return sortCandidates(byKey.values());
    }

    private static List<Candidate> buildCandidates(
            final SessionData data,
            final SanitizationContext ctx,
            final Set<String> excludedVars,
            final boolean sensitiveOnly)
    {
        final Map<String, Candidate> byKey = new LinkedHashMap<>();

        if (sensitiveOnly)
        {
            final Map<String, String> sensitiveMap = data.getRawSensitiveData();
            if (sensitiveMap != null)
            {
                for (final Map.Entry<String, String> entry : sensitiveMap.entrySet())
                {
                    addCandidateIfValid(byKey, entry.getKey(), entry.getValue(), true, false, false, excludedVars);
                }
            }
            return sortCandidates(byKey.values());
        }

        if (ctx.strictStepScoped())
        {
            for (final String key : ctx.allowedVariables())
            {
                if (excludedVars.contains(key))
                {
                    continue;
                }
                final DataEntry entry = data.getEntry(key);
                if (entry == null || entry.value() == null)
                {
                    continue;
                }
                final Object resolved = data.get(key);
                final String strVal = resolved != null ? String.valueOf(resolved) : String.valueOf(entry.value());
                final boolean isSensitive = entry.sensitive() || ctx.sensitiveAllowedVariables().contains(key);
                addCandidateIfValid(
                    byKey,
                    key,
                    strVal,
                    isSensitive,
                    false,
                    ctx.explicitStepVariables().contains(key),
                    excludedVars);
            }

            for (final Map.Entry<String, String> entry : ctx.redactOnlySecrets().entrySet())
            {
                final String key = entry.getKey();
                if (!byKey.containsKey(key))
                {
                    addCandidateIfValid(byKey, key, entry.getValue(), true, true, false, excludedVars);
                }
            }
            return sortCandidates(byKey.values());
        }

        // Unscoped legacy fallback: snapshot maps once before iterating variables to avoid O(F*V^2) scans
        final Map<String, Object> rawDataMap = data.getAllRawDataMap();
        final Map<String, String> sensitiveMap = data.getRawSensitiveData();
        final Map<String, String> allVars = data.getAllVariables();
        Set<String> neodymiumDataKeys = Collections.emptySet();
        try
        {
            if (Neodymium.getData() != null)
            {
                neodymiumDataKeys = Neodymium.getData().keySet();
            }
        }
        catch (final Throwable ignored)
        {
        }

        for (final Map.Entry<String, String> entry : allVars.entrySet())
        {
            final String key = entry.getKey();
            final String val = entry.getValue();
            if (!isEligibleUnscopedVariable(key, val, rawDataMap, sensitiveMap, neodymiumDataKeys))
            {
                continue;
            }
            final boolean isSens = sensitiveMap != null && sensitiveMap.containsKey(key);
            addCandidateIfValid(byKey, key, val, isSens, false, false, excludedVars);
        }

        // Overlay live sensitive entries so runtime overrides in Neodymium data never retain stale getAllVariables values
        if (sensitiveMap != null)
        {
            for (final Map.Entry<String, String> sensEntry : sensitiveMap.entrySet())
            {
                addCandidateIfValid(byKey, sensEntry.getKey(), sensEntry.getValue(), true, false, false, excludedVars);
            }
        }
        return sortCandidates(byKey.values());
    }

    private static void addCandidateIfValid(
            final Map<String, Candidate> out,
            final String key,
            final String rawValue,
            final boolean sensitive,
            final boolean redactOnly,
            final boolean explicitStepVar,
            final Set<String> excludedVars)
    {
        if (key == null || key.isBlank() || rawValue == null || rawValue.isEmpty() || excludedVars.contains(key))
        {
            return;
        }
        if (SENSITIVE_SENTINEL.equals(rawValue) || REDACTED_TOKEN.equals(rawValue))
        {
            return;
        }
        out.put(key, new Candidate(key, rawValue, sensitive, redactOnly, explicitStepVar));
    }

    private static List<Candidate> sortCandidates(final Iterable<Candidate> items)
    {
        final List<Candidate> sorted = new ArrayList<>();
        for (final Candidate item : items)
        {
            sorted.add(item);
        }
        sorted.sort((a, b) ->
        {
            final int lenCmp = Integer.compare(b.rawValue().length(), a.rawValue().length());
            if (lenCmp != 0)
            {
                return lenCmp;
            }
            final int sensCmp = Boolean.compare(b.sensitive(), a.sensitive());
            if (sensCmp != 0)
            {
                return sensCmp;
            }
            final int redactCmp = Boolean.compare(a.redactOnly(), b.redactOnly());
            if (redactCmp != 0)
            {
                return redactCmp;
            }
            final int stepCmp = Boolean.compare(b.explicitStepVar(), a.explicitStepVar());
            if (stepCmp != 0)
            {
                return stepCmp;
            }
            return a.key().compareTo(b.key());
        });
        return sorted;
    }

    private static boolean isEligibleUnscopedVariable(
            final String varKey,
            final String val,
            final Map<String, Object> rawDataMap,
            final Map<String, String> sensitiveMap,
            final Set<String> neodymiumDataKeys)
    {
        if (varKey == null || varKey.isEmpty() || val == null || val.isBlank())
        {
            return false;
        }
        final String trimmedVal = val.trim();
        if ("true".equalsIgnoreCase(trimmedVal) || "false".equalsIgnoreCase(trimmedVal))
        {
            return false;
        }

        if ((rawDataMap != null && rawDataMap.containsKey(varKey))
            || (sensitiveMap != null && sensitiveMap.containsKey(varKey))
            || (neodymiumDataKeys != null && neodymiumDataKeys.contains(varKey)))
        {
            return true;
        }

        final String lowerKey = varKey.toLowerCase(Locale.ROOT);
        return !lowerKey.startsWith("neodymium.")
            && !lowerKey.startsWith("aura.")
            && !lowerKey.startsWith("selenide.")
            && !lowerKey.startsWith("webdriver.")
            && !lowerKey.startsWith("java.")
            && !lowerKey.startsWith("sun.")
            && !lowerKey.startsWith("jdk.")
            && !lowerKey.startsWith("user.")
            && !lowerKey.startsWith("os.")
            && !lowerKey.startsWith("file.")
            && !lowerKey.startsWith("path.")
            && !lowerKey.startsWith("line.")
            && !lowerKey.startsWith("awt.")
            && !varKey.startsWith("XDG_")
            && !varKey.startsWith("GNOME_")
            && !varKey.startsWith("DESKTOP_")
            && !varKey.startsWith("SESSION_")
            && !varKey.startsWith("DBUS_")
            && !varKey.startsWith("VTE_")
            && !varKey.startsWith("SSH_")
            && !varKey.startsWith("GIO_")
            && !varKey.startsWith("GTK_")
            && !varKey.startsWith("QT_")
            && !"SHELL".equals(varKey)
            && !"USER".equals(varKey)
            && !"LOGNAME".equals(varKey)
            && !"LANG".equals(varKey)
            && !"PWD".equals(varKey)
            && !"HOME".equals(varKey)
            && !"SHLVL".equals(varKey)
            && !"TERM".equals(varKey)
            && !"COLORTERM".equals(varKey)
            && !"DISPLAY".equals(varKey)
            && !"OLDPWD".equals(varKey);
    }

    private static Action propagateNavigateTargetIfMissing(final Action action)
    {
        if (action == null)
        {
            return null;
        }
        final String type = action.getType();
        if (!"NAVIGATE".equalsIgnoreCase(type) && !"GOTO".equalsIgnoreCase(type))
        {
            return action;
        }
        final String target = action.getTarget();
        final String val = action.getValue();
        if ((target == null || target.isEmpty() || "url".equalsIgnoreCase(target)) && val != null && !val.isEmpty())
        {
            return cloneActionWithTarget(action, val);
        }
        return action;
    }

    private static Action cloneActionWithTarget(final Action action, final String newTarget)
    {
        final Action copy = new Action(
            action.getType(),
            newTarget,
            new ArrayList<>(action.getValues()),
            action.getDescription(),
            action.getReasoning(),
            action.isRegex(),
            action.isNegated());
        copy.setStepInstruction(action.getStepInstruction());
        copy.setStepLine(action.getStepLine());
        copy.setStepFile(action.getStepFile());
        copy.setStepScreenshotHash(action.getStepScreenshotHash());
        copy.setAdjust(action.getAdjust());
        copy.setSelfCritique(action.getSelfCritique());
        copy.setCandidateLocators(action.getCandidateLocators() != null
            ? new ArrayList<>(action.getCandidateLocators())
            : new ArrayList<>());
        copy.setDomFeatureVector(action.getDomFeatureVector());
        copy.setDurationMs(action.getDurationMs());
        copy.setDelayMs(action.getDelayMs());
        copy.setHasElse(action.getHasElse());
        copy.setFrame(action.getFrame());
        copy.setSubStepIndex(action.getSubStepIndex());
        copy.setSubStepInstruction(action.getSubStepInstruction());
        copy.setHealed(action.isHealed());
        if (action.getExpectedTarget() != null)
        {
            copy.setExpectedTarget(action.getExpectedTarget());
        }
        copy.getParameters().putAll(action.getParameters());
        copy.setToolCall(action.getToolCall());
        copy.setCondition(action.getCondition());
        copy.setThen(action.getThen());
        copy.setElseActions(action.getElseActions());
        return copy;
    }
}
