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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xceptance.neodymium.ai.console.InteractiveConsoleEngine;
import com.xceptance.neodymium.aura.AuraFileService;
import com.xceptance.neodymium.aura.AuraInteractiveService;
import com.xceptance.neodymium.aura.AuraQueueService;
import com.xceptance.neodymium.aura.AuraReportingService;
import com.xceptance.neodymium.aura.QueueRunProgressListener;
import com.xceptance.neodymium.aura.dto.DatasetSelection;
import com.xceptance.neodymium.aura.dto.RunRequest;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.neodymium.ai.config.AiConfiguration;

/**
 * Unit tests for {@link AuraQueueService} process lifecycle, error log extraction, and stop handling.
 *
 * @author AI-generated: Antigravity
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
@Tag("unit")
@Tag("aura-manager")
public final class AuraQueueServiceTest
{
    private AuraReportingService reportingService;
    private AuraInteractiveService interactiveService;
    private AuraQueueService queueService;

    @BeforeEach
    public void setUp()
    {
        reportingService = new AuraReportingService();
        interactiveService = new AuraInteractiveService();
        queueService = new AuraQueueService(reportingService, interactiveService);
    }

    @Test
    public void testStopProcessWhenNoActiveProcess()
    {
        Assertions.assertDoesNotThrow(() -> {
            queueService.stopProcess();
        });
        Assertions.assertTrue(queueService.isManuallyStopped());
    }

    @Test
    public void testIsRunManuallyStoppedAfterIdleStopDoesNotRejectExternalRunId()
    {
        queueService.stopProcess();

        Assertions.assertTrue(queueService.isManuallyStopped());
        Assertions.assertTrue(queueService.isRunManuallyStopped(null),
            "Blank or null runId should still report manually stopped when queue was stopped");
        Assertions.assertFalse(queueService.isRunManuallyStopped("run_external_cli_999"),
            "Idle stop with no active queue runId must not reject unrelated external runs with a concrete runId");
    }

    @Test
    public void testStopCurrentTestWhenNoActiveProcess()
    {
        Assertions.assertDoesNotThrow(() -> {
            queueService.stopCurrentTest();
        });
    }

    @Test
    public void testSetManuallyStopped()
    {
        queueService.setManuallyStopped(true);
        Assertions.assertTrue(queueService.isManuallyStopped());

        queueService.setManuallyStopped(false);
        Assertions.assertFalse(queueService.isManuallyStopped());
    }

    @Test
    public void testBroadcastLogFormatting() throws Exception
    {
        final String rawLog = "\u001B[32m[INFO]\u001B[0m Test log with ANSI escape codes";
        queueService.broadcastLog(rawLog);

        final Field logsField = AuraQueueService.class.getDeclaredField("currentRunLogs");
        logsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        final List<String> logs = (List<String>) logsField.get(queueService);

        Assertions.assertFalse(logs.isEmpty());
        Assertions.assertEquals("[INFO] Test log with ANSI escape codes", logs.get(0));
    }

    @Test
    public void testRunningQueueGuard() throws Exception
    {
        final Field runningField = AuraQueueService.class.getDeclaredField("runningQueue");
        runningField.setAccessible(true);
        final AtomicBoolean runningQueue = (AtomicBoolean) runningField.get(queueService);

        Assertions.assertFalse(runningQueue.get());
        runningQueue.set(true);
        Assertions.assertTrue(runningQueue.get());
    }

    @Test
    public void testAddRunCompletedListenerMulticast() throws Exception
    {
        final AtomicInteger count1 = new AtomicInteger(0);
        final AtomicInteger count2 = new AtomicInteger(0);

        final Consumer<String> l1 = id -> count1.incrementAndGet();
        final Consumer<String> l2 = id -> count2.incrementAndGet();

        queueService.addRunCompletedListener(l1);
        queueService.addRunCompletedListener(l2);

        final Field listenersField = AuraQueueService.class.getDeclaredField("onRunCompletedListeners");
        listenersField.setAccessible(true);
        @SuppressWarnings("unchecked")
        final List<Consumer<String>> listeners =
                (List<Consumer<String>>) listenersField.get(queueService);

        Assertions.assertEquals(2, listeners.size());
        for (final Consumer<String> listener : listeners)
        {
            listener.accept("run_123");
        }

        Assertions.assertEquals(1, count1.get());
        Assertions.assertEquals(1, count2.get());

        queueService.removeRunCompletedListener(l1);
        Assertions.assertEquals(1, listeners.size());
    }

    @Test
    public void testRunCompletedListenerObservesIdleQueue()
    {
        final AtomicBoolean queueWasIdleWhenNotified = new AtomicBoolean(false);
        final Consumer<String> listener = runId -> {
            queueWasIdleWhenNotified.set(!queueService.isRunningQueue());
        };

        queueService.addRunCompletedListener(listener);
        // Verify when queue is idle, listener executes and observes non-running queue
        listener.accept("run_idle_test");
        Assertions.assertTrue(queueWasIdleWhenNotified.get());
    }

    @Test
    public void testExtractSubprocessErrorMessageOnPlaybookParseException()
    {
        final List<String> logs = List.of(
            "2026-09-30T09:42:03.710+02:00  INFO 10956 --- [aura-manager] [raQueueExecutor] c.x.neodymium.aura.AuraQueueService      : [Aura Subprocess] [ERROR] com.xceptance.neodymium.aura.sandbox.Aura_tests_stokke_stokkeOrderPayPalTest_yml_Test.executeYamlTest  Time elapsed: 5.638 s  <<< ERROR!",
            "2026-09-30T09:42:03.712+02:00  INFO 10956 --- [aura-manager] [raQueueExecutor] c.x.neodymium.aura.AuraQueueService      : [Aura Subprocess] java.lang.RuntimeException: Failed to parse playbook: tests/stokke/stokkeOrderPayPalTest.yml",
            "2026-09-30T09:42:03.713+02:00  INFO 10956 --- [aura-manager] [raQueueExecutor] c.x.neodymium.aura.AuraQueueService      : [Aura Subprocess] Caused by: java.lang.ClassCastException: class java.util.ArrayList cannot be cast to class java.util.Map"
        );

        final String extractedError = AuraQueueService.extractSubprocessErrorMessage(logs);

        Assertions.assertNotNull(extractedError, "Extracted error message should not be null for playbook parse failure logs");
        Assertions.assertTrue(extractedError.contains("Failed to parse playbook: tests/stokke/stokkeOrderPayPalTest.yml"),
            "Error message should contain playbook parse exception details");
        Assertions.assertTrue(extractedError.contains("Caused by: java.lang.ClassCastException"),
            "Error message should contain root cause exception details");
    }

    @Test
    public void testExtractSubprocessErrorMessageIgnoresSlf4jWarnLogs()
    {
        final List<String> logs = List.of(
            "14:41:18.606 [main] WARN com.codeborne.selenide.impl.BiDiUti -- Failed to establish BiDi connection: org.openqa.selenium.bidi.BiDiException: Unable to create a BiDi connection",
            "14:42:39.000 [main] WARN com.codeborne.selenide.impl.BiDiUti -- Failed to establish BiDi connection: org.openqa.selenium.bidi.BiDiException: Unable to create a BiDi connection"
        );

        final String extractedError = AuraQueueService.extractSubprocessErrorMessage(logs);

        Assertions.assertNull(extractedError, "Extracted error message should be null for log streams containing only WARN entries");
    }

    @Test
    public void testExtractSubprocessErrorMessageFiltersMavenSurefireBoilerplateAndDeduplicates()
    {
        final List<String> logs = List.of(
            "Tests run: 1, Failures: 0, Errors: 1, Skipped: 0, Time elapsed: 5.790 s <<< FAILURE! -- in com.xceptance.neodymium.aura.sandbox.Aura_tests_posters_homepage_yaml_Test",
            "com.xceptance.neodymium.aura.sandbox.Aura_tests_posters_homepage_yaml_Test.executeYamlTest()[1] -- Time elapsed: 5.128 s <<< ERROR!",
            "java.lang.IllegalStateException: Failed to instantiate LLM provider class 'org.neodymium.ai.client.GeminiLlmProvider' for provider 'gemini' (role 'global'): Gemini API key is missing. Please configure neodymium.ai.gemini.apiKey or set GEMINI_API_KEY.",
            "Caused by: java.lang.IllegalArgumentException: Gemini API key is missing. Please configure neodymium.ai.gemini.apiKey or set GEMINI_API_KEY.",
            "[ERROR] Errors:",
            "[ERROR]   Aura_tests_posters_homepage_yaml_Test.executeYamlTest()[1] » IllegalState Failed to instantiate LLM provider class 'org.neodymium.ai.client.GeminiLlmProvider' for provider 'gemini' (role 'global'): Gemini API key is missing. Please configure neodymium.ai.gemini.apiKey or set GEMINI_API_KEY.",
            "[ERROR] Tests run: 1, Failures: 0, Errors: 1, Skipped: 0",
            "[ERROR] Failed to execute goal org.apache.maven.plugins:maven-surefire-plugin:3.5.2:test (default-test) on project archy_test:",
            "[ERROR] See /workspace/sample-project/target/surefire-reports for the individual test results.",
            "[ERROR] See dump files (if any exist) [date].dump, [date]-jvmRun].dump and [date].dumpstream. -> [Help 1]",
            "[ERROR] To see the full stack trace of the errors, re-run Maven with the -e switch.",
            "[ERROR] Re-run Maven using the -X switch to enable full debug logging.",
            "[ERROR] For more information about the errors and possible solutions, please read the following articles:",
            "[ERROR] [Help 1] http://cwiki.apache.org/confluence/display/MAVEN/MojoFailureException"
        );

        final String extracted = AuraQueueService.extractSubprocessErrorMessage(logs);

        Assertions.assertNotNull(extracted);
        Assertions.assertTrue(extracted.contains("Failed to instantiate LLM provider class 'org.neodymium.ai.client.GeminiLlmProvider'"));
        Assertions.assertTrue(extracted.contains("Caused by: java.lang.IllegalArgumentException: Gemini API key is missing."));
        Assertions.assertFalse(extracted.contains("Failed to execute goal"), "Should exclude Maven execution goal failure");
        Assertions.assertFalse(extracted.contains("surefire-reports"), "Should exclude surefire report directory advice");
        Assertions.assertFalse(extracted.contains("To see the full stack trace"), "Should exclude Maven debug CLI tips");
        Assertions.assertFalse(extracted.contains("http://cwiki.apache.org"), "Should exclude Apache wiki links");
        Assertions.assertFalse(extracted.contains("<<< FAILURE!"), "Should exclude surefire test lifecycle header");
        Assertions.assertFalse(extracted.contains("<<< ERROR!"), "Should exclude surefire test lifecycle header");
        Assertions.assertFalse(extracted.contains("Tests run: 1"), "Should exclude surefire summary counts");
        Assertions.assertFalse(extracted.contains("» IllegalState"), "Should omit redundant Surefire summary marker when full exception was already captured");
    }

    @Test
    public void testExtractSubprocessErrorMessagePreservesDirectSummaryWhenNoPriorExceptionLogged()
    {
        final List<String> logs = List.of(
            "[ERROR] Errors:",
            "[ERROR]   Aura_test.executeYamlTest()[1] » AssertionFailedError expected: <true> but was: <false>",
            "[ERROR] Tests run: 1, Failures: 1, Errors: 0, Skipped: 0"
        );

        final String extracted = AuraQueueService.extractSubprocessErrorMessage(logs);

        Assertions.assertNotNull(extracted);
        Assertions.assertTrue(extracted.contains("AssertionFailedError expected: <true> but was: <false>"));
        Assertions.assertFalse(extracted.contains("Tests run:"));
    }

    @Test
    public void testUpdateExecutionSnapshotsAndFallbacksDoesNotCreatePhantomSecondFileWhenFirstExecutionExists() throws Exception
    {
        final Path tempDir = Files.createTempDirectory("aura-queue-test-");
        try
        {
            final File runDir = tempDir.toFile();
            final String className = "Aura_tests_stokke_self_include_yaml_Test";
            final File testDir = new File(runDir, className);
            Assertions.assertTrue(testDir.mkdirs());

            final File exec1 = new File(testDir, "console-execution-1.json");
            final ObjectMapper mapper = new ObjectMapper();
            final ObjectNode node = mapper.createObjectNode();
            node.put("id", 1);
            node.put("name", "DEU");
            node.put("status", "running");
            mapper.writeValue(exec1, node);

            queueService.updateExecutionSnapshotsAndFallbacks(
                "run_123",
                className,
                List.of("DEU"),
                List.of("Default"),
                List.of(runDir),
                1,
                true,
                false,
                "Playbook execution failed"
            );

            final File exec2 = new File(testDir, "console-execution-2.json");
            Assertions.assertFalse(exec2.exists(), "Phantom console-execution-2.json should NOT be created when console-execution-1.json exists");

            Assertions.assertTrue(exec1.exists());
            final ObjectNode updatedNode = (ObjectNode) mapper.readTree(exec1);
            Assertions.assertEquals("failed", updatedNode.path("status").asText());
            Assertions.assertTrue(updatedNode.path("failureReason").asText().contains("Playbook execution failed"));
        }
        finally
        {
            AuraQueueService.deleteDirRecursively(tempDir.toFile());
        }
    }

    @Test
    public void testUpdateExecutionSnapshotsAndFallbacksPreservesPassedExecutionWithoutInjectingBatchFailure() throws Exception
    {
        final Path tempDir = Files.createTempDirectory("aura-queue-test-");
        try
        {
            final File runDir = tempDir.toFile();
            final String className = "Aura_tests_stokke_self_include_yaml_Test";
            final File testDir = new File(runDir, className);
            Assertions.assertTrue(testDir.mkdirs());

            final File exec1 = new File(testDir, "console-execution-1.json");
            final ObjectMapper mapper = new ObjectMapper();
            final ObjectNode node = mapper.createObjectNode();
            node.put("id", 1);
            node.put("name", "DEU");
            node.put("status", "passed");
            node.put("currentStepIndex", 3);
            final ObjectNode metrics = node.putObject("metrics");
            metrics.put("totalSteps", 3);
            node.putArray("steps").addObject().put("status", "passed");
            mapper.writeValue(exec1, node);

            queueService.updateExecutionSnapshotsAndFallbacks(
                "run_123",
                className,
                List.of("DEU"),
                List.of("Default"),
                List.of(runDir),
                1,
                true,
                false,
                "Error: Tests run: 2, Failures: 1 <<< FAILURE! Caused by: NoSuchElementException"
            );

            Assertions.assertTrue(exec1.exists());
            final ObjectNode updatedNode = (ObjectNode) mapper.readTree(exec1);
            Assertions.assertEquals("passed", updatedNode.path("status").asText());
            Assertions.assertFalse(updatedNode.hasNonNull("failureReason"), "Passed test must not be injected with batch failureReason");
            Assertions.assertFalse(updatedNode.hasNonNull("error"), "Passed test must not be injected with batch error");
        }
        finally
        {
            AuraQueueService.deleteDirRecursively(tempDir.toFile());
        }
    }

    @Test
    public void testUpdateExecutionSnapshotsAndFallbacksPreservesSkippedExecutionInFailedBatch() throws Exception
    {
        final Path tempDir = Files.createTempDirectory("aura-queue-test-");
        try
        {
            final File runDir = tempDir.toFile();
            final String className = "Aura_tests_stokke_self_include_yaml_Test";
            final File testDir = new File(runDir, className);
            Assertions.assertTrue(testDir.mkdirs());

            final File exec1 = new File(testDir, "console-execution-1.json");
            final ObjectMapper mapper = new ObjectMapper();
            final ObjectNode node = mapper.createObjectNode();
            node.put("id", 1);
            node.put("name", "DEU");
            node.put("status", "skipped");
            mapper.writeValue(exec1, node);

            queueService.updateExecutionSnapshotsAndFallbacks(
                "run_123",
                className,
                List.of("DEU"),
                List.of("Default"),
                List.of(runDir),
                1,
                true,
                false,
                "Error: Sibling test failure"
            );

            Assertions.assertTrue(exec1.exists());
            final ObjectNode updatedNode = (ObjectNode) mapper.readTree(exec1);
            Assertions.assertEquals("skipped", updatedNode.path("status").asText());
            Assertions.assertFalse(updatedNode.hasNonNull("failureReason"), "Skipped test must not be injected with batch failureReason");
            Assertions.assertFalse(updatedNode.hasNonNull("error"), "Skipped test must not be injected with batch error");
        }
        finally
        {
            AuraQueueService.deleteDirRecursively(tempDir.toFile());
        }
    }

    @Test
    public void testUpdateExecutionSnapshotsAndFallbacksPreservesZeroStepPassedExecutionInFailedBatch() throws Exception
    {
        final Path tempDir = Files.createTempDirectory("aura-queue-test-");
        try
        {
            final File runDir = tempDir.toFile();
            final String className = "Aura_tests_stokke_self_include_yaml_Test";
            final File testDir = new File(runDir, className);
            Assertions.assertTrue(testDir.mkdirs());

            final File exec1 = new File(testDir, "console-execution-1.json");
            final ObjectMapper mapper = new ObjectMapper();
            final ObjectNode node = mapper.createObjectNode();
            node.put("id", 1);
            node.put("name", "DEU");
            node.put("status", "passed");
            node.put("currentStepIndex", 0);
            final ObjectNode metrics = node.putObject("metrics");
            metrics.put("totalSteps", 0);
            node.putArray("steps");
            mapper.writeValue(exec1, node);

            queueService.updateExecutionSnapshotsAndFallbacks(
                "run_123",
                className,
                List.of("DEU"),
                List.of("Default"),
                List.of(runDir),
                1,
                true,
                false,
                "Error: Sibling test failure"
            );

            Assertions.assertTrue(exec1.exists());
            final ObjectNode updatedNode = (ObjectNode) mapper.readTree(exec1);
            Assertions.assertEquals("passed", updatedNode.path("status").asText(), "0-step passed test must not be turned into failed");
            Assertions.assertFalse(updatedNode.hasNonNull("failureReason"));
        }
        finally
        {
            AuraQueueService.deleteDirRecursively(tempDir.toFile());
        }
    }

    @Test
    public void testUpdateExecutionSnapshotsAndFallbacksEnrichesFailedExecutionWithNullFailureReason() throws Exception
    {
        final Path tempDir = Files.createTempDirectory("aura-queue-test-");
        try
        {
            final File runDir = tempDir.toFile();
            final String className = "Aura_tests_stokke_self_include_yaml_Test";
            final File testDir = new File(runDir, className);
            Assertions.assertTrue(testDir.mkdirs());

            final File exec1 = new File(testDir, "console-execution-1.json");
            final ObjectMapper mapper = new ObjectMapper();
            final ObjectNode node = mapper.createObjectNode();
            node.put("id", 1);
            node.put("name", "DEU");
            node.put("status", "failed");
            node.putNull("failureReason");
            mapper.writeValue(exec1, node);

            queueService.updateExecutionSnapshotsAndFallbacks(
                "run_123",
                className,
                List.of("DEU"),
                List.of("Default"),
                List.of(runDir),
                1,
                true,
                false,
                "Subprocess crashed during execution"
            );

            Assertions.assertTrue(exec1.exists());
            final ObjectNode updatedNode = (ObjectNode) mapper.readTree(exec1);
            Assertions.assertEquals("failed", updatedNode.path("status").asText());
            Assertions.assertTrue(updatedNode.path("failureReason").asText().contains("Subprocess crashed"));
            Assertions.assertTrue(updatedNode.path("error").asText().contains("Subprocess crashed"));
        }
        finally
        {
            AuraQueueService.deleteDirRecursively(tempDir.toFile());
        }
    }

    @Test
    public void testUpdateExecutionSnapshotsAndFallbacksCreatesFallbackWhenZeroExecutionsExist() throws Exception
    {
        final Path tempDir = Files.createTempDirectory("aura-queue-test-");
        try
        {
            final File runDir = tempDir.toFile();
            final String className = "Aura_tests_stokke_self_include_yaml_Test";
            final File testDir = new File(runDir, className);

            queueService.updateExecutionSnapshotsAndFallbacks(
                "run_123",
                className,
                List.of("DEU"),
                List.of("Default"),
                List.of(runDir),
                1,
                true,
                false,
                "Early JVM failure before test startup"
            );

            final File exec1 = new File(testDir, "console-execution-1.json");
            final File exec2 = new File(testDir, "console-execution-2.json");

            Assertions.assertTrue(exec1.exists(), "Fallback console-execution-1.json should be created when no executions exist");
            Assertions.assertFalse(exec2.exists(), "Phantom console-execution-2.json should NOT be created");

            final ObjectMapper mapper = new ObjectMapper();
            final ObjectNode createdNode = (ObjectNode) mapper.readTree(exec1);
            Assertions.assertEquals("failed", createdNode.path("status").asText());
            Assertions.assertTrue(createdNode.path("failureReason").asText().contains("Early JVM failure"));
        }
        finally
        {
            AuraQueueService.deleteDirRecursively(tempDir.toFile());
        }
    }

    @Test
    public final void testGetCurrentBatchNameDefaultAndSet()
    {
        Assertions.assertNotNull(queueService.getCurrentBatchName());
        Assertions.assertEquals("", queueService.getCurrentBatchName());
    }

    @Test
    public final void testUpdateExecutionSnapshotsFinalizesRunningExecutionsOnSuccess() throws Exception
    {
        final Path tempDir = Files.createTempDirectory("aura-queue-test-success-");
        try
        {
            final File runDir = tempDir.toFile();
            final String className = "Aura_tests_checkout_process_yaml_Test";
            final File testDir = new File(runDir, className);
            Assertions.assertTrue(testDir.mkdirs());

            final File exec1 = new File(testDir, "console-execution-1.json");
            final ObjectMapper mapper = new ObjectMapper();
            final ObjectNode node = mapper.createObjectNode();
            node.put("id", 1);
            node.put("name", "CheckoutDataset1");
            node.put("status", "running");
            mapper.writeValue(exec1, node);

            queueService.updateExecutionSnapshotsAndFallbacks(
                "run_success_123",
                className,
                List.of("CheckoutDataset1", "CheckoutDataset2"),
                List.of("Default"),
                List.of(runDir),
                0,
                false,
                false,
                null
            );

            Assertions.assertTrue(exec1.exists());
            final ObjectNode updatedNode1 = (ObjectNode) mapper.readTree(exec1);
            Assertions.assertEquals("passed", updatedNode1.path("status").asText(), "Running execution must be updated to passed on successful batch completion");

            final File exec2 = new File(testDir, "console-execution-2.json");
            Assertions.assertTrue(exec2.exists(), "Fallback execution snapshot must be created for dataset 2");
            final ObjectNode createdNode2 = (ObjectNode) mapper.readTree(exec2);
            Assertions.assertEquals("passed", createdNode2.path("status").asText(), "Dataset 2 snapshot must have passed status");
        }
        finally
        {
            AuraQueueService.deleteDirRecursively(tempDir.toFile());
        }
    }

    @Test
    public final void testUpdateExecutionSnapshotsDoesNotCreatePhantomFallbackWhenScopedExecutionExists() throws Exception
    {
        final Path tempDir = Files.createTempDirectory("aura-queue-scoped-exec-");
        try
        {
            final File runDir = tempDir.toFile();
            final String className = "Aura_tests_scoped_yaml_Test";
            final File testDir = new File(runDir, className);
            Assertions.assertTrue(testDir.mkdirs());

            final File scopedExec = new File(testDir, "console-execution-f1-p1001_aaaa-1-11111111.json");
            final ObjectMapper mapper = new ObjectMapper();
            final ObjectNode node = mapper.createObjectNode();
            node.put("id", "f1-p1001_aaaa-1-11111111");
            node.put("status", "running");
            node.put("runActive", true);
            mapper.writeValue(scopedExec, node);

            queueService.updateExecutionSnapshotsAndFallbacks(
                "run_scoped_123",
                className,
                List.of("ds1"),
                List.of("Default"),
                List.of(runDir),
                0,
                false,
                false,
                null
            );

            final ObjectNode updatedScoped = (ObjectNode) mapper.readTree(scopedExec);
            Assertions.assertEquals("passed", updatedScoped.path("status").asText());
            Assertions.assertFalse(updatedScoped.path("runActive").asBoolean(true));
            Assertions.assertFalse(
                new File(testDir, "console-execution-1.json").exists(),
                "Phantom console-execution-1.json must NOT be created when a scoped execution JSON already exists"
            );
        }
        finally
        {
            AuraQueueService.deleteDirRecursively(tempDir.toFile());
        }
    }

    @Test
    public void testIngestBatchExecutionFilesDeduplicatesAcrossMultipleStorageRoots() throws Exception
    {
        final java.nio.file.Path tempDir1 = Files.createTempDirectory("aura_queue_test_storage1_");
        final java.nio.file.Path tempDir2 = Files.createTempDirectory("aura_queue_test_storage2_");
        try
        {
            final String className = "Aura_tests_checkout_process_yaml_Test";
            final File testDir1 = new File(tempDir1.toFile(), className);
            final File testDir2 = new File(tempDir2.toFile(), className);
            Assertions.assertTrue(testDir1.mkdirs());
            Assertions.assertTrue(testDir2.mkdirs());

            final ObjectMapper mapper = new ObjectMapper();
            final ObjectNode node = mapper.createObjectNode();
            node.put("id", "dataset_1");
            node.put("status", "passed");

            // Write identical execution files in both storage directories
            final File exec1 = new File(testDir1, "console-execution-1.json");
            final File exec2 = new File(testDir2, "console-execution-1.json");
            mapper.writeValue(exec1, node);
            mapper.writeValue(exec2, node);

            final java.lang.reflect.Method ingestMethod = AuraQueueService.class.getDeclaredMethod(
                "ingestBatchExecutionFiles",
                com.xceptance.neodymium.aura.QueueRunProgressListener.class,
                String.class,
                String.class,
                List.class,
                boolean.class,
                AtomicInteger.class,
                AtomicInteger.class
            );
            ingestMethod.setAccessible(true);

            final AtomicInteger batchIngestedRuns = new AtomicInteger(0);
            final AtomicInteger batchReportedSurefireRuns = new AtomicInteger(0);
            final List<File> storageRoots = List.of(tempDir1.toFile(), tempDir2.toFile());

            final List<Map<String, Object>> completedPayloads = new ArrayList<>();
            final com.xceptance.neodymium.aura.QueueRunProgressListener listener = new com.xceptance.neodymium.aura.QueueRunProgressListener()
            {
                @Override
                public void onRunStarted(final String rId, final String bName, final String env)
                {
                }

                @Override
                public void onTestExecutionCompleted(final String rId, final Map<String, Object> executionData)
                {
                    completedPayloads.add(executionData);
                }

                @Override
                public void onRunFinished(final String rId)
                {
                }
            };

            ingestMethod.invoke(queueService, listener, "run_123", className, storageRoots, true, batchIngestedRuns, batchReportedSurefireRuns);

            Assertions.assertEquals(1, batchIngestedRuns.get(), "Batch ingested runs should be exactly 1 despite existing in 2 storage roots");
            Assertions.assertEquals(1, queueService.getGlobalTestsRun(), "Global tests run counter should be incremented exactly once");
            Assertions.assertEquals(1, queueService.getGlobalPassed(), "Global passed counter should be incremented exactly once");
            Assertions.assertEquals(1, completedPayloads.size(), "Listener should receive completed execution exactly once");
        }
        finally
        {
            AuraQueueService.deleteDirRecursively(tempDir1.toFile());
            AuraQueueService.deleteDirRecursively(tempDir2.toFile());
        }
    }

    @Test
    public void testStopProcessTerminatesFullSubprocessTreeAndDescendants() throws Exception
    {
        final boolean isWindows = System.getProperty("os.name").toLowerCase().contains("win");
        final ProcessBuilder pb = isWindows
            ? new ProcessBuilder("cmd.exe", "/c", "ping -n 60 127.0.0.1 >nul")
            : new ProcessBuilder("sh", "-c", "sleep 60 & sleep 60");

        final Process parent = pb.start();
        final List<ProcessHandle> capturedDescendants = new ArrayList<>();
        try
        {
            if (!isWindows)
            {
                final long deadline = System.currentTimeMillis() + 5000L;
                while (System.currentTimeMillis() < deadline)
                {
                    capturedDescendants.clear();
                    parent.toHandle().descendants().forEach(capturedDescendants::add);
                    if (!capturedDescendants.isEmpty())
                    {
                        break;
                    }
                    Thread.sleep(25L);
                }
                Assertions.assertFalse(capturedDescendants.isEmpty(), "Expected child descendant processes to spawn");
            }

            queueService.getActiveProcessReference().set(parent);
            queueService.stopProcess();

            Assertions.assertNull(queueService.getActiveProcess(), "activeProcess must be cleared after stopProcess");
            Assertions.assertFalse(parent.isAlive(), "Parent process must be terminated");
            for (final ProcessHandle descendant : capturedDescendants)
            {
                Assertions.assertFalse(descendant.isAlive(), "Descendant process " + descendant.pid() + " must be terminated");
            }
        }
        finally
        {
            for (final ProcessHandle descendant : capturedDescendants)
            {
                if (descendant.isAlive())
                {
                    descendant.destroyForcibly();
                }
            }
            if (parent.isAlive())
            {
                parent.destroyForcibly();
            }
        }
    }

    @Test
    public void testStopCurrentTestUpdatesRunningSnapshotInPlaceWithoutPhantomSecondFile(@TempDir final Path tempDir) throws Exception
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
        final String origManagerActive = System.getProperty("neodymium.managerActive");

        System.setProperty("allure.results.directory", allureDir.toString());
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", logsDir.toString());
        System.setProperty("neodymium.ai.report.disk.directory", reportsDir.toString());
        System.setProperty("neodymium.ai.storageRuns.directory", storageDir.toString());
        System.clearProperty("neodymium.managerActive");
        InteractiveConsoleEngine.resetExecutionIndexes();
        AiConfiguration.resetInstance();

        final String runId = "run_cancel_inplace_101";
        try
        {
            final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(runId);
            InteractiveConsoleEngine.markRunActive(runId, engine);
            interactiveService.setCurrentConsoleEngine(engine);

            final String runningState = "{"
                + "\"runId\":\"" + runId + "\","
                + "\"testClass\":\"Aura_tests_checkout_yaml_Test\","
                + "\"testFile\":\"tests/checkout.yaml\","
                + "\"datasetId\":\"ds_1\","
                + "\"browser\":\"Chrome_1500x1000\","
                + "\"testName\":\"tests/checkout.yaml · ds_1\","
                + "\"status\":\"running\""
                + "}";
            engine.pushState(runningState);

            final Path classDir = storageDir.resolve(runId).resolve("Aura_tests_checkout_yaml_Test");
            final List<Path> initialFiles = listExecutionJsonFiles(classDir);
            Assertions.assertEquals(1, initialFiles.size(), "Initial running snapshot must contain exactly 1 execution JSON file");
            final Path exec1 = initialFiles.getFirst();
            Assertions.assertTrue(new ObjectMapper().readTree(exec1.toFile()).path("runActive").asBoolean(false));

            queueService.stopCurrentTest();

            final List<Path> afterFiles = listExecutionJsonFiles(classDir);
            Assertions.assertEquals(1, afterFiles.size(), "stopCurrentTest must NOT create a phantom second execution JSON file");
            Assertions.assertEquals(
                exec1,
                afterFiles.getFirst(),
                "stopCurrentTest must update the existing scoped snapshot in place without creating a phantom second file"
            );
            final JsonNode updated = new ObjectMapper().readTree(exec1.toFile());
            Assertions.assertEquals("skipped", updated.path("status").asText(), "Existing snapshot must become skipped");
            Assertions.assertEquals("cancelled", updated.path("runnerStatus").asText(), "Existing snapshot runnerStatus must be cancelled");
            Assertions.assertFalse(updated.path("runActive").asBoolean(true), "Existing snapshot must have runActive=false");
        }
        finally
        {
            InteractiveConsoleEngine.markRunFinished(runId);
            InteractiveConsoleEngine.resetExecutionIndexes();
            restoreOrClearProperty("allure.results.directory", origAllure);
            restoreOrClearProperty("neodymium.ai.consoleExecutionLogs", origEnabled);
            restoreOrClearProperty("neodymium.ai.consoleExecutionLogs.directory", origLogsDir);
            restoreOrClearProperty("neodymium.ai.report.disk.directory", origReportsDir);
            restoreOrClearProperty("neodymium.ai.storageRuns.directory", origStorageDir);
            restoreOrClearProperty("neodymium.managerActive", origManagerActive);
            AiConfiguration.resetInstance();
        }
    }

    @Test
    public void testMarkRunningOrMissingExecutionsAsSkippedClearsRunActiveOnFinalAndNonFinalFiles(@TempDir final Path tempDir) throws Exception
    {
        final String runId = "run_skip_clear_active";
        final String className = "Aura_tests_sample_yaml_Test";
        final File runDir = tempDir.resolve(runId).toFile();
        final File classDir = new File(runDir, className);
        Assertions.assertTrue(classDir.mkdirs());

        final ObjectMapper mapper = new ObjectMapper();
        final ObjectNode passedExec = mapper.createObjectNode();
        passedExec.put("runId", runId);
        passedExec.put("status", "passed");
        passedExec.put("runActive", true);
        final File exec1 = new File(classDir, "console-execution-1.json");
        mapper.writeValue(exec1, passedExec);

        final ObjectNode runningExec = mapper.createObjectNode();
        runningExec.put("runId", runId);
        runningExec.put("status", "running");
        runningExec.put("runActive", true);
        final File exec2 = new File(classDir, "console-execution-2.json");
        mapper.writeValue(exec2, runningExec);

        final Method markMethod = AuraQueueService.class.getDeclaredMethod(
            "markRunningOrMissingExecutionsAsSkipped",
            List.class,
            String.class,
            String.class,
            String.class
        );
        markMethod.setAccessible(true);
        markMethod.invoke(queueService, List.of(runDir), runId, className, "Chrome_1500x1000");

        final JsonNode updated1 = mapper.readTree(exec1);
        Assertions.assertEquals("passed", updated1.path("status").asText(), "Final passed status must be preserved");
        Assertions.assertFalse(updated1.path("runActive").asBoolean(true), "runActive must be cleared to false on already-final snapshot");

        final JsonNode updated2 = mapper.readTree(exec2);
        Assertions.assertEquals("skipped", updated2.path("status").asText(), "Non-final running snapshot must become skipped");
        Assertions.assertEquals("cancelled", updated2.path("runnerStatus").asText());
        Assertions.assertFalse(updated2.path("runActive").asBoolean(true), "runActive must be false on cancelled snapshot");

        final File missingClassRunDir = tempDir.resolve("run_missing_fallback").toFile();
        final String missingClassName = "Aura_tests_missing_yaml_Test";
        markMethod.invoke(queueService, List.of(missingClassRunDir), "run_missing_fallback", missingClassName, "Chrome_1500x1000");
        final File fallbackExec1 = new File(new File(missingClassRunDir, missingClassName), "console-execution-1.json");
        Assertions.assertTrue(fallbackExec1.exists(), "Fallback console-execution-1.json must be created when missing");
        final JsonNode fallbackNode = mapper.readTree(fallbackExec1);
        Assertions.assertEquals("skipped", fallbackNode.path("status").asText());
        Assertions.assertFalse(fallbackNode.path("runActive").asBoolean(true), "Fallback cancelled snapshot must carry runActive=false");
    }

    @Test
    public void testExecuteQueueEarlyCancelSetsRunIdSynchronouslyAndInvokesOnRunCancelled() throws Exception
    {
        final String origTestProp = System.getProperty("neodymium.ai.test");
        final String origDelayProp = System.getProperty("neodymium.ai.test.simulation.delayMs");
        System.setProperty("neodymium.ai.test", "true");
        System.setProperty("neodymium.ai.test.simulation.delayMs", "0");
        try
        {
            final CountDownLatch startedLatch = new CountDownLatch(1);
            final CountDownLatch releaseLatch = new CountDownLatch(1);
            final CountDownLatch cancelledLatch = new CountDownLatch(1);
            final AtomicBoolean finishedCalled = new AtomicBoolean(false);
            final AtomicBoolean cancelledCalled = new AtomicBoolean(false);

            queueService.setQueueRunProgressListener(new QueueRunProgressListener()
            {
                @Override
                public void onRunStarted(final String rId, final String bName, final String env)
                {
                    startedLatch.countDown();
                    try
                    {
                        releaseLatch.await(3, TimeUnit.SECONDS);
                    }
                    catch (final InterruptedException e)
                    {
                        Thread.currentThread().interrupt();
                    }
                }

                @Override
                public void onTestExecutionCompleted(final String rId, final Map<String, Object> executionData)
                {
                }

                @Override
                public void onRunFinished(final String rId)
                {
                    finishedCalled.set(true);
                }

                @Override
                public void onRunCancelled(final String rId)
                {
                    cancelledCalled.set(true);
                    cancelledLatch.countDown();
                }
            });

            final RunRequest req = new RunRequest();
            req.targetRunId = "run_early_cancel_sync";
            final DatasetSelection sel = new DatasetSelection();
            sel.file = "tests/sample.yaml";
            sel.id = "1";
            req.datasets = List.of(sel);

            queueService.executeQueue(req, 8080);

            Assertions.assertEquals("run_early_cancel_sync", queueService.getCurrentRunId(),
                "currentRunId must be assigned synchronously before executeQueue returns");
            Assertions.assertTrue(startedLatch.await(3, TimeUnit.SECONDS), "onRunStarted should be reached");

            queueService.stopProcess();
            Assertions.assertTrue(queueService.isManuallyStopped(), "manuallyStopped must remain true");
            releaseLatch.countDown();

            Assertions.assertTrue(cancelledLatch.await(3, TimeUnit.SECONDS), "onRunCancelled must be invoked on manual stop");
            Assertions.assertTrue(cancelledCalled.get(), "onRunCancelled must be called");
            Assertions.assertFalse(finishedCalled.get(), "onRunFinished must NOT be called when cancelled");

            final long waitIdleDeadline = System.currentTimeMillis() + 3000L;
            while (queueService.isRunningQueue() && System.currentTimeMillis() < waitIdleDeadline)
            {
                Thread.sleep(20L);
            }
            Assertions.assertFalse(queueService.isRunningQueue());
            Assertions.assertEquals("run_early_cancel_sync", queueService.getLastStoppedRunId(),
                "lastStoppedRunId must retain cancelled runId after currentRunId clears");
            Assertions.assertTrue(queueService.isRunManuallyStopped("run_early_cancel_sync"));
            Assertions.assertFalse(queueService.isRunManuallyStopped("run_unrelated_cli"));
        }
        finally
        {
            restoreOrClearProperty("neodymium.ai.test", origTestProp);
            restoreOrClearProperty("neodymium.ai.test.simulation.delayMs", origDelayProp);
        }
    }

    @Test
    public void testShutdownIsNoOpWhenIdleAndTerminatesActiveProcessWhenRunning() throws Exception
    {
        Assertions.assertFalse(queueService.isRunningQueue());
        Assertions.assertNull(queueService.getActiveProcess());
        queueService.shutdown();
        Assertions.assertFalse(queueService.isManuallyStopped(), "shutdown() must be a safe no-op when queue is idle");

        final boolean isWindows = System.getProperty("os.name").toLowerCase().contains("win");
        final ProcessBuilder pb = isWindows
            ? new ProcessBuilder("cmd.exe", "/c", "ping -n 60 127.0.0.1 >nul")
            : new ProcessBuilder("sh", "-c", "sleep 60 & sleep 60");
        final Process activeProc = pb.start();
        try
        {
            queueService.getActiveProcessReference().set(activeProc);
            queueService.shutdown();

            Assertions.assertTrue(queueService.isManuallyStopped());
            Assertions.assertNull(queueService.getActiveProcess());
            Assertions.assertFalse(activeProc.isAlive(), "shutdown() must terminate active subprocess");
        }
        finally
        {
            if (activeProc.isAlive())
            {
                activeProc.destroyForcibly();
            }
        }
    }

    @Test
    public void testExecuteQueueSkipsAllNonExecutableFilesCleanlyWithoutStartingRun() throws Exception
    {
        final AuraFileService fileService = new AuraFileService();
        queueService.setFileService(fileService);
        final File resourcesDir = fileService.getResourcesDirectory();
        final String folder = "test_queue_skip_nonexec_" + UUID.randomUUID().toString().replace("-", "");
        final File tempDir = new File(resourcesDir, folder);
        Assertions.assertTrue(tempDir.mkdirs());
        try
        {
            final String dataFileRel = folder + "/data_only.yaml";
            Files.writeString(new File(tempDir, "data_only.yaml").toPath(),
                "data:\n  - testId: ds1\n    user: alice\n", StandardCharsets.UTF_8);

            final AtomicBoolean startedCalled = new AtomicBoolean(false);
            final AtomicBoolean finishedCalled = new AtomicBoolean(false);

            queueService.setQueueRunProgressListener(new QueueRunProgressListener()
            {
                @Override
                public void onRunStarted(final String rId, final String bName, final String env)
                {
                    startedCalled.set(true);
                }

                @Override
                public void onTestExecutionCompleted(final String rId, final Map<String, Object> executionData)
                {
                }

                @Override
                public void onRunFinished(final String rId)
                {
                    finishedCalled.set(true);
                }
            });

            final CountDownLatch completedLatch = new CountDownLatch(1);
            queueService.addRunCompletedListener(rId -> completedLatch.countDown());

            final RunRequest req = new RunRequest();
            final DatasetSelection ds = new DatasetSelection();
            ds.file = dataFileRel;
            ds.id = "ds1";
            req.datasets = List.of(ds);

            queueService.executeQueue(req, 8080);
            Assertions.assertTrue(completedLatch.await(10, TimeUnit.SECONDS), "Run completion listener should fire when skipping all non-executable files");

            Assertions.assertFalse(startedCalled.get(), "onRunStarted must not be invoked when no executable playbooks remain");
            Assertions.assertFalse(finishedCalled.get(), "onRunFinished must not be invoked when run was skipped");
            Assertions.assertEquals(0, queueService.getGlobalTestsRun());
            final String logsJoined = String.join("\n", queueService.getCurrentRunLogs());
            Assertions.assertTrue(logsJoined.contains("Skipping non-executable YAML file"), "Expected skip warning in run logs: " + logsJoined);
            Assertions.assertTrue(logsJoined.contains("No executable YAML playbooks to run"), "Expected summary skip log in run logs: " + logsJoined);
        }
        finally
        {
            AuraQueueService.deleteDirRecursively(tempDir);
            fileService.clearYamlFilesCache();
        }
    }

    @Test
    public void testExecuteQueueMixedFiltersDataOnlyAndExecutesValidPlaybook() throws Exception
    {
        final String prevTestProp = System.getProperty("neodymium.ai.test");
        System.setProperty("neodymium.ai.test", "true");
        final AuraFileService fileService = new AuraFileService();
        queueService.setFileService(fileService);
        final File resourcesDir = fileService.getResourcesDirectory();
        final String folder = "test_queue_mixed_" + UUID.randomUUID().toString().replace("-", "");
        final File tempDir = new File(resourcesDir, folder);
        Assertions.assertTrue(tempDir.mkdirs());
        try
        {
            final String dataFileRel = folder + "/data_only.yaml";
            final String execFileRel = folder + "/valid_playbook.yaml";
            Files.writeString(new File(tempDir, "data_only.yaml").toPath(),
                "data:\n  - testId: ds1\n    user: alice\n", StandardCharsets.UTF_8);
            Files.writeString(new File(tempDir, "valid_playbook.yaml").toPath(),
                "steps:\n  - Open https://example.com\n", StandardCharsets.UTF_8);

            final CountDownLatch completedLatch = new CountDownLatch(1);
            queueService.addRunCompletedListener(rId -> completedLatch.countDown());

            final RunRequest req = new RunRequest();
            final DatasetSelection badDs = new DatasetSelection();
            badDs.file = dataFileRel;
            badDs.id = "ds1";
            final DatasetSelection goodDs = new DatasetSelection();
            goodDs.file = execFileRel;
            goodDs.id = "1";
            req.datasets = List.of(badDs, goodDs);

            queueService.executeQueue(req, 8080);
            Assertions.assertTrue(completedLatch.await(10, TimeUnit.SECONDS), "Mixed queue execution should complete");

            Assertions.assertEquals(1, queueService.getGlobalTestsRun(), "Only the valid executable playbook should run");
            Assertions.assertEquals(1, queueService.getGlobalPassed());
            final String logsJoined = String.join("\n", queueService.getCurrentRunLogs());
            Assertions.assertTrue(logsJoined.contains("Skipping non-executable YAML file: " + dataFileRel),
                "Logs should report skipped non-executable file: " + logsJoined);
            Assertions.assertTrue(logsJoined.contains(execFileRel), "Logs should reflect execution of valid playbook: " + logsJoined);
        }
        finally
        {
            restoreOrClearProperty("neodymium.ai.test", prevTestProp);
            AuraQueueService.deleteDirRecursively(tempDir);
            fileService.clearYamlFilesCache();
        }
    }

    private static List<Path> listExecutionJsonFiles(final Path classDir) throws IOException
    {
        if (!Files.isDirectory(classDir))
        {
            return List.of();
        }
        try (final Stream<Path> files = Files.list(classDir))
        {
            return files
                .filter(p -> {
                    final String name = p.getFileName().toString();
                    return name.startsWith("console-execution-") && name.endsWith(".json");
                })
                .sorted()
                .toList();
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

