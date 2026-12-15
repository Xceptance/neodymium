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
package org.neodymium.ai.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.model.SessionData.DataEntry;
import org.neodymium.ai.prompt.DefaultActionSanitizer.FieldKind;
import org.neodymium.ai.prompt.SanitizationContext;
import org.neodymium.ai.prompt.SelectorSyntaxHelper;
import org.neodymium.ai.prompt.SelectorSyntaxHelper.RegionKind;
import org.neodymium.ai.tool.guard.InterceptionVerdict;

/**
 * Deterministic pre-execution guard validating LLM-proposed {@code ${var}} placeholders
 * against the active step's {@link SanitizationContext} allowlist, syntactic selector rules,
 * and occurrence budget before any tool executes or records actions.
 * <p>
 * Unallowlisted or unresolvable placeholders are blocked via {@code RETRY_WITH_FEEDBACK}.
 * Allowlisted non-sensitive placeholders placed in illegal positions (bare CSS tags/classes/IDs,
 * fixed HTML/ARIA enum attributes, mid-word splices, verbatim literal splices, or over-budget
 * selector duplicates) are deterministically unwound to their resolved literal value in zero
 * extra turns, while misplaced sensitive variables are rejected via {@code RETRY_WITH_FEEDBACK}
 * without exposing plaintext secrets.
 * </p>
 *
 * @author AI-generated: Claude Opus 4.6
 * @author Xceptance GmbH 2026
 */
public final class ToolCallPlaceholderGuard
{
    private static final Pattern VARIABLE_PATTERN = Pattern.compile("\\$\\{([^}]+)\\}");

    private static final Pattern SENTINEL_TOKEN_PATTERN = Pattern.compile(
        "(?i)\\[(?:SENSITIVE_VALUE|REDACTED|MASKED_VAR_[^\\]]+|MASKED_URL_PASSWORD_[^\\]]+)\\]|%5B(?:SENSITIVE_VALUE|REDACTED)%5D"
    );

    private static final Pattern QUOTED_PURE_PLACEHOLDER_PATTERN = Pattern.compile(
        "^(['\"])(\\$\\{([^}]+)\\})\\1$"
    );

    private static final Set<String> TOOL_SKIP_ENUM_FIELDS = Set.of(
        "state", "expectedState", "states", "operator", "mode",
        "direction", "button", "comparison", "matchMode", "action", "type",
        "tool", "toolName"
    );

    private static final Set<String> TOOL_URL_FIELDS = Set.of(
        "url", "expectedUrl"
    );

    private static final Set<String> URL_SYNONYM_FIELDS = Set.of(
        "target", "locator", "selector"
    );

    private static final Set<String> TOOL_DATA_FIELDS = Set.of(
        "text", "value", "values", "expectedText", "expectedValue", "expectedTitle",
        "title", "label", "option", "keys", "key", "username", "password"
    );

    private static final Set<String> TOOL_SELECTOR_FIELDS = Set.of(
        "selector", "target", "locator", "frame", "frameSelector", "frameId"
    );

    /**
     * Outcome of {@link ToolCallPlaceholderGuard#validateAndSanitize}.
     *
     * @param allowed true if the tool call may proceed (possibly with unwound non-sensitive arguments)
     * @param effectiveCall the original or unwound {@link ToolCall}
     * @param feedbackMessage human/LLM-readable feedback when blocked
     * @param rejectionResult pre-formatted {@link ToolResult} error payload when blocked
     */
    public record GuardResult(
        boolean allowed,
        ToolCall effectiveCall,
        String feedbackMessage,
        ToolResult rejectionResult
    )
    {
        /**
         * Creates an allowed guard result carrying the effective tool call.
         *
         * @param call effective tool call
         * @return allowed {@link GuardResult}
         */
        public static GuardResult allow(final ToolCall call)
        {
            return new GuardResult(true, call, null, null);
        }

        /**
         * Creates a retry-with-feedback rejection result.
         *
         * @param callId tool call identifier
         * @param reason feedback message explaining why placeholders were rejected
         * @param recommendation actionable guidance for the next turn
         * @return blocked {@link GuardResult}
         */
        public static GuardResult retryWithFeedback(final String callId, final String reason, final String recommendation)
        {
            final InterceptionVerdict verdict = InterceptionVerdict.retryWithFeedback(callId, reason, recommendation);
            return new GuardResult(false, null, reason, verdict.rejectionResult());
        }
    }

    private ToolCallPlaceholderGuard()
    {
    }

