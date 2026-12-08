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

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
                if ("--run-dir".equals(arg) && i + 1 < args.length)
                {
                    runDirArg = args[++i];
                }
                else if (arg != null && arg.startsWith("--run-dir="))
                {
                    runDirArg = arg.substring("--run-dir=".length());
                }
                else if ("--endpoints".equals(arg) && i + 1 < args.length)
                {
                    endpointsArg = args[++i];
                }
                else if (arg != null && arg.startsWith("--endpoints="))
                {
                    endpointsArg = arg.substring("--endpoints=".length());
                }
                else if (arg != null && !arg.startsWith("--"))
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

        final Path runDir = Paths.get(runDirArg.trim());
        if (!Files.isDirectory(runDir))
        {
            LOG.error("Run directory does not exist: {}", runDir.toAbsolutePath());
            return 1;
        }

        try
        {
            final int count = uploadRunDirectory(runDir, endpoints);
            LOG.info("[Aura Upload] Uploaded {} execution(s) from {} to {}", count, runDir.toAbsolutePath(), endpoints);
            return 0;
        }
        catch (final IOException e)
        {
            LOG.error("Failed to upload run directory {}: {}", runDir.toAbsolutePath(), e.getMessage(), e);
            return 1;
        }
    }

    private static List<String> parseEndpoints(final String endpointsArg)
    {
        if (endpointsArg == null || endpointsArg.isBlank())
        {
            return AiConfiguration.getInstance().getReportUploadEndpoints();
        }
        final List<String> endpoints = new ArrayList<>();
        for (final String part : endpointsArg.split(","))
        {
            final String trimmed = part.trim();
            if (!trimmed.isEmpty())
            {
                endpoints.add(trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed);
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
     * @return number of execution JSON files queued for upload
     * @throws IOException if the run directory cannot be traversed
     */
    public static int uploadRunDirectory(final Path runDir, final List<String> endpoints) throws IOException
    {
        if (runDir == null || !Files.isDirectory(runDir) || endpoints == null || endpoints.isEmpty())
        {
            return 0;
        }
        final Path normRunDir = runDir.toAbsolutePath().normalize();
        final String runId = normRunDir.getFileName().toString();
        final String[] batchMeta = readBatchMetadata(normRunDir);
        final String batchName = batchMeta[0];
        final String environment = batchMeta[1];

        final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
            endpoints, 3000, 15000, 30000, 180000, 500, false
        );

        int count = 0;
        try (final Stream<Path> walk = Files.walk(normRunDir))
        {
            final List<Path> execJsonFiles = walk
                .filter(Files::isRegularFile)
                .filter(p -> {
                    final String name = p.getFileName().toString();
                    return name.endsWith(".json")
                        && !"run.json".equalsIgnoreCase(name)
                        && !"batch.json".equalsIgnoreCase(name)
                        && !"index-data.json".equalsIgnoreCase(name);
                })
                .toList();

            final Set<Path> executionParentDirs = new HashSet<>();
            for (final Path execJson : execJsonFiles)
            {
                if (execJson.getParent() != null)
                {
                    executionParentDirs.add(execJson.getParent().toAbsolutePath().normalize());
                }
            }

            final Set<Path> seenAttachments = new HashSet<>();
            for (final Path execJson : execJsonFiles)
            {
                final Path parentDir = execJson.getParent();
                final Path relParent = (parentDir != null && !parentDir.equals(normRunDir))
                    ? normRunDir.relativize(parentDir)
                    : null;

                String areaName = null;
                final String testClass;
                if (relParent != null && relParent.getNameCount() >= 2)
                {
                    areaName = relParent.getName(0).toString();
                    testClass = relParent.getName(relParent.getNameCount() - 1).toString();
                }
                else if (relParent != null && relParent.getNameCount() == 1)
                {
                    testClass = relParent.getName(0).toString();
                }
                else
                {
                    testClass = "DefaultClass";
                }
                if (areaName == null)
                {
                    areaName = readOptionalAreaName(execJson);
                }

                final Path attachmentRootDir = parentDir != null ? parentDir : normRunDir;
                final List<Path> attachments = collectSiblingAttachments(attachmentRootDir, normRunDir, executionParentDirs, seenAttachments);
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
        return count;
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
            catch (final Exception ignored)
            {
            }
        }
        return new String[] { batchName, environment };
    }

    private static String readOptionalAreaName(final Path execJson)
    {
        try
        {
            final JsonObject obj = JsonParser.parseString(Files.readString(execJson, StandardCharsets.UTF_8)).getAsJsonObject();
            if (obj.has("areaName") && !obj.get("areaName").isJsonNull())
            {
                final String area = obj.get("areaName").getAsString().trim();
                return area.isEmpty() ? null : area;
            }
        }
        catch (final Exception ignored)
        {
        }
        return null;
    }

    private static List<Path> collectSiblingAttachments(
        final Path dir,
        final Path normRunDir,
        final Set<Path> executionParentDirs,
        final Set<Path> seenAttachments) throws IOException
    {
        if (dir == null || !Files.isDirectory(dir))
        {
            return List.of();
        }
        final Path normDir = dir.toAbsolutePath().normalize();
        final List<Path> attachments = new ArrayList<>();
        if (normDir.equals(normRunDir))
        {
            try (final Stream<Path> files = Files.list(normDir))
            {
                for (final Path p : files.toList())
                {
                    final Path normalized = p.toAbsolutePath().normalize();
                    if (Files.isRegularFile(p) && !p.getFileName().toString().endsWith(".json") && seenAttachments.add(normalized))
                    {
                        attachments.add(p);
                    }
                }
            }
            return attachments;
        }
        collectAttachmentsRecursive(normDir, executionParentDirs, seenAttachments, attachments);
        return attachments;
    }

    private static void collectAttachmentsRecursive(
        final Path currentDir,
        final Set<Path> executionParentDirs,
        final Set<Path> seenAttachments,
        final List<Path> results) throws IOException
    {
        try (final Stream<Path> entries = Files.list(currentDir))
        {
            for (final Path p : entries.toList())
            {
                final Path normalized = p.toAbsolutePath().normalize();
                if (Files.isRegularFile(p))
                {
                    if (!p.getFileName().toString().endsWith(".json") && seenAttachments.add(normalized))
                    {
                        results.add(p);
                    }
                }
                else if (Files.isDirectory(p) && !containsExecutionDirBelow(normalized, executionParentDirs))
                {
                    collectAttachmentsRecursive(normalized, executionParentDirs, seenAttachments, results);
                }
            }
        }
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
