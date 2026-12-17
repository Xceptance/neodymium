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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.action.LocatorCandidate;
import org.neodymium.ai.model.DomFeatureVector;

/**
 * Canonical recursive walker for {@link ToolCall} arguments and {@link Action} structures.
 * Shared across {@code DefaultActionSanitizer}, {@code ToolCallPlaceholderGuard}, and {@link ToolCallVariableResolver}
 * so field-role classification and nested payload traversal remain uniform.
 *
 * @author AI-generated: GPT-5.4
 * @author Xceptance GmbH 2026
 */
public final class ToolCallFieldWalker
{
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String BROWSER_PREFIX = "browser_";

    private static final Set<String> URL_TOOLS = Set.of(
        "navigate", "open", "goto", "assert_url", "get", "post", "put", "delete");

    private static final Set<String> UI_ACTION_TOOLS = Set.of(
        "click", "double_click", "right_click", "hover", "fill", "type", "clear",
        "press", "press_key", "key_press", "select", "select_option", "check", "uncheck",
        "focus", "blur", "drag", "drag_to", "drag_and_drop", "scroll", "wait",
        "navigate", "open", "goto", "back", "forward", "refresh", "clear_cookies",
        "switch_tab", "switch_window", "close_tab", "new_tab", "handle_alert", "alert",
        "upload", "upload_file", "submit", "store", "fill_form", "branch", "include",
        "execute_script", "script",
        "assert", "verify", "assert_text", "assert_value",
        "assert_visible", "assert_not_visible", "assert_hidden",
        "assert_present", "assert_not_present", "assert_exists", "assert_absent",
        "assert_element_state", "assert_state", "assert_attribute", "assert_attr",
        "assert_has_attribute", "assert_count", "assert_url", "assert_title",
        "assert_checked", "assert_unchecked", "assert_selected", "assert_unselected",
        "assert_enabled", "assert_disabled", "assert_editable", "assert_not_editable",
        "assert_readonly", "assert_focused", "assert_unfocused",
        "mark_elements", "get_dom", "inspect", "inspect_element", "inspect_visual",
        "find_elements", "query_dom");

    private static final Set<String> SELECTOR_FIELD_NAMES = Set.of(
        "selector", "locator", "frameselector", "frame", "frameid", "sourceselector",
        "targetselector", "anchorselector", "scopeselector", "parentselector",
        "bestcandidatelocator", "allcandidatelocators", "expectedtarget", "originaltarget", "healedfrom");

    private static final Set<String> UI_TOOL_SELECTOR_ALIASES = Set.of(
        "source", "from", "to", "destination", "container", "scope");

    private static final Set<String> URL_FIELD_NAMES = Set.of(
        "url", "expectedurl", "targeturl", "baseurl", "href");

    private static final Set<String> ALWAYS_PROSE_FIELDS = Set.of(
        "reasoning", "stepinstruction", "substepinstruction", "thought", "selfcritique");

    private static final Set<String> UI_PROSE_FIELDS = Set.of(
        "description", "summary", "message", "reason", "note");

    private static final Set<String> ALWAYS_SKIP_META_FIELDS = Set.of(
        "callid", "toolname", "tool", "comparetovariable", "clearfirst", "matchmode",
        "strategy", "regex", "isregex", "negated", "not", "inverted", "adjust",
        "haselse", "healed", "substepindex", "stepline", "stepfile", "stepscreenshothash");

    private static final Set<String> UI_ENUM_SKIP_FIELDS = Set.of(
        "attribute", "attributename", "state", "states", "expectedstate",
        "operator", "direction", "mode", "type", "action", "role", "id", "checked");

    private static final Set<String> STATE_ACTION_TYPES = Set.of(
        "assert_element_state", "assert_state",
        "assert_visible", "assert_not_visible", "assert_hidden",
        "assert_present", "assert_not_present", "assert_exists", "assert_absent",
        "assert_enabled", "assert_disabled", "assert_editable", "assert_not_editable",
        "assert_readonly", "assert_checked", "assert_unchecked",
        "assert_selected", "assert_unselected", "assert_focused", "assert_unfocused",
        "check", "uncheck", "wait", "scroll");

    private static final List<String> STORE_VAR_FIELDS = List.of(
        "variableName", "variable", "name", "key");

    private static final Map<String, Set<String>> BARE_SENSITIVE_FIELDS = Map.of(
        "navigate", Set.of("username", "password"),
        "open", Set.of("username", "password"),
        "goto", Set.of("username", "password"),
        "fill", Set.of("text", "value"),
        "type", Set.of("text", "value"));

    /**
     * Semantic role of a string leaf within a tool call or action payload.
     */
    public enum FieldRole
    {
        DATA,
        URL,
        SELECTOR,
        SKIP,
        PROSE
    }

    /**
     * Contextual metadata supplied to a {@link FieldVisitor} for each visited string leaf.
     *
     * @param toolOrActionName     normalized lowercase tool/action name without {@code browser_} prefix
     * @param fieldName            JSON property or logical field name
     * @param isScriptCode         true when visiting executable script code (e.g. {@code execute_script.script})
     * @param isStoreValueField    true when visiting the literal value input of a {@code store} action/tool
     * @param storeTargetVar       target variable name being defined by a {@code store} call/action, or {@code null}
     * @param isVariableNameField  true when the field holds a variable name identifier itself ({@code store} target key or {@code compareToVariable})
     * @param isBareSensitiveField true when bare sensitive key recovery (e.g. {@code secret.key}) is permitted
     * @param isDomMetadata        true when visiting DOM snapshot text/attributes inside {@code domFeatureVector}
     * @param storeLiteralValue    literal value being stored when visiting sibling fields of a {@code store} call/action, or {@code null}
     */
    public record FieldMeta(
        String toolOrActionName,
        String fieldName,
        boolean isScriptCode,
        boolean isStoreValueField,
        String storeTargetVar,
        boolean isVariableNameField,
        boolean isBareSensitiveField,
        boolean isDomMetadata,
        String storeLiteralValue)
    {
        /**
         * Compatibility 7-argument constructor defaulting {@code isDomMetadata} to {@code false} and {@code storeLiteralValue} to {@code null}.
         */
        public FieldMeta(
                final String toolOrActionName,
                final String fieldName,
                final boolean isScriptCode,
                final boolean isStoreValueField,
                final String storeTargetVar,
                final boolean isVariableNameField,
                final boolean isBareSensitiveField)
        {
            this(toolOrActionName, fieldName, isScriptCode, isStoreValueField,
                storeTargetVar, isVariableNameField, isBareSensitiveField, false, null);
        }

        /**
         * Compatibility 8-argument constructor defaulting {@code storeLiteralValue} to {@code null}.
         */
        public FieldMeta(
                final String toolOrActionName,
                final String fieldName,
                final boolean isScriptCode,
                final boolean isStoreValueField,
                final String storeTargetVar,
                final boolean isVariableNameField,
                final boolean isBareSensitiveField,
                final boolean isDomMetadata)
        {
            this(toolOrActionName, fieldName, isScriptCode, isStoreValueField,
                storeTargetVar, isVariableNameField, isBareSensitiveField, isDomMetadata, null);
        }
    }

    /**
     * Visitor invoked on every string field encountered during traversal.
     */
    @FunctionalInterface
    public interface FieldVisitor
    {
        /**
         * Inspects or transforms a string field value.
         *
         * @param value the current field string
         * @param role  the semantic {@link FieldRole}
         * @param meta  supplemental metadata for specialized field rules
         * @return the updated value, or {@code value} if unchanged
         */
        String visit(final String value, final FieldRole role, final FieldMeta meta);
    }

    private ToolCallFieldWalker()
    {
    }