    /**
     * Validates and sanitizes placeholders in {@code call} against {@code context} and {@code sessionData}.
     *
     * @param call normalized tool call proposed by the LLM
     * @param context step-scoped (or unscoped) {@link SanitizationContext}
     * @param sessionData active session data
     * @param promptMaskedSensitiveVars sensitive variable keys already matched defensively in the outbound prompt
     * @return {@link GuardResult} indicating whether execution may proceed
     */
    public static GuardResult validateAndSanitize(
            final ToolCall call,
            final SanitizationContext context,
            final SessionData sessionData,
            final Set<String> promptMaskedSensitiveVars)
    {
        if (call == null || call.arguments() == null || !call.arguments().isObject())
        {
            return GuardResult.allow(call);
        }

        final ObjectNode originalArgs = (ObjectNode) call.arguments();
        final String cleanTool = stripNamespacePrefix(call.toolName());
        final boolean isControlTool = "complete_step".equals(cleanTool) || "fail_step".equals(cleanTool);
        final boolean isStoreTool = "store".equals(cleanTool);
        final boolean isAssertCount = "assert_count".equals(cleanTool);
        final boolean isAssertAttribute = "assert_attribute".equals(cleanTool) || "assert_attr".equals(cleanTool);
        final boolean isScriptTool = "execute_script".equals(cleanTool);
        final boolean isUrlTool = "navigate".equals(cleanTool) || "goto".equals(cleanTool) || "assert_url".equals(cleanTool);
        final boolean isFillForm = "fill_form".equals(cleanTool);
        final boolean isBranch = "branch".equals(cleanTool);

        final Set<String> allowlist = new LinkedHashSet<>();
        if (context != null)
        {
            allowlist.addAll(context.getAllowlistedVariables());
        }
        if (sessionData != null)
        {
            allowlist.addAll(sessionData.getRuntimeVariableNames());
        }
        if (promptMaskedSensitiveVars != null)
        {
            allowlist.addAll(promptMaskedSensitiveVars);
        }

        final Set<String> sensitiveAllowlist = collectSensitiveAllowlist(
            context, sessionData, allowlist, promptMaskedSensitiveVars);

        ObjectNode workingArgs = originalArgs;
        boolean branchModified = false;
        if (isBranch)
        {
            final ObjectNode branchCopy = originalArgs.deepCopy();
            final GuardResult[] branchRejection = new GuardResult[1];
            final boolean[] nestedModified = new boolean[] { false };
            for (final String blockField : ToolCallVariableResolver.BRANCH_BLOCK_FIELDS)
            {
                final JsonNode blockNode = branchCopy.get(blockField);
                if (blockNode == null)
                {
                    continue;
                }
                final boolean changed = ToolCallVariableResolver.transformBranchBlock(
                    blockNode,
                    call.callId(),
                    nested -> {
                        if (branchRejection[0] != null)
                        {
                            return nested;
                        }
                        final GuardResult nestedResult = validateAndSanitize(
                            nested, context, sessionData, promptMaskedSensitiveVars);
                        if (!nestedResult.allowed())
                        {
                            branchRejection[0] = nestedResult;
                            return nested;
                        }
                        return nestedResult.effectiveCall();
                    }
                );
                if (branchRejection[0] != null)
                {
                    return branchRejection[0];
                }
                if (changed)
                {
                    nestedModified[0] = true;
                }
            }
            if (nestedModified[0])
            {
                workingArgs = branchCopy;
                branchModified = true;
            }
        }

        final String argsString = workingArgs.toString();
        final boolean hasAssertCountVar = isAssertCount && workingArgs.hasNonNull("compareToVariable")
            && !workingArgs.path("compareToVariable").asText().isBlank();

        final String storeKeyField = isStoreTool ? findStoreTargetField(workingArgs) : null;
        final String storeTargetVar = storeKeyField != null ? workingArgs.path(storeKeyField).asText().trim() : null;
        final boolean stepScoped = context != null && context.isStepScoped();

        // Pre-check A: Block literal placeholder/redaction sentinels (even when ${...} is absent)
        if (!isControlTool && (argsString.indexOf('[') >= 0 || argsString.indexOf('%') >= 0))
        {
            final GuardResult sentinelFailure = checkSentinelTokensRecursively(
                call.callId(),
                workingArgs,
                null,
                storeKeyField,
                isAssertCount,
                isUrlTool,
                isBranch,
                context,
                allowlist,
                sensitiveAllowlist
            );
            if (sentinelFailure != null)
            {
                return sentinelFailure;
            }
        }

        // Pre-check B: Block bare sensitive variable names passed without ${...} wrapper
        if (!isControlTool && stepScoped && !sensitiveAllowlist.isEmpty())
        {
            final GuardResult bareSensitiveFailure = visitPrimaryDataFieldStrings(
                workingArgs,
                storeKeyField,
                isAssertCount,
                isScriptTool,
                isUrlTool,
                isAssertAttribute,
                isFillForm,
                isBranch,
                (fieldName, text) -> validateBareSensitiveVarName(
                    call.callId(), fieldName, text, context, sensitiveAllowlist)
            );
            if (bareSensitiveFailure != null)
            {
                return bareSensitiveFailure;
            }
        }

        if (!argsString.contains("${") && !hasAssertCountVar)
        {
            return GuardResult.allow(branchModified ? new ToolCall(call.callId(), call.toolName(), workingArgs) : call);
        }

        // 0. Validate assert_count.compareToVariable against step allowlist and SessionData
        if (hasAssertCountVar && stepScoped)
        {
            final String rawCompare = workingArgs.path("compareToVariable").asText().trim();
            final String bareCompare = extractBareVariableName(rawCompare);
            if (bareCompare.isEmpty())
            {
                return GuardResult.retryWithFeedback(
                    call.callId(),
                    "Invalid empty variable reference in 'compareToVariable'.",
                    buildAllowlistRecommendation(allowlist)
                );
            }
            if (!allowlist.contains(bareCompare))
            {
                return GuardResult.retryWithFeedback(
                    call.callId(),
                    buildUnallowlistedMessage(bareCompare, allowlist),
                    buildAllowlistRecommendation(allowlist)
                );
            }
            if (sessionData == null || sessionData.getEntry(bareCompare) == null)
            {
                return GuardResult.retryWithFeedback(
                    call.callId(),
                    "Variable '" + bareCompare + "' in 'compareToVariable' is undefined in session data.",
                    buildAllowlistRecommendation(allowlist)
                );
            }
        }

        // 1. Pre-execution allowlist & resolvability check across all arguments (nothing executed or recorded if invalid)
        if (stepScoped)
        {
            final GuardResult allowlistFailure = validateAllowlistRecursively(
                call.callId(),
                workingArgs,
                storeKeyField,
                storeTargetVar,
                isStoreTool,
                isAssertCount,
                isScriptTool,
                isBranch,
                allowlist,
                sessionData
            );
            if (allowlistFailure != null)
            {
                return allowlistFailure;
            }
        }

        // Pre-check C: Block sensitive or navigate-credential placeholders wrapped in literal quotes ('${var}' / "${var}")
        if (!isControlTool && argsString.contains("${"))
        {
            final GuardResult quotedPlaceholderFailure = visitPrimaryDataFieldStrings(
                workingArgs,
                storeKeyField,
                isAssertCount,
                isScriptTool,
                isUrlTool,
                isAssertAttribute,
                isFillForm,
                isBranch,
                (fieldName, text) -> validateQuotedPlaceholder(
                    call.callId(), fieldName, text, isUrlTool, sensitiveAllowlist, sessionData)
            );
            if (quotedPlaceholderFailure != null)
            {
                return quotedPlaceholderFailure;
            }
        }

        if (context == null || sessionData == null)
        {
            return GuardResult.allow(branchModified ? new ToolCall(call.callId(), call.toolName(), workingArgs) : call);
        }

        // 2. Syntactic & occurrence-budget validation (primary data/URL fields first, then selectors & enums)
        final ObjectNode argsCopy = branchModified ? workingArgs : originalArgs.deepCopy();
        final Map<String, Integer> remainingBudget = new HashMap<>(context.getOccurrenceBudget());
        final List<String> fieldNames = collectFieldNames(argsCopy);
        final boolean[] modified = new boolean[] { branchModified };

        // Pass 2A: Primary Data / URL fields (including fill_form.fields[*].value/text)
        for (final String fieldName : fieldNames)
        {
            if (shouldSkipForSyntaxPass(fieldName, storeKeyField, isAssertCount, isScriptTool, isBranch))
            {
                continue;
            }
            final JsonNode node = argsCopy.get(fieldName);
            if (isFillForm && "fields".equals(fieldName) && node != null && node.isArray())
            {
                final GuardResult ffErr = processFillFormArray(
                    call.callId(), (ArrayNode) node, context, sessionData, remainingBudget, modified);
                if (ffErr != null)
                {
                    return ffErr;
                }
                continue;
            }
            final FieldKind pass1Kind = classifyPass1Field(fieldName, isUrlTool, isAssertAttribute);
            if (pass1Kind == FieldKind.DATA_VALUE || pass1Kind == FieldKind.URL)
            {
                final GuardResult err = processNodeTree(
                    call.callId(), argsCopy, fieldName, pass1Kind, context, sessionData, remainingBudget,
                    isStoreTool ? storeTargetVar : null, modified);
                if (err != null)
                {
                    return err;
                }
            }
        }

        // Pass 2B: Structural enum fields (state, operator, mode, direction, button, attribute, etc.)
        for (final String fieldName : fieldNames)
        {
            if (shouldSkipForSyntaxPass(fieldName, storeKeyField, isAssertCount, isScriptTool, isBranch))
            {
                continue;
            }
            if (isStructuralEnumField(fieldName, isAssertAttribute))
            {
                final GuardResult err = processNodeTree(
                    call.callId(), argsCopy, fieldName, FieldKind.SKIP, context, sessionData, remainingBudget,
                    null, modified);
                if (err != null)
                {
                    return err;
                }
            }
        }

        // Pass 2C: Selector & Frame fields (strict syntactic position + remaining occurrence budget)
        final Map<String, Integer> postDataBudget = new HashMap<>(remainingBudget);
        for (final String fieldName : fieldNames)
        {
            if (shouldSkipForSyntaxPass(fieldName, storeKeyField, isAssertCount, isScriptTool, isBranch))
            {
                continue;
            }
            if (isSelectorField(fieldName, isUrlTool))
            {
                final GuardResult err = processNodeTree(
                    call.callId(), argsCopy, fieldName, FieldKind.SELECTOR, context, sessionData,
                    new HashMap<>(postDataBudget), null, modified);
                if (err != null)
                {
                    return err;
                }
            }
        }

        // Pass 2D: Remaining prose or nested fields
        for (final String fieldName : fieldNames)
        {
            if (shouldSkipForSyntaxPass(fieldName, storeKeyField, isAssertCount, isScriptTool, isBranch))
            {
                continue;
            }
            if (isFillForm && "fields".equals(fieldName))
            {
                continue;
            }
            if (classifyPass1Field(fieldName, isUrlTool, isAssertAttribute) == null
                    && !isStructuralEnumField(fieldName, isAssertAttribute)
                    && !isSelectorField(fieldName, isUrlTool))
            {
                final GuardResult err = processNodeTree(
                    call.callId(), argsCopy, fieldName, FieldKind.PROSE, context, sessionData, remainingBudget,
                    null, modified);
                if (err != null)
                {
                    return err;
                }
            }
        }

        return GuardResult.allow(modified[0] ? new ToolCall(call.callId(), call.toolName(), argsCopy) : call);
    }

