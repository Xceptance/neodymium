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
package org.neodymium.ai.model;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.aeonbits.owner.Accessible;
import org.neodymium.util.Neodymium;

/**
 * Layered data holder providing clean static/dynamic variables separation,
 * snapshot mapping, and sensitive value guarding.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public final class SessionData
{
    /**
     * Represents a single variable entry holding a value and sensitivity flag.
     *
     * @param value the raw object value of the variable
     * @param sensitive true if the value is sensitive (e.g. credentials) and must be masked, false otherwise
     */
    public static record DataEntry(Object value, boolean sensitive) {}

    /**
     * The immutable static dataset injected at session startup (defensively copied).
     */
    private final Map<String, DataEntry> staticData;

    /**
     * The mutable dynamic data layer for storing extracted variables and runtime parameters.
     */
    private final Map<String, DataEntry> dynamicData = new ConcurrentHashMap<>();
    
    /**
     * History mapping step index to a snapshot copy of the dynamic data at the start of that step.
     */
    private final Map<Integer, Map<String, DataEntry>> dynamicHistory = new ConcurrentHashMap<>();

    /**
     * Tracks variable names explicitly captured via {@code STORE} / {@code store} during execution
     * so prompts and sanitizers distinguish runtime-captured variables from static dataset rows.
     */
    private final Set<String> storedVariableNames = ConcurrentHashMap.newKeySet();

    /**
     * Tracks variable names programmatically seeded at runtime via {@link #set(String, Object)} or
     * {@link #putRuntime(String, Object, boolean)} (distinct from YAML dataset rows and framework properties).
     */
    private final Set<String> runtimeVariableNames = ConcurrentHashMap.newKeySet();

    /**
     * History mapping step index to a snapshot copy of {@link #storedVariableNames} at the start of that step.
     */
    private final Map<Integer, Set<String>> storedHistory = new ConcurrentHashMap<>();

    /**
     * History mapping step index to a snapshot copy of {@link #runtimeVariableNames} at the start of that step.
     */
    private final Map<Integer, Set<String>> runtimeHistory = new ConcurrentHashMap<>();

    /**
     * Tracks sensitive fallback keys (from Neodymium test data, JVM system properties, or Neodymium configuration)
     * actually resolved via {@link #getEntry(String)} during this session so their exact referenced key names
     * remain visible to sanitizers while still resolving live values dynamically.
     */
    private final Set<String> resolvedSensitiveFallbackKeys = ConcurrentHashMap.newKeySet();

    private static final Set<String> NON_SECRET_LEAF_WORDS = Set.of(
        "amount", "chars", "length", "count", "limit", "budget",
        "timeout", "duration", "interval", "threshold", "enabled", "disabled", "policy", "tokens"
    );

    private static final String[] IGNORED_SYSTEM_PROPERTY_PREFIXES = {
        "java.", "sun.", "jdk.", "user.", "os.", "file.", "path.", "line.", "awt."
    };

    private static final int MIN_AMBIENT_SECRET_LENGTH = 4;

    /**
     * Constructs a default empty SessionData instance.
     */
    public SessionData()
    {
        this(Collections.emptyMap());
    }

    /**
     * Constructs a SessionData instance with a static dataset.
     * The input map is defensively copied and wrapped as unmodifiable.
     *
     * @param staticData the static dataset parameter map
     */
    public SessionData(final Map<String, DataEntry> staticData)
    {
        this.staticData = staticData != null ? Collections.unmodifiableMap(new HashMap<>(staticData)) : Collections.emptyMap();
    }

    /**
     * Sets a non-sensitive variable in the dynamic dataset and marks non-framework keys as
     * programmatically available runtime variables for prompt visibility and natural-language matching.
     *
     * @param key the variable key name
     * @param value the variable object value
     */
    public void set(final String key, final Object value)
    {
        putRuntime(key, value, false);
    }

    /**
     * Puts a variable into the mutable dynamic data layer.
     *
     * @param key the variable key name
     * @param value the variable object value
     * @param sensitive true if the value is sensitive (e.g. password) and must be masked, false otherwise
     */
    public void putDynamic(final String key, final Object value, final boolean sensitive)
    {
        this.dynamicData.put(key, new DataEntry(value, sensitive));
    }

    /**
     * Stores a variable programmatically seeded via Java/session APIs ({@link #set(String, Object)} or
     * {@code AiSession.setData}) and marks non-framework keys as runtime-available variables.
     *
     * @param key the variable key name
     * @param value the variable object value
     * @param sensitive true if the value is sensitive and must be masked, false otherwise
     */
    public void putRuntime(final String key, final Object value, final boolean sensitive)
    {
        putDynamic(key, value, sensitive);
        if (!isFrameworkConfigKey(key))
        {
            this.runtimeVariableNames.add(key.trim());
        }
    }

    /**
     * Loads a YAML dataset row variable into the dynamic layer while keeping it strictly isolated
     * from runtime/stored variable promotion (it becomes visible only when a step references {@code ${key}}).
     *
     * @param key the dataset column key
     * @param value the column value
     * @param sensitive true if the column value is sensitive
     */
    public void putDatasetVariable(final String key, final Object value, final boolean sensitive)
    {
        putDynamic(key, value, sensitive);
        if (key != null && !key.isBlank())
        {
            final String trimmed = key.trim();
            this.runtimeVariableNames.remove(trimmed);
            this.storedVariableNames.remove(trimmed);
        }
    }

    /**
     * Stores a variable explicitly captured at runtime (e.g. via {@code STORE} / {@code store})
     * in the dynamic data layer and marks it as a tracked stored variable.
     *
     * @param key the variable key name
     * @param value the captured variable value
     * @param sensitive true if the value is sensitive and must be masked, false otherwise
     */
    public void putStored(final String key, final Object value, final boolean sensitive)
    {
        putDynamic(key, value, sensitive);
        markStored(key);
    }

    /**
     * Marks an existing variable name as explicitly captured via {@code STORE} / {@code store}
     * during this session.
     *
     * @param key the variable key name
     */
    public void markStored(final String key)
    {
        if (key != null && !key.isBlank())
        {
            final String trimmed = key.trim();
            this.storedVariableNames.add(trimmed);
            this.runtimeVariableNames.add(trimmed);
        }
    }

    /**
     * Returns an unmodifiable snapshot of variable names explicitly captured via {@code STORE} / {@code store}.
     *
     * @return unmodifiable set of tracked stored variable names
     */
    public Set<String> getStoredVariableNames()
    {
        return Collections.unmodifiableSet(new LinkedHashSet<>(this.storedVariableNames));
    }

    /**
     * Returns an unmodifiable snapshot of all runtime-eligible variable names (explicitly stored via
     * {@code STORE}/{@code store} or programmatically set via {@link #set(String, Object)} /
     * {@link #putRuntime(String, Object, boolean)}), excluding YAML dataset columns and framework properties.
     *
     * @return unmodifiable set of runtime-eligible variable names
     */
    public Set<String> getRuntimeVariableNames()
    {
        final Set<String> combined = new LinkedHashSet<>(this.storedVariableNames);
        combined.addAll(this.runtimeVariableNames);
        return Collections.unmodifiableSet(combined);
    }

    /**
     * Checks whether the given key was explicitly captured via {@code STORE} / {@code store}.
     *
     * @param key the variable key name
     * @return true if tracked as a stored variable, false otherwise
     */
    public boolean isStoredVariable(final String key)
    {
        return key != null && this.storedVariableNames.contains(key);
    }

    /**
     * Checks whether the given key is a stored or programmatically set runtime variable
     * (distinct from YAML dataset columns and framework properties).
     *
     * @param key the variable key name
     * @return true if tracked as a stored or runtime variable, false otherwise
     */
    public boolean isRuntimeVariable(final String key)
    {
        return key != null && (this.storedVariableNames.contains(key) || this.runtimeVariableNames.contains(key));
    }

    /**
     * Checks whether the given variable key is directly sensitive or transitively references
     * at least one sensitive variable via {@code ${...}} placeholders inside its raw value.
     *
     * @param key the variable key name
     * @return {@code true} if directly or transitively sensitive, {@code false} otherwise
     */
    public boolean isTransitivelySensitive(final String key)
    {
        return isTransitivelySensitive(key, new HashSet<>(), 0, new AtomicReference<>());
    }

    private boolean isTransitivelySensitive(
            final String key,
            final Set<String> activeStack,
            final int depth,
            final AtomicReference<Map<String, String>> rawSensitiveCache)
    {
        if (key == null || key.isBlank() || depth > 10 || !activeStack.add(key))
        {
            return false;
        }
        try
        {
            final DataEntry entry = getEntry(key);
            if (entry != null && entry.sensitive())
            {
                return true;
            }
            Map<String, String> rawSensitive = rawSensitiveCache.get();
            if (rawSensitive == null)
            {
                rawSensitive = getRawSensitiveData();
                rawSensitiveCache.set(rawSensitive);
            }
            if (rawSensitive != null && rawSensitive.containsKey(key))
            {
                return true;
            }
            if (entry != null && entry.value() instanceof final String rawStr && rawStr.contains("${"))
            {
                for (final String refKey : extractVariableNames(rawStr))
                {
                    if (isTransitivelySensitive(refKey, activeStack, depth + 1, rawSensitiveCache))
                    {
                        return true;
                    }
                }
            }
            return false;
        }
        finally
        {
            activeStack.remove(key);
        }
    }

    private static boolean isFrameworkConfigKey(final String key)
    {
        if (key == null || key.isBlank())
        {
            return true;
        }
        final String trimmed = key.trim();
        return trimmed.startsWith("_")
            || trimmed.startsWith("neodymium.")
            || trimmed.startsWith("aura.")
            || trimmed.startsWith("webdriver.")
            || trimmed.startsWith("java.");
    }

    /**
     * Returns the variable entry for a key strictly from the dynamic data layer,
     * checking exact key match, nested dot-path navigation, and case-insensitive match
     * without falling back to {@link Neodymium#getData()}, static data,
     * system properties, or framework configuration.
     *
     * @param key the variable key name
     * @return the dynamic {@link DataEntry} associated with the key, or null if absent
     */
    public DataEntry getDynamicEntry(final String key)
    {
        return findEntryInLayer(this.dynamicData, key);
    }

    /**
     * Returns the variable entry for a key strictly from the static dataset layer,
     * checking exact key match, nested dot-path navigation, and case-insensitive match
     * without falling back to dynamic data, {@link Neodymium#getData()},
     * system properties, or framework configuration.
     *
     * @param key the variable key name
     * @return the static {@link DataEntry} associated with the key, or null if absent
     */
    public DataEntry getStaticEntry(final String key)
    {
        return findEntryInLayer(this.staticData, key);
    }

    /**
     * Returns an unmodifiable view of all entries in the dynamic data layer.
     *
     * @return unmodifiable map of dynamic {@link DataEntry} objects keyed by variable name
     */
    public Map<String, DataEntry> getDynamicEntries()
    {
        return Collections.unmodifiableMap(this.dynamicData);
    }

    /**
     * Returns an unmodifiable view of all entries in the static dataset layer.
     *
     * @return unmodifiable map of static {@link DataEntry} objects keyed by variable name
     */
    public Map<String, DataEntry> getStaticEntries()
    {
        return this.staticData;
    }

    /**
     * Returns the variable entry for a key. Checks the dynamic layer first,
     * falling back to the static layer.
     *
     * @param key the variable key name
     * @return the DataEntry associated with the key, or null
     */
    public DataEntry getEntry(final String key)
    {
        if (key == null)
        {
            return null;
        }

        // 1. Resolve from dynamic data first
        final DataEntry dynamicEntry = getDynamicEntry(key);
        if (dynamicEntry != null)
        {
            return dynamicEntry;
        }

        // 2. Check Neodymium test data properties (runtime code overrides via Neodymium.getData().put)
        final DataEntry staticEntry = getStaticEntry(key);
        final boolean staticSensitive = staticEntry != null && staticEntry.sensitive();
        final String neoProp = lookupNeodymiumDataOverride(key);
        if (neoProp != null)
        {
            if (staticEntry != null && !(staticEntry.value() instanceof String)
                && neoProp.equals(String.valueOf(staticEntry.value())))
            {
                // Fall through to rich object in staticData below
            }
            else
            {
                final boolean sensitive = staticSensitive || isSensitivePropertyEntry(key, neoProp);
                if (sensitive && !staticSensitive)
                {
                    this.resolvedSensitiveFallbackKeys.add(key);
                }
                return new DataEntry(neoProp, sensitive);
            }
        }

        // 3. Fallback to static data (from external data file)
        if (staticEntry != null)
        {
            return staticEntry;
        }

        // 4. Fallback to System properties
        final String sysProp = System.getProperty(key);
        if (sysProp != null)
        {
            final boolean sensitive = isSensitivePropertyEntry(key, sysProp);
            if (sensitive)
            {
                this.resolvedSensitiveFallbackKeys.add(key);
            }
            return new DataEntry(sysProp, sensitive);
        }
        // 5. Fallback to Neodymium configuration properties
        try
        {
            final String configProp = Neodymium.configuration().getProperty(key);
            if (configProp != null)
            {
                final boolean sensitive = isSensitivePropertyEntry(key, configProp);
                if (sensitive)
                {
                    this.resolvedSensitiveFallbackKeys.add(key);
                }
                return new DataEntry(configProp, sensitive);
            }
        }
        catch (final Throwable t)
        {
            // ignore
        }
        return null;
    }

    /**
     * Returns the raw un-resolved value for a variable key without placeholder substitution.
     * Checks the dynamic layer first, falling back to the static layer.
     *
     * @param key the variable key name
     * @return the raw object value, or null
     */
    public Object getRaw(final String key)
    {
        final DataEntry entry = getEntry(key);
        return entry != null ? entry.value() : null;
    }

    /**
     * Returns the value for a variable key, resolving any variable placeholders leniently.
     * Checks the dynamic layer first, falling back to the static layer.
     *
     * @param key the variable key name
     * @return the resolved object value, or null
     */
    public Object get(final String key)
    {
        return get(key, false);
    }

    /**
     * Returns the value for a variable key, resolving any variable placeholders.
     * Checks the dynamic layer first, falling back to the static layer.
     *
     * @param key the variable key name
     * @param strict if true, throws {@link UnresolvableVariableException} when a placeholder cannot be resolved;
     *               if false, leaves unresolvable placeholders intact
     * @return the resolved object value, or null
     */
    public Object get(final String key, final boolean strict)
    {
        final Object raw = getRaw(key);
        if (raw instanceof String str && str.contains("${"))
        {
            return strict ? resolveVariables(str) : resolveAvailableVariables(str);
        }
        return raw;
    }

    /**
     * Captures a snapshot of the dynamic data at the start of a step.
     *
     * @param stepIndex the index of the playbook step
     */
    public void captureSnapshot(final int stepIndex)
    {
        this.dynamicHistory.put(stepIndex, new HashMap<>(this.dynamicData));
        this.storedHistory.put(stepIndex, new HashSet<>(this.storedVariableNames));
        this.runtimeHistory.put(stepIndex, new HashSet<>(this.runtimeVariableNames));
    }

    /**
     * Rolls back the dynamic data state to a previous step,
     * discarding any dynamic changes made after that step started.
     *
     * @param stepIndex the target playbook step index to rollback to
     */
    public void rollbackToStep(final int stepIndex)
    {
        final Map<String, DataEntry> snapshot = this.dynamicHistory.get(stepIndex);
        if (snapshot != null)
        {
            this.dynamicData.clear();
            this.dynamicData.putAll(snapshot);
        }

        final Set<String> storedSnapshot = this.storedHistory.get(stepIndex);
        if (storedSnapshot != null)
        {
            this.storedVariableNames.clear();
            this.storedVariableNames.addAll(storedSnapshot);
        }

        final Set<String> runtimeSnapshot = this.runtimeHistory.get(stepIndex);
        if (runtimeSnapshot != null)
        {
            this.runtimeVariableNames.clear();
            this.runtimeVariableNames.addAll(runtimeSnapshot);
        }

        // Remove history for steps after the rollback target
        this.dynamicHistory.keySet().removeIf(idx -> idx > stepIndex);
        this.storedHistory.keySet().removeIf(idx -> idx > stepIndex);
        this.runtimeHistory.keySet().removeIf(idx -> idx > stepIndex);
    }

    /**
     * Returns a merged map of static and dynamic entries with raw unmasked values.
     *
     * @return the raw data map
     */
    public Map<String, Object> getAllRawDataMap()
    {
        final Map<String, Object> merged = new HashMap<>();
        this.staticData.forEach((k, v) -> merged.put(k, v.value()));
        this.dynamicData.forEach((k, v) -> merged.put(k, v.value()));
        return merged;
    }

    /**
     * Returns a copy of the merged static and dynamic data map,
     * masking any sensitive values before they are sent to the LLM.
     *
     * @return the guarded data map containing masked values
     */
    public Map<String, Object> getGuardedDataMap()
    {
        final Map<String, Object> merged = new HashMap<>();
        
        // Merge static and dynamic data maps
        final Map<String, DataEntry> allData = new HashMap<>(this.staticData);
        allData.putAll(this.dynamicData);
        
        for (final Map.Entry<String, DataEntry> entry : allData.entrySet())
        {
            if (entry.getValue().sensitive())
            {
                merged.put(entry.getKey(), "[SENSITIVE_VALUE]");
            }
            else
            {
                merged.put(entry.getKey(), entry.getValue().value());
            }
        }
        return merged;
    }

    /**
     * Determines whether a variable or configuration property key represents a sensitive secret
     * (such as a password, API key, auth token, secret, private key, or explicitly sensitive field),
     * while excluding non-secret tuning/policy settings (such as password generator character counts
     * or LLM token budgets).
     *
     * @param key the variable or property key name
     * @return true if the key denotes a sensitive credential/secret, false otherwise
     */
    public static boolean isSensitiveKey(final String key)
    {
        if (key == null || key.isBlank())
        {
            return false;
        }
        final String trimmedKey = key.trim();
        final String lower = trimmedKey.toLowerCase(Locale.ROOT);
        if (lower.contains("datautils.password.")
            || lower.contains("testdata.password.")
            || lower.contains("tokenbudget")
            || lower.contains("token_budget")
            || lower.contains("token-budget")
            || lower.contains("tokenlimit")
            || lower.contains("tokencount"))
        {
            return false;
        }

        final int lastDot = trimmedKey.lastIndexOf('.');
        final String rawLeaf = lastDot >= 0 ? trimmedKey.substring(lastDot + 1) : trimmedKey;
        final String leafLower = rawLeaf.toLowerCase(Locale.ROOT);
        if (leafLower.endsWith("tokens"))
        {
            return false;
        }
        final String lastWord = extractLastWord(rawLeaf);
        if (NON_SECRET_LEAF_WORDS.contains(lastWord))
        {
            return false;
        }

        if (lower.contains("password")
            || lower.contains("passwd")
            || lower.contains("passphrase")
            || lower.contains("secret")
            || lower.contains("private")
            || lower.contains("sensitive")
            || lower.contains("apikey")
            || lower.contains("api_key")
            || lower.contains("api-key")
            || lower.contains("api.key"))
        {
            return true;
        }

        return containsSingularTokenTerm(lower);
    }

    /**
     * Determines whether a configuration, system, or YAML property key-value pair represents an actual
     * sensitive secret, rejecting blank values, boolean flag literals ({@code true}/{@code false}),
     * and single unexpanded {@code ${...}} placeholder templates.
     *
     * @param key the property key name
     * @param value the property value
     * @return true if the entry is a non-blank, non-boolean, resolved sensitive property
     */
    public static boolean isSensitivePropertyEntry(final String key, final String value)
    {
        if (value == null || value.isBlank() || !isSensitiveKey(key))
        {
            return false;
        }
        final String trimmed = value.trim();
        if ("true".equalsIgnoreCase(trimmed) || "false".equalsIgnoreCase(trimmed))
        {
            return false;
        }
        if (trimmed.startsWith("${") && trimmed.endsWith("}") && trimmed.indexOf('}') == trimmed.length() - 1)
        {
            return false;
        }
        return true;
    }

    /**
     * Extracts the last word of a property leaf segment using {@code _}, {@code -}, and camelCase boundaries,
     * lowercased in {@link Locale#ROOT}. Prevents substring suffix collisions such as {@code "account"} or
     * {@code "discount"} matching {@code "count"}.
     */
    private static String extractLastWord(final String rawLeaf)
    {
        int end = rawLeaf.length();
        while (end > 0 && (rawLeaf.charAt(end - 1) == '_' || rawLeaf.charAt(end - 1) == '-'))
        {
            end--;
        }
        if (end == 0)
        {
            return "";
        }

        int start = end - 1;
        while (start > 0)
        {
            final char current = rawLeaf.charAt(start);
            final char prev = rawLeaf.charAt(start - 1);
            if (prev == '_' || prev == '-')
            {
                break;
            }
            if (Character.isUpperCase(current))
            {
                if (Character.isLowerCase(prev))
                {
                    break;
                }
                if (start + 1 < end && Character.isLowerCase(rawLeaf.charAt(start + 1)) && Character.isUpperCase(prev))
                {
                    break;
                }
            }
            start--;
        }
        return rawLeaf.substring(start, end).toLowerCase(Locale.ROOT);
    }

    private static boolean containsSingularTokenTerm(final String lowerKey)
    {
        int idx = lowerKey.indexOf("token");
        while (idx >= 0)
        {
            final int afterEnd = idx + "token".length();
            if (afterEnd >= lowerKey.length() || lowerKey.charAt(afterEnd) != 's')
            {
                return true;
            }
            idx = lowerKey.indexOf("token", afterEnd);
        }
        return false;
    }

    private static boolean isIgnoredSystemProperty(final String key)
    {
        if (key == null)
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

    private static boolean isEligibleAmbientSensitiveProperty(final String key, final String value)
    {
        return isSensitivePropertyEntry(key, value) && value.trim().length() >= MIN_AMBIENT_SECRET_LENGTH;
    }

    private String lookupLiveFallbackValue(final String key)
    {
        final String neoProp = lookupNeodymiumDataOverride(key);
        if (neoProp != null)
        {
            return neoProp;
        }
        final String sysProp = System.getProperty(key);
        if (sysProp != null)
        {
            return sysProp;
        }
        try
        {
            return Neodymium.configuration().getProperty(key);
        }
        catch (final Throwable ignored)
        {
            return null;
        }
    }

    private String resolveSensitivePlaceholderValue(final String value)
    {
        if (value != null && value.contains("${"))
        {
            return resolveAvailableVariables(value);
        }
        return value;
    }

    /**
     * Retrieves a map containing all raw sensitive variables and their actual secret values.
     * Collects explicit dynamic/static sensitive variables first, followed by referenced fallback keys
     * and ambient sensitive JVM system / Neodymium configuration properties (skipping ambient duplicates
     * whose values are already mapped by higher-priority explicit variables).
     * Used strictly by sanitizers to identify and mask secrets in outbound payloads.
     *
     * @return the map of raw secret values mapped to their variable keys
     */
    public Map<String, String> getRawSensitiveData()
    {
        final Map<String, String> sensitiveMap = new LinkedHashMap<>();
        final Set<String> knownSecrets = new HashSet<>();

        // 1. Explicit dynamic sensitive entries (highest priority)
        final Map<String, String> dynamicSensitive = new LinkedHashMap<>();
        for (final Map.Entry<String, DataEntry> entry : this.dynamicData.entrySet())
        {
            if (entry.getValue() != null && entry.getValue().sensitive() && entry.getValue().value() != null)
            {
                flattenObject(entry.getKey(), entry.getValue().value(), dynamicSensitive);
            }
        }
        for (final Map.Entry<String, String> entry : dynamicSensitive.entrySet())
        {
            final String resolvedVal = resolveSensitivePlaceholderValue(entry.getValue());
            if (resolvedVal != null && !resolvedVal.isEmpty())
            {
                sensitiveMap.put(entry.getKey(), resolvedVal);
                knownSecrets.add(resolvedVal);
            }
        }

        // 2. Explicit static sensitive entries (with runtime Neodymium.getData() overrides)
        final Map<String, String> staticSensitive = new LinkedHashMap<>();
        for (final Map.Entry<String, DataEntry> entry : this.staticData.entrySet())
        {
            if (entry.getValue() != null && entry.getValue().sensitive() && entry.getValue().value() != null)
            {
                flattenObject(entry.getKey(), entry.getValue().value(), staticSensitive);
            }
        }
        for (final Map.Entry<String, String> entry : staticSensitive.entrySet())
        {
            final String neoOverride = lookupNeodymiumDataOverride(entry.getKey());
            final String rawVal = neoOverride != null ? neoOverride : entry.getValue();
            final String resolvedVal = resolveSensitivePlaceholderValue(rawVal);
            if (resolvedVal != null && !resolvedVal.isEmpty() && !sensitiveMap.containsKey(entry.getKey()))
            {
                sensitiveMap.put(entry.getKey(), resolvedVal);
                knownSecrets.add(resolvedVal);
            }
        }

        // 3. Sensitive fallback keys explicitly resolved via getEntry(key) during this session
        for (final String key : this.resolvedSensitiveFallbackKeys)
        {
            if (sensitiveMap.containsKey(key))
            {
                continue;
            }
            final String liveVal = lookupLiveFallbackValue(key);
            if (isSensitivePropertyEntry(key, liveVal))
            {
                final String resolvedVal = resolveSensitivePlaceholderValue(liveVal);
                if (resolvedVal != null && !resolvedVal.isBlank() && !knownSecrets.contains(resolvedVal))
                {
                    sensitiveMap.put(key, resolvedVal);
                    knownSecrets.add(resolvedVal);
                }
            }
        }

        // 4. Runtime Neodymium.getData() sensitive entries not already declared in staticData
        try
        {
            if (Neodymium.getData() != null)
            {
                for (final Map.Entry<String, String> entry : Neodymium.getData().entrySet())
                {
                    final String key = entry.getKey();
                    final String val = entry.getValue();
                    if (!sensitiveMap.containsKey(key) && isSensitivePropertyEntry(key, val))
                    {
                        final String resolvedVal = resolveSensitivePlaceholderValue(val);
                        if (resolvedVal != null && !resolvedVal.isBlank() && !knownSecrets.contains(resolvedVal))
                        {
                            sensitiveMap.put(key, resolvedVal);
                            knownSecrets.add(resolvedVal);
                        }
                    }
                }
            }
        }
        catch (final Throwable ignored)
        {
        }

        // 5. Ambient sensitive JVM system properties
        try
        {
            final Properties sysProps = System.getProperties();
            if (sysProps != null)
            {
                for (final String key : sysProps.stringPropertyNames())
                {
                    if (sensitiveMap.containsKey(key) || isIgnoredSystemProperty(key))
                    {
                        continue;
                    }
                    final String val = sysProps.getProperty(key);
                    if (isEligibleAmbientSensitiveProperty(key, val) && !knownSecrets.contains(val))
                    {
                        sensitiveMap.put(key, val);
                        knownSecrets.add(val);
                    }
                }
            }
        }
        catch (final Throwable ignored)
        {
        }

        // 6. Ambient sensitive Neodymium configuration properties (excluding unreferenced raw OS env vars)
        try
        {
            if (Neodymium.configuration() instanceof Accessible acc)
            {
                final Map<String, String> env = System.getenv();
                for (final String propName : acc.propertyNames())
                {
                    if (sensitiveMap.containsKey(propName) || isIgnoredSystemProperty(propName))
                    {
                        continue;
                    }
                    if (!propName.contains(".") && env.containsKey(propName) && System.getProperty(propName) == null)
                    {
                        continue;
                    }
                    final String val = acc.getProperty(propName, null);
                    if (isEligibleAmbientSensitiveProperty(propName, val) && !knownSecrets.contains(val))
                    {
                        sensitiveMap.put(propName, val);
                        knownSecrets.add(val);
                    }
                }
            }
        }
        catch (final Throwable ignored)
        {
        }

        return sensitiveMap;
    }

    /**
     * Resolves a key against a single dataset layer using exact, nested dot-path, and case-insensitive matching.
     *
     * @param layer the dataset layer map to search
     * @param key the variable key name
     * @return the matching {@link DataEntry}, or null if absent
     */
    private DataEntry findEntryInLayer(final Map<String, DataEntry> layer, final String key)
    {
        if (key == null || layer == null || layer.isEmpty())
        {
            return null;
        }
        final DataEntry exact = layer.get(key);
        if (exact != null)
        {
            return exact;
        }
        final DataEntry nested = resolveNestedPath(layer, key);
        if (nested != null)
        {
            return nested;
        }
        for (final Map.Entry<String, DataEntry> entry : layer.entrySet())
        {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(key))
            {
                return entry.getValue();
            }
        }
        return null;
    }

    /**
     * Looks up a runtime test-data override from either the {@code org.neodymium} or legacy
     * {@code com.xceptance.neodymium} thread-local {@code Neodymium.getData()} store.
     *
     * @param key the variable key name
     * @return the override string value, or null if not present
     */
    private static String lookupNeodymiumDataOverride(final String key)
    {
        try
        {
            if (Neodymium.getData() != null && Neodymium.getData().exists(key))
            {
                final String neoProp = Neodymium.getData().asString(key);
                if (neoProp != null)
                {
                    return neoProp;
                }
            }
        }
        catch (final Throwable ignored)
        {
        }
        try
        {
            if (com.xceptance.neodymium.util.Neodymium.getData() != null
                && com.xceptance.neodymium.util.Neodymium.getData().exists(key))
            {
                final String neoProp = com.xceptance.neodymium.util.Neodymium.getData().asString(key);
                if (neoProp != null)
                {
                    return neoProp;
                }
            }
        }
        catch (final Throwable ignored)
        {
        }
        return null;
    }

    private static final Pattern VARIABLE_PATTERN = Pattern.compile("\\$\\{([^}]+)\\}");

    /**
     * Resolves variable placeholders in the format "${variableName}" in a template string
     * using the values stored in this SessionData container. Supports nested resolution.
     * Throws {@link UnresolvableVariableException} if any placeholder cannot be resolved.
     *
     * @param template the template string containing placeholders
     * @return the resolved string with placeholders replaced by actual values
     * @throws UnresolvableVariableException if any placeholder cannot be resolved
     */
    public String resolveVariables(final String template)
    {
        return resolveVariables(template, 0, true, false);
    }

    /**
     * Leniently resolves all currently available variable placeholders in the format "${variableName}"
     * in a template string. Any unresolvable placeholders (e.g. dynamic variables to be captured later)
     * are left intact without throwing an exception. Supports nested resolution of available variables.
     *
     * @param template the template string containing placeholders
     * @return the partially resolved string with known placeholders replaced and unknown ones intact
     */
    public String resolveAvailableVariables(final String template)
    {
        return resolveVariables(template, 0, false, false);
    }

    /**
     * Resolves non-sensitive variable placeholders in the format "${variableName}" in a template string
     * while leaving sensitive placeholders unexpanded. Supports nested resolution.
     * Throws {@link UnresolvableVariableException} if any placeholder is missing or null.
     *
     * @param template the template string containing placeholders
     * @return the resolved string with non-sensitive placeholders replaced and sensitive placeholders intact
     * @throws UnresolvableVariableException if any placeholder cannot be resolved
     */
    public String resolveNonSensitiveVariables(final String template)
    {
        return resolveVariables(template, 0, true, true);
    }

    /**
     * Leniently resolves currently available non-sensitive variable placeholders in the format "${variableName}"
     * in a template string while leaving sensitive and unresolvable placeholders intact.
     *
     * @param template the template string containing placeholders
     * @return the partially resolved string with available non-sensitive placeholders replaced
     */
    public String resolveAvailableNonSensitiveVariables(final String template)
    {
        return resolveVariables(template, 0, false, true);
    }

    private String resolveVariables(final String template, final int depth, final boolean strict, final boolean skipSensitive)
    {
        if (depth > 10)
        {
            if (strict)
            {
                throw new IllegalStateException("Circular variable reference or recursion depth limit (10) exceeded in template: " + template);
            }
            return template;
        }
        if (template == null || template.isEmpty())
        {
            return template;
        }

        final Matcher matcher = VARIABLE_PATTERN.matcher(template);
        final StringBuilder sb = new StringBuilder();
        int lastEnd = 0;
        boolean replaced = false;

        while (matcher.find())
        {
            sb.append(template, lastEnd, matcher.start());
            final String placeholderKey = matcher.group(1);
            final DataEntry entry = this.getEntry(placeholderKey);
            final Object value = entry != null ? entry.value() : null;
            if (value == null)
            {
                if (strict)
                {
                    throw new UnresolvableVariableException(placeholderKey, template);
                }
                else
                {
                    sb.append(matcher.group(0));
                }
            }
            else if (skipSensitive && entry.sensitive())
            {
                // Preserve sensitive placeholders verbatim and avoid setting replaced=true so mixed templates terminate.
                sb.append(matcher.group(0));
            }
            else
            {
                sb.append(value);
                replaced = true;
            }
            lastEnd = matcher.end();
        }
        sb.append(template.substring(lastEnd));

        final String result = sb.toString();
        if (replaced && result.contains("${"))
        {
            return resolveVariables(result, depth + 1, strict, skipSensitive);
        }
        return result;
    }

    /**
     * Extracts all variable placeholder keys present in the given template string.
     *
     * @param template the template string possibly containing ${var} placeholders
     * @return the set of variable placeholder names found in the template
     */
    public Set<String> extractVariableNames(final String template)
    {
        if (template == null || template.isEmpty())
        {
            return Collections.emptySet();
        }
        final Set<String> names = new LinkedHashSet<>();
        final Matcher matcher = VARIABLE_PATTERN.matcher(template);
        while (matcher.find())
        {
            names.add(matcher.group(1));
        }
        return names;
    }

    /**
     * Resolves and extracts the key-value mappings for all placeholders present in the given template string.
     *
     * @param template the template string
     * @return map of placeholder key to resolved string value for all placeholders in the template
     */
    public Map<String, String> getVariablesUsedIn(final String template)
    {
        if (template == null || template.isEmpty())
        {
            return Collections.emptyMap();
        }
        final Set<String> keys = extractVariableNames(template);
        if (keys.isEmpty())
        {
            return Collections.emptyMap();
        }
        final Map<String, String> used = new LinkedHashMap<>();
        for (final String key : keys)
        {
            final Object val = this.get(key);
            if (val != null)
            {
                used.put(key, String.valueOf(val));
            }
        }
        return used;
    }

    /**
     * Returns a map containing all raw variables (static and dynamic) and their current values.
     * Used for sanitizing and parameterizing executed actions.
     *
     * @return the map of variable values mapped to their keys
     */
    public Map<String, String> getAllVariables()
    {
        final Map<String, String> varMap = new HashMap<>();
        
        // 1. Neodymium configuration properties
        try
        {
            if (org.neodymium.util.Neodymium.configuration() instanceof Accessible acc)
            {
                for (final String propName : acc.propertyNames())
                {
                    final String val = acc.getProperty(propName, null);
                    if (val != null && !val.isEmpty())
                    {
                        varMap.put(propName, val);
                    }
                }
            }
        }
        catch (final Throwable ignored)
        {
        }

        // 2. Neodymium test data properties
        try
        {
            if (org.neodymium.util.Neodymium.getData() != null)
            {
                for (final Map.Entry<String, String> entry : org.neodymium.util.Neodymium.getData().entrySet())
                {
                    if (entry.getValue() != null)
                    {
                        varMap.put(entry.getKey(), entry.getValue());
                    }
                }
            }
        }
        catch (final Throwable ignored)
        {
        }

        // 3. System properties
        try
        {
            final Properties sysProps = System.getProperties();
            if (sysProps != null)
            {
                for (final String key : sysProps.stringPropertyNames())
                {
                    final String val = sysProps.getProperty(key);
                    if (val != null && !key.startsWith("java.") && !key.startsWith("sun.") && !key.startsWith("user.") && !key.startsWith("path.") && !key.startsWith("file.") && !key.startsWith("line."))
                    {
                        varMap.put(key, val);
                    }
                }
            }
        }
        catch (final Throwable ignored)
        {
        }

        // 4. Static dataset layer
        for (final Map.Entry<String, DataEntry> entry : this.staticData.entrySet())
        {
            if (entry.getValue() != null && entry.getValue().value() != null)
            {
                flattenObject(entry.getKey(), entry.getValue().value(), varMap);
            }
        }
        
        // 5. Dynamic data layer
        for (final Map.Entry<String, DataEntry> entry : this.dynamicData.entrySet())
        {
            if (entry.getValue() != null && entry.getValue().value() != null)
            {
                flattenObject(entry.getKey(), entry.getValue().value(), varMap);
            }
        }

        // Recursively resolve nested variable placeholders in varMap values
        for (int pass = 0; pass < 5; pass++)
        {
            boolean changed = false;
            for (final Map.Entry<String, String> entry : new HashMap<>(varMap).entrySet())
            {
                final String val = entry.getValue();
                if (val != null && val.contains("${"))
                {
                    final String resolved = resolveAvailableVariables(val);
                    if (!val.equals(resolved))
                    {
                        varMap.put(entry.getKey(), resolved);
                        changed = true;
                    }
                }
            }
            if (!changed)
            {
                break;
            }
        }
        
        return varMap;
    }

    /**
     * Returns a map containing only the local static dataset variables and Neodymium test data.
     *
     * @return map of local dataset variable keys and string values
     */
    public Map<String, String> getStaticDataVariables()
    {
        final Map<String, String> map = new HashMap<>();

        for (final Map.Entry<String, DataEntry> entry : this.staticData.entrySet())
        {
            if (entry.getValue() != null && entry.getValue().value() != null)
            {
                flattenObject(entry.getKey(), entry.getValue().value(), map);
            }
        }

        try
        {
            if (Neodymium.getData() != null)
            {
                for (final Map.Entry<String, String> entry : Neodymium.getData().entrySet())
                {
                    if (entry.getValue() != null)
                    {
                        map.put(entry.getKey(), entry.getValue());
                    }
                }
            }
        }
        catch (final Throwable ignored)
        {
        }

        for (final Map.Entry<String, DataEntry> entry : this.dynamicData.entrySet())
        {
            if (entry.getValue() != null && entry.getValue().value() != null && map.containsKey(entry.getKey()))
            {
                flattenObject(entry.getKey(), entry.getValue().value(), map);
            }
        }
        return map;
    }

    /**
     * Resolves a dot-delimited property path against a dataset layer.
     *
     * @param layer the data layer map
     * @param key the dot-delimited property key
     * @return the resolved DataEntry, or null if unresolvable
     */
    private DataEntry resolveNestedPath(final Map<String, DataEntry> layer, final String key)
    {
        if (layer == null || key == null || !key.contains(".") || key.endsWith("."))
        {
            return null;
        }

        final int firstDot = key.indexOf('.');
        final String rootKey = key.substring(0, firstDot);
        final String remainingPath = key.substring(firstDot + 1);

        final DataEntry rootEntry = layer.get(rootKey);
        if (rootEntry == null || rootEntry.value() == null)
        {
            return null;
        }

        final Object leafValue = navigatePath(rootEntry.value(), remainingPath);
        if (leafValue != null)
        {
            return new DataEntry(leafValue, rootEntry.sensitive());
        }
        return null;
    }

    /**
     * Traverses a nested object or Map structure following a dot-delimited path.
     *
     * @param current the current object in the navigation hierarchy
     * @param path the remaining dot-delimited path
     * @return the leaf object value, or null if path segment is not found
     */
    private Object navigatePath(final Object current, final String path)
    {
        if (current == null || path == null || path.isEmpty())
        {
            return current;
        }

        final int dotIdx = path.indexOf('.');
        final String currentSegment = dotIdx == -1 ? path : path.substring(0, dotIdx);
        final String nextPath = dotIdx == -1 ? null : path.substring(dotIdx + 1);

        if (current instanceof Map<?, ?> map)
        {
            Object nextVal = map.get(currentSegment);
            if (nextVal == null)
            {
                for (final Map.Entry<?, ?> entry : map.entrySet())
                {
                    if (String.valueOf(entry.getKey()).equalsIgnoreCase(currentSegment))
                    {
                        nextVal = entry.getValue();
                        break;
                    }
                }
            }
            if (nextVal != null)
            {
                return nextPath == null ? nextVal : navigatePath(nextVal, nextPath);
            }
        }
        return null;
    }

    /**
     * Recursively flattens nested maps into dot-separated string key-value pairs.
     *
     * @param prefix current property path prefix
     * @param value object value to flatten
     * @param outMap target map receiving flattened key-value entries
     */
    private void flattenObject(final String prefix, final Object value, final Map<String, String> outMap)
    {
        if (value == null)
        {
            return;
        }
        if (value instanceof Map<?, ?> map)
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
}
