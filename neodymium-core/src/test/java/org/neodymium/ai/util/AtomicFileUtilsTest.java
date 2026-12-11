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
package org.neodymium.ai.util;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Test suite for {@link AtomicFileUtils}.
 *
 * @author AI-generated: Antigravity
 * @author Xceptance GmbH 2026
 */
public class AtomicFileUtilsTest
{
    @Test
    @DisplayName("Verify atomic string write creates file with expected content")
    public void testAtomicWrite(@TempDir final Path tempDir) throws IOException
    {
        final Path targetPath = tempDir.resolve("test-atomic.json");
        final String content = "{\"status\":\"running\",\"step\":1}";

        AtomicFileUtils.writeStringAtomic(targetPath, content);

        Assertions.assertTrue(Files.exists(targetPath), "File should exist after atomic write");
        final String readContent = Files.readString(targetPath, StandardCharsets.UTF_8);
        Assertions.assertEquals(content, readContent, "Content written atomically should match expected content");
    }

    @Test
    @DisplayName("Verify atomic string write with File overload works correctly")
    public void testAtomicWriteFileOverload(@TempDir final Path tempDir) throws IOException
    {
        final File targetFile = tempDir.resolve("test-file-overload.json").toFile();
        final String content = "{\"testName\":\"DemoTest\"}";

        AtomicFileUtils.writeStringAtomic(targetFile, content);

        Assertions.assertTrue(targetFile.exists(), "File should exist after atomic write");
        final String readContent = Files.readString(targetFile.toPath(), StandardCharsets.UTF_8);
        Assertions.assertEquals(content, readContent, "Content written atomically should match expected content");
    }

    @Test
    @DisplayName("Verify atomic overwrite updates file without leaving temp files behind")
    public void testAtomicOverwrite(@TempDir final Path tempDir) throws IOException
    {
        final Path targetPath = tempDir.resolve("test-overwrite.json");
        AtomicFileUtils.writeStringAtomic(targetPath, "{\"step\":1}");
        AtomicFileUtils.writeStringAtomic(targetPath, "{\"step\":2}");

        final String readContent = Files.readString(targetPath, StandardCharsets.UTF_8);
        Assertions.assertEquals("{\"step\":2}", readContent, "File should contain updated content");

        try (final var stream = Files.list(tempDir))
        {
            final long count = stream.count();
            Assertions.assertEquals(1, count, "Directory should only contain the final file and no leftover temp files");
        }
    }

    @Test
    @DisplayName("Verify atomic file copy creates, overwrites, handles no-ops, and leaves no temp files")
    public void testCopyAtomic(@TempDir final Path tempDir) throws IOException
    {
        final Path source1 = tempDir.resolve("src-video-1.mp4");
        final Path source2 = tempDir.resolve("src-video-2.mp4");
        final Path targetDir = tempDir.resolve("nested/target");
        final Path target = targetDir.resolve("video-final.mp4");

        Files.writeString(source1, "video-bytes-v1", StandardCharsets.UTF_8);
        Files.writeString(source2, "video-bytes-v2-longer", StandardCharsets.UTF_8);

        AtomicFileUtils.copyAtomic(source1, target);
        Assertions.assertTrue(Files.exists(target), "Target file should exist after atomic copy");
        Assertions.assertEquals("video-bytes-v1", Files.readString(target, StandardCharsets.UTF_8));

        AtomicFileUtils.copyAtomic(source2.toFile(), target.toFile());
        Assertions.assertEquals("video-bytes-v2-longer", Files.readString(target, StandardCharsets.UTF_8));

        // Same-path and missing-source calls should be safe no-ops
        AtomicFileUtils.copyAtomic(target, target);
        Assertions.assertEquals("video-bytes-v2-longer", Files.readString(target, StandardCharsets.UTF_8));
        AtomicFileUtils.copyAtomic(tempDir.resolve("does-not-exist.mp4"), target);
        Assertions.assertEquals("video-bytes-v2-longer", Files.readString(target, StandardCharsets.UTF_8));

        try (final var stream = Files.list(targetDir))
        {
            Assertions.assertEquals(1, stream.count(), "Target directory must contain only the destination file and no temp files");
        }
    }

    @Test
    @DisplayName("Verify atomic string write handles lone UTF-16 surrogates safely using replacement characters")
    public void testWriteStringAtomicHandlesLoneSurrogatesSafely(@TempDir final Path tempDir) throws IOException
    {
        final Path targetPath = tempDir.resolve("surrogate.html");
        final String contentWithLoneSurrogate = "Failure output with \uD83D lone surrogate";

        AtomicFileUtils.writeStringAtomic(targetPath, contentWithLoneSurrogate);

        Assertions.assertTrue(Files.exists(targetPath), "Target file must exist even with lone surrogate characters");
        final String readBack = Files.readString(targetPath, StandardCharsets.UTF_8);
        Assertions.assertTrue(readBack.contains("Failure output with "));
        Assertions.assertTrue(readBack.contains(" lone surrogate"));

        try (final var stream = Files.list(tempDir))
        {
            Assertions.assertEquals(1, stream.count(), "Directory must contain only the target file and no leftover temp files");
        }
    }
}