    /**
     * Normalizes a raw tool or action name by trimming, lowercasing in {@link Locale#ROOT},
     * and stripping any leading {@code browser_} prefix.
     *
     * @param rawName raw tool or action name
     * @return normalized lowercase name (empty string if null/blank)
     */
    public static String normalizeToolName(final String rawName)
    {
        if (rawName == null)
        {
            return "";
        }
        final String lower = rawName.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith(BROWSER_PREFIX) ? lower.substring(BROWSER_PREFIX.length()) : lower;
    }

    /**
     * Recursively walks and optionally transforms all string leaves in a {@link ToolCall}.
     *
     * @param call    the input tool call
     * @param visitor visitor applied to every leaf string
     * @return the original {@code call} if nothing changed, or a new {@link ToolCall} with rewritten arguments
     */
    public static ToolCall walkToolCall(final ToolCall call, final FieldVisitor visitor)
    {
        if (call == null || visitor == null || call.arguments() == null || !call.arguments().isObject())
        {
            return call;
        }
        final ObjectNode copy = call.arguments().deepCopy();
        final String cleanTool = normalizeToolName(call.toolName());
        final boolean changed = walkToolObject(copy, cleanTool, visitor);
        return changed ? new ToolCall(call.callId(), call.toolName(), copy) : call;
    }

    /**
     * Recursively walks and optionally transforms an {@link Action} and all nested fields, parameters,
     * branch sub-actions, and embedded {@link ToolCall}.
     *
     * @param action  the input action
     * @param visitor visitor applied to every leaf string
     * @return a rewritten {@link Action} (or the original instance if null or unchanged)
     */
    public static Action walkAction(final Action action, final FieldVisitor visitor)
    {
        if (action == null || visitor == null)
        {
            return action;
        }

        final String cleanAction = normalizeToolName(action.getType());
        final boolean isStore = "store".equals(cleanAction);
        final boolean isFillForm = "fill_form".equals(cleanAction);
        final boolean isScript = "execute_script".equals(cleanAction) || "script".equals(cleanAction);
        final boolean isAssertAttr = isAssertAttributeTool(cleanAction);
        final String storeTargetVar = isStore && action.getValue() != null && !action.getValue().isBlank()
            ? action.getValue().trim()
            : null;
        final String storeLiteralValue = isStore && action.getValues().size() >= 2 && action.getValues().get(1) != null
            && !action.getValues().get(1).isEmpty()
            ? action.getValues().get(1)
            : null;

        boolean changed = false;

        final String oldTarget = action.getTarget();
        final FieldRole targetRole = resolveActionTargetRole(cleanAction);
        final FieldMeta targetMeta = new FieldMeta(cleanAction, "target", isScript, false, storeTargetVar, false, false, false, storeLiteralValue);
        final String newTarget = applyVisitor(oldTarget, targetRole, targetMeta, visitor);
        changed |= !Objects.equals(oldTarget, newTarget);

        final List<String> oldValues = action.getValues();
        final List<String> newValues = new ArrayList<>(oldValues.size());
        for (int i = 0; i < oldValues.size(); i++)
        {
            final String val = oldValues.get(i);
            final String updatedVal;
            if (isStore && i == 0)
            {
                updatedVal = applyVisitor(val, FieldRole.SKIP,
                    new FieldMeta(cleanAction, "variableName", false, false, storeTargetVar, true, false, false, storeLiteralValue), visitor);
            }
            else if (isStore && i >= 1)
            {
                updatedVal = applyVisitor(val, FieldRole.DATA,
                    new FieldMeta(cleanAction, "value", false, true, storeTargetVar, false, false, false, storeLiteralValue), visitor);
            }
            else if (isFillForm && looksLikeFillFormJson(val))
            {
                updatedVal = walkFillFormJsonString(val, visitor);
            }
            else if (isAssertAttr && val != null)
            {
                if (hasSeparateToolCallAttrValue(action, val))
                {
                    updatedVal = applyVisitor(val, FieldRole.DATA,
                        new FieldMeta(cleanAction, "value", false, false, storeTargetVar, false, false), visitor);
                }
                else if (val.contains("="))
                {
                    updatedVal = walkAssertAttrValue(val, cleanAction, visitor);
                }
                else
                {
                    updatedVal = applyVisitor(val, FieldRole.SKIP,
                        new FieldMeta(cleanAction, "attribute", false, false, storeTargetVar, false, false), visitor);
                }
            }
            else
            {
                final FieldRole valRole = resolveActionValueRole(cleanAction);
                final boolean bareSensitive = BARE_SENSITIVE_FIELDS.getOrDefault(cleanAction, Collections.emptySet()).contains("value");
                updatedVal = applyVisitor(val, valRole,
                    new FieldMeta(cleanAction, "value", false, false, storeTargetVar, false, bareSensitive), visitor);
            }
            changed |= !Objects.equals(val, updatedVal);
            newValues.add(updatedVal);
        }

        final String oldDesc = action.getDescription();
        final String newDesc = applyVisitor(oldDesc, FieldRole.PROSE,
            new FieldMeta(cleanAction, "description", false, false, storeTargetVar, false, false, false, storeLiteralValue), visitor);
        changed |= !Objects.equals(oldDesc, newDesc);

        final String oldReasoning = action.getReasoning();
        final String newReasoning = applyVisitor(oldReasoning, FieldRole.PROSE,
            new FieldMeta(cleanAction, "reasoning", false, false, storeTargetVar, false, false, false, storeLiteralValue), visitor);
        changed |= !Objects.equals(oldReasoning, newReasoning);

        final String oldStepInstr = action.getStepInstruction();
        final String newStepInstr = applyVisitor(oldStepInstr, FieldRole.PROSE,
            new FieldMeta(cleanAction, "stepInstruction", false, false, storeTargetVar, false, false, false, storeLiteralValue), visitor);
        changed |= !Objects.equals(oldStepInstr, newStepInstr);

        final String oldSubInstr = action.getSubStepInstruction();
        final String newSubInstr = applyVisitor(oldSubInstr, FieldRole.PROSE,
            new FieldMeta(cleanAction, "subStepInstruction", false, false, storeTargetVar, false, false, false, storeLiteralValue), visitor);
        changed |= !Objects.equals(oldSubInstr, newSubInstr);

        final String oldFrame = action.getFrame();
        final String newFrame = applyVisitor(oldFrame, FieldRole.SELECTOR,
            new FieldMeta(cleanAction, "frame", false, false, storeTargetVar, false, false, false, storeLiteralValue), visitor);
        changed |= !Objects.equals(oldFrame, newFrame);

        final String oldExpectedTarget = action.getExpectedTarget();
        final String newExpectedTarget = applyVisitor(oldExpectedTarget, resolveActionTargetRole(cleanAction),
            new FieldMeta(cleanAction, "expectedTarget", false, false, storeTargetVar, false, false, false, storeLiteralValue), visitor);
        changed |= !Objects.equals(oldExpectedTarget, newExpectedTarget);

        final String oldCritique = action.getSelfCritique();
        final String newCritique = applyVisitor(oldCritique, FieldRole.PROSE,
            new FieldMeta(cleanAction, "selfCritique", false, false, storeTargetVar, false, false, false, storeLiteralValue), visitor);
        changed |= !Objects.equals(oldCritique, newCritique);

        final List<LocatorCandidate> newCandidates = new ArrayList<>();
        if (action.getCandidateLocators() != null)
        {
            for (final LocatorCandidate candidate : action.getCandidateLocators())
            {
                if (candidate == null)
                {
                    continue;
                }
                final String oldLoc = candidate.getLocator();
                final String newLoc = applyVisitor(oldLoc, FieldRole.SELECTOR,
                    new FieldMeta(cleanAction, "candidateLocator", false, false, storeTargetVar, false, false, false, storeLiteralValue), visitor);
                final String oldCandReason = candidate.getReasoning();
                final String newCandReason = applyVisitor(oldCandReason, FieldRole.PROSE,
                    new FieldMeta(cleanAction, "candidateReasoning", false, false, storeTargetVar, false, false, false, storeLiteralValue), visitor);
                changed |= !Objects.equals(oldLoc, newLoc) || !Objects.equals(oldCandReason, newCandReason);
                newCandidates.add(new LocatorCandidate(newLoc, candidate.getStrategy(), candidate.getScore(), newCandReason));
            }
        }

        final Map<String, Object> newParams = new LinkedHashMap<>();
        for (final Map.Entry<String, Object> entry : action.getParameters().entrySet())
        {
            final Object updatedParam = walkParameterValue(
                cleanAction, entry.getKey(), entry.getValue(), storeTargetVar, storeLiteralValue, visitor);
            changed |= !Objects.equals(entry.getValue(), updatedParam);
            newParams.put(entry.getKey(), updatedParam);
        }

        final ToolCall oldToolCall = action.getToolCall();
        final ToolCall newToolCall = oldToolCall != null ? walkToolCall(oldToolCall, visitor) : null;
        changed |= oldToolCall != newToolCall;

        final DomFeatureVector oldDomVector = action.getDomFeatureVector();
        final DomFeatureVector newDomVector = walkDomFeatureVector(oldDomVector, storeTargetVar, storeLiteralValue, visitor);
        changed |= oldDomVector != newDomVector;

        final WalkedActionList condWalked = walkActionList(action.getCondition(), visitor);
        final WalkedActionList thenWalked = walkActionList(action.getThen(), visitor);
        final WalkedActionList elseWalked = walkActionList(action.getElseActions(), visitor);
        changed |= condWalked.changed() || thenWalked.changed() || elseWalked.changed();

        if (!changed)
        {
            return action;
        }

        final Action copy = new Action(action.getType(), newTarget, newValues, newDesc, newReasoning, action.isRegex(), action.isNegated());
        copy.setStepInstruction(newStepInstr);
        copy.setStepLine(action.getStepLine());
        copy.setStepFile(action.getStepFile());
        copy.setStepScreenshotHash(action.getStepScreenshotHash());
        copy.setAdjust(action.getAdjust());
        copy.setSelfCritique(newCritique);
        copy.setCandidateLocators(newCandidates);
        copy.setDomFeatureVector(newDomVector);
        copy.setDurationMs(action.getDurationMs());
        copy.setDelayMs(action.getDelayMs());
        copy.setHasElse(action.getHasElse());
        copy.setFrame(newFrame);
        copy.setSubStepIndex(action.getSubStepIndex());
        copy.setSubStepInstruction(newSubInstr);
        copy.setHealed(action.isHealed());
        if (newExpectedTarget != null)
        {
            copy.setExpectedTarget(newExpectedTarget);
        }
        copy.getParameters().putAll(newParams);
        copy.setToolCall(newToolCall);
        copy.setCondition(condWalked.actions());
        copy.setThen(thenWalked.actions());
        copy.setElseActions(elseWalked.actions());
        return copy;
    }

