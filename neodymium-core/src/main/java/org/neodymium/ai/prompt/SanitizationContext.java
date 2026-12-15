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
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.model.SessionData.DataEntry;
import org.neodymium.util.Neodymium;

/**
 * Immutable step-scoped variable prioritization and safety context shared by
 * {@link DefaultActionSanitizer}, {@link LlmSanitizerHelper}, and
 * {@code ToolCallPlaceholderGuard}.
 * <p>
 * Restricts action/recording auto-parameterization strictly to variables referenced by the
 * active {@link PlaybookStep} hierarchy (Tier 0/1 template placeholders and Tier 2 tracked
 * {@code STORE} variables named in the step), while isolating unreferenced sensitive variables
 * (Tier 3) for defense-in-depth scrubbing and redaction without scraping global datasets,
 * framework configuration, or OS environment variables.
 * </p>
 *
 * @author AI-generated: Claude Opus 4.6
 * @author Xceptance GmbH 2026
 */
public final class SanitizationContext
{
    /** Tier for contiguous multi-placeholder template expressions (e.g. {@code ${verla.url}/verla-${quality}/index.html}). */
    public static final int TIER_COMPOSITE_TEMPLATE = 0;

    /** Tier for explicit {@code ${var}} placeholders referenced in the active step template(s). */
    public static final int TIER_EXPLICIT_TEMPLATE = 1;

    /** Tier for tracked {@code STORE} variables explicitly named in the active step instruction (or sensitive in legacy unscoped mode). */
    public static final int TIER_STORED_NAMED = 2;

    /** Tier for unreferenced sensitive variables (defense-in-depth whole-value scrub / prose redaction only). */
    public static final int TIER_UNREFERENCED_SENSITIVE = 3;

    /** Tier for general dataset/system properties used only in legacy unscoped mode. */
    public static final int TIER_UNSCOPED_GENERAL = 4;

    private static final Pattern VARIABLE_PATTERN = Pattern.compile("\\$\\{([^}]+)\\}");
    private static final Pattern HINT_BLOCK_PATTERN = Pattern.compile("(?i)\\(\\s*hint\\s*:\\s*([^)]+)\\)");
    private static final Set<String> IGNORED_SYSTEM_PROPERTY_PREFIXES = Set.of(
        "neodymium.", "aura.", "webdriver.", "java.", "sun.", "jdk.", "user.", "os.", "path.", "file.", "line.", "awt."
    );

    /**
     * A prioritized replacement candidate inside a {@link SanitizationContext}.
     *
     * @param key primary variable name, or {@code null} for Tier 0 composite expressions
     * @param replacement placeholder text to insert (e.g. {@code "${searchTerm}"})
     * @param rawValue resolved literal text to match
     * @param tier priority tier ({@code 0..4})
     * @param templateOrder first-appearance index in template ({@code Integer.MAX_VALUE} if not from template)
     * @param sensitive true if any underlying variable is sensitive
     * @param inHint true if referenced inside a {@code (hint: ...)} block
     * @param allowMidWord true if the step template itself places the placeholder adjacent to alphanumeric characters
     * @param compositeKeys all variable keys contributing to this candidate
     */
    public record SanitizationCandidate(
        String key,
        String replacement,
        String rawValue,
        int tier,
        int templateOrder,
        boolean sensitive,
        boolean inHint,
        boolean allowMidWord,
        Set<String> compositeKeys
    )
    {
    }

    private final SessionData sessionData;
    private final boolean stepScoped;
    private final List<SanitizationCandidate> candidates;
    private final Map<String, Integer> occurrenceBudget;
    private final Set<String> allowlistedVariables;
    private final Set<String> hintReferencedVariables;
    private final Set<String> midWordAllowedVariables;
    private final Set<String> verbatimQuotedLiterals;
    private final List<String> rawTemplates;
    private final Set<String> referencedSensitiveKeys;

