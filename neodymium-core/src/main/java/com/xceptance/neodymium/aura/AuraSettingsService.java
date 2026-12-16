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
package com.xceptance.neodymium.aura;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.neodymium.ai.config.AiConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Service for loading, parsing, ordering, and saving Neodymium property files
 * for the Aura Manager Settings dialog. Handles standard properties and special browser properties.
 *
 * @author AI-generated: Antigravity
 * @author Xceptance GmbH 2026
 */
public final class AuraSettingsService
{
    private static final Logger LOGGER = LoggerFactory.getLogger(AuraSettingsService.class);
    private static final String DEV_NEO_FILE = "dev-neodymium.properties";
    private static final String BROWSER_FILE = "browser.properties";
    private static final String NEODYMIUM_PROPERTIES_FILE = "neodymium.properties";
    private static final String AI_PROPERTIES_FILE = "ai.properties";
    private static final String CREDENTIALS_FILE = "credentials.properties";
    private static final String AI_API_KEY_PROPERTY = "neodymium.ai.apiKey";
    private static final List<String> API_KEY_CONFIG_PRECEDENCE = List.of(
            NEODYMIUM_PROPERTIES_FILE,
            AI_PROPERTIES_FILE,
            CREDENTIALS_FILE,
            DEV_NEO_FILE
    );
    private static final Pattern KEY_VALUE_PATTERN = Pattern.compile("^\\s*([a-zA-Z0-9_.-]+)\\s*[:=]\\s*(.*)$");
    // Used solely to reset buffered description comments across commented-out property examples
    private static final Pattern COMMENTED_PROPERTY_EXAMPLE_PATTERN = Pattern.compile(
            "^\\s*[#!]+\\s*(?:[a-zA-Z][a-zA-Z0-9_.-]*\\s*=|[a-zA-Z][a-zA-Z0-9_-]*(?:\\.[a-zA-Z0-9_-]+)+\\s*:).*$");

    private final Path configDirectory;
    private volatile boolean apiKeyWarningIgnored = false;

    public AuraSettingsService()
    {
        this(Path.of("config"));
    }

    public AuraSettingsService(final Path configDirectory)
    {
        this.configDirectory = configDirectory;
    }

    /**
     * Checks if the missing API key warning has been ignored for this server session.
     *
     * @return {@code true} if dismissed by the user for now
     */
    public boolean isApiKeyWarningIgnored()
    {
        return apiKeyWarningIgnored;
    }

    /**
     * Sets whether the missing API key warning is ignored for this server session.
     *
     * @param ignored {@code true} to suppress the warning for now
     */
    public void setApiKeyWarningIgnored(final boolean ignored)
    {
        this.apiKeyWarningIgnored = ignored;
    }

    /**
     * Returns a stable, deterministic project identifier for the current workspace
     * derived from the canonical root path and folder name.
     *
     * @return project identifier string
     */
    public String getProjectId()
    {
        final Path absoluteConfig = this.configDirectory.toAbsolutePath().normalize();
        final Path projectRoot = absoluteConfig.getParent() != null ? absoluteConfig.getParent() : absoluteConfig;
        final String folderName = projectRoot.getFileName() != null ? projectRoot.getFileName().toString() : "root";
        final String hash = Integer.toHexString(projectRoot.toString().hashCode());
        return folderName + "-" + hash;
    }

    /**
     * Checks whether an AI API key is configured and valid in configuration files,
     * system properties, or environment variables without unresolved placeholders.
     *
     * @return {@code true} if an API key is detected and configured
     */
    public boolean hasConfiguredApiKey()
    {
        // 1. Check active property files in this service's configured directory (handles custom workspace configDir)
        final String configDirKey = resolveApiKeyFromConfigDirectory();
        if (isValidApiKey(configDirKey))
        {
            return true;
        }

        // 2. Direct configuration from AiConfiguration
        try
        {
            final String aiApiKey = AiConfiguration.getInstance().aiApiKey();
            if (isValidApiKey(aiApiKey))
            {
                return true;
            }
        }
        catch (final Throwable ignored)
        {
        }

        // 3. Check System properties
        final String sysPropKey = System.getProperty(AI_API_KEY_PROPERTY);
        if (isValidApiKey(sysPropKey))
        {
            return true;
        }

        // 4. Check environment variables (standard Gemini or Neodymium AI)
        final String geminiEnv = System.getenv("GEMINI_API_KEY");
        if (isValidApiKey(geminiEnv))
        {
            return true;
        }

        final String neoEnv = System.getenv("NEODYMIUM_AI_API_KEY");
        if (isValidApiKey(neoEnv))
        {
            return true;
        }

        // 5. Check active provider-specific keys (e.g. OpenAI, Anthropic, Vertex, Mistral)
        String resolvedProvider = "gemini";
        try
        {
            resolvedProvider = AiConfiguration.getInstance().getProperty("neodymium.ai.provider", "gemini");
        }
        catch (final Throwable ignored)
        {
        }
        final String provider = resolvedProvider;

        if ("openai".equalsIgnoreCase(provider) && isValidApiKey(System.getenv("OPENAI_API_KEY")))
        {
            return true;
        }
        if ("anthropic".equalsIgnoreCase(provider) && isValidApiKey(System.getenv("ANTHROPIC_API_KEY")))
        {
            return true;
        }
        if ("vertex".equalsIgnoreCase(provider) && isValidApiKey(System.getenv("VERTEX_API_KEY")))
        {
            return true;
        }
        if ("mistral".equalsIgnoreCase(provider) && isValidApiKey(System.getenv("MISTRAL_API_KEY")))
        {
            return true;
        }

        return false;
    }

