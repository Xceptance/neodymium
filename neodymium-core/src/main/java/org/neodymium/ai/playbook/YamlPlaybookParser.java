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
package org.neodymium.ai.playbook;

import com.xceptance.neodymium.aura.AuraFileService;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.model.Playbook;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.resources.ClasspathResourceManager;
import org.neodymium.ai.resources.InMemoryResourceManager;
import org.neodymium.ai.resources.PlaybookResourceManager;
import org.neodymium.util.TagUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.Yaml;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Concrete implementation of {@link PlaybookParser} that parses playbooks
 * recursively from YAML files, resolving nested inclusions and checking for cycles.
 * <p>
 * Supported YAML formats:
 * <ul>
 *   <li><b>Consumer Format (Multiline Block):</b> {@code steps: |} multiline string block (primary natural language format).</li>
 *   <li><b>Consumer Format (String List):</b> {@code steps:} list of string instructions.</li>
 *   <li><b>Internal/Test Format (Structured Action Maps):</b> {@code steps:} list of maps containing {@code instruction} and {@code actions} list for single-file deterministic execution or test fixtures without a JSON companion.</li>
 *   <li><b>Inclusion Maps:</b> {@code steps:} list of maps containing {@code include: relative/path.yaml}.</li>
 * </ul>
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public final class YamlPlaybookParser implements PlaybookParser
{
    private static final Logger LOG = LoggerFactory.getLogger(YamlPlaybookParser.class);
    private static final ObjectMapper MAPPER = new ObjectMapper()
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /**
     * Pattern matching standard top-level YAML section keys at the start of lines.
     */
    private static final Pattern YAML_BLOCK_PATTERN = Pattern.compile(
        "(?m)^(steps|_steps|tags|_tags|data|_data|before|beforeEach|_beforeEach|_beforeAll|after|afterEach|_afterEach|_afterAll|inline|_include|include|playbook|actions|promptAddon|description|teardown|_meta|meta|_properties|properties):",
        Pattern.CASE_INSENSITIVE
    );

    /**
     * Constructs a default YamlPlaybookParser.
     */
    public YamlPlaybookParser()
    {
    }

    /**
     * Parses a playbook from a YAML resource identifier using the provided manager.
     * Starts the parsing recursion with an empty active inclusion stack.
     *
     * @param identifier the resource identifier of the playbook file
     * @param manager the resource manager to retrieve file input streams and resolve relative paths
     * @return the parsed Playbook instance
     * @throws IOException if an I/O error or recursive parsing error occurs
     */
    @Override
    public Playbook parse(final String identifier, final PlaybookResourceManager manager) throws IOException
    {
        return parse(identifier, manager, false);
    }

    @Override
    public Playbook parse(final String identifier, final PlaybookResourceManager manager, final boolean allowEmptySteps) throws IOException
    {
        final Playbook playbook = parseInternal(identifier, manager, allowEmptySteps);
        if (playbook != null)
        {
            setParentReferences(playbook.getBeforeSteps(), null);
            setParentReferences(playbook.getSteps(), null);
            setParentReferences(playbook.getAfterSteps(), null);
        }
        return playbook;
    }

    /**
     * Parses a playbook from raw string content using a default classpath resource manager.
     * Supports both plain line-by-line step instructions and structured YAML string content.
     *
     * @param content the raw playbook string content
     * @return the parsed Playbook instance
     * @throws IOException if parsing content fails
     */
    @Override
    public Playbook parseString(final String content) throws IOException
    {
        return parseString(content, new ClasspathResourceManager());
    }

    /**
     * Parses a playbook from raw string content using the provided resource manager.
     * Delegates to YAML parsing if structured YAML content is detected,
     * otherwise splits the content line-by-line into discrete steps.
     *
     * @param content the raw playbook string content
     * @param manager the resource manager to resolve nested includes
     * @return the parsed Playbook instance
     * @throws IOException if parsing content fails
     */
    @Override
    public Playbook parseString(final String content, final PlaybookResourceManager manager) throws IOException
    {
        return parseString(content, "inline.yaml", manager);
    }

    /**
     * Parses a playbook from raw string content using the provided resource manager and source identifier.
     * Using the real relative path as {@code sourceIdentifier} allows nested relative {@code _include:} paths
     * to resolve against the playbook's parent directory.
     *
     * @param content          the raw playbook string content
     * @param sourceIdentifier relative path or synthetic identifier of the playbook (falls back to {@code "inline.yaml"})
     * @param manager          the resource manager to resolve nested includes
     * @return the parsed Playbook instance
     * @throws IOException if parsing content fails
     */
    public Playbook parseString(final String content, final String sourceIdentifier, final PlaybookResourceManager manager) throws IOException
    {
        if (content == null || content.trim().isEmpty())
        {
            return new Playbook(Collections.emptyList(), Collections.emptyList());
        }

        final String trimmed = content.trim();
        if (trimmed.startsWith("---") || trimmed.startsWith("@") || trimmed.startsWith("#@") || YAML_BLOCK_PATTERN.matcher(trimmed).find())
        {
            final String effectiveIdentifier = (sourceIdentifier != null && !sourceIdentifier.isBlank())
                ? sourceIdentifier.trim().replace('\\', '/')
                : "inline.yaml";
            final InMemoryResourceManager stringManager = (manager != null)
                ? new InMemoryResourceManager(manager)
                : new InMemoryResourceManager(new ClasspathResourceManager());
            stringManager.write(effectiveIdentifier, content);
            return parse(effectiveIdentifier, stringManager);
        }

        final List<PlaybookStep> steps = new ArrayList<>();
        final String[] lines = content.split("\\r?\\n");
        for (final String line : lines)
        {
            final String lineTrimmed = line.trim();
            if (!lineTrimmed.isEmpty() && !lineTrimmed.startsWith("#"))
            {
                steps.add(new PlaybookStep(lineTrimmed));
            }
        }

        setParentReferences(steps, null);
        validateNoUnresolvedIncludeDirectives(steps, "inline string");
        return new Playbook(steps, Collections.emptyList());
    }

    private void setParentReferences(final List<PlaybookStep> steps, final PlaybookStep parent)
    {
        if (steps != null)
        {
            for (final PlaybookStep step : steps)
            {
                step.setParent(parent);
                if (step.hasSubSteps())
                {
                    normalizeCompositeModifiers(step);
                    setParentReferences(step.getSubSteps(), step);
                }
            }
        }
    }

    private void resetExecutionState(final List<PlaybookStep> steps)
    {
        if (steps != null)
        {
            for (final PlaybookStep step : steps)
            {
                if ((step.getRecordedStatus() == null || step.getRecordedStatus() == PlaybookStepStatus.PENDING)
                    && step.getStatus() != null && step.getStatus() != PlaybookStepStatus.PENDING)
                {
                    step.setRecordedStatus(step.getStatus());
                }
                if ((step.getRecordedFailureReason() == null || step.getRecordedFailureReason().isBlank())
                    && step.getFailureReason() != null && !step.getFailureReason().isBlank())
                {
                    step.setRecordedFailureReason(step.getFailureReason());
                }
                step.setStatus(PlaybookStepStatus.PENDING);
                step.setFailed(false);
                step.setFailureReason(null);
                step.setStartTimeMs(null);
                step.setDurationMs(null);
                if (step.hasSubSteps())
                {
                    resetExecutionState(step.getSubSteps());
                }
            }
        }
    }

    private void normalizeCompositeModifiers(final PlaybookStep step)
    {
        if (step.hasSubSteps())
        {
            final List<PlaybookStep> children = step.getSubSteps();

            final boolean hasBugChild = children.stream().anyMatch(PlaybookStep::isBug);
            final boolean hasNonBugChild = children.stream().anyMatch(sub -> !sub.isBug());
            if (hasBugChild && hasNonBugChild && step.isBug())
            {
                step.setBug(false);
                step.setBugDetails(null);
            }

            final boolean hasNoReplayChild = children.stream().anyMatch(PlaybookStep::isNoReplay);
            final boolean hasReplayChild = children.stream().anyMatch(sub -> !sub.isNoReplay());
            if (hasNoReplayChild && hasReplayChild && step.isNoReplay())
            {
                step.setNoReplay(false);
            }

            final boolean hasOptionalChild = children.stream().anyMatch(PlaybookStep::isOptional);
            final boolean hasNonOptionalChild = children.stream().anyMatch(sub -> !sub.isOptional());
            if (hasOptionalChild && hasNonOptionalChild && step.isOptional())
            {
                step.setOptional(false);
            }

            final boolean hasContinueChild = children.stream().anyMatch(PlaybookStep::isContinueOnError);
            final boolean hasNonContinueChild = children.stream().anyMatch(sub -> !sub.isContinueOnError());
            if (hasContinueChild && hasNonContinueChild && step.isContinueOnError())
            {
                step.setContinueOnError(false);
            }

            final boolean hasNoHealingChild = children.stream().anyMatch(PlaybookStep::isNoHealing);
            final boolean hasHealingChild = children.stream().anyMatch(sub -> !sub.isNoHealing());
            if (hasNoHealingChild && hasHealingChild && step.isNoHealing())
            {
                step.setNoHealing(false);
            }
        }
    }

    private Playbook parseInternal(final String identifier, final PlaybookResourceManager manager, final boolean allowEmptySteps) throws IOException
    {
        final LinkedHashSet<String> activeStack = new LinkedHashSet<>();
        final List<PlaybookStep> beforeSteps = new ArrayList<>();
        final List<PlaybookStep> steps = new ArrayList<>();
        final List<PlaybookStep> afterSteps = new ArrayList<>();
        final List<Map<String, SessionData.DataEntry>> dataSets = new ArrayList<>();

        if (identifier.endsWith(".json"))
        {
            // Try to find the companion YAML file
            String yamlPath = identifier.substring(0, identifier.length() - 5) + ".yaml";
            boolean yamlExists = false;
            try (final InputStream in = manager.read(yamlPath))
            {
                if (in != null)
                {
                    yamlExists = true;
                }
            }
            catch (final Exception e)
            {
                // ignore
            }

            if (!yamlExists)
            {
                yamlPath = identifier.substring(0, identifier.length() - 5) + ".yml";
                try (final InputStream in = manager.read(yamlPath))
                {
                    if (in != null)
                    {
                        yamlExists = true;
                    }
                }
                catch (final Exception e)
                {
                    // ignore
                }
            }

            if (yamlExists)
            {
                try
                {
                    final Playbook merged = parseAndMerge(identifier, yamlPath, manager);
                    if (merged != null && !merged.getAllSteps().isEmpty())
                    {
                        return merged;
                    }
                }
                catch (final Exception e)
                {
                    // Fall back to reading JSON recording directly
                }
            }
        }

        Map<String, String> promptAddons = new HashMap<>();
        String description = null;
        Map<String, List<String>> rootTags = Collections.emptyMap();
        if (!identifier.endsWith(".json"))
        {
            try (final InputStream in = manager.read(identifier))
            {
                if (in != null)
                {
                    final byte[] bytes = in.readAllBytes();
                    final String fileContent = new String(bytes, StandardCharsets.UTF_8);
                    final String normalizedContent = AuraFileService.preprocessYamlSteps(fileContent);
                    final Yaml yaml = new Yaml();
                    final Object loadedObject = yaml.load(normalizedContent);
                    if (loadedObject instanceof Map<?, ?> loadedMap)
                    {
                        @SuppressWarnings("unchecked")
                        final Map<String, Object> map = (Map<String, Object>) loadedMap;
                        promptAddons = parsePromptAddons(map);
                        if (map.get("description") instanceof String descStr && !descStr.isBlank())
                        {
                            description = descStr.trim();
                        }
                        final Object rawTags = map.get("tags") != null ? map.get("tags") : map.get("_tags");
                        rootTags = TagUtils.parseTags(rawTags);
                    }
                }
            }
            catch (final Exception e)
            {
                // ignore
            }
        }

        // Check if it is a JSON recording
        try (final InputStream in = manager.read(identifier))
        {
            if (in == null)
            {
                throw new IOException("Failed to load playbook: resource stream is null for " + identifier);
            }
            final byte[] bytes = in.readAllBytes();
            final String content = new String(bytes, StandardCharsets.UTF_8).trim();
            if (content.startsWith("[") || (content.startsWith("{") && identifier.endsWith(".json")))
            {
                try
                {
                    final List<PlaybookStep> parsedSteps;
                    if (content.startsWith("["))
                    {
                        parsedSteps = MAPPER.readValue(content, new TypeReference<List<PlaybookStep>>(){});
                    }
                    else
                    {
                        final JsonNode rootNode = MAPPER.readTree(content);
                        final JsonNode stepsNode = rootNode.has("steps") ? rootNode.get("steps")
                                : (rootNode.has("_steps") ? rootNode.get("_steps") : rootNode.get("recordedSteps"));
                        if (stepsNode != null && stepsNode.isArray())
                        {
                            parsedSteps = MAPPER.convertValue(stepsNode, new TypeReference<List<PlaybookStep>>(){});
                        }
                        else
                        {
                            parsedSteps = null;
                        }
                    }

                    if (parsedSteps != null && !isLegacyActionList(content, parsedSteps))
                    {
                        if (!allowEmptySteps && parsedSteps.isEmpty())
                        {
                            throw new IllegalArgumentException("Playbook cannot be empty: " + identifier + " parsed to 0 executable steps.");
                        }
                        for (final PlaybookStep s : parsedSteps)
                        {
                            if ("before".equalsIgnoreCase(s.getBlock()))
                            {
                                beforeSteps.add(s);
                            }
                            else if ("after".equalsIgnoreCase(s.getBlock()))
                            {
                                afterSteps.add(s);
                            }
                            else
                            {
                                steps.add(s);
                            }
                        }
                        setParentReferences(beforeSteps, null);
                        setParentReferences(steps, null);
                        setParentReferences(afterSteps, null);
                        resetExecutionState(beforeSteps);
                        resetExecutionState(steps);
                        resetExecutionState(afterSteps);
                        return new Playbook(beforeSteps, steps, afterSteps, dataSets, promptAddons, description, rootTags);
                    }
                }
                catch (final IllegalArgumentException e)
                {
                    throw e;
                }
                catch (final Exception e)
                {
                    LOG.error("Jackson exception parsing JSON step list for {}: ", identifier, e);
                    // Fall back to legacy Action list parsing
                }

                if (content.startsWith("["))
                {
                    final List<Action> actions = MAPPER.readValue(content, new TypeReference<List<Action>>(){});
                    final String fileName = new File(identifier).getName();
                    PlaybookStep currentStep = null;
                    if (actions != null)
                    {
                        for (final Action action : actions)
                        {
                            final String stepDesc = (action.getStepInstruction() != null && !action.getStepInstruction().trim().isEmpty())
                                ? action.getStepInstruction()
                                : action.getDescription();

                            final String stepFile = (action.getStepFile() != null && !action.getStepFile().trim().isEmpty())
                                ? action.getStepFile()
                                : fileName;

                            final int stepLine = action.getStepLine();

                            if (currentStep != null 
                                && Objects.equals(currentStep.getInstruction(), stepDesc)
                                && Objects.equals(currentStep.getSourceFile(), stepFile)
                                && currentStep.getLineNumber() == stepLine)
                            {
                                currentStep.getActions().add(action);
                                if (action.getStepScreenshotHash() != null && !action.getStepScreenshotHash().isEmpty())
                                {
                                    currentStep.setScreenshotHash(action.getStepScreenshotHash());
                                }
                            }
                            else
                            {
                                currentStep = new PlaybookStep(stepDesc);
                                currentStep.setBlock("steps");
                                currentStep.getActions().add(action);
                                currentStep.setSourceFile(stepFile);
                                if (stepFile != null && (stepFile.contains("/") || stepFile.contains("\\")))
                                {
                                    currentStep.setSourcePath(stepFile.replace('\\', '/'));
                                }
                                else if (action.getStepFile() == null || action.getStepFile().trim().isEmpty() || Objects.equals(stepFile, fileName))
                                {
                                    currentStep.setSourcePath(identifier);
                                }
                                if (stepLine != -1)
                                {
                                    currentStep.setLineNumber(stepLine);
                                }
                                if (action.getStepScreenshotHash() != null && !action.getStepScreenshotHash().isEmpty())
                                {
                                    currentStep.setScreenshotHash(action.getStepScreenshotHash());
                                }
                                steps.add(currentStep);
                            }
                        }
                    }
                    return new Playbook(beforeSteps, steps, afterSteps, dataSets, promptAddons, description, rootTags);
                }
            }
        }

        parseRecursive(identifier, manager, activeStack, beforeSteps, steps, afterSteps, dataSets, "steps");

        if (!allowEmptySteps && beforeSteps.isEmpty() && steps.isEmpty() && afterSteps.isEmpty())
        {
            throw new IllegalArgumentException("Playbook cannot be empty: " + identifier + " parsed to 0 executable steps.");
        }

        validateNoUnresolvedIncludeDirectives(beforeSteps, identifier);
        validateNoUnresolvedIncludeDirectives(steps, identifier);
        validateNoUnresolvedIncludeDirectives(afterSteps, identifier);

        return new Playbook(beforeSteps, steps, afterSteps, dataSets, promptAddons, description, rootTags);
    }

    private Map<String, String> parsePromptAddons(final Map<String, Object> loadedMap)
    {
        final Map<String, String> addons = new HashMap<>();
        if (loadedMap == null)
        {
            return addons;
        }

        for (final Map.Entry<String, Object> entry : loadedMap.entrySet())
        {
            final String key = entry.getKey();
            if (key.startsWith("promptAddon.") && entry.getValue() instanceof String)
            {
                final String type = key.substring("promptAddon.".length());
                addons.put(type, (String) entry.getValue());
            }
            else if (key.equals("promptAddon") && entry.getValue() instanceof String)
            {
                addons.put("default", (String) entry.getValue());
            }
        }

        final Object promptAddonObj = loadedMap.get("promptAddon");
        if (promptAddonObj instanceof Map)
        {
            parseAddonMap((Map<?, ?>) promptAddonObj, addons);
        }

        return addons;
    }

    private void parseAddonMap(final Map<?, ?> sourceMap, final Map<String, String> targetMap)
    {
        for (final Map.Entry<?, ?> entry : sourceMap.entrySet())
        {
            final String subKey = String.valueOf(entry.getKey());
            if (entry.getValue() instanceof String)
            {
                targetMap.put(subKey, (String) entry.getValue());
            }
        }
    }

    /**
     * Helper method to parse a playbook YAML file recursively.
     * Manages cycle detection by tracking resolved paths in the active stack.
     *
     * @param identifier the current resource identifier to parse
     * @param manager the resource manager
     * @param activeStack the set of identifiers currently in the active recursive resolution path
     * @param outSteps the output steps list to add parsed steps to
     * @param outDataSets the output datasets list to add parsed data parameters to
     * @throws IOException if circular dependencies or I/O failures are encountered
     */
    @SuppressWarnings("unchecked")
    private void parseRecursive(
        final String identifier,
        final PlaybookResourceManager manager,
        final LinkedHashSet<String> activeStack,
        final List<PlaybookStep> outBeforeSteps,
        final List<PlaybookStep> outSteps,
        final List<PlaybookStep> outAfterSteps,
        final List<Map<String, SessionData.DataEntry>> outDataSets,
        final String defaultBlock) throws IOException
    {
        // 1. Cycle detection: if current path is already in the active stack, fail immediately
        if (!activeStack.add(identifier))
        {
            throw new IOException("Circular inclusion loop detected: " 
                + String.join(" -> ", activeStack) + " -> " + identifier);
        }

        try (final InputStream in = manager.read(identifier))
        {
            if (in == null)
            {
                throw new IOException("Failed to load playbook: resource stream is null for " + identifier);
            }

            final byte[] bytes = in.readAllBytes();
            final String fileContent = new String(bytes, StandardCharsets.UTF_8);
            final String normalizedContent = AuraFileService.preprocessYamlSteps(fileContent);
            final String fileName = new File(identifier).getName();

            final Yaml yaml = new Yaml();
            final Object loadedObject;
            try
            {
                loadedObject = yaml.load(normalizedContent);
            }
            catch (final Exception e)
            {
                if (e.getMessage() != null && (e.getMessage().contains("while parsing a block mapping") || e.getMessage().contains("while parsing a block collection")))
                {
                    throw new IOException("Error parsing YAML in playbook " + fileName + ": in YAML, square brackets '[...]' and colons (':') indicate flow sequences or mappings. "
                        + "If your step contains CSS attribute selectors or colons, wrap the step instruction in quotes. "
                        + "Original error: " + e.getMessage(), e);
                }
                throw new IOException("Failed to parse YAML playbook " + fileName + ": " + e.getMessage(), e);
            }

            if (loadedObject == null)
            {
                return;
            }

            if (loadedObject instanceof Map<?, ?> loadedMap)
            {
                // 1. Root-level properties and tags
                final Map<String, String> rootProperties = new HashMap<>();
                parseAndFlattenProperties(loadedMap.get("_properties"), rootProperties);
                parseAndFlattenProperties(loadedMap.get("properties"), rootProperties);

                final Object rawRootTags = loadedMap.get("tags") != null ? loadedMap.get("tags") : loadedMap.get("_tags");
                final Map<String, List<String>> fileRootTags = TagUtils.parseTags(rawRootTags);

                // 2. Parse datasets ('data' or '_data')
                Object rawData = loadedMap.get("data");
                if (rawData == null)
                {
                    rawData = loadedMap.get("_data");
                }

                if (rawData instanceof List)
                {
                    for (final Object entry : (List<?>) rawData)
                    {
                        if (entry instanceof Map<?, ?> mapRow)
                        {
                            parseDatasetRow(mapRow, rootProperties, fileRootTags, loadedMap.get("_meta"), fileName, identifier, outDataSets);
                        }
                    }
                }
                else if (rawData instanceof Map<?, ?> mapRow)
                {
                    parseDatasetRow(mapRow, rootProperties, fileRootTags, loadedMap.get("_meta"), fileName, identifier, outDataSets);
                }
                else if (loadedMap.containsKey("_meta") || !rootProperties.isEmpty() || !fileRootTags.isEmpty())
                {
                    final Map<String, SessionData.DataEntry> datasetMap = new HashMap<>();
                    for (final Map.Entry<String, String> propEntry : rootProperties.entrySet())
                    {
                        datasetMap.put(
                            propEntry.getKey(),
                            new SessionData.DataEntry(
                                propEntry.getValue(),
                                SessionData.isSensitivePropertyEntry(propEntry.getKey(), propEntry.getValue())
                            )
                        );
                    }
                    final Map<String, List<String>> resolvedTags = TagUtils.resolveTags(fileRootTags, null);
                    if (!resolvedTags.isEmpty())
                    {
                        datasetMap.put("tags", new SessionData.DataEntry(resolvedTags, false));
                    }
                    injectMetaEntries(datasetMap, loadedMap.get("_meta"), fileName, identifier);
                    outDataSets.add(datasetMap);
                }

                final int[] searchOffset = new int[]{0};

                // 3. Parse before, steps, and after blocks
                final String[] beforeKeys = {"before", "beforeEach", "_beforeEach", "_beforeAll"};
                for (final String key : beforeKeys)
                {
                    parseStepBlock(loadedMap.get(key), identifier, fileName, fileContent, manager, activeStack, outBeforeSteps, outDataSets, searchOffset, "before");
                }

                final String[] stepKeys = {"steps", "_steps"};
                for (final String key : stepKeys)
                {
                    parseStepBlock(loadedMap.get(key), identifier, fileName, fileContent, manager, activeStack, outSteps, outDataSets, searchOffset, "steps");
                }

                final String[] afterKeys = {"after", "afterEach", "_afterEach", "_afterAll"};
                for (final String key : afterKeys)
                {
                    parseStepBlock(loadedMap.get(key), identifier, fileName, fileContent, manager, activeStack, outAfterSteps, outDataSets, searchOffset, "after");
                }

                if (outBeforeSteps.isEmpty() && outSteps.isEmpty() && outAfterSteps.isEmpty() && (loadedMap.containsKey("_include") || loadedMap.containsKey("include")))
                {
                    final String actualIncludeKey = loadedMap.containsKey("_include") ? "_include" : "include";
                    final String includeRelativePath = String.valueOf(loadedMap.get(actualIncludeKey));
                    final String resolvedIdentifier = manager.resolveInclude(identifier, includeRelativePath);

                    parseRecursive(resolvedIdentifier, manager, activeStack, outBeforeSteps, outSteps, outAfterSteps, outDataSets, defaultBlock);
                }
            }
            else if (loadedObject instanceof List<?> || loadedObject instanceof String)
            {
                final int[] searchOffset = new int[]{0};
                final String targetBlock = (defaultBlock != null && !defaultBlock.isBlank()) ? defaultBlock : "steps";
                final List<PlaybookStep> targetList = "before".equalsIgnoreCase(targetBlock) ? outBeforeSteps
                    : "after".equalsIgnoreCase(targetBlock) ? outAfterSteps
                    : outSteps;
                parseStepBlock(loadedObject, identifier, fileName, fileContent, manager, activeStack, targetList, outDataSets, searchOffset, targetBlock);
            }
        }
        finally
        {
            // Pop the identifier off the stack once its children are fully parsed
            activeStack.remove(identifier);
        }
    }

    private void parseRecursiveFragment(
        final String identifier,
        final PlaybookResourceManager manager,
        final LinkedHashSet<String> activeStack,
        final List<PlaybookStep> outSteps,
        final List<Map<String, SessionData.DataEntry>> outDataSets,
        final String blockName) throws IOException
    {
        final List<PlaybookStep> subBefore = new ArrayList<>();
        final List<PlaybookStep> subSteps = new ArrayList<>();
        final List<PlaybookStep> subAfter = new ArrayList<>();
        parseRecursive(identifier, manager, activeStack, subBefore, subSteps, subAfter, outDataSets, blockName);
        for (final PlaybookStep s : subBefore)
        {
            s.setBlock(blockName);
            outSteps.add(s);
        }
        for (final PlaybookStep s : subSteps)
        {
            s.setBlock(blockName);
            outSteps.add(s);
        }
        for (final PlaybookStep s : subAfter)
        {
            s.setBlock(blockName);
            outSteps.add(s);
        }
    }

    @SuppressWarnings("unchecked")
    private void parseStepBlock(
        final Object rawSteps,
        final String identifier,
        final String fileName,
        final String fileContent,
        final PlaybookResourceManager manager,
        final LinkedHashSet<String> activeStack,
        final List<PlaybookStep> outSteps,
        final List<Map<String, SessionData.DataEntry>> outDataSets,
        final int[] searchOffset,
        final String blockName) throws IOException
    {
        final String effBlock = blockName != null && !blockName.isBlank() ? blockName : "steps";

        if (rawSteps instanceof List)
        {
            for (final Object stepItem : (List<?>) rawSteps)
            {
                if (stepItem instanceof String)
                {
                    final String str = ((String) stepItem).trim();
                    if (str.contains("\n"))
                    {
                        if (isFoldedScalarStep(fileContent, str, (searchOffset != null && searchOffset.length > 0) ? searchOffset[0] : 0))
                        {
                            final String[] subLines = str.split("\\r?\\n");
                            String firstPrompt = null;
                            for (final String subLine : subLines)
                            {
                                final String trimmed = subLine.trim();
                                if (trimmed.isEmpty() || trimmed.startsWith("#"))
                                {
                                    continue;
                                }
                                final String unbulleted = (trimmed.startsWith("- ") || trimmed.startsWith("* "))
                                    ? trimmed.substring(2).trim()
                                    : trimmed;
                                if (!unbulleted.isEmpty() && !unbulleted.startsWith("#"))
                                {
                                    firstPrompt = unbulleted;
                                    break;
                                }
                            }
                            final String parentInstruction = resolveParentInstruction(fileContent, str, (searchOffset != null && searchOffset.length > 0) ? searchOffset[0] : 0, firstPrompt);
                            final PlaybookStep parentStep = new PlaybookStep(parentInstruction);
                            parentStep.setBlock(effBlock);
                            initStepLocation(parentStep, identifier, fileName, fileContent, parentInstruction, searchOffset);

                            for (final String subLine : subLines)
                            {
                                final String trimmed = subLine.trim();
                                if (trimmed.isEmpty() || trimmed.startsWith("#"))
                                {
                                    continue;
                                }
                                final String unbulleted = (trimmed.startsWith("- ") || trimmed.startsWith("* "))
                                    ? trimmed.substring(2).trim()
                                    : trimmed;
                                if (unbulleted.isEmpty() || unbulleted.startsWith("#"))
                                {
                                    continue;
                                }
                                final PlaybookStep childStep = new PlaybookStep(unbulleted);
                                childStep.setBlock(effBlock);
                                childStep.setParent(parentStep);
                                initStepLocation(childStep, identifier, fileName, fileContent, unbulleted, searchOffset);
                                parentStep.getSubSteps().add(childStep);
                            }

                            if (!parentStep.getSubSteps().isEmpty())
                            {
                                outSteps.add(parentStep);
                            }
                        }
                        else
                        {
                            parseStepBlock(str, identifier, fileName, fileContent, manager, activeStack, outSteps, outDataSets, searchOffset, effBlock);
                        }
                    }
                    else if (str.startsWith("_include:") || str.startsWith("include:"))
                    {
                        final int colonIdx = str.indexOf(':');
                        final String includeRelativePath = str.substring(colonIdx + 1).trim();
                        final String resolvedIdentifier = manager.resolveInclude(identifier, includeRelativePath);

                        parseRecursiveFragment(resolvedIdentifier, manager, activeStack, outSteps, outDataSets, effBlock);
                    }
                    else
                    {
                        final PlaybookStep step = new PlaybookStep(str);
                        step.setBlock(effBlock);
                        initStepLocation(step, identifier, fileName, fileContent, str, searchOffset);
                        outSteps.add(step);
                    }
                }
                else if (stepItem instanceof Map)
                {
                    final Map<?, ?> mapStep = (Map<?, ?>) stepItem;
                    if (mapStep.containsKey("_include") || mapStep.containsKey("include"))
                    {
                        final String actualIncludeKey = mapStep.containsKey("_include") ? "_include" : "include";
                        final String includeRelativePath = String.valueOf(mapStep.get(actualIncludeKey));
                        final String resolvedIdentifier = manager.resolveInclude(identifier, includeRelativePath);

                        parseRecursiveFragment(resolvedIdentifier, manager, activeStack, outSteps, outDataSets, effBlock);
                    }
                    else if (mapStep.containsKey("instruction") || mapStep.containsKey("promptLine") || mapStep.containsKey("step"))
                    {
                        final String instruction = mapStep.containsKey("instruction")
                            ? String.valueOf(mapStep.get("instruction"))
                            : (mapStep.containsKey("promptLine") ? String.valueOf(mapStep.get("promptLine")) : String.valueOf(mapStep.get("step")));
                        final PlaybookStep step = new PlaybookStep(instruction);
                        step.setBlock(effBlock);
                        initStepLocation(step, identifier, fileName, fileContent, instruction, searchOffset);

                        final Object rawActions = mapStep.get("actions");
                        if (rawActions instanceof List)
                        {
                            for (final Object actObj : (List<?>) rawActions)
                            {
                                if (actObj instanceof Map)
                                {
                                    try
                                    {
                                        final Action action = MAPPER.convertValue(actObj, Action.class);
                                        step.getActions().add(action);
                                    }
                                    catch (final Exception e)
                                    {
                                        throw new IllegalArgumentException("Failed to parse action in step: " + instruction, e);
                                    }
                                }
                            }
                        }

                        final Object rawSubSteps = mapStep.containsKey("subSteps") ? mapStep.get("subSteps") : mapStep.get("steps");
                        if (rawSubSteps != null)
                        {
                            parseStepBlock(rawSubSteps, identifier, fileName, fileContent, manager, activeStack, step.getSubSteps(), outDataSets, searchOffset, effBlock);
                        }

                        outSteps.add(step);
                    }
                    else if (mapStep.size() == 1)
                    {
                        final Map.Entry<?, ?> entry = mapStep.entrySet().iterator().next();
                        final Object val = entry.getValue();
                        if (val instanceof List || val instanceof Map)
                        {
                            String parentInstruction = String.valueOf(entry.getKey()).trim();
                            if (parentInstruction.endsWith(":") && !parentInstruction.startsWith("http:") && !parentInstruction.startsWith("https:"))
                            {
                                parentInstruction = parentInstruction.substring(0, parentInstruction.length() - 1).trim();
                            }
                            final PlaybookStep step = new PlaybookStep(parentInstruction);
                            step.setBlock(effBlock);
                            initStepLocation(step, identifier, fileName, fileContent, String.valueOf(entry.getKey()), searchOffset);

                            if (val != null)
                            {
                                parseStepBlock(val, identifier, fileName, fileContent, manager, activeStack, step.getSubSteps(), outDataSets, searchOffset, effBlock);
                            }
                            outSteps.add(step);
                        }
                        else
                        {
                            final String keyStr = String.valueOf(entry.getKey()).trim();
                            final String valStr = val != null ? String.valueOf(val).trim() : "";
                            final String fullText = valStr.isEmpty() ? keyStr : keyStr + ": " + valStr;

                            if (fullText.startsWith("_include:") || fullText.startsWith("include:"))
                            {
                                final int colonIdx = fullText.indexOf(':');
                                final String includeRelativePath = fullText.substring(colonIdx + 1).trim();
                                final String resolvedIdentifier = manager.resolveInclude(identifier, includeRelativePath);

                                parseRecursiveFragment(resolvedIdentifier, manager, activeStack, outSteps, outDataSets, effBlock);
                            }
                            else
                            {
                                final PlaybookStep step = new PlaybookStep(fullText);
                                step.setBlock(effBlock);
                                initStepLocation(step, identifier, fileName, fileContent, keyStr, searchOffset);
                                outSteps.add(step);
                            }
                        }
                    }
                    else
                    {
                        throw new IllegalArgumentException("Invalid playbook step format in file: " + fileName 
                            + ". Expected string step, 'include' map, or 'instruction' map, but found map keys: " + mapStep.keySet());
                    }
                }
                else if (stepItem instanceof List)
                {
                    parseStepBlock(stepItem, identifier, fileName, fileContent, manager, activeStack, outSteps, outDataSets, searchOffset, effBlock);
                }
                else
                {
                    throw new IllegalArgumentException("Invalid playbook step item type in file: " + fileName 
                        + ". Expected string, map, or nested list, but found: " + (stepItem != null ? stepItem.getClass().getName() : "null"));
                }
            }
        }
        else if (rawSteps instanceof String)
        {
            final String[] lines = ((String) rawSteps).split("\\r?\\n");
            PlaybookStep currentParentStep = null;
            PlaybookStep arrowParentStep = null;
            boolean inArrowSubsteps = false;
            boolean arrowParentNeedsName = false;
            int parentIndent = -1;

            for (final String line : lines)
            {
                final String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#"))
                {
                    continue;
                }

                int indent = 0;
                while (indent < line.length() && (line.charAt(indent) == ' ' || line.charAt(indent) == '\t'))
                {
                    indent++;
                }

                final boolean isArrowMarker = trimmed.startsWith("->-")
                    || trimmed.matches("^-\\s*->-[^\r\n]*$")
                    || trimmed.startsWith("->");

                final boolean startsWithDash = trimmed.startsWith("- ")
                    || trimmed.startsWith("* ")
                    || (trimmed.startsWith("-") && !isArrowMarker)
                    || (trimmed.startsWith("*") && !isArrowMarker);

                if (inArrowSubsteps)
                {
                    if (isArrowMarker || indent < parentIndent || startsWithDash)
                    {
                        inArrowSubsteps = false;
                        arrowParentStep = null;
                        currentParentStep = null;
                        arrowParentNeedsName = false;
                        parentIndent = -1;
                    }
                    else if (trimmed.startsWith("_include:") || trimmed.startsWith("include:"))
                    {
                        final int colonIdx = trimmed.indexOf(':');
                        final String includeRelativePath = trimmed.substring(colonIdx + 1).trim();
                        final String resolvedIdentifier = manager.resolveInclude(identifier, includeRelativePath);
                        final List<PlaybookStep> includedSteps = new ArrayList<>();
                        parseRecursiveFragment(resolvedIdentifier, manager, activeStack, includedSteps, outDataSets, effBlock);
                        for (final PlaybookStep includedStep : includedSteps)
                        {
                            if (includedStep != null)
                            {
                                includedStep.setBlock(effBlock);
                                includedStep.setParent(arrowParentStep);
                                arrowParentStep.getSubSteps().add(includedStep);
                                if (arrowParentNeedsName && includedStep.getInstruction() != null && !includedStep.getInstruction().isBlank())
                                {
                                    arrowParentStep.setInstruction("Substeps begining with " + includedStep.getInstruction());
                                    arrowParentNeedsName = false;
                                }
                            }
                        }
                        continue;
                    }
                    else
                    {
                        final String unbulleted = (trimmed.startsWith("- ") || trimmed.startsWith("* "))
                            ? trimmed.substring(2).trim()
                            : trimmed;

                        if (!unbulleted.isEmpty() && !unbulleted.startsWith("#"))
                        {
                            final PlaybookStep childStep = new PlaybookStep(unbulleted);
                            childStep.setBlock(effBlock);
                            childStep.setParent(arrowParentStep);
                            initStepLocation(childStep, identifier, fileName, fileContent, unbulleted, searchOffset);
                            arrowParentStep.getSubSteps().add(childStep);
                            if (arrowParentNeedsName)
                            {
                                arrowParentStep.setInstruction("Substeps begining with " + unbulleted);
                                arrowParentNeedsName = false;
                            }
                        }
                        continue;
                    }
                }

                final String unbulleted = (trimmed.startsWith("- ") || trimmed.startsWith("* "))
                    ? trimmed.substring(2).trim()
                    : trimmed;

                if (unbulleted.isEmpty() || unbulleted.startsWith("#"))
                {
                    continue;
                }

                if (unbulleted.startsWith("_include:") || unbulleted.startsWith("include:"))
                {
                    final int colonIdx = unbulleted.indexOf(':');
                    final String includeRelativePath = unbulleted.substring(colonIdx + 1).trim();
                    final String resolvedIdentifier = manager.resolveInclude(identifier, includeRelativePath);

                    if (currentParentStep != null && indent > parentIndent)
                    {
                        final List<PlaybookStep> includedSteps = new ArrayList<>();
                        parseRecursiveFragment(resolvedIdentifier, manager, activeStack, includedSteps, outDataSets, effBlock);
                        for (final PlaybookStep includedStep : includedSteps)
                        {
                            if (includedStep != null)
                            {
                                includedStep.setBlock(effBlock);
                                includedStep.setParent(currentParentStep);
                                currentParentStep.getSubSteps().add(includedStep);
                            }
                        }
                    }
                    else
                    {
                        parseRecursiveFragment(resolvedIdentifier, manager, activeStack, outSteps, outDataSets, effBlock);
                        currentParentStep = null;
                        arrowParentStep = null;
                        inArrowSubsteps = false;
                        arrowParentNeedsName = false;
                        parentIndent = -1;
                    }
                    continue;
                }
                else if (isArrowMarker)
                {
                    final int offset = (searchOffset != null && searchOffset.length > 0) ? searchOffset[0] : 0;
                    final String comment = resolvePrecedingComment(fileContent, trimmed, offset);
                    final String parentInstruction;
                    if (comment != null && !comment.isEmpty())
                    {
                        parentInstruction = comment;
                        arrowParentNeedsName = false;
                    }
                    else
                    {
                        parentInstruction = "Substeps begining with ";
                        arrowParentNeedsName = true;
                    }

                    final PlaybookStep parentStep = new PlaybookStep(parentInstruction);
                    parentStep.setBlock(effBlock);
                    initStepLocation(parentStep, identifier, fileName, fileContent, parentInstruction, searchOffset);
                    outSteps.add(parentStep);
                    currentParentStep = parentStep;
                    arrowParentStep = parentStep;
                    inArrowSubsteps = true;
                    parentIndent = indent;

                    String inline = "";
                    final Matcher foldedMatcher = Pattern.compile("^-\\s*->-[ \\t]*(.*)$").matcher(trimmed);
                    if (foldedMatcher.matches())
                    {
                        inline = foldedMatcher.group(1).trim();
                    }
                    else if (trimmed.startsWith("->-"))
                    {
                        inline = trimmed.substring(3).trim();
                    }
                    else if (trimmed.startsWith("->"))
                    {
                        inline = trimmed.substring(2).trim();
                    }

                    if (!inline.isEmpty() && !inline.startsWith("#"))
                    {
                        final PlaybookStep childStep = new PlaybookStep(inline);
                        childStep.setBlock(effBlock);
                        childStep.setParent(parentStep);
                        initStepLocation(childStep, identifier, fileName, fileContent, inline, searchOffset);
                        parentStep.getSubSteps().add(childStep);
                        if (arrowParentNeedsName)
                        {
                            parentStep.setInstruction("Substeps begining with " + inline);
                            arrowParentNeedsName = false;
                        }
                    }
                }
                else if (trimmed.matches("^-\\s*[|>]-[^\r\n]*$") || trimmed.matches("^[|>]-[^\r\n]*$"))
                {
                    final String parentInstruction = resolveParentInstruction(fileContent, trimmed, (searchOffset != null && searchOffset.length > 0) ? searchOffset[0] : 0);
                    final PlaybookStep parentStep = new PlaybookStep(parentInstruction);
                    parentStep.setBlock(effBlock);
                    initStepLocation(parentStep, identifier, fileName, fileContent, parentInstruction, searchOffset);
                    outSteps.add(parentStep);
                    currentParentStep = parentStep;
                    arrowParentStep = null;
                    inArrowSubsteps = false;
                    arrowParentNeedsName = false;
                    parentIndent = indent;

                    String inline = "";
                    final Matcher foldedMatcher = Pattern.compile("^-\\s*[|>]-[ \\t]*(.*)$").matcher(trimmed);
                    if (foldedMatcher.matches())
                    {
                        inline = foldedMatcher.group(1).trim();
                    }
                    else if (trimmed.startsWith(">-") || trimmed.startsWith("|-"))
                    {
                        inline = trimmed.substring(2).trim();
                    }

                    if (!inline.isEmpty() && !inline.startsWith("#"))
                    {
                        final PlaybookStep childStep = new PlaybookStep(inline);
                        childStep.setBlock(effBlock);
                        childStep.setParent(parentStep);
                        initStepLocation(childStep, identifier, fileName, fileContent, inline, searchOffset);
                        parentStep.getSubSteps().add(childStep);
                    }
                }
                else
                {
                    if (currentParentStep != null && indent > parentIndent)
                    {
                        final PlaybookStep childStep = new PlaybookStep(unbulleted);
                        childStep.setBlock(effBlock);
                        childStep.setParent(currentParentStep);
                        initStepLocation(childStep, identifier, fileName, fileContent, line, searchOffset);
                        currentParentStep.getSubSteps().add(childStep);
                    }
                    else
                    {
                        String parentInstruction = unbulleted;
                        if (parentInstruction.endsWith(":") && !parentInstruction.startsWith("http:") && !parentInstruction.startsWith("https:"))
                        {
                            parentInstruction = parentInstruction.substring(0, parentInstruction.length() - 1).trim();
                        }
                        final PlaybookStep step = new PlaybookStep(parentInstruction);
                        step.setBlock(effBlock);
                        initStepLocation(step, identifier, fileName, fileContent, line, searchOffset);
                        outSteps.add(step);
                        currentParentStep = step;
                        arrowParentStep = null;
                        inArrowSubsteps = false;
                        arrowParentNeedsName = false;
                        parentIndent = indent;
                    }
                }
            }
        }
    }

    private boolean isFoldedScalarStep(final String fileContent, final String blockContent, final int fromIndex)
    {
        if (fileContent == null || blockContent == null || blockContent.isEmpty())
        {
            return false;
        }

        final String firstLine = blockContent.split("\\r?\\n")[0].trim();
        int idx = fileContent.indexOf(firstLine, Math.max(0, fromIndex));
        if (idx == -1 && fromIndex > 0)
        {
            idx = fileContent.indexOf(firstLine);
        }

        if (idx == -1)
        {
            return false;
        }

        int searchPos = idx - 1;
        while (searchPos >= 0 && (fileContent.charAt(searchPos) == ' ' || fileContent.charAt(searchPos) == '\t' || fileContent.charAt(searchPos) == '\r' || fileContent.charAt(searchPos) == '\n'))
        {
            searchPos--;
        }

        if (searchPos < 0)
        {
            return false;
        }

        final int lineEnd = searchPos + 1;
        int lineStart = searchPos;
        while (lineStart > 0 && fileContent.charAt(lineStart - 1) != '\n' && fileContent.charAt(lineStart - 1) != '\r')
        {
            lineStart--;
        }

        final String precedingLine = fileContent.substring(lineStart, lineEnd).trim();
        return precedingLine.matches("^-\\s*>-[^\r\n]*$") || precedingLine.matches("^-\\s*->-[^\r\n]*$");
    }

    private String resolvePrecedingComment(final String fileContent, final String targetMarker, final int fromIndex)
    {
        if (fileContent == null || targetMarker == null || targetMarker.isEmpty())
        {
            return null;
        }

        int idx = fileContent.indexOf(targetMarker, Math.max(0, fromIndex));
        if (idx == -1 && (targetMarker.startsWith("- |-") || targetMarker.startsWith("- >-")))
        {
            final String target = targetMarker.startsWith("- |-") ? "- >-" + targetMarker.substring(4) : "- |-" + targetMarker.substring(4);
            idx = fileContent.indexOf(target, Math.max(0, fromIndex));
            if (idx == -1 && fromIndex > 0)
            {
                idx = fileContent.indexOf(target);
            }
        }
        else if (idx == -1 && (targetMarker.startsWith("|-") || targetMarker.startsWith(">-")))
        {
            final String target = targetMarker.startsWith("|-") ? ">-" + targetMarker.substring(2) : "|-" + targetMarker.substring(2);
            idx = fileContent.indexOf(target, Math.max(0, fromIndex));
            if (idx == -1 && fromIndex > 0)
            {
                idx = fileContent.indexOf(target);
            }
        }
        else if (idx == -1 && fromIndex > 0)
        {
            idx = fileContent.indexOf(targetMarker);
        }

        if (idx == -1)
        {
            return null;
        }

        int searchPos = idx - 1;
        while (searchPos >= 0 && (fileContent.charAt(searchPos) == ' ' || fileContent.charAt(searchPos) == '\t' || fileContent.charAt(searchPos) == '\r' || fileContent.charAt(searchPos) == '\n'))
        {
            searchPos--;
        }

        if (searchPos < 0)
        {
            return null;
        }

        final int lineEnd = searchPos + 1;
        int lineStart = searchPos;
        while (lineStart > 0 && fileContent.charAt(lineStart - 1) != '\n' && fileContent.charAt(lineStart - 1) != '\r')
        {
            lineStart--;
        }

        final String prevLine = fileContent.substring(lineStart, lineEnd).trim();
        final int hashIdx = prevLine.indexOf('#');
        if (hashIdx >= 0)
        {
            final String comment = prevLine.substring(hashIdx + 1).trim();
            if (!comment.isEmpty())
            {
                return comment;
            }
        }
        else if (prevLine.startsWith("- >-") || prevLine.startsWith("->-") || prevLine.startsWith(">-") || prevLine.startsWith("|-") || prevLine.startsWith("- |-"))
        {
            int priorPos = lineStart - 1;
            while (priorPos >= 0 && (fileContent.charAt(priorPos) == ' ' || fileContent.charAt(priorPos) == '\t' || fileContent.charAt(priorPos) == '\r' || fileContent.charAt(priorPos) == '\n'))
            {
                priorPos--;
            }
            if (priorPos >= 0)
            {
                final int priorEnd = priorPos + 1;
                int priorStart = priorPos;
                while (priorStart > 0 && fileContent.charAt(priorStart - 1) != '\n' && fileContent.charAt(priorStart - 1) != '\r')
                {
                    priorStart--;
                }
                final String priorLine = fileContent.substring(priorStart, priorEnd).trim();
                if (priorLine.startsWith("#"))
                {
                    final String comment = priorLine.substring(1).trim();
                    if (!comment.isEmpty())
                    {
                        return comment;
                    }
                }
            }
        }
        return null;
    }

    private boolean isPrecedingArrowMarker(final String fileContent, final String blockContent, final int fromIndex)
    {
        if (fileContent == null || blockContent == null || blockContent.isEmpty())
        {
            return false;
        }
        final String firstLine = blockContent.split("\\r?\\n")[0].trim();
        int idx = fileContent.indexOf(firstLine, Math.max(0, fromIndex));
        if (idx == -1 && fromIndex > 0)
        {
            idx = fileContent.indexOf(firstLine);
        }
        if (idx == -1)
        {
            return false;
        }
        int searchPos = idx - 1;
        while (searchPos >= 0 && (fileContent.charAt(searchPos) == ' ' || fileContent.charAt(searchPos) == '\t' || fileContent.charAt(searchPos) == '\r' || fileContent.charAt(searchPos) == '\n'))
        {
            searchPos--;
        }
        if (searchPos < 0)
        {
            return false;
        }
        final int lineEnd = searchPos + 1;
        int lineStart = searchPos;
        while (lineStart > 0 && fileContent.charAt(lineStart - 1) != '\n' && fileContent.charAt(lineStart - 1) != '\r')
        {
            lineStart--;
        }
        final String precedingLine = fileContent.substring(lineStart, lineEnd).trim();
        return precedingLine.startsWith("->-") || precedingLine.matches("^-\\s*->-[^\r\n]*$") || precedingLine.startsWith("->");
    }

    private String resolveParentInstruction(final String fileContent, final String blockContent, final int fromIndex, final String firstSubstepPrompt)
    {
        if (fileContent == null || blockContent == null || blockContent.isEmpty())
        {
            return (firstSubstepPrompt != null && !firstSubstepPrompt.isEmpty())
                ? "Substeps begining with " + firstSubstepPrompt
                : "Detailed verification";
        }

        final String firstLine = blockContent.split("\\r?\\n")[0].trim();
        final String comment = resolvePrecedingComment(fileContent, firstLine, fromIndex);
        if (comment != null && !comment.isEmpty())
        {
            return comment;
        }

        if (firstLine.startsWith("->-") || firstLine.startsWith("->") || firstLine.matches("^-\\s*->-[^\r\n]*$") || isPrecedingArrowMarker(fileContent, blockContent, fromIndex))
        {
            if (firstSubstepPrompt != null && !firstSubstepPrompt.isEmpty())
            {
                return "Substeps begining with " + firstSubstepPrompt;
            }
            return "Substeps begining with ";
        }

        if (firstLine.toLowerCase(Locale.ROOT).startsWith("verify")
            || firstLine.matches("^[|>]-[^\r\n]*$") || firstLine.matches("^-\\s*[|>]-[^\r\n]*$"))
        {
            return "Detailed verification";
        }
        return "Step group";
    }

    private String resolveParentInstruction(final String fileContent, final String blockContent, final int fromIndex)
    {
        return resolveParentInstruction(fileContent, blockContent, fromIndex, null);
    }

    private void validateNoUnresolvedIncludeDirectives(final List<PlaybookStep> stepList, final String identifier)
    {
        if (stepList == null)
        {
            return;
        }

        for (final PlaybookStep step : stepList)
        {
            final String instruction = step.getInstruction();
            if (instruction != null)
            {
                final String trimmed = instruction.trim();
                final String unbulleted = (trimmed.startsWith("- ") || trimmed.startsWith("* "))
                    ? trimmed.substring(2).trim()
                    : trimmed;
                if (unbulleted.startsWith("_include:") || unbulleted.startsWith("include:"))
                {
                    throw new IllegalArgumentException("Unresolved include directive in playbook '" + identifier
                        + "' at line " + step.getLineNumber() + ": " + instruction
                        + ". Check file path, file extension (.yaml), and YAML syntax.");
                }
            }
            if (step.hasSubSteps())
            {
                validateNoUnresolvedIncludeDirectives(step.getSubSteps(), identifier);
            }
        }
    }

    /**
     * Helper to initialize the step's source file, full resource path, and approximate line number.
     */
    private void initStepLocation(final PlaybookStep step, final String sourcePath, final String fileName, final String fileContent, final String searchStr, final int[] searchOffset)
    {
        step.setSourceFile(fileName);
        step.setSourcePath(sourcePath);
        if (fileContent != null && searchStr != null && !searchStr.isEmpty())
        {
            final int fromIndex = (searchOffset != null && searchOffset.length > 0) ? searchOffset[0] : 0;
            int idx = fileContent.indexOf(searchStr, fromIndex);
            if (idx == -1 && fromIndex > 0)
            {
                // Fall back to searching from start if not found after offset
                idx = fileContent.indexOf(searchStr);
            }
            if (idx != -1)
            {
                if (searchOffset != null && searchOffset.length > 0)
                {
                    searchOffset[0] = idx + searchStr.length();
                }
                int lineCount = 1;
                for (int i = 0; i < idx; i++)
                {
                    if (fileContent.charAt(i) == '\n')
                    {
                        lineCount++;
                    }
                }
                step.setLineNumber(lineCount);
            }
        }
    }

    /**
     * Checks if a key represents a sensitive parameter by delegating to {@link SessionData#isSensitiveKey(String)}.
     *
     * @param key the variable parameter key
     * @return true if the key denotes a sensitive parameter, false otherwise
     */
    private boolean isSensitiveKey(final String key)
    {
        return SessionData.isSensitiveKey(key);
    }

    private Playbook parseAndMerge(
        final String jsonIdentifier,
        final String yamlIdentifier,
        final PlaybookResourceManager manager) throws IOException
    {
        // 1. Parse the YAML playbook
        final Playbook yamlPlaybook = parse(yamlIdentifier, manager);
        final List<PlaybookStep> allYamlSteps = yamlPlaybook.getAllSteps();

        // 2. Parse the JSON actions
        final List<Action> actions;
        try (final InputStream in = manager.read(jsonIdentifier))
        {
            if (in == null)
            {
                return yamlPlaybook;
            }
            final byte[] bytes = in.readAllBytes();
            final String content = new String(bytes, StandardCharsets.UTF_8).trim();
            final ObjectMapper mapper = new ObjectMapper();
            if (content.startsWith("[") || (content.startsWith("{") && jsonIdentifier.endsWith(".json")))
            {
                try
                {
                    final List<PlaybookStep> jsonSteps;
                    if (content.startsWith("["))
                    {
                        jsonSteps = mapper.readValue(content, new TypeReference<List<PlaybookStep>>(){});
                    }
                    else
                    {
                        final JsonNode rootNode = mapper.readTree(content);
                        final JsonNode stepsNode = rootNode.has("steps") ? rootNode.get("steps")
                                : (rootNode.has("_steps") ? rootNode.get("_steps") : rootNode.get("recordedSteps"));
                        if (stepsNode != null && stepsNode.isArray())
                        {
                            jsonSteps = mapper.convertValue(stepsNode, new TypeReference<List<PlaybookStep>>(){});
                        }
                        else
                        {
                            jsonSteps = null;
                        }
                    }

                    if (jsonSteps != null && !isLegacyActionList(content, jsonSteps))
                    {
                        backfillMissingSourcePaths(jsonSteps, allYamlSteps);
                        final List<PlaybookStep> jBefore = new ArrayList<>();
                        final List<PlaybookStep> jSteps = new ArrayList<>();
                        final List<PlaybookStep> jAfter = new ArrayList<>();
                        for (final PlaybookStep s : jsonSteps)
                        {
                            if ("before".equalsIgnoreCase(s.getBlock()))
                            {
                                jBefore.add(s);
                            }
                            else if ("after".equalsIgnoreCase(s.getBlock()))
                            {
                                jAfter.add(s);
                            }
                            else
                            {
                                jSteps.add(s);
                            }
                        }
                        setParentReferences(jBefore, null);
                        setParentReferences(jSteps, null);
                        setParentReferences(jAfter, null);
                        resetExecutionState(jBefore);
                        resetExecutionState(jSteps);
                        resetExecutionState(jAfter);
                        return new Playbook(jBefore, jSteps, jAfter, yamlPlaybook.getDataSets(), yamlPlaybook.getPromptAddons(), yamlPlaybook.getDescription(), yamlPlaybook.getTags());
                    }
                }
                catch (final Exception e)
                {
                    LOG.error("Failed to parse companion JSON steps for {}: ", jsonIdentifier, e);
                    // Fall back to legacy merge logic
                }
            }
            if (content.startsWith("["))
            {
                actions = mapper.readValue(content, new TypeReference<List<Action>>(){});
            }
            else
            {
                actions = Collections.emptyList();
            }
        }

        // 3. Merge actions into YAML steps sequentially
        int yamlIndex = 0;
        for (final Action action : actions)
        {
            final String stepDesc = (action.getStepInstruction() != null && !action.getStepInstruction().trim().isEmpty())
                ? action.getStepInstruction()
                : action.getDescription();

            // Find the matching YAML step sequentially starting from the current index
            int foundIndex = -1;
            for (int i = yamlIndex; i < allYamlSteps.size(); i++)
            {
                final PlaybookStep yamlStep = allYamlSteps.get(i);
                if (yamlStep.getInstruction().trim().equalsIgnoreCase(stepDesc.trim()))
                {
                    foundIndex = i;
                    break;
                }
            }

            // If not found from current pointer, scan from the beginning as fallback
            if (foundIndex == -1)
            {
                for (int i = 0; i < allYamlSteps.size(); i++)
                {
                    final PlaybookStep yamlStep = allYamlSteps.get(i);
                    if (yamlStep.getInstruction().trim().equalsIgnoreCase(stepDesc.trim()))
                    {
                        foundIndex = i;
                        break;
                    }
                }
            }

            if (foundIndex != -1)
            {
                final PlaybookStep yamlStep = allYamlSteps.get(foundIndex);
                yamlStep.getActions().add(action);
                if (action.getStepScreenshotHash() != null && !action.getStepScreenshotHash().isEmpty())
                {
                    yamlStep.setScreenshotHash(action.getStepScreenshotHash());
                }
                // Advance the pointer to the next step
                yamlIndex = foundIndex;
            }
            else
            {
                LOG.warn("No matching step found in YAML for JSON action instruction: {}", stepDesc);
            }
        }

        return yamlPlaybook;
    }

    /**
     * Checks whether any step or nested sub-step has a non-blank {@code sourceFile}
     * while missing {@code sourcePath}.
     *
     * @param steps the steps to inspect
     * @return {@code true} if at least one step needs {@code sourcePath} backfill
     */
    public static boolean hasMissingSourcePath(final List<PlaybookStep> steps)
    {
        if (steps == null || steps.isEmpty())
        {
            return false;
        }
        for (final PlaybookStep step : steps)
        {
            if (step == null)
            {
                continue;
            }
            if ((step.getSourcePath() == null || step.getSourcePath().isBlank())
                && step.getSourceFile() != null && !step.getSourceFile().isBlank())
            {
                return true;
            }
            if (step.hasSubSteps() && hasMissingSourcePath(step.getSubSteps()))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Hydrates missing {@code sourcePath} values on deserialized JSON recording steps from their companion parsed YAML steps.
     * Ensures pre-existing JSON recordings (created before {@code sourcePath} was persisted) still resolve relative
     * runtime {@code _include:} paths against statically included fragment directories.
     *
     * @param jsonSteps deserialized steps from the JSON recording
     * @param yamlSteps parsed steps from the companion YAML playbook
     */
    public static void backfillMissingSourcePaths(final List<PlaybookStep> jsonSteps, final List<PlaybookStep> yamlSteps)
    {
        if (jsonSteps == null || jsonSteps.isEmpty() || yamlSteps == null || yamlSteps.isEmpty())
        {
            return;
        }

        final Map<String, Set<String>> byFileLineAndInstruction = new HashMap<>();
        final Map<String, Set<String>> byFileAndInstruction = new HashMap<>();
        final Map<String, Set<String>> byFileAndLine = new HashMap<>();
        final Map<String, Set<String>> pathsByFile = new HashMap<>();
        indexYamlSourcePaths(yamlSteps, byFileLineAndInstruction, byFileAndInstruction, byFileAndLine, pathsByFile);

        applyMissingSourcePaths(jsonSteps, byFileLineAndInstruction, byFileAndInstruction, byFileAndLine, pathsByFile);
    }

    private static void indexYamlSourcePaths(
        final List<PlaybookStep> steps,
        final Map<String, Set<String>> byFileLineAndInstruction,
        final Map<String, Set<String>> byFileAndInstruction,
        final Map<String, Set<String>> byFileAndLine,
        final Map<String, Set<String>> pathsByFile)
    {
        if (steps == null)
        {
            return;
        }
        for (final PlaybookStep step : steps)
        {
            if (step == null)
            {
                continue;
            }
            final String sf = step.getSourceFile();
            final String sp = step.getSourcePath();
            if (sf != null && !sf.isBlank() && sp != null && !sp.isBlank())
            {
                final int line = step.getLineNumber();
                final String instr = step.getInstruction();
                final boolean hasInstr = instr != null && !instr.isBlank();
                final String normalizedInstr = hasInstr ? instr.trim() : null;

                if (line > 0 && hasInstr)
                {
                    byFileLineAndInstruction.computeIfAbsent(sf + ":" + line + "\0" + normalizedInstr, k -> new HashSet<>()).add(sp);
                }
                if (hasInstr)
                {
                    byFileAndInstruction.computeIfAbsent(sf + "\0" + normalizedInstr, k -> new HashSet<>()).add(sp);
                }
                if (line > 0)
                {
                    byFileAndLine.computeIfAbsent(sf + ":" + line, k -> new HashSet<>()).add(sp);
                }
                pathsByFile.computeIfAbsent(sf, k -> new HashSet<>()).add(sp);
            }
            if (step.hasSubSteps())
            {
                indexYamlSourcePaths(step.getSubSteps(), byFileLineAndInstruction, byFileAndInstruction, byFileAndLine, pathsByFile);
            }
        }
    }

    private static void applyMissingSourcePaths(
        final List<PlaybookStep> steps,
        final Map<String, Set<String>> byFileLineAndInstruction,
        final Map<String, Set<String>> byFileAndInstruction,
        final Map<String, Set<String>> byFileAndLine,
        final Map<String, Set<String>> pathsByFile)
    {
        if (steps == null)
        {
            return;
        }
        for (final PlaybookStep step : steps)
        {
            if (step == null)
            {
                continue;
            }
            if (step.getSourcePath() == null || step.getSourcePath().isBlank())
            {
                final String sf = step.getSourceFile();
                if (sf != null && !sf.isBlank())
                {
                    if (sf.contains("/") || sf.contains("\\"))
                    {
                        step.setSourcePath(sf.replace('\\', '/'));
                    }
                    else
                    {
                        final int line = step.getLineNumber();
                        final String instr = step.getInstruction();
                        final boolean hasInstr = instr != null && !instr.isBlank();
                        final String normalizedInstr = hasInstr ? instr.trim() : null;

                        String resolved = null;
                        if (line > 0 && hasInstr)
                        {
                            resolved = resolveUnique(byFileLineAndInstruction, sf + ":" + line + "\0" + normalizedInstr);
                        }
                        if (resolved == null && hasInstr)
                        {
                            resolved = resolveUnique(byFileAndInstruction, sf + "\0" + normalizedInstr);
                        }
                        if (resolved == null && line > 0)
                        {
                            resolved = resolveUnique(byFileAndLine, sf + ":" + line);
                        }
                        if (resolved == null)
                        {
                            resolved = resolveUnique(pathsByFile, sf);
                        }
                        if (resolved != null)
                        {
                            step.setSourcePath(resolved);
                        }
                    }
                }
            }
            if (step.hasSubSteps())
            {
                applyMissingSourcePaths(step.getSubSteps(), byFileLineAndInstruction, byFileAndInstruction, byFileAndLine, pathsByFile);
            }
        }
    }

    private static String resolveUnique(final Map<String, Set<String>> index, final String key)
    {
        final Set<String> candidates = index.get(key);
        if (candidates != null && candidates.size() == 1)
        {
            return candidates.iterator().next();
        }
        return null;
    }

    private static boolean isLegacyActionList(final String content, final List<PlaybookStep> parsedSteps)
    {
        if (parsedSteps == null || parsedSteps.isEmpty() || content == null || !content.startsWith("["))
        {
            return false;
        }
        for (final PlaybookStep s : parsedSteps)
        {
            if (s != null && ((s.getInstruction() != null && !s.getInstruction().isBlank())
                || !s.getActions().isEmpty() || !s.getToolCalls().isEmpty() || s.hasSubSteps()))
            {
                return false;
            }
        }
        try
        {
            final JsonNode root = MAPPER.readTree(content);
            if (!root.isArray() || root.isEmpty())
            {
                return false;
            }
            final JsonNode first = root.get(0);
            if (!first.isObject())
            {
                return false;
            }
            final boolean hasStepField = first.has("instruction") || first.has("promptLine") || first.has("step") || first.has("prompt");
            final boolean hasActionField = first.has("type") || first.has("stepInstruction") || first.has("stepFile");
            return !hasStepField && hasActionField;
        }
        catch (final Exception ignored)
        {
            return false;
        }
    }

    private void parseDatasetRow(
        final Map<?, ?> rawRow,
        final Map<String, String> rootProperties,
        final Map<String, List<String>> rootTags,
        final Object rawMeta,
        final String fileName,
        final String identifier,
        final List<Map<String, SessionData.DataEntry>> outDataSets)
    {
        final Map<String, SessionData.DataEntry> datasetMap = new HashMap<>();

        // 1. Populate root-level properties first
        for (final Map.Entry<String, String> propEntry : rootProperties.entrySet())
        {
            datasetMap.put(
                propEntry.getKey(),
                new SessionData.DataEntry(
                    propEntry.getValue(),
                    SessionData.isSensitivePropertyEntry(propEntry.getKey(), propEntry.getValue())
                )
            );
        }

        // 2. Parse dataset keys and local row properties
        final Map<String, String> rowProperties = new HashMap<>();
        Object rowTagsObj = null;
        for (final Map.Entry<?, ?> mapEntry : rawRow.entrySet())
        {
            final String key = String.valueOf(mapEntry.getKey());
            final Object val = mapEntry.getValue();
            if ("_properties".equals(key) || "properties".equals(key))
            {
                parseAndFlattenProperties(val, rowProperties);
            }
            else if ("_tags".equals(key) || "tags".equals(key))
            {
                rowTagsObj = val;
            }
            else
            {
                final boolean sensitive = isSensitiveKey(key);
                datasetMap.put(key, new SessionData.DataEntry(val, sensitive));
            }
        }

        // 3. Resolve tags (CLI > Dataset > Root)
        final Map<String, List<String>> resolvedTags = TagUtils.resolveTags(rootTags, rowTagsObj);
        if (!resolvedTags.isEmpty())
        {
            datasetMap.put("tags", new SessionData.DataEntry(resolvedTags, false));
        }

        // 4. Overlay row-level properties
        for (final Map.Entry<String, String> propEntry : rowProperties.entrySet())
        {
            datasetMap.put(
                propEntry.getKey(),
                new SessionData.DataEntry(
                    propEntry.getValue(),
                    SessionData.isSensitivePropertyEntry(propEntry.getKey(), propEntry.getValue())
                )
            );
        }

        injectMetaEntries(datasetMap, rawMeta, fileName, identifier);
        outDataSets.add(datasetMap);
    }

    private static void parseAndFlattenProperties(final Object propertiesObj, final Map<String, String> targetMap)
    {
        if (propertiesObj instanceof Map<?, ?> map)
        {
            for (final Map.Entry<?, ?> entry : map.entrySet())
            {
                final String key = String.valueOf(entry.getKey());
                if ("skipReplay".equals(key))
                {
                    targetMap.put("neodymium.ai.skipReplay", String.valueOf(entry.getValue()));
                }
                else
                {
                    flattenProperties(entry.getValue(), key, targetMap);
                }
            }
            for (final Map.Entry<?, ?> entry : map.entrySet())
            {
                final String key = String.valueOf(entry.getKey());
                if (key.contains("."))
                {
                    targetMap.put(key, String.valueOf(entry.getValue()));
                }
            }
        }
    }

    private static void flattenProperties(final Object value, final String prefix, final Map<String, String> targetMap)
    {
        if (value instanceof Map<?, ?> map)
        {
            for (final Map.Entry<?, ?> entry : map.entrySet())
            {
                final String key = String.valueOf(entry.getKey());
                final String nextPrefix = prefix.isEmpty() ? key : prefix + "." + key;
                flattenProperties(entry.getValue(), nextPrefix, targetMap);
            }
        }
        else if (value != null)
        {
            targetMap.put(prefix, String.valueOf(value));
        }
    }

    /**
     * Injects system and custom metadata variables into a parsed dataset map.
     *
     * @param datasetMap the dataset entry map to populate
     * @param rawMeta raw metadata object from the YAML root
     * @param fileName source file name
     * @param identifier resource identifier path
     */
    private void injectMetaEntries(
        final Map<String, SessionData.DataEntry> datasetMap,
        final Object rawMeta,
        final String fileName,
        final String identifier
    )
    {
        if (fileName != null && !fileName.isEmpty())
        {
            datasetMap.put("_meta.sourceFile", new SessionData.DataEntry(fileName, false));
        }
        if (identifier != null && !identifier.isEmpty())
        {
            datasetMap.put("_meta.classpathResourcePath", new SessionData.DataEntry(identifier, false));
        }
        if (rawMeta instanceof Map<?, ?> metaMap)
        {
            for (final Map.Entry<?, ?> entry : metaMap.entrySet())
            {
                final String k = String.valueOf(entry.getKey());
                datasetMap.put("_meta." + k, new SessionData.DataEntry(entry.getValue(), false));
            }
        }
    }
}