    private SanitizationContext(
            final SessionData sessionData,
            final boolean stepScoped,
            final List<SanitizationCandidate> candidates,
            final Map<String, Integer> occurrenceBudget,
            final Set<String> allowlistedVariables,
            final Set<String> hintReferencedVariables,
            final Set<String> midWordAllowedVariables,
            final Set<String> verbatimQuotedLiterals,
            final List<String> rawTemplates,
            final Set<String> referencedSensitiveKeys)
    {
        this.sessionData = sessionData;
        this.stepScoped = stepScoped;
        this.candidates = Collections.unmodifiableList(candidates);
        this.occurrenceBudget = Collections.unmodifiableMap(occurrenceBudget);
        this.allowlistedVariables = Collections.unmodifiableSet(allowlistedVariables);
        this.hintReferencedVariables = Collections.unmodifiableSet(hintReferencedVariables);
        this.midWordAllowedVariables = Collections.unmodifiableSet(midWordAllowedVariables);
        this.verbatimQuotedLiterals = Collections.unmodifiableSet(verbatimQuotedLiterals);
        this.rawTemplates = Collections.unmodifiableList(rawTemplates);
        this.referencedSensitiveKeys = Collections.unmodifiableSet(referencedSensitiveKeys);
    }

    /**
     * Builds a strictly step-scoped {@link SanitizationContext} from the active {@link PlaybookStep}
     * hierarchy (ancestors, step, and sub-steps) and {@link SessionData}.
     * Falls back to {@link #unscoped(SessionData)} when {@code step} is {@code null}.
     *
     * @param step active playbook step, or {@code null}
     * @param data active session data, or {@code null}
     * @return immutable step-scoped sanitization context
     */
    public static SanitizationContext forStep(final PlaybookStep step, final SessionData data)
    {
        if (step == null)
        {
            return unscoped(data);
        }

        final List<String> rawTemplates = new ArrayList<>();
        collectStepTemplates(step, rawTemplates);

        return buildContext(data, true, rawTemplates);
    }

    /**
     * Builds a legacy unscoped {@link SanitizationContext} for callers without a {@link PlaybookStep}.
     * Still enforces field/syntax awareness and alphanumeric boundaries while excluding
     * {@code Neodymium.configuration()} and OS environment variables by default.
     *
     * @param data session data, or {@code null}
     * @return immutable unscoped sanitization context
     */
    public static SanitizationContext unscoped(final SessionData data)
    {
        return unscoped(data, null);
    }

    /**
     * Builds a legacy unscoped {@link SanitizationContext}, optionally incorporating explicit
     * template placeholders from {@code actionStepInstruction}.
     *
     * @param data session data, or {@code null}
     * @param actionStepInstruction optional step instruction attached to an {@code Action}
     * @return immutable unscoped sanitization context
     */
    public static SanitizationContext unscoped(final SessionData data, final String actionStepInstruction)
    {
        final List<String> rawTemplates = new ArrayList<>();
        if (actionStepInstruction != null && !actionStepInstruction.isBlank())
        {
            rawTemplates.add(actionStepInstruction);
        }
        return buildContext(data, false, rawTemplates);
    }

