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
package org.neodymium.ai.report.upload;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.neodymium.ai.config.AiConfiguration;

/**
 * Unit and mock-HTTP integration tests for {@link RemoteResultUploadDispatcher} and {@link EndpointUploadWorker}.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public class RemoteResultUploadDispatcherTest
{
    @TempDir
    Path tempDir;

    @Test
    public void testNoEndpointsConfiguredCreatesNoWorkersAndNoThreads()
    {
        final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
            List.of(), 1000, 2000, 2000, 5000, 50, false
        );

        Assertions.assertFalse(dispatcher.hasConfiguredEndpoints());
        Assertions.assertTrue(dispatcher.getWorkers().isEmpty());
        Assertions.assertEquals("", dispatcher.describeUploadStatus());

        dispatcher.enqueueExecution("run-1", "SampleTest", "SampleTest#1", tempDir.resolve("missing.json"), List.of());
        dispatcher.flushAndShutdown();
        Assertions.assertTrue(dispatcher.getWorkers().isEmpty());
    }

    @Test
    public void testLazyActivationOnlyStartsWorkerWhenTaskEnqueued()
    {
        final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
            List.of("http://127.0.0.1:1"), 500, 1000, 1000, 2000, 50, false
        );

        Assertions.assertTrue(dispatcher.hasConfiguredEndpoints());
        Assertions.assertFalse(dispatcher.getWorkers().getFirst().isStarted(), "Worker thread must not start until a task is queued");
        final boolean hasWorkerThread = Thread.getAllStackTraces().keySet().stream()
            .anyMatch(t -> t.getName().startsWith("AuraResultUploader-"));
        Assertions.assertFalse(hasWorkerThread, "No AuraResultUploader worker thread should exist before enqueue");
        dispatcher.flushAndShutdown();
    }

    @Test
    public void testMultiEndpointUploadIsolatesUnreachableEndpointFromHealthyEndpoint() throws Exception
    {
        final List<String> receivedPaths = new CopyOnWriteArrayList<>();
        final HttpServer healthyServer = startMockServer(receivedPaths, 0L, 200);
        try
        {
            final String healthyUrl = "http://127.0.0.1:" + healthyServer.getAddress().getPort();
            final String deadUrl = "http://127.0.0.1:1";

            final Path execJson = tempDir.resolve("console-execution-1.json");
            Files.writeString(execJson, "{\"id\":\"exec-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);
            final Path logFile = tempDir.resolve("execution.log");
            Files.writeString(logFile, "Step 1 passed\n", StandardCharsets.UTF_8);

            final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
                List.of(deadUrl, healthyUrl), 1000, 3000, 5000, 15000, 50, false
            );

            dispatcher.enqueueExecution("run-multi-1", "CheckoutTest", "CheckoutTest#1", execJson, List.of(logFile));
            dispatcher.flushAndShutdown();

            Assertions.assertEquals(EndpointUploadWorker.EndpointState.TRIPPED, dispatcher.getWorkers().get(0).getState());
            Assertions.assertEquals(EndpointUploadWorker.EndpointState.HEALTHY, dispatcher.getWorkers().get(1).getState());

            Assertions.assertTrue(receivedPaths.contains("GET /api/v1/health"));
            Assertions.assertTrue(receivedPaths.contains("POST /api/v1/runs/start"));
            Assertions.assertTrue(receivedPaths.contains("POST /api/v1/runs/run-multi-1/executions"));
            Assertions.assertTrue(receivedPaths.contains("POST /api/v1/runs/run-multi-1/attachments"));
            Assertions.assertTrue(receivedPaths.contains("POST /api/v1/runs/run-multi-1/finish"));

            final String statusSummary = dispatcher.describeUploadStatus();
            Assertions.assertTrue(statusSummary.contains(healthyUrl));
            Assertions.assertTrue(statusSummary.contains("Skipped unreachable"));
            Assertions.assertTrue(statusSummary.contains(deadUrl));
        }
        finally
        {
            healthyServer.stop(0);
        }
    }

    @Test
    public void testProgressResettingIdleTimeoutDrainsMultipleSlowUploads() throws Exception
    {
        final List<String> receivedPaths = new CopyOnWriteArrayList<>();
        // Each request takes 250ms; 4 executions + start + finish = ~1.5s total (> 600ms idle timeout),
        // so draining only succeeds if the idle timeout resets on each completed upload.
        final HttpServer slowServer = startMockServer(receivedPaths, 250L, 200);
        try
        {
            final String slowUrl = "http://127.0.0.1:" + slowServer.getAddress().getPort();
            final Path execJson = tempDir.resolve("exec.json");
            Files.writeString(execJson, "{\"id\":\"exec-slow\",\"status\":\"passed\"}", StandardCharsets.UTF_8);

            final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
                List.of(slowUrl), 2000, 5000, 700, 10000, 50, false
            );

            for (int i = 1; i <= 4; i++)
            {
                dispatcher.enqueueExecution("run-slow-1", "SlowTest", "SlowTest#" + i, execJson, List.of());
            }
            dispatcher.flushAndShutdown();

            final long execCount = receivedPaths.stream().filter(p -> p.equals("POST /api/v1/runs/run-slow-1/executions")).count();
            Assertions.assertEquals(4L, execCount, "All 4 slow executions should drain cleanly as idle timer resets on progress");
            Assertions.assertTrue(receivedPaths.contains("POST /api/v1/runs/run-slow-1/finish"));
        }
        finally
        {
            slowServer.stop(0);
        }
    }

    @Test
    public void testServerErrorsTripCircuitBreakerWithoutThrowingToTestThread() throws Exception
    {
        final AtomicInteger requestCount = new AtomicInteger(0);
        final HttpServer errorServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        errorServer.createContext("/api/v1/health", exchange -> {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        errorServer.createContext("/api/v1/runs", exchange -> {
            requestCount.incrementAndGet();
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        errorServer.start();
        try
        {
            final String errorUrl = "http://127.0.0.1:" + errorServer.getAddress().getPort();
            final Path execJson = tempDir.resolve("exec-err.json");
            Files.writeString(execJson, "{\"id\":\"exec-err\",\"status\":\"passed\"}", StandardCharsets.UTF_8);

            final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
                List.of(errorUrl), 1000, 2000, 2000, 5000, 50, false
            );

            for (int i = 1; i <= 5; i++)
            {
                dispatcher.enqueueExecution("run-err-1", "ErrTest", "ErrTest#" + i, execJson, List.of());
            }
            dispatcher.flushAndShutdown();

            Assertions.assertEquals(EndpointUploadWorker.EndpointState.TRIPPED, dispatcher.getWorkers().getFirst().getState());
            Assertions.assertTrue(requestCount.get() <= 3, "Circuit breaker should trip quickly on consecutive 500 errors");
        }
        finally
        {
            errorServer.stop(0);
        }
    }

    @Test
    public void testRunDirectoryUploaderUploadsExistingRunFolderAndAttachments() throws Exception
    {
        final List<String> receivedPaths = new CopyOnWriteArrayList<>();
        final HttpServer server = startMockServer(receivedPaths, 0L, 200);
        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            final Path runDir = tempDir.resolve("offline-run-77");
            final Path classDir = runDir.resolve("Checkout").resolve("OfflineCheckoutTest");
            Files.createDirectories(classDir);
            Files.writeString(runDir.resolve("run.json"), "{}", StandardCharsets.UTF_8);
            Files.writeString(runDir.resolve("batch.json"), "{}", StandardCharsets.UTF_8);
            Files.writeString(classDir.resolve("console-execution-1.json"), "{\"id\":\"offline-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);
            Files.writeString(classDir.resolve("console-execution-2.json"), "{\"id\":\"offline-2\",\"status\":\"passed\"}", StandardCharsets.UTF_8);
            Files.writeString(classDir.resolve("execution.log"), "offline log", StandardCharsets.UTF_8);

            final int uploaded = RunDirectoryUploader.uploadRunDirectory(runDir, List.of(url));
            Assertions.assertEquals(2, uploaded);
            Assertions.assertTrue(receivedPaths.contains("POST /api/v1/runs/start"));
            Assertions.assertEquals(2L, receivedPaths.stream().filter(p -> p.equals("POST /api/v1/runs/offline-run-77/executions")).count());
            Assertions.assertEquals(1L, receivedPaths.stream().filter(p -> p.equals("POST /api/v1/runs/offline-run-77/attachments")).count(),
                "Sibling attachment should only be uploaded once across multiple executions in the same folder");
            Assertions.assertTrue(receivedPaths.contains("POST /api/v1/runs/offline-run-77/finish"));
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testHttp4xxAttachmentRejectionDoesNotTripCircuitBreaker() throws Exception
    {
        final List<String> receivedPaths = new CopyOnWriteArrayList<>();
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            receivedPaths.add(exchange.getRequestMethod() + " " + path);
            exchange.getRequestBody().readAllBytes();
            final int status = path.endsWith("/attachments") ? 413 : 200;
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            final Path execJson1 = tempDir.resolve("exec-1.json");
            final Path execJson2 = tempDir.resolve("exec-2.json");
            final Path hugeVideo = tempDir.resolve("video-1.mp4");
            Files.writeString(execJson1, "{\"id\":\"e1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);
            Files.writeString(execJson2, "{\"id\":\"e2\",\"status\":\"passed\"}", StandardCharsets.UTF_8);
            Files.writeString(hugeVideo, "fake-video-bytes", StandardCharsets.UTF_8);

            final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
                List.of(url), 1000, 3000, 3000, 10000, 50, false
            );

            dispatcher.enqueueExecution("run-413", "VideoTest", "VideoTest#1", execJson1, List.of(hugeVideo));
            dispatcher.enqueueExecution("run-413", "VideoTest", "VideoTest#2", execJson2, List.of());
            dispatcher.flushAndShutdown();

            final EndpointUploadWorker worker = dispatcher.getWorkers().getFirst();
            Assertions.assertEquals(EndpointUploadWorker.EndpointState.HEALTHY, worker.getState());
            Assertions.assertEquals(1, worker.getRejectedAttachmentCount());
            Assertions.assertEquals(2L, receivedPaths.stream().filter(p -> p.equals("POST /api/v1/runs/run-413/executions")).count());
            Assertions.assertTrue(receivedPaths.contains("POST /api/v1/runs/run-413/finish"));
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testAreaNameAndNestedRelativeAttachmentPathPreservedInMultipartUpload() throws Exception
    {
        final List<String> capturedBodies = new CopyOnWriteArrayList<>();
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            final byte[] body = exchange.getRequestBody().readAllBytes();
            if (exchange.getRequestURI().getPath().endsWith("/attachments"))
            {
                capturedBodies.add(new String(body, StandardCharsets.UTF_8));
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            final Path classDir = tempDir.resolve("Checkout").resolve("NestedTest");
            final Path screenshotsDir = classDir.resolve("screenshots");
            Files.createDirectories(screenshotsDir);
            final Path execJson = classDir.resolve("console-execution-1.json");
            final Path screenshot = screenshotsDir.resolve("step1.png");
            Files.writeString(execJson, "{\"id\":\"nested-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);
            Files.writeString(screenshot, "png-data", StandardCharsets.UTF_8);

            final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
                List.of(url), 1000, 3000, 3000, 10000, 50, false
            );
            dispatcher.enqueueExecution(
                "run-nested-1",
                "Checkout",
                "NestedTest",
                "NestedTest#1",
                "Nightly",
                "STG",
                "ci",
                execJson,
                classDir,
                List.of(screenshot)
            );
            dispatcher.flushAndShutdown();

            Assertions.assertEquals(1, capturedBodies.size());
            final String multipartBody = capturedBodies.getFirst();
            Assertions.assertTrue(multipartBody.contains("name=\"areaName\"\r\n\r\nCheckout"));
            Assertions.assertTrue(multipartBody.contains("name=\"testClass\"\r\n\r\nNestedTest"));
            Assertions.assertTrue(multipartBody.contains("name=\"filename\"\r\n\r\nscreenshots/step1.png"));
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testRunDirectoryUploaderReadsBatchJsonAndNestedAreaAndCliWorks() throws Exception
    {
        final List<String> capturedStarts = new CopyOnWriteArrayList<>();
        final List<String> capturedAttachments = new CopyOnWriteArrayList<>();
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (path.equals("/api/v1/runs/start"))
            {
                capturedStarts.add(body);
            }
            else if (path.endsWith("/attachments"))
            {
                capturedAttachments.add(body);
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            final Path runDir = tempDir.resolve("cli-run-88");
            final Path classDir = runDir.resolve("Checkout").resolve("CliCheckoutTest");
            final Path nestedDir = classDir.resolve("screenshots");
            Files.createDirectories(nestedDir);
            Files.writeString(runDir.resolve("batch.json"), "{\"name\":\"Nightly-Batch\",\"environment\":\"PROD\"}", StandardCharsets.UTF_8);
            Files.writeString(classDir.resolve("console-execution-1.json"), "{\"id\":\"cli-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);
            Files.writeString(nestedDir.resolve("step1.png"), "img-bytes", StandardCharsets.UTF_8);

            final int exitCode = RunDirectoryUploader.runCli(new String[] { "--run-dir", runDir.toString(), "--endpoints", url });
            Assertions.assertEquals(0, exitCode);
            Assertions.assertEquals(1, RunDirectoryUploader.runCli(new String[] {}));

            Assertions.assertEquals(1, capturedStarts.size());
            Assertions.assertTrue(capturedStarts.getFirst().contains("Nightly-Batch"));
            Assertions.assertTrue(capturedStarts.getFirst().contains("PROD"));
            Assertions.assertEquals(1, capturedAttachments.size());
            Assertions.assertTrue(capturedAttachments.getFirst().contains("name=\"areaName\"\r\n\r\nCheckout"));
            Assertions.assertTrue(capturedAttachments.getFirst().contains("name=\"filename\"\r\n\r\nscreenshots/step1.png"));
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testConcurrentEnqueueSendsStartRunBeforeExecutionAndFlushesCleanly() throws Exception
    {
        final List<String> receivedPaths = new CopyOnWriteArrayList<>();
        final HttpServer server = startMockServer(receivedPaths, 10L, 200);
        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            final Path execJson = tempDir.resolve("concurrent-exec.json");
            Files.writeString(execJson, "{\"id\":\"conc\",\"status\":\"passed\"}", StandardCharsets.UTF_8);

            final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
                List.of(url), 1000, 3000, 3000, 15000, 100, false
            );

            final int threads = 8;
            final CountDownLatch ready = new CountDownLatch(threads);
            final CountDownLatch startGate = new CountDownLatch(1);
            final ExecutorService pool = Executors.newFixedThreadPool(threads);
            final List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++)
            {
                final int idx = i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try
                    {
                        startGate.await(5, TimeUnit.SECONDS);
                    }
                    catch (final InterruptedException ignored)
                    {
                        Thread.currentThread().interrupt();
                    }
                    dispatcher.enqueueExecution("run-conc-1", "ConcTest", "ConcTest#" + idx, execJson, List.of());
                }));
            }
            ready.await(5, TimeUnit.SECONDS);
            startGate.countDown();
            for (final Future<?> f : futures)
            {
                f.get(10, TimeUnit.SECONDS);
            }
            pool.shutdown();
            dispatcher.flushAndShutdown();

            final int startIdx = receivedPaths.indexOf("POST /api/v1/runs/start");
            final int firstExecIdx = receivedPaths.indexOf("POST /api/v1/runs/run-conc-1/executions");
            Assertions.assertTrue(startIdx >= 0, "START_RUN must be sent");
            Assertions.assertTrue(firstExecIdx > startIdx, "START_RUN must precede every EXECUTION");
            Assertions.assertEquals(
                (long) threads,
                receivedPaths.stream().filter(p -> p.equals("POST /api/v1/runs/run-conc-1/executions")).count()
            );
            Assertions.assertTrue(receivedPaths.contains("POST /api/v1/runs/run-conc-1/finish"));
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testRunDirectoryUploaderDoesNotStealSubdirectoryAttachmentsFromFlatRootExecution() throws Exception
    {
        final List<String> capturedAttachments = new CopyOnWriteArrayList<>();
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (path.endsWith("/attachments"))
            {
                capturedAttachments.add(body);
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            final Path runDir = tempDir.resolve("mixed-root-run-5");
            final Path classDir = runDir.resolve("Checkout").resolve("ClassA");
            final Path screenshotsDir = classDir.resolve("screenshots");
            Files.createDirectories(screenshotsDir);

            Files.writeString(runDir.resolve("root-exec.json"), "{\"id\":\"root-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);
            Files.writeString(runDir.resolve("root-note.txt"), "root note", StandardCharsets.UTF_8);
            Files.writeString(classDir.resolve("console-execution-1.json"), "{\"id\":\"class-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);
            Files.writeString(screenshotsDir.resolve("step1.png"), "class-a-screenshot", StandardCharsets.UTF_8);

            final int uploaded = RunDirectoryUploader.uploadRunDirectory(runDir, List.of(url));
            Assertions.assertEquals(2, uploaded);
            Assertions.assertEquals(2, capturedAttachments.size());

            Assertions.assertTrue(
                capturedAttachments.stream().anyMatch(b ->
                    b.contains("name=\"testClass\"\r\n\r\nDefaultClass") && b.contains("name=\"filename\"\r\n\r\nroot-note.txt")),
                "Root execution should only upload direct root attachments"
            );
            Assertions.assertTrue(
                capturedAttachments.stream().anyMatch(b ->
                    b.contains("name=\"areaName\"\r\n\r\nCheckout")
                    && b.contains("name=\"testClass\"\r\n\r\nClassA")
                    && b.contains("name=\"filename\"\r\n\r\nscreenshots/step1.png")),
                "ClassA's nested screenshot must be uploaded under Checkout/ClassA, not stolen by DefaultClass"
            );
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testRunCliReturnsNonZeroOnUnreachableEndpointAndStreamsBinaryAttachment() throws Exception
    {
        final Path deadRunDir = tempDir.resolve("dead-cli-run");
        final Path deadClassDir = deadRunDir.resolve("DeadTest");
        Files.createDirectories(deadClassDir);
        Files.writeString(deadClassDir.resolve("console-execution-1.json"), "{\"id\":\"dead-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);

        Assertions.assertEquals(1, RunDirectoryUploader.runCli(new String[] { "--run-dir", deadRunDir.toString(), "--endpoints", "http://127.0.0.1:1" }));
        Assertions.assertEquals(0, RunDirectoryUploader.uploadRunDirectory(deadRunDir, List.of("http://127.0.0.1:1")));

        final ByteArrayOutputStream capturedBinaryBody = new ByteArrayOutputStream();
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            final byte[] body = exchange.getRequestBody().readAllBytes();
            if (exchange.getRequestURI().getPath().endsWith("/attachments"))
            {
                capturedBinaryBody.writeBytes(body);
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            final Path runDir = tempDir.resolve("stream-binary-run");
            final Path classDir = runDir.resolve("StreamTest");
            Files.createDirectories(classDir);
            final Path execJson = classDir.resolve("console-execution-1.json");
            Files.writeString(execJson, "{\"id\":\"stream-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);

            final byte[] syntheticPayload = new byte[1024 * 1024];
            for (int i = 0; i < syntheticPayload.length; i++)
            {
                syntheticPayload[i] = (byte) (i & 0xFF);
            }
            final Path videoPath = classDir.resolve("video-1.mp4");
            Files.write(videoPath, syntheticPayload);

            final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
                List.of(url), 1000, 3000, 10000, 3000, 15000, 50, false
            );
            dispatcher.enqueueExecution("run-stream-1", "StreamTest", "StreamTest#1", execJson, List.of(videoPath));
            dispatcher.flushAndShutdown();

            final byte[] bodyBytes = capturedBinaryBody.toByteArray();
            Assertions.assertTrue(bodyBytes.length > syntheticPayload.length,
                "Streamed multipart upload must include the full binary attachment payload");
            final String bodyPrefix = new String(bodyBytes, 0, Math.min(512, bodyBytes.length), StandardCharsets.UTF_8);
            Assertions.assertTrue(bodyPrefix.contains("name=\"filename\"\r\n\r\nvideo-1.mp4"));
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testSlowStreamingAttachmentResetsIdleDrainTimeoutWithoutAbort() throws Exception
    {
        final List<String> receivedPaths = new CopyOnWriteArrayList<>();
        final AtomicInteger totalAttachmentBytes = new AtomicInteger(0);
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            receivedPaths.add(exchange.getRequestMethod() + " " + path);
            try (final InputStream in = exchange.getRequestBody())
            {
                final byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) != -1)
                {
                    if (path.endsWith("/attachments"))
                    {
                        totalAttachmentBytes.addAndGet(n);
                        try
                        {
                            Thread.sleep(15L);
                        }
                        catch (final InterruptedException ignored)
                        {
                            Thread.currentThread().interrupt();
                        }
                    }
                }
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            final Path classDir = tempDir.resolve("SlowStreamTest");
            Files.createDirectories(classDir);
            final Path execJson = classDir.resolve("console-execution-1.json");
            Files.writeString(execJson, "{\"id\":\"slow-stream-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);

            // >1 MB triggers streaming path; 4 MB with throttled reads outlasts 500ms idle drain timeout
            final byte[] payload = new byte[4 * 1024 * 1024];
            final Path videoPath = classDir.resolve("large-video.mp4");
            Files.write(videoPath, payload);

            final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
                List.of(url), 1000, 5000, 15000, 500, 15000, 50, false
            );
            dispatcher.enqueueExecution("run-slow-stream-1", "SlowStreamTest", "SlowStreamTest#1", execJson, List.of(videoPath));
            dispatcher.flushAndShutdown();

            Assertions.assertTrue(totalAttachmentBytes.get() > payload.length);
            Assertions.assertTrue(receivedPaths.contains("POST /api/v1/runs/run-slow-stream-1/finish"));
            Assertions.assertEquals(1, dispatcher.getWorkers().getFirst().getSucceededExecutionCount());
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testFinishRunStillDeliveredWhenExecutionQueueIsFull() throws Exception
    {
        final List<String> receivedPaths = new CopyOnWriteArrayList<>();
        final HttpServer server = startMockServer(receivedPaths, 25L, 200);
        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            final Path execJson = tempDir.resolve("queue-full-exec.json");
            Files.writeString(execJson, "{\"id\":\"qf-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);

            final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
                List.of(url), 1000, 3000, 3000, 5000, 15000, 2, false
            );
            for (int i = 1; i <= 6; i++)
            {
                dispatcher.enqueueExecution("run-qfull-1", "QFullTest", "QFullTest#" + i, execJson, List.of());
            }
            dispatcher.flushAndShutdown();

            Assertions.assertTrue(receivedPaths.contains("POST /api/v1/runs/run-qfull-1/finish"),
                "FINISH_RUN must not be dropped even when execution queue reached capacity");
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testHttp4xxExecutionRejectionDoesNotTripCircuitBreaker() throws Exception
    {
        final List<String> acceptedExecs = new CopyOnWriteArrayList<>();
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            final int status;
            if (path.endsWith("/executions") && body.contains("bad-exec"))
            {
                status = 400;
            }
            else
            {
                status = 200;
                if (path.endsWith("/executions"))
                {
                    acceptedExecs.add(body);
                }
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            final Path badJson1 = tempDir.resolve("bad-1.json");
            final Path badJson2 = tempDir.resolve("bad-2.json");
            final Path goodJson = tempDir.resolve("good-1.json");
            Files.writeString(badJson1, "{\"id\":\"bad-exec-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);
            Files.writeString(badJson2, "{\"id\":\"bad-exec-2\",\"status\":\"passed\"}", StandardCharsets.UTF_8);
            Files.writeString(goodJson, "{\"id\":\"good-exec-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);

            final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
                List.of(url), 1000, 3000, 3000, 5000, 15000, 50, false
            );
            dispatcher.enqueueExecution("run-400", "BadTest", "BadTest#1", badJson1, List.of());
            dispatcher.enqueueExecution("run-400", "BadTest", "BadTest#2", badJson2, List.of());
            dispatcher.enqueueExecution("run-400", "GoodTest", "GoodTest#3", goodJson, List.of());
            dispatcher.flushAndShutdown();

            final EndpointUploadWorker worker = dispatcher.getWorkers().getFirst();
            Assertions.assertEquals(EndpointUploadWorker.EndpointState.HEALTHY, worker.getState());
            Assertions.assertEquals(2, worker.getRejectedExecutionCount());
            Assertions.assertEquals(1, worker.getSucceededExecutionCount());
            Assertions.assertEquals(1, acceptedExecs.size());
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testRunDirectoryUploaderHandlesLargeBatchBeyondQueueCapacityAndCustomJsonAttachments() throws Exception
    {
        final List<String> executionBodies = new CopyOnWriteArrayList<>();
        final List<String> attachmentBodies = new CopyOnWriteArrayList<>();
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (path.endsWith("/executions"))
            {
                executionBodies.add(body);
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
        server.start();
        System.setProperty("neodymium.ai.report.upload.queueCapacity", "3");
        AiConfiguration.resetInstance();
        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            final Path runDir = tempDir.resolve("large-json-att-run-9");
            final Path classDir = runDir.resolve("Checkout").resolve("tests_checkout_guest.yaml");
            final Path nestedAttDir = classDir.resolve("attachments");
            Files.createDirectories(nestedAttDir);

            // Custom JSON attachments: one nested under attachments/, one sibling referenced by attachments[]
            Files.writeString(nestedAttDir.resolve("nested-api.json"), "{\"id\":\"api-1\",\"status\":\"200\"}", StandardCharsets.UTF_8);
            Files.writeString(classDir.resolve("sibling-payload.json"), "{\"id\":\"sib-1\",\"status\":\"ok\"}", StandardCharsets.UTF_8);

            for (int i = 1; i <= 8; i++)
            {
                final String execJson = """
                    {
                      "id": "batch-exec-%d",
                      "testClass": "tests/checkout/guest.yaml",
                      "status": "passed",
                      "attachments": [
                        { "name": "sibling-payload.json", "path": "sibling-payload.json", "type": "json" },
                        { "name": "nested-api.json", "path": "attachments/nested-api.json", "type": "json" }
                      ]
                    }
                    """.formatted(i);
                Files.writeString(classDir.resolve("console-execution-" + i + ".json"), execJson, StandardCharsets.UTF_8);
            }

            final int delivered = RunDirectoryUploader.uploadRunDirectory(runDir, List.of(url));
            Assertions.assertEquals(8, delivered, "All 8 executions must upload despite queueCapacity=3");
            Assertions.assertEquals(8, executionBodies.size(), "Custom JSON attachments must not be uploaded as executions");
            Assertions.assertTrue(
                attachmentBodies.stream().anyMatch(b ->
                    b.contains("name=\"testClass\"\r\n\r\ntests_checkout_guest.yaml")
                    && b.contains("name=\"filename\"\r\n\r\nattachments/nested-api.json")),
                "Nested JSON attachment must be uploaded as an attachment"
            );
            Assertions.assertTrue(
                attachmentBodies.stream().anyMatch(b ->
                    b.contains("name=\"filename\"\r\n\r\nsibling-payload.json")),
                "Sibling JSON attachment declared in attachments[] must be uploaded as an attachment"
            );
        }
        finally
        {
            System.clearProperty("neodymium.ai.report.upload.queueCapacity");
            AiConfiguration.resetInstance();
            server.stop(0);
        }
    }

    @Test
    public void testRunDirectoryUploaderCliFailsWhenAttachmentIsRejectedWith413() throws Exception
    {
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            exchange.getRequestBody().readAllBytes();
            final int status = path.endsWith("/attachments") ? 413 : 200;
            final byte[] resp = "{\"status\":\"ERR\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();

        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            final Path runDir = tempDir.resolve("rejected-att-cli-run");
            final Path classDir = runDir.resolve("VideoFailTest");
            Files.createDirectories(classDir);
            Files.writeString(classDir.resolve("console-execution-1.json"), "{\"id\":\"rej-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);
            Files.writeString(classDir.resolve("video-1.mp4"), "oversized-video-bytes", StandardCharsets.UTF_8);

            final int exitCode = RunDirectoryUploader.runCli(new String[] { "--run-dir", runDir.toString(), "--endpoints", url });
            Assertions.assertEquals(1, exitCode, "CLI upload must fail with exit code 1 when attachments are rejected");
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testRunDirectoryUploaderSanitizesAreaNameWithColonFromFlatExecutionJson() throws Exception
    {
        final List<String> attachmentBodies = new CopyOnWriteArrayList<>();
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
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
        server.start();

        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            final Path runDir = tempDir.resolve("colon-area-cli-run");
            final Path classDir = runDir.resolve("FlatColonTest");
            Files.createDirectories(classDir);
            Files.writeString(
                classDir.resolve("console-execution-1.json"),
                "{\"id\":\"colon-1\",\"areaName\":\"Region: EU\",\"testClass\":\"FlatColonTest\",\"status\":\"passed\"}",
                StandardCharsets.UTF_8
            );
            Files.writeString(classDir.resolve("execution.log"), "colon-area-log", StandardCharsets.UTF_8);

            final int exitCode = RunDirectoryUploader.runCli(new String[] { "--run-dir", runDir.toString(), "--endpoints", url });
            Assertions.assertEquals(0, exitCode);
            Assertions.assertTrue(
                attachmentBodies.stream().anyMatch(b -> b.contains("name=\"areaName\"\r\n\r\nRegion_ EU")),
                "areaName from flat execution JSON must be sanitized before multipart upload"
            );
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testMissingExecutionJsonSkipsWithoutTrippingBreakerOrCountingSuccess() throws Exception
    {
        final List<String> receivedPaths = new CopyOnWriteArrayList<>();
        final HttpServer server = startMockServer(receivedPaths, 0L, 200);
        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            final Path missingJson = tempDir.resolve("does-not-exist.json");
            final Path validJson = tempDir.resolve("valid-exec.json");
            Files.writeString(validJson, "{\"id\":\"valid-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);

            final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
                List.of(url), 2000, 3000, 3000, 10000, 10, false
            );
            dispatcher.enqueueExecution("run-missing-json", "MissingTest", "MissingTest#1", missingJson, List.of());
            dispatcher.enqueueExecution("run-missing-json", "ValidTest", "ValidTest#1", validJson, List.of());
            dispatcher.flushAndShutdown();

            final EndpointUploadWorker worker = dispatcher.getWorkers().getFirst();
            Assertions.assertEquals(EndpointUploadWorker.EndpointState.HEALTHY, worker.getState());
            Assertions.assertEquals(1, worker.getSucceededExecutionCount(), "Missing JSON execution must not increment succeededExecutionCount");
            Assertions.assertEquals(0, worker.getFailedTaskCount());
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testLargeDisappearedAttachmentDoesNotTripBreakerAndTagsAreaYamlClassResolve() throws Exception
    {
        final List<String> attachmentBodies = new CopyOnWriteArrayList<>();
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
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
        server.start();

        try
        {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort();
            // 1. >1MB attachment upload succeeds, and >1MB attachment deleted right before worker reads it does not trip breaker
            final Path execJson1 = tempDir.resolve("exec-large-ok.json");
            Files.writeString(execJson1, "{\"id\":\"large-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);
            final Path bigFile = tempDir.resolve("streaming-video.mp4");
            Files.write(bigFile, new byte[1200 * 1024]);

            final Path execJson2 = tempDir.resolve("exec-large-vanish.json");
            Files.writeString(execJson2, "{\"id\":\"large-2\",\"status\":\"passed\"}", StandardCharsets.UTF_8);
            final Path vanishingBigFile = tempDir.resolve("vanishing-video.mp4");
            Files.write(vanishingBigFile, new byte[1200 * 1024]);

            final HttpServer vanishServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            vanishServer.createContext("/", exchange -> {
                final String path = exchange.getRequestURI().getPath();
                final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if (path.endsWith("/executions") && body.contains("\"large-2\""))
                {
                    Files.deleteIfExists(vanishingBigFile);
                }
                if (path.endsWith("/attachments"))
                {
                    attachmentBodies.add(body);
                }
                final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, resp.length);
                exchange.getResponseBody().write(resp);
                exchange.close();
            });
            vanishServer.start();
            try
            {
                final String vanishUrl = "http://127.0.0.1:" + vanishServer.getAddress().getPort();
                final RemoteResultUploadDispatcher dispatcher = new RemoteResultUploadDispatcher(
                    List.of(vanishUrl), 2000, 3000, 5000, 3000, 10000, 10, false
                );
                dispatcher.enqueueExecution("run-large", "VideoTest", "VideoTest#1", execJson1, List.of(bigFile));
                dispatcher.enqueueExecution("run-large", "VideoTest", "VideoTest#2", execJson2, List.of(vanishingBigFile));
                dispatcher.flushAndShutdown();

                final EndpointUploadWorker worker = dispatcher.getWorkers().getFirst();
                Assertions.assertEquals(EndpointUploadWorker.EndpointState.HEALTHY, worker.getState());
                Assertions.assertEquals(2, worker.getSucceededExecutionCount());
                Assertions.assertEquals(0, worker.getFailedTaskCount());
                Assertions.assertEquals(1, attachmentBodies.size());
            }
            finally
            {
                vanishServer.stop(0);
            }

            // 2. RunDirectoryUploader extracts tags.area (with @ stripped) and resolves testClass="yaml" via playbookFile
            attachmentBodies.clear();
            final Path runDir = tempDir.resolve("run-tags-yaml");
            final Path classDir = runDir.resolve("Aura_tests_checkout_guest_yaml_Test");
            Files.createDirectories(classDir);
            Files.writeString(
                classDir.resolve("console-execution-1.json"),
                """
                {
                  "id": "yaml-tag-1",
                  "testClass": "yaml",
                  "playbookFile": "tests/checkout/guest.yaml",
                  "tags": { "area": ["@Checkout"] },
                  "status": "passed"
                }
                """,
                StandardCharsets.UTF_8
            );
            Files.writeString(classDir.resolve("execution.log"), "yaml-tag-log", StandardCharsets.UTF_8);

            final int exitCode = RunDirectoryUploader.runCli(new String[] { "--run-dir", runDir.toString(), "--endpoints", url });
            Assertions.assertEquals(0, exitCode);
            Assertions.assertTrue(
                attachmentBodies.stream().anyMatch(b ->
                    b.contains("name=\"areaName\"\r\n\r\nCheckout")
                    && b.contains("name=\"testClass\"\r\n\r\ntests_checkout_guest.yaml")),
                "RunDirectoryUploader must resolve tags.area (without @) and playbookFile when testClass='yaml'"
            );

            // 3. Multi-area / multi-index executions in one class dir get scoped attachments & 0-byte file succeeds
            attachmentBodies.clear();
            final Path multiDir = tempDir.resolve("run-multi-scope-cli");
            final Path sharedClassDir = multiDir.resolve("Aura_MultiAreaRunner");
            Files.createDirectories(sharedClassDir);
            Files.writeString(
                sharedClassDir.resolve("console-execution-1.json"),
                """
                {
                  "id": "yaml-multi-1",
                  "testClass": "yaml",
                  "playbookFile": "tests/alpha/first.yaml",
                  "tags": { "area": ["Alpha"] },
                  "status": "passed"
                }
                """,
                StandardCharsets.UTF_8
            );
            Files.writeString(
                sharedClassDir.resolve("console-execution-2.json"),
                """
                {
                  "id": "yaml-multi-2",
                  "testClass": "yaml",
                  "playbookFile": "tests/beta/second.yaml",
                  "tags": { "area": ["Beta"] },
                  "status": "passed"
                }
                """,
                StandardCharsets.UTF_8
            );
            Files.writeString(sharedClassDir.resolve("execution.log"), "default-idx1-log", StandardCharsets.UTF_8);
            Files.writeString(sharedClassDir.resolve("execution-1.log"), "log-for-exec-1", StandardCharsets.UTF_8);
            Files.writeString(sharedClassDir.resolve("execution-2.log"), "log-for-exec-2", StandardCharsets.UTF_8);
            Files.write(sharedClassDir.resolve("empty-marker.txt"), new byte[0]);

            final int multiExitCode = RunDirectoryUploader.runCli(new String[] { "--run-dir", multiDir.toString(), "--endpoints", url });
            Assertions.assertEquals(0, multiExitCode);

            Assertions.assertTrue(
                attachmentBodies.stream().anyMatch(b ->
                    b.contains("name=\"areaName\"\r\n\r\nBeta")
                    && b.contains("name=\"testClass\"\r\n\r\ntests_beta_second.yaml")
                    && b.contains("execution-2.log")),
                "Execution 2 in Beta must receive execution-2.log (not dropped due to global seenAttachments)"
            );
            Assertions.assertFalse(
                attachmentBodies.stream().anyMatch(b ->
                    b.contains("name=\"areaName\"\r\n\r\nAlpha")
                    && b.contains("execution-2.log")),
                "Execution 1 in Alpha must not steal execution-2.log"
            );
            Assertions.assertFalse(
                attachmentBodies.stream().anyMatch(b ->
                    b.contains("name=\"areaName\"\r\n\r\nBeta")
                    && b.contains("filename=\"execution.log\"")),
                "Execution 2 in Beta must not receive unindexed execution.log belonging to execution 1"
            );
            Assertions.assertTrue(
                attachmentBodies.stream().anyMatch(b ->
                    b.contains("name=\"areaName\"\r\n\r\nBeta")
                    && b.contains("empty-marker.txt")),
                "Zero-byte and shared attachments must still be scoped per (areaName, testClass)"
            );

            // 4. Multiple trailing slashes on endpoint URLs are normalized cleanly
            final EndpointUploadWorker slashWorker = new EndpointUploadWorker("http://127.0.0.1:8080///", 1000, 2000, 5000, 10);
            try
            {
                Assertions.assertEquals("http://127.0.0.1:8080", slashWorker.getEndpointUrl());
            }
            finally
            {
                slashWorker.flushAndShutdown(500, 1000);
            }
            try
            {
                System.setProperty("neodymium.ai.report.endpoints", " http://127.0.0.1:8080/// , http://127.0.0.1:9090// ");
                AiConfiguration.resetInstance();
                Assertions.assertEquals(
                    List.of("http://127.0.0.1:8080", "http://127.0.0.1:9090"),
                    AiConfiguration.getInstance().getReportUploadEndpoints()
                );
            }
            finally
            {
                System.clearProperty("neodymium.ai.report.endpoints");
                AiConfiguration.resetInstance();
            }
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testTransientStartRunFailureRecoversAndFourOhOneTripsBreaker() throws Exception
    {
        final AtomicInteger startAttempts = new AtomicInteger(0);
        final List<String> receivedPaths = new CopyOnWriteArrayList<>();
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            receivedPaths.add(exchange.getRequestMethod() + " " + path);
            exchange.getRequestBody().readAllBytes();
            final int status;
            if ("/api/v1/runs/start".equals(path) && startAttempts.incrementAndGet() == 1)
            {
                status = 500;
            }
            else
            {
                status = 200;
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();

        final HttpServer authFailServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        authFailServer.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            exchange.getRequestBody().readAllBytes();
            final int status = "/api/v1/health".equals(path) ? 200 : 401;
            final byte[] resp = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        authFailServer.start();

        try
        {
            final String okUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            final String authFailUrl = "http://127.0.0.1:" + authFailServer.getAddress().getPort();
            final Path execJson = tempDir.resolve("exec-start-retry.json");
            Files.writeString(execJson, "{\"id\":\"retry-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);

            // 1. Transient 1st START_RUN 500 recovers on subsequent EXECUTION
            final RemoteResultUploadDispatcher retryDispatcher = new RemoteResultUploadDispatcher(
                List.of(okUrl, okUrl + "///"), 1000, 3000, 3000, 5000, 15000, 20, false
            );
            Assertions.assertEquals(1, retryDispatcher.getWorkers().size(), "Duplicate endpoint URLs must be deduplicated");
            retryDispatcher.enqueueExecution("run-start-retry", "RetryTest", "RetryTest#1", execJson, List.of());
            retryDispatcher.flushAndShutdown();

            Assertions.assertEquals(2, startAttempts.get(), "Transient START_RUN failure must be retried before EXECUTION");
            Assertions.assertEquals(1, retryDispatcher.getWorkers().getFirst().getSucceededExecutionCount());
            Assertions.assertTrue(receivedPaths.contains("POST /api/v1/runs/run-start-retry/executions"));
            Assertions.assertTrue(receivedPaths.contains("POST /api/v1/runs/run-start-retry/finish"));

            // 2. 401/403/404/429 trip the circuit breaker rather than resetting consecutiveFailures
            final RemoteResultUploadDispatcher authDispatcher = new RemoteResultUploadDispatcher(
                List.of(authFailUrl), 1000, 3000, 3000, 5000, 15000, 20, false
            );
            authDispatcher.enqueueExecution("run-auth-fail", "AuthTest", "AuthTest#1", execJson, List.of());
            authDispatcher.enqueueExecution("run-auth-fail", "AuthTest", "AuthTest#2", execJson, List.of());
            authDispatcher.flushAndShutdown();

            Assertions.assertEquals(EndpointUploadWorker.EndpointState.TRIPPED, authDispatcher.getWorkers().getFirst().getState());

            // 3. describeUploadStatus redacts embedded userInfo and query tokens
            final RemoteResultUploadDispatcher redactedDispatcher = new RemoteResultUploadDispatcher(
                List.of("https://user:secret@example.org:8443/aura?token=xyz"), 1000, 2000, 2000, 5000, 10, false
            );
            final String statusLine = redactedDispatcher.describeUploadStatus();
            redactedDispatcher.flushAndShutdown();
            Assertions.assertTrue(statusLine.contains("https://example.org:8443/aura"));
            Assertions.assertFalse(statusLine.contains("secret"));
            Assertions.assertFalse(statusLine.contains("token=xyz"));
        }
        finally
        {
            server.stop(0);
            authFailServer.stop(0);
        }
    }

    @Test
    public void testDrainTimeoutInterruptsCleanlyAndRunDirUploaderHandlesFlatNestedSubdirsAndCliValidation() throws Exception
    {
        // 1. Drain timeout interrupts worker cleanly without calling shut-down HttpClient on remaining queued items
        final AtomicInteger execCallsAfterHealth = new AtomicInteger(0);
        final CountDownLatch slowExecEntered = new CountDownLatch(1);
        final HttpServer slowServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        slowServer.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            exchange.getRequestBody().readAllBytes();
            if (path.endsWith("/executions"))
            {
                execCallsAfterHealth.incrementAndGet();
                slowExecEntered.countDown();
                try
                {
                    Thread.sleep(3000L);
                }
                catch (final InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                }
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        slowServer.start();

        // 2. RunDirectoryUploader uploads nested attachment subdirs for flat-root execution JSONs & skips symlinks
        final List<String> uploadedFilenames = new CopyOnWriteArrayList<>();
        final HttpServer flatUploadServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        flatUploadServer.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (path.endsWith("/attachments"))
            {
                uploadedFilenames.add(body);
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        flatUploadServer.start();

        try
        {
            final String slowUrl = "http://127.0.0.1:" + slowServer.getAddress().getPort();
            final Path execJson = tempDir.resolve("exec-drain-interrupt.json");
            Files.writeString(execJson, "{\"id\":\"drain-1\",\"status\":\"passed\"}", StandardCharsets.UTF_8);

            final RemoteResultUploadDispatcher drainDispatcher = new RemoteResultUploadDispatcher(
                List.of(slowUrl), 1000, 15000, 15000, 500, 1000, 20, false
            );
            drainDispatcher.enqueueExecution("run-drain-int", "SlowTest", "SlowTest#1", execJson, List.of());
            Assertions.assertTrue(slowExecEntered.await(5, TimeUnit.SECONDS));
            drainDispatcher.enqueueExecution("run-drain-int", "SlowTest", "SlowTest#2", execJson, List.of());
            drainDispatcher.enqueueExecution("run-drain-int", "SlowTest", "SlowTest#3", execJson, List.of());
            drainDispatcher.flushAndShutdown();

            Assertions.assertEquals(1, execCallsAfterHealth.get(), "Interrupted worker must stop instead of hitting remaining queued tasks");
            Assertions.assertNotEquals(EndpointUploadWorker.EndpointState.TRIPPED, drainDispatcher.getWorkers().getFirst().getState());

            final Path flatRunDir = tempDir.resolve("run-flat-nested-atts");
            Files.createDirectories(flatRunDir.resolve("screenshots"));
            Files.writeString(
                flatRunDir.resolve("console-execution-1.json"),
                "{\"id\":\"flat-1\",\"testClass\":\"FlatNestedTest\",\"status\":\"passed\"}",
                StandardCharsets.UTF_8
            );
            Files.writeString(flatRunDir.resolve("screenshots/step1.png"), "png-bytes", StandardCharsets.UTF_8);
            try
            {
                Files.createSymbolicLink(flatRunDir.resolve("loop-link"), flatRunDir);
            }
            catch (final IOException | UnsupportedOperationException ignored)
            {
            }

            final String flatUrl = "http://127.0.0.1:" + flatUploadServer.getAddress().getPort();
            final int cliOk = RunDirectoryUploader.runCli(new String[] { "--run-dir", flatRunDir.toString(), "--endpoints", flatUrl });
            Assertions.assertEquals(0, cliOk);
            Assertions.assertTrue(
                uploadedFilenames.stream().anyMatch(b -> b.contains("name=\"filename\"\r\n\r\nscreenshots/step1.png")),
                "Flat-root execution JSON must still upload nested screenshots/step1.png"
            );

            // Missing flag value must fail cleanly instead of swallowing next flag
            Assertions.assertEquals(1, RunDirectoryUploader.runCli(new String[] { "--run-dir", "--endpoints", flatUrl }));
            // Filesystem root must return exit code 1 cleanly without crashing
            Assertions.assertEquals(1, RunDirectoryUploader.runCli(new String[] { "--run-dir", "/", "--endpoints", flatUrl }));

            // EndpointUploadWorker display URL & thread name must redact credentials/query tokens
            final EndpointUploadWorker secretWorker = new EndpointUploadWorker(
                "https://user:secret@example.org:8443/aura?token=xyz", 1000, 2000, 5000, 10
            );
            try
            {
                Assertions.assertEquals("https://example.org:8443/aura", secretWorker.getDisplayEndpointUrl());
            }
            finally
            {
                secretWorker.flushAndShutdown(500, 1000);
            }

            // Cross-directory ../OtherClass/exec.json attachment reference must NOT drop OtherClass/exec.json
            final List<String> crossClassExecPaths = new CopyOnWriteArrayList<>();
            final HttpServer crossClassServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            crossClassServer.createContext("/", exchange -> {
                final String path = exchange.getRequestURI().getPath();
                exchange.getRequestBody().readAllBytes();
                if (path.endsWith("/executions"))
                {
                    crossClassExecPaths.add(path);
                }
                final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, resp.length);
                exchange.getResponseBody().write(resp);
                exchange.close();
            });
            crossClassServer.start();
            try
            {
                final Path crossRun = tempDir.resolve("run-cross-class-att-ref");
                final Path classA = crossRun.resolve("ClassA");
                final Path classB = crossRun.resolve("ClassB");
                Files.createDirectories(classA);
                Files.createDirectories(classB);
                Files.writeString(
                    classA.resolve("console-execution-1.json"),
                    "{\"id\":\"a1\",\"testClass\":\"ClassA\",\"status\":\"passed\",\"attachments\":[{\"path\":\"../ClassB/console-execution-1.json\"}]}",
                    StandardCharsets.UTF_8
                );
                Files.writeString(
                    classB.resolve("console-execution-1.json"),
                    "{\"id\":\"b1\",\"testClass\":\"ClassB\",\"status\":\"passed\"}",
                    StandardCharsets.UTF_8
                );
                final String crossUrl = "http://127.0.0.1:" + crossClassServer.getAddress().getPort();
                Assertions.assertEquals(0, RunDirectoryUploader.runCli(new String[] { "--run-dir", crossRun.toString(), "--endpoints", crossUrl }));
                Assertions.assertEquals(2, crossClassExecPaths.size(), "Cross-directory ../ path must not drop sibling ClassB execution JSON");
            }
            finally
            {
                crossClassServer.stop(0);
            }
        }
        finally
        {
            slowServer.stop(0);
            flatUploadServer.stop(0);
        }
    }

    @Test
    public void testRedactEndpointUrlHandlesUnderscoreHostCredentialsAndMalformedUri()
    {
        Assertions.assertEquals(
            "http://aura_manager:8080/base",
            EndpointUploadWorker.redactEndpointUrl("http://user:secret@aura_manager:8080/base?token=xyz#frag")
        );
        Assertions.assertEquals(
            "http://host:8080/x",
            EndpointUploadWorker.redactEndpointUrl("http://user:p@ss word@host:8080/x?k=v")
        );
        Assertions.assertEquals(
            "https://example.com:8443/sub",
            EndpointUploadWorker.redactEndpointUrl("https://user:pass@example.com:8443/sub?a=1#frag")
        );
    }

    @Test
    public void testRunDirectoryUploaderIsolatesMultiForkScopedArtifacts() throws Exception
    {
        final List<String> receivedExecBodies = new CopyOnWriteArrayList<>();
        final List<String> receivedAttachmentBodies = new CopyOnWriteArrayList<>();
        final HttpServer multiForkServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        multiForkServer.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (path.endsWith("/executions"))
            {
                receivedExecBodies.add(body);
            }
            else if (path.endsWith("/attachments"))
            {
                receivedAttachmentBodies.add(body);
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        multiForkServer.start();
        try
        {
            final Path runDir = tempDir.resolve("run_multi_fork_upload");
            final Path classDir = runDir.resolve("CheckoutForkTest");
            Files.createDirectories(classDir);

            final String token1 = "f1-p1001_aaaa-1-11111111";
            final String token2 = "f2-p1002_bbbb-1-22222222";
            Files.writeString(
                classDir.resolve("console-execution-" + token1 + ".json"),
                "{\"id\":\"" + token1 + "\",\"testClass\":\"CheckoutForkTest\",\"datasetId\":\"ds1\",\"status\":\"passed\"}",
                StandardCharsets.UTF_8
            );
            Files.writeString(
                classDir.resolve("console-execution-" + token2 + ".json"),
                "{\"id\":\"" + token2 + "\",\"testClass\":\"CheckoutForkTest\",\"datasetId\":\"ds2\",\"status\":\"passed\"}",
                StandardCharsets.UTF_8
            );
            Files.writeString(classDir.resolve("execution-" + token1 + ".log"), "fork1-log", StandardCharsets.UTF_8);
            Files.writeString(classDir.resolve("execution-" + token2 + ".log"), "fork2-log", StandardCharsets.UTF_8);
            Files.writeString(classDir.resolve("playbook-" + token1 + ".yaml"), "steps: [fork1]", StandardCharsets.UTF_8);
            Files.writeString(classDir.resolve("playbook-" + token2 + ".yaml"), "steps: [fork2]", StandardCharsets.UTF_8);
            Files.writeString(classDir.resolve("video-" + token1 + ".mp4"), "fork1-mp4", StandardCharsets.UTF_8);
            Files.writeString(classDir.resolve("video-" + token2 + ".mp4"), "fork2-mp4", StandardCharsets.UTF_8);
            // Unindexed legacy files and lock/temp artifacts must not be uploaded for scoped multi-fork tokens
            Files.writeString(classDir.resolve("execution.log"), "legacy-unindexed-log", StandardCharsets.UTF_8);
            Files.writeString(classDir.resolve("playbook.yaml"), "legacy-unindexed-playbook", StandardCharsets.UTF_8);
            Files.writeString(classDir.resolve(".index.lock"), "", StandardCharsets.UTF_8);

            final String endpoint = "http://127.0.0.1:" + multiForkServer.getAddress().getPort();
            final int uploaded = RunDirectoryUploader.uploadRunDirectory(runDir, List.of(endpoint));
            Assertions.assertEquals(2, uploaded, "Both fork execution JSONs must be uploaded");
            Assertions.assertEquals(2, receivedExecBodies.size());
            Assertions.assertEquals(6, receivedAttachmentBodies.size(),
                "Expected exactly 3 scoped attachments per fork (log, playbook, video) and no unindexed/lock files");
            Assertions.assertFalse(
                receivedAttachmentBodies.stream().anyMatch(b ->
                    b.contains("filename=\"execution.log\"")
                        || b.contains("filename=\"playbook.yaml\"")
                        || b.contains("filename=\".index.lock\"")),
                "Scoped multi-fork executions must not upload unindexed legacy files or .index.lock"
            );
            Assertions.assertTrue(receivedAttachmentBodies.stream().anyMatch(b -> b.contains("video-" + token1 + ".mp4")));
            Assertions.assertTrue(receivedAttachmentBodies.stream().anyMatch(b -> b.contains("video-" + token2 + ".mp4")));
        }
        finally
        {
            multiForkServer.stop(0);
        }
    }

    private static HttpServer startMockServer(final List<String> receivedPaths, final long delayMs, final int statusCode) throws IOException
    {
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            receivedPaths.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
            exchange.getRequestBody().readAllBytes();
            if (delayMs > 0L)
            {
                try
                {
                    Thread.sleep(delayMs);
                }
                catch (final InterruptedException ignored)
                {
                    Thread.currentThread().interrupt();
                }
            }
            final byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(statusCode, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        return server;
    }
}