    private static GuardResult validateAllowlistRecursively(
            final String callId,
            final ObjectNode obj,
            final String storeKeyField,
            final String storeTargetVar,
            final boolean isStoreTool,
            final boolean isAssertCount,
            final boolean isScriptTool,
            final boolean isBranch,
            final Set<String> allowlist,
            final SessionData sessionData)
    {
        final Iterator<Map.Entry<String, JsonNode>> fields = obj.fields();
        while (fields.hasNext())
        {
            final Map.Entry<String, JsonNode> entry = fields.next();
            final String fieldName = entry.getKey();
            final JsonNode val = entry.getValue();
            if (isBranch && ToolCallVariableResolver.BRANCH_BLOCK_FIELDS.contains(fieldName))
            {
                continue;
            }
            if (storeKeyField != null && storeKeyField.equals(fieldName))
            {
                continue;
            }
            if (isAssertCount && "compareToVariable".equals(fieldName))
            {
                continue;
            }
            if (isScriptTool && "script".equals(fieldName))
            {
                continue;
            }

            final GuardResult res = validateAllowlistNode(
                callId, val, fieldName, isStoreTool ? storeTargetVar : null, allowlist, sessionData);
            if (res != null)
            {
                return res;
            }
        }
        return null;
    }

    private static GuardResult validateAllowlistNode(
            final String callId,
            final JsonNode node,
            final String fieldName,
            final String storeSelfVar,
            final Set<String> allowlist,
            final SessionData sessionData)
    {
        if (node == null)
        {
            return null;
        }
        if (node.isTextual())
        {
            final String text = node.asText();
            if (!text.contains("${"))
            {
                return null;
            }
            final Matcher matcher = VARIABLE_PATTERN.matcher(text);
            while (matcher.find())
            {
                final String var = matcher.group(1);
                if (storeSelfVar != null && "value".equals(fieldName) && var.equals(storeSelfVar))
                {
                    continue;
                }
                if (!allowlist.contains(var))
                {
                    return GuardResult.retryWithFeedback(
                        callId,
                        buildUnallowlistedMessage(var, allowlist),
                        buildAllowlistRecommendation(allowlist)
                    );
                }
                if (sessionData == null || sessionData.getEntry(var) == null)
                {
                    return GuardResult.retryWithFeedback(
                        callId,
                        "Placeholder '${" + var + "}' is referenced in argument '" + fieldName
                            + "' but has no defined value in session data.",
                        buildAllowlistRecommendation(allowlist)
                    );
                }
            }
            return null;
        }
        if (node.isObject())
        {
            return validateAllowlistRecursively(callId, (ObjectNode) node, null, null, false, false, false, false, allowlist, sessionData);
        }
        if (node.isArray())
        {
            for (final JsonNode elem : node)
            {
                final GuardResult res = validateAllowlistNode(callId, elem, fieldName, null, allowlist, sessionData);
                if (res != null)
                {
                    return res;
                }
            }
        }
        return null;
    }

