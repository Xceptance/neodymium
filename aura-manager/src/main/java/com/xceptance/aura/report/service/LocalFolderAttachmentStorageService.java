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
package com.xceptance.aura.report.service;

import com.xceptance.aura.config.AuraManagerProperties;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriUtils;

/**
 * Pluggable implementation storing attachments in a configurable local disk folder.
 *
 * @author Xceptance GmbH 2026
 */
@Service
@ConditionalOnProperty(name = "aura.report.storage.attachments.provider", havingValue = "local", matchIfMissing = true)
public class LocalFolderAttachmentStorageService implements AttachmentStorageService
{
    private static final Logger LOG = LoggerFactory.getLogger(LocalFolderAttachmentStorageService.class);

    private final AuraManagerProperties properties;

    public LocalFolderAttachmentStorageService()
    {
        this(new AuraManagerProperties());
    }

    @Autowired
    public LocalFolderAttachmentStorageService(final AuraManagerProperties properties)
    {
        this.properties = properties != null ? properties : new AuraManagerProperties();
    }

    @Override
    public String storeAttachment(final String runId, final String filename, final byte[] content, final String contentType)
    {
        try
        {
            final Path file = resolveSafeAttachmentPath(runId, filename);
            if (file == null)
            {
                LOG.warn("Rejected unsafe attachment path for run {}: {}", runId, filename);
                return "";
            }
            Files.createDirectories(file.getParent());
            Files.write(file, content);
            LOG.info("Saved local attachment for run {}: {}", runId, file.toAbsolutePath());
            return buildEncodedAttachmentUrl(runId.trim(), filename.trim());
        }
        catch (final IOException e)
        {
            LOG.error("Failed to store local attachment for run {}: {}", runId, e.getMessage(), e);
            return "";
        }
    }

    @Override
    public Optional<byte[]> readAttachment(final String runId, final String filename)
    {
        final Path file = resolveSafeAttachmentPath(runId, filename);
        if (file == null || !Files.isRegularFile(file) || !Files.isReadable(file))
        {
            return Optional.empty();
        }
        try
        {
            return Optional.of(Files.readAllBytes(file));
        }
        catch (final IOException e)
        {
            LOG.warn("Failed to read local attachment for run {} ({}): {}", runId, filename, e.getMessage());
            return Optional.empty();
        }
    }

    private Path resolveSafeAttachmentPath(final String runId, final String filename)
    {
        if (runId == null || runId.isBlank() || filename == null || filename.isBlank())
        {
            return null;
        }
        final String trimmedRunId = runId.trim();
        final String trimmedFilename = filename.trim();
        if (".".equals(trimmedRunId) || trimmedRunId.contains("..") || trimmedRunId.contains("/") || trimmedRunId.contains("\\")
            || trimmedRunId.contains(":") || trimmedRunId.indexOf('\0') >= 0
            || ".".equals(trimmedFilename) || trimmedFilename.contains("..") || trimmedFilename.contains("\\")
            || trimmedFilename.contains(":") || trimmedFilename.indexOf('\0') >= 0)
        {
            return null;
        }
        try
        {
            final Path runsRoot = properties.resolveAttachmentsDir().resolve("runs").toAbsolutePath().normalize();
            final Path runDir = runsRoot.resolve(trimmedRunId).normalize();
            if (!runDir.startsWith(runsRoot) || runDir.equals(runsRoot))
            {
                return null;
            }
            final Path resolved = runDir.resolve(trimmedFilename).normalize();
            if (!resolved.startsWith(runDir) || resolved.equals(runDir))
            {
                return null;
            }
            if (Files.exists(resolved, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(resolved))
            {
                return null;
            }
            if (Files.exists(runsRoot))
            {
                final Path realRunsRoot = runsRoot.toRealPath();
                final Path realRunRoot = Files.exists(runDir) ? runDir.toRealPath() : null;
                if (realRunRoot != null && !realRunRoot.startsWith(realRunsRoot))
                {
                    return null;
                }
                Path check = Files.exists(resolved) ? resolved : resolved.getParent();
                while (check != null && !Files.exists(check, LinkOption.NOFOLLOW_LINKS))
                {
                    if (check.equals(runsRoot))
                    {
                        break;
                    }
                    check = check.getParent();
                }
                if (check != null)
                {
                    if (Files.isSymbolicLink(check))
                    {
                        return null;
                    }
                    if (Files.exists(check))
                    {
                        final Path realCheck = check.toRealPath();
                        if (!realCheck.startsWith(realRunsRoot) || (realRunRoot != null && !realCheck.startsWith(realRunRoot)))
                        {
                            return null;
                        }
                    }
                }
            }
            return resolved;
        }
        catch (final IOException | InvalidPathException e)
        {
            return null;
        }
    }

    private static String buildEncodedAttachmentUrl(final String runId, final String relativeFilename)
    {
        final StringBuilder sb = new StringBuilder("/runs/");
        sb.append(UriUtils.encodePathSegment(runId, StandardCharsets.UTF_8));
        for (final String seg : relativeFilename.replace('\\', '/').split("/", -1))
        {
            if (!seg.isEmpty())
            {
                sb.append('/').append(UriUtils.encodePathSegment(seg, StandardCharsets.UTF_8));
            }
        }
        return sb.toString();
    }

    @Override
    public void deleteRunAttachments(final String runId)
    {
        final Path runDir = resolveSafeRunDir(runId);
        if (runDir == null)
        {
            LOG.warn("Rejected unsafe runId for attachment deletion: {}", runId);
            return;
        }
        try
        {
            if (Files.exists(runDir))
            {
                try (final Stream<Path> walk = Files.walk(runDir))
                {
                    walk.map(Path::toFile)
                        .sorted((o1, o2) -> -o1.compareTo(o2))
                        .forEach(File::delete);
                }
                LOG.info("Deleted local attachment folder for run {}", runId);
            }
        }
        catch (final IOException e)
        {
            LOG.warn("Failed to delete local attachments for run {}: {}", runId, e.getMessage());
        }
    }

    private Path resolveSafeRunDir(final String runId)
    {
        if (runId == null || runId.isBlank())
        {
            return null;
        }
        final String trimmed = runId.trim();
        if (".".equals(trimmed) || trimmed.contains("..") || trimmed.contains("/") || trimmed.contains("\\")
            || trimmed.contains(":") || trimmed.indexOf('\0') >= 0)
        {
            return null;
        }
        final Path runsRoot = properties.resolveAttachmentsDir().resolve("runs").toAbsolutePath().normalize();
        final Path runDir = runsRoot.resolve(trimmed).normalize();
        if (!runDir.startsWith(runsRoot) || runDir.equals(runsRoot))
        {
            return null;
        }
        return runDir;
    }
}