    private record WalkedActionList(List<Action> actions, boolean changed)
    {
    }

    private static WalkedActionList walkActionList(final List<Action> list, final FieldVisitor visitor)
    {
        if (list == null)
        {
            return new WalkedActionList(null, false);
        }
        final List<Action> updated = new ArrayList<>(list.size());
        boolean changed = false;
        for (final Action item : list)
        {
            final Action walked = walkAction(item, visitor);
            changed |= walked != item;
            updated.add(walked);
        }
        return new WalkedActionList(updated, changed);
    }

    private static boolean walkToolObject(final ObjectNode objectNode, final String cleanTool, final FieldVisitor visitor)
    {
        return walkToolObject(objectNode, cleanTool, visitor, null, null, null, null);
    }

    private static boolean walkToolObject(
            final ObjectNode objectNode,
            final String cleanTool,
            final FieldVisitor visitor,
            final String skipFieldKey,
            final String wrapperNameField,
            final String overrideStoreTargetVar,
            final String overrideStoreLiteralValue)
    {
        final boolean isStoreTool = "store".equals(cleanTool);
        final boolean isScriptTool = "execute_script".equals(cleanTool) || "script".equals(cleanTool);
        final boolean isAssertAttr = isAssertAttributeTool(cleanTool);
        final boolean isFillForm = "fill_form".equals(cleanTool);

        final String storeVarField = isStoreTool
            ? detectStoreVarField(objectNode, wrapperNameField)
            : null;
        final String storeTargetVar = overrideStoreTargetVar != null
            ? overrideStoreTargetVar
            : resolveStoreTargetVar(isStoreTool, storeVarField, objectNode);
        final String storeLiteralValue = overrideStoreLiteralValue != null
            ? overrideStoreLiteralValue
            : resolveStoreLiteralValue(isStoreTool, storeVarField, objectNode);

        boolean changed = false;
        final List<String> fieldNames = new ArrayList<>();
        final Iterator<String> it = objectNode.fieldNames();
        while (it.hasNext())
        {
            fieldNames.add(it.next());
        }

        final boolean hasSeparateAttrField = isAssertAttr
            && (hasNonBlankText(objectNode, "attribute") || hasNonBlankText(objectNode, "attr")
                || hasNonBlankText(objectNode, "name") || hasNonBlankText(objectNode, "attributeName"));

        for (final String fieldName : fieldNames)
        {
            if (skipFieldKey != null && skipFieldKey.equals(fieldName))
            {
                continue;
            }
            final JsonNode child = objectNode.get(fieldName);
            if (child == null || child.isNull())
            {
                continue;
            }

            if (isFillForm && "fields".equals(fieldName))
            {
                if (walkFillFormFieldsNode(objectNode, fieldName, child, visitor))
                {
                    changed = true;
                }
                continue;
            }

            if ("toolCall".equals(fieldName) || "tool_call".equals(fieldName))
            {
                if (child.isObject() && walkWrappedToolNode((ObjectNode) child, cleanTool, visitor))
                {
                    changed = true;
                }
                continue;
            }

            if ("branch".equals(cleanTool) && ("condition".equals(fieldName) || "then".equals(fieldName)
                || "else".equals(fieldName) || "elseActions".equals(fieldName)))
            {
                if (walkBranchContainerNode(child, visitor))
                {
                    changed = true;
                }
                continue;
            }

            if ("domFeatureVector".equals(fieldName) && child.isObject())
            {
                if (walkDomFeatureVectorObject((ObjectNode) child, storeTargetVar, storeLiteralValue, visitor))
                {
                    changed = true;
                }
                continue;
            }

            if ("candidateLocators".equals(fieldName) && child.isArray())
            {
                if (walkCandidateLocatorsArray((ArrayNode) child, cleanTool, storeTargetVar, storeLiteralValue, visitor))
                {
                    changed = true;
                }
                continue;
            }

            if (child.isTextual())
            {
                final String original = child.asText();
                if (isFillForm && "value".equals(fieldName) && looksLikeFillFormJson(original))
                {
                    final String updatedJson = walkFillFormJsonString(original, visitor);
                    if (!Objects.equals(original, updatedJson))
                    {
                        objectNode.put(fieldName, updatedJson);
                        changed = true;
                    }
                    continue;
                }

                final boolean isWrapperNameField = wrapperNameField != null && wrapperNameField.equals(fieldName);
                final FieldRole role = isWrapperNameField
                    ? FieldRole.SKIP
                    : resolveJsonFieldRole(cleanTool, fieldName, isStoreTool, storeVarField);
                final boolean isScriptCode = isScriptTool && ("script".equalsIgnoreCase(fieldName) || "target".equalsIgnoreCase(fieldName));
                final boolean isStoreVal = isStoreTool && "value".equals(fieldName) && !"value".equals(storeVarField);
                final boolean isVarNameField = !isWrapperNameField
                    && isVariableNameField(cleanTool, fieldName, isStoreTool, storeVarField);
                final boolean bareSensitive = BARE_SENSITIVE_FIELDS.getOrDefault(cleanTool, Collections.emptySet()).contains(fieldName);

                final String updated;
                if (isAssertAttr && "value".equals(fieldName) && !hasSeparateAttrField)
                {
                    updated = original.contains("=")
                        ? walkAssertAttrValue(original, cleanTool, visitor)
                        : applyVisitor(original, FieldRole.SKIP,
                            new FieldMeta(cleanTool, "attribute", false, false, storeTargetVar, false, false), visitor);
                }
                else
                {
                    final FieldMeta meta = new FieldMeta(
                        cleanTool, fieldName, isScriptCode, isStoreVal, storeTargetVar,
                        isVarNameField, bareSensitive, false, storeLiteralValue);
                    updated = applyVisitor(original, role, meta, visitor);
                }
                if (!Objects.equals(original, updated))
                {
                    objectNode.put(fieldName, updated);
                    changed = true;
                }
            }
            else if (child.isObject())
            {
                final boolean inheritTool = "parameters".equals(fieldName)
                    || "arguments".equals(fieldName)
                    || (!isScriptTool && "args".equals(fieldName));
                final String nestedTool = inheritTool ? cleanTool : "";
                if (walkToolObject((ObjectNode) child, nestedTool, visitor, null, null, storeTargetVar, storeLiteralValue))
                {
                    changed = true;
                }
            }
            else if (child.isArray())
            {
                if (walkGenericArray((ArrayNode) child, cleanTool, fieldName, storeTargetVar, storeLiteralValue, hasSeparateAttrField, visitor))
                {
                    changed = true;
                }
            }
        }
        return changed;
    }

