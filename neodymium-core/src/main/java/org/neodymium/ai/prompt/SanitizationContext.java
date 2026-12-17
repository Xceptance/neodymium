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

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.model.SessionData.DataEntry;
import org.neodymium.ai.pipeline.ExecutionContext;

/**
 * Immutable step-scoped sanitization descriptor determining which variables may be parameterized
 * into {@code ${var}} placeholders and which unreferenced secrets must only be one-way redacted to
 * {@code [REDACTED]}.
 *
 * @author AI-generated: GPT-5.4
 * @author Xceptance GmbH 2026
 */
public final class SanitizationContext
{
    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\$\\{([^}]+)\\}");
    private static final int MIN_REDACT_ONLY_SECRET_LENGTH = 4;

    /** Whether parameterization is strictly limited to step-scoped and runtime-stored variables. */
    private final boolean strictStepScoped;

    /** Variable names referenced via {@code ${...}} in the current step and its scoping hierarchy. */
    private final Set<String> explicitStepVariables;

    /** Runtime variable names captured via {@code store} actions/tools up to this point in the session. */
    private final Set<String> storedVariables;

    /** Full set of variable names permitted for parameterization ({@code explicitStepVariables} union {@code storedVariables}). */
    private final Set<String> allowedVariables;

    /** Subset of allowed variables (or all known sensitive keys when unscoped) marked or embedding sensitive data. */
    private final Set<String> sensitiveAllowedVariables;

    /** Unreferenced sensitive variables mapped to raw secret values for one-way {@code [REDACTED]} scrubbing. */
    private final Map<String, String> redactOnlySecrets;

    /** Non-synthetic raw/display step instruction templates scoped to this context. */
    private final List<String> stepTemplates;

    private SanitizationContext(
            final boolean strictStepScoped,
            final Set<String> explicitStepVariables,
            final Set<String> storedVariables,
            final Set<String> allowedVariables,
            final Set<String> sensitiveAllowedVariables,
            final Map<String, String> redactOnlySecrets,
            final List<String> stepTemplates)
    {
        this.strictStepScoped = strictStepScoped;
        this.explicitStepVariables = Collections.unmodifiableSet(new LinkedHashSet<>(explicitStepVariables));
        this.storedVariables = Collections.unmodifiableSet(new LinkedHashSet<>(storedVariables));
        this.allowedVariables = Collections.unmodifiableSet(new LinkedHashSet<>(allowedVariables));
        this.sensitiveAllowedVariables = Collections.unmodifiableSet(new LinkedHashSet<>(sensitiveAllowedVariables));
        this.redactOnlySecrets = Collections.unmodifiableMap(new LinkedHashMap<>(redactOnlySecrets));
        this.stepTemplates = stepTemplates != null
            ? Collections.unmodifiableList(new ArrayList<>(stepTemplates))
            : Collections.emptyList();
    }

    /**
     * Builds a strict step-scoped context from a {@link PlaybookStep} (walking non-synthetic ancestor steps
     * and recursive nested compound sub-steps) and active {@link SessionData}.
     *
     * @param step        the current playbook step
     * @param sessionData the active session data
     * @return strict step-scoped {@link SanitizationContext}
     */
    public static SanitizationContext forStep(final PlaybookStep step, final SessionData sessionData)
    {
        return forStep(step, sessionData, true);
    }

    /**
     * Builds a strict step-scoped context from a {@link PlaybookStep} excluding end-of-session
     * {@code storedVariables}, preventing later-captured variables from retroactively parameterizing
     * earlier steps during end-of-session defensive recording sanitization.
     *
     * @param step        the current playbook step
     * @param sessionData the active session data
     * @return strict step-scoped {@link SanitizationContext} without {@code storedVariables}
     */
    public static SanitizationContext forStepWithoutStoredVariables(final PlaybookStep step, final SessionData sessionData)
    {
        return forStep(step, sessionData, false);
    }

    private static SanitizationContext forStep(
            final PlaybookStep step,
            final SessionData sessionData,
            final boolean includeStoredVariables)
    {
        final List<String> allTemplates = new ArrayList<>();
        if (step != null)
        {
            collectNonSyntheticStepTemplates(step, allTemplates);

            final Set<PlaybookStep> visitedAncestors = Collections.newSetFromMap(new IdentityHashMap<>());
            visitedAncestors.add(step);
            PlaybookStep ancestor = step.getParent();
            while (ancestor != null && visitedAncestors.add(ancestor))
            {
                collectNonSyntheticStepTemplates(ancestor, allTemplates);
                ancestor = ancestor.getParent();
            }

            if (step.hasSubSteps())
            {
                final Set<PlaybookStep> visitedSubSteps = Collections.newSetFromMap(new IdentityHashMap<>());
                visitedSubSteps.add(step);
                collectDescendantTemplates(step.getSubSteps(), allTemplates, visitedSubSteps);
            }
        }
        return fromTemplates(allTemplates, sessionData, true, includeStoredVariables);
    }

    /**
     * Builds a strict step-scoped context from a single instruction template string.
     *
     * @param rawInstruction the instruction template string
     * @param sessionData    the active session data
     * @return strict step-scoped {@link SanitizationContext}
     */
    public static SanitizationContext fromInstruction(final String rawInstruction, final SessionData sessionData)
    {
        final List<String> templates = rawInstruction != null && !rawInstruction.isBlank()
            ? List.of(rawInstruction)
            : Collections.emptyList();
        return fromTemplates(templates, sessionData, true, true);
    }

    /**
     * Builds a {@link SanitizationContext} from the active {@link ExecutionContext}, resolving the current
     * {@link PlaybookStep} when present and otherwise merging non-blank transient instruction templates.
     *
     * @param execContext          active execution context (may be null)
     * @param sessionData          active session data (may be null)
     * @param strictWhenStepAbsent if true, any non-blank instruction without a {@link PlaybookStep} enforces strict
     *                             step scoping; if false, only instructions containing {@code ${...}} enforce strict scoping
     * @return resolved {@link SanitizationContext}
     */
    public static SanitizationContext forExecutionContext(
            final ExecutionContext execContext,
            final SessionData sessionData,
            final boolean strictWhenStepAbsent)
    {
        if (execContext != null)
        {
            final Object stepObj = execContext.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
            if (stepObj instanceof final PlaybookStep step)
            {
                return forStep(step, sessionData);
            }
            final List<String> templates = new ArrayList<>();
            boolean hasPlaceholder = false;
            final Object rawInstrObj = execContext.getTransientData().get("KEY_CURRENT_STEP_RAW_INSTRUCTION");
            if (rawInstrObj instanceof final String rawInstr && !rawInstr.isBlank() && !isSyntheticSubstepsHeader(rawInstr))
            {
                templates.add(rawInstr);
                hasPlaceholder |= rawInstr.contains("${");
            }
            final Object instrObj = execContext.getTransientData().get(ExecutionContext.KEY_CURRENT_INSTRUCTION);
            if (instrObj instanceof final String instr && !instr.isBlank() && !isSyntheticSubstepsHeader(instr))
            {
                templates.add(instr);
                hasPlaceholder |= instr.contains("${");
            }
            if (!templates.isEmpty() && (strictWhenStepAbsent || hasPlaceholder))
            {
                return fromTemplates(templates, sessionData, true, true);
            }
        }
        return unscoped(sessionData);
    }

    /**
     * Returns an unscoped context for legacy 2-argument {@code DefaultActionSanitizer} callers without step templates.
     * Populates {@code sensitiveAllowedVariables} from {@link SessionData#getRawSensitiveData()} so outer-quoted
     * secret and sentinel checks remain active even outside step-scoped mode.
     *
     * @param sessionData the active session data
     * @return unscoped {@link SanitizationContext}
     */
    public static SanitizationContext unscoped(final SessionData sessionData)
    {
        final Set<String> stored = sessionData != null ? sessionData.getStoredVariableNames() : Collections.emptySet();
        final Map<String, String> allSecrets = sessionData != null ? sessionData.getRawSensitiveData() : null;
        final Set<String> sensitiveKeys = allSecrets != null && !allSecrets.isEmpty()
            ? new LinkedHashSet<>(allSecrets.keySet())
            : Collections.emptySet();
        return new SanitizationContext(
            false,
            Collections.emptySet(),
            stored,
            stored,
            sensitiveKeys,
            Collections.emptyMap(),
            Collections.emptyList());
    }

    /**
     * Builds a context from one or more template strings.
     *
     * @param templates        raw/display templates contributing variable references
     * @param sessionData      active session data
     * @param strictStepScoped whether parameterization is restricted strictly to step-scoped variables
     * @return constructed {@link SanitizationContext}
     */
    public static SanitizationContext fromTemplates(
            final List<String> templates,
            final SessionData sessionData,
            final boolean strictStepScoped)
    {
        return fromTemplates(templates, sessionData, strictStepScoped, true);
    }

    /**
     * Checks whether a variable entry is directly sensitive, transitively references a sensitive
     * variable via {@code ${...}}, contains a bounded literal occurrence of a non-boolean session
     * secret (trimmed length &gt;= {@value #MIN_REDACT_ONLY_SECRET_LENGTH}), or holds sensitive content
     * inside a {@link Map}, {@link Collection}, or array entry.
     *
     * @param entry       variable entry to inspect
     * @param sessionData active session data container (may be null)
     * @return true if the entry carries or embeds sensitive data
     */
    public static boolean embedsSensitiveData(final DataEntry entry, final SessionData sessionData)
    {
        final Map<String, String> allSecrets = sessionData != null ? sessionData.getRawSensitiveData() : null;
        return embedsSensitiveData(entry, sessionData, allSecrets);
    }

    private static boolean embedsSensitiveData(
            final DataEntry entry,
            final SessionData sessionData,
            final Map<String, String> allSecrets)
    {
        if (entry == null)
        {
            return false;
        }
        if (entry.sensitive())
        {
            return true;
        }
        if (sessionData == null || entry.value() == null)
        {
            return false;
        }
        final Set<String> visitedRefs = new HashSet<>();
        final Set<Object> visitedContainers = Collections.newSetFromMap(new IdentityHashMap<>());
        return embedsSensitiveInValue(entry.value(), sessionData, allSecrets, visitedRefs, visitedContainers);
    }

    private static boolean embedsSensitiveInValue(
            final Object value,
            final SessionData sessionData,
            final Map<String, String> sensitiveData,
            final Set<String> visitedRefs,
            final Set<Object> visitedContainers)
    {
        if (value == null)
        {
            return false;
        }
        if (value instanceof final Map<?, ?> map)
        {
            if (!visitedContainers.add(map))
            {
                return false;
            }
            for (final Map.Entry<?, ?> mapEntry : map.entrySet())
            {
                if (embedsSensitiveInValue(mapEntry.getKey(), sessionData, sensitiveData, visitedRefs, visitedContainers)
                    || embedsSensitiveInValue(mapEntry.getValue(), sessionData, sensitiveData, visitedRefs, visitedContainers))
                {
                    return true;
                }
            }
            return false;
        }
        if (value instanceof final Collection<?> coll)
        {
            if (!visitedContainers.add(coll))
            {
                return false;
            }
            for (final Object item : coll)
            {
                if (embedsSensitiveInValue(item, sessionData, sensitiveData, visitedRefs, visitedContainers))
                {
                    return true;
                }
            }
            return false;
        }
        if (value.getClass().isArray())
        {
            if (!visitedContainers.add(value))
            {
                return false;
            }
            final int length = Array.getLength(value);
            for (int i = 0; i < length; i++)
            {
                if (embedsSensitiveInValue(Array.get(value, i), sessionData, sensitiveData, visitedRefs, visitedContainers))
                {
                    return true;
                }
            }
            return false;
        }
        final String rawStr = value instanceof final String s ? s : String.valueOf(value);
        if (rawStr == null || rawStr.isEmpty())
        {
            return false;
        }
        if (embedsSensitiveTemplateRef(rawStr, sessionData, sensitiveData, visitedRefs, visitedContainers))
        {
            return true;
        }
        final String nonSensResolved = rawStr.contains("${")
            ? sessionData.resolveAvailableNonSensitiveVariables(rawStr)
            : rawStr;
        if (nonSensResolved != null
            && !nonSensResolved.equals(rawStr)
            && embedsSensitiveTemplateRef(nonSensResolved, sessionData, sensitiveData, new HashSet<>(visitedRefs), visitedContainers))
        {
            return true;
        }
        if (sensitiveData != null && !sensitiveData.isEmpty())
        {
            for (final String secretVal : sensitiveData.values())
            {
                if (secretVal == null || secretVal.isEmpty())
                {
                    continue;
                }
                final String trimmedSecret = secretVal.trim();
                if (trimmedSecret.length() < MIN_REDACT_ONLY_SECRET_LENGTH
                    || "true".equalsIgnoreCase(trimmedSecret)
                    || "false".equalsIgnoreCase(trimmedSecret))
                {
                    continue;
                }
                if ((rawStr.length() >= secretVal.length() && containsBoundedSecret(rawStr, secretVal))
                    || (nonSensResolved != null
                        && nonSensResolved.length() >= secretVal.length()
                        && containsBoundedSecret(nonSensResolved, secretVal)))
                {
                    return true;
                }
            }
        }
        return false;
    }

    private static SanitizationContext fromTemplates(
            final List<String> templates,
            final SessionData sessionData,
            final boolean strictStepScoped,
            final boolean includeStoredVariables)
    {
        final Set<String> explicit = new LinkedHashSet<>();
        final List<String> nonBlankTemplates = new ArrayList<>();
        if (templates != null)
        {
            for (final String template : templates)
            {
                if (template != null && !template.isBlank())
                {
                    nonBlankTemplates.add(template);
                    scanPlaceholders(template, explicit);
                }
            }
        }

        final Set<String> stored = includeStoredVariables && sessionData != null
            ? new LinkedHashSet<>(sessionData.getStoredVariableNames())
            : Collections.emptySet();

        final Set<String> allowed = new LinkedHashSet<>(explicit);
        allowed.addAll(stored);

        final Map<String, String> allSecrets = sessionData != null ? sessionData.getRawSensitiveData() : null;
        final Set<String> sensitiveAllowed = new LinkedHashSet<>();
        final Set<String> allowedValues = new HashSet<>();
        if (sessionData != null)
        {
            for (final String key : allowed)
            {
                final DataEntry entry = sessionData.getEntry(key);
                if (entry == null)
                {
                    continue;
                }
                final Object rawVal = sessionData.get(key);
                final String resolvedStr = rawVal != null
                    ? String.valueOf(rawVal)
                    : (entry.value() != null ? String.valueOf(entry.value()) : null);
                if (resolvedStr != null && !resolvedStr.isEmpty() && (explicit.contains(key) || entry.sensitive()))
                {
                    allowedValues.add(resolvedStr);
                }
                if ((explicit.contains(key) || entry.sensitive())
                    && embedsSensitiveData(entry, sessionData, allSecrets))
                {
                    sensitiveAllowed.add(key);
                }
            }
        }

        final Map<String, String> redactOnly = new LinkedHashMap<>();
        if (strictStepScoped && allSecrets != null)
        {
            for (final Map.Entry<String, String> entry : allSecrets.entrySet())
            {
                final String key = entry.getKey();
                final String val = entry.getValue();
                if (key == null || val == null || val.isEmpty())
                {
                    continue;
                }
                final String trimmedVal = val.trim();
                if (trimmedVal.length() < MIN_REDACT_ONLY_SECRET_LENGTH
                    || "true".equalsIgnoreCase(trimmedVal)
                    || "false".equalsIgnoreCase(trimmedVal))
                {
                    continue;
                }
                if (allowed.contains(key) || allowedValues.contains(val))
                {
                    continue;
                }
                redactOnly.put(key, val);
            }
        }

        return new SanitizationContext(
            strictStepScoped,
            explicit,
            stored,
            allowed,
            sensitiveAllowed,
            redactOnly,
            nonBlankTemplates);
    }

    /**
     * Checks whether a step instruction string is a synthetic playbook parser container header
     * (e.g. {@code "Substeps begining with ..."}).
     *
     * @param text instruction string to test
     * @return true if synthetic header text that should not scope child or sub-step templates
     */
    public static boolean isSyntheticSubstepsHeader(final String text)
    {
        if (text == null)
        {
            return false;
        }
        final String trimmed = text.trim();
        return trimmed.equals("Substeps begining with")
            || trimmed.equals("Substeps beginning with")
            || trimmed.startsWith("Substeps begining with ")
            || trimmed.startsWith("Substeps beginning with ");
    }

    /**
     * Returns whether parameterization is strictly restricted to step-scoped and runtime-stored variables.
     *
     * @return true when strict step scoping is active
     */
    public boolean strictStepScoped()
    {
        return this.strictStepScoped;
    }

    /**
     * Returns the variable names explicitly referenced via {@code ${...}} in the current step and its scoping ancestors/sub-steps.
     *
     * @return unmodifiable set of explicit step variable names
     */
    public Set<String> explicitStepVariables()
    {
        return this.explicitStepVariables;
    }

    /**
     * Returns runtime variable names captured via {@code store} actions/tools up to this point in the session.
     *
     * @return unmodifiable set of stored variable names
     */
    public Set<String> storedVariables()
    {
        return this.storedVariables;
    }

    /**
     * Returns the full set of variable names permitted for parameterization ({@code explicitStepVariables} union {@code storedVariables}).
     *
     * @return unmodifiable set of allowed variable names
     */
    public Set<String> allowedVariables()
    {
        return this.allowedVariables;
    }

    /**
     * Returns the subset of allowed variables (or all known sensitive keys when unscoped) marked or embedding sensitive data.
     *
     * @return unmodifiable set of sensitive variable names
     */
    public Set<String> sensitiveAllowedVariables()
    {
        return this.sensitiveAllowedVariables;
    }

    /**
     * Returns unreferenced session secrets that must be redacted one-way to {@code [REDACTED]} rather than parameterized.
     *
     * @return unmodifiable map of unreferenced secret key to raw secret value
     */
    public Map<String, String> redactOnlySecrets()
    {
        return this.redactOnlySecrets;
    }

    /**
     * Returns the non-synthetic raw/display step instruction templates scoped to this context.
     *
     * @return unmodifiable list of step instruction templates
     */
    public List<String> stepTemplates()
    {
        return this.stepTemplates;
    }

    private static void collectNonSyntheticStepTemplates(
            final PlaybookStep step,
            final List<String> allTemplatesOut)
    {
        final String raw = step.getRawInstruction();
        final String instr = step.getInstruction();
        final boolean hasRaw = raw != null && !raw.isBlank() && !isSyntheticSubstepsHeader(raw);
        final boolean hasInstr = instr != null && !instr.isBlank() && !isSyntheticSubstepsHeader(instr);

        if (hasRaw)
        {
            allTemplatesOut.add(raw);
            if (hasInstr && !instr.equals(raw))
            {
                allTemplatesOut.add(instr);
            }
        }
        else if (hasInstr)
        {
            allTemplatesOut.add(instr);
        }
    }

    private static void collectDescendantTemplates(
            final List<PlaybookStep> subSteps,
            final List<String> allTemplatesOut,
            final Set<PlaybookStep> visited)
    {
        if (subSteps == null)
        {
            return;
        }
        for (final PlaybookStep sub : subSteps)
        {
            if (sub == null || !visited.add(sub))
            {
                continue;
            }
            collectNonSyntheticStepTemplates(sub, allTemplatesOut);
            if (sub.hasSubSteps())
            {
                collectDescendantTemplates(sub.getSubSteps(), allTemplatesOut, visited);
            }
        }
    }

    private static boolean embedsSensitiveTemplateRef(
            final String text,
            final SessionData sessionData,
            final Map<String, String> sensitiveData,
            final Set<String> visitedKeys,
            final Set<Object> visitedContainers)
    {
        if (text == null || !text.contains("${"))
        {
            return false;
        }
        final Matcher matcher = PLACEHOLDER_PATTERN.matcher(text);
        while (matcher.find())
        {
            final String refKey = matcher.group(1);
            if (refKey == null || refKey.isBlank() || !visitedKeys.add(refKey))
            {
                continue;
            }
            final DataEntry refEntry = sessionData.getEntry(refKey);
            if (refEntry != null)
            {
                if (refEntry.sensitive())
                {
                    return true;
                }
                final Object refVal = refEntry.value();
                if (refVal instanceof final String nestedStr)
                {
                    if (embedsSensitiveTemplateRef(nestedStr, sessionData, sensitiveData, visitedKeys, visitedContainers))
                    {
                        return true;
                    }
                }
                else if (refVal != null
                    && (refVal instanceof Map<?, ?> || refVal instanceof Collection<?> || refVal.getClass().isArray())
                    && embedsSensitiveInValue(refVal, sessionData, sensitiveData, visitedKeys, visitedContainers))
                {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean containsBoundedSecret(final String text, final String secretVal)
    {
        int fromIdx = 0;
        final int valLen = secretVal.length();
        final boolean startsAlnum = Character.isLetterOrDigit(secretVal.charAt(0));
        final boolean endsAlnum = Character.isLetterOrDigit(secretVal.charAt(valLen - 1));
        while (fromIdx <= text.length() - valLen)
        {
            final int idx = text.indexOf(secretVal, fromIdx);
            if (idx < 0)
            {
                return false;
            }
            final int end = idx + valLen;
            final boolean leftOk = !startsAlnum
                || idx == 0
                || (!Character.isLetterOrDigit(text.charAt(idx - 1))
                    && !(text.charAt(idx - 1) == '%' && DefaultActionSanitizer.isPercentEncodedHexAt(text, idx)))
                || DefaultActionSanitizer.isPercentEncodedDelimiterBefore(text, idx)
                || DefaultActionSanitizer.isBackslashEscapeDelimiterBefore(text, idx);
            final boolean rightOk = !endsAlnum
                || end >= text.length()
                || (!Character.isLetterOrDigit(text.charAt(end))
                    && !DefaultActionSanitizer.isPercentEncodedAlnumAt(text, end));
            if (leftOk && rightOk)
            {
                return true;
            }
            fromIdx = idx + 1;
        }
        return false;
    }

    private static void scanPlaceholders(final String template, final Set<String> explicitOut)
    {
        final Matcher matcher = PLACEHOLDER_PATTERN.matcher(template);
        while (matcher.find())
        {
            final String key = matcher.group(1);
            if (key != null && !key.isBlank())
            {
                explicitOut.add(key);
            }
        }
    }
}
