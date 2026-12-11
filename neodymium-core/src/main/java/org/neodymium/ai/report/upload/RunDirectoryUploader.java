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
package org.neodymium.ai.report.upload;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.xceptance.neodymium.ai.console.InteractiveConsoleEngine;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.neodymium.ai.config.AiConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Utility and CLI entrypoint for uploading an already-completed local run directory
 * (e.g. from offline local runs or CI retry steps) to one or more remote Aura Manager endpoints.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public final class RunDirectoryUploader
{
    private static final Logger LOG = LoggerFactory.getLogger(RunDirectoryUploader.class);
    private static final Pattern CONSOLE_EXEC_FILE_PATTERN = Pattern.compile(
        "^console-execution-(" + InteractiveConsoleEngine.EXECUTION_TOKEN_REGEX + ")\\.json$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern INDEXED_EXEC_ATTACHMENT_PATTERN = Pattern.compile(
        "^(?:execution|video|playbook)-(" + InteractiveConsoleEngine.EXECUTION_TOKEN_REGEX + ")\\.[^.]+$",
        Pattern.CASE_INSENSITIVE
    );

    private RunDirectoryUploader()
    {
    }

    /**
     * CLI entrypoint for deferred upload of an offline/local run directory.
     * Supports {@code --run-dir <path>} and optional {@code --endpoints <url1,url2>}
     * (falling back to {@code neodymium.ai.report.endpoints}).
     *
     * @param args CLI arguments
     */
    public static void main(final String[] args)
    {
        final int exitCode = runCli(args);
        if (exitCode != 0)
        {
            System.exit(exitCode);
        }
    }

    static int runCli(final String[] args)
    {
        String runDirArg = null;
        String endpointsArg = null;
        if (args != null)
        {
            for (int i = 0; i < args.length; i++)
            {
                final String arg = args[i];
                if ("--run-dir".equals(arg))
                {
                    if (i + 1 >= args.length || args[i + 1] == null || args[i + 1].startsWith("--"))
                    {
                        LOG.error("Missing value for --run-dir. Usage: RunDirectoryUploader --run-dir <path> [--endpoints <url1,url2>]");
                        return 1;
                    }
                    runDirArg = args[++i];
                }
                else if (arg != null && arg.startsWith("--run-dir="))
                {
                    runDirArg = arg.substring("--run-dir=".length());
                }
                else if ("--endpoints".equals(arg))
                {
                    if (i + 1 >= args.length || args[i + 1] == null || args[i + 1].startsWith("--"))
                    {
                        LOG.error("Missing value for --endpoints. Usage: RunDirectoryUploader --run-dir <path> [--endpoints <url1,url2>]");
                        return 1;
                    }
                    endpointsArg = args[++i];
                }
                else if (arg != null && arg.startsWith("--endpoints="))
                {
                    endpointsArg = arg.substring("--endpoints=".length());
                }
                else if (arg != null && arg.startsWith("--"))
                {
                    LOG.error("Unknown option '{}'. Usage: RunDirectoryUploader --run-dir <path> [--endpoints <url1,url2>]", arg);
                    return 1;
                }
                else if (arg != null)
                {
                    if (runDirArg == null)
                    {
                        runDirArg = arg;
                    }
                    else if (endpointsArg == null)
                    {
                        endpointsArg = arg;
                    }
                }
            }
        }

        if (runDirArg == null || runDirArg.isBlank())
        {
            LOG.error("Usage: RunDirectoryUploader --run-dir <path> [--endpoints <url1,url2>]");
            return 1;
        }

        final List<String> endpoints = parseEndpoints(endpointsArg);
        if (endpoints.isEmpty())
        {
            LOG.error("No target Aura Manager endpoints specified via --endpoints or neodymium.ai.report.endpoints.");
            return 1;
        }

        try
        {
            final Path runDir = Paths.get(runDirArg.trim());
            if (!Files.isDirectory(runDir))
            {
                LOG.error("Run directory does not exist: {}", runDir.toAbsolutePath());
                return 1;
            }

            final UploadSummary summary = uploadRunDirectoryInternal(runDir, endpoints);
            if (summary.queuedExecutions() == 0)
            {
                LOG.info("[Aura Upload] No execution JSON files found in {}", runDir.toAbsolutePath());
                return 0;
            }
            if (!summary.failedEndpoints().isEmpty() || summary.deliveredExecutions() == 0)
            {
                LOG.error(
                    "[Aura Upload] Failed uploading run {} (delivered {}/{} execution(s), rejected {} attachment(s)); failed/incomplete endpoint(s): {}",
                    runDir.toAbsolutePath(),
                    summary.deliveredExecutions(),
                    summary.queuedExecutions(),
                    summary.rejectedAttachments(),
                    summary.failedEndpoints()
                );
                return 1;
            }
            final List<String> redactedEndpoints = endpoints.stream().map(EndpointUploadWorker::redactEndpointUrl).toList();
            LOG.info("[Aura Upload] Uploaded {} execution(s) from {} to {}", summary.deliveredExecutions(), runDir.toAbsolutePath(), redactedEndpoints);
            return 0;
        }
        catch (final IOException | IllegalArgumentException e)
        {
            LOG.error("Failed to upload run directory {}: {}", runDirArg, e.getMessage(), e);
            return 1;
        }
    }

    private record UploadSummary(int queuedExecutions, int deliveredExecutions, int rejectedAttachments, List<String> failedEndpoints)
    {
    }

    private static List<String> parseEndpoints(final String endpointsArg)
    {
        if (endpointsArg == null || endpointsArg.isBlank())
        {
            return AiConfiguration.getInstance().getReportUploadEndpoints();
        }
        final LinkedHashSet<String> endpoints = new LinkedHashSet<>();
        for (final String part : endpointsArg.split(","))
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
     * Scans a local run directory for execution JSON files and nested/sibling attachments,
     * reads optional {@code batch.json} metadata, uploads everything to the target endpoints,
     * and finalizes the run.
     *
     * @param runDir path to the local run directory ({@code <runsDir>/<runId>})
     * @param endpoints target Aura Manager base URLs
     * @return number of execution JSON files successfully delivered to at least one endpoint
     * @throws IOException if the run directory cannot be traversed
     */
    public static int uploadRunDirectory(final Path runDir, final List<String> endpoints) throws IOException
    {
        return uploadRunDirectoryInternal(runDir, endpoints).deliveredExecutions();
    }

    private static UploadSummary uploadRunDirectoryInternal(final Path runDir, final List<String> endpoints) throws IOException
    {
        if (runDir == null || !Files.isDirectory(runDir) || endpoints == null || endpoints.isEmpty())
        {
            return new UploadSummary(0, 0, 0, List.of());
        }
        final Path normRunDir = runDir.toAbsolutePath().normalize();
        final Path fileNamePath = normRunDir.getFileName();
        if (fileNamePath == null)
        {
            throw new IllegalArgumentException("Run directory must not be a filesystem root: " + normRunDir);
        }
        final String runId = fileNamePath.toString();
        final String[] batchMeta = readBatchMetadata(normRunDir);
        final String batchName = batchMeta[0];
        final String environment = batchMeta[1];

        final Map<Path, JsonObject> parsedCandidates = new HashMap<>();
        final List<Path> candidateFiles = new ArrayList<>();
        try (final Stream<Path> walk = Files.walk(normRunDir, 3))
        {
            final List<Path> shallowJsonFiles = walk
                .filter(p -> !Files.isSymbolicLink(p))
                .filter(Files::isRegularFile)
                .filter(p -> {
                    final String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (!name.endsWith(".json")
                        || "run.json".equals(name)
                        || "batch.json".equals(name)
                        || "index-data.json".equals(name))
                    {
                        return false;
                    }
                    final Path rel = normRunDir.relativize(p.toAbsolutePath().normalize());
                    return rel.getNameCount() <= 3;
                })
                .toList();

            for (final Path jsonPath : shallowJsonFiles)
            {
                final JsonObject obj = parseJsonObject(jsonPath);
                if (isExecutionJsonObject(obj))
                {
                    final Path normPath = jsonPath.toAbsolutePath().normalize();
                    parsedCandidates.put(normPath, obj);
                    candidateFiles.add(normPath);
                }
            }
        }

        final Set<Path> declaredAttachmentPaths = collectDeclaredAttachmentPaths(candidateFiles, parsedCandidates);
        final List<Path> execJsonFiles = new ArrayList<>();
        for (final Path candidate : candidateFiles)
        {
            if (!declaredAttachmentPaths.contains(candidate))
            {
                execJsonFiles.add(candidate);
            }
        }

        if (execJsonFiles.isEmpty())
        {
            return new UploadSummary(0, 0, 0, List.of());
        }
        execJsonFiles.sort(Comparator.comparing(p -> p.toAbsolutePath().normalize().toString()));

        final Set<Path> execJsonSet = Set.copyOf(execJsonFiles);
        final AiConfiguration cfg = AiConfiguration.getInstance();
        final int queueCapacity = Math.max(cfg.getReportUploadQueueCapacity(), execJsonFiles.size() + 2);
        final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
            endpoints,
            cfg.getReportUploadConnectTimeoutMs(),
            cfg.getReportUploadRequestTimeoutMs(),
            cfg.getReportUploadAttachmentTimeoutMs(),
            cfg.getReportUploadIdleDrainTimeoutMs(),
            cfg.getReportUploadMaxDrainTimeoutMs(),
            queueCapacity,
            false
        );

        int count = 0;
        try
        {
            final Set<Path> executionParentDirs = new HashSet<>();
            for (final Path execJson : execJsonFiles)
            {
                if (execJson.getParent() != null)
                {
                    executionParentDirs.add(execJson.getParent().toAbsolutePath().normalize());
                }
            }

            final Set<String> seenScopedAttachments = new HashSet<>();
            for (final Path execJson : execJsonFiles)
            {
                final JsonObject execObj = parsedCandidates.get(execJson);
                final Path parentDir = execJson.getParent();
                final Path relParent = (parentDir != null && !parentDir.equals(normRunDir))
                    ? normRunDir.relativize(parentDir)
                    : null;

                String areaName = null;
                final String dirClass;
                if (relParent != null && relParent.getNameCount() >= 2)
                {
                    areaName = normalizeUploadArea(relParent.getName(0).toString());
                    dirClass = relParent.getName(relParent.getNameCount() - 1).toString();
                }
                else if (relParent != null && relParent.getNameCount() == 1)
                {
                    dirClass = relParent.getName(0).toString();
                }
                else
                {
                    dirClass = "DefaultClass";
                }
                if (areaName == null)
                {
                    areaName = resolveAreaFromExecutionJson(execObj);
                }
                final String testClass = resolveUploadTestClass(execObj, dirClass);
                final String executionToken = extractExecutionToken(execJson.getFileName().toString());
                final String scopeKeyPrefix = (areaName != null ? areaName : "") + "|" + testClass + "|";

                final Path attachmentRootDir = parentDir != null ? parentDir : normRunDir;
                final List<Path> attachments = collectSiblingAttachments(
                    attachmentRootDir,
                    executionParentDirs,
                    execJsonSet,
                    seenScopedAttachments,
                    scopeKeyPrefix,
                    executionToken
                );
                dispatcher.enqueueExecution(
                    runId,
                    areaName,
                    testClass,
                    testClass + "/" + execJson.getFileName(),
                    batchName,
                    environment,
                    "cli-upload",
                    execJson,
                    attachmentRootDir,
                    attachments
                );
                count++;
            }
        }
        finally
        {
            dispatcher.flushAndShutdown();
        }

        int maxDelivered = 0;
        int totalRejectedAttachments = 0;
        final List<String> failedEndpoints = new ArrayList<>();
        for (final EndpointUploadWorker worker : dispatcher.getWorkers())
        {
            final int delivered = worker.getSucceededExecutionCount();
            final int rejectedAtts = worker.getRejectedAttachmentCount();
            maxDelivered = Math.max(maxDelivered, delivered);
            totalRejectedAttachments += rejectedAtts;
            if (worker.getState() == EndpointUploadWorker.EndpointState.TRIPPED
                || worker.getPendingCount() > 0
                || worker.getFailedTaskCount() > 0
                || rejectedAtts > 0
                || (count > 0 && delivered < count))
            {
                failedEndpoints.add(worker.getDisplayEndpointUrl());
            }
        }
        return new UploadSummary(count, maxDelivered, totalRejectedAttachments, List.copyOf(failedEndpoints));
    }

    private static String[] readBatchMetadata(final Path runDir)
    {
        String batchName = "Default";
        String environment = "Default";
        final Path batchJson = runDir.resolve("batch.json");
        if (Files.isRegularFile(batchJson))
        {
            try
            {
                final JsonObject obj = JsonParser.parseString(Files.readString(batchJson, StandardCharsets.UTF_8)).getAsJsonObject();
                if (obj.has("name") && !obj.get("name").isJsonNull() && !obj.get("name").getAsString().isBlank())
                {
                    batchName = obj.get("name").getAsString().trim();
                }
                else if (obj.has("batchName") && !obj.get("batchName").isJsonNull() && !obj.get("batchName").getAsString().isBlank())
                {
                    batchName = obj.get("batchName").getAsString().trim();
                }
                if (obj.has("environment") && !obj.get("environment").isJsonNull() && !obj.get("environment").getAsString().isBlank())
                {
                    environment = obj.get("environment").getAsString().trim();
                }
            }
            catch (final Exception e)
            {
                LOG.debug("Ignoring unreadable batch.json in {}: {}", runDir, e.getMessage());
            }
        }
        return new String[] { batchName, environment };
    }

    private static JsonObject parseJsonObject(final Path jsonPath)
    {
        try
        {
            final JsonElement parsed = JsonParser.parseString(Files.readString(jsonPath, StandardCharsets.UTF_8));
            return parsed != null && parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        }
        catch (final Exception ignored)
        {
            return null;
        }
    }

    private static boolean isExecutionJsonObject(final JsonObject obj)
    {
        return obj != null && (obj.has("status") || obj.has("testClass") || obj.has("id") || obj.has("testName"));
    }

    private static Set<Path> collectDeclaredAttachmentPaths(
        final List<Path> candidateFiles,
        final Map<Path, JsonObject> parsedCandidates)
    {
        final Set<Path> declared = new HashSet<>();
        for (final Path execPath : candidateFiles)
        {
            final JsonObject obj = parsedCandidates.get(execPath);
            final Path parentDir = execPath.getParent();
            if (obj == null || parentDir == null || !obj.has("attachments") || !obj.get("attachments").isJsonArray())
            {
                continue;
            }
            final Path normParent = parentDir.toAbsolutePath().normalize();
            final JsonArray atts = obj.getAsJsonArray("attachments");
            for (final JsonElement attEl : atts)
            {
                if (attEl != null && attEl.isJsonObject())
                {
                    for (final String field : new String[] { "path", "relativePath" })
                    {
                        final String relPath = readOptionalJsonString(attEl.getAsJsonObject(), field);
                        if (relPath != null)
                        {
                            try
                            {
                                final Path resolved = normParent.resolve(relPath.replace('\\', '/')).normalize();
                                if (resolved.startsWith(normParent))
                                {
                                    declared.add(resolved);
                                }
                            }
                            catch (final InvalidPathException e)
                            {
                                LOG.debug("Skipping non-filesystem attachment {} '{}' in {}: {}", field, relPath, execPath, e.getMessage());
                            }
                        }
                    }
                }
            }
        }
        return declared;
    }

    private static String readOptionalJsonString(final JsonObject obj, final String key)
    {
        if (obj != null && obj.has(key) && !obj.get(key).isJsonNull() && obj.get(key).isJsonPrimitive())
        {
            final String val = obj.get(key).getAsString().trim();
            return val.isEmpty() ? null : val;
        }
        return null;
    }

    private static String sanitizeMetadataSegment(final String raw)
    {
        if (raw == null || raw.isBlank())
        {
            return null;
        }
        String sanitized = raw.trim()
            .replace("..", "_")
            .replace('/', '_')
            .replace('\\', '_')
            .replace(':', '_')
            .replace('\0', '_');
        while (sanitized.startsWith("."))
        {
            sanitized = sanitized.substring(1);
        }
        return sanitized.isBlank() ? null : sanitized;
    }

    private static String resolveAreaFromExecutionJson(final JsonObject execObj)
    {
        String candidate = readOptionalJsonString(execObj, "areaName");
        if (!isRealAreaValue(candidate) && execObj != null && execObj.has("tags") && execObj.get("tags").isJsonObject())
        {
            final JsonObject tagsObj = execObj.getAsJsonObject("tags");
            for (final Map.Entry<String, JsonElement> entry : tagsObj.entrySet())
            {
                if ("area".equalsIgnoreCase(entry.getKey()) && entry.getValue() != null && !entry.getValue().isJsonNull())
                {
                    if (entry.getValue().isJsonArray())
                    {
                        for (final JsonElement el : entry.getValue().getAsJsonArray())
                        {
                            if (el != null && el.isJsonPrimitive() && !el.getAsString().isBlank())
                            {
                                final String val = el.getAsString().trim();
                                if (isRealAreaValue(val))
                                {
                                    candidate = val;
                                    break;
                                }
                            }
                        }
                    }
                    else if (entry.getValue().isJsonPrimitive() && !entry.getValue().getAsString().isBlank())
                    {
                        final String val = entry.getValue().getAsString().trim();
                        if (isRealAreaValue(val))
                        {
                            candidate = val;
                        }
                    }
                    if (isRealAreaValue(candidate))
                    {
                        break;
                    }
                }
            }
        }
        if (!isRealAreaValue(candidate) && execObj != null && execObj.has("localDataBindings") && execObj.get("localDataBindings").isJsonObject())
        {
            final JsonObject bindings = execObj.getAsJsonObject("localDataBindings");
            final String fromAreaName = readOptionalJsonString(bindings, "areaName");
            candidate = fromAreaName != null ? fromAreaName : readOptionalJsonString(bindings, "Area");
        }
        return normalizeUploadArea(candidate);
    }

    private static String normalizeUploadArea(final String raw)
    {
        if (raw == null || raw.isBlank())
        {
            return null;
        }
        String cleaned = raw.trim();
        while (cleaned.startsWith("@"))
        {
            cleaned = cleaned.substring(1).trim();
        }
        if (!isRealAreaValue(cleaned))
        {
            return null;
        }
        return sanitizeMetadataSegment(cleaned);
    }

    private static boolean isRealAreaValue(final String raw)
    {
        if (raw == null || raw.isBlank())
        {
            return false;
        }
        String cleaned = raw.trim();
        while (cleaned.startsWith("@"))
        {
            cleaned = cleaned.substring(1).trim();
        }
        return !cleaned.isEmpty()
            && !"Default".equalsIgnoreCase(cleaned)
            && !"General".equalsIgnoreCase(cleaned)
            && !"Browsing (default)".equalsIgnoreCase(cleaned);
    }

    private static String resolveUploadTestClass(final JsonObject execObj, final String dirClass)
    {
        final String rawJsonClass = readOptionalJsonString(execObj, "testClass");
        if (rawJsonClass != null && !"yaml".equalsIgnoreCase(rawJsonClass))
        {
            final String sanitized = sanitizeMetadataSegment(rawJsonClass);
            if (sanitized != null)
            {
                return sanitized;
            }
        }
        final String playbookFile = readOptionalJsonString(execObj, "playbookFile");
        if (playbookFile != null)
        {
            final String sanitized = sanitizeMetadataSegment(playbookFile);
            if (sanitized != null)
            {
                return sanitized;
            }
        }
        final String rawTestFile = readOptionalJsonString(execObj, "testFile");
        if (rawTestFile != null)
        {
            final int fragIdx = rawTestFile.indexOf('#');
            final String cleanTestFile = (fragIdx >= 0 ? rawTestFile.substring(0, fragIdx) : rawTestFile).trim();
            if (isPlaybookFilename(cleanTestFile))
            {
                final String sanitized = sanitizeMetadataSegment(cleanTestFile);
                if (sanitized != null)
                {
                    return sanitized;
                }
            }
        }
        final String rawTestName = readOptionalJsonString(execObj, "testName");
        if (rawTestName != null)
        {
            String prefix = rawTestName;
            if (prefix.contains("#"))
            {
                prefix = prefix.substring(0, prefix.indexOf('#'));
            }
            if (prefix.contains(" · "))
            {
                prefix = prefix.substring(0, prefix.indexOf(" · "));
            }
            else if (prefix.contains(" "))
            {
                prefix = prefix.substring(0, prefix.indexOf(' '));
            }
            prefix = prefix.trim();
            if (isPlaybookFilename(prefix))
            {
                final String sanitized = sanitizeMetadataSegment(prefix);
                if (sanitized != null)
                {
                    return sanitized;
                }
            }
        }
        return dirClass;
    }

    private static boolean isPlaybookFilename(final String raw)
    {
        if (raw == null || raw.isBlank())
        {
            return false;
        }
        final String lower = raw.trim().toLowerCase(Locale.ROOT);
        return lower.endsWith(".yaml") || lower.endsWith(".yml") || lower.endsWith(".steps");
    }

    private static String extractExecutionToken(final String fileName)
    {
        if (fileName == null)
        {
            return null;
        }
        final Matcher matcher = CONSOLE_EXEC_FILE_PATTERN.matcher(fileName.trim());
        return matcher.matches() ? matcher.group(1) : null;
    }

    private static boolean isAttachmentForExecutionToken(final String fileName, final String executionToken)
    {
        if (fileName == null || ".index.lock".equalsIgnoreCase(fileName) || fileName.endsWith(".tmp"))
        {
            return false;
        }
        if (executionToken == null || executionToken.isBlank())
        {
            return true;
        }
        if ("execution.log".equalsIgnoreCase(fileName) || "playbook.yaml".equalsIgnoreCase(fileName))
        {
            return "1".equals(executionToken);
        }
        final Matcher matcher = INDEXED_EXEC_ATTACHMENT_PATTERN.matcher(fileName);
        if (!matcher.matches())
        {
            return true;
        }
        return matcher.group(1).equalsIgnoreCase(executionToken);
    }

    private static List<Path> collectSiblingAttachments(
        final Path dir,
        final Set<Path> executionParentDirs,
        final Set<Path> execJsonSet,
        final Set<String> seenScopedAttachments,
        final String scopeKeyPrefix,
        final String executionToken) throws IOException
    {
        if (dir == null || !Files.isDirectory(dir))
        {
            return List.of();
        }
        final Path normDir = dir.toAbsolutePath().normalize();
        final List<Path> attachments = new ArrayList<>();
        collectAttachmentsRecursive(normDir, executionParentDirs, execJsonSet, seenScopedAttachments, scopeKeyPrefix, executionToken, attachments);
        return attachments;
    }

    private static void collectAttachmentsRecursive(
        final Path currentDir,
        final Set<Path> executionParentDirs,
        final Set<Path> execJsonSet,
        final Set<String> seenScopedAttachments,
        final String scopeKeyPrefix,
        final String executionToken,
        final List<Path> results) throws IOException
    {
        try (final Stream<Path> entries = Files.list(currentDir))
        {
            for (final Path p : entries.toList())
            {
                if (Files.isSymbolicLink(p))
                {
                    continue;
                }
                final Path normalized = p.toAbsolutePath().normalize();
                if (Files.isRegularFile(p))
                {
                    final String fileName = p.getFileName().toString();
                    if (!isSkippedJsonAttachment(normalized, execJsonSet)
                        && isAttachmentForExecutionToken(fileName, executionToken)
                        && seenScopedAttachments.add(scopeKeyPrefix + normalized))
                    {
                        results.add(p);
                    }
                }
                else if (Files.isDirectory(p)
                    && !executionParentDirs.contains(normalized)
                    && !containsExecutionDirBelow(normalized, executionParentDirs))
                {
                    collectAttachmentsRecursive(normalized, executionParentDirs, execJsonSet, seenScopedAttachments, scopeKeyPrefix, executionToken, results);
                }
            }
        }
    }

    private static boolean isSkippedJsonAttachment(final Path normalizedPath, final Set<Path> execJsonSet)
    {
        if (execJsonSet != null && execJsonSet.contains(normalizedPath))
        {
            return true;
        }
        final String name = normalizedPath.getFileName().toString().toLowerCase(Locale.ROOT);
        return "run.json".equals(name) || "batch.json".equals(name) || "index-data.json".equals(name);
    }

    private static boolean containsExecutionDirBelow(final Path subDir, final Set<Path> executionParentDirs)
    {
        for (final Path execDir : executionParentDirs)
        {
            if (execDir.startsWith(subDir))
            {
                return true;
            }
        }
        return false;
    }
}