    private static GuardResult processFillFormArray(
            final String callId,
            final ArrayNode fieldsArray,
            final SanitizationContext context,
            final SessionData sessionData,
            final Map<String, Integer> remainingBudget,
            final boolean[] modified)
    {
        for (int i = 0; i < fieldsArray.size(); i++)
        {
            final JsonNode elem = fieldsArray.get(i);
            if (!(elem instanceof final ObjectNode entry))
            {
                continue;
            }
            final Map<String, Integer> entryBudget = new HashMap<>(remainingBudget);
            for (final String dataKey : List.of("value", "text", "label", "option"))
            {
                if (entry.has(dataKey))
                {
                    final GuardResult err = processNodeTree(
                        callId, entry, dataKey, FieldKind.DATA_VALUE, context, sessionData, entryBudget, null, modified);
                    if (err != null)
                    {
                        return err;
                    }
                }
            }
            for (final String selKey : List.of("selector", "target", "locator", "frame", "frameSelector", "frameId"))
            {
                if (entry.has(selKey))
                {
                    final GuardResult err = processNodeTree(
                        callId, entry, selKey, FieldKind.SELECTOR, context, sessionData, new HashMap<>(entryBudget), null, modified);
                    if (err != null)
                    {
                        return err;
                    }
                }
            }
        }
        return null;
    }

    private static GuardResult processNodeTree(
            final String callId,
            final ObjectNode parent,
            final String fieldName,
            final FieldKind fieldKind,
            final SanitizationContext context,
            final SessionData sessionData,
            final Map<String, Integer> budgetMap,
            final String storeSelfVar,
            final boolean[] modified)
    {
        final JsonNode node = parent.get(fieldName);
        if (node == null)
        {
            return null;
        }
        if (node.isTextual())
        {
            final String raw = node.asText();
            if (!raw.contains("${"))
            {
                return null;
            }
            final StringResult strRes = processFieldString(
                callId, raw, fieldName, fieldKind, context, sessionData, budgetMap, storeSelfVar);
            if (strRes.rejection() != null)
            {
                return strRes.rejection();
            }
            if (!strRes.updatedText().equals(raw))
            {
                parent.put(fieldName, strRes.updatedText());
                modified[0] = true;
            }
            return null;
        }
        if (node.isArray())
        {
            final ArrayNode arr = (ArrayNode) node;
            for (int i = 0; i < arr.size(); i++)
            {
                final JsonNode elem = arr.get(i);
                if (elem.isTextual())
                {
                    final String raw = elem.asText();
                    if (!raw.contains("${"))
                    {
                        continue;
                    }
                    final StringResult strRes = processFieldString(
                        callId, raw, fieldName, fieldKind, context, sessionData, budgetMap, storeSelfVar);
                    if (strRes.rejection() != null)
                    {
                        return strRes.rejection();
                    }
                    if (!strRes.updatedText().equals(raw))
                    {
                        arr.set(i, arr.textNode(strRes.updatedText()));
                        modified[0] = true;
                    }
                }
                else if (elem.isObject())
                {
                    final ObjectNode childObj = (ObjectNode) elem;
                    for (final String childKey : collectFieldNames(childObj))
                    {
                        final GuardResult err = processNodeTree(
                            callId, childObj, childKey, fieldKind, context, sessionData, budgetMap, null, modified);
                        if (err != null)
                        {
                            return err;
                        }
                    }
                }
            }
        }
        else if (node.isObject())
        {
            final ObjectNode childObj = (ObjectNode) node;
            for (final String childKey : collectFieldNames(childObj))
            {
                final GuardResult err = processNodeTree(
                    callId, childObj, childKey, fieldKind, context, sessionData, budgetMap, null, modified);
                if (err != null)
                {
                    return err;
                }
            }
        }
        return null;
    }

