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

import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

/**
 * Unit tests for {@link AuraManagerProperties} verifying home/workspace path resolution
 * and canonical vs. legacy property precedence.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public class AuraManagerPropertiesTest
{
    @Test
    public void testDefaultsMatchLegacyCurrentWorkingDirectoryLayout()
    {
        final AuraManagerProperties props = new AuraManagerProperties();

        Assertions.assertEquals(Paths.get(".").normalize(), props.resolveHomeDir());
        Assertions.assertEquals(Paths.get("storage/runs").normalize(), props.resolveRunsDir());
        Assertions.assertEquals(Paths.get("storage/attachments").normalize(), props.resolveAttachmentsDir());
        Assertions.assertEquals(Paths.get("storage/report-settings.json").normalize(), props.resolveSettingsFile());
        Assertions.assertEquals(Paths.get("chat-history").normalize(), props.resolveChatHistoryDir());

        Assertions.assertEquals(Paths.get(".").normalize(), props.resolveWorkspaceRoot());
        Assertions.assertEquals(Paths.get("src/test/resources").normalize(), props.resolveTestsDir());
        Assertions.assertEquals(Paths.get("src/test/java").normalize(), props.resolveJavaTestsDir());
        Assertions.assertEquals(Paths.get("src/main/resources/com/xceptance/neodymium/aura/data").normalize(), props.resolveDataDir());
        Assertions.assertEquals(Paths.get("config").normalize(), props.resolveConfigDir());
    }

    @Test
    public void testCustomHomeAndWorkspaceRelocateAllDerivedPaths()
    {
        final AuraManagerProperties props = new AuraManagerProperties();
        props.setHome("/var/lib/aura");
        props.getWorkspace().setRoot("/opt/projects/my-tests");

        Assertions.assertEquals(Path.of("/var/lib/aura"), props.resolveHomeDir());
        Assertions.assertEquals(Path.of("/var/lib/aura/storage/runs"), props.resolveRunsDir());
        Assertions.assertEquals(Path.of("/var/lib/aura/storage/attachments"), props.resolveAttachmentsDir());
        Assertions.assertEquals(Path.of("/var/lib/aura/storage/report-settings.json"), props.resolveSettingsFile());
        Assertions.assertEquals(Path.of("/var/lib/aura/chat-history"), props.resolveChatHistoryDir());

        Assertions.assertEquals(Path.of("/opt/projects/my-tests"), props.resolveWorkspaceRoot());
        Assertions.assertEquals(Path.of("/opt/projects/my-tests/src/test/resources"), props.resolveTestsDir());
        Assertions.assertEquals(Path.of("/opt/projects/my-tests/src/test/java"), props.resolveJavaTestsDir());
        Assertions.assertEquals(Path.of("/opt/projects/my-tests/src/main/resources/com/xceptance/neodymium/aura/data"), props.resolveDataDir());
        Assertions.assertEquals(Path.of("/opt/projects/my-tests/config"), props.resolveConfigDir());
    }

    @Test
    public void testRelativeHomeDoesNotDoublePrefixDerivedPaths()
    {
        final AuraManagerProperties props = new AuraManagerProperties();
        props.setHome("custom-aura-home");

        Assertions.assertEquals(Paths.get("custom-aura-home/storage/runs"), props.resolveRunsDir());
        Assertions.assertEquals(Paths.get("custom-aura-home/storage/attachments"), props.resolveAttachmentsDir());
        Assertions.assertEquals(Paths.get("custom-aura-home/chat-history"), props.resolveChatHistoryDir());
    }

    @Test
    public void testCanonicalOverridesTakePrecedenceOverLegacyProperties()
    {
        final AuraManagerProperties props = new AuraManagerProperties();
        props.setHome("/var/lib/aura");
        props.getReport().getStorage().getRuns().setBaseDir("/legacy/runs");
        props.getReport().getStorage().getAttachments().getLocal().setBaseDir("/legacy/attachments");
        props.getReport().getStorage().getSettings().setFile("/legacy/settings.json");
        props.getChat().setHistoryDir("/legacy/chat");

        Assertions.assertEquals(Path.of("/legacy/runs"), props.resolveRunsDir());
        Assertions.assertEquals(Path.of("/legacy/attachments"), props.resolveAttachmentsDir());
        Assertions.assertEquals(Path.of("/legacy/settings.json"), props.resolveSettingsFile());
        Assertions.assertEquals(Path.of("/legacy/chat"), props.resolveChatHistoryDir());

        props.getStorage().setRunsDir("/canonical/runs");
        props.getStorage().setAttachmentsDir("/canonical/attachments");
        props.getStorage().setSettingsFile("/canonical/settings.json");
        props.getStorage().setChatHistoryDir("/canonical/chat");

        Assertions.assertEquals(Path.of("/canonical/runs"), props.resolveRunsDir());
        Assertions.assertEquals(Path.of("/canonical/attachments"), props.resolveAttachmentsDir());
        Assertions.assertEquals(Path.of("/canonical/settings.json"), props.resolveSettingsFile());
        Assertions.assertEquals(Path.of("/canonical/chat"), props.resolveChatHistoryDir());
    }

    @Test
    public void testH2JdbcUrlNormalizerFixesRelativeAndEmptyAuraHome(@TempDir final Path tempDir) throws Exception
    {
        final Path cwd = Paths.get("").toAbsolutePath().normalize();
        final String relHome = cwd.relativize(tempDir).toString().replace('\\', '/');

        // Relative aura.home without ./ prefix must normalize to an absolute path accepted by H2 2.x
        final String relNormalized = AuraH2DataSourceUrlNormalizer.normalizeH2JdbcUrl(
            "jdbc:h2:file:" + relHome + "/data/auradb;DB_CLOSE_ON_EXIT=FALSE",
            relHome,
            tempDir
        );
        Assertions.assertEquals(
            "jdbc:h2:file:" + tempDir.resolve("data/auradb").toAbsolutePath().normalize().toString().replace('\\', '/') + ";DB_CLOSE_ON_EXIT=FALSE",
            relNormalized
        );

        // Empty --aura.home="" expands ${aura.home:.}/data/auradb to /data/auradb; normalizer must rescue it to resolvedHomeDir
        final String emptyHomeNormalized = AuraH2DataSourceUrlNormalizer.normalizeH2JdbcUrl(
            "jdbc:h2:file:/data/auradb;DB_CLOSE_ON_EXIT=FALSE",
            "",
            tempDir
        );
        Assertions.assertEquals(
            "jdbc:h2:file:" + tempDir.resolve("data/auradb").toAbsolutePath().normalize().toString().replace('\\', '/') + ";DB_CLOSE_ON_EXIT=FALSE",
            emptyHomeNormalized
        );

        // Tilde (~) home and in-memory URLs remain untouched
        Assertions.assertEquals("jdbc:h2:file:~/auradb;DB_CLOSE_ON_EXIT=FALSE",
            AuraH2DataSourceUrlNormalizer.normalizeH2JdbcUrl("jdbc:h2:file:~/auradb;DB_CLOSE_ON_EXIT=FALSE", "~", tempDir));
        Assertions.assertEquals("jdbc:h2:mem:auradb_test",
            AuraH2DataSourceUrlNormalizer.normalizeH2JdbcUrl("jdbc:h2:mem:auradb_test", "", tempDir));

        // Verify a real file-backed HikariDataSource boots cleanly against the relative aura.home path
        final AuraManagerProperties props = new AuraManagerProperties();
        props.setHome(relHome);
        final MockEnvironment env = new MockEnvironment().withProperty("aura.home", relHome);
        final AuraH2DataSourceUrlNormalizer normalizer = new AuraH2DataSourceUrlNormalizer(env, props);

        try (final HikariDataSource ds = new HikariDataSource())
        {
            ds.setJdbcUrl("jdbc:h2:file:" + relHome + "/data/auradb;DB_CLOSE_ON_EXIT=FALSE");
            ds.setDriverClassName("org.h2.Driver");
            ds.setUsername("sa");
            ds.setPassword("");
            normalizer.postProcessBeforeInitialization(ds, "dataSource");
            try (final Connection conn = ds.getConnection())
            {
                Assertions.assertFalse(conn.isClosed());
            }
        }
        // Tilde (~) home expands under user.home consistently with H2's ~ expansion
        props.setHome("~/aura-home");
        final Path expectedTildeHome = Path.of(System.getProperty("user.home"), "aura-home").normalize();
        Assertions.assertEquals(expectedTildeHome, props.resolveHomeDir());
        Assertions.assertEquals(expectedTildeHome.resolve("storage/runs").normalize(), props.resolveRunsDir());
    }
}
