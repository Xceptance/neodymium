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
package org.neodymium.ai.config;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import org.neodymium.ai.client.ReasoningEffort;
import org.neodymium.ai.client.ResponseSchema;
import org.neodymium.ai.model.ContextLevel;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.neodymium.util.Neodymium;
import org.neodymium.util.PropertiesUtil;

/**
 * Hierarchical configuration properties loader for Neodymium AI.
 * Resolves properties from system properties, environment variables,
 * and config properties files. Supports role-specific overrides.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public final class AiConfiguration
{
    /**
     * Standard CI environment variables checked to enforce non-interactive fail-fast execution.
     */
    private static final List<String> CI_ENVIRONMENT_VARIABLES = List.of("CI", "GITHUB_ACTIONS", "GITLAB_CI", "JENKINS_URL");

    /**
     * Thread-local re-entrancy guard preventing infinite recursion when resolving active session data entries.
     */
    private static final ThreadLocal<Boolean> RESOLVING_SESSION_DATA = new ThreadLocal<>();

    /**
     * Cached shared configuration instance.
     */
    private static volatile AiConfiguration instance;

    /**
     * Optional explicit config directory (e.g. from Aura Manager's {@code aura.workspace.root}).
     */
    private final Path configDirectory;

    /**
     * Map storing loaded hierarchical properties.
     */
    private final Properties properties = new Properties();

    /**
     * Environment variable lookup function, injectable for deterministic unit testing.
     */
    private final Function<String, String> envLookup;

    /**
     * Ensures the CI non-interactive override warning is logged at most once per configuration instance.
     */
    private final AtomicBoolean ciInteractiveOverrideLogged = new AtomicBoolean(false);

    /**
     * Gets the shared, cached AiConfiguration instance.
     *
     * @return the cached configuration instance
     */
    public static AiConfiguration getInstance()
    {
        AiConfiguration result = instance;
        if (result == null)
        {
            synchronized (AiConfiguration.class)
            {
                result = instance;
                if (result == null)
                {
                    instance = result = new AiConfiguration();
                }
            }
        }
        return result;
    }

    /**
     * Resets the cached AiConfiguration instance, forcing a re-read on next access.
     */
    public static void resetInstance()
    {
        synchronized (AiConfiguration.class)
        {
            instance = null;
        }
    }

    /**
     * Constructs a default configuration and loads properties hierarchically.
     */
    public AiConfiguration()
    {
        this(System::getenv, null);
    }

    /**
     * Constructs a configuration loading {@code config/*.properties} from an explicit workspace config directory.
     *
     * @param configDirectory target directory containing property files, or {@code null} for default relative resolution
     */
    public AiConfiguration(final Path configDirectory)
    {
        this(System::getenv, configDirectory);
    }

    /**
     * Constructs a configuration using a custom environment lookup function for CI environment detection
     * in deterministic unit tests.
     *
     * @param envLookup function resolving CI environment variable names to values
     */
    public AiConfiguration(final Function<String, String> envLookup)
    {
        this(envLookup, null);
    }

    /**
     * Constructs a configuration using a custom environment lookup function and optional config directory.
     *
     * @param envLookup       function resolving CI environment variable names to values
     * @param configDirectory target directory containing property files, or {@code null} for default relative resolution
     */
    public AiConfiguration(final Function<String, String> envLookup, final Path configDirectory)
    {
        this.envLookup = Objects.requireNonNull(envLookup, "envLookup must not be null");
        this.configDirectory = configDirectory != null ? configDirectory.toAbsolutePath().normalize() : null;
        loadHierarchicalProperties();
    }

    /**
     * Returns an unmodifiable snapshot of all loaded configuration property names and their resolved values,
     * including dynamic {@code neodymium.ai*} overrides from the active {@link ExecutionContext} session data
     * while masking sensitive session entries as {@code [SENSITIVE_VALUE]}.
     *
     * @return map of all loaded configuration property names and their resolved values
     */
    public Map<String, String> getAllProperties()
    {
        final Map<String, String> all = new HashMap<>();
        for (final String name : this.properties.stringPropertyNames())
        {
            all.put(name, isSensitiveInActiveSession(name) ? "[SENSITIVE_VALUE]" : getProperty(name, ""));
        }
        for (final String sysName : System.getProperties().stringPropertyNames())
        {
            if (sysName.startsWith("neodymium.ai"))
            {
                all.put(sysName, isSensitiveInActiveSession(sysName) ? "[SENSITIVE_VALUE]" : getProperty(sysName, ""));
            }
        }

        final Map<String, Boolean> dynamicAiKeys = new HashMap<>();
        final ExecutionContext activeContext = ExecutionContext.getActiveContext();
        if (activeContext != null && !Boolean.TRUE.equals(RESOLVING_SESSION_DATA.get()))
        {
            RESOLVING_SESSION_DATA.set(Boolean.TRUE);
            try
            {
                final SessionData sessionData = activeContext.getSessionData();
                if (sessionData != null)
                {
                    for (final Map.Entry<String, SessionData.DataEntry> entry : sessionData.getDynamicEntries().entrySet())
                    {
                        final String key = entry.getKey();
                        final SessionData.DataEntry dataEntry = entry.getValue();
                        if (key != null && key.toLowerCase(Locale.ROOT).startsWith("neodymium.ai") && dataEntry != null && dataEntry.value() != null)
                        {
                            dynamicAiKeys.put(key, dataEntry.sensitive());
                        }
                    }
                }
            }
            catch (final RuntimeException e)
            {
                LOG.debug("Failed to read dynamic SessionData entries for getAllProperties(): {}", e.getMessage());
            }
            finally
            {
                RESOLVING_SESSION_DATA.remove();
            }
        }

        for (final Map.Entry<String, Boolean> entry : dynamicAiKeys.entrySet())
        {
            final String key = entry.getKey();
            all.put(key, entry.getValue() ? "[SENSITIVE_VALUE]" : getProperty(key, ""));
        }

        return Collections.unmodifiableMap(all);
    }

    /**
     * Helper to load properties.
     */
    private void loadHierarchicalProperties()
    {
        // 1. Load from file: config/neodymium.properties (if exists)
        loadFromFile("config/neodymium.properties");
        // 2. Load from file: config/ai.properties (if exists)
        loadFromFile("config/ai.properties");
        // 3. Load from file: config/credentials.properties (if exists)
        loadFromFile("config/credentials.properties");
        // 4. Load from dev properties (if exists)
        loadFromFile("config/dev-neodymium.properties");
        
        // 5. Load temporary config file if specified
        final String tempFile = System.getProperty("neodymium.temporaryConfigFile");
        if (tempFile != null)
        {
            loadFromFile(tempFile);
        }

        // 6. Overlay with System Environment variables (matching naming mapping)
        System.getenv().forEach((key, val) -> {
            final String propKey = envToPropKey(key);
            if (propKey.startsWith("neodymium.ai"))
            {
                this.properties.setProperty(propKey, val);
            }
        });


    }

    /**
     * Maps an environment variable name to a lowercase dot-separated property key.
     *
     * @param envKey the environment variable key
     * @return the mapped dot-separated property key
     */
    private String envToPropKey(final String envKey)
    {
        return envKey.toLowerCase().replace('_', '.');
    }

    /**
     * Normalizes a property or environment key by converting to lowercase and stripping dots and underscores.
     *
     * @param key the key string
     * @return normalized alphanumeric key string
     */
    private static String normalizeKey(final String key)
    {
        if (key == null)
        {
            return "";
        }
        return key.toLowerCase().replace(".", "").replace("_", "");
    }

    private final Map<String, String> normalizedFileProps = new ConcurrentHashMap<>();

    private static final Logger LOG = LoggerFactory.getLogger(AiConfiguration.class);

    private void rebuildNormalizedCache()
    {
        this.normalizedFileProps.clear();
        for (final String propName : this.properties.stringPropertyNames())
        {
            this.normalizedFileProps.put(normalizeKey(propName), propName);
        }
    }

    /**
     * Loads properties from a file if it exists.
     *
     * @param filePath the file path to load properties from
     */
    private void loadFromFile(final String filePath)
    {
        File file;
        final Path overrideDir = this.configDirectory;
        if (overrideDir != null && filePath != null && filePath.startsWith("config/"))
        {
            file = overrideDir.resolve(filePath.substring("config/".length())).toFile();
        }
        else
        {
            file = new File(filePath);
            if (!file.exists())
            {
                final File parentFile = new File(".." + File.separator + filePath);
                if (parentFile.exists())
                {
                    file = parentFile;
                }
            }
        }
        if (file.exists() && file.isFile())
        {
            try (final InputStream in = new FileInputStream(file))
            {
                this.properties.load(in);
                rebuildNormalizedCache();
            }
            catch (final IOException e)
            {
                LOG.warn("⚠️ Failed to load configuration properties from file {}: {}", file.getAbsolutePath(), e.getMessage());
            }
        }
    }

    /**
     * Looks up a property value from the active {@link ExecutionContext}'s {@link SessionData},
     * reading strictly from either the dynamic layer or the static layer without triggering fallback
     * resolution. Guarded against re-entrant invocations.
     *
     * @param key the property key to look up
     * @param dynamicOnly {@code true} to query dynamic overrides, {@code false} to query static entries
     * @return the stringified value if present and non-null, or {@code null} otherwise
     */
    private String lookupActiveSessionValue(final String key, final boolean dynamicOnly)
    {
        if (key == null || Boolean.TRUE.equals(RESOLVING_SESSION_DATA.get()))
        {
            return null;
        }
        final ExecutionContext activeContext = ExecutionContext.getActiveContext();
        if (activeContext == null)
        {
            return null;
        }

        RESOLVING_SESSION_DATA.set(Boolean.TRUE);
        try
        {
            final SessionData sessionData = activeContext.getSessionData();
            if (sessionData == null)
            {
                return null;
            }
            final SessionData.DataEntry entry = dynamicOnly
                ? sessionData.getDynamicEntry(key)
                : sessionData.getStaticEntry(key);
            if (entry != null && entry.value() != null)
            {
                return String.valueOf(entry.value());
            }
        }
        catch (final RuntimeException e)
        {
            LOG.debug("Failed to look up active SessionData value for key '{}': {}", key, e.getMessage());
        }
        finally
        {
            RESOLVING_SESSION_DATA.remove();
        }
        return null;
    }

    /**
     * Checks whether the specified key is marked as sensitive in the active {@link ExecutionContext}'s
     * {@link SessionData} (dynamic layer takes precedence over static layer, falling through to the
     * static layer when a non-sensitive dynamic entry holds a {@code null} value).
     *
     * @param key the property key to check
     * @return {@code true} if an entry exists in active session data and is marked sensitive, {@code false} otherwise
     */
    private boolean isSensitiveInActiveSession(final String key)
    {
        if (key == null || Boolean.TRUE.equals(RESOLVING_SESSION_DATA.get()))
        {
            return false;
        }
        final ExecutionContext activeContext = ExecutionContext.getActiveContext();
        if (activeContext == null)
        {
            return false;
        }

        RESOLVING_SESSION_DATA.set(Boolean.TRUE);
        try
        {
            final SessionData sessionData = activeContext.getSessionData();
            if (sessionData == null)
            {
                return false;
            }
            final SessionData.DataEntry dynamicEntry = sessionData.getDynamicEntry(key);
            if (dynamicEntry != null && (dynamicEntry.sensitive() || dynamicEntry.value() != null))
            {
                return dynamicEntry.sensitive();
            }
            final SessionData.DataEntry staticEntry = sessionData.getStaticEntry(key);
            if (staticEntry != null)
            {
                return staticEntry.sensitive();
            }
        }
        catch (final RuntimeException e)
        {
            LOG.debug("Failed to check sensitivity in active SessionData for key '{}': {}", key, e.getMessage());
        }
        finally
        {
            RESOLVING_SESSION_DATA.remove();
        }
        return false;
    }

    /**
     * Overlays non-sensitive entries from either the static or dynamic layer of the active
     * {@link ExecutionContext}'s {@link SessionData} onto the placeholder substitution map,
     * guarded against re-entrant invocations.
     *
     * @param activeContext the active execution context, may be {@code null}
     * @param dynamicOnly {@code true} to read dynamic entries, {@code false} for static entries
     * @param target the target placeholder map
     */
    private static void overlayActiveSessionEntries(final ExecutionContext activeContext, final boolean dynamicOnly, final Map<String, String> target)
    {
        if (activeContext == null || Boolean.TRUE.equals(RESOLVING_SESSION_DATA.get()))
        {
            return;
        }
        RESOLVING_SESSION_DATA.set(Boolean.TRUE);
        try
        {
            final SessionData sessionData = activeContext.getSessionData();
            if (sessionData != null)
            {
                final Map<String, SessionData.DataEntry> entries = dynamicOnly
                    ? sessionData.getDynamicEntries()
                    : sessionData.getStaticEntries();
                overlayNonSensitiveEntries(entries, target);
            }
        }
        catch (final RuntimeException e)
        {
            LOG.debug("Failed to overlay active SessionData entries for placeholder resolution: {}", e.getMessage());
        }
        finally
        {
            RESOLVING_SESSION_DATA.remove();
        }
    }

    /**
     * Overlays non-sensitive {@link SessionData} entries onto the placeholder substitution map,
     * removing any shadowed keys that are explicitly marked sensitive in that layer.
     *
     * @param entries the session data layer entries
     * @param target the target placeholder map
     */
    private static void overlayNonSensitiveEntries(final Map<String, SessionData.DataEntry> entries, final Map<String, String> target)
    {
        if (entries == null || entries.isEmpty())
        {
            return;
        }
        for (final Map.Entry<String, SessionData.DataEntry> entry : entries.entrySet())
        {
            final String key = entry.getKey();
            final SessionData.DataEntry dataEntry = entry.getValue();
            if (key == null || dataEntry == null)
            {
                continue;
            }
            if (dataEntry.sensitive())
            {
                target.keySet().removeIf(k -> k != null && k.equalsIgnoreCase(key));
            }
            else if (dataEntry.value() != null)
            {
                target.put(key, String.valueOf(dataEntry.value()));
            }
        }
    }

    /**
     * Resolves property placeholders formatted as {@code ${VAR_NAME}} against System properties,
     * environment variables, loaded configuration properties, non-sensitive active {@link SessionData}
     * entries, and Neodymium data overrides using
     * {@link PropertiesUtil#substitutePropertyValue(String, Map, java.util.Set)}.
     *
     * @param value the raw property value
     * @return the resolved property value with placeholders replaced
     */
    private String resolvePlaceholders(final String value)
    {
        if (value == null || !value.contains("${"))
        {
            return value;
        }

        final Map<String, String> mergedMap = new HashMap<>();

        // 1. Base properties loaded from configuration files
        for (final String propName : this.properties.stringPropertyNames())
        {
            mergedMap.put(propName, this.properties.getProperty(propName));
        }

        // 2. System Environment variables
        System.getenv().forEach(mergedMap::put);

        // 3. System Properties
        System.getProperties().forEach((k, v) -> mergedMap.put(String.valueOf(k), String.valueOf(v)));

        // 4a. Non-sensitive static entries from active SessionData
        final ExecutionContext activeContext = ExecutionContext.getActiveContext();
        overlayActiveSessionEntries(activeContext, false, mergedMap);

        // 4b. Thread-local Neodymium data overrides (skip keys marked sensitive in active SessionData)
        try
        {
            Neodymium.getData().forEach((k, v) -> {
                if (v != null && !isSensitiveInActiveSession(k))
                {
                    mergedMap.put(k, String.valueOf(v));
                }
            });
        }
        catch (final Throwable ignored)
        {
        }

        // 4c. Non-sensitive dynamic entries from active SessionData
        overlayActiveSessionEntries(activeContext, true, mergedMap);

        return PropertiesUtil.substitutePropertyValue(value, mergedMap, new HashSet<>());
    }

    /**
     * Gets a configuration value by key, returning the default value if key is not found.
     * Resolves overrides in strict precedence order: active {@link ExecutionContext} dynamic
     * {@link SessionData} overrides, thread-local {@link Neodymium#getData()} overrides,
     * active {@link ExecutionContext} static {@link SessionData} entries, system properties
     * (exact and normalized), loaded configuration properties/environment variables, and finally
     * the provided default value.
     *
     * @param key the property key
     * @param defaultValue the default value fallback
     * @return the resolved property value
     */
    public String getProperty(final String key, final String defaultValue)
    {
        final String dynamicVal = lookupActiveSessionValue(key, true);
        if (dynamicVal != null)
        {
            return resolvePlaceholders(dynamicVal);
        }

        try
        {
            final Object threadVal = Neodymium.getData().get(key);
            if (threadVal != null)
            {
                return resolvePlaceholders(String.valueOf(threadVal));
            }
        }
        catch (final Throwable ignored)
        {
            // Fallback in case Neodymium class is not initialized or on classpath
        }

        final String staticVal = lookupActiveSessionValue(key, false);
        if (staticVal != null)
        {
            return resolvePlaceholders(staticVal);
        }

        final String sysProp = System.getProperty(key);
        if (sysProp != null)
        {
            return resolvePlaceholders(sysProp);
        }

        final String targetNormalized = normalizeKey(key);
        if (targetNormalized.startsWith("neodymiumai"))
        {
            for (final Map.Entry<Object, Object> sysEntry : System.getProperties().entrySet())
            {
                final String sysKey = String.valueOf(sysEntry.getKey());
                if (sysKey.startsWith("neodymium.ai") && normalizeKey(sysKey).equals(targetNormalized))
                {
                    return resolvePlaceholders(String.valueOf(sysEntry.getValue()));
                }
            }
        }

        final String exactValue = this.properties.getProperty(key);
        if (exactValue != null)
        {
            return resolvePlaceholders(exactValue);
        }

        final String cachedNormalizedName = this.normalizedFileProps.get(targetNormalized);
        if (cachedNormalizedName != null)
        {
            final String cachedVal = this.properties.getProperty(cachedNormalizedName);
            if (cachedVal != null)
            {
                return resolvePlaceholders(cachedVal);
            }
        }

        return resolvePlaceholders(defaultValue);
    }


    /**
     * Gets a configuration value as an integer.
     *
     * @param key the property key
     * @param defaultValue the default value fallback
     * @return the resolved integer value
     */
    public int getInt(final String key, final int defaultValue)
    {
        final String val = getProperty(key, null);
        if (val != null)
        {
            try
            {
                return Integer.parseInt(val.trim());
            }
            catch (final NumberFormatException e)
            {
                // Fallback
            }
        }
        return defaultValue;
    }

    /**
     * Retrieves a property as a long value, or returns the default value if missing/invalid.
     */
    public long getLong(final String key, final long defaultValue)
    {
        final String val = getProperty(key, null);
        if (val != null)
        {
            try
            {
                return Long.parseLong(val.trim());
            }
            catch (final NumberFormatException e)
            {
                // Fallback
            }
        }
        return defaultValue;
    }

    /**
     * Gets a configuration value as a double.
     *
     * @param key the property key
     * @param defaultValue the default value fallback
     * @return the resolved double value
     */
    public double getDouble(final String key, final double defaultValue)
    {
        final String val = getProperty(key, null);
        if (val == null)
        {
            return defaultValue;
        }
        try
        {
            return Double.parseDouble(val.trim());
        }
        catch (final NumberFormatException e)
        {
            return defaultValue;
        }
    }

    /**
     * Gets a configuration value as a boolean.
     *
     * @param key the property key
     * @param defaultValue the default value fallback
     * @return the resolved boolean value
     */
    public boolean getBoolean(final String key, final boolean defaultValue)
    {
        final String val = getProperty(key, null);
        if (val == null)
        {
            return defaultValue;
        }
        return Boolean.parseBoolean(val.trim());
    }

    /**
     * Resolves model name for a specific role, falling back to global default.
     *
     * @param role the execution role (e.g., "execution", "vision", "audit")
     * @return the resolved model name
     */
    public String getModel(final String role)
    {
        final String roleVal = resolveRoleProperty(role, "model");
        if (roleVal != null)
        {
            return roleVal;
        }
        final String globalModel = getProperty("neodymium.ai.model", null);
        return (globalModel != null && !globalModel.isBlank()) ? globalModel.trim() : "gemini-3.5-flash-lite";
    }

    /**
     * Resolves the default active AI model name for execution.
     *
     * @return the active AI model name
     */
    public String aiModel()
    {
        return getModel("execution");
    }

    /**
     * Resolves API key for a specific role, falling back to global default.
     *
     * @param role the execution role
     * @return the resolved API key
     */
    public String getApiKey(final String role)
    {
        final String roleVal = resolveRoleProperty(role, "apiKey");
        if (roleVal != null)
        {
            return roleVal;
        }
        return getProperty("neodymium.ai.apiKey", null);
    }

    /**
     * Resolves the per-request HTTP network timeout in seconds for a specific AI role, falling back to global default.
     * <p>
     * Note: This timeout governs individual, single-call HTTP network operations to the LLM backend (e.g. for one-shot
     * batch tasks like verification, linter, or assertion calls). It is distinct from {@link #getStepTimeoutSeconds()},
     * which defines the total multi-turn wall-clock timeout ceiling across all turns of an agent step.
     * </p>
     *
     * @param role the execution role (e.g., "execution", "judge", "linter", "verification")
     * @return the resolved per-request timeout in seconds (default: 180s for batch tasks, or role override)
     */
    public int getTimeoutSeconds(final String role)
    {
        final int roleVal = getInt("neodymium.ai." + role + ".timeoutSeconds", -1);
        if (roleVal != -1)
        {
            return roleVal;
        }
        return getInt("neodymium.ai.timeoutSeconds", 180);
    }

    /**
     * Resolves temperature for a specific role, falling back to global default.
     *
     * @param role the execution role
     * @return the resolved temperature
     */
    public double getTemperature(final String role)
    {
        final double roleVal = getDouble("neodymium.ai." + role + ".temperature", -1.0);
        if (roleVal >= 0.0)
        {
            return roleVal;
        }
        return getDouble("neodymium.ai.temperature", 0.0);
    }

    /**
     * Resolves the target directory for recorded companion playbook JSON files.
     *
     * @return the recording directory path, or {@code null} if default parent path should be used
     */
    public String playbookRecordingDirectory()
    {
        final String primary = getProperty("neodymium.ai.playbook.recordingDirectory", null);
        if (primary != null && !primary.trim().isEmpty())
        {
            return primary.trim();
        }
        final String fallback = getProperty("neodymium.ai.playbook.recordingDir", null);
        if (fallback != null && !fallback.trim().isEmpty())
        {
            return fallback.trim();
        }
        return null;
    }

    /**
     * Resolves provider identifier for a specific role, falling back to global default.
     *
     * @param role the execution role
     * @return the resolved provider name
     */
    public String getProvider(final String role)
    {
        final String roleVal = resolveRoleProperty(role, "provider");
        if (roleVal != null)
        {
            return roleVal;
        }
        if (!"global".equalsIgnoreCase(role))
        {
            final String globalRoleVal = resolveRoleProperty("global", "provider");
            if (globalRoleVal != null)
            {
                return globalRoleVal;
            }
        }
        final String globalProvider = getProperty("neodymium.ai.provider", null);
        return (globalProvider != null && !globalProvider.isBlank()) ? globalProvider.trim() : "gemini";
    }

    /**
     * Resolves an optional role-specific override property, checking {@code neodymium.ai.llm.<role>.<suffix>}
     * before {@code neodymium.ai.<role>.<suffix>} and ignoring blank values so empty overrides fall back cleanly.
     */
    private String resolveRoleProperty(final String role, final String suffix)
    {
        if (role == null || role.isBlank())
        {
            return null;
        }
        final String llmVal = getProperty("neodymium.ai.llm." + role + "." + suffix, null);
        if (llmVal != null && !llmVal.isBlank())
        {
            return llmVal.trim();
        }
        final String directVal = getProperty("neodymium.ai." + role + "." + suffix, null);
        if (directVal != null && !directVal.isBlank())
        {
            return directVal.trim();
        }
        return null;
    }

    /**
     * Checks if the element finder may search child iframes when a locator cannot be resolved in the current
     * browsing context. Disabled by default because it can resolve a selector to an unrelated element inside an
     * arbitrary (e.g. third-party) iframe; prefer explicit {@code frame} paths.
     *
     * @return true if iframe auto-discovery is enabled, false otherwise
     */
    public boolean isFrameAutoDiscoveryEnabled()
    {
        return getBoolean("neodymium.ai.frames.autoDiscovery.enabled", false);
    }

    /**
     * Gets the maximum iframe nesting depth searched by iframe auto-discovery.
     *
     * @return the maximum depth (at least 1)
     */
    public int getFrameAutoDiscoveryMaxDepth()
    {
        return Math.max(1, getInt("neodymium.ai.frames.autoDiscovery.maxDepth", 3));
    }

    /**
     * Checks if semantic verification is enabled for pipeline steps outcome validation.
     *
     * @return true if semantic verification is enabled, false otherwise
     */
    public boolean isSemanticVerificationEnabled()
    {
        return getBoolean("neodymium.ai.semanticVerification.enabled", false);
    }

    /**
     * Checks if semantic outcome verification failures should abort execution.
     *
     * @return true if verification failure throws VerificationFailureException (default: false), false for report-only warning
     */
    public boolean isSemanticVerificationFailOnError()
    {
        return getBoolean("neodymium.ai.semanticVerification.failOnError", false);
    }

    /**
     * Checks if Visual Root Cause Analysis (RCA) is enabled on step execution failures.
     *
     * @return true if Visual RCA is enabled (default: true), false otherwise
     */
    public boolean isVisualRcaEnabled()
    {
        return getBoolean("neodymium.ai.visualRca.enabled", true);
    }

    /**
     * Checks if Visual Root Cause Analysis (RCA) is enabled on step execution failures for the
     * given {@link ExecutionMode}.
     * <p>
     * In {@link ExecutionMode#REPLAY_STRICT}, defaults to {@code false} to uphold the offline,
     * zero-LLM contract unless explicitly opted into via {@code neodymium.ai.visualRca.enabled=true}.
     * In all other modes (or when {@code mode} is {@code null}), defaults to {@code true}.
     *
     * @param mode the active execution mode, or {@code null} if unknown
     * @return true if Visual RCA is enabled for the given mode, false otherwise
     */
    public boolean isVisualRcaEnabled(final ExecutionMode mode)
    {
        final boolean defaultEnabled = mode != ExecutionMode.REPLAY_STRICT;
        return getBoolean("neodymium.ai.visualRca.enabled", defaultEnabled);
    }

    /**
     * Checks if the LLM Quality Judge ("second opinion") evaluation step is enabled.
     *
     * @return true if Quality Judge is enabled (default: false), false otherwise
     */
    public boolean isJudgeEnabled()
    {
        return getBoolean("neodymium.ai.judge.enabled", false);
    }

    /**
     * Checks if the Quality Judge or selector evaluation recommends visual markers
     * when encountering fragile or volatile locators.
     *
     * @return true if visual marker recommendation on bad selectors is enabled (default: true), false otherwise
     */
    public boolean isJudgeRecommendMarkerEnabled()
    {
        return getBoolean("neodymium.ai.judge.recommendMarker", true);
    }

    /**
     * Checks if synthetic automation ID attributes (data-ai) should be stamped into the DOM
     * and included in structural DOM tree captures.
     *
     * @return true if data-ai stamping is enabled, false otherwise (default: false)
     */
    public boolean isDataAiEnabled()
    {
        return getBoolean("neodymium.ai.dataAi.enabled", false);
    }


    /**
     * Checks if replay execution should respect recorded delays and pacing.
     * Evaluates whether {@code neodymium.ai.replay.delayScale} is greater than {@code 0.0},
     * falling back to legacy {@code neodymium.ai.replay.useRecordedDelays} if specified.
     *
     * @return true if replay delay scaling is enabled (> 0.0), false otherwise (default: false)
     */
    public boolean isUseRecordedDelays()
    {
        final boolean legacyFlag = getBoolean("neodymium.ai.replay.useRecordedDelays", false);
        return legacyFlag || getReplayDelayScale() > 0.0;
    }

    /**
     * Checks if thought traces should be included in LLM output for extensive debugging.
     * Controlled via {@code neodymium.ai.gemini.includeThoughts} or {@code neodymium.ai.includeThoughts}.
     * Defaults to {@code false}.
     *
     * @return true if thoughts should be included in the response, false otherwise
     */
    public boolean isIncludeThoughts()
    {
        return getBoolean("neodymium.ai.gemini.includeThoughts",
            getBoolean("neodymium.ai.includeThoughts", false));
    }

    /**
     * Returns the speed scaling multiplier applied to recorded delays during replay.
     * When <= 0.0, recorded delays are disabled (instant execution for fast CI/CD runs).
     * For example, 1.0 is real-time recorded pacing, 0.5 is 2x speed.
     *
     * @return the delay scale factor (default: 0.0)
     */
    public double getReplayDelayScale()
    {
        return getDouble("neodymium.ai.replay.delayScale", 0.0);
    }

    /**
     * Checks if lean state capture during replay is enabled.
     * When true (default), strict replay bypasses redundant pre-step DOM traversals and routine
     * post-action visual screenshots on passing non-visual steps.
     *
     * @return true if lean state capture is enabled during replay, false otherwise (default: true)
     */
    public boolean isReplayLeanStateCapture()
    {
        return getBoolean("neodymium.ai.replay.leanStateCapture", true);
    }

    /**
     * Checks if screenshot capture is enabled during replay for the given execution mode.
     * In replay modes (e.g. {@link ExecutionMode#REPLAY_STRICT} and {@link ExecutionMode#REPLAY_WITH_HEALING}),
     * defaults to false to avoid routine passing screenshot and report bloat overhead,
     * but can be overridden globally via {@code neodymium.ai.replay.captureScreenshots}.
     *
     * @param mode the current execution mode
     * @return true if screenshots should be captured on routine passing replay steps, false otherwise
     */
    public boolean isReplayScreenshotCaptureEnabled(final ExecutionMode mode)
    {
        final boolean defaultCapture = mode != null && !mode.isReplay();
        return getBoolean("neodymium.ai.replay.captureScreenshots", defaultCapture);
    }

    /**
     * Returns the maximum duration in milliseconds to wait on-demand for SPA hydration when a
     * recorded selector is not immediately found during replay.
     * <p>
     * A value {@code <= 0} disables the on-demand hydration wait.
     * </p>
     *
     * @return hydration wait timeout in milliseconds (default: {@code 30000})
     */
    public long getReplayHydrationTimeoutMs()
    {
        return getLong("neodymium.ai.replay.hydrationTimeoutMs", 30_000L);
    }

    /**
     * Returns the polling interval in milliseconds used while waiting on-demand for SPA hydration
     * during replay. Clamped to {@code [50, 2000]} ms.
     *
     * @return hydration poll interval in milliseconds (default: {@code 250})
     */
    public long getReplayHydrationPollIntervalMs()
    {
        final long raw = getLong("neodymium.ai.replay.hydrationPollIntervalMs", 250L);
        return Math.max(50L, Math.min(2_000L, raw));
    }

    /**
     * Returns the maximum duration in milliseconds to wait for an element that has mounted during
     * SPA hydration to become visible and enabled (interactive readiness) before declaring replay
     * failed.
     *
     * @return interactive readiness grace timeout in milliseconds (default: {@code 5000})
     */
    public long getReplayHydrationReadinessTimeoutMs()
    {
        return Math.max(0L, getLong("neodymium.ai.replay.hydrationReadinessTimeoutMs", 5_000L));
    }

    /**
     * Attempts to resolve and parse a {@code double} configuration value from the active
     * {@link ExecutionContext}'s {@link SessionData} across an ordered list of key aliases.
     *
     * @param keys ordered property key aliases to check
     * @param dynamicOnly {@code true} for dynamic layer, {@code false} for static layer
     * @return the parsed double value, or {@code null} if absent or unparseable
     */
    private Double parseDoubleOverride(final String[] keys, final boolean dynamicOnly)
    {
        for (final String key : keys)
        {
            final String rawVal = lookupActiveSessionValue(key, dynamicOnly);
            if (rawVal != null && !rawVal.isBlank())
            {
                final String resolved = resolvePlaceholders(rawVal);
                if (resolved != null && !resolved.isBlank())
                {
                    try
                    {
                        return Double.parseDouble(resolved.trim());
                    }
                    catch (final NumberFormatException ignored)
                    {
                    }
                }
            }
        }
        return null;
    }

    /**
     * Returns the minimum structural similarity index (SSIM) score required for visual assertion matches.
     *
     * @return minimum SSIM score threshold (default: 0.99)
     */
    public double getVisualSsimMinScore()
    {
        final String[] keys = new String[]{"neodymium.ai.ssim.minScore", "neodymium.ai.visual.threshold", "neodymium.ai.visual.minScore"};

        // 0. Active ExecutionContext SessionData dynamic overrides
        final Double sessionDynamic = parseDoubleOverride(keys, true);
        if (sessionDynamic != null)
        {
            return sessionDynamic;
        }

        // 1. Thread data / dynamic test overrides
        for (final String key : keys)
        {
            try
            {
                final Object threadVal = Neodymium.getData().get(key);
                if (threadVal != null)
                {
                    return Double.parseDouble(String.valueOf(threadVal).trim());
                }
            }
            catch (final Throwable ignored)
            {
            }
        }

        // 1b. Active ExecutionContext SessionData static entries
        final Double sessionStatic = parseDoubleOverride(keys, false);
        if (sessionStatic != null)
        {
            return sessionStatic;
        }

        // 2. System property overrides
        for (final String key : keys)
        {
            final String sysVal = System.getProperty(key);
            if (sysVal != null && !sysVal.isBlank())
            {
                try
                {
                    return Double.parseDouble(sysVal.trim());
                }
                catch (final NumberFormatException ignored)
                {
                }
            }
        }

        // 3. Properties files / configured defaults
        for (final String key : keys)
        {
            final String fileVal = this.properties.getProperty(key);
            if (fileVal != null && !fileVal.isBlank())
            {
                try
                {
                    return Double.parseDouble(fileVal.trim());
                }
                catch (final NumberFormatException ignored)
                {
                }
            }
        }

        return 0.99;
    }

    /**
     * Property key overriding the minimum coordinate visual tile SSIM score threshold.
     */
    public static final String PROP_COORDINATE_SSIM_MIN_SCORE = "neodymium.ai.coordinate.ssim.minScore";

    /**
     * Default minimum coordinate visual tile SSIM score when strong DOM identity at the target coordinate is verified.
     */
    public static final double DEFAULT_COORDINATE_SSIM_VERIFIED_MIN_SCORE = 0.90;

    /**
     * Default minimum coordinate visual tile SSIM score for textless, graphic/canvas/SVG, or unverified targets.
     */
    public static final double DEFAULT_COORDINATE_SSIM_STRICT_MIN_SCORE = 0.95;

    /**
     * Returns the minimum structural similarity index (SSIM) score required for coordinate visual tile guards.
     * Honors explicit configuration via {@value #PROP_COORDINATE_SSIM_MIN_SCORE} across active session overrides,
     * thread data, system properties, and configuration files. When unset or invalid, defaults to
     * {@value #DEFAULT_COORDINATE_SSIM_VERIFIED_MIN_SCORE} when strong DOM identity at the coordinate point is verified,
     * or {@value #DEFAULT_COORDINATE_SSIM_STRICT_MIN_SCORE} for textless, canvas/SVG, or unverified targets.
     *
     * @param strongDomIdentityVerified {@code true} when live DOM identity at the coordinate point strongly matches
     * @return minimum coordinate visual tile SSIM score threshold in {@code [0.0, 1.0]}
     */
    public double getCoordinateSsimMinScore(final boolean strongDomIdentityVerified)
    {
        final double defaultThreshold = strongDomIdentityVerified
            ? DEFAULT_COORDINATE_SSIM_VERIFIED_MIN_SCORE
            : DEFAULT_COORDINATE_SSIM_STRICT_MIN_SCORE;
        final String val = getProperty(PROP_COORDINATE_SSIM_MIN_SCORE, null);
        if (val == null || val.isBlank())
        {
            return defaultThreshold;
        }
        try
        {
            final double parsed = Double.parseDouble(val.trim());
            if (Double.isFinite(parsed) && parsed >= 0.0 && parsed <= 1.0)
            {
                return parsed;
            }
            LOG.warn("Ignoring out-of-range {} value '{}'; falling back to default {}",
                PROP_COORDINATE_SSIM_MIN_SCORE, val, defaultThreshold);
        }
        catch (final NumberFormatException e)
        {
            LOG.warn("Ignoring invalid {} value '{}'; falling back to default {}",
                PROP_COORDINATE_SSIM_MIN_SCORE, val, defaultThreshold);
        }
        return defaultThreshold;
    }

    /**
     * Returns the polling interval in milliseconds between consecutive frame captures during visual stability detection.
     *
     * @return interval in milliseconds (default: 1000L / 1 second)
     */
    public long getVisualStabilityIntervalMs()
    {
        return getLong("neodymium.ai.visual.stabilityIntervalMs", 1000L);
    }

    /**
     * Returns the maximum number of attempts allowed for temporal frame-to-frame visual stability settling.
     *
     * @return maximum settling attempts (default: 5)
     */
    public int getVisualStabilityMaxAttempts()
    {
        return getInt("neodymium.ai.visual.stabilityMaxAttempts", 5);
    }

    /**
     * Returns the minimum inter-frame SSIM score required to consider the SUT visually quiescent/settled.
     *
     * @return stability threshold (default: 0.999)
     */
    public double getVisualStabilityThreshold()
    {
        return getDouble("neodymium.ai.visual.stabilityThreshold", 0.999);
    }

    /**
     * Resolves the execution mode for the LLM Quality Judge.
     * Valid options: "DISCUSSION" (default), "ON_AMBIGUITY", "ALWAYS", "ON_FAIL".
     *
     * @return the resolved judge mode string (uppercase)
     */
    public String getJudgeMode()
    {
        final String mode = getProperty("neodymium.ai.judge.mode", "DISCUSSION");
        return mode != null ? mode.trim().toUpperCase() : "DISCUSSION";
    }

    /**
     * Maximum interactive deliberation discussion turns between Judge and live SUT prober.
     *
     * @return max discussion turns (default: 3)
     */
    public int getJudgeDiscussionMaxTurns()
    {
        return getInt("neodymium.ai.judge.discussion.maxTurns", 3);
    }

    /**
     * Maximum matching elements summarized per candidate during live SUT probing.
     *
     * @return probe depth (default: 3)
     */
    public int getJudgeDiscussionProbeDepth()
    {
        return getInt("neodymium.ai.judge.discussion.probeDepth", 3);
    }

    /**
     * Whether fast-path auto-approval is enabled for decisive score-10 unique matches.
     *
     * @return true if fast-path is enabled (default: true)
     */
    public boolean isJudgeDiscussionFastPathEnabled()
    {
        return getBoolean("neodymium.ai.judge.discussion.fastPath", true);
    }

    /**
     * Resolves the candidate locators formatting mode.
     * Valid options: "DETAILED" (default) or "COMPACT".
     *
     * @return the locators format mode string (uppercase)
     */
    public String getLocatorsFormat()
    {
        final String format = getProperty("neodymium.ai.action.locators.format", "DETAILED");
        return format != null ? format.trim().toUpperCase() : "DETAILED";
    }

    /**
     * Checks if automatic locator improvement is enabled for recorded/executed actions.
     *
     * @return true if locator improvement is enabled (default: true), false otherwise
     */
    public boolean isLocatorImproverEnabled()
    {
        return getBoolean("neodymium.ai.locatorImprover.enabled", true);
    }

    /**
     * Checks if the upfront playbook pre-flight linter is enabled.
     *
     * @return true if pre-flight linter is enabled (default: true), false otherwise
     */
    public boolean isLinterEnabled()
    {
        final String val = getProperty("neodymium.ai.linter.enabled", null);
        if (val != null)
        {
            return Boolean.parseBoolean(val.trim());
        }
        final String prelintVal = getProperty("neodymium.ai.prelinter.enabled", null);
        if (prelintVal != null)
        {
            return Boolean.parseBoolean(prelintVal.trim());
        }
        final String prelintShort = getProperty("neodymium.ai.prelint.enabled", null);
        if (prelintShort != null)
        {
            return Boolean.parseBoolean(prelintShort.trim());
        }
        return true;
    }

    /**
     * Checks if the upfront playbook pre-flight linter is configured to fail on findings.
     *
     * @return true if linter findings should fail test execution (default: false), false otherwise
     */
    public boolean isLinterFailOnFindings()
    {
        final String val = getProperty("neodymium.ai.linter.failOnFindings", null);
        if (val != null)
        {
            return Boolean.parseBoolean(val.trim());
        }
        return false;
    }

    /**
     * Checks if the empirical post-flight playbook linter is enabled.
     *
     * @return true if post-flight linter is enabled (default: false), false otherwise
     */
    public boolean isPostFlightLinterEnabled()
    {
        final String val = getProperty("neodymium.ai.linter.postFlight.enabled", null);
        if (val != null)
        {
            return Boolean.parseBoolean(val.trim());
        }
        final String postVal = getProperty("neodymium.ai.postflight.linter.enabled", null);
        if (postVal != null)
        {
            return Boolean.parseBoolean(postVal.trim());
        }
        return false;
    }

    /**
     * Resolves the configured provider identifier for the pre-flight linter,
     * checking {@code neodymium.ai.llm.linter.provider} then {@code neodymium.ai.linter.provider}
     * before falling back to the global default provider.
     *
     * @return the resolved linter provider name
     */
    public String getLinterProvider()
    {
        final String explicit = getProperty("neodymium.ai.llm.linter.provider", null);
        if (explicit != null && !explicit.isBlank())
        {
            return explicit.trim();
        }
        return getProvider("linter");
    }

    /**
     * Resolves the configured model identifier for the pre-flight linter,
     * checking {@code neodymium.ai.llm.linter.model} then {@code neodymium.ai.linter.model}
     * before falling back to the global default model.
     *
     * @return the resolved linter model name
     */
    public String getLinterModel()
    {
        final String explicit = getProperty("neodymium.ai.llm.linter.model", null);
        if (explicit != null && !explicit.isBlank())
        {
            return explicit.trim();
        }
        return getModel("linter");
    }

    /**
     * Resolves the configured reasoning effort tier for a specific role,
     * checking role-specific keys before falling back to global keys, and finally
     * falling back to the specified default.
     * <p>
     * Checks both {@code reasoningEffort} and {@code thinkingLevel} property names:
     * <ol>
     *   <li>{@code neodymium.ai.<role>.reasoningEffort}</li>
     *   <li>{@code neodymium.ai.<role>.thinkingLevel}</li>
     *   <li>{@code neodymium.ai.reasoningEffort}</li>
     *   <li>{@code neodymium.ai.thinkingLevel}</li>
     * </ol>
     * Supports values {@code OFF}, {@code LOW}, {@code MEDIUM}, {@code HIGH}, along with
     * aliases {@code MINIMAL} and {@code NONE} (which map to {@link ReasoningEffort#OFF}).
     *
     * @param role the execution role (e.g. "execution", "linter", "judge")
     * @param defaultEffort fallback tier if no property is configured
     * @return the resolved reasoning effort tier
     */
    public ReasoningEffort getReasoningEffort(final String role, final ReasoningEffort defaultEffort)
    {
        if (role != null && !role.isBlank())
        {
            final String roleExplicit = getProperty("neodymium.ai." + role + ".reasoningEffort", null);
            final ReasoningEffort parsedRole = parseReasoningEffort(roleExplicit);
            if (parsedRole != null)
            {
                return parsedRole;
            }

            final String roleThinking = getProperty("neodymium.ai." + role + ".thinkingLevel", null);
            final ReasoningEffort parsedRoleThinking = parseReasoningEffort(roleThinking);
            if (parsedRoleThinking != null)
            {
                return parsedRoleThinking;
            }
        }

        final String global = getProperty("neodymium.ai.reasoningEffort", null);
        final ReasoningEffort parsedGlobal = parseReasoningEffort(global);
        if (parsedGlobal != null)
        {
            return parsedGlobal;
        }

        final String globalThinking = getProperty("neodymium.ai.thinkingLevel", null);
        final ReasoningEffort parsedGlobalThinking = parseReasoningEffort(globalThinking);
        if (parsedGlobalThinking != null)
        {
            return parsedGlobalThinking;
        }

        return defaultEffort != null ? defaultEffort : ReasoningEffort.LOW;
    }

    /**
     * Resolves the default active reasoning effort tier for execution agent turns.
     *
     * @return the resolved execution reasoning effort tier (default: {@link ReasoningEffort#LOW})
     */
    public ReasoningEffort getReasoningEffort()
    {
        return getReasoningEffort("execution", ReasoningEffort.LOW);
    }

    /**
     * Parses a string representation into a {@link ReasoningEffort}, handling common aliases
     * such as MINIMAL and NONE (mapped to OFF). Returns {@code null} if the input is null, blank, or invalid.
     *
     * @param value the raw configuration value
     * @return the mapped ReasoningEffort or null if not valid
     */
    public static ReasoningEffort parseReasoningEffort(final String value)
    {
        if (value == null || value.isBlank())
        {
            return null;
        }
        final String normalized = value.trim().toUpperCase();
        return switch (normalized)
        {
            case "OFF", "MINIMAL", "NONE" -> ReasoningEffort.OFF;
            case "LOW" -> ReasoningEffort.LOW;
            case "MEDIUM" -> ReasoningEffort.MEDIUM;
            case "HIGH" -> ReasoningEffort.HIGH;
            default ->
            {
                LOG.warn("⚠️ Invalid reasoningEffort / thinkingLevel value '{}', falling back to default", value);
                yield null;
            }
        };
    }

    /**
     * Resolves the configured reasoning effort tier for the pre-flight linter,
     * checking {@code neodymium.ai.linter.reasoningEffort} / {@code thinkingLevel} before falling back
     * to {@code neodymium.ai.reasoningEffort}, defaulting to {@link ReasoningEffort#MEDIUM}.
     *
     * @return the resolved linter reasoning effort tier
     */
    public ReasoningEffort getLinterReasoningEffort()
    {
        return getReasoningEffort("linter", ReasoningEffort.MEDIUM);
    }

    /**
     * Resolves the maximum number of retry attempts permitted at the highest escalation level.
     *
     * @return maximum retry count (default: 1)
     */
    public int getMaxRetriesAtMaxLevel()
    {
        return getInt("neodymium.ai.maxRetriesAtMaxLevel", 1);
    }

    /**
     * Parses a positive integer configuration property, returning {@code null} when unset,
     * blank, non-numeric, or non-positive.
     *
     * @param key the property key to resolve
     * @return the parsed positive integer, or {@code null} if not configured or invalid
     */
    private Integer parsePositiveIntProperty(final String key)
    {
        final String raw = getProperty(key, null);
        if (raw == null || raw.isBlank())
        {
            return null;
        }
        try
        {
            final int parsed = Integer.parseInt(raw.trim());
            if (parsed > 0)
            {
                return parsed;
            }
            LOG.warn("⚠️ Invalid maxOutputTokens value '{}' for '{}'; expected positive integer, falling back.", raw, key);
        }
        catch (final NumberFormatException e)
        {
            LOG.warn("⚠️ Invalid maxOutputTokens value '{}' for '{}'; expected positive integer, falling back.", raw, key);
        }
        return null;
    }

    /**
     * Resolves the maximum output token cap for a specific AI role, checking
     * {@code neodymium.ai.<role>.maxOutputTokens}, then global {@code neodymium.ai.maxOutputTokens},
     * and finally falling back to {@code defaultMaxTokens}.
     *
     * @param role the execution role (e.g., "linter", "judge", "verification", "execution")
     * @param defaultMaxTokens fallback token cap when no positive property override is configured
     * @return the resolved maximum output token cap
     */
    public int getMaxOutputTokens(final String role, final int defaultMaxTokens)
    {
        if (role != null && !role.isBlank())
        {
            final Integer roleOverride = parsePositiveIntProperty("neodymium.ai." + role.trim() + ".maxOutputTokens");
            if (roleOverride != null)
            {
                return roleOverride;
            }
        }

        final Integer globalOverride = parsePositiveIntProperty("neodymium.ai.maxOutputTokens");
        if (globalOverride != null)
        {
            return globalOverride;
        }

        return defaultMaxTokens;
    }

    /**
     * Resolves the maximum output token cap for the given {@link ResponseSchema}, checking
     * schema/role-specific overrides first, then global {@code neodymium.ai.maxOutputTokens},
     * and finally {@link ResponseSchema#resolveMaxOutputTokens(ResponseSchema)}.
     *
     * @param schema the response schema, or {@code null} for default text
     * @return the resolved maximum output token cap
     */
    public int getMaxOutputTokens(final ResponseSchema schema)
    {
        final List<String> roleKeys = schema == null ? List.of() : switch (schema)
        {
            case LINTER -> List.of("linter");
            case JUDGE -> List.of("judge");
            case ASSERTION -> List.of("assertion", "verification");
            case ACTIONS -> List.of("actions", "action");
            case TEXT -> List.of("text", "execution");
        };

        for (final String roleKey : roleKeys)
        {
            final Integer roleOverride = parsePositiveIntProperty("neodymium.ai." + roleKey + ".maxOutputTokens");
            if (roleOverride != null)
            {
                return roleOverride;
            }
        }

        final Integer globalOverride = parsePositiveIntProperty("neodymium.ai.maxOutputTokens");
        if (globalOverride != null)
        {
            return globalOverride;
        }

        return ResponseSchema.resolveMaxOutputTokens(schema);
    }

    /**
     * Checks whether execution is running inside a recognized CI environment based on standard
     * environment variables ({@code CI}, {@code GITHUB_ACTIONS}, {@code GITLAB_CI}, {@code JENKINS_URL}).
     *
     * @return {@code true} if any supported CI environment variable is set to a non-blank, non-falsy value
     */
    public boolean isCiEnvironment()
    {
        return detectCiEnvironmentVariable() != null;
    }

    /**
     * Returns the first active CI environment variable name, or {@code null} if not running in CI.
     *
     * @return active CI variable name, or {@code null}
     */
    private String detectCiEnvironmentVariable()
    {
        for (final String varName : CI_ENVIRONMENT_VARIABLES)
        {
            final String value = this.envLookup.apply(varName);
            if (value == null)
            {
                continue;
            }
            final String normalized = value.trim().toLowerCase(Locale.ROOT);
            if (!normalized.isEmpty()
                && !"false".equals(normalized)
                && !"0".equals(normalized)
                && !"no".equals(normalized)
                && !"off".equals(normalized))
            {
                return varName;
            }
        }
        return null;
    }

    /**
     * Checks whether interactive console mode is enabled.
     * <p>
     * In CI environments ({@code CI}, {@code GITHUB_ACTIONS}, {@code GITLAB_CI}, {@code JENKINS_URL}),
     * interactive mode is forcibly disabled to prevent unattended jobs from blocking on HUD input.
     *
     * @return {@code true} if {@code neodymium.ai.interactive} is {@code true} and not running in a CI environment
     */
    public boolean isInteractive()
    {
        final boolean configuredInteractive = getBoolean("neodymium.ai.interactive", false);
        if (!configuredInteractive)
        {
            return false;
        }

        final String ciVar = detectCiEnvironmentVariable();
        if (ciVar != null)
        {
            if (this.ciInteractiveOverrideLogged.compareAndSet(false, true))
            {
                LOG.warn(
                    "CI environment detected via '{}' — forcing neodymium.ai.interactive=false to prevent hanging on interactive HUD input.",
                    ciVar);
            }
            return false;
        }

        return true;
    }

    /**
     * Checks whether Aura Manager integration is active.
     *
     * @return true if neodymium.managerActive is set to true
     */
    public boolean isManagerActive()
    {
        return getBoolean("neodymium.managerActive", false);
    }

    /**
     * Checks whether console execution log files (console-execution-*.json) should be produced
     * during test execution. Defaults to true.
     *
     * @return true if console execution log file writing is enabled
     */
    public boolean isConsoleExecutionLogsEnabled()
    {
        return getBoolean("neodymium.ai.consoleExecutionLogs", true);
    }

    /**
     * Checks whether raw LLM communication wire logging (target/neodymium-ai-communication.log) is enabled.
     * Disabled by default.
     *
     * @return true if LLM communication wire logging is enabled
     */
    public boolean isCommunicationLogEnabled()
    {
        final String[] keys = new String[] {
            "neodymium.ai.communicationLog.enabled",
            "neodymium.ai.communicationLog",
            "neodymium.ai.communication.log"
        };

        // 1. Active ExecutionContext SessionData dynamic overrides
        for (final String key : keys)
        {
            final String dynamicVal = lookupActiveSessionValue(key, true);
            if (dynamicVal != null)
            {
                final String resolved = resolvePlaceholders(dynamicVal);
                if (resolved != null)
                {
                    return Boolean.parseBoolean(resolved.trim());
                }
            }
        }

        // 2. Thread-local Neodymium data overrides
        for (final String key : keys)
        {
            try
            {
                final Object threadVal = Neodymium.getData().get(key);
                if (threadVal != null)
                {
                    final String resolved = resolvePlaceholders(String.valueOf(threadVal));
                    if (resolved != null)
                    {
                        return Boolean.parseBoolean(resolved.trim());
                    }
                }
            }
            catch (final Throwable ignored)
            {
                // Fallback in case Neodymium class is not initialized or on classpath
            }
        }

        // 3. Active ExecutionContext SessionData static entries
        for (final String key : keys)
        {
            final String staticVal = lookupActiveSessionValue(key, false);
            if (staticVal != null)
            {
                final String resolved = resolvePlaceholders(staticVal);
                if (resolved != null)
                {
                    return Boolean.parseBoolean(resolved.trim());
                }
            }
        }

        // 4. System properties
        for (final String key : keys)
        {
            final String sysVal = System.getProperty(key);
            if (sysVal != null)
            {
                final String resolved = resolvePlaceholders(sysVal);
                if (resolved != null)
                {
                    return Boolean.parseBoolean(resolved.trim());
                }
            }
        }

        // 5. Loaded configuration properties / environment variables
        for (final String key : keys)
        {
            final String val = getProperty(key, null);
            if (val != null)
            {
                return Boolean.parseBoolean(val.trim());
            }
        }

        return false;
    }

    /**
     * Resolves the target directory path where console execution log files are stored.
     * Defaults to System.getProperty("allure.results.directory", "target/aura-sandbox/allure-results").
     *
     * @return console execution logs target directory path
     */
    public String getConsoleExecutionLogsDirectory()
    {
        return getProperty("neodymium.ai.consoleExecutionLogs.directory",
            getProperty("neodymium.ai.consoleLog.directory",
                System.getProperty("allure.results.directory", "target/aura-sandbox/allure-results")));
    }

    /**
     * Gets the base storage directory for Aura persistent test runs.
     * Honors an explicit JVM system property {@code aura.storage.runs-dir} when
     * {@code neodymium.ai.storageRuns.directory} is not passed as a JVM system property,
     * otherwise checks {@code neodymium.ai.storageRuns.directory}, {@code aura.storage.runs-dir},
     * {@code aura.report.storage.runs.base-dir}, and finally defaults to {@code storage/runs}.
     *
     * @return aura storage runs directory path
     */
    public String getAuraStorageRunsDirectory()
    {
        final String explicitLegacySysProp = System.getProperty("neodymium.ai.storageRuns.directory");
        final String explicitCanonicalSysProp = System.getProperty("aura.storage.runs-dir");
        if (explicitCanonicalSysProp != null && !explicitCanonicalSysProp.isBlank()
            && explicitLegacySysProp == null)
        {
            return resolvePlaceholders(explicitCanonicalSysProp.trim());
        }
        final String fromLegacy = getProperty("neodymium.ai.storageRuns.directory", null);
        if (fromLegacy != null)
        {
            return fromLegacy.trim();
        }
        final String fromCanonical = getProperty("aura.storage.runs-dir", null);
        if (fromCanonical != null && !fromCanonical.isBlank())
        {
            return fromCanonical.trim();
        }
        return getProperty("aura.report.storage.runs.base-dir", "storage/runs");
    }

    /**
     * Gets the list of remote Aura Manager base URLs to stream test results to asynchronously.
     * Configured via comma-separated property {@code neodymium.ai.report.endpoints}.
     * Empty by default (remote uploading disabled).
     *
     * @return immutable list of trimmed non-empty deduplicated endpoint base URLs
     */
    public List<String> getReportUploadEndpoints()
    {
        final String raw = getProperty("neodymium.ai.report.endpoints", "");
        if (raw == null || raw.isBlank())
        {
            return List.of();
        }
        final LinkedHashSet<String> endpoints = new LinkedHashSet<>();
        for (final String part : raw.split(","))
        {
            final String trimmed = part.trim().replaceAll("/+$", "");
            if (!trimmed.isEmpty())
            {
                endpoints.add(trimmed);
            }
        }
        return List.copyOf(endpoints);
    }

    /**
     * Gets the TCP connection timeout in milliseconds used when uploading results to remote Aura Manager endpoints.
     *
     * @return connection timeout in milliseconds (default {@code 3000})
     */
    public int getReportUploadConnectTimeoutMs()
    {
        return getInt("neodymium.ai.report.upload.connectTimeoutMs", 3000);
    }

    /**
     * Gets the HTTP request timeout in milliseconds used for JSON control/execution calls to remote Aura Manager endpoints.
     *
     * @return request timeout in milliseconds (default {@code 15000})
     */
    public int getReportUploadRequestTimeoutMs()
    {
        return getInt("neodymium.ai.report.upload.requestTimeoutMs", 15000);
    }

    /**
     * Gets the HTTP request timeout in milliseconds used for multipart attachment uploads to remote Aura Manager endpoints.
     *
     * @return attachment upload timeout in milliseconds (default {@code 60000})
     */
    public int getReportUploadAttachmentTimeoutMs()
    {
        return getInt("neodymium.ai.report.upload.attachmentTimeoutMs", 60000);
    }

    /**
     * Gets the inactivity timeout in milliseconds after which shutdown draining stops waiting for stagnant remote endpoints.
     *
     * @return idle drain timeout in milliseconds (default {@code 30000})
     */
    public long getReportUploadIdleDrainTimeoutMs()
    {
        return getLong("neodymium.ai.report.upload.idleDrainTimeoutMs", 30000L);
    }

    /**
     * Gets the maximum overall timeout in milliseconds for draining pending remote result uploads during shutdown.
     *
     * @return maximum drain timeout in milliseconds (default {@code 180000})
     */
    public long getReportUploadMaxDrainTimeoutMs()
    {
        return getLong("neodymium.ai.report.upload.maxDrainTimeoutMs", 180000L);
    }

    /**
     * Gets the bounded in-memory queue capacity per remote Aura Manager upload worker before newly queued tasks are dropped.
     *
     * @return upload queue capacity per endpoint (default {@code 500})
     */
    public int getReportUploadQueueCapacity()
    {
        return getInt("neodymium.ai.report.upload.queueCapacity", 500);
    }

    /**
     * Checks whether falling back to capturing the global {@code target/neodymium-ai.log} file
     * into per-test {@code execution.log} files is enabled when structured log content is not yet set.
     * Defaults to {@code false} to avoid per-step disk I/O overhead and cross-test log pollution.
     *
     * @return true if global log fallback capture is enabled
     */
    public boolean isConsoleExecutionLogsCaptureGlobalLogEnabled()
    {
        return getBoolean("neodymium.ai.consoleExecutionLogs.captureGlobalLog", false);
    }

    /**
     * Gets the active execution mode for the AI pipeline.
     * Defaults to REPLAY_WITH_HEALING.
     *
     * @return the execution mode enum
     */
    public ExecutionMode getExecutionMode()
    {
        final String modeStr = getProperty("neodymium.ai.executionMode", "REPLAY_WITH_HEALING");
        try
        {
            return ExecutionMode.valueOf(modeStr.trim().toUpperCase());
        }
        catch (final IllegalArgumentException e)
        {
            return ExecutionMode.REPLAY_WITH_HEALING;
        }
    }

    /**
     * Gets the default context level for the AI pipeline.
     * Defaults to LEAN.
     *
     * @return the default context level enum
     */
    public ContextLevel getContextLevel()
    {
        final String levelStr = getProperty("neodymium.ai.contextLevel", "LEAN");
        try
        {
            return ContextLevel.valueOf(levelStr.trim().toUpperCase());
        }
        catch (final IllegalArgumentException e)
        {
            return ContextLevel.LEAN;
        }
    }

    /**
     * Resolves all configured volatile ID detection regex patterns.
     * Scans for Option B indexed properties (neodymium.ai.dom.volatileIdPatterns.1, .2, ...)
     * as well as single comma-separated property (neodymium.ai.dom.volatileIdPatterns).
     *
     * @return list of non-empty regex pattern strings
     */
    public List<String> getVolatileIdPatterns()
    {
        final List<String> patterns = new ArrayList<>();
        
        // 1. Scan Option B indexed keys: neodymium.ai.dom.volatileIdPatterns.1, .2, ...
        int index = 1;
        while (true)
        {
            final String pattern = getProperty("neodymium.ai.dom.volatileIdPatterns." + index, null);
            if (pattern == null || pattern.isBlank())
            {
                break;
            }
            patterns.add(pattern.trim());
            index++;
        }

        // 2. Also check single comma-separated property fallback
        final String singleProp = getProperty("neodymium.ai.dom.volatileIdPatterns", "");
        for (final String token : singleProp.split(","))
        {
            if (!token.isBlank())
            {
                patterns.add(token.trim());
            }
        }

        return patterns;
    }

    /**
     * Convenience getter for API key.
     *
     * @return the configured API key
     */
    public String aiApiKey()
    {
        return getApiKey("execution");
    }

    /**
     * Convenience getter for Aura Manager shutdown delay in seconds.
     *
     * @return the shutdown delay in seconds
     */
    public int auraManagerShutdownDelay()
    {
        return getInt("neodymium.ai.auraManagerShutdownDelay", 5);
    }

    /**
     * Resolves the maximum input (prompt) token budget limit per test run.
     * Default fallback is 500,000.
     *
     * @return maximum input token limit
     */
    public int getTokenBudgetInput()
    {
        final int val = getInt("neodymium.ai.tokenBudget.input",
            getInt("neodymium.ai.tokenBudgetInput",
                getInt("tokenBudget.input", 500_000)));
        return val > 0 ? val : 500_000;
    }

    /**
     * Resolves the maximum output (completion) token budget limit per test run.
     * Default fallback is 50,000.
     *
     * @return maximum output token limit
     */
    public int getTokenBudgetOutput()
    {
        final int val = getInt("neodymium.ai.tokenBudget.output",
            getInt("neodymium.ai.tokenBudgetOutput",
                getInt("tokenBudget.output", 50_000)));
        return val > 0 ? val : 50_000;
    }

    /**
     * Resolves the maximum number of tool-execution turns allowed per individual step.
     * Default fallback is 15 turns.
     *
     * @return maximum turns allowed per step
     */
    public int getStepMaxTurns()
    {
        final int val = getInt("neodymium.ai.step.maxTurns", 15);
        return val > 0 ? val : 15;
    }

    /**
     * Resolves the maximum cumulative token budget allowed per individual step.
     * Default fallback is 100,000 tokens.
     *
     * @return maximum cumulative token budget per step
     */
     public int getStepTokenBudget()
     {
         final int val = getInt("neodymium.ai.step.maxTokens",
             getInt("neodymium.ai.tokenBudget.step",
                 getInt("neodymium.ai.step.tokenBudget",
                     getInt("tokenBudget.step", 100_000))));
         return val > 0 ? val : 100_000;
     }

    /**
     * Resolves the cumulative wall-clock timeout in seconds for an individual agent step execution loop
     * across all reasoning turns, LLM calls, and browser tool interactions.
     * Default fallback is 120 seconds (or global timeout if configured).
     *
     * @return step timeout in seconds
     */
    public int getStepTimeoutSeconds()
    {
        final int val = getInt("neodymium.ai.step.timeoutSeconds", getInt("neodymium.ai.timeoutSeconds", 120));
        return val > 0 ? val : 120;
    }

    /**
     * Checks if preliminary disk reporting is enabled for test runs.
     * Default is true.
     *
     * @return true if preliminary disk report listener is enabled, false otherwise
     */
    public boolean isDiskReportEnabled()
    {
        return getBoolean("neodymium.ai.report.disk.enabled", true);
    }

    /**
     * Resolves the target directory path where preliminary disk reports are stored.
     * Default is "target/ai-reports".
     *
     * @return disk report target directory path
     */
    public String getDiskReportDirectory()
    {
        return getProperty("neodymium.ai.report.disk.directory",
            getProperty("neodymium.ai.reportDirectory",
                getProperty("neodymium.ai.report.directory",
                    getProperty("neodymium.ai.logDirectory",
                        getProperty("neodymium.ai.log.directory", "target/ai-reports")))));
    }

    /**
     * Resolves the output formats for preliminary disk reporting.
     * Default is "ALL" (generates HTML, Markdown, and JSON).
     *
     * @return comma-delimited or keyword format string
     */
    public String getDiskReportFormat()
    {
        final String primary = getProperty("neodymium.ai.report.disk.format", null);
        if (primary != null && !primary.isBlank())
        {
            return primary;
        }
        return getProperty("neodymium.ai.report.disk.formats", "ALL");
    }

    /**
     * Gets the post-action visual settle sleep duration in milliseconds.
     * Default is 1000ms.
     *
     * @return post-action visual settle delay in milliseconds
     */
    public long getVisualPostActionSettleMs()
    {
        return getLong("neodymium.ai.visual.postActionSettleMs", 1000L);
    }

    /**
     * Gets the maximum number of retry attempts for transient LLM errors.
     * Default is 3.
     *
     * @return maximum LLM retry attempts
     */
    public int getLlmMaxRetries()
    {
        return Math.max(1, getInt("neodymium.ai.llm.maxRetries", 3));
    }

    /**
     * Gets the initial retry backoff delay in milliseconds for transient LLM errors.
     * Default is 100ms.
     *
     * @return initial LLM retry delay in milliseconds
     */
    public long getLlmInitialRetryDelayMs()
    {
        return Math.max(10L, getLong("neodymium.ai.llm.initialRetryDelayMs", 100L));
    }

    /**
     * Gets the watchdog deadline buffer in seconds added to LLM HTTP client socket operations
     * to forcibly terminate stalled sockets.
     * Default is 5 seconds.
     *
     * @return watchdog buffer in seconds
     */
    public int getLlmWatchdogBufferSeconds()
    {
        return Math.max(0, getInt("neodymium.ai.llm.watchdogBufferSeconds", 5));
    }

    /**
     * Checks whether outbound LLM wire image optimization (JPEG compression & downscaling) is enabled.
     * Default is true.
     *
     * @return true if wire image optimization is enabled, false otherwise
     */
    public boolean isWireImageOptimizationEnabled()
    {
        return getBoolean("neodymium.ai.wireImageOptimization.enabled", true);
    }

    /**
     * Gets the JPEG compression quality for outbound LLM wire images (clamped between 0.1 and 1.0).
     * Default is 0.85f.
     *
     * @return JPEG compression quality float
     */
    public float getWireImageOptimizationJpegQuality()
    {
        final double q = getDouble("neodymium.ai.wireImageOptimization.jpegQuality", 0.85);
        return (float) Math.max(0.1, Math.min(1.0, q));
    }

    /**
     * Gets the maximum resolution dimension (width or height) for outbound LLM wire images.
     * Default is 1280 pixels.
     *
     * @return max dimension in pixels
     */
    public int getWireImageOptimizationMaxDimension()
    {
        return Math.max(320, getInt("neodymium.ai.wireImageOptimization.maxDimension", 1280));
    }

    /**
     * Gets the regular expression pattern of URLs to ignore when capturing network failures.
     * Default ignores analytics, telemetry, and favicon requests.
     *
     * @return regex pattern for ignored URLs
     */
    public String getNetworkIgnorePattern()
    {
        return getProperty("neodymium.ai.network.ignorePattern", ".*(google-analytics|analytics|telemetry|favicon\\.ico).*");
    }

    /**
     * Checks whether background protocol-level network failure monitoring is enabled.
     * Default is true.
     *
     * @return true if network monitoring is enabled, false otherwise
     */
    public boolean isNetworkMonitorEnabled()
    {
        return getBoolean("neodymium.ai.network.monitorEnabled", true);
    }

    /**
     * Checks whether the pre-execution navigation provenance guard is enabled for autonomous
     * {@code navigate} tool calls. When enabled (default: {@code true}), uncommanded URL/domain
     * navigations not backed by the step instruction, blank browser state, or allowed hosts are blocked.
     *
     * @return true if navigation provenance guard is enabled, false otherwise
     */
    public boolean isNavigationGuardEnabled()
    {
        return getBoolean("neodymium.ai.navigation.guard.enabled", true);
    }

    /**
     * Resolves the list of explicitly permitted hostnames or registrable domains for autonomous
     * {@code navigate} calls (configured via comma-separated {@code neodymium.ai.navigation.allowedHosts}).
     * Entries are normalized to lowercase with any leading {@code www.} prefix stripped.
     *
     * @return unmodifiable list of normalized allowed hostnames/domains
     */
    public List<String> getNavigationAllowedHosts()
    {
        final String raw = getProperty("neodymium.ai.navigation.allowedHosts", "");
        if (raw == null || raw.isBlank())
        {
            return Collections.emptyList();
        }
        final List<String> hosts = new ArrayList<>();
        for (final String part : raw.split(","))
        {
            String normalized = part.trim().toLowerCase(Locale.ROOT);
            if (normalized.startsWith("www.") && normalized.length() > 4)
            {
                normalized = normalized.substring(4);
            }
            while (normalized.endsWith("."))
            {
                normalized = normalized.substring(0, normalized.length() - 1);
            }
            if (!normalized.isEmpty())
            {
                hosts.add(normalized);
            }
        }
        return Collections.unmodifiableList(hosts);
    }
}
