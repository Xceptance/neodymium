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
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.action.LocatorCandidate;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.prompt.SanitizationContext.SanitizationCandidate;
import org.neodymium.ai.prompt.SelectorSyntaxHelper.Region;
import org.neodymium.ai.prompt.SelectorSyntaxHelper.RegionKind;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolCallVariableResolver;

/**
 * Default implementation of {@link ActionSanitizer}.
 * Sanitizes executed actions, tool calls, and text using step-scoped variable prioritization,
 * field- and selector-syntax awareness, and alphanumeric token boundaries so unrelated CSS tags,
 * fixed attributes, expected substrings, and system properties are never corrupted into placeholders.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public final class DefaultActionSanitizer implements ActionSanitizer
{
    /**
     * Syntactic role of a field being sanitized.
     */
    public enum FieldKind
    {
        /** Primary input, assertion, or option data value (processed first, consumes budget). */
        DATA_VALUE,
        /** Navigation or URL assertion value (processed first, consumes budget). */
        URL,
        /** Element locator or frame selector (conservative region rules, respects remaining budget). */
        SELECTOR,
        /** Natural-language reasoning or description (unreferenced secrets redact to {@code [REDACTED]}). */
        PROSE,
        /** Structural identifier or fixed enum parameter that must never be parameterized. */
        SKIP
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern VARIABLE_PATTERN = Pattern.compile("\\$\\{([^}]+)\\}");
    private static final String REDACTED_TOKEN = "[REDACTED]";
    private static final int MIN_UNSCOPED_GENERAL_LENGTH = 4;
    private static final int MIN_TIER2_SUBSTRING_LENGTH = 2;

    private static final Set<String> STRUCTURAL_ENUM_ACTIONS = Set.of(
        "ASSERT_ELEMENT_STATE", "ASSERT_VISIBLE", "ASSERT_HIDDEN", "ASSERT_ENABLED",
        "ASSERT_DISABLED", "ASSERT_EDITABLE", "ASSERT_READONLY", "ASSERT_CHECKED",
        "ASSERT_UNCHECKED", "ASSERT_SELECTED", "ASSERT_UNSELECTED", "ASSERT_FOCUSED",
        "ASSERT_UNFOCUSED", "ASSERT_EXISTS", "ASSERT_ABSENT",
        "CHECK", "SCROLL", "CLEAR_COOKIES", "BACK", "FORWARD", "REFRESH"
    );

    private static final Set<String> TOOL_SKIP_FIELDS = Set.of(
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
     * Constructs a default DefaultActionSanitizer.
     */
    public DefaultActionSanitizer()
    {
    }

    /**
     * Sanitizes an executed action using legacy unscoped rules (with field/syntax awareness,
     * alphanumeric token boundaries, and exclusion of framework configuration / OS env vars).
     *
     * @param rawAction the raw executed action
     * @param data the active session variables container
     * @return the sanitized Action instance
     */
    @Override
    public Action sanitize(final Action rawAction, final SessionData data)
    {
        if (rawAction == null || data == null)
        {
            return rawAction;
        }
        final SanitizationContext context = SanitizationContext.unscoped(data, rawAction.getStepInstruction());
        return sanitize(rawAction, context);
    }

    /**
     * Sanitizes an executed action using the supplied step-scoped (or unscoped) {@link SanitizationContext}.
     *
     * @param rawAction the raw executed action
     * @param context the sanitization context defining allowed variables and priority tiers
     * @return the sanitized Action instance
     */
    public Action sanitize(final Action rawAction, final SanitizationContext context)
    {
        if (rawAction == null || context == null || context.getCandidates().isEmpty())
        {
            return rawAction;
        }

        final String actionType = rawAction.getType() != null ? rawAction.getType().trim().toUpperCase(Locale.ROOT) : "";
        final boolean isNavigate = "NAVIGATE".equals(actionType) || "GOTO".equals(actionType);
        final boolean isStore = "STORE".equals(actionType);
        final boolean isAssertUrl = "ASSERT_URL".equals(actionType);
        final boolean isAssertAttribute = "ASSERT_ATTRIBUTE".equals(actionType);
        final boolean isTextAssertion = "ASSERT_TEXT".equals(actionType) || "ASSERT".equals(actionType);
        final boolean isFillForm = "FILL_FORM".equals(actionType);
        final boolean isStructuralEnum = STRUCTURAL_ENUM_ACTIONS.contains(actionType);

        final Set<String> excludedVars = new LinkedHashSet<>();
        if (isStore && rawAction.getValue() != null && !rawAction.getValue().isBlank())
        {
            excludedVars.add(rawAction.getValue().trim());
        }

        final Map<String, Integer> remainingBudget = new HashMap<>(context.getOccurrenceBudget());
        final Map<String, Integer> prePass1Budget = new HashMap<>(remainingBudget);
        final List<String> sanitizedValues = new ArrayList<>();
        String sanitizedTarget;

        // Pass 1: Primary data and URL fields (consumes occurrence budget before selectors)
        if (isNavigate)
        {
            String rawTarget = rawAction.getTarget();
            if ((rawTarget == null || rawTarget.isEmpty() || "url".equalsIgnoreCase(rawTarget))
                    && rawAction.getValue() != null && !rawAction.getValue().isEmpty())
            {
                rawTarget = rawAction.getValue();
            }
            final Map<String, Integer> preTargetBudget = new HashMap<>(remainingBudget);
            debitExistingPlaceholders(rawTarget, remainingBudget);
            sanitizedTarget = sanitizeTextInternal(rawTarget, context, FieldKind.URL, excludedVars, remainingBudget);

            for (final String val : rawAction.getValues())
            {
                final Map<String, Integer> valBudget = new HashMap<>(preTargetBudget);
                debitExistingPlaceholders(val, valBudget);
                sanitizedValues.add(sanitizeTextInternal(val, context, FieldKind.URL, excludedVars, valBudget));
            }
            if ((sanitizedTarget == null || sanitizedTarget.isEmpty() || "url".equalsIgnoreCase(sanitizedTarget))
                    && !sanitizedValues.isEmpty() && sanitizedValues.get(0) != null)
            {
                sanitizedTarget = sanitizedValues.get(0);
            }
        }
        else
        {
            final List<String> rawValues = rawAction.getValues();
            for (int i = 0; i < rawValues.size(); i++)
            {
                final String val = rawValues.get(i);
                if (isStore && i == 0)
                {
                    sanitizedValues.add(val);
                }
                else if (isStructuralEnum)
                {
                    sanitizedValues.add(val);
                }
                else if (isAssertAttribute)
                {
                    sanitizedValues.add(sanitizeAssertAttributeValue(val, context, excludedVars, remainingBudget));
                }
                else if (isFillForm)
                {
                    sanitizedValues.add(sanitizeFillFormActionValue(val, context, excludedVars, remainingBudget));
                }
                else if (isAssertUrl)
                {
                    debitExistingPlaceholders(val, remainingBudget);
                    sanitizedValues.add(sanitizeTextInternal(val, context, FieldKind.URL, excludedVars, remainingBudget));
                }
                else
                {
                    debitExistingPlaceholders(val, remainingBudget);
                    sanitizedValues.add(sanitizeTextInternal(val, context, FieldKind.DATA_VALUE, excludedVars, remainingBudget));
                }
            }

            // Pass 2: Selector and frame fields (conservative rules, respects remaining budget + whole-region text-matcher allowance for text assertions)
            final Map<String, Integer> postDataBudget = new HashMap<>(remainingBudget);
            final Map<String, Integer> targetWholeRegionAllowance = isTextAssertion
                ? buildSelectorWholeRegionBudget(prePass1Budget, postDataBudget)
                : null;
            sanitizedTarget = sanitizeTextInternal(
                rawAction.getTarget(),
                context,
                FieldKind.SELECTOR,
                excludedVars,
                new HashMap<>(postDataBudget),
                prepareSelectorWholeRegionBudget(rawAction.getTarget(), targetWholeRegionAllowance)
            );
        }

        // Pass 3: Prose fields (does not fail due to primary data/selector budget)
        final String sanitizedDesc = sanitizeTextInternal(rawAction.getDescription(), context, FieldKind.PROSE, excludedVars, null);
        final String sanitizedReasoning = sanitizeTextInternal(rawAction.getReasoning(), context, FieldKind.PROSE, excludedVars, null);

        final Action sanitizedAction = new Action(
            rawAction.getType(),
            sanitizedTarget,
            sanitizedValues,
            sanitizedDesc,
            sanitizedReasoning,
            rawAction.isRegex(),
            rawAction.isNegated()
        );

        sanitizedAction.setStepInstruction(sanitizeTextInternal(rawAction.getStepInstruction(), context, FieldKind.PROSE, excludedVars, null));
        sanitizedAction.setStepLine(rawAction.getStepLine());
        sanitizedAction.setStepFile(rawAction.getStepFile());
        sanitizedAction.setStepScreenshotHash(rawAction.getStepScreenshotHash());
        sanitizedAction.setAdjust(rawAction.getAdjust());
        sanitizedAction.setSelfCritique(rawAction.getSelfCritique());

        final Map<String, Integer> selectorBudgetBase = new HashMap<>(remainingBudget);
        final Map<String, Integer> selectorWholeRegionAllowance = isTextAssertion
            ? buildSelectorWholeRegionBudget(prePass1Budget, selectorBudgetBase)
            : null;
        final List<LocatorCandidate> sanitizedCandidates = new ArrayList<>();
        if (rawAction.getCandidateLocators() != null)
        {
            for (final LocatorCandidate candidate : rawAction.getCandidateLocators())
            {
                if (candidate != null)
                {
                    final String sanitizedCandidateTarget = sanitizeTextInternal(
                        candidate.getLocator(),
                        context,
                        FieldKind.SELECTOR,
                        excludedVars,
                        new HashMap<>(selectorBudgetBase),
                        prepareSelectorWholeRegionBudget(candidate.getLocator(), selectorWholeRegionAllowance)
                    );
                    sanitizedCandidates.add(new LocatorCandidate(
                        sanitizedCandidateTarget, candidate.getStrategy(), candidate.getScore(), candidate.getReasoning()));
                }
            }
        }
        sanitizedAction.setCandidateLocators(sanitizedCandidates);
        sanitizedAction.setDomFeatureVector(rawAction.getDomFeatureVector());
        sanitizedAction.setDurationMs(rawAction.getDurationMs());
        sanitizedAction.setDelayMs(rawAction.getDelayMs());
        sanitizedAction.setHasElse(rawAction.getHasElse());
        if (rawAction.getFrame() != null)
        {
            sanitizedAction.setFrame(sanitizeTextInternal(
                rawAction.getFrame(),
                context,
                FieldKind.SELECTOR,
                excludedVars,
                new HashMap<>(selectorBudgetBase),
                prepareSelectorWholeRegionBudget(rawAction.getFrame(), selectorWholeRegionAllowance)
            ));
        }
        sanitizedAction.setSubStepIndex(rawAction.getSubStepIndex());
        if (rawAction.getSubStepInstruction() != null)
        {
            sanitizedAction.setSubStepInstruction(sanitizeTextInternal(rawAction.getSubStepInstruction(), context, FieldKind.PROSE, excludedVars, null));
        }
        sanitizedAction.setHealed(rawAction.isHealed());
        if (rawAction.getExpectedTarget() != null)
        {
            sanitizedAction.setExpectedTarget(sanitizeTextInternal(
                rawAction.getExpectedTarget(),
                context,
                FieldKind.SELECTOR,
                excludedVars,
                new HashMap<>(selectorBudgetBase),
                prepareSelectorWholeRegionBudget(rawAction.getExpectedTarget(), selectorWholeRegionAllowance)
            ));
        }

        sanitizeActionParameters(
            rawAction.getParameters(),
            sanitizedAction.getParameters(),
            isFillForm,
            context,
            excludedVars,
            prePass1Budget
        );

        if (rawAction.getCondition() != null)
        {
            final List<Action> sanitizedCondition = new ArrayList<>();
            for (final Action condAct : rawAction.getCondition())
            {
                sanitizedCondition.add(sanitize(condAct, context));
            }
            sanitizedAction.setCondition(sanitizedCondition);
        }

        if (rawAction.getThen() != null)
        {
            final List<Action> sanitizedThen = new ArrayList<>();
            for (final Action thenAct : rawAction.getThen())
            {
                sanitizedThen.add(sanitize(thenAct, context));
            }
            sanitizedAction.setThen(sanitizedThen);
        }

        if (rawAction.getElseActions() != null)
        {
            final List<Action> sanitizedElse = new ArrayList<>();
            for (final Action elseAct : rawAction.getElseActions())
            {
                sanitizedElse.add(sanitize(elseAct, context));
            }
            sanitizedAction.setElseActions(sanitizedElse);
        }

        return sanitizedAction;
    }

    /**
     * Sanitizes a {@link ToolCall} JSON argument payload using field- and syntax-aware rules
     * under the given {@link SanitizationContext}.
     *
     * @param call the tool call to sanitize
     * @param context the sanitization context
     * @return sanitized {@link ToolCall}, or original if unchanged
     */
    public ToolCall sanitizeToolCall(final ToolCall call, final SanitizationContext context)
    {
        if (call == null || context == null || call.arguments() == null || !call.arguments().isObject() || context.getCandidates().isEmpty())
        {
            return call;
        }

        final ObjectNode args = (ObjectNode) call.arguments();
        final String cleanTool = stripNamespacePrefix(call.toolName());
        final boolean isStoreTool = "store".equals(cleanTool);
        final boolean isAssertCount = "assert_count".equals(cleanTool);
        final boolean isAssertAttribute = "assert_attribute".equals(cleanTool) || "assert_attr".equals(cleanTool);
        final boolean isTextAssertion = "assert_text".equals(cleanTool);
        final boolean isUrlTool = "navigate".equals(cleanTool) || "goto".equals(cleanTool) || "assert_url".equals(cleanTool);
        final boolean isScriptTool = "execute_script".equals(cleanTool);
        final boolean isFillForm = "fill_form".equals(cleanTool);
        final boolean isBranch = "branch".equals(cleanTool);

        final Set<String> excludedVars = new LinkedHashSet<>();
        final String storeKeyField = isStoreTool ? findStoreTargetField(args) : null;
        if (storeKeyField != null)
        {
            final String targetVar = args.path(storeKeyField).asText().trim();
            if (!targetVar.isEmpty())
            {
                excludedVars.add(targetVar);
            }
        }

        final ObjectNode sanitizedArgs = args.deepCopy();
        final Map<String, Integer> remainingBudget = new HashMap<>(context.getOccurrenceBudget());
        final Map<String, Integer> prePass1Budget = new HashMap<>(remainingBudget);
        final List<String> fieldNames = collectFieldNames(args);

        if (isBranch)
        {
            for (final String blockField : ToolCallVariableResolver.BRANCH_BLOCK_FIELDS)
            {
                final JsonNode blockNode = sanitizedArgs.get(blockField);
                if (blockNode != null)
                {
                    ToolCallVariableResolver.transformBranchBlock(
                        blockNode,
                        call.callId(),
                        nested -> sanitizeToolCall(nested, context)
                    );
                }
            }
        }

        // Pass 1: Primary data & URL fields (consumes occurrence budget first)
        for (final String fieldName : fieldNames)
        {
            if (isSkippedToolField(fieldName, storeKeyField, isAssertCount, isAssertAttribute, isScriptTool, isBranch))
            {
                continue;
            }
            final JsonNode valueNode = sanitizedArgs.get(fieldName);
            if (isFillForm && "fields".equals(fieldName) && valueNode != null && valueNode.isArray())
            {
                sanitizeFillFormArray((ArrayNode) valueNode, context, excludedVars, remainingBudget);
                continue;
            }
            if (valueNode == null || (!valueNode.isTextual() && !valueNode.isArray() && !valueNode.isObject()))
            {
                continue;
            }
            final FieldKind kind = classifyToolFieldPass1(fieldName, isUrlTool);
            if (kind == FieldKind.DATA_VALUE || kind == FieldKind.URL)
            {
                sanitizeJsonFieldValue(sanitizedArgs, fieldName, valueNode, kind, context, excludedVars, remainingBudget, true, null);
            }
        }

        // Pass 2: Selector & frame fields (conservative rules, respects remaining budget + whole-region text-matcher allowance for assert_text)
        final Map<String, Integer> postDataBudget = new HashMap<>(remainingBudget);
        final Map<String, Integer> selectorWholeRegionAllowance = isTextAssertion
            ? buildSelectorWholeRegionBudget(prePass1Budget, postDataBudget)
            : null;
        for (final String fieldName : fieldNames)
        {
            if (isSkippedToolField(fieldName, storeKeyField, isAssertCount, isAssertAttribute, isScriptTool, isBranch))
            {
                continue;
            }
            final JsonNode valueNode = sanitizedArgs.get(fieldName);
            if (valueNode == null || (!valueNode.isTextual() && !valueNode.isArray() && !valueNode.isObject()))
            {
                continue;
            }
            if (isSelectorToolField(fieldName, isUrlTool))
            {
                sanitizeJsonFieldValue(
                    sanitizedArgs,
                    fieldName,
                    valueNode,
                    FieldKind.SELECTOR,
                    context,
                    excludedVars,
                    new HashMap<>(postDataBudget),
                    false,
                    selectorWholeRegionAllowance
                );
            }
        }

        // Pass 3: Remaining prose or nested fields
        for (final String fieldName : fieldNames)
        {
            if (isSkippedToolField(fieldName, storeKeyField, isAssertCount, isAssertAttribute, isScriptTool, isBranch))
            {
                continue;
            }
            if (isFillForm && "fields".equals(fieldName))
            {
                continue;
            }
            final JsonNode valueNode = sanitizedArgs.get(fieldName);
            if (valueNode == null || (!valueNode.isTextual() && !valueNode.isArray() && !valueNode.isObject()))
            {
                continue;
            }
            if (classifyToolFieldPass1(fieldName, isUrlTool) == null && !isSelectorToolField(fieldName, isUrlTool))
            {
                sanitizeJsonFieldValue(sanitizedArgs, fieldName, valueNode, FieldKind.PROSE, context, excludedVars, null, false, null);
            }
        }

        return new ToolCall(call.callId(), call.toolName(), sanitizedArgs);
    }

    /**
     * Scrubs only sensitive session values (from {@link SessionData#getRawSensitiveData()})
     * in the given action using alphanumeric edge boundaries while preserving already-resolved
     * non-sensitive values and action metadata.
     *
     * @param rawAction the action to scrub
     * @param data the active session data container identifying sensitive credentials
     * @return the action with sensitive credential literals replaced by placeholders
     */
    public Action sanitizeSensitiveOnly(final Action rawAction, final SessionData data)
    {
        if (rawAction == null || data == null)
        {
            return rawAction;
        }
        final Map<String, String> sensitiveMap = data.getRawSensitiveData();
        if (sensitiveMap == null || sensitiveMap.isEmpty())
        {
            return rawAction;
        }
        final List<Map.Entry<String, String>> sortedSensitive = sortEntriesDescending(sensitiveMap);
        if (sortedSensitive.isEmpty())
        {
            return rawAction;
        }
        final Set<String> knownPlaceholderKeys = LlmSanitizerHelper.collectKnownPlaceholderKeys(data, null);
        return sanitizeActionSensitiveOnlyRecursive(rawAction, sortedSensitive, knownPlaceholderKeys);
    }

    private Action sanitizeActionSensitiveOnlyRecursive(
            final Action rawAction,
            final List<Map.Entry<String, String>> sortedSensitive,
            final Set<String> knownPlaceholderKeys)
    {
        if (rawAction == null)
        {
            return null;
        }

        final String actionType = rawAction.getType() != null ? rawAction.getType().trim().toUpperCase(Locale.ROOT) : "";
        final boolean isUrlTarget = "NAVIGATE".equals(actionType) || "GOTO".equals(actionType) || "ASSERT_URL".equals(actionType);
        final boolean isFillForm = "FILL_FORM".equals(actionType);

        final List<String> sanitizedValues = new ArrayList<>();
        for (final String val : rawAction.getValues())
        {
            if (isFillForm)
            {
                sanitizedValues.add(scrubFillFormValueSensitiveOnly(val, sortedSensitive, knownPlaceholderKeys));
            }
            else
            {
                sanitizedValues.add(replaceSensitiveWithBoundaries(val, sortedSensitive, knownPlaceholderKeys, false));
            }
        }

        final String sanitizedTarget = replaceSensitiveWithBoundaries(rawAction.getTarget(), sortedSensitive, knownPlaceholderKeys, !isUrlTarget);
        final String sanitizedDesc = replaceSensitiveWithBoundaries(rawAction.getDescription(), sortedSensitive, knownPlaceholderKeys, false);
        final String sanitizedReasoning = replaceSensitiveWithBoundaries(rawAction.getReasoning(), sortedSensitive, knownPlaceholderKeys, false);

        final Action sanitizedAction = new Action(
            rawAction.getType(),
            sanitizedTarget,
            sanitizedValues,
            sanitizedDesc,
            sanitizedReasoning,
            rawAction.isRegex(),
            rawAction.isNegated()
        );

        sanitizedAction.setStepInstruction(replaceSensitiveWithBoundaries(rawAction.getStepInstruction(), sortedSensitive, knownPlaceholderKeys, false));
        sanitizedAction.setStepLine(rawAction.getStepLine());
        sanitizedAction.setStepFile(rawAction.getStepFile());
        sanitizedAction.setStepScreenshotHash(rawAction.getStepScreenshotHash());
        sanitizedAction.setAdjust(rawAction.getAdjust());
        sanitizedAction.setSelfCritique(rawAction.getSelfCritique());

        final List<LocatorCandidate> sanitizedCandidates = new ArrayList<>();
        if (rawAction.getCandidateLocators() != null)
        {
            for (final LocatorCandidate candidate : rawAction.getCandidateLocators())
            {
                if (candidate != null)
                {
                    final String cleanLoc = replaceSensitiveWithBoundaries(candidate.getLocator(), sortedSensitive, knownPlaceholderKeys, true);
                    sanitizedCandidates.add(new LocatorCandidate(
                        cleanLoc, candidate.getStrategy(), candidate.getScore(), candidate.getReasoning()));
                }
            }
        }
        sanitizedAction.setCandidateLocators(sanitizedCandidates);
        sanitizedAction.setDomFeatureVector(rawAction.getDomFeatureVector());
        sanitizedAction.setDurationMs(rawAction.getDurationMs());
        sanitizedAction.setDelayMs(rawAction.getDelayMs());
        sanitizedAction.setHasElse(rawAction.getHasElse());
        if (rawAction.getFrame() != null)
        {
            sanitizedAction.setFrame(replaceSensitiveWithBoundaries(rawAction.getFrame(), sortedSensitive, knownPlaceholderKeys, true));
        }
        sanitizedAction.setSubStepIndex(rawAction.getSubStepIndex());
        if (rawAction.getSubStepInstruction() != null)
        {
            sanitizedAction.setSubStepInstruction(replaceSensitiveWithBoundaries(rawAction.getSubStepInstruction(), sortedSensitive, knownPlaceholderKeys, false));
        }
        sanitizedAction.setHealed(rawAction.isHealed());
        if (rawAction.getExpectedTarget() != null)
        {
            sanitizedAction.setExpectedTarget(replaceSensitiveWithBoundaries(rawAction.getExpectedTarget(), sortedSensitive, knownPlaceholderKeys, true));
        }

        sanitizeActionParametersSensitiveOnly(rawAction.getParameters(), sanitizedAction.getParameters(), sortedSensitive, knownPlaceholderKeys);

        if (rawAction.getCondition() != null)
        {
            final List<Action> sanitizedCondition = new ArrayList<>();
            for (final Action condAct : rawAction.getCondition())
            {
                sanitizedCondition.add(sanitizeActionSensitiveOnlyRecursive(condAct, sortedSensitive, knownPlaceholderKeys));
            }
            sanitizedAction.setCondition(sanitizedCondition);
        }

        if (rawAction.getThen() != null)
        {
            final List<Action> sanitizedThen = new ArrayList<>();
            for (final Action thenAct : rawAction.getThen())
            {
                sanitizedThen.add(sanitizeActionSensitiveOnlyRecursive(thenAct, sortedSensitive, knownPlaceholderKeys));
            }
            sanitizedAction.setThen(sanitizedThen);
        }

        if (rawAction.getElseActions() != null)
        {
            final List<Action> sanitizedElse = new ArrayList<>();
            for (final Action elseAct : rawAction.getElseActions())
            {
                sanitizedElse.add(sanitizeActionSensitiveOnlyRecursive(elseAct, sortedSensitive, knownPlaceholderKeys));
            }
            sanitizedAction.setElseActions(sanitizedElse);
        }

        return sanitizedAction;
    }

    /**
     * Sanitizes raw text content against SessionData variables using unscoped prose rules.
     *
     * @param input the raw input string
     * @param data the SessionData variable container
     * @return the sanitized string with variables replaced
     */
    public String sanitizeText(final String input, final SessionData data)
    {
        return sanitizeText(input, data, Collections.emptySet());
    }

    /**
     * Sanitizes raw text content against SessionData variables using unscoped prose rules,
     * excluding specified target variable keys.
     *
     * @param input the raw input string
     * @param data the SessionData variable container
     * @param excludedVars set of variable names that must not be used for replacement
     * @return the sanitized string with variables replaced
     */
    public String sanitizeText(final String input, final SessionData data, final Set<String> excludedVars)
    {
        if (input == null || input.isEmpty() || data == null)
        {
            return input;
        }
        return sanitizeText(input, SanitizationContext.unscoped(data), FieldKind.PROSE, excludedVars);
    }

    /**
     * Sanitizes prose text using the given {@link SanitizationContext}.
     *
     * @param input the raw text string
     * @param context the sanitization context
     * @return sanitized string
     */
    public String sanitizeText(final String input, final SanitizationContext context)
    {
        return sanitizeText(input, context, FieldKind.PROSE, Collections.emptySet());
    }

    /**
     * Sanitizes text for a specific {@link FieldKind} using the given {@link SanitizationContext}.
     *
     * @param input the raw text string
     * @param context the sanitization context
     * @param fieldKind syntactic field category
     * @return sanitized string
     */
    public String sanitizeText(final String input, final SanitizationContext context, final FieldKind fieldKind)
    {
        return sanitizeText(input, context, fieldKind, Collections.emptySet());
    }

    /**
     * Sanitizes text for a specific {@link FieldKind} using the given {@link SanitizationContext},
     * excluding specified variable names.
     *
     * @param input the raw text string
     * @param context the sanitization context
     * @param fieldKind syntactic field category
     * @param excludedVars variable names excluded from replacement
     * @return sanitized string
     */
    public String sanitizeText(
            final String input,
            final SanitizationContext context,
            final FieldKind fieldKind,
            final Set<String> excludedVars)
    {
        Map<String, Integer> budget = null;
        if (context != null && (fieldKind == FieldKind.SELECTOR || fieldKind == FieldKind.DATA_VALUE || fieldKind == FieldKind.URL))
        {
            budget = new HashMap<>(context.getOccurrenceBudget());
            if (fieldKind != FieldKind.SELECTOR)
            {
                debitExistingPlaceholders(input, budget);
            }
        }
        return sanitizeTextInternal(input, context, fieldKind, excludedVars, budget);
    }

    private String sanitizeAssertAttributeValue(
            final String rawVal,
            final SanitizationContext context,
            final Set<String> excludedVars,
            final Map<String, Integer> remainingBudget)
    {
        if (rawVal == null || rawVal.isEmpty())
        {
            return rawVal;
        }
        final int eqIdx = rawVal.indexOf('=');
        if (eqIdx <= 0)
        {
            return rawVal;
        }
        final String attrPrefix = rawVal.substring(0, eqIdx + 1);
        final String expectedVal = rawVal.substring(eqIdx + 1);
        debitExistingPlaceholders(expectedVal, remainingBudget);
        final String sanitizedExpected = sanitizeTextInternal(expectedVal, context, FieldKind.DATA_VALUE, excludedVars, remainingBudget);
        return sanitizedExpected.equals(expectedVal) ? rawVal : attrPrefix + sanitizedExpected;
    }

    private String sanitizeFillFormActionValue(
            final String rawVal,
            final SanitizationContext context,
            final Set<String> excludedVars,
            final Map<String, Integer> remainingBudget)
    {
        if (rawVal == null || rawVal.isBlank())
        {
            return rawVal;
        }
        final String trimmed = rawVal.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]"))
        {
            try
            {
                final JsonNode tree = MAPPER.readTree(rawVal);
                if (tree instanceof final ArrayNode arr)
                {
                    if (sanitizeFillFormArray(arr, context, excludedVars, remainingBudget))
                    {
                        return MAPPER.writeValueAsString(arr);
                    }
                    return rawVal;
                }
            }
            catch (final Exception ignored)
            {
            }
        }
        return sanitizeTextInternal(rawVal, context, FieldKind.DATA_VALUE, excludedVars, remainingBudget);
    }

    private void sanitizeJsonFieldValue(
            final ObjectNode parent,
            final String fieldName,
            final JsonNode valueNode,
            final FieldKind fieldKind,
            final SanitizationContext context,
            final Set<String> excludedVars,
            final Map<String, Integer> budgetMap,
            final boolean debitExisting,
            final Map<String, Integer> selectorWholeRegionAllowance)
    {
        if (valueNode.isTextual())
        {
            final String raw = valueNode.asText();
            if (debitExisting)
            {
                debitExistingPlaceholders(raw, budgetMap);
            }
            final Map<String, Integer> wholeRegionBudget = fieldKind == FieldKind.SELECTOR
                ? prepareSelectorWholeRegionBudget(raw, selectorWholeRegionAllowance)
                : null;
            final String cleaned = sanitizeTextInternal(raw, context, fieldKind, excludedVars, budgetMap, wholeRegionBudget);
            if (!cleaned.equals(raw))
            {
                parent.put(fieldName, cleaned);
            }
        }
        else if (valueNode instanceof final ArrayNode arr)
        {
            sanitizeJsonArray(arr, fieldKind, context, excludedVars, budgetMap, debitExisting, selectorWholeRegionAllowance);
        }
        else if (valueNode instanceof final ObjectNode obj)
        {
            sanitizeJsonObject(obj, fieldKind, context, excludedVars, budgetMap, debitExisting, selectorWholeRegionAllowance);
        }
    }

    private void sanitizeJsonObject(
            final ObjectNode obj,
            final FieldKind fieldKind,
            final SanitizationContext context,
            final Set<String> excludedVars,
            final Map<String, Integer> budgetMap,
            final boolean debitExisting,
            final Map<String, Integer> selectorWholeRegionAllowance)
    {
        for (final String childKey : collectFieldNames(obj))
        {
            if (TOOL_SKIP_FIELDS.contains(childKey))
            {
                continue;
            }
            final JsonNode child = obj.get(childKey);
            if (child != null)
            {
                sanitizeJsonFieldValue(
                    obj, childKey, child, fieldKind, context, excludedVars, budgetMap, debitExisting, selectorWholeRegionAllowance);
            }
        }
    }

    private void sanitizeJsonArray(
            final ArrayNode arr,
            final FieldKind fieldKind,
            final SanitizationContext context,
            final Set<String> excludedVars,
            final Map<String, Integer> budgetMap,
            final boolean debitExisting,
            final Map<String, Integer> selectorWholeRegionAllowance)
    {
        for (int i = 0; i < arr.size(); i++)
        {
            final JsonNode elem = arr.get(i);
            if (elem == null)
            {
                continue;
            }
            if (elem.isTextual())
            {
                final String raw = elem.asText();
                if (debitExisting)
                {
                    debitExistingPlaceholders(raw, budgetMap);
                }
                final Map<String, Integer> wholeRegionBudget = fieldKind == FieldKind.SELECTOR
                    ? prepareSelectorWholeRegionBudget(raw, selectorWholeRegionAllowance)
                    : null;
                final String cleaned = sanitizeTextInternal(raw, context, fieldKind, excludedVars, budgetMap, wholeRegionBudget);
                if (!cleaned.equals(raw))
                {
                    arr.set(i, TextNode.valueOf(cleaned));
                }
            }
            else if (elem instanceof final ObjectNode childObj)
            {
                sanitizeJsonObject(childObj, fieldKind, context, excludedVars, budgetMap, debitExisting, selectorWholeRegionAllowance);
            }
            else if (elem instanceof final ArrayNode childArr)
            {
                sanitizeJsonArray(childArr, fieldKind, context, excludedVars, budgetMap, debitExisting, selectorWholeRegionAllowance);
            }
        }
    }

    private void sanitizeActionParameters(
            final Map<String, Object> sourceParams,
            final Map<String, Object> targetParams,
            final boolean isFillForm,
            final SanitizationContext context,
            final Set<String> excludedVars,
            final Map<String, Integer> baseBudget)
    {
        if (sourceParams == null || sourceParams.isEmpty())
        {
            return;
        }
        for (final Map.Entry<String, Object> entry : sourceParams.entrySet())
        {
            final String key = entry.getKey();
            final Object value = entry.getValue();
            if ("fields".equals(key) && (isFillForm || value instanceof ArrayNode || value instanceof List<?>))
            {
                if (value instanceof final ArrayNode arr)
                {
                    final ArrayNode copy = arr.deepCopy();
                    sanitizeFillFormArray(copy, context, excludedVars, new HashMap<>(baseBudget));
                    targetParams.put(key, copy);
                    continue;
                }
                if (value instanceof final List<?> list)
                {
                    final JsonNode tree = MAPPER.valueToTree(list);
                    if (tree instanceof final ArrayNode arr)
                    {
                        sanitizeFillFormArray(arr, context, excludedVars, new HashMap<>(baseBudget));
                        targetParams.put(key, arr);
                        continue;
                    }
                }
            }
            targetParams.put(key, sanitizeParameterObject(value, context, excludedVars, baseBudget));
        }
    }

    private Object sanitizeParameterObject(
            final Object value,
            final SanitizationContext context,
            final Set<String> excludedVars,
            final Map<String, Integer> baseBudget)
    {
        if (value == null)
        {
            return null;
        }
        if (value instanceof final String str)
        {
            final Map<String, Integer> localBudget = new HashMap<>(baseBudget);
            debitExistingPlaceholders(str, localBudget);
            return sanitizeTextInternal(str, context, FieldKind.DATA_VALUE, excludedVars, localBudget);
        }
        if (value instanceof final JsonNode node)
        {
            final JsonNode copy = node.deepCopy();
            return sanitizeGenericJsonNode(copy, context, excludedVars, baseBudget);
        }
        if (value instanceof final Map<?, ?> map)
        {
            final Map<String, Object> copyMap = new LinkedHashMap<>();
            for (final Map.Entry<?, ?> e : map.entrySet())
            {
                if (e.getKey() != null)
                {
                    copyMap.put(String.valueOf(e.getKey()), sanitizeParameterObject(e.getValue(), context, excludedVars, baseBudget));
                }
            }
            return copyMap;
        }
        if (value instanceof final List<?> list)
        {
            final List<Object> copyList = new ArrayList<>(list.size());
            for (final Object elem : list)
            {
                copyList.add(sanitizeParameterObject(elem, context, excludedVars, baseBudget));
            }
            return copyList;
        }
        return value;
    }

    private JsonNode sanitizeGenericJsonNode(
            final JsonNode node,
            final SanitizationContext context,
            final Set<String> excludedVars,
            final Map<String, Integer> baseBudget)
    {
        if (node == null || node.isNull())
        {
            return node;
        }
        if (node.isTextual())
        {
            final String raw = node.asText();
            final Map<String, Integer> localBudget = new HashMap<>(baseBudget);
            debitExistingPlaceholders(raw, localBudget);
            final String cleaned = sanitizeTextInternal(raw, context, FieldKind.DATA_VALUE, excludedVars, localBudget);
            return cleaned.equals(raw) ? node : TextNode.valueOf(cleaned);
        }
        if (node instanceof final ObjectNode obj)
        {
            final List<String> keys = collectFieldNames(obj);
            for (final String k : keys)
            {
                final JsonNode child = obj.get(k);
                final JsonNode sanitizedChild = sanitizeGenericJsonNode(child, context, excludedVars, baseBudget);
                if (sanitizedChild != child)
                {
                    obj.set(k, sanitizedChild);
                }
            }
            return obj;
        }
        if (node instanceof final ArrayNode arr)
        {
            for (int i = 0; i < arr.size(); i++)
            {
                final JsonNode child = arr.get(i);
                final JsonNode sanitizedChild = sanitizeGenericJsonNode(child, context, excludedVars, baseBudget);
                if (sanitizedChild != child)
                {
                    arr.set(i, sanitizedChild);
                }
            }
            return arr;
        }
        return node;
    }

    private static String scrubFillFormValueSensitiveOnly(
            final String rawVal,
            final List<Map.Entry<String, String>> sortedSensitive,
            final Set<String> knownPlaceholderKeys)
    {
        if (rawVal == null || rawVal.isBlank())
        {
            return rawVal;
        }
        final String trimmed = rawVal.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]"))
        {
            try
            {
                final JsonNode tree = MAPPER.readTree(rawVal);
                if (tree instanceof final ArrayNode arr)
                {
                    final JsonNode snapshot = arr.deepCopy();
                    final JsonNode scrubbed = scrubJsonNodeSensitiveOnly(arr, sortedSensitive, knownPlaceholderKeys, false);
                    return snapshot.equals(scrubbed) ? rawVal : MAPPER.writeValueAsString(scrubbed);
                }
            }
            catch (final Exception ignored)
            {
            }
        }
        return replaceSensitiveWithBoundaries(rawVal, sortedSensitive, knownPlaceholderKeys, false);
    }

    private static void sanitizeActionParametersSensitiveOnly(
            final Map<String, Object> sourceParams,
            final Map<String, Object> targetParams,
            final List<Map.Entry<String, String>> sortedSensitive,
            final Set<String> knownPlaceholderKeys)
    {
        if (sourceParams == null || sourceParams.isEmpty())
        {
            return;
        }
        for (final Map.Entry<String, Object> entry : sourceParams.entrySet())
        {
            final String key = entry.getKey();
            final boolean isSelector = key != null && TOOL_SELECTOR_FIELDS.contains(key);
            targetParams.put(key, scrubParameterValueSensitiveOnly(entry.getValue(), sortedSensitive, knownPlaceholderKeys, isSelector));
        }
    }

    private static Object scrubParameterValueSensitiveOnly(
            final Object value,
            final List<Map.Entry<String, String>> sortedSensitive,
            final Set<String> knownPlaceholderKeys,
            final boolean isSelector)
    {
        if (value == null)
        {
            return null;
        }
        if (value instanceof final String str)
        {
            return replaceSensitiveWithBoundaries(str, sortedSensitive, knownPlaceholderKeys, isSelector);
        }
        if (value instanceof final JsonNode node)
        {
            return scrubJsonNodeSensitiveOnly(node.deepCopy(), sortedSensitive, knownPlaceholderKeys, isSelector);
        }
        if (value instanceof final Map<?, ?> map)
        {
            final Map<String, Object> copyMap = new LinkedHashMap<>();
            for (final Map.Entry<?, ?> e : map.entrySet())
            {
                if (e.getKey() != null)
                {
                    final String keyStr = String.valueOf(e.getKey());
                    final boolean childIsSelector = isSelector || TOOL_SELECTOR_FIELDS.contains(keyStr);
                    copyMap.put(keyStr, scrubParameterValueSensitiveOnly(e.getValue(), sortedSensitive, knownPlaceholderKeys, childIsSelector));
                }
            }
            return copyMap;
        }
        if (value instanceof final List<?> list)
        {
            final List<Object> copyList = new ArrayList<>(list.size());
            for (final Object elem : list)
            {
                copyList.add(scrubParameterValueSensitiveOnly(elem, sortedSensitive, knownPlaceholderKeys, isSelector));
            }
            return copyList;
        }
        return value;
    }

    private static JsonNode scrubJsonNodeSensitiveOnly(
            final JsonNode node,
            final List<Map.Entry<String, String>> sortedSensitive,
            final Set<String> knownPlaceholderKeys,
            final boolean isSelector)
    {
        if (node == null || node.isNull())
        {
            return node;
        }
        if (node.isTextual())
        {
            final String raw = node.asText();
            final String cleaned = replaceSensitiveWithBoundaries(raw, sortedSensitive, knownPlaceholderKeys, isSelector);
            return cleaned.equals(raw) ? node : TextNode.valueOf(cleaned);
        }
        if (node instanceof final ObjectNode obj)
        {
            final List<String> keys = collectFieldNames(obj);
            for (final String k : keys)
            {
                final JsonNode child = obj.get(k);
                final boolean childIsSelector = isSelector || TOOL_SELECTOR_FIELDS.contains(k);
                final JsonNode scrubbedChild = scrubJsonNodeSensitiveOnly(child, sortedSensitive, knownPlaceholderKeys, childIsSelector);
                if (scrubbedChild != child)
                {
                    obj.set(k, scrubbedChild);
                }
            }
            return obj;
        }
        if (node instanceof final ArrayNode arr)
        {
            for (int i = 0; i < arr.size(); i++)
            {
                final JsonNode child = arr.get(i);
                final JsonNode scrubbedChild = scrubJsonNodeSensitiveOnly(child, sortedSensitive, knownPlaceholderKeys, isSelector);
                if (scrubbedChild != child)
                {
                    arr.set(i, scrubbedChild);
                }
            }
            return arr;
        }
        return node;
    }

    private boolean sanitizeFillFormArray(
            final ArrayNode fieldsArray,
            final SanitizationContext context,
            final Set<String> excludedVars,
            final Map<String, Integer> remainingBudget)
    {
        boolean changed = false;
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
                final JsonNode valNode = entry.get(dataKey);
                if (valNode != null && valNode.isTextual())
                {
                    final String raw = valNode.asText();
                    debitExistingPlaceholders(raw, entryBudget);
                    final String cleaned = sanitizeTextInternal(raw, context, FieldKind.DATA_VALUE, excludedVars, entryBudget);
                    if (!cleaned.equals(raw))
                    {
                        entry.put(dataKey, cleaned);
                        changed = true;
                    }
                }
            }
            for (final String selKey : List.of("selector", "target", "locator", "frame", "frameSelector", "frameId"))
            {
                final JsonNode selNode = entry.get(selKey);
                if (selNode != null && selNode.isTextual())
                {
                    final String raw = selNode.asText();
                    final String cleaned = sanitizeTextInternal(raw, context, FieldKind.SELECTOR, excludedVars, new HashMap<>(entryBudget));
                    if (!cleaned.equals(raw))
                    {
                        entry.put(selKey, cleaned);
                        changed = true;
                    }
                }
            }
        }
        return changed;
    }

    private static String sanitizeTextInternal(
            final String input,
            final SanitizationContext context,
            final FieldKind fieldKind,
            final Set<String> excludedVars,
            final Map<String, Integer> budgetMap)
    {
        return sanitizeTextInternal(input, context, fieldKind, excludedVars, budgetMap, null);
    }

    private static String sanitizeTextInternal(
            final String input,
            final SanitizationContext context,
            final FieldKind fieldKind,
            final Set<String> excludedVars,
            final Map<String, Integer> budgetMap,
            final Map<String, Integer> selectorWholeRegionBudget)
    {
        if (input == null || input.isEmpty() || context == null || fieldKind == FieldKind.SKIP || context.getCandidates().isEmpty())
        {
            return input;
        }

        String clean = input;
        for (final SanitizationCandidate candidate : context.getCandidates())
        {
            if (isExcluded(candidate, excludedVars))
            {
                continue;
            }

            final String rawVal = candidate.rawValue();
            if (rawVal == null || rawVal.isEmpty() || !clean.contains(rawVal))
            {
                continue;
            }

            // Tier 3: Unreferenced sensitive defense-in-depth in step-scoped mode
            if (candidate.tier() == SanitizationContext.TIER_UNREFERENCED_SENSITIVE)
            {
                if (context.containsVerbatimInTemplates(rawVal))
                {
                    continue;
                }
                if (fieldKind == FieldKind.SELECTOR)
                {
                    if (!LlmSanitizerHelper.isNonTrivialSecret(rawVal))
                    {
                        continue;
                    }
                    clean = replaceCandidateOutsideTokens(clean, candidate, REDACTED_TOKEN, fieldKind, context, null, true, null);
                    continue;
                }
                if (fieldKind != FieldKind.PROSE && LlmSanitizerHelper.isNonTrivialSecret(rawVal) && clean.equals(rawVal))
                {
                    clean = candidate.replacement();
                    continue;
                }
                clean = replaceCandidateOutsideTokens(clean, candidate, REDACTED_TOKEN, fieldKind, context, null, true, null);
                continue;
            }

            // Minimum length guards per tier (including whole-value restriction for short Tier 1 values)
            if (!isEligibleLength(candidate, clean, fieldKind))
            {
                continue;
            }

            // Occurrence budget enforcement for SELECTOR or short Tier 1 fields on Tier 0/1 template variables
            // (Sensitive secrets must never be left in plaintext inside selectors due to budget exhaustion;
            // non-short Tier 1 whole-region TEXT_MATCHER/IFRAME_NAME_ATTR matches retain replay parity via selectorWholeRegionBudget.)
            final boolean budgetExhausted = !candidate.sensitive()
                && (fieldKind == FieldKind.SELECTOR || isShortNonSensitiveTier1(candidate))
                && !candidate.inHint()
                && budgetMap != null
                && candidate.tier() <= SanitizationContext.TIER_EXPLICIT_TEMPLATE
                && !hasAvailableBudget(candidate, budgetMap);
            final boolean allowWholeRegionFallback = budgetExhausted
                && fieldKind == FieldKind.SELECTOR
                && !isShortNonSensitiveTier1(candidate)
                && selectorWholeRegionBudget != null
                && hasAvailableBudget(candidate, selectorWholeRegionBudget);
            if (budgetExhausted && !allowWholeRegionFallback)
            {
                continue;
            }

            final Map<String, Integer> activeBudget = (fieldKind == FieldKind.DATA_VALUE || fieldKind == FieldKind.URL || fieldKind == FieldKind.SELECTOR)
                ? budgetMap
                : null;

            clean = replaceCandidateOutsideTokens(
                clean,
                candidate,
                candidate.replacement(),
                fieldKind,
                context,
                activeBudget,
                false,
                fieldKind == FieldKind.SELECTOR ? selectorWholeRegionBudget : null
            );
        }

        return clean;
    }

    private static boolean isExcluded(final SanitizationCandidate candidate, final Set<String> excludedVars)
    {
        if (excludedVars == null || excludedVars.isEmpty())
        {
            return false;
        }
        if (candidate.key() != null && excludedVars.contains(candidate.key()))
        {
            return true;
        }
        for (final String k : candidate.compositeKeys())
        {
            if (excludedVars.contains(k))
            {
                return true;
            }
        }
        return false;
    }

    private static boolean isShortNonSensitiveTier1(final SanitizationCandidate candidate)
    {
        return candidate != null
            && !candidate.sensitive()
            && candidate.tier() == SanitizationContext.TIER_EXPLICIT_TEMPLATE
            && candidate.rawValue().length() < MIN_UNSCOPED_GENERAL_LENGTH;
    }

    private static boolean isEligibleLength(
            final SanitizationCandidate candidate,
            final String currentText,
            final FieldKind fieldKind)
    {
        if (candidate.sensitive() || candidate.tier() == SanitizationContext.TIER_COMPOSITE_TEMPLATE)
        {
            return true;
        }
        if (isShortNonSensitiveTier1(candidate))
        {
            if (fieldKind == FieldKind.SELECTOR)
            {
                return true;
            }
            return currentText.equals(candidate.rawValue());
        }
        final int len = candidate.rawValue().length();
        if (candidate.tier() == SanitizationContext.TIER_STORED_NAMED)
        {
            if (fieldKind == FieldKind.DATA_VALUE && currentText.equals(candidate.rawValue()))
            {
                return len >= 1;
            }
            return len >= MIN_TIER2_SUBSTRING_LENGTH;
        }
        return len >= MIN_UNSCOPED_GENERAL_LENGTH;
    }

    private static boolean hasAvailableBudget(final SanitizationCandidate candidate, final Map<String, Integer> budgetMap)
    {
        if (candidate.compositeKeys().isEmpty())
        {
            return true;
        }
        for (final String key : candidate.compositeKeys())
        {
            if (budgetMap.getOrDefault(key, 0) <= 0)
            {
                return false;
            }
        }
        return true;
    }

    private static void consumeBudget(final SanitizationCandidate candidate, final Map<String, Integer> budgetMap)
    {
        if (budgetMap == null || candidate.tier() > SanitizationContext.TIER_EXPLICIT_TEMPLATE)
        {
            return;
        }
        for (final String key : candidate.compositeKeys())
        {
            budgetMap.computeIfPresent(key, (k, count) -> Math.max(0, count - 1));
        }
    }

    private static void debitExistingPlaceholders(final String text, final Map<String, Integer> budgetMap)
    {
        if (text == null || budgetMap == null || budgetMap.isEmpty() || !text.contains("${"))
        {
            return;
        }
        final Matcher matcher = VARIABLE_PATTERN.matcher(text);
        while (matcher.find())
        {
            final String key = matcher.group(1);
            if (key != null && !key.isEmpty())
            {
                budgetMap.computeIfPresent(key, (k, count) -> Math.max(0, count - 1));
            }
        }
    }

    private static Map<String, Integer> buildSelectorWholeRegionBudget(
            final Map<String, Integer> prePass1Budget,
            final Map<String, Integer> postPass1Budget)
    {
        if (prePass1Budget == null || prePass1Budget.isEmpty() || postPass1Budget == null)
        {
            return null;
        }
        Map<String, Integer> allowance = null;
        for (final Map.Entry<String, Integer> entry : prePass1Budget.entrySet())
        {
            final int preCount = entry.getValue() != null ? entry.getValue() : 0;
            final int postCount = postPass1Budget.getOrDefault(entry.getKey(), 0);
            if (preCount > 0 && postCount <= 0)
            {
                if (allowance == null)
                {
                    allowance = new HashMap<>();
                }
                allowance.put(entry.getKey(), preCount);
            }
        }
        return allowance;
    }

    private static Map<String, Integer> prepareSelectorWholeRegionBudget(
            final String selectorText,
            final Map<String, Integer> baseAllowance)
    {
        if (baseAllowance == null || baseAllowance.isEmpty())
        {
            return null;
        }
        final Map<String, Integer> copy = new HashMap<>(baseAllowance);
        debitExistingPlaceholders(selectorText, copy);
        return copy;
    }

    private static boolean isWholeAutoParameterizableRegionMatch(
            final String text,
            final int matchStart,
            final int matchEnd,
            final SanitizationCandidate candidate)
    {
        final Region region = SelectorSyntaxHelper.findInnermostRegion(text, matchStart, matchEnd);
        if (region == null || (region.kind() != RegionKind.TEXT_MATCHER && region.kind() != RegionKind.IFRAME_NAME_ATTR))
        {
            return false;
        }
        final String unquoted = stripOuterMatchingQuotes(text.substring(region.start(), region.end()).trim());
        return unquoted.equals(candidate.rawValue());
    }

    private static String replaceCandidateOutsideTokens(
            final String text,
            final SanitizationCandidate candidate,
            final String replacement,
            final FieldKind fieldKind,
            final SanitizationContext context,
            final Map<String, Integer> budgetToConsume,
            final boolean redactedOnlyFallback,
            final Map<String, Integer> selectorWholeRegionBudget)
    {
        final String target = candidate.rawValue();
        final int targetLen = target.length();
        final int textLen = text.length();
        final StringBuilder result = new StringBuilder(textLen);
        int i = 0;
        boolean modified = false;
        final boolean nonTrivialSecret = candidate.sensitive() && LlmSanitizerHelper.isNonTrivialSecret(target);
        final boolean enforcePerMatchBudget = budgetToConsume != null
            && !candidate.sensitive()
            && !candidate.inHint()
            && candidate.tier() <= SanitizationContext.TIER_EXPLICIT_TEMPLATE
            && (fieldKind == FieldKind.SELECTOR || isShortNonSensitiveTier1(candidate));

        while (i < textLen)
        {
            if (text.startsWith("${", i))
            {
                final int closeIdx = findSimplePlaceholderEnd(text, i);
                if (closeIdx != -1)
                {
                    final String innerKey = text.substring(i + 2, closeIdx);
                    if (!candidate.sensitive() || isKnownPlaceholderKey(innerKey, context))
                    {
                        result.append(text, i, closeIdx + 1);
                        i = closeIdx + 1;
                        continue;
                    }
                    if (innerKey.contains(target) && !context.containsVerbatimInTemplates(target))
                    {
                        final String scrubbedInner = replaceCandidateOutsideTokens(
                            innerKey, candidate, REDACTED_TOKEN, FieldKind.PROSE, context, null, true, null);
                        if (!scrubbedInner.equals(innerKey))
                        {
                            result.append("${").append(scrubbedInner).append('}');
                            modified = true;
                            i = closeIdx + 1;
                            continue;
                        }
                    }
                    result.append(text, i, closeIdx + 1);
                    i = closeIdx + 1;
                    continue;
                }
            }
            if (text.startsWith(REDACTED_TOKEN, i))
            {
                result.append(REDACTED_TOKEN);
                i += REDACTED_TOKEN.length();
                continue;
            }
            if (text.startsWith("[MASKED_", i))
            {
                final int closeBracket = text.indexOf(']', i);
                if (closeBracket != -1)
                {
                    result.append(text, i, closeBracket + 1);
                    i = closeBracket + 1;
                    continue;
                }
            }

            if (text.startsWith(target, i))
            {
                final int matchStart = i;
                final int matchEnd = i + targetLen;
                if (redactedOnlyFallback)
                {
                    if (fieldKind == FieldKind.SELECTOR)
                    {
                        final RegionKind regionKind = SelectorSyntaxHelper.classifySpan(text, matchStart, matchEnd);
                        if (regionKind != RegionKind.BARE_STRUCTURAL
                                && regionKind != RegionKind.ENUM_ATTR_VALUE
                                && nonTrivialSecret)
                        {
                            result.append(REDACTED_TOKEN);
                            modified = true;
                            i = matchEnd;
                            continue;
                        }
                    }
                    else if (nonTrivialSecret || hasAlphanumericOrEncodingBoundaries(text, matchStart, matchEnd))
                    {
                        result.append(REDACTED_TOKEN);
                        modified = true;
                        i = matchEnd;
                        continue;
                    }
                }
                else
                {
                    final boolean primaryBudgetOk = !enforcePerMatchBudget || hasAvailableBudget(candidate, budgetToConsume);
                    final boolean useWholeRegionAllowance = !primaryBudgetOk
                        && enforcePerMatchBudget
                        && fieldKind == FieldKind.SELECTOR
                        && !isShortNonSensitiveTier1(candidate)
                        && selectorWholeRegionBudget != null
                        && hasAvailableBudget(candidate, selectorWholeRegionBudget)
                        && isWholeAutoParameterizableRegionMatch(text, matchStart, matchEnd, candidate);
                    if ((primaryBudgetOk || useWholeRegionAllowance)
                            && isMatchPermitted(text, matchStart, matchEnd, candidate, fieldKind, context))
                    {
                        result.append(replacement);
                        consumeBudget(candidate, useWholeRegionAllowance ? selectorWholeRegionBudget : budgetToConsume);
                        modified = true;
                        i = matchEnd;
                        continue;
                    }
                    // Sensitive non-trivial occurrences (and encoding-delimited secrets in non-selector fields) never leak plaintext
                    if (candidate.sensitive()
                            && !context.containsVerbatimInTemplates(target)
                            && (nonTrivialSecret || (fieldKind != FieldKind.SELECTOR && hasEncodingBoundaries(text, matchStart, matchEnd))))
                    {
                        if (fieldKind == FieldKind.SELECTOR)
                        {
                            final RegionKind regionKind = SelectorSyntaxHelper.classifySpan(text, matchStart, matchEnd);
                            if (regionKind == RegionKind.BARE_STRUCTURAL || regionKind == RegionKind.ENUM_ATTR_VALUE)
                            {
                                result.append(text.charAt(i));
                                i++;
                                continue;
                            }
                        }
                        result.append(REDACTED_TOKEN);
                        modified = true;
                        i = matchEnd;
                        continue;
                    }
                }
            }

            result.append(text.charAt(i));
            i++;
        }

        return modified ? result.toString() : text;
    }

    private static boolean isMatchPermitted(
            final String text,
            final int matchStart,
            final int matchEnd,
            final SanitizationCandidate candidate,
            final FieldKind fieldKind,
            final SanitizationContext context)
    {
        // 1. Alphanumeric edge boundary check (unless step template itself placed ${var} mid-word)
        if (!candidate.allowMidWord() && !SanitizationContext.hasAlphanumericEdgeBoundaries(text, matchStart, matchEnd))
        {
            return false;
        }

        // 2. Step-scoped verbatim quoted-literal guard
        if (context.isStepScoped() && !context.getVerbatimQuotedLiterals().isEmpty())
        {
            final String rawVal = candidate.rawValue();
            for (final String literal : context.getVerbatimQuotedLiterals())
            {
                if (candidate.tier() > SanitizationContext.TIER_EXPLICIT_TEMPLATE && text.equals(literal))
                {
                    return false;
                }
                if (rawVal.length() < literal.length() && isSpanInsideLiteralOccurrence(text, matchStart, matchEnd, literal))
                {
                    return false;
                }
            }
        }

        // 3. Conservative selector syntax check (only text matchers & iframe[name=...], unless in hint)
        if (fieldKind == FieldKind.SELECTOR && !candidate.inHint())
        {
            if (!SelectorSyntaxHelper.isAutoParameterizableRegion(text, matchStart, matchEnd))
            {
                return false;
            }
            if (isShortNonSensitiveTier1(candidate))
            {
                final Region region = SelectorSyntaxHelper.findInnermostRegion(text, matchStart, matchEnd);
                if (region == null)
                {
                    return false;
                }
                final String unquoted = stripOuterMatchingQuotes(text.substring(region.start(), region.end()).trim());
                return unquoted.equals(candidate.rawValue());
            }
        }

        return true;
    }

    private static String stripOuterMatchingQuotes(final String text)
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

    private static boolean isSpanInsideLiteralOccurrence(
            final String text,
            final int matchStart,
            final int matchEnd,
            final String literal)
    {
        if (text.equals(literal))
        {
            return true;
        }
        int searchFrom = 0;
        while (searchFrom <= text.length() - literal.length())
        {
            final int idx = text.indexOf(literal, searchFrom);
            if (idx < 0)
            {
                break;
            }
            if (matchStart >= idx && matchEnd <= idx + literal.length())
            {
                return true;
            }
            searchFrom = idx + 1;
        }
        return false;
    }

    private static List<Map.Entry<String, String>> sortEntriesDescending(final Map<String, String> varMap)
    {
        final List<Map.Entry<String, String>> sortedEntries = new ArrayList<>();
        for (final Map.Entry<String, String> entry : varMap.entrySet())
        {
            if (entry.getValue() != null && !entry.getValue().isEmpty())
            {
                sortedEntries.add(entry);
            }
        }
        sortedEntries.sort(
            Comparator.<Map.Entry<String, String>>comparingInt(e -> -e.getValue().length())
                .thenComparing(Map.Entry::getKey)
        );
        return sortedEntries;
    }

    private static String replaceSensitiveWithBoundaries(
            final String input,
            final List<Map.Entry<String, String>> sortedSensitive,
            final Set<String> knownPlaceholderKeys,
            final boolean isSelector)
    {
        if (input == null || input.isEmpty() || sortedSensitive.isEmpty())
        {
            return input;
        }
        String clean = input;
        // Pass 1: Boundary-delimited reversible ${key} parameterization
        for (final Map.Entry<String, String> entry : sortedSensitive)
        {
            final String target = entry.getValue();
            if (target == null || target.isEmpty() || !clean.contains(target))
            {
                continue;
            }
            clean = replaceSensitiveOccurrences(clean, target, "${" + entry.getKey() + "}", true, false, knownPlaceholderKeys, isSelector);
        }
        // Pass 2: One-way [REDACTED] fallback for non-trivial or encoding-delimited secrets touching alphanumerics
        for (final Map.Entry<String, String> entry : sortedSensitive)
        {
            final String target = entry.getValue();
            if (target == null || target.isEmpty() || !clean.contains(target))
            {
                continue;
            }
            final boolean nonTrivial = LlmSanitizerHelper.isNonTrivialSecret(target);
            clean = replaceSensitiveOccurrences(clean, target, REDACTED_TOKEN, false, nonTrivial, knownPlaceholderKeys, isSelector);
        }
        return clean;
    }

    private static String replaceSensitiveOccurrences(
            final String clean,
            final String target,
            final String replacement,
            final boolean requireStrictAlnumBoundary,
            final boolean allowUnconditionalNonTrivial,
            final Set<String> knownPlaceholderKeys,
            final boolean isSelector)
    {
        final StringBuilder result = new StringBuilder(clean.length());
        int i = 0;
        final int len = clean.length();
        final int targetLen = target.length();
        boolean modified = false;

        while (i < len)
        {
            if (clean.startsWith("${", i))
            {
                final int closeIdx = findSimplePlaceholderEnd(clean, i);
                if (closeIdx != -1)
                {
                    final String innerKey = clean.substring(i + 2, closeIdx);
                    if (knownPlaceholderKeys != null && knownPlaceholderKeys.contains(innerKey))
                    {
                        result.append(clean, i, closeIdx + 1);
                        i = closeIdx + 1;
                        continue;
                    }
                    if (innerKey.contains(target))
                    {
                        final String scrubbedInner = replaceSensitiveOccurrences(
                            innerKey, target, REDACTED_TOKEN, requireStrictAlnumBoundary, allowUnconditionalNonTrivial, knownPlaceholderKeys, false);
                        if (!scrubbedInner.equals(innerKey))
                        {
                            result.append("${").append(scrubbedInner).append('}');
                            modified = true;
                            i = closeIdx + 1;
                            continue;
                        }
                    }
                    result.append(clean, i, closeIdx + 1);
                    i = closeIdx + 1;
                    continue;
                }
            }
            if (clean.startsWith(REDACTED_TOKEN, i))
            {
                result.append(REDACTED_TOKEN);
                i += REDACTED_TOKEN.length();
                continue;
            }
            if (clean.startsWith("[MASKED_", i))
            {
                final int closeBracket = clean.indexOf(']', i);
                if (closeBracket != -1)
                {
                    result.append(clean, i, closeBracket + 1);
                    i = closeBracket + 1;
                    continue;
                }
            }
            if (clean.startsWith(target, i))
            {
                final int matchEnd = i + targetLen;
                final boolean matches = requireStrictAlnumBoundary
                    ? SanitizationContext.hasAlphanumericEdgeBoundaries(clean, i, matchEnd)
                    : (allowUnconditionalNonTrivial || hasEncodingBoundaries(clean, i, matchEnd));
                if (matches)
                {
                    if (isSelector)
                    {
                        final RegionKind regionKind = SelectorSyntaxHelper.classifySpan(clean, i, matchEnd);
                        if (regionKind == RegionKind.BARE_STRUCTURAL || regionKind == RegionKind.ENUM_ATTR_VALUE)
                        {
                            result.append(clean.charAt(i));
                            i++;
                            continue;
                        }
                    }
                    result.append(replacement);
                    modified = true;
                    i = matchEnd;
                    continue;
                }
            }
            result.append(clean.charAt(i));
            i++;
        }
        return modified ? result.toString() : clean;
    }

    private static int findSimplePlaceholderEnd(final String text, final int start)
    {
        final int len = text.length();
        for (int j = start + 2; j < len; j++)
        {
            final char c = text.charAt(j);
            if (c == '}')
            {
                return j > start + 2 ? j : -1;
            }
            if (c == '{' || Character.isWhitespace(c))
            {
                return -1;
            }
        }
        return -1;
    }

    private static boolean isKnownPlaceholderKey(final String key, final SanitizationContext context)
    {
        if (key == null || key.isEmpty())
        {
            return false;
        }
        if (context == null)
        {
            return true;
        }
        if (context.getAllowlistedVariables().contains(key))
        {
            return true;
        }
        final SessionData data = context.getSessionData();
        if (data != null)
        {
            if (data.getStaticEntries().containsKey(key)
                    || data.getDynamicEntries().containsKey(key)
                    || data.getRawSensitiveData().containsKey(key)
                    || data.getEntry(key) != null)
            {
                return true;
            }
        }
        return false;
    }

    private static boolean hasAlphanumericOrEncodingBoundaries(final String text, final int start, final int end)
    {
        return SanitizationContext.hasAlphanumericEdgeBoundaries(text, start, end)
            || hasEncodingBoundaries(text, start, end);
    }

    private static boolean hasEncodingBoundaries(final String text, final int start, final int end)
    {
        if (start >= text.length() || end > text.length() || start >= end)
        {
            return false;
        }
        final int lastCp = text.codePointBefore(end);
        final boolean rightOk = !Character.isLetterOrDigit(lastCp)
            || end >= text.length()
            || !Character.isLetterOrDigit(text.codePointAt(end));
        return hasEncodingLeftDelimiter(text, start) && rightOk;
    }

    private static boolean hasEncodingLeftDelimiter(final String text, final int start)
    {
        if (start >= 3 && text.charAt(start - 3) == '%'
                && isHexDigit(text.charAt(start - 2)) && isHexDigit(text.charAt(start - 1)))
        {
            return true;
        }
        if (start >= 2 && text.charAt(start - 2) == '\\'
                && "nrtbf\"'\\".indexOf(text.charAt(start - 1)) >= 0)
        {
            return true;
        }
        return start >= 6 && text.charAt(start - 6) == '\\' && text.charAt(start - 5) == 'u'
            && isHexDigit(text.charAt(start - 4)) && isHexDigit(text.charAt(start - 3))
            && isHexDigit(text.charAt(start - 2)) && isHexDigit(text.charAt(start - 1));
    }

    private static boolean isHexDigit(final char c)
    {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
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

    private static boolean isSkippedToolField(
            final String fieldName,
            final String storeKeyField,
            final boolean isAssertCount,
            final boolean isAssertAttribute,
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
        if (isAssertAttribute && ("attribute".equals(fieldName) || "name".equals(fieldName)))
        {
            return true;
        }
        if (isScriptTool && "script".equals(fieldName))
        {
            return true;
        }
        return TOOL_SKIP_FIELDS.contains(fieldName);
    }

    private static FieldKind classifyToolFieldPass1(final String fieldName, final boolean isUrlTool)
    {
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

    private static boolean isSelectorToolField(final String fieldName, final boolean isUrlTool)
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