    /**
     * Resolves {@code neodymium.ai.apiKey} case-insensitively in a single pass per file from active
     * property files inside {@link #configDirectory} in precedence order: {@code neodymium.properties},
     * {@code ai.properties}, {@code credentials.properties}, then {@code dev-neodymium.properties}.
     * Callers like {@link #hasConfiguredApiKey()} still fall back to {@link AiConfiguration}, system
     * properties, and environment variables when absent or unresolved.
     *
     * @return the effective active value, or {@code null} if not defined
     */
    String resolveApiKeyFromConfigDirectory()
    {
        if (configDirectory == null || !Files.isDirectory(configDirectory))
        {
            return null;
        }

        String resolved = null;
        for (final String fileName : API_KEY_CONFIG_PRECEDENCE)
        {
            final String fileValue = readActivePropertyValue(configDirectory.resolve(fileName), AI_API_KEY_PROPERTY);
            if (fileValue != null)
            {
                resolved = fileValue;
            }
        }
        return resolved;
    }

    private static String readActivePropertyValue(final Path path, final String targetKey)
    {
        if (!Files.isRegularFile(path))
        {
            return null;
        }

        String found = null;
        try
        {
            final List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            for (final String line : lines)
            {
                final String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!"))
                {
                    continue;
                }
                final Matcher matcher = KEY_VALUE_PATTERN.matcher(line);
                if (matcher.find() && targetKey.equalsIgnoreCase(matcher.group(1).trim()))
                {
                    found = matcher.group(2).trim();
                }
            }
        }
        catch (final IOException e)
        {
            LOGGER.debug("Failed to inspect {} for {}", path, targetKey, e);
        }
        return found;
    }

    private static boolean isValidApiKey(final String key)
    {
        if (key == null)
        {
            return false;
        }
        final String trimmed = key.trim();
        if (trimmed.isEmpty())
        {
            return false;
        }
        // Unresolved placeholder check (e.g. ${env:GEMINI_API_KEY} or ${GEMINI_API_KEY})
        if (trimmed.startsWith("${") || trimmed.startsWith("#{"))
        {
            return false;
        }
        return true;
    }

    /**
     * DTO representing an individual property entry.
     */
    public static final class PropertyEntryDto
    {
        private final String key;
        private final String value;
        private final String description;
        private final boolean active;
        private final boolean overridden;
        private final String inputType;

        public PropertyEntryDto(final String key, final String value, final String description,
                final boolean active, final boolean overridden, final String inputType)
        {
            this.key = key;
            this.value = value;
            this.description = description;
            this.active = active;
            this.overridden = overridden;
            this.inputType = inputType;
        }

        public String getKey()
        {
            return key;
        }

        public String getValue()
        {
            return value;
        }

        public String getDescription()
        {
            return description;
        }

        public boolean isActive()
        {
            return active;
        }

        public boolean isOverridden()
        {
            return overridden;
        }

        public String getInputType()
        {
            return inputType;
        }
    }

    /**
     * DTO representing a section grouping within a property file or browser profile.
     */
    public static final class PropertySectionDto
    {
        private final String name;
        private final String profileTag;
        private final String browserIcon;
        private final List<PropertyEntryDto> entries;
        private final List<String> missingExpectedProperties;

        public PropertySectionDto(final String name, final List<PropertyEntryDto> entries)
        {
            this(name, "", "description", entries, List.of());
        }

        public PropertySectionDto(final String name, final String profileTag, final String browserIcon,
                final List<PropertyEntryDto> entries, final List<String> missingExpectedProperties)
        {
            this.name = name;
            this.profileTag = profileTag;
            this.browserIcon = browserIcon;
            this.entries = entries;
            this.missingExpectedProperties = missingExpectedProperties;
        }

        public String getName()
        {
            return name;
        }

        public String getProfileTag()
        {
            return profileTag;
        }

        public String getBrowserIcon()
        {
            return browserIcon;
        }

        public List<PropertyEntryDto> getEntries()
        {
            return entries;
        }

