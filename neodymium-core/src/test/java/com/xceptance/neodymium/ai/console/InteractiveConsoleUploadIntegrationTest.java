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

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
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
        System.clearProperty("aura.report.storage.runs.base-dir");
        System.clearProperty("neodymium.ai.consoleLogs.dir");
        System.clearProperty("neodymium.ai.diskReport.dir");
        System.clearProperty("allure.results.directory");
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
        System.setProperty("neodymium.ai.consoleLogs.dir", consoleDir.toString());
        System.setProperty("neodymium.ai.diskReport.dir", reportsDir.toString());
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
            attachmentBodies.stream().anyMatch(b -> b.contains("video-1.mp4") && b.contains("name=\"areaName\"\r\n\r\nCheckout_Cart"))
        );
    }
}