    private static SanitizationContext buildContext(
            final SessionData data,
            final boolean stepScoped,
            final List<String> rawTemplates)
    {
        final Map<String, String> rawSensitiveMap = data != null ? data.getRawSensitiveData() : Collections.emptyMap();
        final Map<String, Integer> occurrenceBudget = new LinkedHashMap<>();
        final Map<String, Integer> templateOrderMap = new LinkedHashMap<>();
        final Set<String> allowlistedVars = new LinkedHashSet<>();
        final Set<String> hintReferencedVars = new LinkedHashSet<>();
        final Set<String> midWordAllowedVars = new LinkedHashSet<>();
        final Set<String> verbatimQuotedLiterals = new LinkedHashSet<>();
        final Set<String> referencedSensitiveKeys = new LinkedHashSet<>();
        final List<SanitizationCandidate> candidates = new ArrayList<>();
        final Set<String> coveredExplicitKeys = new LinkedHashSet<>();
        final Set<String> seenCompositeTokens = new LinkedHashSet<>();

        for (final String template : rawTemplates)
        {
            extractVerbatimQuotedLiterals(template, verbatimQuotedLiterals);
            extractHintVariables(template, hintReferencedVars);
        }

        int nextOrder = 0;
        for (final String template : rawTemplates)
        {
            if (template == null || template.isEmpty())
            {
                continue;
            }
            final Matcher matcher = VARIABLE_PATTERN.matcher(template);
            while (matcher.find())
            {
                final String key = matcher.group(1);
                if (key == null || key.isEmpty())
                {
                    continue;
                }
                occurrenceBudget.merge(key, 1, Integer::sum);
                allowlistedVars.add(key);
                if (!templateOrderMap.containsKey(key))
                {
                    templateOrderMap.put(key, nextOrder++);
                }
                if (isAdjacentAlphanumeric(template, matcher.start(), matcher.end()))
                {
                    midWordAllowedVars.add(key);
                }
            }

            extractCompositeCandidates(
                template,
                data,
                rawSensitiveMap,
                templateOrderMap,
                hintReferencedVars,
                seenCompositeTokens,
                candidates
            );
        }

        // Tier 1: Explicit ${key} placeholders from step template(s)
        for (final Map.Entry<String, Integer> orderEntry : templateOrderMap.entrySet())
        {
            final String key = orderEntry.getKey();
            coveredExplicitKeys.add(key);
            if (data == null)
            {
                continue;
            }
            final DataEntry entry = data.getEntry(key);
            final boolean isSensitive = (entry != null && entry.sensitive()) || rawSensitiveMap.containsKey(key);
            if (isSensitive)
            {
                referencedSensitiveKeys.add(key);
            }
            final Object valObj = data.get(key);
            final String resolvedVal = valObj != null ? String.valueOf(valObj) : null;
            if (resolvedVal != null && !resolvedVal.isEmpty())
            {
                candidates.add(new SanitizationCandidate(
                    key,
                    "${" + key + "}",
                    resolvedVal,
                    TIER_EXPLICIT_TEMPLATE,
                    orderEntry.getValue(),
                    isSensitive,
                    hintReferencedVars.contains(key),
                    midWordAllowedVars.contains(key),
                    Set.of(key)
                ));
            }
        }

        // Tier 2 (step-scoped): Tracked STORE & programmatic runtime variables (excludes YAML dataset rows)
        if (data != null)
        {
            final List<String> runtimeKeys = new ArrayList<>(data.getRuntimeVariableNames());
            Collections.sort(runtimeKeys);
            for (final String runtimeKey : runtimeKeys)
            {
                allowlistedVars.add(runtimeKey);
                final DataEntry entry = data.getEntry(runtimeKey);
                final boolean isSensitive = (entry != null && entry.sensitive()) || rawSensitiveMap.containsKey(runtimeKey);
                if (coveredExplicitKeys.contains(runtimeKey))
                {
                    continue;
                }
                if (isNamedAsWordInTemplates(runtimeKey, rawTemplates))
                {
                    if (isSensitive)
                    {
                        referencedSensitiveKeys.add(runtimeKey);
                    }
                    final Object valObj = data.get(runtimeKey);
                    final String resolvedVal = valObj != null ? String.valueOf(valObj) : null;
                    if (resolvedVal != null && !resolvedVal.isEmpty())
                    {
                        coveredExplicitKeys.add(runtimeKey);
                        candidates.add(new SanitizationCandidate(
                            runtimeKey,
                            "${" + runtimeKey + "}",
                            resolvedVal,
                            TIER_STORED_NAMED,
                            Integer.MAX_VALUE,
                            isSensitive,
                            false,
                            false,
                            Set.of(runtimeKey)
                        ));
                    }
                }
            }
        }

        if (stepScoped)
        {
            // Tier 3 (step-scoped): Unreferenced sensitive defense-in-depth only
            for (final Map.Entry<String, String> entry : rawSensitiveMap.entrySet())
            {
                final String key = entry.getKey();
                final String secretVal = entry.getValue();
                if (key == null || secretVal == null || secretVal.isEmpty() || coveredExplicitKeys.contains(key))
                {
                    continue;
                }
                candidates.add(new SanitizationCandidate(
                    key,
                    "${" + key + "}",
                    secretVal,
                    TIER_UNREFERENCED_SENSITIVE,
                    Integer.MAX_VALUE,
                    true,
                    false,
                    false,
                    Set.of(key)
                ));
            }
        }
        else if (data != null)
        {
            populateUnscopedCandidates(data, rawSensitiveMap, coveredExplicitKeys, candidates);
        }

        candidates.sort(
            Comparator.comparingInt(SanitizationCandidate::tier)
                .thenComparingInt(c -> -c.rawValue().length())
                .thenComparingInt(SanitizationCandidate::templateOrder)
                .thenComparing(c -> c.key() != null ? c.key() : c.replacement())
        );

        return new SanitizationContext(
            data,
            stepScoped,
            candidates,
            occurrenceBudget,
            allowlistedVars,
            hintReferencedVars,
            midWordAllowedVars,
            verbatimQuotedLiterals,
            rawTemplates,
            referencedSensitiveKeys
        );
    }