    private static String resolveStoreTargetVar(final boolean isStoreTool, final String storeVarField, final ObjectNode objectNode)
    {
        if (!isStoreTool)
        {
            return null;
        }
        if (storeVarField != null)
        {
            final String text = objectNode.path(storeVarField).asText().trim();
            return text.isBlank() ? null : text;
        }
        if (objectNode.has("values") && objectNode.get("values").isArray() && !objectNode.get("values").isEmpty())
        {
            final String first = objectNode.get("values").get(0).asText().trim();
            return first.isBlank() ? null : first;
        }
        return null;
    }

    private static String resolveStoreLiteralValue(final boolean isStoreTool, final String storeVarField, final ObjectNode objectNode)
    {
        if (!isStoreTool)
        {
            return null;
        }
        if (objectNode.hasNonNull("value") && !"value".equals(storeVarField))
        {
            final String valText = objectNode.path("value").asText();
            return valText.isEmpty() ? null : valText;
        }
        if (objectNode.has("values") && objectNode.get("values").isArray() && objectNode.get("values").size() >= 2)
        {
            final String second = objectNode.get("values").get(1).asText();
            return second.isEmpty() ? null : second;
        }
        return null;
    }

    private static boolean walkBranchContainerNode(final JsonNode node, final FieldVisitor visitor)
    {
        if (node.isArray())
        {
            boolean changed = false;
            final ArrayNode arr = (ArrayNode) node;
            for (int i = 0; i < arr.size(); i++)
            {
                final JsonNode item = arr.get(i);
                if (item != null && item.isObject())
                {
                    changed |= walkNestedActionOrToolNode((ObjectNode) item, visitor);
                }
            }
            return changed;
        }
        if (node.isObject())
        {
            return walkNestedActionOrToolNode((ObjectNode) node, visitor);
        }
        return false;
    }

    private static boolean walkNestedActionOrToolNode(final ObjectNode node, final FieldVisitor visitor)
    {
        // Check explicit tool identifiers ("toolName"/"tool") ahead of "type"/"action" so
        // store/alert payloads carrying metadata fields like "type":"literal" or "action":"accept" are not misclassified.
        if (hasNonBlankText(node, "toolName") || hasNonBlankText(node, "tool"))
        {
            if (hasWrappedArgsObject(node))
            {
                return walkWrappedToolNode(node, "", visitor);
            }
            final String nameField = hasNonBlankText(node, "toolName") ? "toolName" : "tool";
            return walkToolObject(node, normalizeToolName(node.path(nameField).asText()), visitor, null, nameField, null, null);
        }

        // Serialized Action objects carry "type"/"action" and payload fields alongside embedded "toolCall".
        if (hasNonBlankText(node, "type") || hasNonBlankText(node, "action"))
        {
            final String actionName = normalizeToolName(hasNonBlankText(node, "type")
                ? node.path("type").asText()
                : node.path("action").asText());
            return walkToolObject(node, actionName, visitor);
        }

        if (hasNonBlankText(node, "name"))
        {
            if (hasWrappedArgsObject(node))
            {
                return walkWrappedToolNode(node, "", visitor);
            }
            return walkToolObject(node, normalizeToolName(node.path("name").asText()), visitor, null, "name", null, null);
        }

        // Single-key shorthand format inside branch, e.g. { "click": { "selector": "#btn" } }
        if (node.size() == 1)
        {
            final String singleKey = node.fieldNames().next();
            final JsonNode child = node.get(singleKey);
            if (child != null && child.isObject())
            {
                if ("toolCall".equals(singleKey) || "tool_call".equals(singleKey))
                {
                    return walkWrappedToolNode((ObjectNode) child, "", visitor);
                }
                return walkToolObject((ObjectNode) child, normalizeToolName(singleKey), visitor);
            }
        }
        return walkToolObject(node, "", visitor);
    }

    private static boolean hasWrappedArgsObject(final ObjectNode node)
    {
        return (node.has("arguments") && node.get("arguments").isObject())
            || (node.has("parameters") && node.get("parameters").isObject())
            || (node.has("args") && node.get("args").isObject());
    }

    private static boolean walkWrappedToolNode(
            final ObjectNode wrapper,
            final String fallbackToolName,
            final FieldVisitor visitor)
    {
        final String nameField = hasNonBlankText(wrapper, "toolName") ? "toolName"
            : (hasNonBlankText(wrapper, "tool") ? "tool"
                : (hasNonBlankText(wrapper, "name") ? "name" : null));
        final String rawName = nameField != null ? wrapper.path(nameField).asText() : fallbackToolName;
        final String cleanName = normalizeToolName(rawName);
        final String argsKey = wrapper.has("arguments") && wrapper.get("arguments").isObject() ? "arguments"
            : (wrapper.has("parameters") && wrapper.get("parameters").isObject() ? "parameters"
                : (wrapper.has("args") && wrapper.get("args").isObject() ? "args" : null));
        if (argsKey != null)
        {
            final ObjectNode argsObj = (ObjectNode) wrapper.get(argsKey);
            final boolean isStoreTool = "store".equals(cleanName);
            final String innerVarField = isStoreTool ? detectStoreVarField(argsObj, null) : null;
            final String innerStoreTargetVar = isStoreTool
                ? resolveStoreTargetVar(true, innerVarField, argsObj)
                : null;
            final String innerStoreLiteralVal = isStoreTool
                ? resolveStoreLiteralValue(true, innerVarField, argsObj)
                : null;
            final String outerVarField = isStoreTool && innerStoreTargetVar == null
                ? detectStoreVarField(wrapper, nameField)
                : null;
            final String effectiveStoreTargetVar = innerStoreTargetVar != null
                ? innerStoreTargetVar
                : resolveStoreTargetVar(isStoreTool, outerVarField, wrapper);
            final String effectiveStoreLiteralVal = innerStoreLiteralVal != null
                ? innerStoreLiteralVal
                : resolveStoreLiteralValue(isStoreTool, outerVarField, wrapper);
            boolean changed = walkToolObject(argsObj, cleanName, visitor, null, null, effectiveStoreTargetVar, effectiveStoreLiteralVal);
            changed |= walkToolObject(wrapper, cleanName, visitor, argsKey, nameField, effectiveStoreTargetVar, effectiveStoreLiteralVal);
            return changed;
        }
        return walkToolObject(wrapper, cleanName, visitor, null, nameField, null, null);
    }