        public List<String> getMissingExpectedProperties()
        {
            return missingExpectedProperties;
        }
    }

    /**
     * List of standard expected browser profile properties in Neodymium.
     */
    public static final List<String> EXPECTED_BROWSER_PROPERTIES = List.of(
            "name",
            "browser",
            "headless",
            "browserResolution",
            "arguments",
            "driverArgs",
            "preferences",
            "version",
            "pageLoadStrategy",
            "acceptInsecureCertificates",
            "screenResolution",
            "platform",
            "deviceOrientation",
            "testEnvironment",
            "chromeEmulationProfile",
            "downloadDirectory"
    );

    /**
     * List of standard expected global browser properties in Neodymium (browserprofile.global.*).
     */
    public static final List<String> EXPECTED_GLOBAL_PROPERTIES = List.of(
            "headless",
            "browserResolution",
            "pageLoadStrategy",
            "acceptInsecureCertificates",
            "downloadDirectory",
            "arguments",
            "preferences",
            "screenResolution",
            "testEnvironment"
    );

    public static String getBrowserIcon(final String browserType, final String profileTag)
    {
        if ("global".equalsIgnoreCase(profileTag))
        {
            return "tune";
        }
        if (browserType == null || browserType.trim().isEmpty())
        {
            return "desktop_windows";
        }
        final String lower = browserType.trim().toLowerCase();
        if (lower.contains("chrome") || lower.contains("firefox") || lower.contains("ff")
                || lower.contains("safari") || lower.contains("edge") || lower.contains("ie"))
        {
            return "language";
        }
        if (lower.contains("iphone") || lower.contains("ipad") || lower.contains("android") || lower.contains("mobile"))
        {
            return "smartphone";
        }
        return "desktop_windows";
    }


    /**
     * DTO representing a property file group.
     */
    public static final class PropertyGroupDto
    {
        private final String fileName;
        private final String displayName;
        private final boolean openByDefault;
        private final boolean devNeo;
        private final boolean browserConfig;
        private final List<PropertySectionDto> sections;
        private final List<Map.Entry<String, String>> devNeoEntries;

        public PropertyGroupDto(final String fileName, final String displayName, final boolean openByDefault,
                final boolean devNeo, final boolean browserConfig, final List<PropertySectionDto> sections,
                final List<Map.Entry<String, String>> devNeoEntries)
        {
            this.fileName = fileName;
            this.displayName = displayName;
            this.openByDefault = openByDefault;
            this.devNeo = devNeo;
            this.browserConfig = browserConfig;
            this.sections = sections;
            this.devNeoEntries = devNeoEntries;
        }

        public String getFileName()
        {
            return fileName;
        }

        public String getDisplayName()
        {
            return displayName;
        }

        public boolean isOpenByDefault()
        {
            return openByDefault;
        }

        public boolean isDevNeo()
        {
            return devNeo;
        }

        public boolean isBrowserConfig()
        {
            return browserConfig;
        }

        public List<PropertySectionDto> getSections()
        {
            return sections;
        }

        public List<Map.Entry<String, String>> getDevNeoEntries()
        {
            return devNeoEntries;
        }
    }

    /**
     * DTO containing separated settings groups, autocomplete suggestions, and override info.
     */
    public static final class SettingsDataDto
    {
        private final List<PropertyGroupDto> generalGroups;
        private final PropertyGroupDto browserGroup;
        private final List<String> autocompleteKeys;
        private final Set<String> overriddenKeys;

        public SettingsDataDto(final List<PropertyGroupDto> generalGroups, final PropertyGroupDto browserGroup,
                final List<String> autocompleteKeys, final Set<String> overriddenKeys)
        {
            this.generalGroups = generalGroups;
            this.browserGroup = browserGroup;
            this.autocompleteKeys = autocompleteKeys;
            this.overriddenKeys = overriddenKeys;
        }

        public List<PropertyGroupDto> getGeneralGroups()
        {
            return generalGroups;
        }

        public PropertyGroupDto getBrowserGroup()
        {
            return browserGroup;
        }

        public List<String> getAutocompleteKeys()
        {
            return autocompleteKeys;
        }

        public Set<String> getOverriddenKeys()
        {
            return overriddenKeys;
        }
    }

