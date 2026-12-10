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
package com.xceptance.aura.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/**
 * Single-source-of-truth helper for validating path segments, relative subpaths,
 * symlink containment, and write-target safety across Aura Manager storage and serving layers.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public final class SafePathResolver
{
    private SafePathResolver()
    {
    }

    /**
     * Validates that a single path segment (such as {@code runId}, {@code areaName}, or {@code testClass})
     * is non-blank and free of traversal segments, separators, drive prefixes, or null bytes.
     *
     * @param raw raw path segment candidate
     * @return {@code true} if safe to resolve as a single directory or file name segment
     */
    public static boolean isSafeSegment(final String raw)
    {
        if (raw == null || raw.isBlank())
        {
            return false;
        }
        final String trimmed = raw.trim();
        return !".".equals(trimmed)
            && !"..".equals(trimmed)
            && !trimmed.contains("/")
            && !trimmed.contains("\\")
            && !trimmed.contains(":")
            && trimmed.indexOf('\0') < 0;
    }

    /**
     * Validates and splits a forward-slash relative path into safe segments.
     * Rejects empty segments, {@code .}, {@code ..}, leading slashes, backslashes, colons, and null bytes.
     *
     * @param raw raw relative path candidate
     * @return array of safe path segments, or {@code null} if invalid
     */
    public static String[] splitSafeRelativePath(final String raw)
    {
        if (raw == null || raw.isBlank())
        {
            return null;
        }
        final String trimmed = raw.trim();
        if (trimmed.startsWith("/") || trimmed.contains("\\") || trimmed.contains(":") || trimmed.indexOf('\0') >= 0)
        {
            return null;
        }
        final String[] parts = trimmed.split("/", -1);
        for (final String part : parts)
        {
            if (part.isEmpty() || ".".equals(part) || "..".equals(part))
            {
                return null;
            }
        }
        return parts;
    }

    /**
     * Resolves an existing regular, readable file strictly contained within {@code rootDir} and
     * {@code canonicalBoundary}, rejecting any symlink segment beneath {@code rootDir}.
     *
     * @param rootDir logical base directory for the relative path
     * @param canonicalBoundary canonical boundary that both {@code rootDir} and the target must stay inside
     * @param relativePath relative forward-slash path beneath {@code rootDir}
     * @return normalized path to the verified existing file, or {@code null} if invalid or unsafe
     */
    public static Path resolveExistingFile(final Path rootDir, final Path canonicalBoundary, final String relativePath)
    {
        if (rootDir == null || canonicalBoundary == null)
        {
            return null;
        }
        final String[] parts = splitSafeRelativePath(relativePath);
        if (parts == null)
        {
            return null;
        }
        try
        {
            if (!Files.isDirectory(rootDir))
            {
                return null;
            }
            final Path realRoot = rootDir.toRealPath();
            if (!realRoot.startsWith(canonicalBoundary))
            {
                return null;
            }
            Path current = rootDir;
            for (final String part : parts)
            {
                current = current.resolve(part);
                if (Files.exists(current, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(current))
                {
                    return null;
                }
            }
            final Path resolved = current.normalize();
            if (!resolved.startsWith(rootDir) || resolved.equals(rootDir) || !Files.isRegularFile(resolved) || !Files.isReadable(resolved))
            {
                return null;
            }
            final Path realResolved = resolved.toRealPath();
            if (!realResolved.startsWith(realRoot) || !realResolved.startsWith(canonicalBoundary))
            {
                return null;
            }
            return resolved;
        }
        catch (final IOException | InvalidPathException e)
        {
            return null;
        }
    }

    /**
     * Verifies that {@code targetFile} lies strictly inside {@code rootDir} and that no existing path segment
     * strictly below {@code rootDir} is a symbolic link or escapes {@code rootDir}'s canonical path.
     * Symlinked {@code rootDir} configurations themselves are allowed.
     *
     * @param rootDir configured storage root directory
     * @param targetFile target file path to validate prior to directory creation or writing
     * @throws IOException if canonical path resolution fails
     * @throws IllegalArgumentException if the target escapes {@code rootDir} or traverses a symbolic link below {@code rootDir}
     */
    public static void verifySafeWriteTarget(final Path rootDir, final Path targetFile) throws IOException
    {
        if (rootDir == null || targetFile == null)
        {
            throw new IllegalArgumentException("Storage root and target file must not be null.");
        }
        final Path normRoot = rootDir.toAbsolutePath().normalize();
        final Path normTarget = targetFile.toAbsolutePath().normalize();
        if (!normTarget.startsWith(normRoot) || normTarget.equals(normRoot))
        {
            throw new IllegalArgumentException("Target path escapes storage root.");
        }
        if (Files.exists(normTarget, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(normTarget))
        {
            throw new IllegalArgumentException("Target path must not be a symbolic link.");
        }
        if (!Files.exists(normRoot))
        {
            return;
        }
        final Path realRoot = normRoot.toRealPath();
        final Path relative = normRoot.relativize(normTarget);
        Path current = normRoot;
        for (final Path segment : relative)
        {
            current = current.resolve(segment);
            if (!Files.exists(current, LinkOption.NOFOLLOW_LINKS))
            {
                break;
            }
            if (Files.isSymbolicLink(current))
            {
                throw new IllegalArgumentException("Target path contains symbolic link.");
            }
            if (Files.exists(current))
            {
                final Path realCurrent = current.toRealPath();
                if (!realCurrent.startsWith(realRoot))
                {
                    throw new IllegalArgumentException("Target path escapes storage root.");
                }
            }
        }
    }

    /**
     * Verifies after directory creation that the canonical parent of {@code targetFile} still resides
     * within {@code baseRoot}'s canonical path.
     *
     * @param baseRoot configured storage root directory
     * @param targetFile target file whose parent directory was created
     * @throws IOException if canonical path resolution fails
     * @throws IllegalArgumentException if the canonical parent escapes {@code baseRoot}
     */
    public static void verifyPostCreateContainment(final Path baseRoot, final Path targetFile) throws IOException
    {
        final Path realRoot = baseRoot.toRealPath();
        final Path realParent = targetFile.getParent().toRealPath();
        if (!realParent.startsWith(realRoot))
        {
            throw new IllegalArgumentException("Target directory escapes storage root.");
        }
    }
}
