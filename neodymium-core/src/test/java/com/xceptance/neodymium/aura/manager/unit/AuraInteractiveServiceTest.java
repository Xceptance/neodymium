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
package com.xceptance.neodymium.aura.manager.unit;

import com.xceptance.neodymium.ai.console.InteractiveConsoleEngine;
import com.xceptance.neodymium.ai.console.InteractiveConsoleEngine.ActionResult;
import com.xceptance.neodymium.aura.AuraInteractiveService;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.neodymium.ai.config.AiConfiguration;

/**
 * Unit tests for {@link AuraInteractiveService} verifying state management,
 * action synchronization, execution indices, and screenshot traversal safety.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
@Tag("unit")
@Tag("aura-manager")
public final class AuraInteractiveServiceTest
{
    private AuraInteractiveService interactiveService;

    @BeforeEach
    public void setUp()
    {
        interactiveService = new AuraInteractiveService();
    }

    @Test
    public void testThemePreferenceManagement()
    {
        Assertions.assertEquals("system", interactiveService.getActiveTheme());

        interactiveService.setActiveTheme("dark");
        Assertions.assertEquals("dark", interactiveService.getActiveTheme());

        interactiveService.setActiveTheme("light");
        Assertions.assertEquals("light", interactiveService.getActiveTheme());
    }

    @Test
    public void testExecutionIndexManagement()
    {
        interactiveService.resetExecutionIndexes();

        final int idx1 = interactiveService.getExecutionIndex("TestKey1");
        final int idx2 = interactiveService.getExecutionIndex("TestKey2");
        final int idx1Again = interactiveService.getExecutionIndex("TestKey1");

        Assertions.assertEquals(1, idx1);
        Assertions.assertEquals(2, idx2);
        Assertions.assertEquals(1, idx1Again);

        interactiveService.resetExecutionIndexes();
        final int idxAfterReset = interactiveService.getExecutionIndex("TestKey1");
        Assertions.assertEquals(1, idxAfterReset);
    }

    @Test
    public void testPushStateStatus()
    {
        final String validStateJson = "{\"runId\":\"run_123\",\"testName\":\"TestLogin\",\"status\":\"running\"}";

        final String okStatus = interactiveService.pushState(validStateJson, false);
        Assertions.assertEquals("ok", okStatus);
        Assertions.assertEquals("run_123", interactiveService.getLastProcessedRunId());

        final String stoppedStatus = interactiveService.pushState(validStateJson, true);
        Assertions.assertEquals("stopped", stoppedStatus);
    }

    @Test
    public void testPushStateWhenStoppedRejectsBeforeWritingToDiskOrFiringListener(@TempDir final File tempDir)
    {
        final String runId = "run_stopped_reject_777";
        final File storageRuns = new File(tempDir, "storage-runs");
        final String origStorageDir = System.getProperty("neodymium.ai.storageRuns.directory");
        final String origLogsDir = System.getProperty("neodymium.ai.consoleExecutionLogs.directory");
        final String origReportsDir = System.getProperty("neodymium.ai.report.disk.directory");
        final String origAllureDir = System.getProperty("allure.results.directory");
        final String origConsoleLogs = System.getProperty("neodymium.ai.consoleExecutionLogs");

        System.setProperty("neodymium.ai.storageRuns.directory", storageRuns.getAbsolutePath());
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", new File(tempDir, "console-logs").getAbsolutePath());
        System.setProperty("neodymium.ai.report.disk.directory", new File(tempDir, "ai-reports").getAbsolutePath());
        System.setProperty("allure.results.directory", new File(tempDir, "allure-results").getAbsolutePath());
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        AiConfiguration.resetInstance();

        try
        {
            interactiveService.setLastProcessedRunId("previous_run");
            final AtomicBoolean listenerCalled = new AtomicBoolean(false);
            interactiveService.setStatePushListener(id -> listenerCalled.set(true));

            final String payload = "{\"runId\":\"" + runId + "\",\"testClass\":\"SampleTest\",\"status\":\"running\",\"runActive\":true}";
            final String result = interactiveService.pushState(payload, true);

            Assertions.assertEquals("stopped", result);
            Assertions.assertEquals("previous_run", interactiveService.getLastProcessedRunId(),
                "Stopped pushState must not mutate lastProcessedRunId");
            Assertions.assertFalse(listenerCalled.get(), "Stopped pushState must not trigger statePushListener");
            Assertions.assertFalse(new File(storageRuns, runId).exists(),
                "Stopped pushState must not write execution snapshots to disk");
        }
        finally
        {
            restoreOrClearProperty("neodymium.ai.storageRuns.directory", origStorageDir);
            restoreOrClearProperty("neodymium.ai.consoleExecutionLogs.directory", origLogsDir);
            restoreOrClearProperty("neodymium.ai.report.disk.directory", origReportsDir);
            restoreOrClearProperty("allure.results.directory", origAllureDir);
            restoreOrClearProperty("neodymium.ai.consoleExecutionLogs", origConsoleLogs);
            AiConfiguration.resetInstance();
        }
    }

    @Test
    public void testPushStateWritesSingleExecutionFolderWithoutPhantomDirectory(@TempDir final File tempDir)
    {
        final String runId = "run_single_test_555";
        final File storageRuns = new File(tempDir, "storage-runs");
        System.setProperty("neodymium.ai.storageRuns.directory", storageRuns.getAbsolutePath());
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", new File(tempDir, "console-logs").getAbsolutePath());
        System.setProperty("neodymium.ai.report.disk.directory", new File(tempDir, "ai-reports").getAbsolutePath());
        System.setProperty("allure.results.directory", new File(tempDir, "allure-results").getAbsolutePath());
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        try
        {
            interactiveService.resetExecutionIndexes();
            final String validStateJson = "{\"runId\":\"" + runId + "\",\"testName\":\"TestLogin\",\"status\":\"running\"}";
            final String status = interactiveService.pushState(validStateJson, false);
            Assertions.assertEquals("ok", status);

            final File runDir = new File(storageRuns, runId);
            Assertions.assertTrue(runDir.exists(), "Target run directory must exist under storage-runs");

            final File[] phantomDirs = storageRuns.listFiles((dir, name) -> name.matches("^run_\\d{8}_\\d{6}$"));
            Assertions.assertTrue(phantomDirs == null || phantomDirs.length == 0,
                "No phantom timestamped directory should be created in storage-runs");

            final File[] allRunDirs = storageRuns.listFiles(File::isDirectory);
            Assertions.assertNotNull(allRunDirs);
            Assertions.assertEquals(1, allRunDirs.length, "Exactly one run directory must be created under storage-runs");
            Assertions.assertEquals(runId, allRunDirs[0].getName());
        }
        finally
        {
            System.clearProperty("neodymium.ai.storageRuns.directory");
            System.clearProperty("neodymium.ai.consoleExecutionLogs.directory");
            System.clearProperty("neodymium.ai.report.disk.directory");
            System.clearProperty("allure.results.directory");
            System.clearProperty("neodymium.ai.consoleExecutionLogs");
        }
    }

    @Test
    public void testWaitForActionWhenManuallyStopped() throws InterruptedException
    {
        final String response = interactiveService.waitForAction("pause_999", true);
        Assertions.assertNotNull(response);
        Assertions.assertTrue(response.contains("\"action\":\"ABORT\""), "Should return ABORT action payload when stopped");
    }

    @Test
    public void testSubmitActionValidation()
    {
        // Engine is initialized when needed or created
        interactiveService.getOrCreateConsoleEngine();

        final ActionResult invalidJsonResult = interactiveService.submitAction("not-valid-json");
        Assertions.assertEquals(400, invalidJsonResult.statusCode());
        Assertions.assertTrue(invalidJsonResult.responseBody().contains("Invalid JSON body"));
    }

    @Test
    public void testGetScreenshotFileDirectoryTraversalProtection()
    {
        Assertions.assertTrue(interactiveService.getScreenshotFile(null, null).isEmpty());
        Assertions.assertTrue(interactiveService.getScreenshotFile("../secret.png", null).isEmpty());
        Assertions.assertTrue(interactiveService.getScreenshotFile("sub/file.png", null).isEmpty());
        Assertions.assertTrue(interactiveService.getScreenshotFile("sub\\file.png", null).isEmpty());
    }

    @Test
    public void testGetScreenshotFileFromActiveDirectory(@TempDir final File tempDir) throws IOException
    {
        final File testScreenshot = new File(tempDir, "sample.png");
        Files.writeString(testScreenshot.toPath(), "test-image-data");

        System.setProperty("neodymium.ai.console.screenshotsDir", tempDir.getAbsolutePath());
        try
        {
            final Optional<File> resolved = interactiveService.getScreenshotFile("sample.png", null);
            Assertions.assertTrue(resolved.isPresent());
            Assertions.assertEquals(testScreenshot.getCanonicalPath(), resolved.get().getCanonicalPath());

            final Optional<File> notFound = interactiveService.getScreenshotFile("missing.png", null);
            Assertions.assertTrue(notFound.isEmpty());
        }
        finally
        {
            System.clearProperty("neodymium.ai.console.screenshotsDir");
        }
    }

    @Test
    public void testPushStateAcrossDistinctRunIdsIsolatesRunFoldersAndPreservesEarlierRun(@TempDir final Path tempDir) throws IOException
    {
        final Path allureDir = tempDir.resolve("allure-results");
        final Path logsDir = tempDir.resolve("console-logs");
        final Path reportsDir = tempDir.resolve("ai-reports");
        final Path storageDir = tempDir.resolve("storage-runs");

        final String origAllure = System.getProperty("allure.results.directory");
        final String origEnabled = System.getProperty("neodymium.ai.consoleExecutionLogs");
        final String origLogsDir = System.getProperty("neodymium.ai.consoleExecutionLogs.directory");
        final String origReportsDir = System.getProperty("neodymium.ai.report.disk.directory");
        final String origStorageDir = System.getProperty("neodymium.ai.storageRuns.directory");

        System.setProperty("allure.results.directory", allureDir.toString());
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", logsDir.toString());
        System.setProperty("neodymium.ai.report.disk.directory", reportsDir.toString());
        System.setProperty("neodymium.ai.storageRuns.directory", storageDir.toString());
        InteractiveConsoleEngine.resetExecutionIndexes();
        AiConfiguration.resetInstance();

        try
        {
            final String runAState = "{"
                + "\"runId\":\"run_20261124_200001\","
                + "\"testClass\":\"com.xceptance.WikipediaSearchTest\","
                + "\"testName\":\"WikipediaSearchTest :: search · ds1\","
                + "\"status\":\"healed\","
                + "\"llmCalls\":[{\"id\":\"heal-call-a\"}],"
                + "\"blocks\":{\"steps\":[{\"instruction\":\"Type query\",\"status\":\"healed\",\"llmCalls\":[{\"id\":\"heal-call-a\"}]}]}"
                + "}";
            final String runBState = "{"
                + "\"runId\":\"run_20261124_200002\","
                + "\"testClass\":\"com.xceptance.WikipediaSearchTest\","
                + "\"testName\":\"WikipediaSearchTest :: search · ds1\","
                + "\"status\":\"healed\","
                + "\"llmCalls\":[],"
                + "\"blocks\":{\"steps\":[{\"instruction\":\"Type query\",\"status\":\"healed\",\"llmCalls\":[]}]}"
                + "}";

            Assertions.assertEquals("ok", interactiveService.pushState(runAState, false));
            Assertions.assertEquals("ok", interactiveService.pushState(runBState, false));
            Assertions.assertEquals("run_20261124_200002", interactiveService.getLastProcessedRunId());

            for (final Path root : List.of(storageDir, logsDir, reportsDir))
            {
                final Path runADir = root.resolve("run_20261124_200001/WikipediaSearchTest");
                final Path runBDir = root.resolve("run_20261124_200002/WikipediaSearchTest");
                final Path runAFile = findSingleExecutionJson(runADir);
                final Path runBFile = findSingleExecutionJson(runBDir);
                Assertions.assertTrue(Files.exists(runAFile), "Run A JSON must remain in its own folder under " + root);
                Assertions.assertTrue(Files.exists(runBFile), "Run B JSON must be written to its own folder under " + root);

                final String runAContent = Files.readString(runAFile);
                final String runBContent = Files.readString(runBFile);
                Assertions.assertTrue(runAContent.contains("heal-call-a"), "Run A LLM call must remain intact");
                Assertions.assertFalse(runAContent.contains("run_20261124_200002"), "Run A file must not be overwritten by Run B");
                Assertions.assertTrue(runBContent.contains("run_20261124_200002"), "Run B file must contain Run B state");
                Assertions.assertFalse(runBContent.contains("heal-call-a"), "Run B file must not inherit Run A LLM calls");
            }
        }
        finally
        {
            InteractiveConsoleEngine.resetExecutionIndexes();
            restoreOrClearProperty("allure.results.directory", origAllure);
            restoreOrClearProperty("neodymium.ai.consoleExecutionLogs", origEnabled);
            restoreOrClearProperty("neodymium.ai.consoleExecutionLogs.directory", origLogsDir);
            restoreOrClearProperty("neodymium.ai.report.disk.directory", origReportsDir);
            restoreOrClearProperty("neodymium.ai.storageRuns.directory", origStorageDir);
            AiConfiguration.resetInstance();
        }
    }

    private static Path findSingleExecutionJson(final Path classDir) throws IOException
    {
        Assertions.assertTrue(Files.isDirectory(classDir), "Expected class directory to exist: " + classDir);
        try (final Stream<Path> files = Files.list(classDir))
        {
            final List<Path> matches = files
                .filter(p -> {
                    final String name = p.getFileName().toString();
                    return name.startsWith("console-execution-") && name.endsWith(".json");
                })
                .toList();
            Assertions.assertEquals(1, matches.size(), "Expected exactly 1 execution JSON in " + classDir + " but found " + matches);
            return matches.getFirst();
        }
    }

    private static void restoreOrClearProperty(final String key, final String originalValue)
    {
        if (originalValue != null)
        {
            System.setProperty(key, originalValue);
        }
        else
        {
            System.clearProperty(key);
        }
    }
}
