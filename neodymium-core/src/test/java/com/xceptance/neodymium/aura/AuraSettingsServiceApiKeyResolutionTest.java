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
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Deterministic unit tests for {@link AuraSettingsService#resolveApiKeyFromConfigDirectory()}
 * verifying file precedence and case-insensitive key matching independently of host environment
 * variables or CWD configuration files.
 *
 * @author AI-generated: Gemini 4 Neon (High)
 * @author Xceptance GmbH 2026
 */
@Tag("unit")
@Tag("aura-manager")
public final class AuraSettingsServiceApiKeyResolutionTest
{
    @Test
    public void testCommentedKeyReturnsNull(@TempDir final Path tempDir) throws IOException
    {
        Files.writeString(tempDir.resolve("ai.properties"), """
                neodymium.ai.provider = gemini
                # neodymium.ai.apiKey = ${GEMINI_API_KEY}
                """);

        final AuraSettingsService service = new AuraSettingsService(tempDir);
        Assertions.assertNull(service.resolveApiKeyFromConfigDirectory(),
                "Commented API key without active overrides must resolve to null");
    }

    @Test
    public void testCaseInsensitiveKeyResolutionAndHasConfiguredApiKey(@TempDir final Path tempDir) throws IOException
    {
        Files.writeString(tempDir.resolve("ai.properties"), "# neodymium.ai.apiKey = ${GEMINI_API_KEY}\n");
        Files.writeString(tempDir.resolve("dev-neodymium.properties"), "neodymium.ai.apikey = lowercase-key-123\n");

        final AuraSettingsService service = new AuraSettingsService(tempDir);
        Assertions.assertEquals("lowercase-key-123", service.resolveApiKeyFromConfigDirectory());
        Assertions.assertTrue(service.hasConfiguredApiKey());
    }

    @Test
    public void testFilePrecedenceAcrossConfigDirectory(@TempDir final Path tempDir) throws IOException
    {
        Files.writeString(tempDir.resolve("neodymium.properties"), "neodymium.ai.apiKey = neo-key\n");
        final AuraSettingsService service = new AuraSettingsService(tempDir);
        Assertions.assertEquals("neo-key", service.resolveApiKeyFromConfigDirectory());

        Files.writeString(tempDir.resolve("ai.properties"), "neodymium.ai.apiKey = ai-key\n");
        Assertions.assertEquals("ai-key", service.resolveApiKeyFromConfigDirectory());

        Files.writeString(tempDir.resolve("credentials.properties"), "neodymium.ai.apiKey = cred-key\n");
        Assertions.assertEquals("cred-key", service.resolveApiKeyFromConfigDirectory());

        Files.writeString(tempDir.resolve("dev-neodymium.properties"), "neodymium.ai.apiKey = dev-global-key\n");
        Assertions.assertEquals("dev-global-key", service.resolveApiKeyFromConfigDirectory(),
                "dev-neodymium.properties must override earlier configuration files");
    }
}