    private static void populateUnscopedCandidates(
            final SessionData data,
            final Map<String, String> rawSensitiveMap,
            final Set<String> coveredKeys,
            final List<SanitizationCandidate> candidates)
    {
        // Sensitive keys in legacy unscoped mode (Tier 2)
        for (final Map.Entry<String, String> entry : rawSensitiveMap.entrySet())
        {
            final String key = entry.getKey();
            final String secretVal = entry.getValue();
            if (key == null || secretVal == null || secretVal.isEmpty() || coveredKeys.contains(key))
            {
                continue;
            }
            coveredKeys.add(key);
            candidates.add(new SanitizationCandidate(
                key,
                "${" + key + "}",
                secretVal,
                TIER_STORED_NAMED,
                Integer.MAX_VALUE,
                true,
                false,
                false,
                Set.of(key)
            ));
        }

        // Explicit dataset variables + Neodymium.getData() + eligible custom JVM properties (excluding Neodymium.configuration() and OS env)
        final Map<String, String> generalVars = new LinkedHashMap<>();
        try
        {
            final Properties sysProps = System.getProperties();
            if (sysProps != null)
            {
                for (final String key : sysProps.stringPropertyNames())
                {
                    if (!isIgnoredSystemProperty(key))
                    {
                        final String val = sysProps.getProperty(key);
                        if (val != null && !val.isEmpty())
                        {
                            generalVars.put(key, val);
                        }
                    }
                }
            }
        }
        catch (final Throwable ignored)
        {
        }

        try
        {
            if (Neodymium.getData() != null)
            {
                for (final Map.Entry<String, String> entry : Neodymium.getData().entrySet())
                {
                    if (entry.getKey() != null && entry.getValue() != null && !entry.getValue().isEmpty())
                    {
                        generalVars.put(entry.getKey(), entry.getValue());
                    }
                }
            }
        }
        catch (final Throwable ignored)
        {
        }

        for (final Map.Entry<String, DataEntry> entry : data.getStaticEntries().entrySet())
        {
            if (entry.getValue() != null && entry.getValue().value() != null)
            {
                flattenObject(entry.getKey(), entry.getValue().value(), generalVars);
            }
        }
        for (final Map.Entry<String, DataEntry> entry : data.getDynamicEntries().entrySet())
        {
            if (entry.getValue() != null && entry.getValue().value() != null)
            {
                flattenObject(entry.getKey(), entry.getValue().value(), generalVars);
            }
        }

        // Resolve nested variable placeholders (e.g. email = "john.doe.us.${random}@example.com")
        for (int pass = 0; pass < 5; pass++)
        {
            boolean changed = false;
            for (final Map.Entry<String, String> entry : new HashMap<>(generalVars).entrySet())
            {
                final String val = entry.getValue();
                if (val != null && val.contains("${"))
                {
                    final String resolved = data.resolveAvailableVariables(val);
                    if (!val.equals(resolved))
                    {
                        generalVars.put(entry.getKey(), resolved);
                        changed = true;
                    }
                }
            }
            if (!changed)
            {
                break;
            }
        }

        for (final Map.Entry<String, String> entry : generalVars.entrySet())
        {
            final String key = entry.getKey();
            final String val = entry.getValue();
            if (key == null || val == null || val.isEmpty() || coveredKeys.contains(key))
            {
                continue;
            }
            final DataEntry dataEntry = data.getEntry(key);
            final boolean isSensitive = (dataEntry != null && dataEntry.sensitive()) || rawSensitiveMap.containsKey(key);
            candidates.add(new SanitizationCandidate(
                key,
                "${" + key + "}",
                val,
                isSensitive ? TIER_STORED_NAMED : TIER_UNSCOPED_GENERAL,
                Integer.MAX_VALUE,
                isSensitive,
                false,
                false,
                Set.of(key)
            ));
        }
    }