    private record StringResult(String updatedText, GuardResult rejection)
    {
    }

    private static StringResult processFieldString(
            final String callId,
            final String fieldText,
            final String fieldName,
            final FieldKind fieldKind,
            final SanitizationContext context,
            final SessionData sessionData,
            final Map<String, Integer> budgetMap,
            final String storeSelfVar)
    {
        final Matcher matcher = VARIABLE_PATTERN.matcher(fieldText);
        if (!matcher.find())
        {
            return new StringResult(fieldText, null);
        }
        matcher.reset();

        final StringBuilder sb = new StringBuilder(fieldText.length());
        int lastEnd = 0;

        while (matcher.find())
        {
            final int start = matcher.start();
            final int end = matcher.end();
            final String var = matcher.group(1);
            sb.append(fieldText, lastEnd, start);

            if (storeSelfVar != null && "value".equals(fieldName) && var.equals(storeSelfVar))
            {
                sb.append(matcher.group(0));
                lastEnd = end;
                continue;
            }

            final DataEntry entry = sessionData.getEntry(var);
            if (entry == null)
            {
                sb.append(matcher.group(0));
                lastEnd = end;
                continue;
            }

            final boolean isSensitive = entry.sensitive() || sessionData.getRawSensitiveData().containsKey(var);
            final boolean inHint = context.isHintReferenced(var);
            final boolean allowMidWord = context.isMidWordAllowed(var);

            final String violation = detectViolation(
                var, fieldText, start, end, fieldName, fieldKind, context, sessionData, budgetMap, inHint, allowMidWord);

            if (violation != null)
            {
                if (isSensitive)
                {
                    final GuardResult rejection = GuardResult.retryWithFeedback(
                        callId,
                        "Sensitive variable '${" + var + "}' cannot be placed in " + violation + ".",
                        "Keep '${" + var + "}' only in the intended input/assertion data field and use static page locators."
                    );
                    return new StringResult(fieldText, rejection);
                }
                // Non-sensitive misplaced placeholder: deterministically unwind to resolved literal (0 extra turns)
                final Object resolvedObj = sessionData.get(var);
                sb.append(resolvedObj != null ? String.valueOf(resolvedObj) : matcher.group(0));
            }
            else
            {
                if (budgetMap != null && budgetMap.containsKey(var)
                        && (fieldKind == FieldKind.DATA_VALUE || fieldKind == FieldKind.URL || fieldKind == FieldKind.SELECTOR))
                {
                    budgetMap.computeIfPresent(var, (k, count) -> Math.max(0, count - 1));
                }
                sb.append(matcher.group(0));
            }

            lastEnd = end;
        }
        sb.append(fieldText, lastEnd, fieldText.length());
        return new StringResult(sb.toString(), null);
    }

    private static String detectViolation(
            final String var,
            final String fieldText,
            final int start,
            final int end,
            final String fieldName,
            final FieldKind fieldKind,
            final SanitizationContext context,
            final SessionData sessionData,
            final Map<String, Integer> budgetMap,
            final boolean inHint,
            final boolean allowMidWord)
    {
        // 1. Structural enum argument (state, mode, operator, direction, etc.)
        if (fieldKind == FieldKind.SKIP)
        {
            return "structural parameter '" + fieldName + "'";
        }

        // 2. Selector syntax rules & over-budget duplication on non-text/frame attributes
        if (fieldKind == FieldKind.SELECTOR)
        {
            final RegionKind regionKind = SelectorSyntaxHelper.classifySpan(fieldText, start, end);
            if (!inHint && (regionKind == RegionKind.BARE_STRUCTURAL || regionKind == RegionKind.ENUM_ATTR_VALUE))
            {
                return "a structural CSS/XPath tag, class, ID, or fixed HTML/ARIA attribute in '" + fieldName + "'";
            }
            if (!inHint
                    && regionKind != RegionKind.TEXT_MATCHER
                    && regionKind != RegionKind.IFRAME_NAME_ATTR
                    && budgetMap != null
                    && budgetMap.containsKey(var)
                    && budgetMap.get(var) <= 0)
            {
                return "selector '" + fieldName + "' after its step occurrence was already consumed by the primary data field";
            }
        }

        // 3. Mid-word alphanumeric splice (unless authored in template)
        if (!allowMidWord && isAdjacentAlphanumeric(fieldText, start, end))
        {
            return "a mid-word alphanumeric splice inside '" + fieldName + "'";
        }

        // 4. Verbatim quoted-literal splice check (e.g., "Edi${searchTerm}" or "non-${searchTerm}" -> "Editable" / "non-table")
        if (!context.getVerbatimQuotedLiterals().isEmpty())
        {
            final String candidateExpr = "${" + var + "}";
            if (fieldKind != FieldKind.SELECTOR && !fieldText.equals(candidateExpr))
            {
                final String resolved = sessionData.resolveAvailableVariables(fieldText);
                if (context.getVerbatimQuotedLiterals().contains(resolved))
                {
                    return "a verbatim quoted literal in '" + fieldName + "'";
                }
            }
            else if (fieldKind == FieldKind.SELECTOR)
            {
                final String quotedSlice = extractEnclosingQuotedSlice(fieldText, start, end);
                if (quotedSlice != null && !quotedSlice.equals(candidateExpr))
                {
                    final String resolvedSlice = sessionData.resolveAvailableVariables(quotedSlice);
                    if (context.getVerbatimQuotedLiterals().contains(resolvedSlice))
                    {
                        return "a verbatim quoted literal inside selector '" + fieldName + "'";
                    }
                }
            }
        }

        return null;
    }