    private static boolean walkFillFormFieldsNode(
            final ObjectNode parent,
            final String fieldKey,
            final JsonNode fieldsNode,
            final FieldVisitor visitor)
    {
        if (fieldsNode == null || fieldsNode.isNull())
        {
            return false;
        }
        if (fieldsNode.isTextual())
        {
            final String original = fieldsNode.asText();
            final String updated = walkFillFormJsonString(original, visitor);
            if (!Objects.equals(original, updated))
            {
                parent.put(fieldKey, updated);
                return true;
            }
            return false;
        }
        if (fieldsNode.isArray())
        {
            boolean changed = false;
            final ArrayNode arr = (ArrayNode) fieldsNode;
            for (int i = 0; i < arr.size(); i++)
            {
                final JsonNode entry = arr.get(i);
                if (entry != null && entry.isObject())
                {
                    changed |= walkFillFormEntryObject((ObjectNode) entry, visitor);
                }
                else if (entry != null && entry.isTextual())
                {
                    final String orig = entry.asText();
                    final String updated = applyVisitor(orig, FieldRole.DATA,
                        new FieldMeta("fill_form", "fields", false, false, null, false, false), visitor);
                    if (!Objects.equals(orig, updated))
                    {
                        arr.set(i, arr.textNode(updated));
                        changed = true;
                    }
                }
            }
            return changed;
        }
        if (fieldsNode.isObject())
        {
            return walkFillFormSelectorMap((ObjectNode) fieldsNode, visitor);
        }
        return false;
    }

    private static boolean walkFillFormEntryObject(final ObjectNode entry, final FieldVisitor visitor)
    {
        boolean changed = false;
        final List<String> keys = new ArrayList<>();
        final Iterator<String> it = entry.fieldNames();
        while (it.hasNext())
        {
            keys.add(it.next());
        }
        for (final String key : keys)
        {
            final JsonNode node = entry.get(key);
            if (node == null || node.isNull())
            {
                continue;
            }
            if (node.isTextual())
            {
                final String original = node.asText();
                final FieldRole role = resolveJsonFieldRole("fill_form", key, false, null);
                final boolean bareSensitive = "value".equals(key) || "text".equals(key);
                final FieldMeta meta = new FieldMeta("fill_form", key, false, false, null, false, bareSensitive);
                final String updated = applyVisitor(original, role, meta, visitor);
                if (!Objects.equals(original, updated))
                {
                    entry.put(key, updated);
                    changed = true;
                }
            }
            else if (node.isObject())
            {
                changed |= walkToolObject((ObjectNode) node, "", visitor);
            }
            else if (node.isArray())
            {
                changed |= walkGenericArray((ArrayNode) node, "", key, null, null, false, visitor);
            }
        }
        return changed;
    }

    private static boolean walkFillFormSelectorMap(final ObjectNode selectorMap, final FieldVisitor visitor)
    {
        boolean changed = false;
        final List<Map.Entry<String, JsonNode>> rebuilt = new ArrayList<>();
        final Iterator<Map.Entry<String, JsonNode>> it = selectorMap.fields();
        while (it.hasNext())
        {
            final Map.Entry<String, JsonNode> entry = it.next();
            final String origSel = entry.getKey();
            final String newSel = applyVisitor(origSel, FieldRole.SELECTOR,
                new FieldMeta("fill_form", "selector", false, false, null, false, false), visitor);
            changed |= !Objects.equals(origSel, newSel);

            JsonNode valNode = entry.getValue();
            if (valNode != null && valNode.isTextual())
            {
                final String origVal = valNode.asText();
                final String newVal = applyVisitor(origVal, FieldRole.DATA,
                    new FieldMeta("fill_form", "value", false, false, null, false, true), visitor);
                if (!Objects.equals(origVal, newVal))
                {
                    valNode = selectorMap.textNode(newVal);
                    changed = true;
                }
            }
            else if (valNode != null && valNode.isObject())
            {
                changed |= walkToolObject((ObjectNode) valNode, "", visitor);
            }
            else if (valNode != null && valNode.isArray())
            {
                changed |= walkGenericArray((ArrayNode) valNode, "", "value", null, null, false, visitor);
            }
            rebuilt.add(Map.entry(newSel, valNode));
        }
        if (changed)
        {
            selectorMap.removeAll();
            for (final Map.Entry<String, JsonNode> entry : rebuilt)
            {
                selectorMap.set(entry.getKey(), entry.getValue());
            }
        }
        return changed;
    }

    private static boolean looksLikeFillFormJson(final String value)
    {
        if (value == null)
        {
            return false;
        }
        final String trimmed = value.trim();
        return trimmed.startsWith("[") || trimmed.startsWith("{")
            || trimmed.startsWith("\"[") || trimmed.startsWith("\"{");
    }

    private static String walkFillFormJsonString(final String rawJson, final FieldVisitor visitor)
    {
        if (rawJson == null)
        {
            return null;
        }
        final String trimmed = rawJson.trim();
        if (trimmed.startsWith("\"[") || trimmed.startsWith("\"{"))
        {
            try
            {
                final JsonNode quoted = MAPPER.readTree(trimmed);
                if (quoted.isTextual())
                {
                    final String innerUpdated = walkFillFormJsonString(quoted.asText(), visitor);
                    return Objects.equals(quoted.asText(), innerUpdated) ? rawJson : MAPPER.writeValueAsString(innerUpdated);
                }
            }
            catch (final JsonProcessingException ignored)
            {
                return applyVisitor(rawJson, FieldRole.DATA,
                    new FieldMeta("fill_form", "fields", false, false, null, false, false), visitor);
            }
        }
        if (!trimmed.startsWith("[") && !trimmed.startsWith("{"))
        {
            return applyVisitor(rawJson, FieldRole.DATA,
                new FieldMeta("fill_form", "fields", false, false, null, false, false), visitor);
        }
        try
        {
            final JsonNode parsed = MAPPER.readTree(trimmed);
            final boolean changed;
            if (parsed.isArray())
            {
                final ArrayNode arr = (ArrayNode) parsed;
                boolean arrChanged = false;
                for (int i = 0; i < arr.size(); i++)
                {
                    final JsonNode item = arr.get(i);
                    if (item != null && item.isObject())
                    {
                        arrChanged |= walkFillFormEntryObject((ObjectNode) item, visitor);
                    }
                    else if (item != null && item.isTextual())
                    {
                        final String orig = item.asText();
                        final String updated = applyVisitor(orig, FieldRole.DATA,
                            new FieldMeta("fill_form", "fields", false, false, null, false, false), visitor);
                        if (!Objects.equals(orig, updated))
                        {
                            arr.set(i, arr.textNode(updated));
                            arrChanged = true;
                        }
                    }
                }
                changed = arrChanged;
            }
            else if (parsed.isObject())
            {
                changed = walkFillFormSelectorMap((ObjectNode) parsed, visitor);
            }
            else
            {
                changed = false;
            }
            return changed ? MAPPER.writeValueAsString(parsed) : rawJson;
        }
        catch (final JsonProcessingException ignored)
        {
            return applyVisitor(rawJson, FieldRole.DATA,
                new FieldMeta("fill_form", "fields", false, false, null, false, false), visitor);
        }
    }