    /**
     * Reads all property files from config directory and builds structured settings data.
     */
    public SettingsDataDto loadSettingsData()
    {
        final Map<String, String> devNeoMap = loadDevNeoProperties();
        final Set<String> overriddenKeys = new HashSet<>(devNeoMap.keySet());
        final Set<String> allKnownKeys = new TreeSet<>();

        final List<Path> propertyFiles = discoverPropertyFiles();
        final List<PropertyGroupDto> generalGroups = new ArrayList<>();
        PropertyGroupDto browserGroup = null;

        for (final Path path : propertyFiles)
        {
            final String fileName = path.getFileName().toString();
            if (DEV_NEO_FILE.equalsIgnoreCase(fileName))
            {
                continue;
            }

            if (BROWSER_FILE.equalsIgnoreCase(fileName))
            {
                final List<PropertySectionDto> browserSections = parseBrowserPropertyFile(path, overriddenKeys, allKnownKeys);
                browserGroup = new PropertyGroupDto(fileName, "Browser Profiles & Settings", true, false, true, browserSections, List.of());
                continue;
            }

            final boolean isOpenByDefault = "ai.properties".equalsIgnoreCase(fileName);
            final List<PropertySectionDto> sections = parsePropertyFile(path, overriddenKeys, allKnownKeys);

            generalGroups.add(new PropertyGroupDto(fileName, fileName, isOpenByDefault, false, false, sections, List.of()));
        }

        // Add dev-neodymium.properties group at top (index 0) of general groups
        final List<Map.Entry<String, String>> devNeoEntries = new ArrayList<>();
        for (final Map.Entry<String, String> entry : devNeoMap.entrySet())
        {
            devNeoEntries.add(Map.entry(entry.getKey(), entry.getValue()));
        }

        generalGroups.add(0, new PropertyGroupDto(DEV_NEO_FILE, DEV_NEO_FILE, false, true, false, List.of(), devNeoEntries));

        if (browserGroup == null)
        {
            browserGroup = new PropertyGroupDto(BROWSER_FILE, "Browser Profiles & Settings", true, false, true, List.of(), List.of());
        }

        // Filter autocomplete keys so dev-neodymium autocomplete does NOT suggest browserprofile.* keys
        final List<String> filteredAutocompleteKeys = allKnownKeys.stream()
                .filter(k -> !k.toLowerCase().startsWith("browserprofile."))
                .toList();

        return new SettingsDataDto(generalGroups, browserGroup, filteredAutocompleteKeys, overriddenKeys);
    }

    /**
     * Discovers `.properties` files in `config/` excluding log4j/logging files and orders them:
     * 1. ai.properties
     * 2. neodymium.properties
     * 3. everything else alphabetically
     */
    public List<Path> discoverPropertyFiles()
    {
        final List<Path> result = new ArrayList<>();
        if (!Files.isDirectory(configDirectory))
        {
            return result;
        }

        try (final var stream = Files.list(configDirectory))
        {
            final List<Path> files = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> {
                        final String name = path.getFileName().toString().toLowerCase();
                        if (!name.endsWith(".properties"))
                        {
                            return false;
                        }
                        if (name.contains("log4j") || name.startsWith("logging") || name.endsWith(".temp"))
                        {
                            return false;
                        }
                        if (name.startsWith("temp-") || name.equalsIgnoreCase(DEV_NEO_FILE))
                        {
                            return false;
                        }
                        return true;
                    })
                    .toList();

            final Comparator<Path> pathComparator = (p1, p2) -> {
                final String n1 = p1.getFileName().toString().toLowerCase();
                final String n2 = p2.getFileName().toString().toLowerCase();

                if (n1.equals("ai.properties"))
                {
                    return -1;
                }
                if (n2.equals("ai.properties"))
                {
                    return 1;
                }
                if (n1.equals("neodymium.properties"))
                {
                    return -1;
                }
                if (n2.equals("neodymium.properties"))
                {
                    return 1;
                }
                return n1.compareTo(n2);
            };

            final List<Path> sorted = new ArrayList<>(files);
            sorted.sort(pathComparator);
            result.addAll(sorted);
        }
        catch (final IOException e)
        {
            LOGGER.error("Failed to list property files in {}", configDirectory, e);
        }