    private static void collectStepTemplates(
            final PlaybookStep step,
            final List<String> rawTemplates)
    {
        // Collect ancestor parent chain from root down to direct parent
        final List<PlaybookStep> ancestors = new ArrayList<>();
        PlaybookStep parent = step.getParent();
        while (parent != null)
        {
            ancestors.add(parent);
            parent = parent.getParent();
        }
        Collections.reverse(ancestors);
        for (final PlaybookStep ancestor : ancestors)
        {
            addNodeTemplates(ancestor, rawTemplates);
        }

        addNodeTemplates(step, rawTemplates);
        collectSubStepTemplates(step, rawTemplates);
    }

    private static void collectSubStepTemplates(
            final PlaybookStep step,
            final List<String> rawTemplates)
    {
        if (!step.hasSubSteps())
        {
            return;
        }
        for (final PlaybookStep sub : step.getSubSteps())
        {
            if (sub == null)
            {
                continue;
            }
            addNodeTemplates(sub, rawTemplates);
            collectSubStepTemplates(sub, rawTemplates);
        }
    }

    /**
     * Checks whether {@code node} is a compound parent container carrying only the synthetic
     * {@code "Substeps begining with ..."} summary generated by {@code YamlPlaybookParser} for
     * {@code ->-} blocks without an explicit comment/scoping instruction.
     *
     * @param node playbook step node to inspect
     * @return {@code true} if {@code node} has sub-steps and carries a synthetic container title
     */
    public static boolean isSyntheticSubstepsParentTitle(final PlaybookStep node)
    {
        if (node == null || !node.hasSubSteps())
        {
            return false;
        }
        final String raw = node.getRawInstruction();
        final String primary = (raw != null && !raw.isBlank()) ? raw : node.getInstruction();
        if (primary == null)
        {
            return false;
        }
        final String trimmedLower = primary.trim().toLowerCase(Locale.ROOT);
        return trimmedLower.equals("substeps begining with")
            || trimmedLower.equals("substeps beginning with")
            || trimmedLower.startsWith("substeps begining with ")
            || trimmedLower.startsWith("substeps beginning with ");
    }

    private static void addNodeTemplates(
            final PlaybookStep node,
            final List<String> rawTemplates)
    {
        if (isSyntheticSubstepsParentTitle(node))
        {
            return;
        }
        final String raw = node.getRawInstruction();
        final String instr = node.getInstruction();
        final String primary = (raw != null && !raw.isBlank()) ? raw : instr;
        if (primary != null && !primary.isBlank())
        {
            rawTemplates.add(primary);
        }
    }

    /**
     * Checks whether a single-placeholder token carries non-trivial literal context (such as a URL,
     * query parameter, path segment, or prefixed identifier) rather than being a bare placeholder.
     */
    private static boolean isAnchoredSinglePlaceholderToken(final String token, final String key)
    {
        if (token == null || key == null)
        {
            return false;
        }
        final String barePlaceholder = "${" + key + "}";
        if (token.equals(barePlaceholder))
        {
            return false;
        }
        final String staticLiteral = token.replace(barePlaceholder, "");
        for (int idx = 0; idx < staticLiteral.length(); idx++)
        {
            if (Character.isLetterOrDigit(staticLiteral.charAt(idx)))
            {
                return true;
            }
        }
        return false;
    }

