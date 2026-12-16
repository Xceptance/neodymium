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
package org.neodymium.ai.resources;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;

/**
 * Concrete implementation of {@link PlaybookResourceManager} that reads,
 * writes, and resolves relative files on the local filesystem.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public final class LocalFileResourceManager implements PlaybookResourceManager
{
    /**
     * The root base directory under which all relative file operations are resolved.
     */
    private final Path baseDirectory;
    private final boolean readOnly;

    /**
     * Constructs a LocalFileResourceManager with the specified base directory.
     *
     * @param baseDirectory the base directory for file operations
     */
    public LocalFileResourceManager(final Path baseDirectory)
    {
        this(baseDirectory, false);
    }

    /**
     * Constructs a LocalFileResourceManager with the specified base directory and optional read-only mode.
     *
     * @param baseDirectory the base directory for file operations
     * @param readOnly      when {@code true}, {@link #write} and {@link #delete} throw {@link UnsupportedOperationException}
     */
    public LocalFileResourceManager(final Path baseDirectory, final boolean readOnly)
    {
        this.baseDirectory = Objects.requireNonNull(baseDirectory, "baseDirectory must not be null")
                .toAbsolutePath()
                .normalize();
        this.readOnly = readOnly;
    }

    /**
     * Checks whether a confined regular file exists for the given relative identifier.
     *
     * @param identifier relative path inside the base directory
     * @return {@code true} if the path resolves safely inside {@link #baseDirectory} and is a regular file
     */
    public boolean exists(final String identifier)
    {
        try
        {
            return Files.isRegularFile(resolveConfined(identifier));
        }
        catch (final IOException e)
        {
            return false;
        }
    }

    private Path resolveConfined(final String identifier) throws IOException
    {
        if (identifier == null || identifier.isBlank())
        {
            throw new IOException("Access denied: Blank path");
        }
        final String normalized = identifier.trim().replace('\\', '/');
        if (normalized.startsWith("/"))
        {
            throw new IOException("Access denied: Path escapes base directory: " + identifier);
        }
        final Path parsed;
        try
        {
            parsed = Path.of(normalized);
        }
        catch (final InvalidPathException e)
        {
            throw new IOException("Access denied: Invalid path: " + identifier, e);
        }
        if (parsed.isAbsolute())
        {
            throw new IOException("Access denied: Path escapes base directory: " + identifier);
        }
        final Path target = this.baseDirectory.resolve(parsed).normalize();
        if (!target.startsWith(this.baseDirectory) || target.equals(this.baseDirectory))
        {
            throw new IOException("Access denied: Path escapes base directory: " + identifier);
        }
        final Path realBase = resolveRealPathViaExistingAncestor(this.baseDirectory, identifier);
        final Path realTarget = resolveRealPathViaExistingAncestor(target, identifier);
        if (!realTarget.startsWith(realBase) || realTarget.equals(realBase))
        {
            throw new IOException("Access denied: Path escapes base directory: " + identifier);
        }
        return target;
    }

    private static Path resolveRealPathViaExistingAncestor(final Path path, final String identifier) throws IOException
    {
        Path existingAncestor = path;
        while (existingAncestor != null && !Files.exists(existingAncestor, LinkOption.NOFOLLOW_LINKS))
        {
            existingAncestor = existingAncestor.getParent();
        }
        if (existingAncestor == null)
        {
            return path;
        }
        final Path realAncestor;
        try
        {
            realAncestor = existingAncestor.toRealPath();
        }
        catch (final IOException e)
        {
            throw new IOException("Access denied: Path escapes base directory: " + identifier, e);
        }
        return realAncestor.resolve(existingAncestor.relativize(path)).normalize();
    }

    /**
     * Opens an input stream to read a resource's raw content from the local disk.
     *
     * @param identifier the relative resource path
     * @return the input stream to read the file
     * @throws IOException if the file does not exist or cannot be read
     */
    @Override
    public InputStream read(final String identifier) throws IOException
    {
        final Path target = resolveConfined(identifier);
        if (!Files.exists(target))
        {
            throw new FileNotFoundException("File not found: " + target);
        }
        return Files.newInputStream(target);
    }

    /**
     * Writes raw content to a file on the local disk atomically using a temporary file.
     * Automatically creates any missing parent directories.
     *
     * @param identifier the relative resource path
     * @param content the content to write
     * @throws IOException if writing to the file fails
     */
    @Override
    public void write(final String identifier, final String content) throws IOException
    {
        if (this.readOnly)
        {
            throw new UnsupportedOperationException("Read-only LocalFileResourceManager cannot write: " + identifier);
        }
        final Path target = resolveConfined(identifier);
        final Path parent = target.getParent();
        final Path dir = parent != null ? parent : this.baseDirectory;
        Files.createDirectories(dir);

        final Path tempFile = Files.createTempFile(dir, "recording-", ".tmp");
        try
        {
            Files.writeString(tempFile, content, StandardCharsets.UTF_8);
            try
            {
                Files.move(tempFile, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            }
            catch (final AtomicMoveNotSupportedException e)
            {
                Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        finally
        {
            Files.deleteIfExists(tempFile);
        }
    }

    @Override
    public void delete(final String identifier) throws IOException
    {
        if (this.readOnly)
        {
            throw new UnsupportedOperationException("Read-only LocalFileResourceManager cannot delete: " + identifier);
        }
        final Path target = resolveConfined(identifier);
        Files.deleteIfExists(target);
    }

    /**
     * Resolves a relative resource inclusion path against a parent file path.
     * Normalizes the result and returns a string with standardized forward slashes.
     *
     * @param parentIdentifier the identifier of the parent file
     * @param relativePath the relative path to resolve
     * @return the normalized relative path string
     */
    @Override
    public String resolveInclude(final String parentIdentifier, final String relativePath)
    {
        if (relativePath == null || relativePath.isBlank())
        {
            return relativePath;
        }
        final String cleanRel = relativePath.trim().replace('\\', '/');
        if (parentIdentifier == null || parentIdentifier.isEmpty()
            || cleanRel.startsWith("playbooks/") || cleanRel.startsWith("ai-playbooks/") || cleanRel.startsWith("src/") || cleanRel.startsWith("/"))
        {
            return Path.of(cleanRel).normalize().toString().replace('\\', '/');
        }

        final Path parent = Path.of(parentIdentifier.trim().replace('\\', '/'));
        final Path parentDir = parent.getParent();

        final Path resolved;
        if (parentDir == null)
        {
            resolved = Path.of(cleanRel).normalize();
        }
        else
        {
            resolved = parentDir.resolve(cleanRel).normalize();
        }

        return resolved.toString().replace('\\', '/');
    }
}