        return result;
    }

    /**
     * Reads `dev-neodymium.properties` if present, preserving order.
     */
    public Map<String, String> loadDevNeoProperties()
    {
        final Map<String, String> devNeoMap = new LinkedHashMap<>();
        final Path path = configDirectory.resolve(DEV_NEO_FILE);
        if (!Files.exists(path))
        {
            return devNeoMap;
        }

        try
        {
            final List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            for (final String line : lines)
            {
                final String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!"))
                {
                    continue;
                }
                final Matcher m = KEY_VALUE_PATTERN.matcher(line);
                if (m.find())
                {
                    devNeoMap.put(m.group(1).trim(), m.group(2).trim());
                }
            }
        }
        catch (final IOException e)
        {
            LOGGER.error("Error loading {}", path, e);
        }

        return devNeoMap;
    }

    /**
     * Parses standard property file line by line extracting section titles, property keys,
     * values, descriptions, and active/commented states.
     */
    private List<PropertySectionDto> parsePropertyFile(final Path path, final Set<String> overriddenKeys,
            final Set<String> allKnownKeys)
    {
        final List<PropertySectionDto> sections = new ArrayList<>();
        if (!Files.exists(path))
        {
            return sections;
        }

        try
        {
            final List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);

            String currentSectionName = "General Configuration";
            List<PropertyEntryDto> currentEntries = new ArrayList<>();
            final List<String> currentCommentLines = new ArrayList<>();

            for (final String line : lines)
            {
                final String trimmed = line.trim();

                if (trimmed.isEmpty())
                {
                    currentCommentLines.clear();
                    continue;
                }

                if (trimmed.startsWith("#") || trimmed.startsWith("!"))
                {
                    if (COMMENTED_PROPERTY_EXAMPLE_PATTERN.matcher(line).matches())
                    {
                        currentCommentLines.clear();
                        continue;
                    }

                    final String commentText = trimmed.replaceAll("^[#!]+\\s*", "").replaceAll("\\s*[#!]+$", "").trim();
                    if (commentText.isEmpty())
                    {
                        currentCommentLines.clear();
                        continue;
                    }

                    if (commentText.startsWith("===") || commentText.startsWith("###") || commentText.startsWith("---"))
                    {
                        continue;
                    }

                    if (isSectionTitle(commentText))
                    {
                        if (!currentEntries.isEmpty())
                        {
                            sections.add(new PropertySectionDto(currentSectionName, currentEntries));
                            currentEntries = new ArrayList<>();
                        }
                        currentSectionName = commentText;
                        currentCommentLines.clear();
                    }
                    else
                    {
                        currentCommentLines.add(commentText);
                    }
                    continue;
                }

                final Matcher keyValueMatcher = KEY_VALUE_PATTERN.matcher(line);
                if (keyValueMatcher.find())
                {
                    final String key = keyValueMatcher.group(1).trim();
                    final String value = keyValueMatcher.group(2).trim();

                    allKnownKeys.add(key);

                    final String description = String.join("\n", currentCommentLines).trim();
                    currentCommentLines.clear();

                    final boolean overridden = overriddenKeys.contains(key);
                    final String inputType = determineInputType(key, value);

                    currentEntries.add(new PropertyEntryDto(key, value, description, true, overridden, inputType));
                }
            }

            if (!currentEntries.isEmpty())
            {
                sections.add(new PropertySectionDto(currentSectionName, currentEntries));
            }
        }
        catch (final IOException e)
        {
            LOGGER.error("Failed to parse property file {}", path, e);
        }

        return sections;
    }

    /**
     * Parses browser.properties specifically grouping browser profiles into sections (e.g. browserprofile.global,
     * browserprofile.Chrome_headless, etc.).
     */
    private List<PropertySectionDto> parseBrowserPropertyFile(final Path path, final Set<String> overriddenKeys,
            final Set<String> allKnownKeys)
    {
        final Map<String, List<PropertyEntryDto>> profileMap = new LinkedHashMap<>();
        if (!Files.exists(path))
        {
            return List.of();
        }

        try
        {
            final List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            final List<String> currentCommentLines = new ArrayList<>();

            for (final String line : lines)
            {
                final String trimmed = line.trim();
                if (trimmed.isEmpty())
                {
                    currentCommentLines.clear();
                    continue;
                }

                if (trimmed.startsWith("#") || trimmed.startsWith("!"))
                {
                    if (COMMENTED_PROPERTY_EXAMPLE_PATTERN.matcher(line).matches())
                    {
                        currentCommentLines.clear();
                        continue;
                    }

                    final String commentText = trimmed.replaceAll("^[#!]+\\s*", "").replaceAll("\\s*[#!]+$", "").trim();
                    if (commentText.isEmpty())
                    {
                        currentCommentLines.clear();
                        continue;
                    }

                    if (!commentText.startsWith("===") && !commentText.startsWith("###") && !commentText.startsWith("---")
                            && !commentText.toLowerCase().contains("see also")
                            && !commentText.toLowerCase().contains("a browser profile")
                            && !commentText.toLowerCase().contains("mandatory properties")
                            && !commentText.toLowerCase().contains("global properties")
                            && !commentText.toLowerCase().contains("optional properties")
                            && !commentText.toLowerCase().contains("valid values"))
                    {
                        currentCommentLines.add(commentText);
                    }
                    continue;
                }

                final Matcher keyValueMatcher = KEY_VALUE_PATTERN.matcher(line);
                if (keyValueMatcher.find())
                {
                    final String key = keyValueMatcher.group(1).trim();
                    final String value = keyValueMatcher.group(2).trim();

                    if (!key.startsWith("browserprofile."))
                    {
                        currentCommentLines.clear();
                        continue;
                    }

                    allKnownKeys.add(key);

                    final String profileTag = extractProfileTag(key);
                    final String propName = extractPropName(key, profileTag);

                    String description = String.join("\n", currentCommentLines).trim();
                    currentCommentLines.clear();

                    if (description.length() > 120 || description.isEmpty()
                            || description.toLowerCase().contains("mandatory properties")
                            || description.toLowerCase().contains("optional properties")
                            || description.toLowerCase().contains("global properties")
                            || description.toLowerCase().contains("see also"))
                    {
                        description = getBrowserPropertyHelp(propName);
                    }

                    final boolean overridden = overriddenKeys.contains(key);
                    final String inputType = determineInputType(key, value);

                    profileMap.computeIfAbsent(profileTag, k -> new ArrayList<>())
                            .add(new PropertyEntryDto(key, value, description, true, overridden, inputType));
                }
            }
        }
        catch (final IOException e)
        {
            LOGGER.error("Failed to parse browser.properties {}", path, e);
        }

        // Guarantee 'global' default section is present
        profileMap.putIfAbsent("global", new ArrayList<>());

        final List<PropertySectionDto> result = new ArrayList<>();
        if (profileMap.containsKey("global"))
        {
            result.add(createPropertySectionDto("global", profileMap.get("global")));
        }

        for (final Map.Entry<String, List<PropertyEntryDto>> entry : profileMap.entrySet())
        {
            if (!"global".equalsIgnoreCase(entry.getKey()))
            {
                result.add(createPropertySectionDto(entry.getKey(), entry.getValue()));
            }
        }
        return result;
    }

    private String extractPropName(final String key, final String profileTag)
    {
        final String prefix = "browserprofile." + profileTag + ".";
        if (key.startsWith(prefix))
        {
            return key.substring(prefix.length());
        }
        return "";
    }

    /**
     * Returns a concise description and example for standard browser properties.
     */
    public static String getBrowserPropertyHelp(final String propName)
    {
        if (propName == null)
        {
            return "";
        }
        final String lower = propName.trim().toLowerCase();
        return switch (lower)
        {
            case "name" -> "Detailed title for this profile (e.g. 'Chrome 1024x768', 'Headless Firefox').";
            case "browser" -> "Target browser engine (e.g. 'chrome', 'firefox', 'safari', 'edge', 'iphone', 'android').";
            case "headless" -> "Run browser in headless mode without GUI window ('true' or 'false').";
            case "browserresolution" -> "Browser window dimensions in pixels (Width x Height, e.g. '1280x1024', '1920x1080').";
            case "arguments" -> "Command line flags for browser process chained with ';' (e.g. '--ignore-certificate-errors ; --disable-gpu').";
            case "driverargs" -> "Arguments for WebDriver binary process chained with ';' (e.g. '--log-level=INFO ; --port=7100').";
            case "preferences" -> "Browser user preferences chained with ';' (e.g. 'homepage=https://xceptance.com ; geolocation.enabled=true').";
            case "version" -> "Browser version or OS version for mobile emulation (e.g. '118.0', '12.0').";
            case "pageloadstrategy" -> "WebDriver page load strategy ('normal' = onload event, 'eager' = DOMContentLoaded, 'none').";
            case "acceptinsecurecertificates" -> "Automatically accept untrusted SSL certificates ('true' or 'false').";
            case "screenresolution" -> "Emulated operating system screen resolution (e.g. '1920x1080').";
            case "platform" -> "Target operating system platform (e.g. 'Windows 11', 'macOS 14', 'Linux').";
            case "deviceorientation" -> "Mobile device screen orientation ('portrait' or 'landscape').";
            case "testenvironment" -> "Execution target environment ('local' or 'saucelabs').";
            case "chromeemulationprofile" -> "Predefined Chrome mobile emulation profile (e.g. 'Samsung Galaxy S9', 'iPhone X').";
            case "downloaddirectory" -> "Default directory path for file downloads (e.g. 'target/downloads').";
            default -> "";
        };
    }


    private PropertySectionDto createPropertySectionDto(final String profileTag, final List<PropertyEntryDto> entries)
    {
        String browserType = "";
        final Set<String> existingPropNames = new HashSet<>();

        for (final PropertyEntryDto p : entries)
        {
            final String fullKey = p.getKey();
            final String prefix = "browserprofile." + profileTag + ".";
            if (fullKey.startsWith(prefix))
            {
                final String propName = fullKey.substring(prefix.length());
                existingPropNames.add(propName);

                if ("browser".equalsIgnoreCase(propName))
                {
                    browserType = p.getValue();
                }
            }
        }

        final String displayName = "global".equalsIgnoreCase(profileTag)
                ? "Global Browser Settings (browserprofile.global)"
                : "Profile: " + profileTag;

        final String icon = getBrowserIcon(browserType, profileTag);

        final List<String> expectedList = "global".equalsIgnoreCase(profileTag)
                ? EXPECTED_GLOBAL_PROPERTIES
                : EXPECTED_BROWSER_PROPERTIES;

        final List<String> missingExpectedProps = expectedList.stream()
                .filter(expected -> !existingPropNames.contains(expected))
                .toList();

        return new PropertySectionDto(displayName, profileTag, icon, entries, missingExpectedProps);
    }


    private String extractProfileTag(final String key)
    {
        if (key.startsWith("browserprofile."))
        {
            final String[] parts = key.split("\\.", 3);
            if (parts.length >= 2)
            {
                return parts[1];
            }
        }
        return "global";
    }

    private boolean isSectionTitle(final String text)
    {
        if (text.contains(":") || text.toLowerCase().endsWith(".properties"))
        {
            return false;
        }
        if (text.endsWith("properties") || text.endsWith("Properties") || text.endsWith("Configuration")
                || text.endsWith("Settings") || text.endsWith("Phase") || text.endsWith("Lighthouse")
                || text.endsWith("Authentication") || text.endsWith("Localization") || text.endsWith("utils")
                || text.endsWith("Utils") || text.endsWith("Blocker"))
        {
            return true;
        }
        return false;
    }

    private String determineInputType(final String key, final String value)
    {
        final String lowerKey = key.toLowerCase();
        if (lowerKey.contains("apikey") || lowerKey.contains("password") || lowerKey.contains("secret"))
        {
            return "password";
        }
        if (isBooleanLiteral(value))
        {
            return "boolean";
        }
        if (value.matches("^-?\\d+$"))
        {
            return "number";
        }
        return "text";
    }

    private static boolean isUnchangedPropertyValue(final String currentValue, final String newValue)
    {
        if (currentValue.equals(newValue))
        {
            return true;
        }
        // Boolean <select> inputs submit lowercase "true"/"false"; treat case-only boolean differences as unchanged
        return isBooleanLiteral(currentValue) && isBooleanLiteral(newValue)
                && currentValue.equalsIgnoreCase(newValue);
    }

    private static boolean isBooleanLiteral(final String value)
    {
        return "true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value);
    }

    /**
     * Saves updated property values to a target property file while preserving original comments,
     * section titles, and unchanged active lines verbatim. Never uncomments commented lines and
     * skips disk writes when no active values changed.
     */
    public synchronized void savePropertyFile(final String fileName, final Map<String, String> updatedProperties) throws IOException
    {
        savePropertyFile(fileName, updatedProperties, false);
    }

    private void savePropertyFile(final String fileName, final Map<String, String> updatedProperties, final boolean appendMissingKeys) throws IOException
    {
        if (updatedProperties == null || updatedProperties.isEmpty())
        {
            return;
        }

        final Path path = configDirectory.resolve(fileName);
        final boolean fileExists = Files.exists(path);
        if (!fileExists && !appendMissingKeys)
        {
            return;
        }

        final List<String> lines = fileExists ? Files.readAllLines(path, StandardCharsets.UTF_8) : List.of();
        final List<String> newLines = new ArrayList<>(lines.size());
        final Set<String> processedKeys = new HashSet<>();
        boolean modified = false;

        for (final String line : lines)
        {
            final String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!"))
            {
                newLines.add(line);
                continue;
            }

            final Matcher activeMatcher = KEY_VALUE_PATTERN.matcher(line);
            if (activeMatcher.find())
            {
                final String key = activeMatcher.group(1).trim();
                if (updatedProperties.containsKey(key))
                {
                    processedKeys.add(key);
                    final String currentValue = activeMatcher.group(2).trim();
                    final String rawNewValue = updatedProperties.get(key);
                    final String newValue = rawNewValue != null ? rawNewValue.trim() : "";
                    if (isUnchangedPropertyValue(currentValue, newValue))
                    {
                        newLines.add(line);
                    }
                    else
                    {
                        newLines.add(key + " = " + newValue);
                        modified = true;
                    }
                    continue;
                }
            }

            newLines.add(line);
        }

        if (appendMissingKeys)
        {
            // Append newly added keys (e.g. via addBrowserProperty) without altering existing comment lines
            for (final Map.Entry<String, String> entry : updatedProperties.entrySet())
            {
                final String rawKey = entry.getKey();
                final String rawValue = entry.getValue();
                if (rawKey != null && !rawKey.trim().isEmpty()
                        && !processedKeys.contains(rawKey.trim())
                        && rawValue != null && !rawValue.trim().isEmpty())
                {
                    newLines.add(rawKey.trim() + " = " + rawValue.trim());
                    modified = true;
                }
            }
        }

        if (!modified)
        {
            return;
        }

        if (!fileExists)
        {
            Files.createDirectories(configDirectory);
        }

        Files.write(path, newLines, StandardCharsets.UTF_8);

        if ("ai.properties".equalsIgnoreCase(fileName)
                || "credentials.properties".equalsIgnoreCase(fileName)
                || "neodymium.properties".equalsIgnoreCase(fileName))
        {
            resetAiConfigurationQuietly();
        }
    }

    /**
     * Saves dev-neodymium.properties with key-value entries while preserving all existing comments
     * and unchanged active lines verbatim. Does not create an empty file when absent.
     */
    public synchronized void saveDevNeoProperties(final List<Map.Entry<String, String>> devNeoEntries) throws IOException
    {
        final Map<String, String> desiredEntries = new LinkedHashMap<>();
        if (devNeoEntries != null)
        {
            for (final Map.Entry<String, String> entry : devNeoEntries)
            {
                if (entry != null && entry.getKey() != null && !entry.getKey().trim().isEmpty())
                {
                    final String key = entry.getKey().trim();
                    final String value = entry.getValue() != null ? entry.getValue().trim() : "";
                    desiredEntries.put(key, value);
                }
            }
        }

        final Path path = configDirectory.resolve(DEV_NEO_FILE);
        if (!Files.exists(path))
        {
            if (desiredEntries.isEmpty())
            {
                return;
            }

            Files.createDirectories(configDirectory);
            final List<String> lines = new ArrayList<>();
            lines.add("# Temporary local override properties (dev-neodymium.properties)");
            lines.add("# These properties take precedence over all standard property files.");
            lines.add("");
            for (final Map.Entry<String, String> entry : desiredEntries.entrySet())
            {
                lines.add(entry.getKey() + " = " + entry.getValue());
            }

            Files.write(path, lines, StandardCharsets.UTF_8);
            resetAiConfigurationQuietly();
            return;
        }

        final List<String> existingLines = Files.readAllLines(path, StandardCharsets.UTF_8);
        final List<String> newLines = new ArrayList<>(existingLines.size());
        final Set<String> processedKeys = new HashSet<>();
        boolean modified = false;

        for (final String line : existingLines)
        {
            final String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!"))
            {
                newLines.add(line);
                continue;
            }

            final Matcher activeMatcher = KEY_VALUE_PATTERN.matcher(line);
            if (activeMatcher.find())
            {
                final String key = activeMatcher.group(1).trim();
                if (!desiredEntries.containsKey(key) || processedKeys.contains(key))
                {
                    modified = true;
                    continue;
                }

                processedKeys.add(key);
                final String currentValue = activeMatcher.group(2).trim();
                final String newValue = desiredEntries.get(key);
                if (currentValue.equals(newValue))
                {
                    newLines.add(line);
                }
                else
                {
                    newLines.add(key + " = " + newValue);
                    modified = true;
                }
                continue;
            }

            newLines.add(line);
        }

        for (final Map.Entry<String, String> entry : desiredEntries.entrySet())
        {
            if (!processedKeys.contains(entry.getKey()))
            {
                newLines.add(entry.getKey() + " = " + entry.getValue());
                modified = true;
            }
        }

        if (!modified)
        {
            return;
        }

        Files.write(path, newLines, StandardCharsets.UTF_8);
        resetAiConfigurationQuietly();
    }

    private static void resetAiConfigurationQuietly()
    {
        try
        {
            AiConfiguration.resetInstance();
        }
        catch (final Throwable ignored)
        {
        }
    }

    /**
     * Appends a new browser profile to browser.properties.
     */
    public synchronized void addBrowserProfile(final String profileName, final String browserType) throws IOException
    {
        final Path path = configDirectory.resolve(BROWSER_FILE);
        final String sanitizedName = profileName.trim().replaceAll("[^a-zA-Z0-9_]", "_");
        final String cleanBrowser = (browserType != null && !browserType.trim().isEmpty()) ? browserType.trim().toLowerCase() : "chrome";

        final List<String> newLines = new ArrayList<>();
        newLines.add("");
        newLines.add("# Custom Browser Profile: " + profileName.trim());
        newLines.add("browserprofile." + sanitizedName + ".name = " + profileName.trim());
        newLines.add("browserprofile." + sanitizedName + ".browser = " + cleanBrowser);
        newLines.add("browserprofile." + sanitizedName + ".headless = true");

        if (Files.exists(path))
        {
            Files.write(path, newLines, StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        }
        else
        {
            Files.write(path, newLines, StandardCharsets.UTF_8);
        }
    }

    /**
     * Adds a new property to a specific browser profile in browser.properties.
     */
    public synchronized void addBrowserProperty(final String profileTag, final String propertyName, final String propertyValue) throws IOException
    {
        final String cleanTag = profileTag.trim();
        final String cleanProp = propertyName.trim();
        final String fullKey = "browserprofile." + cleanTag + "." + cleanProp;

        final Map<String, String> map = new HashMap<>();
        map.put(fullKey, propertyValue != null ? propertyValue.trim() : "");
        savePropertyFile(BROWSER_FILE, map, true);
    }
}



