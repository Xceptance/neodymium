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
import java.io.IOException;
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
