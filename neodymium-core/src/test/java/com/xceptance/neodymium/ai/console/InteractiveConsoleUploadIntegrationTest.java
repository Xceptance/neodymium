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

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import com.xceptance.neodymium.aura.AuraInteractiveService;
import com.xceptance.neodymium.aura.AuraQueueService;
import com.xceptance.neodymium.aura.AuraReportingService;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.report.upload.RemoteResultUploadDispatcher;

/**
 * Integration test verifying {@link InteractiveConsoleEngine} upload deduplication,
 * metadata propagation, and post-test video attachment uploads.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public class InteractiveConsoleUploadIntegrationTest
{
    private static final Pattern SCOPED_VIDEO_PART_PATTERN = Pattern.compile(
        "filename=\"video-(?:f\\d+-)?p\\d+(?:_[0-9a-f]{4})?-\\d+-[0-9a-f]{8}\\.mp4\""
    );

    @TempDir
    Path tempDir;

    private HttpServer mockServer;

    @BeforeEach
    public void setUp() throws Exception
    {
        RemoteResultUploadDispatcher.resetInstanceForTests();
        InteractiveConsoleEngine.resetUploadTrackingForTests();
        mockServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    }

    @AfterEach
    public void tearDown()
    {
        RemoteResultUploadDispatcher.resetInstanceForTests();
        InteractiveConsoleEngine.resetUploadTrackingForTests();
        InteractiveConsoleEngine.resetRunFolder();
        System.clearProperty("neodymium.ai.report.endpoints");
        System.clearProperty("aura.storage.runs-dir");
        System.clearProperty("neodymium.ai.storageRuns.directory");
        System.clearProperty("aura.report.storage.runs.base-dir");
        System.clearProperty("neodymium.ai.consoleExecutionLogs.directory");
        System.clearProperty("neodymium.ai.report.disk.directory");
        System.clearProperty("allure.results.directory");
        System.clearProperty("neodymium.managerActive");
        AiConfiguration.resetInstance();
        if (mockServer != null)
        {
            mockServer.stop(0);
        }
    }

    @Test
    public void testDeduplicatesIdenticalTerminalFlushesAndUploadsPostTestVideo() throws Exception
    {
        final List<String> startBodies = new CopyOnWriteArrayList<>();
        final List<String> executionPaths = new CopyOnWriteArrayList<>();
        final List<String> attachmentBodies = new CopyOnWriteArrayList<>();

        mockServer.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if ("/api/v1/runs/start".equals(path))
            {
                startBodies.add(body);
            }
            else if (path.endsWith("/executions"))
            {
                executionPaths.add(path);
            }
            else if (path.endsWith("/attachments"))
            {
                attachmentBodies.add(body);
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        mockServer.start();

        final String endpoint = "http://127.0.0.1:" + mockServer.getAddress().getPort();
        final Path runsDir = tempDir.resolve("runs");
        final Path consoleDir = tempDir.resolve("console");
        final Path reportsDir = tempDir.resolve("reports");
        final Path allureDir = tempDir.resolve("allure");
        Files.createDirectories(runsDir);

        System.setProperty("neodymium.ai.report.endpoints", endpoint);
        System.setProperty("aura.report.storage.runs.base-dir", runsDir.toString());
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", consoleDir.toString());
        System.setProperty("neodymium.ai.report.disk.directory", reportsDir.toString());
        System.setProperty("allure.results.directory", allureDir.toString());
        AiConfiguration.resetInstance();
        RemoteResultUploadDispatcher.resetInstanceForTests();

        final String runId = "run_console_upload_test";
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(runId);
        final String terminalState = """
            {
              "testName": "SampleUploadTest",
              "testClass": "SampleUploadTest",
              "areaName": "Checkout/Cart",
              "batchName": "Smoke-Batch",
              "environment": "QA",
              "status": "passed",
              "runFolder": "%s"
            }
            """.formatted(runId);

        // Two identical terminal broadcasts should enqueue only once
        engine.pushState(terminalState);
        engine.pushState(terminalState);

        // Post-test video attachment should upload updated JSON + video-1.mp4
        final Path videoFile = tempDir.resolve("recorded.mp4");
        Files.writeString(videoFile, "mp4-video-content", StandardCharsets.UTF_8);
        InteractiveConsoleEngine.attachVideoToLatestExecutionLog(videoFile.toFile(), "SampleUploadTest");

        RemoteResultUploadDispatcher.resetInstanceForTests();

        Assertions.assertEquals(1, startBodies.size());
        Assertions.assertTrue(startBodies.getFirst().contains("Smoke-Batch"));
        Assertions.assertTrue(startBodies.getFirst().contains("QA"));
        Assertions.assertEquals(2, executionPaths.size(), "Expected 1 initial terminal upload + 1 post-video update");
        Assertions.assertTrue(
            attachmentBodies.stream().anyMatch(b ->
                SCOPED_VIDEO_PART_PATTERN.matcher(b).find()
                && b.contains("mp4-video-content")
                && b.contains("name=\"areaName\"\r\n\r\nCheckout_Cart"))
        );
    }

    @Test
    public void testUploadsExecutionAndVideoEvenWhenAuraStorageRunsDirIsDisabled() throws Exception
    {
        final List<String> executionPaths = new CopyOnWriteArrayList<>();
        final List<String> attachmentBodies = new CopyOnWriteArrayList<>();

        mockServer.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (path.endsWith("/executions"))
            {
                executionPaths.add(path);
            }
            else if (path.endsWith("/attachments"))
            {
                attachmentBodies.add(body);
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        mockServer.start();

        final String endpoint = "http://127.0.0.1:" + mockServer.getAddress().getPort();
        final Path consoleDir = tempDir.resolve("console-disabled-mirror");
        final Path reportsDir = tempDir.resolve("reports-disabled-mirror");
        final Path allureDir = tempDir.resolve("allure-disabled-mirror");

        System.setProperty("neodymium.ai.report.endpoints", endpoint);
        System.setProperty("aura.report.storage.runs.base-dir", "");
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", consoleDir.toString());
        System.setProperty("neodymium.ai.report.disk.directory", reportsDir.toString());
        System.setProperty("allure.results.directory", allureDir.toString());
        AiConfiguration.resetInstance();
        RemoteResultUploadDispatcher.resetInstanceForTests();

        final String runId = "run_disabled_local_mirror";
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(runId);
        final String terminalState = """
            {
              "testName": "MirrorOffTest",
              "testClass": "MirrorOffTest",
              "status": "passed",
              "runFolder": "%s"
            }
            """.formatted(runId);

        engine.pushState(terminalState);

        final Path videoFile = tempDir.resolve("mirror-off.mp4");
        Files.writeString(videoFile, "mp4-mirror-off-content", StandardCharsets.UTF_8);
        InteractiveConsoleEngine.attachVideoToLatestExecutionLog(videoFile.toFile(), "MirrorOffTest");

        RemoteResultUploadDispatcher.resetInstanceForTests();

        Assertions.assertEquals(2, executionPaths.size(), "Execution + post-video update must upload even when aura.report.storage.runs.base-dir is empty");
        Assertions.assertTrue(
            attachmentBodies.stream().anyMatch(b -> SCOPED_VIDEO_PART_PATTERN.matcher(b).find() && b.contains("mp4-mirror-off-content"))
        );
    }

    @Test
    public void testYamlTestClassMatchesServerSanitizationAndFallsBackWhenAuraRunsDirUnwritable() throws Exception
    {
        final List<String> executionPaths = new CopyOnWriteArrayList<>();
        final List<String> attachmentBodies = new CopyOnWriteArrayList<>();

        mockServer.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (path.endsWith("/executions"))
            {
                executionPaths.add(path);
            }
            else if (path.endsWith("/attachments"))
            {
                attachmentBodies.add(body);
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        mockServer.start();

        final String endpoint = "http://127.0.0.1:" + mockServer.getAddress().getPort();
        // Point aura.report.storage.runs.base-dir at a regular file so mkdirs() fails silently
        final Path unwritableRunsMarker = tempDir.resolve("not-a-directory");
        Files.writeString(unwritableRunsMarker, "block-dir-creation", StandardCharsets.UTF_8);
        final Path consoleDir = tempDir.resolve("console-unwritable-fallback");
        final Path reportsDir = tempDir.resolve("reports-unwritable-fallback");
        final Path allureDir = tempDir.resolve("allure-unwritable-fallback");

        System.setProperty("neodymium.ai.report.endpoints", endpoint);
        System.setProperty("aura.report.storage.runs.base-dir", unwritableRunsMarker.toString());
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", consoleDir.toString());
        System.setProperty("neodymium.ai.report.disk.directory", reportsDir.toString());
        System.setProperty("allure.results.directory", allureDir.toString());
        AiConfiguration.resetInstance();
        RemoteResultUploadDispatcher.resetInstanceForTests();

        final String runId = "run_yaml_unwritable_fallback";
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(runId);
        final String terminalState = """
            {
              "testName": "tests/checkout/guest.yaml",
              "testClass": "tests/checkout/guest.yaml",
              "areaName": "Checkout",
              "status": "passed",
              "runFolder": "%s"
            }
            """.formatted(runId);

        engine.pushState(terminalState);

        final Path videoFile = tempDir.resolve("yaml-fallback.mp4");
        Files.writeString(videoFile, "mp4-yaml-fallback-content", StandardCharsets.UTF_8);
        InteractiveConsoleEngine.attachVideoToLatestExecutionLog(videoFile.toFile(), "tests/checkout/guest.yaml");

        RemoteResultUploadDispatcher.resetInstanceForTests();

        Assertions.assertEquals(2, executionPaths.size(), "Execution + post-video update must fall back to structuredDir when runs base-dir is unwritable");
        Assertions.assertTrue(
            attachmentBodies.stream().anyMatch(b ->
                SCOPED_VIDEO_PART_PATTERN.matcher(b).find()
                && b.contains("mp4-yaml-fallback-content")
                && b.contains("name=\"testClass\"\r\n\r\ntests_checkout_guest.yaml")),
            "YAML attachment upload must use sanitized testClass matching execution storage instead of Aura_*_Test"
        );
    }

    @Test
    public void testMultiAreaExecutionsSharingClassDoNotCrossSweepIndexedLogsOrSuppressSharedAttachments() throws Exception
    {
        final List<String> attachmentBodies = new CopyOnWriteArrayList<>();

        mockServer.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (path.endsWith("/attachments"))
            {
                attachmentBodies.add(body);
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        mockServer.start();

        final String endpoint = "http://127.0.0.1:" + mockServer.getAddress().getPort();
        final Path runsDir = tempDir.resolve("runs-multi-area");
        final Path consoleDir = tempDir.resolve("console-multi-area");
        final Path reportsDir = tempDir.resolve("reports-multi-area");
        final Path allureDir = tempDir.resolve("allure-multi-area");
        final String runId = "run_multi_area_isolation";
        final Path classDir = runsDir.resolve(runId).resolve("SharedMultiAreaTest");
        Files.createDirectories(classDir.resolve("screenshots"));
        Files.writeString(classDir.resolve("screenshots/shared.png"), "shared-png-bytes", StandardCharsets.UTF_8);
        Files.writeString(classDir.resolve("execution-1.log"), "log-for-exec-1", StandardCharsets.UTF_8);
        Files.writeString(classDir.resolve("execution-2.log"), "log-for-exec-2", StandardCharsets.UTF_8);

        System.setProperty("neodymium.ai.report.endpoints", endpoint);
        System.setProperty("aura.report.storage.runs.base-dir", runsDir.toString());
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", consoleDir.toString());
        System.setProperty("neodymium.ai.report.disk.directory", reportsDir.toString());
        System.setProperty("allure.results.directory", allureDir.toString());
        AiConfiguration.resetInstance();
        RemoteResultUploadDispatcher.resetInstanceForTests();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(runId);
        final String areaAState = """
            {
              "testName": "SharedMultiAreaTest",
              "testClass": "SharedMultiAreaTest",
              "datasetId": "CaseA",
              "areaName": "AreaA",
              "status": "passed",
              "runFolder": "%s"
            }
            """.formatted(runId);
        final String areaBState = """
            {
              "testName": "SharedMultiAreaTest",
              "testClass": "SharedMultiAreaTest",
              "datasetId": "CaseB",
              "areaName": "AreaB",
              "status": "passed",
              "runFolder": "%s"
            }
            """.formatted(runId);

        engine.pushState(areaAState);
        engine.pushState(areaBState);

        RemoteResultUploadDispatcher.resetInstanceForTests();

        // AreaA (index 1) must NOT sweep execution-2.log
        Assertions.assertFalse(
            attachmentBodies.stream().anyMatch(b ->
                b.contains("name=\"areaName\"\r\n\r\nAreaA")
                && b.contains("name=\"filename\"\r\n\r\nexecution-2.log")),
            "AreaA (index 1) must not upload execution-2.log from sibling execution"
        );
        // Shared screenshot must upload to both AreaA and AreaB (not suppressed by unscoped signature cache)
        Assertions.assertTrue(
            attachmentBodies.stream().anyMatch(b ->
                b.contains("name=\"areaName\"\r\n\r\nAreaA")
                && b.contains("name=\"filename\"\r\n\r\nscreenshots/shared.png")),
            "Shared screenshot must upload for AreaA"
        );
        Assertions.assertTrue(
            attachmentBodies.stream().anyMatch(b ->
                b.contains("name=\"areaName\"\r\n\r\nAreaB")
                && b.contains("name=\"filename\"\r\n\r\nscreenshots/shared.png")),
            "Shared screenshot must also upload for AreaB"
        );

        // Null path entry in attachments JSON array must be safely ignored
        final JsonArray malformedAtts = new JsonArray();
        final JsonObject nullPathAtt = new JsonObject();
        nullPathAtt.addProperty("name", "broken");
        nullPathAtt.add("path", null);
        malformedAtts.add(nullPathAtt);
        final List<Path> collected = InteractiveConsoleEngine.collectAllAttachments(classDir.toFile(), malformedAtts, 1);
        Assertions.assertTrue(collected.stream().anyMatch(p -> p.getFileName().toString().equals("execution-1.log")));
        Assertions.assertFalse(collected.stream().anyMatch(p -> p.getFileName().toString().equals("execution-2.log")));
    }

    @Test
    public void testManagerActiveSuppressesSubprocessRemoteUploadsAndNormalizesTagsAreaAndYamlClass() throws Exception
    {
        final List<String> receivedPaths = new CopyOnWriteArrayList<>();
        final List<String> attachmentBodies = new CopyOnWriteArrayList<>();

        mockServer.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            receivedPaths.add(path);
            if (path.endsWith("/attachments"))
            {
                attachmentBodies.add(body);
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        mockServer.start();

        final String endpoint = "http://127.0.0.1:" + mockServer.getAddress().getPort();
        final Path runsDir = tempDir.resolve("runs-manager-active");
        final Path consoleDir = tempDir.resolve("console-manager-active");
        final Path reportsDir = tempDir.resolve("reports-manager-active");
        final Path allureDir = tempDir.resolve("allure-manager-active");
        final String runId = "run_manager_active_guard";
        final Path classDir = runsDir.resolve(runId).resolve("GuardTest");
        Files.createDirectories(classDir);
        Files.writeString(
            classDir.resolve("console-execution-1.json"),
            "{\"testClass\":\"GuardTest\",\"status\":\"passed\"}",
            StandardCharsets.UTF_8
        );

        // 1. When neodymium.managerActive=true, attachVideoToLatestExecutionLog must NOT enqueue remote uploads
        System.setProperty("neodymium.ai.report.endpoints", endpoint);
        System.setProperty("neodymium.managerActive", "true");
        System.setProperty("aura.report.storage.runs.base-dir", runsDir.toString());
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", consoleDir.toString());
        System.setProperty("neodymium.ai.report.disk.directory", reportsDir.toString());
        System.setProperty("allure.results.directory", allureDir.toString());
        AiConfiguration.resetInstance();
        RemoteResultUploadDispatcher.resetInstanceForTests();
        InteractiveConsoleEngine.setRunFolder(runId);

        final Path videoFile = tempDir.resolve("guard.mp4");
        Files.writeString(videoFile, "guard-mp4", StandardCharsets.UTF_8);
        InteractiveConsoleEngine.attachVideoToLatestExecutionLog(videoFile.toFile(), "GuardTest");
        RemoteResultUploadDispatcher.resetInstanceForTests();

        Assertions.assertTrue(receivedPaths.isEmpty(), "Manager-active subprocess must not send remote HTTP uploads");

        // 2. When managerActive=false, @Checkout and testClass="yaml" + playbookFile align with server conventions
        System.clearProperty("neodymium.managerActive");
        AiConfiguration.resetInstance();
        RemoteResultUploadDispatcher.resetInstanceForTests();

        final String yamlRunId = "run_at_area_yaml_playbook";
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(yamlRunId);
        engine.pushState("""
            {
              "testClass": "yaml",
              "playbookFile": "tests/checkout/guest.yaml",
              "testName": "tests/checkout/guest.yaml · Case1",
              "areaName": "@Checkout",
              "status": "passed",
              "runFolder": "%s"
            }
            """.formatted(yamlRunId));
        InteractiveConsoleEngine.attachVideoToLatestExecutionLog(videoFile.toFile(), "tests/checkout/guest.yaml");
        RemoteResultUploadDispatcher.resetInstanceForTests();

        Assertions.assertTrue(
            attachmentBodies.stream().anyMatch(b ->
                b.contains("name=\"areaName\"\r\n\r\nCheckout")
                && b.contains("name=\"testClass\"\r\n\r\ntests_checkout_guest.yaml")),
            "Live upload must strip @ from areaName and resolve testClass='yaml' via playbookFile"
        );

        // 3. Index > 1 execution in a second area must not upload Execution #1's unindexed execution.log / playbook.yaml,
        // and -Daura.storage.runs-dir must override runs directory cleanly in AiConfiguration + InteractiveConsoleEngine
        attachmentBodies.clear();
        RemoteResultUploadDispatcher.resetInstanceForTests();
        InteractiveConsoleEngine.resetUploadTrackingForTests();
        InteractiveConsoleEngine.resetRunFolder();

        final Path canonicalRunsDir = tempDir.resolve("canonical-runs-prop");
        System.clearProperty("aura.report.storage.runs.base-dir");
        System.setProperty("aura.storage.runs-dir", canonicalRunsDir.toString());
        AiConfiguration.resetInstance();
        Assertions.assertEquals(canonicalRunsDir.toString(), AiConfiguration.getInstance().getAuraStorageRunsDirectory());

        final String multiLiveRunId = "run_live_multi_area_index_isolation";
        final InteractiveConsoleEngine liveRunner = new InteractiveConsoleEngine(multiLiveRunId);
        liveRunner.pushState("""
            {
              "testClass": "SharedRunnerTest",
              "datasetId": "Order1",
              "areaName": "@Orders",
              "playbookContent": "steps: [order]",
              "status": "passed",
              "runId": "%s"
            }
            """.formatted(multiLiveRunId));
        liveRunner.pushState("""
            {
              "testClass": "SharedRunnerTest",
              "datasetId": "Billing1",
              "areaName": "@Billing",
              "status": "passed",
              "runId": "%s"
            }
            """.formatted(multiLiveRunId));
        RemoteResultUploadDispatcher.resetInstanceForTests();

        final Path sharedRunnerDir = canonicalRunsDir.resolve(multiLiveRunId).resolve("SharedRunnerTest");
        Assertions.assertEquals(
            2,
            countExecutionJsonFiles(sharedRunnerDir),
            "-Daura.storage.runs-dir must direct InteractiveConsoleEngine writes cleanly for both executions"
        );
        Assertions.assertFalse(
            attachmentBodies.stream().anyMatch(b ->
                b.contains("name=\"areaName\"\r\n\r\nBilling")
                && (b.contains("filename=\"execution.log\"") || b.contains("filename=\"playbook.yaml\"") || b.contains("filename=\"playbook-"))),
            "Execution 2 in Billing must never inherit Execution 1's unindexed execution.log or playbook.yaml"
        );
    }

    @Test
    public void testAttachmentTraversalGuardHostRefCountingTagsAreaFallbackAndBlankRunsDir() throws Exception
    {
        // 1. collectAllAttachments rejects ../ traversal paths escaping auraStructuredDir
        final Path outsideSecret = tempDir.resolve("outside-secret.txt");
        Files.writeString(outsideSecret, "secret-data", StandardCharsets.UTF_8);
        final Path structuredDir = tempDir.resolve("structured-class");
        Files.createDirectories(structuredDir);
        final Path validLog = structuredDir.resolve("execution-1.log");
        Files.writeString(validLog, "ok", StandardCharsets.UTF_8);

        final JsonArray traversalAtts = new JsonArray();
        final JsonObject traversalObj = new JsonObject();
        traversalObj.addProperty("name", "escape");
        traversalObj.addProperty("path", "../outside-secret.txt");
        traversalAtts.add(traversalObj);

        final List<Path> collected = InteractiveConsoleEngine.collectAllAttachments(structuredDir.toFile(), traversalAtts, 1);
        Assertions.assertFalse(
            collected.stream().anyMatch(p -> p.toAbsolutePath().normalize().equals(outsideSecret.toAbsolutePath().normalize())),
            "collectAllAttachments must reject traversal paths escaping auraStructuredDir"
        );
        Assertions.assertTrue(
            collected.stream().anyMatch(p -> p.toAbsolutePath().normalize().equals(validLog.toAbsolutePath().normalize()))
        );

        // 2. registerManagerHost / unregisterManagerHost keeps host mode active until all contexts shut down
        final List<String> receivedPaths = new CopyOnWriteArrayList<>();
        mockServer.createContext("/", exchange -> {
            receivedPaths.add(exchange.getRequestURI().getPath());
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        mockServer.start();
        final String endpoint = "http://127.0.0.1:" + mockServer.getAddress().getPort();

        final Path hostRunsA = tempDir.resolve("host-runs-a");
        final Path hostRunsB = tempDir.resolve("host-runs-b");
        final Path consoleDir = tempDir.resolve("console-host-ref");
        final Path reportsDir = tempDir.resolve("reports-host-ref");
        final Path allureDir = tempDir.resolve("allure-host-ref");
        System.setProperty("neodymium.ai.report.endpoints", endpoint);
        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", consoleDir.toString());
        System.setProperty("neodymium.ai.report.disk.directory", reportsDir.toString());
        System.setProperty("allure.results.directory", allureDir.toString());
        AiConfiguration.resetInstance();
        RemoteResultUploadDispatcher.resetInstanceForTests();

        System.clearProperty("aura.storage.runs-dir");
        System.clearProperty("aura.report.storage.runs.base-dir");
        AiConfiguration.resetInstance();
        InteractiveConsoleEngine.registerManagerHost(hostRunsA);
        InteractiveConsoleEngine.registerManagerHost(hostRunsB);
        // Unregistered/duplicate AuraQueueService.shutdown() must not pop hostRunsB or hostRunsA
        final AuraInteractiveService interactiveService = new AuraInteractiveService();
        final AuraReportingService reportingService = new AuraReportingService();
        reportingService.setInteractiveService(interactiveService);
        final AuraQueueService standaloneQueue = new AuraQueueService(reportingService, interactiveService);
        standaloneQueue.setRunsBaseDir(hostRunsB);
        standaloneQueue.shutdown();
        standaloneQueue.shutdown();

        // LIFO unregister of hostRunsB must restore hostRunsA instead of wiping CONFIGURED_RUNS_DIRECTORY to null
        InteractiveConsoleEngine.unregisterManagerHost(hostRunsB);

        final InteractiveConsoleEngine hostEngine = new InteractiveConsoleEngine("run_host_refcount");
        hostEngine.pushState("""
            {
              "testClass": "HostRefCountTest",
              "tags": { "area": ["Default", "Checkout"] },
              "status": "passed",
              "runFolder": "run_host_refcount"
            }
            """);
        RemoteResultUploadDispatcher.resetInstanceForTests();
        Assertions.assertTrue(receivedPaths.isEmpty(), "Host mode must remain active while first host context is still registered");
        Assertions.assertTrue(
            countExecutionJsonFiles(hostRunsA.resolve("run_host_refcount/HostRefCountTest")) == 1,
            "LIFO unregister of second host must restore first host runs directory"
        );

        // 3. Unregistering final host re-enables uploads, and tags.area: ["Default", "Checkout"] resolves "Checkout"
        final AuraQueueService registeredQueue = new AuraQueueService(reportingService, interactiveService);
        registeredQueue.setRunsBaseDir(hostRunsA);
        registeredQueue.markRegisteredAsManagerHost();
        registeredQueue.shutdown();
        registeredQueue.shutdown();
        final List<String> attachmentBodies = new CopyOnWriteArrayList<>();
        mockServer.removeContext("/");
        mockServer.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            receivedPaths.add(path);
            if (path.endsWith("/attachments"))
            {
                attachmentBodies.add(body);
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });

        // 4. Blank -Daura.storage.runs-dir= falls back cleanly instead of returning empty string
        System.setProperty("aura.storage.runs-dir", "");
        System.setProperty("aura.report.storage.runs.base-dir", hostRunsB.toString());
        AiConfiguration.resetInstance();
        Assertions.assertEquals(hostRunsB.toString(), AiConfiguration.getInstance().getAuraStorageRunsDirectory());

        final InteractiveConsoleEngine clientEngine = new InteractiveConsoleEngine("run_tags_area_real");
        clientEngine.pushState("""
            {
              "testClass": "TagsFallbackTest",
              "tags": { "area": ["Default", "Checkout"] },
              "status": "passed",
              "runFolder": "run_tags_area_real"
            }
            """);
        RemoteResultUploadDispatcher.resetInstanceForTests();

        Assertions.assertTrue(
            attachmentBodies.stream().anyMatch(b -> b.contains("name=\"areaName\"\r\n\r\nCheckout")),
            "tags.area=['Default','Checkout'] must skip synthetic 'Default' and resolve 'Checkout'"
        );

        // 5. Paused status must NOT enqueue a remote upload, and mismatched unregisterManagerHost must NOT evict active host
        receivedPaths.clear();
        final InteractiveConsoleEngine pausedEngine = new InteractiveConsoleEngine("run_paused_no_upload");
        pausedEngine.pushState("""
            {
              "testClass": "PausedFlowTest",
              "status": "paused",
              "runFolder": "run_paused_no_upload"
            }
            """);
        RemoteResultUploadDispatcher.resetInstanceForTests();
        Assertions.assertTrue(receivedPaths.isEmpty(), "Interactive paused state must not trigger remote upload");

        System.clearProperty("aura.storage.runs-dir");
        System.clearProperty("aura.report.storage.runs.base-dir");
        AiConfiguration.resetInstance();
        InteractiveConsoleEngine.registerManagerHost(hostRunsA);
        InteractiveConsoleEngine.unregisterManagerHost(tempDir.resolve("unrelated-host-dir"));
        final InteractiveConsoleEngine stillHostedEngine = new InteractiveConsoleEngine("run_mismatch_still_hosted");
        stillHostedEngine.pushState("""
            {
              "testClass": "MismatchUnregisterTest",
              "status": "passed",
              "runFolder": "run_mismatch_still_hosted"
            }
            """);
        RemoteResultUploadDispatcher.resetInstanceForTests();
        Assertions.assertTrue(
            receivedPaths.isEmpty(),
            "Mismatched unregisterManagerHost must not evict an active sibling host context"
        );
        Assertions.assertTrue(
            countExecutionJsonFiles(hostRunsA.resolve("run_mismatch_still_hosted/MismatchUnregisterTest")) == 1,
            "Active host runs directory must remain intact after mismatched unregisterManagerHost"
        );
        InteractiveConsoleEngine.unregisterManagerHost(hostRunsA);
    }

    private static long countExecutionJsonFiles(final Path dir) throws Exception
    {
        if (!Files.isDirectory(dir))
        {
            return 0L;
        }
        try (final Stream<Path> files = Files.list(dir))
        {
            return files.filter(p -> {
                final String name = p.getFileName().toString();
                return name.startsWith("console-execution-") && name.endsWith(".json");
            }).count();
        }
    }
}