    private static boolean walkCandidateLocatorsArray(
            final ArrayNode arrayNode,
            final String cleanTool,
            final String storeTargetVar,
            final String storeLiteralValue,
            final FieldVisitor visitor)
    {
        boolean changed = false;
        for (int i = 0; i < arrayNode.size(); i++)
        {
            final JsonNode item = arrayNode.get(i);
            if (item == null)
            {
                continue;
            }
            if (item.isTextual())
            {
                final String orig = item.asText();
                final String updated = applyVisitor(orig, FieldRole.SELECTOR,
                    new FieldMeta(cleanTool, "candidateLocator", false, false, storeTargetVar, false, false, false, storeLiteralValue), visitor);
                if (!Objects.equals(orig, updated))
                {
                    arrayNode.set(i, arrayNode.textNode(updated));
                    changed = true;
                }
            }
            else if (item.isObject())
            {
                changed |= walkToolObject((ObjectNode) item, cleanTool, visitor, null, null, storeTargetVar, storeLiteralValue);
            }
        }
        return changed;
    }

    private static boolean walkGenericArray(
            final ArrayNode arrayNode,
            final String cleanTool,
            final String parentFieldName,
            final String storeTargetVar,
            final String storeLiteralValue,
            final boolean hasSeparateAttrField,
            final FieldVisitor visitor)
    {
        boolean changed = false;
        final boolean isStore = "store".equals(cleanTool);
        final boolean isFillFormValues = "fill_form".equals(cleanTool) && "values".equalsIgnoreCase(parentFieldName);
        final boolean isAssertAttrValues = isAssertAttributeTool(cleanTool)
            && ("values".equalsIgnoreCase(parentFieldName) || "value".equalsIgnoreCase(parentFieldName))
            && !hasSeparateAttrField;
        final boolean isScriptTool = "execute_script".equals(cleanTool) || "script".equals(cleanTool);
        final boolean isScriptCodeField = isScriptTool
            && ("script".equalsIgnoreCase(parentFieldName) || "target".equalsIgnoreCase(parentFieldName));

        for (int i = 0; i < arrayNode.size(); i++)
        {
            final JsonNode item = arrayNode.get(i);
            if (item == null || item.isNull())
            {
                continue;
            }
            if (item.isTextual())
            {
                final String orig = item.asText();
                if (isFillFormValues && looksLikeFillFormJson(orig))
                {
                    final String updatedJson = walkFillFormJsonString(orig, visitor);
                    if (!Objects.equals(orig, updatedJson))
                    {
                        arrayNode.set(i, arrayNode.textNode(updatedJson));
                        changed = true;
                    }
                    continue;
                }

                if (isAssertAttrValues)
                {
                    final String updated = orig.contains("=")
                        ? walkAssertAttrValue(orig, cleanTool, visitor)
                        : applyVisitor(orig, FieldRole.SKIP,
                            new FieldMeta(cleanTool, "attribute", false, false, storeTargetVar, false, false), visitor);
                    if (!Objects.equals(orig, updated))
                    {
                        arrayNode.set(i, arrayNode.textNode(updated));
                        changed = true;
                    }
                    continue;
                }

                final boolean isStoreVarIdx0 = isStore && ("values".equalsIgnoreCase(parentFieldName) || "value".equalsIgnoreCase(parentFieldName)) && i == 0;
                final FieldRole role = isStoreVarIdx0
                    ? FieldRole.SKIP
                    : resolveJsonFieldRole(cleanTool, parentFieldName, isStore, null);
                final boolean isStoreVal = isStore && ("values".equalsIgnoreCase(parentFieldName) || "value".equalsIgnoreCase(parentFieldName)) && i >= 1;
                final String updated = applyVisitor(orig, role,
                    new FieldMeta(cleanTool, parentFieldName, isScriptCodeField, isStoreVal, storeTargetVar, isStoreVarIdx0, false, false, storeLiteralValue), visitor);
                if (!Objects.equals(orig, updated))
                {
                    arrayNode.set(i, arrayNode.textNode(updated));
                    changed = true;
                }
            }
            else if (item.isObject())
            {
                final String nestedTool = "args".equalsIgnoreCase(parentFieldName) ? "" : cleanTool;
                changed |= walkToolObject((ObjectNode) item, nestedTool, visitor, null, null, storeTargetVar, storeLiteralValue);
            }
            else if (item.isArray())
            {
                changed |= walkGenericArray((ArrayNode) item, cleanTool, parentFieldName, storeTargetVar, storeLiteralValue, false, visitor);
            }
        }
        return changed;
    }

    /**
     * Walks and optionally transforms text and attribute strings inside a {@link DomFeatureVector}
     * using {@link FieldRole#SKIP} with {@link FieldMeta#isDomMetadata()} set to {@code true}.
     * Structural metadata ({@code tag}, {@code parentTag}, {@code role}, {@code visualHash}, {@code tileSsim})
     * is preserved verbatim.
     *
     * @param vector  DOM feature vector to walk (may be null)
     * @param visitor visitor applied to textual DOM leaves
     * @return the original {@code vector} if unchanged, or a new {@link DomFeatureVector}
     */
    public static DomFeatureVector walkDomFeatureVector(final DomFeatureVector vector, final FieldVisitor visitor)
    {
        return walkDomFeatureVector(vector, null, null, visitor);
    }

    private static DomFeatureVector walkDomFeatureVector(
            final DomFeatureVector vector,
            final String storeTargetVar,
            final String storeLiteralValue,
            final FieldVisitor visitor)
    {
        if (vector == null || visitor == null)
        {
            return vector;
        }
        boolean changed = false;

        final String oldText = vector.getText();
        final String newText = applyVisitor(oldText, FieldRole.SKIP,
            new FieldMeta("", "text", false, false, storeTargetVar, false, false, true, storeLiteralValue), visitor);
        changed |= !Objects.equals(oldText, newText);

        final String oldAccessible = vector.getAccessibleName();
        final String newAccessible = applyVisitor(oldAccessible, FieldRole.SKIP,
            new FieldMeta("", "accessibleName", false, false, storeTargetVar, false, false, true, storeLiteralValue), visitor);
        changed |= !Objects.equals(oldAccessible, newAccessible);

        final Set<String> oldClasses = vector.getClasses();
        final Set<String> newClasses = new LinkedHashSet<>();
        if (oldClasses != null)
        {
            for (final String cls : oldClasses)
            {
                final String updatedCls = applyVisitor(cls, FieldRole.SKIP,
                    new FieldMeta("", "classes", false, false, storeTargetVar, false, false, true, storeLiteralValue), visitor);
                changed |= !Objects.equals(cls, updatedCls);
                newClasses.add(updatedCls);
            }
        }

        final Map<String, String> oldAttrs = vector.getAttributes();
        final Map<String, String> newAttrs = new LinkedHashMap<>();
        if (oldAttrs != null)
        {
            for (final Map.Entry<String, String> attrEntry : oldAttrs.entrySet())
            {
                final String attrVal = attrEntry.getValue();
                final String attrKey = attrEntry.getKey() != null ? attrEntry.getKey() : "attribute";
                final String updatedAttr = applyVisitor(attrVal, FieldRole.SKIP,
                    new FieldMeta("", attrKey, false, false, storeTargetVar, false, false, true, storeLiteralValue), visitor);
                changed |= !Objects.equals(attrVal, updatedAttr);
                newAttrs.put(attrEntry.getKey(), updatedAttr);
            }
        }

        if (!changed)
        {
            return vector;
        }
        return new DomFeatureVector(
            vector.getTag(),
            newText,
            newClasses,
            newAttrs,
            vector.getRole(),
            newAccessible,
            vector.getParentTag(),
            vector.getSiblingIndex(),
            vector.getX(),
            vector.getY(),
            vector.getWidth(),
            vector.getHeight(),
            vector.getVisualHash(),
            vector.getTileSsim());
    }