    private static String extractEnclosingQuotedSlice(final String text, final int start, final int end)
    {
        for (int i = start - 1; i >= 0; i--)
        {
            final char c = text.charAt(i);
            if (c == '"' || c == '\'')
            {
                for (int j = end; j < text.length(); j++)
                {
                    if (text.charAt(j) == c)
                    {
                        return text.substring(i + 1, j);
                    }
                }
                break;
            }
        }
        return null;
    }

    private static boolean isAdjacentAlphanumeric(final String text, final int start, final int end)
    {
        final boolean leftAlnum = start > 0 && Character.isLetterOrDigit(text.charAt(start - 1));
        final boolean rightAlnum = end < text.length() && Character.isLetterOrDigit(text.charAt(end));
        return leftAlnum || rightAlnum;
    }

    private static Set<String> collectSensitiveAllowlist(
            final SanitizationContext context,
            final SessionData sessionData,
            final Set<String> allowlist,
            final Set<String> promptMaskedSensitiveVars)
    {
        final Set<String> sensitive = new LinkedHashSet<>();
        if (context != null)
        {
            sensitive.addAll(context.getReferencedSensitiveKeys());
        }
        if (promptMaskedSensitiveVars != null)
        {
            sensitive.addAll(promptMaskedSensitiveVars);
        }
        if (sessionData != null && allowlist != null)
        {
            for (final String key : allowlist)
            {
                final DataEntry entry = sessionData.getEntry(key);
                if ((entry != null && entry.sensitive()) || sessionData.getRawSensitiveData().containsKey(key))
                {
                    sensitive.add(key);
                }
            }
        }
        return sensitive;
    }

    private static GuardResult checkSentinelTokensRecursively(
            final String callId,
            final JsonNode node,
            final String fieldName,
            final String storeKeyField,
            final boolean isAssertCount,
            final boolean isUrlTool,
            final boolean isBranch,
            final SanitizationContext context,
            final Set<String> allowlist,
            final Set<String> sensitiveAllowlist)
    {
        if (node == null)
        {
            return null;
        }
        if (node.isTextual())
        {
            final String text = node.asText();
            final Matcher matcher = SENTINEL_TOKEN_PATTERN.matcher(text);
            while (matcher.find())
            {
                final String token = matcher.group();
                final String decoded = token.replaceAll("(?i)%5B", "[").replaceAll("(?i)%5D", "]");
                if (context != null && (context.containsVerbatimInTemplates(token)
                        || context.containsVerbatimInTemplates(decoded)))
                {
                    continue;
                }
                return buildSentinelRejection(callId, fieldName, token, isUrlTool, allowlist, sensitiveAllowlist);
            }
            return null;
        }
        if (node.isObject())
        {
            final Iterator<Map.Entry<String, JsonNode>> fields = ((ObjectNode) node).fields();
            while (fields.hasNext())
            {
                final Map.Entry<String, JsonNode> entry = fields.next();
                final String childField = entry.getKey();
                if (isBranch && ToolCallVariableResolver.BRANCH_BLOCK_FIELDS.contains(childField))
                {
                    continue;
                }
                if (storeKeyField != null && storeKeyField.equals(childField))
                {
                    continue;
                }
                if (isAssertCount && "compareToVariable".equals(childField))
                {
                    continue;
                }
                final GuardResult res = checkSentinelTokensRecursively(
                    callId, entry.getValue(), childField, null, false, isUrlTool, false, context, allowlist, sensitiveAllowlist);
                if (res != null)
                {
                    return res;
                }
            }
            return null;
        }
        if (node.isArray())
        {
            for (final JsonNode elem : node)
            {
                final GuardResult res = checkSentinelTokensRecursively(
                    callId, elem, fieldName, null, false, isUrlTool, false, context, allowlist, sensitiveAllowlist);
                if (res != null)
                {
                    return res;
                }
            }
        }
        return null;
    }

