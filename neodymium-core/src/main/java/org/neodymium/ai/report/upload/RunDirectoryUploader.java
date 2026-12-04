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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Utility for uploading an already-completed local run directory (e.g. from offline local runs
 * or CI retry steps) to one or more remote Aura Manager endpoints.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public final class RunDirectoryUploader
{
    private RunDirectoryUploader()
    {
    }

    /**
     * Scans a local run directory for execution JSON files and sibling attachments, uploads them
     * to the target endpoints, and finalizes the run.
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
        final String runId = runDir.getFileName().toString();
        final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
            endpoints, 3000, 15000, 30000, 180000, 500, false
        );

        int count = 0;
        try (final Stream<Path> walk = Files.walk(runDir))
        {
            final List<Path> execJsonFiles = walk
                .filter(Files::isRegularFile)
                .filter(p -> {
                    final String name = p.getFileName().toString();
                    return name.endsWith(".json")
                        && !"run.json".equalsIgnoreCase(name)
                        && !"batch.json".equalsIgnoreCase(name);
                })
                .toList();

            final Set<Path> seenAttachments = new HashSet<>();
            for (final Path execJson : execJsonFiles)
            {
                final Path parentDir = execJson.getParent();
                final String testClass = (parentDir != null && !parentDir.equals(runDir))
                    ? parentDir.getFileName().toString()
                    : "DefaultClass";
                final List<Path> attachments = collectSiblingAttachments(parentDir, seenAttachments);
                dispatcher.enqueueExecution(runId, testClass, testClass + "/" + execJson.getFileName(), execJson, attachments);
                count++;
            }
        }
        finally
        {
            dispatcher.flushAndShutdown();
        }
        return count;
    }

    private static List<Path> collectSiblingAttachments(final Path dir, final Set<Path> seenAttachments) throws IOException
    {
        if (dir == null || !Files.isDirectory(dir))
        {
            return List.of();
        }
        final List<Path> attachments = new ArrayList<>();
        try (final Stream<Path> files = Files.list(dir))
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
}
