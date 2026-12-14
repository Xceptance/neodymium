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
package com.xceptance.neodymium.ai.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.StepStats;
import org.neodymium.ai.playbook.linter.LinterCategory;
import org.neodymium.ai.playbook.linter.LinterSeverity;
import org.neodymium.ai.playbook.linter.PlaybookLinterFinding;
import org.neodymium.ai.prompt.VerificationIssue;
import org.neodymium.ai.prompt.VerificationResult;
import org.neodymium.ai.report.TestExecutionReport;
import org.neodymium.ai.report.TestExecutionReport.CategoryTokenUsage;
import org.neodymium.ai.report.TestExecutionReport.ReportActionEntry;
import org.neodymium.ai.report.TestExecutionReport.ReportLlmCallEntry;
import org.neodymium.ai.report.TestExecutionReport.ReportMetrics;
import org.neodymium.ai.report.TestExecutionReport.ReportStepEntry;
import org.neodymium.util.Neodymium;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.xceptance.neodymium.ai.console.InteractiveConsoleEngine.ActionResult;

/**
 * Unit test suite validating {@link InteractiveConsoleEngine} console execution logging.
 *
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
public class InteractiveConsoleEngineTest
{
    private static final Pattern SCOPED_EXEC_JSON_PATTERN = Pattern.compile(
        "^console-execution-((?:f\\d+-)?p\\d+(?:_[0-9a-f]{4})?-\\d+-[0-9a-f]{8})\\.json$"
    );

    @TempDir
    public File tempResultsDir;

    private String originalResultsDir;
    private String originalConsoleLogsSetting;
    private String originalDiskReportDir;
    private String originalStorageRunsDir;
    private String originalConsoleLogsDir;

    @BeforeEach
    public void setUp()
    {
        originalResultsDir = System.getProperty("allure.results.directory");
        originalConsoleLogsSetting = System.getProperty("neodymium.ai.consoleExecutionLogs");
        originalDiskReportDir = System.getProperty("neodymium.ai.report.disk.directory");
        originalStorageRunsDir = System.getProperty("neodymium.ai.storageRuns.directory");
        originalConsoleLogsDir = System.getProperty("neodymium.ai.consoleExecutionLogs.directory");

        System.setProperty("allure.results.directory", tempResultsDir.getAbsolutePath());
        System.setProperty("neodymium.ai.report.disk.directory", new File(tempResultsDir, "ai-reports").getAbsolutePath());
        System.setProperty("neodymium.ai.storageRuns.directory", new File(tempResultsDir, "storage-runs").getAbsolutePath());
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", new File(tempResultsDir, "console-logs").getAbsolutePath());

        InteractiveConsoleEngine.resetExecutionIndexes();
        InteractiveConsoleEngine.resetRunFolder();
        AiConfiguration.resetInstance();
    }

    @AfterEach
    public void tearDown()
    {
        InteractiveConsoleEngine.resetExecutionIndexes();
        InteractiveConsoleEngine.resetRunFolder();
        if (originalResultsDir != null)
        {
            System.setProperty("allure.results.directory", originalResultsDir);
        }
        else
        {
            System.clearProperty("allure.results.directory");
        }

        if (originalConsoleLogsSetting != null)
        {
            System.setProperty("neodymium.ai.consoleExecutionLogs", originalConsoleLogsSetting);
        }
        else
        {
            System.clearProperty("neodymium.ai.consoleExecutionLogs");
        }

        if (originalDiskReportDir != null)
        {
            System.setProperty("neodymium.ai.report.disk.directory", originalDiskReportDir);
        }
        else
        {
            System.clearProperty("neodymium.ai.report.disk.directory");
        }

        if (originalStorageRunsDir != null)
        {
            System.setProperty("neodymium.ai.storageRuns.directory", originalStorageRunsDir);
        }
        else
        {
            System.clearProperty("neodymium.ai.storageRuns.directory");
        }

        if (originalConsoleLogsDir != null)
        {
            System.setProperty("neodymium.ai.consoleExecutionLogs.directory", originalConsoleLogsDir);
        }
        else
        {
            System.clearProperty("neodymium.ai.consoleExecutionLogs.directory");
        }

        System.clearProperty("neodymium.ai.consoleExecutionLogs.captureGlobalLog");
        InteractiveConsoleEngine.setProcessTagForTests(null);
        Neodymium.clearAttachments();
        AiConfiguration.resetInstance();
    }

    private static List<File> findExecutionJsonFiles(final File dir)
    {
        if (dir == null || !dir.isDirectory())
        {
            return List.of();
        }
        final File[] files = dir.listFiles((d, name) -> name.startsWith("console-execution-") && name.endsWith(".json"));
        if (files == null || files.length == 0)
        {
            return List.of();
        }
        return Arrays.stream(files)
            .sorted((a, b) -> a.getName().compareTo(b.getName()))
            .toList();
    }

    private static File findSingleExecutionJson(final File dir)
    {
        final List<File> files = findExecutionJsonFiles(dir);
        assertEquals(1, files.size(), "Expected exactly 1 execution JSON in " + dir + ", found " + files);
        return files.getFirst();
    }

    private static String extractExecutionToken(final File jsonFile)
    {
        final Matcher matcher = SCOPED_EXEC_JSON_PATTERN.matcher(jsonFile.getName());
        assertTrue(matcher.matches(), "Execution JSON filename must match scoped token format: " + jsonFile.getName());
        return matcher.group(1);
    }

    private static File findExecutionJsonContaining(final File dir, final String needle) throws IOException
    {
        for (final File file : findExecutionJsonFiles(dir))
        {
            if (Files.readString(file.toPath()).contains(needle))
            {
                return file;
            }
        }
        throw new AssertionError("No execution JSON in " + dir + " contained: " + needle);
    }

    @Test
    public void testPushStateWritesFileWhenConsoleExecutionLogsEnabled() throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        AiConfiguration.resetInstance();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-unit");
        final String jsonPayload = "{\"testName\":\"UnitTestCase1\",\"status\":\"passed\",\"steps\":[]}";

        engine.pushState(jsonPayload);

        final File expectedLogFile = findSingleExecutionJson(tempResultsDir);
        extractExecutionToken(expectedLogFile);

        final String content = Files.readString(expectedLogFile.toPath());
        assertTrue(content.contains("UnitTestCase1"), "Log content should contain test name");
        assertTrue(content.contains("\"status\":\"passed\""), "Log content should contain status");
    }

    @Test
    public void testPushStateDoesNotWriteFileWhenConsoleExecutionLogsDisabled()
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "false");
        AiConfiguration.resetInstance();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-unit");
        final String jsonPayload = "{\"testName\":\"DisabledTestCase\",\"status\":\"passed\"}";

        engine.pushState(jsonPayload);

        assertTrue(findExecutionJsonFiles(tempResultsDir).isEmpty(), "No execution JSON should be created when logging is disabled");
    }

    @Test
    public void testPushStateWritesFileToCustomConfiguredDirectory(@org.junit.jupiter.api.io.TempDir final java.nio.file.Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-custom");
        final String jsonPayload = "{\"testName\":\"CustomDirTestCase\",\"status\":\"passed\",\"steps\":[]}";

        engine.pushState(jsonPayload);

        final String runFolder = InteractiveConsoleEngine.getRunFolder();
        final File expectedLogFile = findSingleExecutionJson(new File(customDir.toFile(), runFolder + "/CustomDirTestCase"));
        assertTrue(expectedLogFile.exists(), "Execution JSON should be created in custom configured run_ directory");
    }

    @Test
    public void testPushStateExtractsExecutionKeyAndIncrementsIndexes() throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        AiConfiguration.resetInstance();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-unit");

        engine.pushState("{\"testName\":\"AlphaTest · ds1\",\"status\":\"passed\"}");
        engine.pushState("{\"testName\":\"AlphaTest · ds2\",\"status\":\"passed\"}");

        assertEquals(2, findExecutionJsonFiles(tempResultsDir).size(), "Both ds1 and ds2 execution JSONs must exist");
        final File log1 = findExecutionJsonContaining(tempResultsDir, "ds1");
        final File log2 = findExecutionJsonContaining(tempResultsDir, "ds2");
        assertTrue(extractExecutionToken(log1).contains("-1-"), "ds1 should get execution index 1");
        assertTrue(extractExecutionToken(log2).contains("-2-"), "ds2 should get execution index 2");

        final String content1 = Files.readString(log1.toPath());
        final String content2 = Files.readString(log2.toPath());

        assertTrue(content1.contains("ds1"), "log1 should contain ds1");
        assertTrue(content2.contains("ds2"), "log2 should contain ds2");
    }

    @Test
    public void testPushStateAcrossMultipleEngineInstances() throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        AiConfiguration.resetInstance();

        final InteractiveConsoleEngine engineDataset1 = new InteractiveConsoleEngine("run-ds1");
        engineDataset1.pushState("{\"testName\":\"WikipediaSearchTest · dataset_1\",\"status\":\"passed\"}");

        final InteractiveConsoleEngine engineDataset2 = new InteractiveConsoleEngine("run-ds2");
        engineDataset2.pushState("{\"testName\":\"WikipediaSearchTest · dataset_2\",\"status\":\"failed\"}");

        assertEquals(2, findExecutionJsonFiles(tempResultsDir).size(), "Both dataset execution JSONs must exist");
        final File log1 = findExecutionJsonContaining(tempResultsDir, "dataset_1");
        final File log2 = findExecutionJsonContaining(tempResultsDir, "dataset_2");

        final String content1 = Files.readString(log1.toPath());
        final String content2 = Files.readString(log2.toPath());

        assertTrue(content1.contains("dataset_1"), "log1 should contain dataset_1");
        assertTrue(content1.contains("\"status\":\"passed\""), "log1 status should be passed");

        assertTrue(content2.contains("dataset_2"), "log2 should contain dataset_2");
        assertTrue(content2.contains("\"status\":\"failed\""), "log2 status should be failed");
    }

    @Test
    public void testBuildStateJsonSerializesFailureReason()
    {
        final org.neodymium.ai.pipeline.ExecutionContext context = new org.neodymium.ai.pipeline.ExecutionContext(null);

        final org.neodymium.ai.model.PlaybookStep step1 = new org.neodymium.ai.model.PlaybookStep();
        step1.setInstruction("Step 1");
        step1.setStatus(org.neodymium.ai.model.PlaybookStepStatus.SUCCESS);

        final org.neodymium.ai.model.PlaybookStep step2 = new org.neodymium.ai.model.PlaybookStep();
        step2.setInstruction("Step 2");
        step2.setStatus(org.neodymium.ai.model.PlaybookStepStatus.FAILED);
        step2.setFailureReason("Element not found exception: #missingElement");

        final java.util.List<org.neodymium.ai.model.PlaybookStep> flatSteps = java.util.List.of(step1, step2);
        context.getTransientData().put("playbook.flatSteps", flatSteps);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "test-run-err", 1, "failed");

        assertTrue(stateJson.contains("\"error\":\"Element not found exception: #missingElement\""), "Top-level state JSON should contain error message");
        assertTrue(stateJson.contains("\"failureReason\":\"Element not found exception: #missingElement\""), "State JSON step/top-level should contain failureReason");
        assertTrue(stateJson.contains("\"errorMessage\":\"Element not found exception: #missingElement\""), "State JSON step/top-level should contain errorMessage");
    }

    @Test
    public void testBuildStateJsonIncludesTestClassMethodAndTitleMetadata()
    {
        final ExecutionContext context = new ExecutionContext(null);
        context.getTransientData().put("testClass", "com.xceptance.test.OrderTest");
        context.getTransientData().put("testMethod", "testPlaceOrder");
        context.getTransientData().put("datasetLabel", "DataSet_DE");

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "test-run-metadata", 0, "running");

        assertTrue(stateJson.contains("\"testClass\":\"com.xceptance.test.OrderTest\""), "State JSON must contain testClass property");
        assertTrue(stateJson.contains("\"testMethod\":\"testPlaceOrder\""), "State JSON must contain testMethod property");
        assertTrue(stateJson.contains("\"title\":\"DataSet_DE\""), "State JSON must contain title property");
        assertTrue(stateJson.contains("\"testFile\":\"com.xceptance.test.OrderTest#testPlaceOrder\""), "State JSON must contain testFile property");
    }

    @Test
    public void testBuildStateJsonSerializesFailureReasonWhenPaused()
    {
        final org.neodymium.ai.pipeline.ExecutionContext context = new org.neodymium.ai.pipeline.ExecutionContext(null);

        final org.neodymium.ai.model.PlaybookStep step1 = new org.neodymium.ai.model.PlaybookStep();
        step1.setInstruction("Step 1");
        step1.setStatus(org.neodymium.ai.model.PlaybookStepStatus.SUCCESS);

        final org.neodymium.ai.model.PlaybookStep step2 = new org.neodymium.ai.model.PlaybookStep();
        step2.setInstruction("Step 2");
        step2.setStatus(org.neodymium.ai.model.PlaybookStepStatus.FAILED);
        step2.setFailureReason("AssertionError: heading does not match");

        final java.util.List<org.neodymium.ai.model.PlaybookStep> flatSteps = java.util.List.of(step1, step2);
        context.getTransientData().put("playbook.flatSteps", flatSteps);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "test-run-paused", 1, "paused");

        assertTrue(stateJson.contains("\"error\":\"AssertionError: heading does not match\""), "Top-level state JSON when paused should contain error message");
        assertTrue(stateJson.contains("\"failureReason\":\"AssertionError: heading does not match\""), "State JSON step/top-level when paused should contain failureReason");
        assertTrue(stateJson.contains("\"errorMessage\":\"AssertionError: heading does not match\""), "State JSON step/top-level when paused should contain errorMessage");
    }

    @Test
    public void testBuildStateJsonFallsBackToTransientFailureMessageWhenStepFailureReasonNull()
    {
        final org.neodymium.ai.pipeline.ExecutionContext context = new org.neodymium.ai.pipeline.ExecutionContext(null);
        context.getTransientData().put("KEY_LAST_STEP_FAILURE", "Timeout waiting for condition: element visible");

        final org.neodymium.ai.model.PlaybookStep step1 = new org.neodymium.ai.model.PlaybookStep();
        step1.setInstruction("Step 1");
        step1.setStatus(org.neodymium.ai.model.PlaybookStepStatus.FAILED);
        // Step failure reason intentionally left null
        step1.setFailureReason(null);

        final java.util.List<org.neodymium.ai.model.PlaybookStep> flatSteps = java.util.List.of(step1);
        context.getTransientData().put("playbook.flatSteps", flatSteps);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "test-run-fallback", 0, "paused");

        assertTrue(stateJson.contains("\"error\":\"Timeout waiting for condition: element visible\""), "State JSON should fall back to KEY_LAST_STEP_FAILURE");
        assertTrue(stateJson.contains("\"failureReason\":\"Timeout waiting for condition: element visible\""), "State JSON step should fall back to KEY_LAST_STEP_FAILURE");
        assertTrue(stateJson.contains("\"errorMessage\":\"Timeout waiting for condition: element visible\""), "State JSON step should contain errorMessage from fallback");
    }

    @Test
    public void testBuildStateJsonSerializesSubStepFailureMessage()
    {
        final org.neodymium.ai.pipeline.ExecutionContext context = new org.neodymium.ai.pipeline.ExecutionContext(null);

        final org.neodymium.ai.model.PlaybookStep parentStep = new org.neodymium.ai.model.PlaybookStep();
        parentStep.setInstruction("Parent Include Step");
        parentStep.setStatus(org.neodymium.ai.model.PlaybookStepStatus.FAILED);
        parentStep.setFailureReason("Sub-step failed: invalid credentials");

        final org.neodymium.ai.model.PlaybookStep subStep = new org.neodymium.ai.model.PlaybookStep();
        subStep.setInstruction("Click submit button");
        subStep.setStatus(org.neodymium.ai.model.PlaybookStepStatus.FAILED);
        subStep.setFailureReason("Sub-step failed: invalid credentials");
        subStep.setParent(parentStep);
        parentStep.setSubSteps(java.util.List.of(subStep));

        final java.util.List<org.neodymium.ai.model.PlaybookStep> flatSteps = java.util.List.of(parentStep);
        context.getTransientData().put("playbook.flatSteps", flatSteps);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "test-run-substep", 0, "paused");

        assertTrue(stateJson.contains("\"failureReason\":\"Sub-step failed: invalid credentials\""), "State JSON should contain sub-step failureReason");
        assertTrue(stateJson.contains("\"errorMessage\":\"Sub-step failed: invalid credentials\""), "State JSON sub-step should contain errorMessage");
    }

    @Test
    public void testBuildStateJsonSerializesBrowser()
    {
        final org.neodymium.ai.pipeline.ExecutionContext context = new org.neodymium.ai.pipeline.ExecutionContext(null);
        context.getTransientData().put("browser", "Chrome_1024x768");

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "test-run-browser", 0, "running");

        assertTrue(stateJson.contains("\"browser\":\"Chrome_1024x768\""), "Top-level state JSON should contain browser property");
    }

    @Test
    public void testBuildStateJsonSerializesExecutionModeAndStepOrigin()
    {
        final org.neodymium.ai.pipeline.ExecutionContext context = new org.neodymium.ai.pipeline.ExecutionContext(null);
        context.getTransientData().put(org.neodymium.ai.pipeline.ExecutionContext.KEY_EXECUTION_MODE, org.neodymium.ai.config.ExecutionMode.REPLAY_WITH_HEALING);

        final org.neodymium.ai.model.PlaybookStep step1 = new org.neodymium.ai.model.PlaybookStep();
        step1.setInstruction("Replayed step");
        step1.setSourceFile("playbook.json");
        step1.setStatus(org.neodymium.ai.model.PlaybookStepStatus.SUCCESS);

        final org.neodymium.ai.model.PlaybookStep step2 = new org.neodymium.ai.model.PlaybookStep();
        step2.setInstruction("Healed step");
        step2.setSourceFile("playbook.json");
        step2.setStatus(org.neodymium.ai.model.PlaybookStepStatus.HEALED);

        context.getTransientData().put("playbook.flatSteps", java.util.List.of(step1, step2));

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "test-run-origin", 0, "running");

        assertTrue(stateJson.contains("\"executionMode\":\"REPLAY_WITH_HEALING\""), "Top-level state JSON should contain executionMode");
        assertTrue(stateJson.contains("\"origin\":\"PLAYBOOK\""), "Replayed step origin should be PLAYBOOK");
        assertTrue(stateJson.contains("\"origin\":\"HEALED\""), "Healed step origin should be HEALED");
    }

    @Test
    public void testBuildStateJsonSerializesStartTimesAndStepDuration()
    {
        final org.neodymium.ai.pipeline.ExecutionContext context = new org.neodymium.ai.pipeline.ExecutionContext(null);

        final org.neodymium.ai.model.PlaybookStep step = new org.neodymium.ai.model.PlaybookStep();
        step.setInstruction("Timed step");
        step.setStartTimeMs(1787140134811L);
        step.setDurationMs(1250L);
        step.setStatus(org.neodymium.ai.model.PlaybookStepStatus.SUCCESS);

        context.getTransientData().put("playbook.flatSteps", java.util.List.of(step));

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "test-run-timestamps", 0, "running");

        assertTrue(stateJson.contains("\"startTime\":"), "Top-level state JSON should contain startTime");
        assertTrue(stateJson.contains("\"startTimestamp\":"), "Step JSON should contain startTimestamp");
        assertTrue(stateJson.contains("\"duration\":1250"), "Step JSON should contain duration");
    }

    @Test
    public void testBuildStateJsonSerializesSsimFields()
    {
        final org.neodymium.ai.model.SessionData sessionData = new org.neodymium.ai.model.SessionData();
        final org.neodymium.ai.pipeline.ExecutionContext context = new org.neodymium.ai.pipeline.ExecutionContext(sessionData);
        ExecutionContext.setActiveContext(context);

        try
        {
            final org.neodymium.ai.model.PlaybookStep step = new org.neodymium.ai.model.PlaybookStep();
            step.setInstruction("Verify neodymium metal picture is displayed");
            step.setStatus(org.neodymium.ai.model.PlaybookStepStatus.FAILED);
            step.setSsimScore(0.4708);
            step.setSsimMinScore(0.99);
            step.setBaselineMatrixPng("data:image/png;base64,recordedBaselineData");
            step.setReplayMatrixPng("data:image/png;base64,replayCurrentData");
            step.setScreenshotHashDim(128);

            context.getTransientData().put("playbook.flatSteps", java.util.List.of(step));

            final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "test-run-ssim", 0, "failed");

            assertTrue(stateJson.contains("\"ssimScore\":0.4708"), "State JSON should contain ssimScore from PlaybookStep");
            assertTrue(stateJson.contains("\"ssimMinScore\":0.99"), "State JSON should contain ssimMinScore from PlaybookStep");
            assertTrue(stateJson.contains("recordedBaselineData"), "State JSON should contain baselineMatrixPng from PlaybookStep");
            assertTrue(stateJson.contains("replayCurrentData"), "State JSON should contain replayMatrixPng from PlaybookStep");
            assertTrue(stateJson.contains("\"screenshotHashDim\":128"), "State JSON should contain screenshotHashDim from PlaybookStep");
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testBuildStateJsonSerializesVariationTags()
    {
        final ExecutionContext context = new ExecutionContext(null);
        final Map<String, List<String>> tags = new LinkedHashMap<>();
        tags.put("tag3", List.of("value"));
        tags.put("tag4", List.of("value2", "value3"));
        context.getTransientData().put("variationTags", tags);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "test-run-tags", 0, "running");

        assertTrue(stateJson.contains("\"tags\":{"), "Top-level state JSON should contain tags object");
        assertTrue(stateJson.contains("\"tag3\":[\"value\"]"), "Tags should contain tag3");
        assertTrue(stateJson.contains("\"tag4\":[\"value2\",\"value3\"]"), "Tags should contain tag4 array");
    }

    @Test
    public void testBuildStateJsonSerializesLinterCategories()
    {
        final ExecutionContext context = new ExecutionContext(null);
        final TestExecutionReport report = new TestExecutionReport();
        final ReportMetrics metrics = report.getMetrics();
        metrics.setLinter(new CategoryTokenUsage(1, 100, 50, 0, 0.001));
        metrics.setPostFlightLinter(new CategoryTokenUsage(2, 200, 80, 0, 0.002));
        context.getTransientData().put("testExecutionReport", report);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "test-run-linter-cats", 0, "running");

        assertTrue(stateJson.contains("\"linter\":{"), "State JSON should contain linter category");
        assertTrue(stateJson.contains("\"postFlightLinter\":{"), "State JSON should contain postFlightLinter category");
    }

    @Test
    public void testPushStatePerformsPerClassExecutionIndexing(@TempDir final Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-per-class");
        
        // Push state for Class A
        engine.pushState("{\"testName\":\"AlphaTestClass · ds1\",\"testFile\":\"com.xceptance.AlphaTestClass#execute\",\"status\":\"passed\",\"steps\":[]}");
        // Push state for Class B
        engine.pushState("{\"testName\":\"BetaTestClass · ds1\",\"testFile\":\"com.xceptance.BetaTestClass#execute\",\"status\":\"passed\",\"steps\":[]}");

        final String runFolder = InteractiveConsoleEngine.getRunFolder();
        final File alphaLog = findSingleExecutionJson(new File(customDir.toFile(), runFolder + "/AlphaTestClass"));
        final File betaLog = findSingleExecutionJson(new File(customDir.toFile(), runFolder + "/BetaTestClass"));

        assertTrue(extractExecutionToken(alphaLog).contains("-1-"), "AlphaTestClass should start execution indexing at 1");
        assertTrue(extractExecutionToken(betaLog).contains("-1-"), "BetaTestClass should independently start execution indexing at 1");
    }

    @Test
    public void testAttachVideoToLatestExecutionLog(@TempDir final Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-attach-video");

        engine.pushState("{\"testName\":\"VideoTestClass · ds1\",\"testFile\":\"com.xceptance.VideoTestClass#execute\",\"status\":\"passed\",\"steps\":[]}");

        final File dummyVideo = new File(tempResultsDir, "recording-dummy.mp4");
        Files.writeString(dummyVideo.toPath(), "dummy-mp4-data");

        InteractiveConsoleEngine.attachVideoToLatestExecutionLog(dummyVideo, "VideoTestClass");

        final String runFolder = InteractiveConsoleEngine.getRunFolder();
        final File testDir = new File(customDir.toFile(), runFolder + "/VideoTestClass");
        final File updatedJson = findSingleExecutionJson(testDir);
        final String token = extractExecutionToken(updatedJson);
        final String expectedVideoName = "video-" + token + ".mp4";
        final File targetVideo = new File(testDir, expectedVideoName);

        assertTrue(targetVideo.exists(), "Video file should be copied to run storage folder as " + expectedVideoName);
        final String jsonContent = Files.readString(updatedJson.toPath());
        assertTrue(jsonContent.contains("\"videoUrl\":\"" + expectedVideoName + "\""), "JSON should contain videoUrl attribute");
    }

    @Test
    public void testAttachVideoToCustomNamedExecutionLog(@TempDir final Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final String runFolder = InteractiveConsoleEngine.getRunFolder();
        final File targetTestDir = new File(customDir.toFile(), runFolder + "/Aura_my_test_yaml_Test");
        targetTestDir.mkdirs();

        final File customJson = new File(targetTestDir, "Aura_my_test_yaml_Test#executeYamlTest#en#Chrome_1920x1080.json");
        Files.writeString(customJson.toPath(), "{\"testName\":\"Aura_my_test_yaml_Test :: executeYamlTest\",\"status\":\"failed\"}");

        final File dummyVideo = new File(tempResultsDir, "custom-recording-dummy.mp4");
        Files.writeString(dummyVideo.toPath(), "custom-mp4-data");

        InteractiveConsoleEngine.attachVideoToLatestExecutionLog(dummyVideo, "Aura_my_test_yaml_Test :: executeYamlTest");

        final File targetVideo = new File(targetTestDir, "video-1.mp4");
        assertTrue(targetVideo.exists(), "Video file should be copied to run storage folder as video-1.mp4");
        assertTrue(customJson.exists(), "Custom execution log JSON should exist");

        final String updatedJsonContent = Files.readString(customJson.toPath());
        assertTrue(updatedJsonContent.contains("\"videoUrl\":\"video-1.mp4\""), "Custom execution JSON should contain videoUrl attribute");
        assertTrue(updatedJsonContent.contains("\"videoPath\":\"video-1.mp4\""), "Custom execution JSON should contain videoPath attribute");
    }

    /**
     * Regression safety net for DEF-20261118-1335: Verifies that attachVideoToLatestExecutionLog resolves
     * the highest execution index even when directory listings return files out of order, ensuring that
     * subsequent test videos (e.g. video-3.mp4) do not overwrite previous videos (e.g. video-2.mp4).
     */
    @Test
    public void testAttachVideoToLatestExecutionLogWithUnorderedJsonFiles(@TempDir final Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final String runFolder = InteractiveConsoleEngine.getRunFolder();
        final File targetTestDir = new File(customDir.toFile(), runFolder + "/MultiDatasetTest");
        targetTestDir.mkdirs();

        // Create executions 1, 2, 3
        Files.writeString(new File(targetTestDir, "console-execution-1.json").toPath(), "{\"testName\":\"ds1\"}");
        Files.writeString(new File(targetTestDir, "console-execution-2.json").toPath(), "{\"testName\":\"ds2\"}");
        Files.writeString(new File(targetTestDir, "console-execution-3.json").toPath(), "{\"testName\":\"ds3\"}");

        final File dummyVideo3 = new File(tempResultsDir, "recording-dummy-3.mp4");
        Files.writeString(dummyVideo3.toPath(), "dummy-mp4-data-3");

        InteractiveConsoleEngine.attachVideoToLatestExecutionLog(dummyVideo3, "MultiDatasetTest");

        final File targetVideo = new File(targetTestDir, "video-3.mp4");
        assertTrue(targetVideo.exists(), "Video file should be copied as video-3.mp4 matching the highest execution index");
        assertEquals("dummy-mp4-data-3", Files.readString(targetVideo.toPath()));
    }

    @Test
    public void testAttachVideoToMultipleExecutionsMaintainsDistinctIndices(@TempDir final Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-multi-video");

        // First test execution
        engine.pushState("{\"testName\":\"MultiTestClass · ds1\",\"testFile\":\"com.xceptance.MultiTestClass#execute\",\"datasetId\":\"ds1\",\"status\":\"passed\",\"steps\":[],\"attachments\":[]}");

        final File dummyVideo1 = new File(tempResultsDir, "recording-dummy-1.mp4");
        Files.writeString(dummyVideo1.toPath(), "dummy-mp4-data-1");

        InteractiveConsoleEngine.attachVideoToLatestExecutionLog(dummyVideo1, "MultiTestClass");

        final String runFolder = InteractiveConsoleEngine.getRunFolder();
        final File testDir = new File(customDir.toFile(), runFolder + "/MultiTestClass");
        final File json1 = findSingleExecutionJson(testDir);
        final String token1 = extractExecutionToken(json1);
        final String video1Name = "video-" + token1 + ".mp4";
        final File video1 = new File(testDir, video1Name);

        assertTrue(video1.exists(), video1Name + " should exist for dataset 1");
        assertEquals("dummy-mp4-data-1", Files.readString(video1.toPath()), "video1 content should match dataset 1");
        assertTrue(Files.readString(json1.toPath()).contains("\"videoUrl\":\"" + video1Name + "\""), "json1 should link " + video1Name);

        // Second test execution
        engine.pushState("{\"testName\":\"MultiTestClass · ds2\",\"testFile\":\"com.xceptance.MultiTestClass#execute\",\"datasetId\":\"ds2\",\"status\":\"passed\",\"steps\":[],\"attachments\":[]}");

        final File dummyVideo2 = new File(tempResultsDir, "recording-dummy-2.mp4");
        Files.writeString(dummyVideo2.toPath(), "dummy-mp4-data-2");

        InteractiveConsoleEngine.attachVideoToLatestExecutionLog(dummyVideo2, "MultiTestClass");

        assertEquals(2, findExecutionJsonFiles(testDir).size(), "Both dataset execution JSONs must exist");
        final File json2 = findExecutionJsonContaining(testDir, "ds2");
        final String token2 = extractExecutionToken(json2);
        final String video2Name = "video-" + token2 + ".mp4";
        final File video2 = new File(testDir, video2Name);

        assertTrue(video2.exists(), video2Name + " should exist for dataset 2");
        assertEquals("dummy-mp4-data-2", Files.readString(video2.toPath()), "video2 content should match dataset 2");
        assertTrue(Files.readString(json2.toPath()).contains("\"videoUrl\":\"" + video2Name + "\""), "json2 should link " + video2Name);

        // Verify dataset 1 was not overwritten
        assertTrue(video1.exists(), video1Name + " should still exist");
        assertEquals("dummy-mp4-data-1", Files.readString(video1.toPath()), "video1 should not be overwritten by dataset 2");
        assertTrue(Files.readString(json1.toPath()).contains("\"videoUrl\":\"" + video1Name + "\""), "json1 should still link " + video1Name);
    }

    @Test
    public void testPlaybookYamlWrittenToExecutionDirectory(@TempDir final Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-playbook-yaml");
        final String yamlContent = "steps:\n  - action: open('/shop')\n  - action: click('#cart')";
        final String stateJson = "{\"testName\":\"PlaybookTestClass · ds1\",\"testFile\":\"com.xceptance.PlaybookTestClass#execute\",\"status\":\"passed\",\"playbookContent\":\"steps:\\n  - action: open('/shop')\\n  - action: click('#cart')\",\"steps\":[]}";

        engine.pushState(stateJson);

        final String runFolder = InteractiveConsoleEngine.getRunFolder();
        final File testClassFolder = new File(customDir.toFile(), runFolder + "/PlaybookTestClass");
        final File execJson = findSingleExecutionJson(testClassFolder);
        final String token = extractExecutionToken(execJson);
        final File playbookYaml = new File(testClassFolder, "playbook.yaml");
        final File playbookIndexedYaml = new File(testClassFolder, "playbook-" + token + ".yaml");

        assertTrue(playbookYaml.exists(), "playbook.yaml should exist in structured run directory");
        assertTrue(playbookIndexedYaml.exists(), "playbook-" + token + ".yaml should exist in structured run directory");
        assertEquals(yamlContent, Files.readString(playbookYaml.toPath()));
        assertEquals(yamlContent, Files.readString(playbookIndexedYaml.toPath()));
    }

    @Test
    public void testDualWriteToAuraStorageRunsDirectoryAndCustomAttachments(@TempDir final Path customDir, @TempDir final Path auraStorageDir) throws Exception
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        System.setProperty("neodymium.ai.storageRuns.directory", auraStorageDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final File sampleAttachmentFile = new File(tempResultsDir, "sample-payload.csv");
        Files.writeString(sampleAttachmentFile.toPath(), "colA,colB\nval1,val2");

        Neodymium.addAttachment("sample-payload.csv", sampleAttachmentFile, false);
        Neodymium.addAttachment("response.json", "{\"status\":\"success\"}", "application/json", false);

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-dual-write");
        engine.setExecutionLogContent("Test execution timeline:\n[Step 01] Navigate -> SUCCESS");

        final String stateJson = "{\"testName\":\"DualWriteTestClass · ds1\",\"testFile\":\"com.xceptance.DualWriteTestClass#execute\",\"status\":\"passed\",\"steps\":[]}";
        engine.pushState(stateJson);

        final String runFolder = InteractiveConsoleEngine.getRunFolder();
        final File localClassDir = new File(customDir.toFile(), runFolder + "/DualWriteTestClass");
        final File auraClassDir = new File(auraStorageDir.toFile(), runFolder + "/DualWriteTestClass");

        assertTrue(localClassDir.exists(), "Local test class directory must exist");
        assertTrue(auraClassDir.exists(), "Aura storage test class directory must exist due to dual-write");

        // Verify execution.log in both locations
        final File localExecutionLog = new File(localClassDir, "execution.log");
        final File auraExecutionLog = new File(auraClassDir, "execution.log");
        assertTrue(localExecutionLog.exists(), "Local execution.log must exist");
        assertTrue(auraExecutionLog.exists(), "Aura execution.log must exist");
        assertEquals("Test execution timeline:\n[Step 01] Navigate -> SUCCESS", Files.readString(auraExecutionLog.toPath()));

        // Verify custom attachments copied to both locations
        final File auraCsv = new File(auraClassDir, "sample-payload.csv");
        final File auraJson = new File(auraClassDir, "response.json");
        assertTrue(auraCsv.exists(), "sample-payload.csv must exist in auraStorageDir");
        assertTrue(auraJson.exists(), "response.json must exist in auraStorageDir");
        assertEquals("colA,colB\nval1,val2", Files.readString(auraCsv.toPath()));
        assertEquals("{\"status\":\"success\"}", Files.readString(auraJson.toPath()));

        // Verify scoped console execution JSON has attachments registered
        final File auraExecutionJson = findSingleExecutionJson(auraClassDir);
        assertTrue(auraExecutionJson.exists(), "Aura execution JSON must exist");
        final JsonNode root = new ObjectMapper().readTree(auraExecutionJson);
        assertTrue(root.has("attachments"), "State JSON must contain attachments array");
        final JsonNode attachmentsNode = root.get("attachments");
        assertTrue(attachmentsNode.isArray(), "attachments should be an array");

        boolean hasLogAttachment = false;
        boolean hasCsvAttachment = false;
        boolean hasJsonAttachment = false;
        for (final JsonNode att : attachmentsNode)
        {
            final String name = att.path("name").asText();
            if ("execution.log".equals(name))
            {
                hasLogAttachment = true;
                assertEquals("text/plain", att.path("contentType").asText());
                assertFalse(att.path("openByDefault").asBoolean());
            }
            else if ("sample-payload.csv".equals(name))
            {
                hasCsvAttachment = true;
                assertFalse(att.path("openByDefault").asBoolean());
            }
            else if ("response.json".equals(name))
            {
                hasJsonAttachment = true;
                assertEquals("application/json", att.path("contentType").asText());
                assertFalse(att.path("openByDefault").asBoolean());
            }
        }
        assertTrue(hasLogAttachment, "attachments array must include execution.log");
        assertTrue(hasCsvAttachment, "attachments array must include sample-payload.csv");
        assertTrue(hasJsonAttachment, "attachments array must include response.json");
    }

    @Test
    public void testStateJsonSerializesHealedActionTargetAndFlag() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(new SessionData());
        final PlaybookStep pbStep = new PlaybookStep("Select language");
        pbStep.setLineNumber(1);
        context.getTransientData().put("playbook.flatSteps", List.of(pbStep));

        final TestExecutionReport report = new TestExecutionReport();
        final ReportStepEntry step = new ReportStepEntry();
        step.setStepIndex(0);
        step.setRawInstruction("Select language");

        final ReportActionEntry action = new ReportActionEntry(
            "SELECT",
            "#selectLanguage",
            "en",
            "Select 'en' on #selectLanguage",
            "",
            true,
            null,
            true
        );
        action.setResolvedTarget("#searchLanguage");
        action.setResolvedValue("en");
        step.addAction(action);
        report.addStep(step);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run_test_healed", 0, "passed", null, report);
        final JsonNode rootNode = new ObjectMapper().readTree(stateJson);
        final JsonNode actionNode = rootNode.path("blocks").path("steps").get(0).path("actions").get(0);

        assertEquals("#searchLanguage", actionNode.path("target").asText());
        assertEquals("#searchLanguage", actionNode.path("resolvedTarget").asText());
        assertEquals(true, actionNode.path("healed").asBoolean());
        assertEquals("#selectLanguage", actionNode.path("expectedTarget").asText());
        assertEquals("#selectLanguage", actionNode.path("originalTarget").asText());
        assertEquals("#selectLanguage", actionNode.path("healedFrom").asText());
    }

    @Test
    public void testStateJsonIncludesLinterFindingsWhenEnabled() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(new SessionData());
        final PlaybookLinterFinding finding = new PlaybookLinterFinding(
            1,
            14,
            "checkout.yaml",
            "Open dropdown and click \"${country}\"",
            "Open dropdown and click \"Germany\"",
            LinterCategory.STEP_SPLITTING_CANDIDATE,
            LinterSeverity.WARNING,
            "Instruction combines two interactive actions.",
            "1. Open dropdown\n2. Click \"${country}\"",
            null
        );
        context.getTransientData().put(ExecutionContext.KEY_PLAYBOOK_LINTER_FINDINGS, List.of(finding));

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run_test_linter", 0, "passed");
        final JsonNode rootNode = new ObjectMapper().readTree(stateJson);

        assertTrue(rootNode.has("linterFindings"), "State JSON should contain linterFindings when linter is enabled");
        final JsonNode findingsArr = rootNode.get("linterFindings");
        assertEquals(1, findingsArr.size());
        final JsonNode f = findingsArr.get(0);
        assertEquals(1, f.path("stepIndex").asInt());
        assertEquals(14, f.path("lineNumber").asInt());
        assertEquals("checkout.yaml", f.path("sourceFile").asText());
        assertEquals("Open dropdown and click \"${country}\"", f.path("rawInstruction").asText());
        assertEquals("Open dropdown and click \"Germany\"", f.path("resolvedInstruction").asText());
        assertEquals("STEP_SPLITTING_CANDIDATE", f.path("category").asText());
        assertEquals("WARNING", f.path("severity").asText());
        assertEquals("Instruction combines two interactive actions.", f.path("message").asText());
        assertEquals("1. Open dropdown\n2. Click \"${country}\"", f.path("suggestedRewrite").asText());
    }

    @Test
    public void testStateJsonOmitsLinterFindingsWhenDisabled() throws Exception
    {
        final String orig = System.getProperty("neodymium.ai.linter.enabled");
        try
        {
            System.setProperty("neodymium.ai.linter.enabled", "false");
            AiConfiguration.resetInstance();

            final ExecutionContext context = new ExecutionContext(new SessionData());
            final PlaybookLinterFinding finding = new PlaybookLinterFinding(
                1,
                "click button",
                "click button",
                LinterCategory.VAGUE_TARGET,
                LinterSeverity.WARNING,
                "Ambiguous target",
                "click #submit",
                null
            );
            context.getTransientData().put(ExecutionContext.KEY_PLAYBOOK_LINTER_FINDINGS, List.of(finding));

            final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run_test_linter_off", 0, "passed");
            final JsonNode rootNode = new ObjectMapper().readTree(stateJson);

            assertFalse(rootNode.has("linterFindings"), "State JSON should omit linterFindings when pre-flight linter is disabled");
        }
        finally
        {
            if (orig != null)
            {
                System.setProperty("neodymium.ai.linter.enabled", orig);
            }
            else
            {
                System.clearProperty("neodymium.ai.linter.enabled");
            }
            AiConfiguration.resetInstance();
        }
    }

    @Test
    public void testStateJsonIncludesPostFlightFindingsWhenEnabled() throws Exception
    {
        final String orig = System.getProperty("neodymium.ai.linter.postFlight.enabled");
        try
        {
            System.setProperty("neodymium.ai.linter.postFlight.enabled", "true");
            AiConfiguration.resetInstance();

            final ExecutionContext context = new ExecutionContext(new SessionData());
            final PlaybookLinterFinding finding = new PlaybookLinterFinding(
                2,
                25,
                "cart.yaml",
                "Hover and click",
                "Hover and click",
                LinterCategory.EMPIRICAL_MULTI_ACTION,
                LinterSeverity.INFO,
                "Multiple actions in step",
                "Split actions",
                "ACTION"
            );
            context.getTransientData().put(ExecutionContext.KEY_POST_FLIGHT_LINTER_FINDINGS, List.of(finding));

            final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run_test_postflight", 0, "passed");
            final JsonNode rootNode = new ObjectMapper().readTree(stateJson);

            assertTrue(rootNode.has("postFlightFindings"), "State JSON should contain postFlightFindings when post-flight linter is enabled");
            final JsonNode findingsArr = rootNode.get("postFlightFindings");
            assertEquals(1, findingsArr.size());
            final JsonNode f = findingsArr.get(0);
            assertEquals(2, f.path("stepIndex").asInt());
            assertEquals(25, f.path("lineNumber").asInt());
            assertEquals("cart.yaml", f.path("sourceFile").asText());
            assertEquals("EMPIRICAL_MULTI_ACTION", f.path("category").asText());
            assertEquals("INFO", f.path("severity").asText());
            assertEquals("ACTION", f.path("scope").asText());
        }
        finally
        {
            if (orig != null)
            {
                System.setProperty("neodymium.ai.linter.postFlight.enabled", orig);
            }
            else
            {
                System.clearProperty("neodymium.ai.linter.postFlight.enabled");
            }
            AiConfiguration.resetInstance();
        }
    }

    @Test
    public void testStateJsonOmitsPostFlightFindingsWhenDisabled() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(new SessionData());
        final PlaybookLinterFinding finding = new PlaybookLinterFinding(
            1,
            "click button",
            "click button",
            LinterCategory.REDUNDANT_VISUAL_TAG,
            LinterSeverity.INFO,
            "Redundant tag",
            "click button",
            null
        );
        context.getTransientData().put(ExecutionContext.KEY_POST_FLIGHT_LINTER_FINDINGS, List.of(finding));

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run_test_postflight_off", 0, "passed");
        final JsonNode rootNode = new ObjectMapper().readTree(stateJson);

        assertFalse(rootNode.has("postFlightFindings"), "State JSON should omit postFlightFindings by default when post-flight linter is disabled");
    }

    @Test
    public void testPushStatePersistsLinterAndPostFlightFindingsToDisk() throws Exception
    {
        final String origPost = System.getProperty("neodymium.ai.linter.postFlight.enabled");
        try
        {
            System.setProperty("neodymium.ai.linter.postFlight.enabled", "true");
            AiConfiguration.resetInstance();

            final ExecutionContext context = new ExecutionContext(new SessionData());
            context.getTransientData().put("testClass", "com.xceptance.FindingsTestClass");

            final PlaybookLinterFinding preFlight = new PlaybookLinterFinding(
                1,
                "Enter username",
                "Enter admin",
                LinterCategory.STEP_SPLITTING_CANDIDATE,
                LinterSeverity.WARNING,
                "Pre-flight finding",
                "Enter username",
                null
            );
            context.getTransientData().put(ExecutionContext.KEY_PLAYBOOK_LINTER_FINDINGS, List.of(preFlight));

            final PlaybookLinterFinding postFlight = new PlaybookLinterFinding(
                2,
                "Submit form",
                "Submit form",
                LinterCategory.HIGH_AGENT_FRICTION,
                LinterSeverity.WARNING,
                "Post-flight finding",
                "Submit form with wait",
                null
            );
            context.getTransientData().put(ExecutionContext.KEY_POST_FLIGHT_LINTER_FINDINGS, List.of(postFlight));

            final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run_test_disk", 0, "passed");
            final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("run_test_disk");
            engine.pushState(stateJson);

            final File logFile = findSingleExecutionJson(tempResultsDir);
            assertTrue(logFile.exists(), "Execution JSON should exist on disk");

            final String loggedJson = Files.readString(logFile.toPath());
            final JsonNode loggedRoot = new ObjectMapper().readTree(loggedJson);

            assertTrue(loggedRoot.has("linterFindings"), "Logged JSON file should have linterFindings");
            assertEquals(1, loggedRoot.get("linterFindings").size());
            assertEquals("Pre-flight finding", loggedRoot.get("linterFindings").get(0).path("message").asText());

            assertTrue(loggedRoot.has("postFlightFindings"), "Logged JSON file should have postFlightFindings");
            assertEquals(1, loggedRoot.get("postFlightFindings").size());
            assertEquals("Post-flight finding", loggedRoot.get("postFlightFindings").get(0).path("message").asText());
        }
        finally
        {
            if (origPost != null)
            {
                System.setProperty("neodymium.ai.linter.postFlight.enabled", origPost);
            }
            else
            {
                System.clearProperty("neodymium.ai.linter.postFlight.enabled");
            }
            AiConfiguration.resetInstance();
        }
    }

    @Test
    public void testArrowSubstepsLoggedAsSubstepsInConsoleExecutionJson() throws Exception
    {
        final String runId = "test-arrow-substeps";
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(runId);

        final ExecutionContext context = new ExecutionContext(new SessionData());

        final PlaybookStep navStep = new PlaybookStep("Navigate to homepage");
        navStep.setLineNumber(1);

        final PlaybookStep arrowParent = new PlaybookStep("Detailed verification of the cart page");
        arrowParent.setLineNumber(3);

        final PlaybookStep sub1 = new PlaybookStep("Verify the cart header is displayed.");
        sub1.setLineNumber(4);
        sub1.setParent(arrowParent);

        final PlaybookStep sub2 = new PlaybookStep("Verify the cart items section is displayed.");
        sub2.setLineNumber(5);
        sub2.setParent(arrowParent);

        arrowParent.setSubSteps(List.of(sub1, sub2));

        final PlaybookStep checkoutStep = new PlaybookStep("Click checkout button");
        checkoutStep.setLineNumber(6);

        context.getTransientData().put("playbook.steps", List.of(navStep, arrowParent, checkoutStep));
        context.getTransientData().put("playbook.flatSteps", List.of(navStep, sub1, sub2, checkoutStep));

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, runId, 1, "running", null, null);
        engine.pushState(stateJson);

        final File logFile = findSingleExecutionJson(tempResultsDir);
        assertTrue(logFile.exists(), "Execution JSON should exist on disk");

        final String loggedJson = Files.readString(logFile.toPath());
        final JsonNode loggedRoot = new ObjectMapper().readTree(loggedJson);

        final JsonNode stepsNode = loggedRoot.path("blocks").path("steps");
        assertEquals(3, stepsNode.size(), "blocks.steps must contain exactly 3 top-level steps (no independent substeps)");

        assertEquals("Navigate to homepage", stepsNode.get(0).path("instruction").asText());
        assertEquals("Detailed verification of the cart page", stepsNode.get(1).path("instruction").asText());
        assertTrue(stepsNode.get(1).path("hasSubSteps").asBoolean(), "Parent step must declare hasSubSteps: true");

        final JsonNode subStepsArr = stepsNode.get(1).path("subSteps");
        assertEquals(2, subStepsArr.size(), "Parent step must contain 2 substeps");
        assertEquals("Verify the cart header is displayed.", subStepsArr.get(0).path("instruction").asText());
        assertEquals("Verify the cart items section is displayed.", subStepsArr.get(1).path("instruction").asText());

        assertEquals("Click checkout button", stepsNode.get(2).path("instruction").asText());
    }

    @Test
    public void testSkippedCompositeSubstepsDoNotLeakIntoPriorFailedStep() throws Exception
    {
        final String runId = "run_test_failed_composite_leak";
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(runId);

        final ExecutionContext context = new ExecutionContext(new SessionData());

        final PlaybookStep navStep = new PlaybookStep("Navigate to homepage");
        navStep.setLineNumber(1);
        navStep.setStatus(PlaybookStepStatus.SUCCESS);

        final PlaybookStep cookieStep = new PlaybookStep("Allow all cookies.");
        cookieStep.setLineNumber(2);
        cookieStep.setStatus(PlaybookStepStatus.FAILED);

        final PlaybookStep addToCartStep = new PlaybookStep("Add to cart");
        addToCartStep.setLineNumber(3);
        final PlaybookStep sub1 = new PlaybookStep("Open search field");
        sub1.setLineNumber(4);
        sub1.setParent(addToCartStep);
        final PlaybookStep sub2 = new PlaybookStep("Type searchTerm");
        sub2.setLineNumber(5);
        sub2.setParent(addToCartStep);
        addToCartStep.setSubSteps(List.of(sub1, sub2));

        context.getTransientData().put("playbook.steps", List.of(navStep, cookieStep, addToCartStep));

        final TestExecutionReport report = new TestExecutionReport();
        final ReportStepEntry rep0 = new ReportStepEntry(0, "Navigate to homepage");
        rep0.setStatus("SUCCESS");
        final ReportStepEntry rep1 = new ReportStepEntry(1, "Allow all cookies.");
        rep1.setStatus("FAILED");
        rep1.setFailureReason("Step timeout of 60s exceeded");
        report.addStep(rep0);
        report.addStep(rep1);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, runId, 1, "failed", null, report);
        engine.pushState(stateJson);

        final File logFile = findSingleExecutionJson(tempResultsDir);
        assertTrue(logFile.exists(), "Execution JSON should exist on disk");

        final String loggedJson = Files.readString(logFile.toPath());
        final JsonNode loggedRoot = new ObjectMapper().readTree(loggedJson);

        final JsonNode stepsNode = loggedRoot.path("blocks").path("steps");
        assertEquals(3, stepsNode.size());

        final JsonNode cookieNode = stepsNode.get(1);
        assertEquals("Allow all cookies.", cookieNode.path("instruction").asText());
        assertEquals("failed", cookieNode.path("status").asText());
        assertTrue(!cookieNode.has("subSteps") || cookieNode.path("subSteps").isEmpty(),
            "Failed flat step must NOT have substeps attached");

        final JsonNode cartNode = stepsNode.get(2);
        assertEquals("Add to cart", cartNode.path("instruction").asText());
        assertEquals("not_run", cartNode.path("status").asText());
        assertTrue(cartNode.path("hasSubSteps").asBoolean());
        assertEquals(2, cartNode.path("subSteps").size());
    }

    @Test
    public void testCompositeStepActionsAttributedToSubstepsInConsoleExecutionJson() throws Exception
    {
        final String runId = "run_test_composite_action_attribution";
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(runId);

        final ExecutionContext context = new ExecutionContext(new SessionData());

        final PlaybookStep parentStep = new PlaybookStep("If xpdp configurator then _include: ... else _include: ...");
        parentStep.setLineNumber(1);
        parentStep.setStatus(PlaybookStepStatus.SUCCESS);

        final PlaybookStep sub1 = new PlaybookStep("Open configurator modal");
        sub1.setLineNumber(2);
        sub1.setStatus(PlaybookStepStatus.SUCCESS);
        sub1.setParent(parentStep);

        final PlaybookStep sub2 = new PlaybookStep("Add to cart from configurator");
        sub2.setLineNumber(3);
        sub2.setStatus(PlaybookStepStatus.SUCCESS);
        sub2.setParent(parentStep);

        parentStep.setSubSteps(List.of(sub1, sub2));
        context.getTransientData().put("playbook.steps", List.of(parentStep));

        final TestExecutionReport report = new TestExecutionReport();
        final ReportStepEntry repStep = new ReportStepEntry(0, "If xpdp configurator then _include: ... else _include: ...");
        repStep.setStatus("SUCCESS");

        final ReportActionEntry act1 = new ReportActionEntry("CLICK", "#config-btn", null, "Click config", "Open modal", true);
        act1.setSubStepIndex(0);
        act1.setSubStepInstruction("Open configurator modal");

        final ReportActionEntry act2 = new ReportActionEntry("CLICK", "#add-to-cart", null, "Click add", "Add item", true);
        act2.setSubStepIndex(1);
        act2.setSubStepInstruction("Add to cart from configurator");

        repStep.addAction(act1);
        repStep.addAction(act2);

        final ReportStepEntry repSub1 = new ReportStepEntry(0, "Open configurator modal");
        repSub1.setStatus("SUCCESS");
        repSub1.addAction(act1);

        final ReportStepEntry repSub2 = new ReportStepEntry(1, "Add to cart from configurator");
        repSub2.setStatus("SUCCESS");
        repSub2.addAction(act2);

        repStep.addSubStep(repSub1);
        repStep.addSubStep(repSub2);
        report.addStep(repStep);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, runId, 1, "passed", null, report);
        engine.pushState(stateJson);

        final File logFile = findSingleExecutionJson(tempResultsDir);
        assertTrue(logFile.exists(), "Execution JSON should exist on disk");

        final String loggedJson = Files.readString(logFile.toPath());
        final JsonNode loggedRoot = new ObjectMapper().readTree(loggedJson);

        final JsonNode stepsNode = loggedRoot.path("blocks").path("steps");
        assertEquals(1, stepsNode.size());

        final JsonNode stepNode = stepsNode.get(0);
        final JsonNode parentActions = stepNode.path("actions");
        assertEquals(2, parentActions.size(), "Parent step must have 2 actions");

        assertEquals(0, parentActions.get(0).path("subStepIndex").asInt());
        assertEquals("Open configurator modal", parentActions.get(0).path("subStepInstruction").asText());
        assertEquals("#config-btn", parentActions.get(0).path("target").asText());

        assertEquals(1, parentActions.get(1).path("subStepIndex").asInt());
        assertEquals("Add to cart from configurator", parentActions.get(1).path("subStepInstruction").asText());
        assertEquals("#add-to-cart", parentActions.get(1).path("target").asText());

        final JsonNode subSteps = stepNode.path("subSteps");
        assertEquals(2, subSteps.size(), "Parent step must have 2 subSteps");

        final JsonNode sub1Node = subSteps.get(0);
        assertEquals(1, sub1Node.path("actions").size(), "Substep 1 must have its own action");
        assertEquals("#config-btn", sub1Node.path("actions").get(0).path("target").asText());

        final JsonNode sub2Node = subSteps.get(1);
        assertEquals(1, sub2Node.path("actions").size(), "Substep 2 must have its own action");
        assertEquals("#add-to-cart", sub2Node.path("actions").get(0).path("target").asText());
    }

    @Test
    public void testBuildStateJsonIncludesContextLevelsForInFlightStep() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(new SessionData());
        final PlaybookStep pbStep = new PlaybookStep("Navigate to homepage");
        pbStep.setContextLevel("LEAN");
        context.getTransientData().put("playbook.steps", List.of(pbStep));

        final StepStats stats = new StepStats("Navigate to homepage", 1000L);
        stats.addContextLevel("LEAN");
        context.getTransientData().put("KEY_CURRENT_STEP_STATS", stats);

        final TestExecutionReport report = new TestExecutionReport();
        final ReportStepEntry repStep = new ReportStepEntry(0, "Navigate to homepage");
        repStep.setStatus("RUNNING");
        report.addStep(repStep);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run-ctx", 0, "running", null, report);
        final JsonNode loggedRoot = new ObjectMapper().readTree(stateJson);
        final JsonNode stepNode = loggedRoot.path("blocks").path("steps").get(0);

        assertEquals("LEAN", stepNode.path("contextLevel").asText());
        assertEquals("LEAN", stepNode.path("contextLevels").asText());
        assertEquals("LEAN", stepNode.path("stats").path("contextLevel").asText());
        assertEquals("LEAN", stepNode.path("stats").path("contextLevels").asText());

        // Escalated step
        final PlaybookStep pbStep1 = new PlaybookStep("Configure item");
        pbStep1.setContextLevel("STANDARD");
        context.getTransientData().put("playbook.steps", List.of(pbStep, pbStep1));

        final StepStats stats1 = new StepStats("Configure item", 2000L);
        stats1.addContextLevel("LEAN");
        stats1.addContextLevel("STANDARD");
        context.getTransientData().put("KEY_CURRENT_STEP_STATS", stats1);

        final ReportStepEntry repStep1 = new ReportStepEntry(1, "Configure item");
        repStep1.setStatus("RUNNING");
        report.addStep(repStep1);

        final String stateJson1 = InteractiveStateBuilder.buildStateJson(null, context, "run-ctx", 1, "running", null, report);
        final JsonNode loggedRoot1 = new ObjectMapper().readTree(stateJson1);
        final JsonNode stepNode1 = loggedRoot1.path("blocks").path("steps").get(1);

        assertEquals("STANDARD", stepNode1.path("contextLevel").asText());
        assertEquals("LEAN → STANDARD", stepNode1.path("contextLevels").asText());
        assertEquals("STANDARD", stepNode1.path("stats").path("contextLevel").asText());
        assertEquals("LEAN → STANDARD", stepNode1.path("stats").path("contextLevels").asText());
        assertEquals(1, stepNode1.path("stats").path("escalations").asInt());
    }

    @Test
    public void testPushStateRunningStatusPurgesPauseIdAndClearsCurrentPauseId() throws Exception
    {
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("run-pause-test");
        engine.registerPauseId("pre-registered-pause-token");
        assertEquals("pre-registered-pause-token", engine.getCurrentPauseId());

        final String runningStateJson = """
            {
                "runId": "run-pause-test",
                "status": "running",
                "pauseId": "stale-token-123"
            }
            """;
        engine.pushState(runningStateJson);

        assertNull(engine.getCurrentPauseId(), "currentPauseId must be cleared when state is running");

        final JsonNode loggedRoot = new ObjectMapper().readTree(engine.getCurrentStateJson());
        assertFalse(loggedRoot.has("pauseId"), "pauseId property must be stripped from running state payload");
    }

    @Test
    public void testPushStateCompletedStatusWithoutPauseIdPurgesPauseId() throws Exception
    {
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("run-pause-test");
        for (final String status : List.of("passed", "failed", "aborted"))
        {
            engine.registerPauseId("token-" + status);
            assertEquals("token-" + status, engine.getCurrentPauseId());

            final String stateJson = String.format("{\"runId\":\"run-pause-test\",\"status\":\"%s\"}", status);
            engine.pushState(stateJson);

            assertNull(engine.getCurrentPauseId(), "currentPauseId must be cleared when status is " + status);
            final JsonNode root = new ObjectMapper().readTree(engine.getCurrentStateJson());
            assertFalse(root.has("pauseId"), "pauseId must be purged when status is " + status);
        }
    }

    @Test
    public void testPushStateCompletedStatusWithExplicitPauseIdPreservesPauseId() throws Exception
    {
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("run-pause-test");
        final String stateJson = "{\"runId\":\"run-pause-test\",\"status\":\"passed\",\"pauseId\":\"pause-final-123\"}";
        engine.pushState(stateJson);

        assertEquals("pause-final-123", engine.getCurrentPauseId());
        final JsonNode root = new ObjectMapper().readTree(engine.getCurrentStateJson());
        assertEquals("pause-final-123", root.path("pauseId").asText());
    }

    @Test
    public void testWaitForActionClearsCurrentPauseIdOnCompletion() throws Exception
    {
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("run-wait-test");
        final String pauseId = "pause-wait-123";
        engine.registerPauseId(pauseId);
        assertEquals(pauseId, engine.getCurrentPauseId());

        final Thread actionThread = new Thread(() ->
        {
            try
            {
                Thread.sleep(100);
                final JsonObject req = new JsonObject();
                req.addProperty("runId", "run-wait-test");
                req.addProperty("pauseId", pauseId);
                req.addProperty("action", "RUN");
                engine.submitAction(req);
            }
            catch (final InterruptedException ignored)
            {
                Thread.currentThread().interrupt();
            }
        });
        actionThread.start();

        final JsonObject result = engine.waitForAction(pauseId, 5000);
        assertEquals("RUN", result.get("action").getAsString());
        assertNull(engine.getCurrentPauseId(), "currentPauseId must be null after waitForAction completes");

        actionThread.join(2000);
    }

    @Test
    public void testPendingStepBeforeActiveStepIndexIsNotCoercedToSuccess() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(null);
        final PlaybookStep step0 = new PlaybookStep("Step 0 - Home");
        step0.setStatus(PlaybookStepStatus.SUCCESS);

        final PlaybookStep step1 = new PlaybookStep("Step 1 - Inserted");
        step1.setStatus(PlaybookStepStatus.PENDING);

        final PlaybookStep step2 = new PlaybookStep("Step 2 - Login");
        step2.setStatus(PlaybookStepStatus.RUNNING);

        context.getTransientData().put("playbook.steps", List.of(step0, step1, step2));

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run-step-pending-test", 2, "paused", "pause-token-123", null);
        final JsonNode root = new ObjectMapper().readTree(stateJson);
        final JsonNode stepsNode = root.path("blocks").path("steps");

        assertEquals(3, stepsNode.size());
        assertEquals("passed", stepsNode.get(0).path("status").asText(), "Step 0 must be reported as passed");
        assertEquals("pending", stepsNode.get(1).path("status").asText(), "Inserted pending step before activeStepIndex must NOT be coerced to passed");
        assertEquals("running", stepsNode.get(2).path("status").asText(), "Step 2 must be reported as running");
    }

    @Test
    public void testReorderActionAcceptedEvenWhenPauseIdIsNull()
    {
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("run-reorder-null-pause");
        assertNull(engine.getCurrentPauseId(), "Engine must initially have null pauseId");

        final JsonObject reorderReq = new JsonObject();
        reorderReq.addProperty("runId", "run-reorder-null-pause");
        reorderReq.addProperty("action", "REORDER");
        reorderReq.addProperty("fromBlock", "steps");
        reorderReq.addProperty("fromIndex", 1);
        reorderReq.addProperty("toBlock", "steps");
        reorderReq.addProperty("toIndex", 2);

        final ActionResult result = engine.submitAction(reorderReq);
        assertEquals(200, result.statusCode());
        assertTrue(result.responseBody().contains("\"status\":\"accepted\""),
            "REORDER action must be accepted even when activePauseId is null. Got: " + result.responseBody());

        // Now set an active pause token, but submit REORDER with mismatched/old pauseId
        engine.registerPauseId("new-pause-token-456");
        final JsonObject mismatchedReorderReq = new JsonObject();
        mismatchedReorderReq.addProperty("runId", "run-reorder-null-pause");
        mismatchedReorderReq.addProperty("pauseId", "old-stale-pause-token");
        mismatchedReorderReq.addProperty("action", "REORDER");
        mismatchedReorderReq.addProperty("fromIndex", 0);
        mismatchedReorderReq.addProperty("toIndex", 1);

        final ActionResult mismatchedResult = engine.submitAction(mismatchedReorderReq);
        assertEquals(200, mismatchedResult.statusCode());
        assertTrue(mismatchedResult.responseBody().contains("\"status\":\"accepted\""),
            "REORDER action must be accepted even when incoming pauseId is mismatched/stale. Got: " + mismatchedResult.responseBody());

        // Contrast: execution-advancing action without matching pauseId must still return already-handled
        final JsonObject runReq = new JsonObject();
        runReq.addProperty("runId", "run-reorder-null-pause");
        runReq.addProperty("pauseId", "old-stale-pause-token");
        runReq.addProperty("action", "RUN");

        final ActionResult runResult = engine.submitAction(runReq);
        assertEquals(200, runResult.statusCode());
        assertTrue(runResult.responseBody().contains("\"status\":\"already-handled\""),
            "RUN action with mismatched pauseId must return already-handled. Got: " + runResult.responseBody());
    }

    @Test
    public void testMultipleSequentialReordersAcceptedWithoutAlreadyHandledRejection() throws Exception
    {
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("run-multi-reorder");
        final String pauseId = "pause-multi-123";
        engine.registerPauseId(pauseId);

        final JsonObject reorder1 = new JsonObject();
        reorder1.addProperty("runId", "run-multi-reorder");
        reorder1.addProperty("pauseId", pauseId);
        reorder1.addProperty("action", "REORDER");
        reorder1.addProperty("fromIndex", 1);
        reorder1.addProperty("toIndex", 2);

        final JsonObject reorder2 = new JsonObject();
        reorder2.addProperty("runId", "run-multi-reorder");
        reorder2.addProperty("pauseId", pauseId);
        reorder2.addProperty("action", "REORDER");
        reorder2.addProperty("fromIndex", 3);
        reorder2.addProperty("toIndex", 0);

        final ActionResult res1 = engine.submitAction(reorder1);
        assertEquals(200, res1.statusCode());
        assertTrue(res1.responseBody().contains("\"status\":\"accepted\""));

        final ActionResult res2 = engine.submitAction(reorder2);
        assertEquals(200, res2.statusCode());
        assertTrue(res2.responseBody().contains("\"status\":\"accepted\""),
            "Second sequential REORDER must not be rejected with already-handled. Got: " + res2.responseBody());

        // Verify FIFO consumption by waitForAction
        final JsonObject action1 = engine.waitForAction(pauseId, 1000);
        assertEquals("REORDER", action1.get("action").getAsString());
        assertEquals(1, action1.get("fromIndex").getAsInt());

        final JsonObject action2 = engine.waitForAction(pauseId, 1000);
        assertEquals("REORDER", action2.get("action").getAsString());
        assertEquals(3, action2.get("fromIndex").getAsInt());
    }

    @Test
    public void testSubmitActionAcceptsPrecedingPauseTokenGraceWindow() throws Exception
    {
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("run-grace-window");
        final String pauseId1 = "pause-1111-aaaa";
        engine.registerPauseId(pauseId1);
        assertEquals(pauseId1, engine.getCurrentPauseId());
        assertNull(engine.getPreviousPauseId());

        // Simulate token rotation (e.g. SUGGEST_FIX causes loop to register new token)
        final String pauseId2 = "pause-2222-bbbb";
        engine.registerPauseId(pauseId2);
        assertEquals(pauseId2, engine.getCurrentPauseId());
        assertEquals(pauseId1, engine.getPreviousPauseId());

        // Submitting an EDIT action carrying the preceding pauseId1 must be accepted within grace window
        final JsonObject editAction = new JsonObject();
        editAction.addProperty("runId", "run-grace-window");
        editAction.addProperty("pauseId", pauseId1);
        editAction.addProperty("action", "EDIT");
        editAction.addProperty("isCurrentStep", true);
        editAction.addProperty("instruction", "Revised instruction");

        final ActionResult res = engine.submitAction(editAction);
        assertEquals(200, res.statusCode());
        assertTrue(res.responseBody().contains("\"status\":\"accepted\""),
            "Action carrying preceding pauseId must be accepted via grace window. Got: " + res.responseBody());

        // Verify waitForAction picks up the deposited action
        final JsonObject consumed = engine.waitForAction(pauseId2, 1000);
        assertEquals("EDIT", consumed.get("action").getAsString());
        assertEquals("Revised instruction", consumed.get("instruction").getAsString());
    }

    @Test
    public void testTeardownAfterStepDoesNotDisplayPreviousCoreBlockLlmCalls() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(new SessionData());
        final PlaybookStep coreStep = new PlaybookStep("Navigate to homepage");
        coreStep.setStatus(PlaybookStepStatus.SUCCESS);
        coreStep.setBlock("steps");

        final PlaybookStep afterStep = new PlaybookStep("Teardown and clean cookies");
        afterStep.setStatus(PlaybookStepStatus.RUNNING);
        afterStep.setBlock("after");

        context.getTransientData().put("playbook.steps", List.of(coreStep));
        context.getTransientData().put("playbook.afterSteps", List.of(afterStep));
        context.getTransientData().put("playbook.flatSteps", List.of(coreStep, afterStep));

        final TestExecutionReport report = new TestExecutionReport();
        final ReportStepEntry repCoreStep = new ReportStepEntry(0, "Navigate to homepage");
        repCoreStep.setBlock("steps");
        repCoreStep.setStatus("SUCCESS");

        final ReportLlmCallEntry coreLlmCall = new ReportLlmCallEntry();
        coreLlmCall.setStepIndex(0);
        coreLlmCall.setBlock("steps");
        coreLlmCall.setCapability("TEXT");
        coreLlmCall.setModelName("gemini-2.5-flash");
        coreLlmCall.setUserPrompt("Open browser and go to url");
        coreLlmCall.setResponseContent("Navigation succeeded");

        repCoreStep.addLlmCall(coreLlmCall);
        report.addStep(repCoreStep);
        report.addLlmCall(coreLlmCall);

        // Build state before afterStep has its own LLM call
        final String stateJsonInitial = InteractiveStateBuilder.buildStateJson(null, context, "run-after-llm-test", 0, "running", null, report);
        final JsonNode rootInitial = new ObjectMapper().readTree(stateJsonInitial);

        final JsonNode stepsBlockInitial = rootInitial.path("blocks").path("steps");
        assertEquals(1, stepsBlockInitial.size());
        assertEquals(1, stepsBlockInitial.get(0).path("llmCalls").size(), "Core step must retain its LLM call");
        assertEquals("steps", stepsBlockInitial.get(0).path("llmCalls").get(0).path("block").asText());

        final JsonNode afterBlockInitial = rootInitial.path("blocks").path("after");
        assertEquals(1, afterBlockInitial.size());
        assertFalse(afterBlockInitial.get(0).has("llmCalls") && afterBlockInitial.get(0).path("llmCalls").size() > 0,
            "Teardown after step must NOT inherit core step's LLM calls before having its own call. Got: "
                + afterBlockInitial.get(0).path("llmCalls"));

        // Now simulate the after step generating its own LLM call
        final ReportLlmCallEntry afterLlmCall = new ReportLlmCallEntry();
        afterLlmCall.setStepIndex(0);
        afterLlmCall.setBlock("after");
        afterLlmCall.setCapability("TEXT");
        afterLlmCall.setModelName("gemini-2.5-flash");
        afterLlmCall.setUserPrompt("Clear cookies and close session");
        afterLlmCall.setResponseContent("Cleanup completed");

        final ReportStepEntry repAfterStep = new ReportStepEntry(0, "Teardown and clean cookies");
        repAfterStep.setBlock("after");
        repAfterStep.setStatus("RUNNING");
        repAfterStep.addLlmCall(afterLlmCall);
        report.addStep(repAfterStep);
        report.addLlmCall(afterLlmCall);

        final String stateJsonUpdated = InteractiveStateBuilder.buildStateJson(null, context, "run-after-llm-test", 0, "running", null, report);
        final JsonNode rootUpdated = new ObjectMapper().readTree(stateJsonUpdated);

        final JsonNode afterBlockUpdated = rootUpdated.path("blocks").path("after");
        assertEquals(1, afterBlockUpdated.size());
        assertEquals(1, afterBlockUpdated.get(0).path("llmCalls").size(), "Teardown after step must display its own LLM call once available");
        assertEquals("after", afterBlockUpdated.get(0).path("llmCalls").get(0).path("block").asText());
        assertEquals("Clear cookies and close session", afterBlockUpdated.get(0).path("llmCalls").get(0).path("userPrompt").asText());
    }

    @Test
    public void testInteractiveConsoleEngineDoesNotCreatePhantomAuraManagerStorageDirectory() throws IOException
    {
        final String testRunId = "run_no_phantom_aura_manager_dir";
        System.setProperty("batchName", "Wikipedia");
        try
        {
            final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(testRunId);
            final String rawStateJson = "{\"testName\":\"WikipediaTest\",\"status\":\"passed\"}";
            engine.pushState(rawStateJson);

            final File phantomDir = new File("aura-manager/storage/runs/" + testRunId);
            assertFalse(phantomDir.exists(), "InteractiveConsoleEngine must never create phantom aura-manager/storage/runs directory");
        }
        finally
        {
            System.clearProperty("batchName");
        }
    }

    @Test
    public void testPushStateWithDynamicRunIdDoesNotCreatePhantomTimestampFolder() throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        AiConfiguration.resetInstance();

        final String customRunId = "run_target_custom_789";
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(customRunId);
        final String rawStateJson = "{\"testName\":\"WikipediaTest\",\"status\":\"passed\"}";
        engine.pushState(rawStateJson);

        final File storageRunsRoot = new File(tempResultsDir, "storage-runs");
        final File expectedRunDir = new File(storageRunsRoot, customRunId);
        assertTrue(expectedRunDir.exists(), "Storage run directory for custom runId must exist");

        // Verify no phantom timestamped directory was created under storageRunsRoot
        final File[] matchingDirs = storageRunsRoot.listFiles((dir, name) -> name.matches("^run_\\d{8}_\\d{6}$"));
        assertTrue(matchingDirs == null || matchingDirs.length == 0,
            "No phantom timestamped run folder should be created under storage-runs");

        // Verify structured execution log file exists in the expected directory
        final File logFile = findSingleExecutionJson(new File(expectedRunDir, "WikipediaTest"));
        assertTrue(logFile.exists(), "Execution log must be saved in expected target run directory");
    }

    @Test
    public void testPushStateLogsVariationTagsFromTransientData() throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        AiConfiguration.resetInstance();

        final ExecutionContext context = new ExecutionContext(new SessionData());
        final Map<String, List<String>> tags = new LinkedHashMap<>();
        tags.put("tag1", List.of("val1"));
        tags.put("tag2", List.of("val2", "val3"));
        context.getTransientData().put("variationTags", tags);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run_tag_test", 0, "passed");
        final JsonNode stateRoot = new ObjectMapper().readTree(stateJson);
        assertTrue(stateRoot.has("tags"), "stateJson should contain tags object");
        assertEquals("val1", stateRoot.path("tags").path("tag1").get(0).asText());
        assertEquals("val2", stateRoot.path("tags").path("tag2").get(0).asText());
        assertEquals("val3", stateRoot.path("tags").path("tag2").get(1).asText());

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("run_tag_test");
        engine.pushState(stateJson);

        final File logFile = findSingleExecutionJson(tempResultsDir);
        assertTrue(logFile.exists(), "Execution JSON should exist on disk");

        final String loggedContent = Files.readString(logFile.toPath());
        final JsonNode loggedRoot = new ObjectMapper().readTree(loggedContent);
        assertTrue(loggedRoot.has("tags"), "Execution JSON must contain tags property");
        assertEquals("val1", loggedRoot.path("tags").path("tag1").get(0).asText());
    }

    @Test
    public void testAreaNameExtractedFromVariationTags() throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        AiConfiguration.resetInstance();

        final ExecutionContext context = new ExecutionContext(new SessionData());
        final Map<String, List<String>> tags = new LinkedHashMap<>();
        tags.put("Area", List.of("Search", "Browsing"));
        tags.put("locale", List.of("ENG"));
        context.getTransientData().put("variationTags", tags);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run_area_test", 0, "passed");
        final JsonNode stateRoot = new ObjectMapper().readTree(stateJson);
        assertTrue(stateRoot.has("areaName"), "stateJson should contain areaName property");
        assertEquals("@Search", stateRoot.path("areaName").asText());
        assertTrue(stateRoot.has("subArea"), "stateJson should contain subArea property");
        assertEquals("@Browsing", stateRoot.path("subArea").asText());

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("run_area_test");
        engine.pushState(stateJson);

        final File logFile = findSingleExecutionJson(tempResultsDir);
        assertTrue(logFile.exists(), "Execution JSON should exist on disk");

        final String loggedContent = Files.readString(logFile.toPath());
        final JsonNode loggedRoot = new ObjectMapper().readTree(loggedContent);
        assertTrue(loggedRoot.has("areaName"), "console-execution-1.json must contain areaName property");
        assertEquals("@Search", loggedRoot.path("areaName").asText());
        assertTrue(loggedRoot.has("subArea"), "console-execution-1.json must contain subArea property");
        assertEquals("@Browsing", loggedRoot.path("subArea").asText());
    }

    @Test
    public void testStateJsonSerializesNotRunStatusAndReasonForUnexecutedDownstreamSteps() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(new SessionData());

        final PlaybookStep step1 = new PlaybookStep("Open homepage");
        step1.setStatus(PlaybookStepStatus.FAILED);
        step1.setFailureReason("Connection timed out");

        final PlaybookStep step2 = new PlaybookStep("Search for item");
        step2.setStatus(PlaybookStepStatus.PENDING);

        final PlaybookStep step3 = new PlaybookStep("Click search");
        step3.setStatus(PlaybookStepStatus.PENDING);

        context.getTransientData().put("playbook.flatSteps", List.of(step1, step2, step3));

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run-not-run-test", 0, "failed");
        final JsonNode root = new ObjectMapper().readTree(stateJson);

        final JsonNode stepsNode = root.path("blocks").path("steps");
        assertEquals(3, stepsNode.size());

        // Step 1: Failed
        assertEquals("failed", stepsNode.get(0).path("status").asText());

        // Step 2: Unexecuted downstream -> not_run with explanation
        assertEquals("not_run", stepsNode.get(1).path("status").asText());
        assertEquals("Not executed because step #1 failed.", stepsNode.get(1).path("notRunReason").asText());

        // Step 3: Unexecuted downstream -> not_run with explanation
        assertEquals("not_run", stepsNode.get(2).path("status").asText());
        assertEquals("Not executed because step #1 failed.", stepsNode.get(2).path("notRunReason").asText());
    }

    @Test
    public void testStateJsonSerializesMetricsWithNotRunSteps() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(new SessionData());
        final TestExecutionReport report = new TestExecutionReport();
        final ReportMetrics metrics = new ReportMetrics();
        metrics.setTotalSteps(5);
        metrics.setFailedSteps(1);
        metrics.setSkippedSteps(1);
        metrics.setNotRunSteps(3);
        report.setMetrics(metrics);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run-metrics-test", 0, "failed", null, report);
        final JsonNode root = new ObjectMapper().readTree(stateJson);

        final JsonNode metricsNode = root.path("metrics");
        assertEquals(5, metricsNode.path("totalSteps").asInt());
        assertEquals(1, metricsNode.path("failedSteps").asInt());
        assertEquals(1, metricsNode.path("skippedSteps").asInt());
        assertEquals(3, metricsNode.path("notRunSteps").asInt());
    }

    @Test
    public void testStateJsonEnrichesNotRunStatusFromReportStep() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(new SessionData());
        final PlaybookStep pbStep = new PlaybookStep("Checkout cart");
        context.getTransientData().put("playbook.flatSteps", List.of(pbStep));

        final TestExecutionReport report = new TestExecutionReport();
        final ReportStepEntry repStep = new ReportStepEntry(0, "Checkout cart");
        repStep.setStatus("NOT RUN");
        repStep.setNotRunReason("Not executed because step #1 failed.");
        report.addStep(repStep);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run-report-step-not-run", 0, "failed", null, report);
        final JsonNode root = new ObjectMapper().readTree(stateJson);

        final JsonNode stepNode = root.path("blocks").path("steps").get(0);
        assertEquals("not_run", stepNode.path("status").asText());
        assertEquals("Not executed because step #1 failed.", stepNode.path("notRunReason").asText());
    }

    @Test
    public void testSuccessfulAfterStepPreservesPassedStatusWhenPrecedingStepFailed() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(new SessionData());

        final PlaybookStep coreStep = new PlaybookStep("Process payment");
        coreStep.setStatus(PlaybookStepStatus.FAILED);
        coreStep.setFailureReason("Credit card rejected");

        final PlaybookStep afterStep = new PlaybookStep("Close browser session");
        afterStep.setBlock("after");
        afterStep.setStatus(PlaybookStepStatus.SUCCESS);

        context.getTransientData().put("playbook.steps", List.of(coreStep));
        context.getTransientData().put("playbook.flatSteps", List.of(coreStep, afterStep));
        context.getTransientData().put("playbook.afterSteps", List.of(afterStep));

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run-after-success", 0, "failed");
        final JsonNode root = new ObjectMapper().readTree(stateJson);

        final JsonNode afterNode = root.path("blocks").path("after").get(0);
        assertEquals("passed", afterNode.path("status").asText(),
            "Teardown (after) step that succeeded must retain 'passed' status even when preceding core step failed");
        assertFalse(afterNode.has("notRunReason"),
            "Successful after step must not be assigned a notRunReason");
    }

    @Test
    public void testUnexecutedAfterStepSerializesAsNotRunWhenPrecedingStepFailed() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(new SessionData());

        final PlaybookStep coreStep = new PlaybookStep("Process payment");
        coreStep.setStatus(PlaybookStepStatus.FAILED);
        coreStep.setFailureReason("Credit card rejected");

        final PlaybookStep afterStep = new PlaybookStep("Close browser session");
        afterStep.setBlock("after");
        afterStep.setStatus(PlaybookStepStatus.PENDING);

        context.getTransientData().put("playbook.steps", List.of(coreStep));
        context.getTransientData().put("playbook.flatSteps", List.of(coreStep, afterStep));
        context.getTransientData().put("playbook.afterSteps", List.of(afterStep));

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run-after-pending", 0, "failed");
        final JsonNode root = new ObjectMapper().readTree(stateJson);

        final JsonNode afterNode = root.path("blocks").path("after").get(0);
        assertEquals("not_run", afterNode.path("status").asText(),
            "Unexecuted teardown step must be marked 'not_run' when execution aborted");
        assertEquals("Not executed because step #1 failed.", afterNode.path("notRunReason").asText());
    }

    @Test
    public void testMultiDatasetExecutionLogIndexingIsolated(@TempDir final Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-datasets");

        // Push state for Dataset 1
        engine.setExecutionLogContent("Execution log for Dataset 1");
        final String stateDs1 = "{\"testName\":\"MyDatasetTest · ds1\",\"testFile\":\"com.xceptance.MyDatasetTest#execute\",\"datasetId\":\"ds1\",\"status\":\"passed\",\"steps\":[]}";
        engine.pushState(stateDs1);

        // Push state for Dataset 2
        engine.setExecutionLogContent("Execution log for Dataset 2");
        final String stateDs2 = "{\"testName\":\"MyDatasetTest · ds2\",\"testFile\":\"com.xceptance.MyDatasetTest#execute\",\"datasetId\":\"ds2\",\"status\":\"passed\",\"steps\":[]}";
        engine.pushState(stateDs2);

        final String runFolder = InteractiveConsoleEngine.getRunFolder();
        final File testDir = new File(customDir.toFile(), runFolder + "/MyDatasetTest");
        assertEquals(2, findExecutionJsonFiles(testDir).size(), "Both dataset execution JSONs must exist");
        final File json1 = findExecutionJsonContaining(testDir, "ds1");
        final File json2 = findExecutionJsonContaining(testDir, "ds2");
        final String token1 = extractExecutionToken(json1);
        final String token2 = extractExecutionToken(json2);

        final File log1 = new File(testDir, "execution-" + token1 + ".log");
        final File log2 = new File(testDir, "execution-" + token2 + ".log");
        final File defaultLog = new File(testDir, "execution.log");

        assertTrue(log1.exists(), "Scoped log must exist for dataset 1");
        assertTrue(log2.exists(), "Scoped log must exist for dataset 2");
        assertTrue(defaultLog.exists(), "default execution.log must exist");

        assertEquals("Execution log for Dataset 1", Files.readString(log1.toPath()));
        assertEquals("Execution log for Dataset 2", Files.readString(log2.toPath()));

        // Verify that dataset 2 JSON points to its own scoped execution log
        assertTrue(json2.exists());
        final JsonNode root = new ObjectMapper().readTree(json2);
        assertTrue(root.has("attachments"));
        final JsonNode attNode = root.get("attachments");
        boolean foundLog2 = false;
        for (final JsonNode att : attNode)
        {
            if ("execution.log".equals(att.path("name").asText()))
            {
                assertEquals("execution-" + token2 + ".log", att.path("path").asText(), "Dataset 2 must reference its own scoped execution log");
                foundLog2 = true;
            }
        }
        assertTrue(foundLog2, "execution.log attachment must be registered for dataset 2");
    }

    @Test
    public void testReconciliationWithoutStatusChangeFlushesUpdatedExecutionLog(@TempDir final Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-reconcile-flush");
        final String stateFailed = "{\"testName\":\"ReconcileTest · ds1\",\"testFile\":\"com.xceptance.ReconcileTest#execute\",\"status\":\"failed\",\"steps\":[]}";
        engine.setExecutionLogContent("Initial failure log without stacktrace");
        engine.pushState(stateFailed);

        final String runFolder = InteractiveConsoleEngine.getRunFolder();
        final File testDir = new File(customDir.toFile(), runFolder + "/ReconcileTest");
        final File logFile = new File(testDir, "execution.log");
        assertTrue(logFile.exists());
        assertEquals("Initial failure log without stacktrace", Files.readString(logFile.toPath()));

        // Now update executionLogContent with final stacktrace and reconcile without status change (still failed)
        engine.setExecutionLogContent("Final failure log with full exception stacktrace");
        engine.reconcileTestOutcome(false, new RuntimeException("Trailing assertion error"));

        assertEquals("Final failure log with full exception stacktrace", Files.readString(logFile.toPath()),
            "reconcileTestOutcome must flush updated executionLogContent to disk even when status does not flip");
    }

    @Test
    public void testMultiDatasetPlaybookIndexingIsolated(@TempDir final Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-playbooks");

        // Push state for Dataset 1
        final String stateDs1 = "{\"testName\":\"MyDatasetPlaybookTest · ds1\",\"testFile\":\"com.xceptance.MyDatasetPlaybookTest#execute\",\"datasetId\":\"ds1\",\"status\":\"passed\",\"playbookContent\":\"playbook: version 1\",\"steps\":[]}";
        engine.pushState(stateDs1);

        // Push state for Dataset 2
        final String stateDs2 = "{\"testName\":\"MyDatasetPlaybookTest · ds2\",\"testFile\":\"com.xceptance.MyDatasetPlaybookTest#execute\",\"datasetId\":\"ds2\",\"status\":\"passed\",\"playbookContent\":\"playbook: version 2\",\"steps\":[]}";
        engine.pushState(stateDs2);

        final String runFolder = InteractiveConsoleEngine.getRunFolder();
        final File testDir = new File(customDir.toFile(), runFolder + "/MyDatasetPlaybookTest");
        assertEquals(2, findExecutionJsonFiles(testDir).size(), "Both dataset execution JSONs must exist");
        final File json1 = findExecutionJsonContaining(testDir, "ds1");
        final File json2 = findExecutionJsonContaining(testDir, "ds2");
        final String token1 = extractExecutionToken(json1);
        final String token2 = extractExecutionToken(json2);

        final File pb1 = new File(testDir, "playbook-" + token1 + ".yaml");
        final File pb2 = new File(testDir, "playbook-" + token2 + ".yaml");
        final File defaultPb = new File(testDir, "playbook.yaml");

        assertTrue(pb1.exists(), "Scoped playbook must exist for dataset 1");
        assertTrue(pb2.exists(), "Scoped playbook must exist for dataset 2");
        assertTrue(defaultPb.exists(), "default playbook.yaml must exist");

        assertEquals("playbook: version 1", Files.readString(pb1.toPath()));
        assertEquals("playbook: version 2", Files.readString(pb2.toPath()));

        // Verify that dataset 2 JSON points to its own scoped playbook
        assertTrue(json2.exists());
        final JsonNode root = new ObjectMapper().readTree(json2);
        assertTrue(root.has("attachments"));
        final JsonNode attNode = root.get("attachments");
        boolean foundPb2 = false;
        for (final JsonNode att : attNode)
        {
            if ("playbook.yaml".equals(att.path("name").asText()))
            {
                assertEquals("playbook-" + token2 + ".yaml", att.path("path").asText(), "Dataset 2 must reference its own scoped playbook");
                foundPb2 = true;
            }
        }
        assertTrue(foundPb2, "playbook.yaml attachment must be registered for dataset 2");
    }

    @Test
    public void testReconcilePreservesCustomAttachmentsAfterThreadContextClearedAndHandlesNullVideoUrl(@TempDir final Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        Neodymium.addAttachment("custom-note.txt", "important context", "text/plain", false);

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-run-reconcile-att");
        final String stateJson = "{\"testName\":\"ReconcileAttTest · ds1\",\"testFile\":\"com.xceptance.ReconcileAttTest#execute\",\"status\":\"passed\",\"videoUrl\":null,\"steps\":[]}";
        engine.pushState(stateJson);

        // Simulate thread context cleared before reconciliation runs
        Neodymium.clearThreadContext();
        engine.reconcileTestOutcome(false, new RuntimeException("Post-test failure"));

        final String runFolder = InteractiveConsoleEngine.getRunFolder();
        final File json1 = findSingleExecutionJson(new File(customDir.toFile(), runFolder + "/ReconcileAttTest"));
        assertTrue(json1.exists());
        final JsonNode root = new ObjectMapper().readTree(json1);
        final JsonNode attNode = root.get("attachments");
        boolean foundCustom = false;
        for (final JsonNode att : attNode)
        {
            if ("custom-note.txt".equals(att.path("name").asText()))
            {
                foundCustom = true;
            }
        }
        assertTrue(foundCustom, "reconcileTestOutcome must preserve cached custom attachments even after thread context is cleared");
    }

    @Test
    public void testReconcileTestOutcomeTransitionsRunningStatus()
    {
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("run-reconcile-running");
        final String runningJson = "{\"testName\":\"RunningTest · ds1\",\"testFile\":\"com.xceptance.RunningTest#execute\",\"status\":\"running\",\"steps\":[]}";

        // When test succeeded in JUnit, status should transition to passed
        engine.pushState(runningJson);
        engine.reconcileTestOutcome(true, null);
        final JsonObject passedState = JsonParser.parseString(engine.getCurrentStateJson()).getAsJsonObject();
        assertEquals("passed", passedState.get("status").getAsString(), "Running status must transition to passed when testPassed is true");

        // When test failed in JUnit, status should transition to failed
        engine.pushState(runningJson);
        engine.reconcileTestOutcome(false, new RuntimeException("Assertion failure"));
        final JsonObject failedState = JsonParser.parseString(engine.getCurrentStateJson()).getAsJsonObject();
        assertEquals("failed", failedState.get("status").getAsString(), "Running status must transition to failed when testPassed is false");

        // When test has blank or empty status, it should transition to passed/failed as well
        final String blankJson = "{\"testName\":\"BlankStatusTest · ds1\",\"testFile\":\"com.xceptance.BlankStatusTest#execute\",\"status\":\"\",\"steps\":[]}";
        engine.pushState(blankJson);
        engine.reconcileTestOutcome(true, null);
        final JsonObject passedBlankState = JsonParser.parseString(engine.getCurrentStateJson()).getAsJsonObject();
        assertEquals("passed", passedBlankState.get("status").getAsString(), "Blank status must transition to passed when testPassed is true");

        engine.pushState(blankJson);
        engine.reconcileTestOutcome(false, new RuntimeException("Blank status failure"));
        final JsonObject failedBlankState = JsonParser.parseString(engine.getCurrentStateJson()).getAsJsonObject();
        assertEquals("failed", failedBlankState.get("status").getAsString(), "Blank status must transition to failed when testPassed is false");

        // When test has healed status but later fails in JUnit, it should transition to failed
        final String healedJson = "{\"testName\":\"HealedStatusTest · ds1\",\"testFile\":\"com.xceptance.HealedStatusTest#execute\",\"status\":\"healed\",\"steps\":[]}";
        engine.pushState(healedJson);
        engine.reconcileTestOutcome(false, new RuntimeException("Post-healing JUnit assertion failure"));
        final JsonObject failedHealedState = JsonParser.parseString(engine.getCurrentStateJson()).getAsJsonObject();
        assertEquals("failed", failedHealedState.get("status").getAsString(), "Healed status must transition to failed when testPassed is false");
    }

    /**
     * Verifies that {@link InteractiveStateBuilder} does not copy {@code llmCalls} from an earlier
     * core step (whose global index equals a later core step's block-local index due to preceding
     * {@code before} hooks) onto a subsequent zero-LLM replay step.
     */
    @Test
    public void testBuildStateJsonDoesNotDuplicateFallbackLlmCallsAcrossBlockIndices() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(null);

        final PlaybookStep before0 = new PlaybookStep();
        before0.setInstruction("Before 1");
        before0.setStatus(PlaybookStepStatus.SUCCESS);

        final PlaybookStep before1 = new PlaybookStep();
        before1.setInstruction("Before 2");
        before1.setStatus(PlaybookStepStatus.SUCCESS);

        final PlaybookStep step0Healed = new PlaybookStep();
        step0Healed.setInstruction("Type query into search field");
        step0Healed.setStatus(PlaybookStepStatus.HEALED);

        final PlaybookStep step1Replay = new PlaybookStep();
        step1Replay.setInstruction("Wait for suggestions");
        step1Replay.setStatus(PlaybookStepStatus.SUCCESS);

        final PlaybookStep step2Replay = new PlaybookStep();
        step2Replay.setInstruction("Click search button");
        step2Replay.setStatus(PlaybookStepStatus.SUCCESS);

        context.getTransientData().put("playbook.beforeSteps", List.of(before0, before1));
        context.getTransientData().put("playbook.steps", List.of(step0Healed, step1Replay, step2Replay));
        context.getTransientData().put("playbook.flatSteps", List.of(before0, before1, step0Healed, step1Replay, step2Replay));

        final TestExecutionReport report = new TestExecutionReport();
        final ReportStepEntry repBefore0 = new ReportStepEntry(0, "Before 1");
        repBefore0.setBlock("before");
        repBefore0.setStatus("SUCCESS");
        final ReportStepEntry repBefore1 = new ReportStepEntry(1, "Before 2");
        repBefore1.setBlock("before");
        repBefore1.setStatus("SUCCESS");

        final ReportStepEntry repStep0 = new ReportStepEntry(2, "Type query into search field");
        repStep0.setBlock("steps");
        repStep0.setStatus("HEALED");

        final ReportLlmCallEntry healedCall = new ReportLlmCallEntry();
        healedCall.setStepIndex(2);
        healedCall.setBlock("steps");
        healedCall.setCapability("TEXT");
        healedCall.setModelName("mock-healer-model");
        healedCall.setUserPrompt("Heal search selector");
        healedCall.setResponseContent("{\"selector\":\"#searchInput\"}");
        repStep0.addLlmCall(healedCall);

        final ReportStepEntry repStep1 = new ReportStepEntry(3, "Wait for suggestions");
        repStep1.setBlock("steps");
        repStep1.setStatus("SUCCESS");

        final ReportStepEntry repStep2 = new ReportStepEntry(4, "Click search button");
        repStep2.setBlock("steps");
        repStep2.setStatus("SUCCESS");

        report.addStep(repBefore0);
        report.addStep(repBefore1);
        report.addStep(repStep0);
        report.addStep(repStep1);
        report.addStep(repStep2);
        report.addLlmCall(healedCall);

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "test-run-no-dup-llm", 4, "passed", null, report);
        final JsonNode root = new ObjectMapper().readTree(stateJson);
        final JsonNode stepsBlock = root.path("blocks").path("steps");
        assertEquals(3, stepsBlock.size());

        assertEquals(1, stepsBlock.get(0).path("llmCalls").size(), "Healed step at globalIndex=2 must have its own LLM call");
        assertFalse(stepsBlock.get(2).has("llmCalls") && !stepsBlock.get(2).path("llmCalls").isEmpty(),
            "Subsequent replay step (blockIndex=2, globalIndex=4) must NOT inherit LLM calls from step at globalIndex=2");
    }

    @Test
    public void testPushStateWithDistinctRunIdsIsolatesRunFoldersAndPreservesEarlierRun(@TempDir final Path customDir) throws IOException
    {
        final Path logsDir = customDir.resolve("console-logs");
        final Path reportsDir = customDir.resolve("ai-reports");
        final Path storageDir = customDir.resolve("storage-runs");

        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", logsDir.toString());
        System.setProperty("neodymium.ai.report.disk.directory", reportsDir.toString());
        System.setProperty("neodymium.ai.storageRuns.directory", storageDir.toString());
        AiConfiguration.resetInstance();
        final String initialDefaultRunFolder = InteractiveConsoleEngine.getRunFolder();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("run_20261124_100001");
        final String runOneState = "{"
            + "\"runId\":\"run_20261124_100001\","
            + "\"testClass\":\"com.xceptance.WikipediaSearchTest\","
            + "\"testName\":\"WikipediaSearchTest :: search · ds1\","
            + "\"status\":\"healed\","
            + "\"llmCalls\":[{\"id\":\"heal-call-1\",\"model\":\"mock-healer\"}],"
            + "\"blocks\":{\"steps\":[{\"instruction\":\"Type query\",\"status\":\"healed\",\"llmCalls\":[{\"id\":\"heal-call-1\"}]}]}"
            + "}";
        final String runTwoState = "{"
            + "\"runId\":\"run_20261124_100002\","
            + "\"testClass\":\"com.xceptance.WikipediaSearchTest\","
            + "\"testName\":\"WikipediaSearchTest :: search · ds1\","
            + "\"status\":\"healed\","
            + "\"llmCalls\":[],"
            + "\"blocks\":{\"steps\":[{\"instruction\":\"Type query\",\"status\":\"healed\",\"llmCalls\":[]}]}"
            + "}";
        final String runThreeState = "{"
            + "\"runId\":\"run_20261124_100003\","
            + "\"testClass\":\"com.xceptance.WikipediaSearchTest\","
            + "\"testName\":\"WikipediaSearchTest :: search · ds1\","
            + "\"status\":\"passed\","
            + "\"llmCalls\":[],"
            + "\"blocks\":{\"steps\":[{\"instruction\":\"Type query\",\"status\":\"passed\",\"llmCalls\":[]}]}"
            + "}";

        engine.pushState(runOneState);
        engine.setRunId("run_20261124_100002");
        engine.pushState(runTwoState);
        engine.pushState(runThreeState);

        final List<Path> roots = List.of(logsDir, reportsDir, storageDir);
        for (final Path root : roots)
        {
            final Path runOneFile = findSingleExecutionJson(root.resolve("run_20261124_100001/WikipediaSearchTest").toFile()).toPath();
            final Path runTwoFile = findSingleExecutionJson(root.resolve("run_20261124_100002/WikipediaSearchTest").toFile()).toPath();
            final Path runThreeFile = findSingleExecutionJson(root.resolve("run_20261124_100003/WikipediaSearchTest").toFile()).toPath();
            assertTrue(Files.exists(runOneFile), "First run execution JSON must exist under " + root);
            assertTrue(Files.exists(runTwoFile), "Second run execution JSON must exist under " + root);
            assertTrue(Files.exists(runThreeFile), "Third run execution JSON must exist under " + root);

            final String runOneJson = Files.readString(runOneFile);
            final String runTwoJson = Files.readString(runTwoFile);
            final String runThreeJson = Files.readString(runThreeFile);
            assertTrue(runOneJson.contains("\"runId\":\"run_20261124_100001\""), "First run JSON must keep its own runId");
            assertTrue(runOneJson.contains("heal-call-1"), "First run LLM call must not be overwritten by later runs");
            assertFalse(runOneJson.contains("run_20261124_100002"), "First run JSON must not contain second runId");

            assertTrue(runTwoJson.contains("\"runId\":\"run_20261124_100002\""), "Second run JSON must keep its own runId");
            assertFalse(runTwoJson.contains("heal-call-1"), "Second run JSON must not contain first run LLM call");
            assertFalse(runTwoJson.contains("run_20261124_100003"), "Second run JSON must not be overwritten by third payload runId");

            assertTrue(runThreeJson.contains("\"runId\":\"run_20261124_100003\""), "Third run JSON must honor payload runId even without setRunId");
            assertFalse(runThreeJson.contains("heal-call-1"), "Third run JSON must not contain first run LLM call");
            assertFalse(Files.exists(root.resolve(initialDefaultRunFolder)),
                "Initial default JVM run folder must not be used when payload provides runId");
        }
    }

    @Test
    public void testRunLifecycleMarksRunActiveBetweenTestsUntilMarkRunFinished(@TempDir final Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final String runId = "run_from_console_lifecycle_test";
        try
        {
            final InteractiveConsoleEngine engine1 = new InteractiveConsoleEngine(runId);
            InteractiveConsoleEngine.markRunActive(runId, engine1);
            assertTrue(InteractiveConsoleEngine.isJUnitRunActive(runId), "Run should be marked active after registration");

            final String test1Passed = "{\"runId\":\"" + runId + "\",\"testName\":\"MultiDatasetTest · ds1\",\"testFile\":\"com.xceptance.MultiDatasetTest#execute\",\"datasetId\":\"ds1\",\"status\":\"passed\",\"steps\":[]}";
            engine1.pushState(test1Passed);

            final File multiClassDir = new File(customDir.toFile(), runId + "/MultiDatasetTest");
            final File exec1File = findSingleExecutionJson(multiClassDir);
            assertTrue(exec1File.exists(), "Execution 1 JSON should exist");
            final JsonNode exec1Node = new ObjectMapper().readTree(exec1File);
            assertEquals("passed", exec1Node.path("status").asText());
            assertTrue(exec1Node.path("runActive").asBoolean(false), "runActive must remain true after Test 1 completes during active JUnit run");

            // Simulate Test 2 starting; until Test 2 pushes state, engine1's state must not be overwritten by empty engine2
            final InteractiveConsoleEngine engine2 = new InteractiveConsoleEngine(runId);
            InteractiveConsoleEngine.markRunActive(runId, engine2);

            final String test2Passed = "{\"runId\":\"" + runId + "\",\"testName\":\"MultiDatasetTest · ds2\",\"testFile\":\"com.xceptance.MultiDatasetTest#execute\",\"datasetId\":\"ds2\",\"status\":\"passed\",\"steps\":[]}";
            engine2.pushState(test2Passed);

            assertEquals(2, findExecutionJsonFiles(multiClassDir).size(), "Both dataset execution JSONs must exist");
            final File exec2File = findExecutionJsonContaining(multiClassDir, "ds2");
            assertTrue(exec2File.exists(), "Execution 2 JSON should exist");
            final JsonNode exec2Node = new ObjectMapper().readTree(exec2File);
            assertEquals("passed", exec2Node.path("status").asText());
            assertTrue(exec2Node.path("runActive").asBoolean(false), "runActive must remain true until JUnit run finishes");

            InteractiveConsoleEngine.markRunFinished(runId);
            assertFalse(InteractiveConsoleEngine.isJUnitRunActive(runId), "Run should no longer be marked active after markRunFinished");

            final JsonNode finishedExec2Node = new ObjectMapper().readTree(exec2File);
            assertTrue(finishedExec2Node.has("runActive"), "Execution 2 JSON must contain runActive flag");
            assertFalse(finishedExec2Node.get("runActive").asBoolean(true), "runActive must become false once markRunFinished runs");
        }
        finally
        {
            InteractiveConsoleEngine.markRunFinished(runId);
        }
    }

    @Test
    public void testPushStateWithExplicitRunActiveFalsePreservesFalseWhileJUnitRunActive(@TempDir final Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final String runId = "run_explicit_inactive_test";
        try
        {
            final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(runId);
            InteractiveConsoleEngine.markRunActive(runId, engine);
            assertTrue(InteractiveConsoleEngine.isJUnitRunActive(runId));

            final String explicitInactivePayload = "{\"runId\":\"" + runId + "\",\"testName\":\"ExplicitInactiveTest\",\"testFile\":\"com.xceptance.ExplicitInactiveTest#run\",\"status\":\"skipped\",\"runActive\":false,\"steps\":[]}";
            engine.pushState(explicitInactivePayload);

            final File exec1File = findSingleExecutionJson(new File(customDir.toFile(), runId + "/ExplicitInactiveTest"));
            assertTrue(exec1File.exists(), "Execution JSON should exist");
            final JsonNode exec1Node = new ObjectMapper().readTree(exec1File);
            assertEquals("skipped", exec1Node.path("status").asText());
            assertTrue(exec1Node.has("runActive"), "runActive property should be present");
            assertFalse(exec1Node.get("runActive").asBoolean(true), "Explicit runActive=false must not be overwritten back to true");
        }
        finally
        {
            InteractiveConsoleEngine.markRunFinished(runId);
        }
    }

    @Test
    public void testBuildStateJsonFailedAndRunningStepsWithHealedActionsDoNotOverwriteStatus() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(null);

        final PlaybookStep failedStep = new PlaybookStep();
        failedStep.setInstruction("Type search query and click broken submit");
        failedStep.setStatus(PlaybookStepStatus.FAILED);
        failedStep.setFailed(true);
        failedStep.setFailureReason("Submit button not found");

        final PlaybookStep runningStep = new PlaybookStep();
        runningStep.setInstruction("Composite step in progress");
        runningStep.setStatus(PlaybookStepStatus.RUNNING);

        context.getTransientData().put("playbook.steps", List.of(failedStep, runningStep));
        context.getTransientData().put("playbook.flatSteps", List.of(failedStep, runningStep));

        final TestExecutionReport report = new TestExecutionReport();

        final ReportStepEntry repFailed = new ReportStepEntry(0, failedStep.getInstruction());
        repFailed.setBlock("steps");
        repFailed.setStatus("FAILED");
        repFailed.setFailureReason("Submit button not found");
        final ReportActionEntry healedFirstAction = new ReportActionEntry(
            "FILL", "#oldSearch", "test", "Type query", "Healed input", true);
        healedFirstAction.setHealed(true);
        healedFirstAction.setResolvedTarget("#newSearch");
        final ReportActionEntry failedSecondAction = new ReportActionEntry(
            "CLICK", "#missingSubmit", "", "Click submit", "Failed click", false);
        repFailed.addAction(healedFirstAction);
        repFailed.addAction(failedSecondAction);

        final ReportStepEntry repRunning = new ReportStepEntry(1, runningStep.getInstruction());
        repRunning.setBlock("steps");
        repRunning.setStatus("RUNNING");
        final ReportActionEntry runningHealedSubAction = new ReportActionEntry(
            "CLICK", "#oldTab", "", "Click tab", "Healed sub-step", true);
        runningHealedSubAction.setHealed(true);
        repRunning.addAction(runningHealedSubAction);
        final ReportStepEntry repSubHealed = new ReportStepEntry(0, "Switch tab");
        repSubHealed.setStatus("HEALED");
        final ReportStepEntry repSubRunning = new ReportStepEntry(1, "Wait for panel");
        repSubRunning.setStatus("RUNNING");
        repRunning.addSubStep(repSubHealed);
        repRunning.addSubStep(repSubRunning);

        report.addStep(repFailed);
        report.addStep(repRunning);

        final String stateJson = InteractiveStateBuilder.buildStateJson(
            null,
            context,
            "run_status_test",
            1,
            "running",
            null,
            report);

        final JsonObject root = JsonParser.parseString(stateJson).getAsJsonObject();
        final JsonArray serializedSteps = root.getAsJsonObject("blocks").getAsJsonArray("steps");
        assertEquals(2, serializedSteps.size());

        final JsonObject serializedFailed = serializedSteps.get(0).getAsJsonObject();
        assertEquals("failed", serializedFailed.get("status").getAsString(),
            "FAILED step with an earlier healed action must remain status='failed'");
        assertFalse(serializedFailed.has("healed") && serializedFailed.get("healed").getAsBoolean(),
            "FAILED step must not be flagged healed=true");

        final JsonObject serializedRunning = serializedSteps.get(1).getAsJsonObject();
        assertEquals("running", serializedRunning.get("status").getAsString(),
            "RUNNING step with an earlier healed action/sub-step must remain status='running'");
        assertFalse(serializedRunning.has("healed") && serializedRunning.get("healed").getAsBoolean(),
            "RUNNING step must not prematurely be flagged healed=true");
    }

    @Test
    public void testNormalizeRunFolderSanitizesPathTraversalAndSeparators()
    {
        InteractiveConsoleEngine.setRunFolder("run_fallback_safe");
        final String fallback = InteractiveConsoleEngine.getRunFolder();

        final String traversal = InteractiveConsoleEngine.normalizeRunFolder("../evil");
        assertFalse(traversal.contains(".."), "Traversal '..' must be stripped/sanitized");
        assertFalse(traversal.contains("/"), "Path separator '/' must be sanitized");
        assertFalse(traversal.contains("\\"), "Path separator '\\\\' must be sanitized");
        assertTrue(traversal.startsWith("run_"), "Sanitized run folder must keep canonical prefix: " + traversal);

        assertEquals("run_a_b_c", InteractiveConsoleEngine.normalizeRunFolder("run_a/b\\c"));
        assertEquals("run_20261125_120000", InteractiveConsoleEngine.normalizeRunFolder("run_20261125_120000"));
        assertEquals(fallback, InteractiveConsoleEngine.normalizeRunFolder(".."));
        assertEquals(fallback, InteractiveConsoleEngine.normalizeRunFolder("///"));
        assertEquals(fallback, InteractiveConsoleEngine.normalizeRunFolder("..."));
    }

    @Test
    public void testPushStateHandlesNonPrimitiveRunIdAndScopesExecutionIndexesConsistently(@TempDir final Path customDir) throws IOException
    {
        final Path logsDir = customDir.resolve("console-logs");
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", logsDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final String activeRunFolder = "run_20261125_123000";
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(activeRunFolder);

        // 1. Non-primitive runId object must not throw UnsupportedOperationException
        final String nonPrimitivePayload = "{"
            + "\"runId\":{\"nested\":\"object\"},"
            + "\"testClass\":\"com.xceptance.ConsistentIndexTest\","
            + "\"testName\":\"ConsistentIndexTest :: ds0\","
            + "\"status\":\"passed\","
            + "\"steps\":[]"
            + "}";
        engine.pushState(nonPrimitivePayload);

        // 2. Payload without runId uses engine's effective runFolder and gets index 2 (after ds0 above)
        final String withoutRunId = "{"
            + "\"testClass\":\"com.xceptance.ConsistentIndexTest\","
            + "\"testName\":\"ConsistentIndexTest :: ds1\","
            + "\"status\":\"passed\","
            + "\"steps\":[]"
            + "}";
        engine.pushState(withoutRunId);

        // 3. Payload with explicit matching runId shares the exact same index namespace -> index 3
        final String withExplicitRunId = "{"
            + "\"runId\":\"" + activeRunFolder + "\","
            + "\"testClass\":\"com.xceptance.ConsistentIndexTest\","
            + "\"testName\":\"ConsistentIndexTest :: ds2\","
            + "\"status\":\"passed\","
            + "\"steps\":[]"
            + "}";
        engine.pushState(withExplicitRunId);

        final File consistentDir = logsDir.resolve(activeRunFolder + "/ConsistentIndexTest").toFile();
        assertEquals(3, findExecutionJsonFiles(consistentDir).size(), "All three consistent-index executions must exist");
        assertTrue(extractExecutionToken(findExecutionJsonContaining(consistentDir, "ds0")).contains("-1-"),
            "Non-primitive runId must fall back safely and get index 1");
        assertTrue(extractExecutionToken(findExecutionJsonContaining(consistentDir, "ds1")).contains("-2-"),
            "Payload without runId must increment within runFolder namespace to index 2");
        assertTrue(extractExecutionToken(findExecutionJsonContaining(consistentDir, "ds2")).contains("-3-"),
            "Payload with matching runId must share runFolder index namespace and get index 3");
    }

    @Test
    public void testBuildStateJsonSerializesExecutionThreadName() throws InterruptedException
    {
        final AtomicReference<ExecutionContext> contextRef = new AtomicReference<>();
        final Thread worker = new Thread(() -> contextRef.set(new ExecutionContext(null)), "neo-worker-7");
        worker.start();
        worker.join();

        final ExecutionContext workerContext = contextRef.get();
        assertEquals("neo-worker-7", workerContext.getThreadName());

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, workerContext, "test-run-thread", 0, "running");
        final JsonObject root = JsonParser.parseString(stateJson).getAsJsonObject();
        assertTrue(root.has("threadName"), "State JSON should serialize threadName");
        assertEquals("neo-worker-7", root.get("threadName").getAsString(),
            "threadName should reflect the context's initializing execution thread rather than the caller thread");

        final String fallbackJson = InteractiveStateBuilder.buildStateJson(null, null, "test-run-thread-null", 0, "running");
        final JsonObject fallbackRoot = JsonParser.parseString(fallbackJson).getAsJsonObject();
        assertEquals(Thread.currentThread().getName(), fallbackRoot.get("threadName").getAsString(),
            "When context is null, threadName should fall back to current thread name");
    }

    @Test
    public void testResolveRunFolderUsesCiEnvironmentAndFallbackPrecedence()
    {
        final Map<String, String> props = new LinkedHashMap<>();
        final Map<String, String> env = new LinkedHashMap<>();

        // 1. Local timestamp fallback when neither properties nor CI env vars exist
        assertEquals(
            "run_20261210_120000",
            InteractiveConsoleEngine.resolveRunFolder(props::get, env::get, () -> "run_20261210_120000")
        );

        // 2. Maven session defaultRunId takes priority over timestamp fallback, but ignores uninterpolated placeholders
        props.put("neodymium.defaultRunId", "run_${maven.build.timestamp}");
        assertEquals(
            "run_20261210_120000",
            InteractiveConsoleEngine.resolveRunFolder(props::get, env::get, () -> "run_20261210_120000")
        );
        props.put("neodymium.defaultRunId", "run_20261210_120500");
        assertEquals(
            "run_20261210_120500",
            InteractiveConsoleEngine.resolveRunFolder(props::get, env::get, () -> "run_20261210_120000")
        );

        // 3. BUILD_NUMBER overrides neodymium.defaultRunId
        env.put("BUILD_NUMBER", "42");
        assertEquals(
            "run_build_42",
            InteractiveConsoleEngine.resolveRunFolder(props::get, env::get, () -> "run_20261210_120000")
        );

        // 4. CI_PIPELINE_ID overrides BUILD_NUMBER
        env.put("CI_PIPELINE_ID", "98765");
        assertEquals(
            "run_gl_98765",
            InteractiveConsoleEngine.resolveRunFolder(props::get, env::get, () -> "run_20261210_120000")
        );

        // 5. GITHUB_RUN_ID alone and with GITHUB_RUN_ATTEMPT overrides CI_PIPELINE_ID
        env.put("GITHUB_RUN_ID", "123456");
        assertEquals(
            "run_gh_123456",
            InteractiveConsoleEngine.resolveRunFolder(props::get, env::get, () -> "run_20261210_120000")
        );
        env.put("GITHUB_RUN_ATTEMPT", "2");
        assertEquals(
            "run_gh_123456_2",
            InteractiveConsoleEngine.resolveRunFolder(props::get, env::get, () -> "run_20261210_120000")
        );

        // 6. Explicit property precedence: neodymium.runId > neodymium.managerRunId > aura.runId > CI env vars
        props.put("aura.runId", "aura-explicit-1");
        assertEquals(
            "run_aura-explicit-1",
            InteractiveConsoleEngine.resolveRunFolder(props::get, env::get, () -> "run_20261210_120000")
        );
        props.put("neodymium.managerRunId", "manager-explicit-2");
        assertEquals(
            "run_manager-explicit-2",
            InteractiveConsoleEngine.resolveRunFolder(props::get, env::get, () -> "run_20261210_120000")
        );
        props.put("neodymium.runId", "explicit-override-3");
        assertEquals(
            "run_explicit-override-3",
            InteractiveConsoleEngine.resolveRunFolder(props::get, env::get, () -> "run_20261210_120000")
        );

        // 7. Blank, punctuation-only, or uninterpolated explicit properties fall through cleanly
        props.put("neodymium.runId", "   ");
        props.put("neodymium.managerRunId", "...");
        props.put("aura.runId", "${neodymium.runId}");
        assertEquals(
            "run_gh_123456_2",
            InteractiveConsoleEngine.resolveRunFolder(props::get, env::get, () -> "run_20261210_120000")
        );

        // 8. Overly long CI run IDs are capped at <= 80 chars and remain deterministic
        env.put("GITHUB_RUN_ID", "very-long-github-run-identifier-segment-" + "x".repeat(80));
        final String capped1 = InteractiveConsoleEngine.resolveRunFolder(Map.<String, String>of()::get, env::get, () -> "run_fallback");
        final String capped2 = InteractiveConsoleEngine.resolveRunFolder(Map.<String, String>of()::get, env::get, () -> "run_fallback");
        assertTrue(capped1.length() <= 80, "Derived run ID must fit TestRunEntity id column (<= 80): " + capped1.length());
        assertTrue(capped1.startsWith("run_gh_"), "Capped run ID must preserve run_gh_ prefix: " + capped1);
        assertEquals(capped1, capped2, "Capped CI run ID must be deterministic across forks");

        // 9. getRunFolder/normalizeRunFolder do not recurse when neodymium.runId contains only punctuation
        final String origRunId = System.getProperty("neodymium.runId");
        try
        {
            InteractiveConsoleEngine.setRunFolder("run_safe_anchor");
            System.setProperty("neodymium.runId", "...");
            assertEquals("run_safe_anchor", InteractiveConsoleEngine.getRunFolder());
            assertEquals("run_safe_anchor", InteractiveConsoleEngine.normalizeRunFolder("///"));
        }
        finally
        {
            if (origRunId != null)
            {
                System.setProperty("neodymium.runId", origRunId);
            }
            else
            {
                System.clearProperty("neodymium.runId");
            }
        }
    }

    @Test
    public void testResolveRunFolderAndForkNumberAutoDetectSurefireSession()
    {
        final String cmd1 = "/repo/target/surefire/surefirebooter-20261210141444024_6.jar "
            + "/repo/target/surefire 2026-12-10T14-14-39_893-jvmRun1 surefire-20261210141444024_4tmp";
        final String cmd2 = "/repo/target/surefire/surefirebooter-20261210141447111_8.jar "
            + "/repo/target/surefire 2026-12-10T14-14-39_893-jvmRun2 surefire-20261210141447111_9tmp";

        final Map<String, String> fork1Props = new LinkedHashMap<>();
        fork1Props.put("sun.java.command", cmd1);
        final Map<String, String> fork2Props = new LinkedHashMap<>();
        fork2Props.put("sun.java.command", cmd2);
        final Map<String, String> emptyEnv = Map.of();

        // 1. Forks lacking neodymium.runId, CI env vars, and neodymium.defaultRunId share the Surefire session timestamp
        assertEquals(
            "run_20261210_141439",
            InteractiveConsoleEngine.resolveRunFolder(fork1Props::get, emptyEnv::get, () -> "run_20261210_999999")
        );
        assertEquals(
            "run_20261210_141439",
            InteractiveConsoleEngine.resolveRunFolder(fork2Props::get, emptyEnv::get, () -> "run_20261210_888888")
        );

        // 2. neodymium.defaultRunId, CI env vars, and explicit neodymium.runId take precedence over Surefire session timestamp
        fork1Props.put("neodymium.defaultRunId", "run_default_999");
        assertEquals(
            "run_default_999",
            InteractiveConsoleEngine.resolveRunFolder(fork1Props::get, emptyEnv::get, () -> "run_fallback")
        );

        final Map<String, String> ciEnv = Map.of("GITHUB_RUN_ID", "777888");
        assertEquals(
            "run_gh_777888",
            InteractiveConsoleEngine.resolveRunFolder(fork1Props::get, ciEnv::get, () -> "run_fallback")
        );

        fork1Props.put("neodymium.runId", "explicit_override_42");
        assertEquals(
            "run_explicit_override_42",
            InteractiveConsoleEngine.resolveRunFolder(fork1Props::get, ciEnv::get, () -> "run_fallback")
        );

        // 3. Fork number extraction falls back to -jvmRunN when surefire.forkNumber is unset
        assertEquals("1", InteractiveConsoleEngine.extractSurefireForkNumber(null, cmd1));
        assertEquals("2", InteractiveConsoleEngine.extractSurefireForkNumber(null, cmd2));
        assertEquals("3", InteractiveConsoleEngine.extractSurefireForkNumber("3", cmd1));

        // 4. resolveExplicitRunFolder honors precedence and ignores blank/punctuation/placeholder values
        final Map<String, String> explicitProps = new LinkedHashMap<>();
        explicitProps.put("aura.runId", "aura_only");
        assertEquals("run_aura_only", InteractiveConsoleEngine.resolveExplicitRunFolder(explicitProps::get));
        explicitProps.put("neodymium.managerRunId", "mgr_first");
        assertEquals("run_mgr_first", InteractiveConsoleEngine.resolveExplicitRunFolder(explicitProps::get));
        explicitProps.put("neodymium.runId", "cli_wins");
        assertEquals("run_cli_wins", InteractiveConsoleEngine.resolveExplicitRunFolder(explicitProps::get));

        explicitProps.put("neodymium.runId", "   ");
        explicitProps.put("neodymium.managerRunId", "...");
        explicitProps.put("aura.runId", "${neodymium.runId}");
        assertNull(InteractiveConsoleEngine.resolveExplicitRunFolder(explicitProps::get));
    }

    @Test
    public void testSimulatedMultiForkWritesCollisionFreeArtifactsAndAttachesOwnVideo(@TempDir final Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final String sharedRunId = "run_shared_sim_forks";
        final ObjectMapper mapper = new ObjectMapper();
        try
        {
            // Simulated Fork 1
            InteractiveConsoleEngine.setProcessTagForTests("f1-p1001_aaaa");
            InteractiveConsoleEngine.resetExecutionIndexes();
            final InteractiveConsoleEngine fork1 = new InteractiveConsoleEngine(sharedRunId);
            fork1.setExecutionLogContent("fork1-log");
            fork1.pushState(
                "{\"runId\":\"" + sharedRunId + "\",\"testClass\":\"com.xceptance.SharedForkTest\","
                    + "\"testName\":\"SharedForkTest :: ds1\",\"datasetId\":\"ds1\",\"status\":\"passed\","
                    + "\"playbookContent\":\"steps: [fork1]\",\"steps\":[]}"
            );
            final File videoSrc1 = new File(tempResultsDir, "fork1-rec.mp4");
            Files.writeString(videoSrc1.toPath(), "fork1-video-bytes");
            InteractiveConsoleEngine.attachVideoToLatestExecutionLog(videoSrc1, "SharedForkTest");

            // Simulated Fork 2 running concurrently on the same test class with different dataset
            InteractiveConsoleEngine.setProcessTagForTests("f2-p1002_bbbb");
            InteractiveConsoleEngine.resetExecutionIndexes();
            final InteractiveConsoleEngine fork2 = new InteractiveConsoleEngine(sharedRunId);
            fork2.setExecutionLogContent("fork2-log");
            fork2.pushState(
                "{\"runId\":\"" + sharedRunId + "\",\"testClass\":\"com.xceptance.SharedForkTest\","
                    + "\"testName\":\"SharedForkTest :: ds2\",\"datasetId\":\"ds2\",\"status\":\"passed\","
                    + "\"playbookContent\":\"steps: [fork2]\",\"steps\":[]}"
            );
            final File videoSrc2 = new File(tempResultsDir, "fork2-rec.mp4");
            Files.writeString(videoSrc2.toPath(), "fork2-video-bytes");
            InteractiveConsoleEngine.attachVideoToLatestExecutionLog(videoSrc2, "SharedForkTest");

            final File classDir = new File(customDir.toFile(), sharedRunId + "/SharedForkTest");
            final List<File> jsonFiles = findExecutionJsonFiles(classDir);
            assertEquals(2, jsonFiles.size(), "Both forks must preserve their own console-execution JSON files");

            final File json1 = findExecutionJsonContaining(classDir, "ds1");
            final File json2 = findExecutionJsonContaining(classDir, "ds2");
            final String token1 = extractExecutionToken(json1);
            final String token2 = extractExecutionToken(json2);
            assertTrue(token1.startsWith("f1-p1001_aaaa-1-"), "Fork 1 token mismatch: " + token1);
            assertTrue(token2.startsWith("f2-p1002_bbbb-1-"), "Fork 2 token mismatch: " + token2);

            assertEquals("fork1-log", Files.readString(new File(classDir, "execution-" + token1 + ".log").toPath()));
            assertEquals("fork2-log", Files.readString(new File(classDir, "execution-" + token2 + ".log").toPath()));
            assertEquals("steps: [fork1]", Files.readString(new File(classDir, "playbook-" + token1 + ".yaml").toPath()));
            assertEquals("steps: [fork2]", Files.readString(new File(classDir, "playbook-" + token2 + ".yaml").toPath()));
            assertEquals("fork1-video-bytes", Files.readString(new File(classDir, "video-" + token1 + ".mp4").toPath()));
            assertEquals("fork2-video-bytes", Files.readString(new File(classDir, "video-" + token2 + ".mp4").toPath()));

            final JsonNode node1 = mapper.readTree(json1);
            final JsonNode node2 = mapper.readTree(json2);
            assertEquals("video-" + token1 + ".mp4", node1.path("videoUrl").asText());
            assertEquals("video-" + token2 + ".mp4", node2.path("videoUrl").asText());
        }
        finally
        {
            InteractiveConsoleEngine.setProcessTagForTests(null);
        }
    }

    @Test
    public void testRealMultiJvmForksWriteCollisionFreeArtifacts(@TempDir final Path sharedRoot) throws Exception
    {
        final String runId = "run_real_fork_test";
        final Path allureDir = sharedRoot.resolve("allure");
        final Path logsDir = sharedRoot.resolve("console-logs");
        final Path reportsDir = sharedRoot.resolve("ai-reports");
        final Path runsDir = sharedRoot.resolve("storage-runs");

        final String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        final String classpath = System.getProperty("java.class.path");

        final Process p1 = new ProcessBuilder(
            javaBin,
            "-cp", classpath,
            "-Dneodymium.runId=" + runId,
            "-Dsurefire.forkNumber=1",
            "-Dallure.results.directory=" + allureDir,
            "-Dneodymium.ai.consoleExecutionLogs=true",
            "-Dneodymium.ai.consoleExecutionLogs.directory=" + logsDir,
            "-Dneodymium.ai.report.disk.directory=" + reportsDir,
            "-Dneodymium.ai.storageRuns.directory=" + runsDir,
            MultiForkArtifactWorker.class.getName(),
            runId,
            "ds1"
        ).redirectErrorStream(true).start();

        final Process p2 = new ProcessBuilder(
            javaBin,
            "-cp", classpath,
            "-Dneodymium.runId=" + runId,
            "-Dsurefire.forkNumber=2",
            "-Dallure.results.directory=" + allureDir,
            "-Dneodymium.ai.consoleExecutionLogs=true",
            "-Dneodymium.ai.consoleExecutionLogs.directory=" + logsDir,
            "-Dneodymium.ai.report.disk.directory=" + reportsDir,
            "-Dneodymium.ai.storageRuns.directory=" + runsDir,
            MultiForkArtifactWorker.class.getName(),
            runId,
            "ds2"
        ).redirectErrorStream(true).start();

        try
        {
            assertTrue(p1.waitFor(30, TimeUnit.SECONDS), "Fork 1 child JVM timed out");
            assertTrue(p2.waitFor(30, TimeUnit.SECONDS), "Fork 2 child JVM timed out");
            final String out1 = new String(p1.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            final String out2 = new String(p2.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(0, p1.exitValue(), "Fork 1 failed: " + out1);
            assertEquals(0, p2.exitValue(), "Fork 2 failed: " + out2);
        }
        finally
        {
            p1.destroyForcibly();
            p2.destroyForcibly();
        }

        final ObjectMapper mapper = new ObjectMapper();
        for (final Path root : List.of(logsDir, reportsDir, runsDir))
        {
            final File classDir = root.resolve(runId).resolve("RealMultiForkTest").toFile();
            assertEquals(2, findExecutionJsonFiles(classDir).size(), "Both child JVM forks must coexist in " + classDir);

            final File json1 = findExecutionJsonContaining(classDir, "ds1");
            final File json2 = findExecutionJsonContaining(classDir, "ds2");
            final String token1 = extractExecutionToken(json1);
            final String token2 = extractExecutionToken(json2);
            assertTrue(token1.startsWith("f1-p"), "Fork 1 token must start with f1-p: " + token1);
            assertTrue(token2.startsWith("f2-p"), "Fork 2 token must start with f2-p: " + token2);

            assertEquals("worker-log-ds1", Files.readString(new File(classDir, "execution-" + token1 + ".log").toPath()));
            assertEquals("worker-log-ds2", Files.readString(new File(classDir, "execution-" + token2 + ".log").toPath()));
            assertEquals("steps: [ds1]", Files.readString(new File(classDir, "playbook-" + token1 + ".yaml").toPath()));
            assertEquals("steps: [ds2]", Files.readString(new File(classDir, "playbook-" + token2 + ".yaml").toPath()));
            assertEquals("video-bytes-ds1", Files.readString(new File(classDir, "video-" + token1 + ".mp4").toPath()));
            assertEquals("video-bytes-ds2", Files.readString(new File(classDir, "video-" + token2 + ".mp4").toPath()));

            assertEquals("video-" + token1 + ".mp4", mapper.readTree(json1).path("videoUrl").asText());
            assertEquals("video-" + token2 + ".mp4", mapper.readTree(json2).path("videoUrl").asText());
        }
        assertEquals(2, findExecutionJsonFiles(allureDir.toFile()).size(), "Flat allure dir must retain both fork executions");
    }

    @Test
    public void testExtractExecutionKeyDistinguishesTestMethodAndRootDirDoesNotCollideAcrossClasses(@TempDir final Path customDir) throws IOException
    {
        System.setProperty("neodymium.ai.consoleExecutionLogs", "true");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", customDir.toAbsolutePath().toString());
        AiConfiguration.resetInstance();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("run_method_root_isolation");
        engine.pushState("{\"testClass\":\"com.xceptance.ClassAlpha\",\"testMethod\":\"methodOne\",\"status\":\"passed\",\"steps\":[]}");
        engine.pushState("{\"testClass\":\"com.xceptance.ClassAlpha\",\"testMethod\":\"methodTwo\",\"status\":\"passed\",\"steps\":[]}");
        engine.pushState("{\"testClass\":\"com.xceptance.ClassBeta\",\"testMethod\":\"methodOne\",\"status\":\"passed\",\"steps\":[]}");

        final File alphaDir = new File(customDir.toFile(), "run_method_root_isolation/ClassAlpha");
        assertEquals(2, findExecutionJsonFiles(alphaDir).size(), "Distinct testMethod values must produce distinct execution files");
        assertEquals(3, findExecutionJsonFiles(tempResultsDir).size(), "Flat allure.results.directory must not collide across classes or methods");
    }

    @Test
    public void testInteractiveStateBuilderSerializesVerificationResultsStatsAndMergedWarnings() throws Exception
    {
        final ExecutionContext context = new ExecutionContext(new SessionData());

        final PlaybookStep passedVerifiedStep = new PlaybookStep("Click add to cart");
        passedVerifiedStep.setLineNumber(10);
        passedVerifiedStep.setStatus(PlaybookStepStatus.SUCCESS);
        final VerificationResult passedVr = new VerificationResult(
            new VerificationResult.Rubrics(
                new VerificationResult.RubricItem("Cart button clicked", "PASS"),
                new VerificationResult.RubricItem("Cart count increased", "PASS"),
                new VerificationResult.RubricItem("No page error", "PASS")
            ),
            new VerificationResult.OverallVerdict(true, "Item added to cart successfully")
        );
        passedVerifiedStep.setVerificationResult(passedVr);

        final PlaybookStep softFailedVerifStep = new PlaybookStep("Verify checkout summary");
        softFailedVerifStep.setLineNumber(11);
        softFailedVerifStep.setStatus(PlaybookStepStatus.SUCCESS);
        final VerificationResult softFailedVr = new VerificationResult(
            new VerificationResult.Rubrics(
                new VerificationResult.RubricItem("Summary total did not match", "FAIL"),
                new VerificationResult.RubricItem("Badge updated partially", "PASS"),
                new VerificationResult.RubricItem("Warning banner visible", "FAIL")
            ),
            new VerificationResult.OverallVerdict(false, "Subtotal did not update after discount")
        );
        softFailedVerifStep.setVerificationResult(softFailedVr);

        final PlaybookStep stalePassFailedStep = new PlaybookStep("Failing replay step with stale pass");
        stalePassFailedStep.setLineNumber(12);
        stalePassFailedStep.setStatus(PlaybookStepStatus.FAILED);
        stalePassFailedStep.setFailed(true);
        stalePassFailedStep.setVerificationResult(new VerificationResult(true, "Stale passing verdict"));

        final PlaybookStep hardFailVerifStep = new PlaybookStep("Hard fail verification step");
        hardFailVerifStep.setLineNumber(13);
        hardFailVerifStep.setStatus(PlaybookStepStatus.FAILED);
        hardFailVerifStep.setFailed(true);
        hardFailVerifStep.setVerificationResult(new VerificationResult(false, "Hard verification failure"));

        final PlaybookStep compositeStep = new PlaybookStep("Composite step");
        compositeStep.setLineNumber(14);
        compositeStep.setStatus(PlaybookStepStatus.SUCCESS);
        final PlaybookStep subStep = new PlaybookStep("Sub-step with verification");
        subStep.setLineNumber(15);
        subStep.setStatus(PlaybookStepStatus.SUCCESS);
        subStep.setParent(compositeStep);
        subStep.setVerificationResult(passedVr);
        compositeStep.setSubSteps(List.of(subStep));

        context.getTransientData().put(
            "playbook.steps",
            List.of(passedVerifiedStep, softFailedVerifStep, stalePassFailedStep, hardFailVerifStep, compositeStep)
        );

        final StepStats verifStats = new StepStats("Verify checkout summary", System.currentTimeMillis());
        verifStats.addStandardCall(100, 20, 10);
        verifStats.addVerificationCall(250, 45, 30);
        final Map<PlaybookStep, StepStats> stepStatsMap = new IdentityHashMap<>();
        stepStatsMap.put(softFailedVerifStep, verifStats);
        context.getTransientData().put("execution.stepStatsMap", stepStatsMap);

        final VerificationIssue issue = new VerificationIssue(
            "GuestOrderTest.yaml:11",
            "Verify checkout summary",
            "Subtotal did not update after discount",
            "FAIL", "Summary total did not match",
            "PASS", "Badge updated partially",
            "FAIL", "Warning banner visible",
            null
        );
        context.getTransientData().put(ExecutionContext.KEY_EXECUTION_WARNINGS, List.of("YAML hash mismatch warning"));
        context.getTransientData().put(ExecutionContext.KEY_VERIFICATION_WARNINGS, List.of(issue, "Optional step skipped"));

        final TestExecutionReport report = new TestExecutionReport();
        report.addWarning("YAML hash mismatch warning");

        final String stateJson = InteractiveStateBuilder.buildStateJson(null, context, "run_verif_serialize", 0, "passed", null, report);
        final JsonNode root = new ObjectMapper().readTree(stateJson);

        final JsonNode warningsNode = root.path("warnings");
        assertTrue(warningsNode.isArray());
        assertEquals(3, warningsNode.size(), "Execution and verification warnings must be merged and deduplicated");
        assertEquals("YAML hash mismatch warning", warningsNode.get(0).asText());
        assertTrue(warningsNode.get(1).asText().contains("[Semantic Verification]"));
        assertTrue(warningsNode.get(1).asText().contains("Subtotal did not update after discount"));
        assertTrue(warningsNode.get(1).asText().contains("Intent: FAIL"));
        assertEquals("Optional step skipped", warningsNode.get(2).asText());

        final JsonNode stepsNode = root.path("blocks").path("steps");
        assertEquals(5, stepsNode.size());

        final JsonNode step0Vr = stepsNode.get(0).path("verificationResult");
        assertTrue(step0Vr.isObject());
        assertTrue(step0Vr.path("passed").asBoolean());
        assertEquals("Item added to cart successfully", step0Vr.path("overallVerdict").path("summary").asText());
        assertEquals("PASS", step0Vr.path("rubrics").path("intentMatch").path("score").asText());

        final JsonNode step1 = stepsNode.get(1);
        final JsonNode step1Vr = step1.path("verificationResult");
        assertTrue(step1Vr.isObject());
        assertFalse(step1Vr.path("passed").asBoolean());
        assertEquals("Subtotal did not update after discount", step1Vr.path("overallVerdict").path("summary").asText());
        assertEquals("FAIL", step1Vr.path("rubrics").path("absenceOfErrors").path("score").asText());
        assertEquals(1, step1.path("stats").path("verificationCalls").asInt());
        assertEquals(250, step1.path("stats").path("verificationInputTokens").asLong());
        assertEquals(45, step1.path("stats").path("verificationOutputTokens").asLong());
        assertEquals(30, step1.path("stats").path("verificationCachedTokens").asLong());

        assertTrue(stepsNode.get(2).path("verificationResult").isMissingNode(),
            "Failed step must suppress stale passing verificationResult");
        assertFalse(stepsNode.get(3).path("verificationResult").isMissingNode(),
            "Failed step must retain failing verificationResult");
        assertFalse(stepsNode.get(3).path("verificationResult").path("passed").asBoolean());

        final JsonNode subStepVr = stepsNode.get(4).path("subSteps").get(0).path("verificationResult");
        assertTrue(subStepVr.isObject(), "Sub-step must serialize its verificationResult");
        assertTrue(subStepVr.path("passed").asBoolean());
    }

    /**
     * Standalone child JVM entrypoint used by {@link #testRealMultiJvmForksWriteCollisionFreeArtifacts}.
     */
    public static final class MultiForkArtifactWorker
    {
        public static void main(final String[] args) throws IOException
        {
            final String runId = args[0];
            final String datasetId = args[1];
            final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(runId);
            engine.setExecutionLogContent("worker-log-" + datasetId);
            engine.pushState(
                "{\"runId\":\"" + runId + "\",\"testClass\":\"com.xceptance.RealMultiForkTest\","
                    + "\"testName\":\"RealMultiForkTest :: " + datasetId + "\","
                    + "\"testFile\":\"com.xceptance.RealMultiForkTest#execute\","
                    + "\"datasetId\":\"" + datasetId + "\",\"status\":\"passed\","
                    + "\"playbookContent\":\"steps: [" + datasetId + "]\",\"steps\":[]}"
            );
            final Path videoTemp = Files.createTempFile("worker-video-" + datasetId + "-", ".mp4");
            try
            {
                Files.writeString(videoTemp, "video-bytes-" + datasetId);
                InteractiveConsoleEngine.attachVideoToLatestExecutionLog(videoTemp.toFile(), "RealMultiForkTest");
            }
            finally
            {
                Files.deleteIfExists(videoTemp);
            }
        }
    }
}