    private static GuardResult buildSentinelRejection(
            final String callId,
            final String fieldName,
            final String token,
            final boolean isUrlTool,
            final Set<String> allowlist,
            final Set<String> sensitiveAllowlist)
    {
        final String safeField = fieldName != null ? fieldName : "argument";
        if (!sensitiveAllowlist.isEmpty())
        {
            final String placeholderList = formatPlaceholderList(sensitiveAllowlist);
            final String recommendation;
            if (isUrlTool && ("url".equals(safeField) || URL_SYNONYM_FIELDS.contains(safeField)))
            {
                recommendation = "Pass the exact unquoted placeholder " + placeholderList
                    + " in the dedicated credential argument (e.g. 'password') rather than embedding credentials or '"
                    + token + "' in '" + safeField
                    + "'; Neodymium resolves sensitive placeholders automatically at execution time.";
            }
            else
            {
                recommendation = "Pass the exact unquoted placeholder " + placeholderList
                    + " verbatim in '" + safeField + "' (do NOT substitute '" + token + "'"
                    + (isUrlTool ? " or embed credentials in 'url'" : "")
                    + "); Neodymium resolves sensitive placeholders automatically at execution time.";
            }
            return GuardResult.retryWithFeedback(
                callId,
                "Tool argument '" + safeField + "' contains the literal placeholder sentinel '" + token
                    + "' instead of a valid variable placeholder.",
                recommendation
            );
        }
        if (!allowlist.isEmpty())
        {
            return GuardResult.retryWithFeedback(
                callId,
                "Tool argument '" + safeField + "' contains the literal redaction sentinel '" + token
                    + "' instead of a valid runtime value.",
                "Pass the exact step placeholder (" + formatPlaceholderList(allowlist)
                    + ") or concrete literal value instead of '" + token + "'."
            );
        }
        return GuardResult.retryWithFeedback(
            callId,
            "Tool argument '" + safeField + "' contains the literal redaction sentinel '" + token
                + "', which is not a valid runtime value.",
            "Provide the concrete literal value from the instruction or page instead of '" + token + "'."
        );
    }

    private static GuardResult visitPrimaryDataFieldStrings(
            final ObjectNode args,
            final String storeKeyField,
            final boolean isAssertCount,
            final boolean isScriptTool,
            final boolean isUrlTool,
            final boolean isAssertAttribute,
            final boolean isFillForm,
            final boolean isBranch,
            final BiFunction<String, String, GuardResult> validator)
    {
        final Iterator<Map.Entry<String, JsonNode>> fields = args.fields();
        while (fields.hasNext())
        {
            final Map.Entry<String, JsonNode> entry = fields.next();
            final String fieldName = entry.getKey();
            if (shouldSkipForSyntaxPass(fieldName, storeKeyField, isAssertCount, isScriptTool, isBranch))
            {
                continue;
            }
            final JsonNode node = entry.getValue();
            if (isFillForm && "fields".equals(fieldName) && node != null && node.isArray())
            {
                for (final JsonNode elem : node)
                {
                    if (elem instanceof final ObjectNode entryObj)
                    {
                        for (final String dataKey : List.of("value", "text", "label", "option"))
                        {
                            final GuardResult err = visitStringValues(dataKey, entryObj.get(dataKey), validator);
                            if (err != null)
                            {
                                return err;
                            }
                        }
                    }
                }
                continue;
            }
            if (classifyPass1Field(fieldName, isUrlTool, isAssertAttribute) != null)
            {
                final GuardResult err = visitStringValues(fieldName, node, validator);
                if (err != null)
                {
                    return err;
                }
            }
        }
        return null;
    }

    private static GuardResult visitStringValues(
            final String fieldName,
            final JsonNode node,
            final BiFunction<String, String, GuardResult> validator)
    {
        if (node == null)
        {
            return null;
        }
        if (node.isTextual())
        {
            return validator.apply(fieldName, node.asText());
        }
        if (node.isArray())
        {
            for (final JsonNode elem : node)
            {
                if (elem.isTextual())
                {
                    final GuardResult err = validator.apply(fieldName, elem.asText());
                    if (err != null)
                    {
                        return err;
                    }
                }
            }
        }
        return null;
    }

    private static GuardResult validateBareSensitiveVarName(
            final String callId,
            final String fieldName,
            final String text,
            final SanitizationContext context,
            final Set<String> sensitiveAllowlist)
    {
        final String unwrapped = stripMatchingOuterQuotes(text.trim()).trim();
        if (unwrapped.isEmpty() || unwrapped.contains("${") || !sensitiveAllowlist.contains(unwrapped))
        {
            return null;
        }
        if (context != null && context.containsVerbatimInTemplates(unwrapped))
        {
            return null;
        }
        return GuardResult.retryWithFeedback(
            callId,
            "Tool argument '" + fieldName + "' contains the bare sensitive variable name '" + unwrapped
                + "' without '${...}' placeholder syntax.",
            "Pass the exact placeholder '${" + unwrapped
                + "}' verbatim without surrounding quotes so Neodymium resolves the sensitive value at execution time."
        );
    }