    private static boolean walkDomFeatureVectorObject(
            final ObjectNode domNode,
            final String storeTargetVar,
            final String storeLiteralValue,
            final FieldVisitor visitor)
    {
        return walkDomFeatureVectorObject(domNode, storeTargetVar, storeLiteralValue, visitor, true);
    }

    private static boolean walkDomFeatureVectorObject(
            final ObjectNode domNode,
            final String storeTargetVar,
            final String storeLiteralValue,
            final FieldVisitor visitor,
            final boolean topLevel)
    {
        boolean changed = false;
        final List<String> keys = new ArrayList<>();
        final Iterator<String> it = domNode.fieldNames();
        while (it.hasNext())
        {
            keys.add(it.next());
        }
        for (final String key : keys)
        {
            if (topLevel && ("tag".equals(key) || "parentTag".equals(key) || "role".equals(key)
                || "visualHash".equals(key) || "tileSsim".equals(key)))
            {
                continue;
            }
            final JsonNode child = domNode.get(key);
            if (child == null || child.isNull())
            {
                continue;
            }
            if (child.isTextual())
            {
                final String orig = child.asText();
                final String updated = applyVisitor(orig, FieldRole.SKIP,
                    new FieldMeta("", key, false, false, storeTargetVar, false, false, true, storeLiteralValue), visitor);
                if (!Objects.equals(orig, updated))
                {
                    domNode.put(key, updated);
                    changed = true;
                }
            }
            else if (child.isArray())
            {
                changed |= walkDomArray((ArrayNode) child, key, storeTargetVar, storeLiteralValue, visitor);
            }
            else if (child.isObject())
            {
                changed |= walkDomFeatureVectorObject((ObjectNode) child, storeTargetVar, storeLiteralValue, visitor, false);
            }
        }
        return changed;
    }

    private static boolean walkDomArray(
            final ArrayNode arr,
            final String key,
            final String storeTargetVar,
            final String storeLiteralValue,
            final FieldVisitor visitor)
    {
        boolean changed = false;
        for (int i = 0; i < arr.size(); i++)
        {
            final JsonNode item = arr.get(i);
            if (item == null || item.isNull())
            {
                continue;
            }
            if (item.isTextual())
            {
                final String orig = item.asText();
                final String updated = applyVisitor(orig, FieldRole.SKIP,
                    new FieldMeta("", key, false, false, storeTargetVar, false, false, true, storeLiteralValue), visitor);
                if (!Objects.equals(orig, updated))
                {
                    arr.set(i, arr.textNode(updated));
                    changed = true;
                }
            }
            else if (item.isObject())
            {
                changed |= walkDomFeatureVectorObject((ObjectNode) item, storeTargetVar, storeLiteralValue, visitor, false);
            }
            else if (item.isArray())
            {
                changed |= walkDomArray((ArrayNode) item, key, storeTargetVar, storeLiteralValue, visitor);
            }
        }
        return changed;
    }

    private static Object walkParameterValue(
            final String cleanAction,
            final String key,
            final Object value,
            final String storeTargetVar,
            final String storeLiteralValue,
            final FieldVisitor visitor)
    {
        if (value == null)
        {
            return null;
        }
        if (value instanceof final DomFeatureVector domVec)
        {
            return walkDomFeatureVector(domVec, storeTargetVar, storeLiteralValue, visitor);
        }
        if ("domFeatureVector".equals(key))
        {
            if (value instanceof final JsonNode jsonNode && jsonNode.isObject())
            {
                final ObjectNode copy = (ObjectNode) jsonNode.deepCopy();
                return walkDomFeatureVectorObject(copy, storeTargetVar, storeLiteralValue, visitor, true) ? copy : value;
            }
            if (value instanceof Map<?, ?>)
            {
                final JsonNode tree = MAPPER.valueToTree(value);
                if (tree != null && tree.isObject())
                {
                    final ObjectNode obj = (ObjectNode) tree;
                    if (walkDomFeatureVectorObject(obj, storeTargetVar, storeLiteralValue, visitor, true))
                    {
                        return MAPPER.convertValue(obj, Object.class);
                    }
                }
                return value;
            }
        }
        if ("fields".equals(key) && "fill_form".equals(cleanAction))
        {
            final ObjectNode temp = MAPPER.createObjectNode();
            final JsonNode fieldsTree = MAPPER.valueToTree(value);
            temp.set("fields", fieldsTree);
            if (walkFillFormFieldsNode(temp, "fields", fieldsTree, visitor))
            {
                if (value instanceof JsonNode)
                {
                    return temp.get("fields");
                }
                if (value instanceof String)
                {
                    return temp.path("fields").asText();
                }
                return MAPPER.convertValue(temp.get("fields"), Object.class);
            }
            return value;
        }
        if (value instanceof final JsonNode jsonNode)
        {
            final JsonNode copy = jsonNode.deepCopy();
            boolean changed = false;
            if (copy.isObject())
            {
                changed = walkToolObject((ObjectNode) copy, "", visitor, null, null, storeTargetVar, storeLiteralValue);
            }
            else if (copy.isArray())
            {
                changed = walkGenericArray((ArrayNode) copy, "", key, storeTargetVar, storeLiteralValue, false, visitor);
            }
            else if (copy.isTextual())
            {
                final String orig = copy.asText();
                final FieldRole role = resolveJsonFieldRole(cleanAction, key, "store".equals(cleanAction), null);
                final String updated = applyVisitor(orig, role,
                    new FieldMeta(cleanAction, key, false, false, storeTargetVar, false, false, false, storeLiteralValue), visitor);
                if (!Objects.equals(orig, updated))
                {
                    return MAPPER.getNodeFactory().textNode(updated);
                }
            }
            return changed ? copy : value;
        }
        if (value instanceof final String[] arr)
        {
            final String[] updatedArr = new String[arr.length];
            boolean changed = false;
            final FieldRole role = resolveJsonFieldRole(cleanAction, key, "store".equals(cleanAction), null);
            for (int i = 0; i < arr.length; i++)
            {
                final String updated = applyVisitor(arr[i], role,
                    new FieldMeta(cleanAction, key, false, false, storeTargetVar, false, false, false, storeLiteralValue), visitor);
                changed |= !Objects.equals(arr[i], updated);
                updatedArr[i] = updated;
            }
            return changed ? updatedArr : value;
        }
        if (value instanceof final Object[] arr)
        {
            final Object[] updatedArr = new Object[arr.length];
            boolean changed = false;
            for (int i = 0; i < arr.length; i++)
            {
                final Object updated = walkParameterValue(cleanAction, key, arr[i], storeTargetVar, storeLiteralValue, visitor);
                changed |= !Objects.equals(arr[i], updated);
                updatedArr[i] = updated;
            }
            return changed ? updatedArr : value;
        }
        if (value instanceof final String str)
        {
            final FieldRole role = resolveJsonFieldRole(cleanAction, key, "store".equals(cleanAction), null);
            return applyVisitor(str, role,
                new FieldMeta(cleanAction, key, false, false, storeTargetVar, false, false, false, storeLiteralValue), visitor);
        }
        if (value instanceof final List<?> list)
        {
            final List<Object> out = new ArrayList<>(list.size());
            boolean changed = false;
            for (final Object item : list)
            {
                final Object updated = walkParameterValue(cleanAction, key, item, storeTargetVar, storeLiteralValue, visitor);
                changed |= !Objects.equals(item, updated);
                out.add(updated);
            }
            return changed ? out : value;
        }
        if (value instanceof final Map<?, ?> map)
        {
            final Map<Object, Object> out = new LinkedHashMap<>();
            boolean changed = false;
            for (final Map.Entry<?, ?> entry : map.entrySet())
            {
                final String entryKey = entry.getKey() != null ? String.valueOf(entry.getKey()) : "";
                final Object updated = walkParameterValue(cleanAction, entryKey, entry.getValue(), storeTargetVar, storeLiteralValue, visitor);
                changed |= !Objects.equals(entry.getValue(), updated);
                out.put(entry.getKey(), updated);
            }
            return changed ? out : value;
        }
        return value;
    }