    private static void extractCompositeCandidates(
            final String template,
            final SessionData data,
            final Map<String, String> rawSensitiveMap,
            final Map<String, Integer> templateOrderMap,
            final Set<String> hintReferencedVars,
            final Set<String> seenCompositeTokens,
            final List<SanitizationCandidate> candidates)
    {
        if (data == null || !template.contains("${"))
        {
            return;
        }
        int i = 0;
        final int len = template.length();
        while (i < len)
        {
            if (isTokenDelimiter(template.charAt(i)))
            {
                i++;
                continue;
            }
            final int start = i;
            while (i < len && !isTokenDelimiter(template.charAt(i)))
            {
                if (template.startsWith("${", i))
                {
                    final int closeIdx = template.indexOf('}', i + 2);
                    if (closeIdx >= 0)
                    {
                        i = closeIdx + 1;
                        continue;
                    }
                }
                i++;
            }
            String token = template.substring(start, i);
            while (!token.isEmpty() && !token.endsWith("}") && isTrailingSentencePunctuation(token.charAt(token.length() - 1)))
            {
                token = token.substring(0, token.length() - 1);
            }
            if (!token.contains("${") || !seenCompositeTokens.add(token))
            {
                continue;
            }

            final Set<String> keys = new LinkedHashSet<>();
            final Matcher m = VARIABLE_PATTERN.matcher(token);
            int count = 0;
            while (m.find())
            {
                count++;
                keys.add(m.group(1));
            }
            if (count == 0)
            {
                continue;
            }
            if (count == 1 && !isAnchoredSinglePlaceholderToken(token, keys.iterator().next()))
            {
                continue;
            }

            boolean allResolvable = true;
            boolean anySensitive = false;
            boolean anyInHint = false;
            int minOrder = Integer.MAX_VALUE;
            for (final String k : keys)
            {
                final Object val = data.get(k);
                if (val == null || String.valueOf(val).isEmpty())
                {
                    allResolvable = false;
                    break;
                }
                final DataEntry entry = data.getEntry(k);
                if ((entry != null && entry.sensitive()) || rawSensitiveMap.containsKey(k))
                {
                    anySensitive = true;
                }
                if (hintReferencedVars.contains(k))
                {
                    anyInHint = true;
                }
                final Integer order = templateOrderMap.get(k);
                if (order != null && order < minOrder)
                {
                    minOrder = order;
                }
            }
            if (!allResolvable)
            {
                continue;
            }

            final String resolvedToken = data.resolveAvailableVariables(token);
            if (count == 1 && !anySensitive && resolvedToken != null && resolvedToken.length() < 4)
            {
                continue;
            }
            if (resolvedToken != null && !resolvedToken.isEmpty() && !resolvedToken.equals(token) && !resolvedToken.contains("${"))
            {
                candidates.add(new SanitizationCandidate(
                    null,
                    token,
                    resolvedToken,
                    TIER_COMPOSITE_TEMPLATE,
                    minOrder,
                    anySensitive,
                    anyInHint,
                    false,
                    Collections.unmodifiableSet(keys)
                ));
            }
        }
    }

    private static boolean isTokenDelimiter(final char c)
    {
        return Character.isWhitespace(c) || c == '"' || c == '\'' || c == '<' || c == '>' || c == '(' || c == ')';
    }

    private static boolean isTrailingSentencePunctuation(final char c)
    {
        return c == '.' || c == ',' || c == ';' || c == '!' || c == '?';
    }

    private static void extractHintVariables(final String template, final Set<String> hintVarsOut)
    {
        if (template == null || !template.contains("${"))
        {
            return;
        }
        final Matcher hintMatcher = HINT_BLOCK_PATTERN.matcher(template);
        while (hintMatcher.find())
        {
            final Matcher varMatcher = VARIABLE_PATTERN.matcher(hintMatcher.group(1));
            while (varMatcher.find())
            {
                hintVarsOut.add(varMatcher.group(1));
            }
        }
    }