    private static GuardResult validateQuotedPlaceholder(
            final String callId,
            final String fieldName,
            final String text,
            final boolean isUrlTool,
            final Set<String> sensitiveAllowlist,
            final SessionData sessionData)
    {
        final String trimmed = text.trim();
        final Matcher matcher = QUOTED_PURE_PLACEHOLDER_PATTERN.matcher(trimmed);
        if (!matcher.matches())
        {
            return null;
        }
        final String var = matcher.group(3).trim();
        final DataEntry entry = sessionData != null ? sessionData.getEntry(var) : null;
        final boolean isSensitiveVar = sensitiveAllowlist.contains(var)
            || (sessionData != null && ((entry != null && entry.sensitive()) || sessionData.getRawSensitiveData().containsKey(var)));
        final boolean isNavCredentialField = isUrlTool && ("username".equals(fieldName) || "password".equals(fieldName));
        if (!isSensitiveVar && !isNavCredentialField)
        {
            return null;
        }
        return GuardResult.retryWithFeedback(
            callId,
            "Tool argument '" + fieldName + "' wraps placeholder '${" + var + "}' in literal quotes (" + trimmed + ").",
            "Pass '${" + var + "}' directly without surrounding quotes (e.g. \"" + fieldName + "\": \"${" + var + "}\")."
        );
    }

    private static String stripMatchingOuterQuotes(final String text)
    {
        if (text.length() >= 2)
        {
            final char first = text.charAt(0);
            final char last = text.charAt(text.length() - 1);
            if ((first == '\'' || first == '"') && last == first)
            {
                return text.substring(1, text.length() - 1);
            }
        }
        return text;
    }

    private static String formatPlaceholderList(final Set<String> variables)
    {
        final List<String> sorted = new ArrayList<>(variables);
        Collections.sort(sorted);
        final StringBuilder listSb = new StringBuilder();
        for (int i = 0; i < sorted.size(); i++)
        {
            if (i > 0)
            {
                listSb.append(", ");
            }
            listSb.append("${").append(sorted.get(i)).append("}");
        }
        return listSb.toString();
    }

    private static String buildUnallowlistedMessage(final String invalidVar, final Set<String> allowlist)
    {
        if (allowlist.isEmpty())
        {
            return "Placeholder '${" + invalidVar
                + "}' is not allowed because this step defines no session variables. "
                + "Use the concrete literal values from the page or instruction instead.";
        }
        return "Placeholder '${" + invalidVar + "}' is not referenced in this step. "
            + "Valid variable(s) for this step: " + formatPlaceholderList(allowlist) + ".";
    }

    private static String buildAllowlistRecommendation(final Set<String> allowlist)
    {
        if (allowlist.isEmpty())
        {
            return "Use only literal text and selectors from the page; do not invent ${...} placeholders.";
        }
        return "Use only placeholders explicitly referenced by this step or stored via 'store'.";
    }

    private static String extractBareVariableName(final String rawVar)
    {
        if (rawVar == null)
        {
            return "";
        }
        final String trimmed = rawVar.trim();
        if (trimmed.startsWith("${") && trimmed.endsWith("}") && trimmed.length() > 3)
        {
            return trimmed.substring(2, trimmed.length() - 1).trim();
        }
        if (trimmed.startsWith("$") && !trimmed.startsWith("${") && trimmed.length() > 1)
        {
            return trimmed.substring(1).trim();
        }
        return trimmed;
    }

    private static String stripNamespacePrefix(final String toolName)
    {
        if (toolName == null)
        {
            return "";
        }
        String name = toolName.trim().toLowerCase(Locale.ROOT);
        final int colonIdx = name.indexOf(':');
        if (colonIdx >= 0)
        {
            name = name.substring(colonIdx + 1);
        }
        if (name.startsWith("browser_"))
        {
            name = name.substring("browser_".length());
        }
        return name;
    }

    private static String findStoreTargetField(final ObjectNode args)
    {
        for (final String key : List.of("variableName", "variable", "name", "key"))
        {
            if (args.hasNonNull(key) && !args.path(key).asText().isBlank())
            {
                return key;
            }
        }
        return null;
    }

    private static boolean shouldSkipForSyntaxPass(
            final String fieldName,
            final String storeKeyField,
            final boolean isAssertCount,
            final boolean isScriptTool,
            final boolean isBranch)
    {
        if (isBranch && ToolCallVariableResolver.BRANCH_BLOCK_FIELDS.contains(fieldName))
        {
            return true;
        }
        if (storeKeyField != null && storeKeyField.equals(fieldName))
        {
            return true;
        }
        if (isAssertCount && "compareToVariable".equals(fieldName))
        {
            return true;
        }
        return isScriptTool && "script".equals(fieldName);
    }

    private static FieldKind classifyPass1Field(
            final String fieldName,
            final boolean isUrlTool,
            final boolean isAssertAttribute)
    {
        if (isAssertAttribute && ("attribute".equals(fieldName) || "name".equals(fieldName)))
        {
            return null;
        }
        if (TOOL_URL_FIELDS.contains(fieldName) || (isUrlTool && URL_SYNONYM_FIELDS.contains(fieldName)))
        {
            return FieldKind.URL;
        }
        if (TOOL_DATA_FIELDS.contains(fieldName))
        {
            return FieldKind.DATA_VALUE;
        }
        return null;
    }

    private static boolean isStructuralEnumField(final String fieldName, final boolean isAssertAttribute)
    {
        if (isAssertAttribute && ("attribute".equals(fieldName) || "name".equals(fieldName)))
        {
            return true;
        }
        return TOOL_SKIP_ENUM_FIELDS.contains(fieldName);
    }

    private static boolean isSelectorField(final String fieldName, final boolean isUrlTool)
    {
        if (isUrlTool && URL_SYNONYM_FIELDS.contains(fieldName))
        {
            return false;
        }
        return TOOL_SELECTOR_FIELDS.contains(fieldName);
    }

    private static List<String> collectFieldNames(final ObjectNode node)
    {
        final List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