    private static String detectStoreVarField(final ObjectNode args, final String skipVarField)
    {
        for (final String candidate : STORE_VAR_FIELDS)
        {
            if (candidate.equals(skipVarField))
            {
                continue;
            }
            if (args.hasNonNull(candidate) && !args.path(candidate).asText().isBlank())
            {
                return candidate;
            }
        }
        if (args.hasNonNull("value") && !args.path("value").asText().isBlank() && !args.hasNonNull("literalValue"))
        {
            if (args.has("values") && args.get("values").isArray() && !args.get("values").isEmpty()
                && args.path("value").asText().trim().equals(args.get("values").get(0).asText().trim()))
            {
                return "value";
            }
            if (!args.has("values")
                && (args.hasNonNull("selector") || args.hasNonNull("target") || args.hasNonNull("locator")))
            {
                return "value";
            }
        }
        return null;
    }

    private static boolean isVariableNameField(
            final String cleanTool,
            final String fieldName,
            final boolean isStoreTool,
            final String storeVarField)
    {
        if ("assert_count".equals(cleanTool) && "compareToVariable".equals(fieldName))
        {
            return true;
        }
        return isStoreTool && (STORE_VAR_FIELDS.contains(fieldName) || fieldName.equals(storeVarField));
    }

    private static String walkAssertAttrValue(final String val, final String toolOrAction, final FieldVisitor visitor)
    {
        final int eqIdx = val.indexOf('=');
        final String attrName = val.substring(0, eqIdx);
        final String expectedVal = val.substring(eqIdx + 1);
        final String visitedAttr = applyVisitor(attrName, FieldRole.SKIP,
            new FieldMeta(toolOrAction, "attribute", false, false, null, false, false), visitor);
        final String visitedVal = applyVisitor(expectedVal, FieldRole.DATA,
            new FieldMeta(toolOrAction, "expectedValue", false, false, null, false, false), visitor);
        if (Objects.equals(attrName, visitedAttr) && Objects.equals(expectedVal, visitedVal))
        {
            return val;
        }
        return visitedAttr + "=" + visitedVal;
    }

    private static boolean hasSeparateToolCallAttrValue(final Action action, final String val)
    {
        final ToolCall tc = action.getToolCall();
        if (tc == null || tc.arguments() == null || !tc.arguments().isObject())
        {
            return false;
        }
        final JsonNode args = tc.arguments();
        final String attrName = hasNonBlankText(args, "attribute") ? args.path("attribute").asText()
            : (hasNonBlankText(args, "attr") ? args.path("attr").asText()
                : (hasNonBlankText(args, "name") ? args.path("name").asText()
                    : (hasNonBlankText(args, "attributeName") ? args.path("attributeName").asText() : null)));
        if (attrName == null)
        {
            return false;
        }
        final String expected = args.hasNonNull("expectedValue") ? args.path("expectedValue").asText() : null;
        final String rawVal = args.hasNonNull("value") ? args.path("value").asText() : null;
        return (val.equals(expected) || val.equals(rawVal)) && !val.startsWith(attrName + "=");
    }

    private static boolean isAssertAttributeTool(final String cleanTool)
    {
        return "assert_attribute".equals(cleanTool)
            || "assert_attr".equals(cleanTool)
            || "assert_has_attribute".equals(cleanTool);
    }

    private static boolean hasNonBlankText(final JsonNode obj, final String field)
    {
        return obj.hasNonNull(field) && !obj.path(field).asText().isBlank();
    }

    private static FieldRole resolveActionTargetRole(final String cleanAction)
    {
        if (URL_TOOLS.contains(cleanAction))
        {
            return FieldRole.URL;
        }
        if ("execute_script".equals(cleanAction) || "script".equals(cleanAction)
            || "switch_tab".equals(cleanAction) || "switch_window".equals(cleanAction)
            || "include".equals(cleanAction))
        {
            return FieldRole.DATA;
        }
        if ("back".equals(cleanAction) || "forward".equals(cleanAction)
            || "refresh".equals(cleanAction) || "clear_cookies".equals(cleanAction)
            || "branch".equals(cleanAction))
        {
            return FieldRole.SKIP;
        }
        return UI_ACTION_TOOLS.contains(cleanAction) ? FieldRole.SELECTOR : FieldRole.DATA;
    }

    private static FieldRole resolveActionValueRole(final String cleanAction)
    {
        if (URL_TOOLS.contains(cleanAction))
        {
            return FieldRole.URL;
        }
        if (STATE_ACTION_TYPES.contains(cleanAction))
        {
            return FieldRole.SKIP;
        }
        return FieldRole.DATA;
    }

    private static FieldRole resolveJsonFieldRole(
            final String cleanTool,
            final String fieldName,
            final boolean isStoreTool,
            final String storeVarField)
    {
        if (fieldName == null)
        {
            return FieldRole.DATA;
        }
        if (isStoreTool && (STORE_VAR_FIELDS.contains(fieldName) || fieldName.equals(storeVarField)))
        {
            return FieldRole.SKIP;
        }
        if ("assert_count".equals(cleanTool) && "compareToVariable".equals(fieldName))
        {
            return FieldRole.SKIP;
        }
        if ("fill_form".equals(cleanTool) && "field".equalsIgnoreCase(fieldName))
        {
            return FieldRole.SELECTOR;
        }

        final String lowerField = fieldName.toLowerCase(Locale.ROOT);
        if (isAssertAttributeTool(cleanTool)
            && ("attr".equals(lowerField) || "name".equals(lowerField)))
        {
            return FieldRole.SKIP;
        }
        if (URL_FIELD_NAMES.contains(lowerField))
        {
            return FieldRole.URL;
        }
        if ("locator".equals(lowerField) && URL_TOOLS.contains(cleanTool))
        {
            return FieldRole.URL;
        }
        if (SELECTOR_FIELD_NAMES.contains(lowerField))
        {
            return FieldRole.SELECTOR;
        }
        if (UI_ACTION_TOOLS.contains(cleanTool) && UI_TOOL_SELECTOR_ALIASES.contains(lowerField))
        {
            return FieldRole.SELECTOR;
        }
        if ("target".equals(lowerField))
        {
            return resolveActionTargetRole(cleanTool);
        }
        if ("file".equals(lowerField))
        {
            return FieldRole.DATA;
        }
        if ("value".equals(lowerField) || "values".equals(lowerField))
        {
            if (URL_TOOLS.contains(cleanTool))
            {
                return FieldRole.URL;
            }
            if (STATE_ACTION_TYPES.contains(cleanTool))
            {
                return FieldRole.SKIP;
            }
        }
        if (ALWAYS_SKIP_META_FIELDS.contains(lowerField))
        {
            return FieldRole.SKIP;
        }
        if (UI_ACTION_TOOLS.contains(cleanTool) && UI_ENUM_SKIP_FIELDS.contains(lowerField))
        {
            return FieldRole.SKIP;
        }
        if (ALWAYS_PROSE_FIELDS.contains(lowerField)
            || ((UI_ACTION_TOOLS.contains(cleanTool) || "complete_step".equals(cleanTool) || "fail_step".equals(cleanTool))
                && UI_PROSE_FIELDS.contains(lowerField)))
        {
            return FieldRole.PROSE;
        }
        return FieldRole.DATA;
    }

    private static String applyVisitor(
            final String value,
            final FieldRole role,
            final FieldMeta meta,
            final FieldVisitor visitor)
    {
        if (value == null)
        {
            return null;
        }
        final String result = visitor.visit(value, role, meta);
        return result != null ? result : value;
    }
}