    private static void extractVerbatimQuotedLiterals(final String template, final Set<String> literalsOut)
    {
        if (template == null || template.isEmpty())
        {
            return;
        }
        int i = 0;
        final int len = template.length();
        while (i < len)
        {
            final char c = template.charAt(i);
            if (c == '"' || c == '\'')
            {
                if (c == '\'' && i > 0 && Character.isLetterOrDigit(template.charAt(i - 1)))
                {
                    i++;
                    continue;
                }
                final int closeIdx = findClosingTemplateQuote(template, i, c);
                if (closeIdx > i + 1)
                {
                    final String literal = template.substring(i + 1, closeIdx);
                    if (!literal.isEmpty() && !literal.contains("${"))
                    {
                        literalsOut.add(literal);
                    }
                    i = closeIdx + 1;
                    continue;
                }
            }
            i++;
        }
    }

    private static int findClosingTemplateQuote(final String text, final int openIdx, final char quote)
    {
        int i = openIdx + 1;
        final int len = text.length();
        while (i < len)
        {
            final char c = text.charAt(i);
            if (c == '\\' && i + 1 < len)
            {
                i += 2;
                continue;
            }
            if (c == quote)
            {
                if (quote == '\'' && i + 1 < len && Character.isLetterOrDigit(text.charAt(i + 1)))
                {
                    i++;
                    continue;
                }
                return i;
            }
            i++;
        }
        return -1;
    }

    private static boolean isAdjacentAlphanumeric(final String template, final int start, final int end)
    {
        final boolean leftAlnum = start > 0 && Character.isLetterOrDigit(template.charAt(start - 1));
        final boolean rightAlnum = end < template.length() && Character.isLetterOrDigit(template.charAt(end));
        return leftAlnum || rightAlnum;
    }

    private static boolean isNamedAsWordInTemplates(final String variableName, final List<String> templates)
    {
        if (variableName == null || variableName.isEmpty() || templates.isEmpty())
        {
            return false;
        }
        final Pattern wordPattern = Pattern.compile("(?<![\\p{L}\\p{N}_])" + Pattern.quote(variableName) + "(?![\\p{L}\\p{N}_])");
        for (final String template : templates)
        {
            if (template != null && wordPattern.matcher(template).find())
            {
                return true;
            }
        }
        return false;
    }

    private static boolean isIgnoredSystemProperty(final String key)
    {
        if (key == null || key.isEmpty())
        {
            return true;
        }
        final String lower = key.toLowerCase(Locale.ROOT);
        for (final String prefix : IGNORED_SYSTEM_PROPERTY_PREFIXES)
        {
            if (lower.startsWith(prefix))
            {
                return true;
            }
        }
        return false;
    }

    private static void flattenObject(final String prefix, final Object value, final Map<String, String> outMap)
    {
        if (value == null)
        {
            return;
        }
        if (value instanceof final Map<?, ?> map)
        {
            for (final Map.Entry<?, ?> entry : map.entrySet())
            {
                final String childKey = prefix.isEmpty() ? String.valueOf(entry.getKey()) : prefix + "." + entry.getKey();
                flattenObject(childKey, entry.getValue(), outMap);
            }
        }
        else
        {
            outMap.put(prefix, String.valueOf(value));
        }
    }

    /**
     * Returns the {@link SessionData} associated with this context.
     *
     * @return the session data, or {@code null}
     */
    public SessionData getSessionData()
    {
        return this.sessionData;
    }

    /**
     * Returns whether this context is strictly scoped to a {@link PlaybookStep}.
     *
     * @return {@code true} for step-scoped contexts, {@code false} for legacy unscoped mode
     */
    public boolean isStepScoped()
    {
        return this.stepScoped;
    }

    /**
     * Returns the prioritized, deterministically ordered replacement candidates.
     *
     * @return unmodifiable list of sanitization candidates
     */
    public List<SanitizationCandidate> getCandidates()
    {
        return this.candidates;
    }

    /**
     * Returns the occurrence budget map counting how many times each Tier 1 placeholder
     * appears in the active step template(s).
     *
     * @return unmodifiable map of variable name to occurrence count
     */
    public Map<String, Integer> getOccurrenceBudget()
    {
        return this.occurrenceBudget;
    }

    /**
     * Returns all variable names allowlisted for this step (Tier 1 template placeholders plus
     * tracked {@code STORE} variables).
     *
     * @return unmodifiable set of allowlisted variable names
     */
    public Set<String> getAllowlistedVariables()
    {
        return this.allowlistedVariables;
    }

    /**
     * Returns variable names referenced inside {@code (hint: ...)} blocks in this step.
     *
     * @return unmodifiable set of hint-referenced variable names
     */
    public Set<String> getHintReferencedVariables()
    {
        return this.hintReferencedVariables;
    }

    /**
     * Returns whether the given variable is referenced inside a {@code (hint: ...)} block.
     *
     * @param variableName variable key
     * @return {@code true} if referenced in a hint
     */
    public boolean isHintReferenced(final String variableName)
    {
        return variableName != null && this.hintReferencedVariables.contains(variableName);
    }

    /**
     * Returns whether the step template itself places {@code ${variableName}} adjacent to an alphanumeric character.
     *
     * @param variableName variable key
     * @return {@code true} if mid-word placement was authored in the template
     */
    public boolean isMidWordAllowed(final String variableName)
    {
        return variableName != null && this.midWordAllowedVariables.contains(variableName);
    }

    /**
     * Returns verbatim quoted string literals from the unexpanded step template(s)
     * that do not contain {@code ${...}} placeholders.
     *
     * @return unmodifiable set of verbatim quoted literals
     */
    public Set<String> getVerbatimQuotedLiterals()
    {
        return this.verbatimQuotedLiterals;
    }

    /**
     * Returns the set of sensitive variable keys explicitly referenced in this step template
     * or tracked via {@code STORE}.
     *
     * @return unmodifiable set of referenced sensitive keys
     */
    public Set<String> getReferencedSensitiveKeys()
    {
        return this.referencedSensitiveKeys;
    }

    /**
     * Checks whether {@code value} appears verbatim (outside {@code ${...}} placeholders, with
     * alphanumeric edge boundaries) inside any unexpanded step template.
     * Used to prevent unreferenced Tier 3 secrets from turning hardcoded YAML literals into
     * secret-deduction oracles.
     *
     * @param value candidate literal value
     * @return {@code true} if {@code value} is literally present in the unexpanded step template(s)
     */
    public boolean containsVerbatimInTemplates(final String value)
    {
        if (value == null || value.isEmpty() || this.rawTemplates.isEmpty())
        {
            return false;
        }
        for (final String template : this.rawTemplates)
        {
            if (template == null || template.isEmpty())
            {
                continue;
            }
            int i = 0;
            final int len = template.length();
            final int valLen = value.length();
            while (i < len)
            {
                if (template.startsWith("${", i))
                {
                    final int closeIdx = template.indexOf('}', i + 2);
                    if (closeIdx >= 0)
                    {
                        i = closeIdx + 1;
                        continue;
                    }
                }
                if (template.startsWith(value, i) && hasAlphanumericEdgeBoundaries(template, i, i + valLen))
                {
                    return true;
                }
                i++;
            }
        }
        return false;
    }

    /**
     * Checks whether a match span {@code [start, end)} in {@code text} satisfies alphanumeric
     * edge boundaries on alphanumeric ends of the matched substring.
     *
     * @param text full text being scanned
     * @param start inclusive match start
     * @param end exclusive match end
     * @return {@code true} if no alphanumeric character abuts an alphanumeric edge of the match
     */
    public static boolean hasAlphanumericEdgeBoundaries(final String text, final int start, final int end)
    {
        if (text == null || start < 0 || end <= start || end > text.length())
        {
            return false;
        }
        final boolean firstAlnum = Character.isLetterOrDigit(text.charAt(start));
        final boolean lastAlnum = Character.isLetterOrDigit(text.charAt(end - 1));
        if (firstAlnum && start > 0 && Character.isLetterOrDigit(text.charAt(start - 1)))
        {
            return false;
        }
        if (lastAlnum && end < text.length() && Character.isLetterOrDigit(text.charAt(end)))
        {
            return false;
        }
        return true;
    }
}
