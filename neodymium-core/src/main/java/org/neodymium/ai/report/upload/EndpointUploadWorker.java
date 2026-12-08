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

import com.google.gson.JsonObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Isolated daemon worker dedicated to a single remote Aura Manager endpoint.
 * Maintains its own bounded queue and circuit breaker so an unreachable or slow endpoint
 * never blocks test execution or stalls other healthy endpoints.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public final class EndpointUploadWorker
{
    public enum EndpointState
    {
        UNKNOWN,
        HEALTHY,
        TRIPPED
    }

    private enum AttachmentUploadResult
    {
        OK,
        CLIENT_REJECTED,
        SERVER_ERROR
    }

    private static final Logger LOG = LoggerFactory.getLogger(EndpointUploadWorker.class);
    private static final int MAX_CONSECUTIVE_FAILURES = 2;
    private static final long DRAIN_LOG_INTERVAL_MS = 3000L;

    private final String endpointUrl;
    private final int connectTimeoutMs;
    private final int requestTimeoutMs;
    private final BlockingQueue<ResultUploadTask> queue;
    private final HttpClient httpClient;

    private final AtomicReference<EndpointState> state = new AtomicReference<>(EndpointState.UNKNOWN);
    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicInteger pendingCount = new AtomicInteger(0);
    private final AtomicInteger rejectedAttachmentCount = new AtomicInteger(0);
    private final AtomicLong lastProgressMs = new AtomicLong(System.currentTimeMillis());
    private final AtomicBoolean started = new AtomicBoolean(false);
    private final AtomicBoolean stopping = new AtomicBoolean(false);
    private final AtomicBoolean queueFullWarned = new AtomicBoolean(false);

    private final ReentrantLock progressLock = new ReentrantLock();
    private final Condition progressCondition = progressLock.newCondition();

    private volatile Thread workerThread;

    public EndpointUploadWorker(
        final String endpointUrl,
        final int connectTimeoutMs,
        final int requestTimeoutMs,
        final int queueCapacity)
    {
        this.endpointUrl = endpointUrl.endsWith("/") ? endpointUrl.substring(0, endpointUrl.length() - 1) : endpointUrl;
        this.connectTimeoutMs = Math.max(500, connectTimeoutMs);
        this.requestTimeoutMs = Math.max(1000, requestTimeoutMs);
        this.queue = new LinkedBlockingQueue<>(Math.max(1, queueCapacity));
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(this.connectTimeoutMs))
            .build();
    }

    public String getEndpointUrl()
    {
        return endpointUrl;
    }

    public EndpointState getState()
    {
        return state.get();
    }

    public int getPendingCount()
    {
        return pendingCount.get();
    }

    public int getRejectedAttachmentCount()
    {
        return rejectedAttachmentCount.get();
    }

    public boolean isStarted()
    {
        return started.get();
    }

    /**
     * Enqueues an upload task if the endpoint circuit breaker has not tripped.
     * Starts the daemon worker thread lazily on the first enqueued task.
     *
     * @param task the upload task to enqueue
     * @return {@code true} if queued, {@code false} if skipped because endpoint is tripped, stopping, or queue is full
     */
    public boolean enqueue(final ResultUploadTask task)
    {
        if (task == null)
        {
            return false;
        }
        progressLock.lock();
        try
        {
            if (stopping.get() || state.get() == EndpointState.TRIPPED)
            {
                return false;
            }
            if (!queue.offer(task))
            {
                if (queueFullWarned.compareAndSet(false, true))
                {
                    LOG.warn("[Aura Upload] Upload queue full for endpoint {} — dropping new tasks (results remain saved locally).", endpointUrl);
                }
                return false;
            }
            pendingCount.incrementAndGet();
            lastProgressMs.set(System.currentTimeMillis());
            progressCondition.signalAll();
            ensureThreadStarted();
            return true;
        }
        finally
        {
            progressLock.unlock();
        }
    }

    private void ensureThreadStarted()
    {
        if (started.compareAndSet(false, true))
        {
            final Thread t = new Thread(this::runLoop, "AuraResultUploader-" + sanitizeThreadName(endpointUrl));
            t.setDaemon(true);
            this.workerThread = t;
            t.start();
        }
    }

    private void runLoop()
    {
        while (!stopping.get() || !queue.isEmpty())
        {
            try
            {
                final ResultUploadTask task = queue.poll(250L, TimeUnit.MILLISECONDS);
                if (task == null)
                {
                    continue;
                }
                try
                {
                    if (state.get() != EndpointState.TRIPPED)
                    {
                        processTask(task);
                    }
                }
                finally
                {
                    pendingCount.decrementAndGet();
                    recordProgress();
                }
            }
            catch (final InterruptedException e)
            {
                Thread.currentThread().interrupt();
                break;
            }
            catch (final Throwable t)
            {
                LOG.warn("[Aura Upload] Unexpected error in upload worker for {}: {}", endpointUrl, t.getMessage());
            }
        }
    }

    private void processTask(final ResultUploadTask task)
    {
        if (state.get() == EndpointState.UNKNOWN)
        {
            if (!probeHealth())
            {
                tripCircuitBreaker("endpoint not reachable");
                return;
            }
            state.set(EndpointState.HEALTHY);
            recordProgress();
        }

        try
        {
            final boolean ok = switch (task.getType())
            {
                case START_RUN -> sendStartRun(task);
                case EXECUTION -> sendExecutionAndAttachments(task);
                case FINISH_RUN -> sendFinishRun(task);
            };

            if (ok)
            {
                consecutiveFailures.set(0);
                recordProgress();
            }
            else
            {
                handleFailure("HTTP non-2xx response", task);
            }
        }
        catch (final Exception e)
        {
            handleFailure(e.getClass().getSimpleName() + ": " + e.getMessage(), task);
        }
    }

    private boolean probeHealth()
    {
        try
        {
            final HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpointUrl + "/api/v1/health"))
                .timeout(Duration.ofMillis(connectTimeoutMs))
                .GET()
                .build();
            final HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            return response.statusCode() >= 200 && response.statusCode() < 300;
        }
        catch (final Exception e)
        {
            return false;
        }
    }

    private boolean sendStartRun(final ResultUploadTask task) throws IOException, InterruptedException
    {
        final JsonObject body = new JsonObject();
        body.addProperty("runId", task.getRunId());
        body.addProperty("batchName", task.getBatchName() != null ? task.getBatchName() : "Default");
        body.addProperty("environment", task.getEnvironment() != null ? task.getEnvironment() : "Default");
        body.addProperty("triggerSource", task.getTriggerSource() != null ? task.getTriggerSource() : "remote");

        final HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(endpointUrl + "/api/v1/runs/start"))
            .timeout(Duration.ofMillis(requestTimeoutMs))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
            .build();
        final HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
        return response.statusCode() >= 200 && response.statusCode() < 300;
    }

    private boolean sendExecutionAndAttachments(final ResultUploadTask task) throws IOException, InterruptedException
    {
        final Path jsonPath = task.getExecutionJsonPath();
        if (jsonPath == null || !Files.isRegularFile(jsonPath))
        {
            return true;
        }

        final String jsonContent = Files.readString(jsonPath, StandardCharsets.UTF_8);
        final String encodedRunId = encodePathSegment(task.getRunId());
        final HttpRequest execRequest = HttpRequest.newBuilder()
            .uri(URI.create(endpointUrl + "/api/v1/runs/" + encodedRunId + "/executions"))
            .timeout(Duration.ofMillis(requestTimeoutMs))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(jsonContent, StandardCharsets.UTF_8))
            .build();
        final HttpResponse<Void> execResponse = httpClient.send(execRequest, HttpResponse.BodyHandlers.discarding());
        if (execResponse.statusCode() < 200 || execResponse.statusCode() >= 300)
        {
            return false;
        }
        recordProgress();

        int rejectedAttachments = 0;
        int uploadedAttachments = 0;
        for (final Path attPath : task.getAttachmentPaths())
        {
            if (attPath != null && Files.isRegularFile(attPath))
            {
                final AttachmentUploadResult attResult = uploadSingleAttachment(
                    encodedRunId,
                    task.getAreaName(),
                    task.getTestClass(),
                    task.getAttachmentRootDir(),
                    attPath
                );
                if (attResult == AttachmentUploadResult.SERVER_ERROR)
                {
                    return false;
                }
                if (attResult == AttachmentUploadResult.CLIENT_REJECTED)
                {
                    rejectedAttachments++;
                    rejectedAttachmentCount.incrementAndGet();
                }
                else
                {
                    uploadedAttachments++;
                }
                recordProgress();
            }
        }

        if (rejectedAttachments > 0)
        {
            LOG.warn("[Aura Upload] [{}] Uploaded execution JSON to {}, but {} attachment(s) were rejected (uploaded {} attachment(s)).",
                task.getTestLabel(), endpointUrl, rejectedAttachments, uploadedAttachments);
        }
        else
        {
            LOG.info("[Aura Upload] [{}] Uploaded results to {}", task.getTestLabel(), endpointUrl);
        }
        return true;
    }

    private AttachmentUploadResult uploadSingleAttachment(
        final String encodedRunId,
        final String areaName,
        final String testClass,
        final Path attachmentRootDir,
        final Path attPath)
        throws IOException, InterruptedException
    {
        final String relativeFilename = resolveRelativeAttachmentFilename(attachmentRootDir, attPath);
        final String dispositionFilename = sanitizeDispositionFilename(attPath.getFileName().toString());
        final byte[] fileBytes = Files.readAllBytes(attPath);
        final String boundary = "----AuraUpload" + UUID.randomUUID().toString().replace("-", "");
        final ByteArrayOutputStream baos = new ByteArrayOutputStream(fileBytes.length + 512);

        if (areaName != null && !areaName.isBlank())
        {
            writeFormField(baos, boundary, "areaName", areaName);
        }
        if (testClass != null && !testClass.isBlank())
        {
            writeFormField(baos, boundary, "testClass", testClass);
        }
        writeFormField(baos, boundary, "filename", relativeFilename);
        baos.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        baos.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + dispositionFilename + "\"\r\n").getBytes(StandardCharsets.UTF_8));
        baos.write("Content-Type: application/octet-stream\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        baos.write(fileBytes);
        baos.write("\r\n".getBytes(StandardCharsets.UTF_8));
        baos.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        final HttpRequest attRequest = HttpRequest.newBuilder()
            .uri(URI.create(endpointUrl + "/api/v1/runs/" + encodedRunId + "/attachments"))
            .timeout(Duration.ofMillis(requestTimeoutMs))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(HttpRequest.BodyPublishers.ofByteArray(baos.toByteArray()))
            .build();
        final HttpResponse<Void> attResponse = httpClient.send(attRequest, HttpResponse.BodyHandlers.discarding());
        final int status = attResponse.statusCode();
        if (status >= 200 && status < 300)
        {
            return AttachmentUploadResult.OK;
        }
        if (status >= 400 && status < 500)
        {
            LOG.warn("[Aura Upload] Attachment '{}' rejected by {} with HTTP {}", relativeFilename, endpointUrl, status);
            return AttachmentUploadResult.CLIENT_REJECTED;
        }
        LOG.warn("[Aura Upload] Attachment '{}' upload to {} returned HTTP {}", relativeFilename, endpointUrl, status);
        return AttachmentUploadResult.SERVER_ERROR;
    }

    private static String resolveRelativeAttachmentFilename(final Path attachmentRootDir, final Path attPath)
    {
        if (attachmentRootDir != null)
        {
            final Path normRoot = attachmentRootDir.toAbsolutePath().normalize();
            final Path normAtt = attPath.toAbsolutePath().normalize();
            if (normAtt.startsWith(normRoot) && !normAtt.equals(normRoot))
            {
                return normRoot.relativize(normAtt).toString().replace('\\', '/');
            }
        }
        return attPath.getFileName().toString();
    }

    private static String sanitizeDispositionFilename(final String rawFilename)
    {
        return rawFilename.replace("\r", "").replace("\n", "").replace("\"", "_");
    }

    private static String encodePathSegment(final String segment)
    {
        return URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static void writeFormField(final ByteArrayOutputStream baos, final String boundary, final String name, final String value)
        throws IOException
    {
        baos.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        baos.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        baos.write(value.getBytes(StandardCharsets.UTF_8));
        baos.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private boolean sendFinishRun(final ResultUploadTask task) throws IOException, InterruptedException
    {
        final String encodedRunId = encodePathSegment(task.getRunId());
        final HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(endpointUrl + "/api/v1/runs/" + encodedRunId + "/finish"))
            .timeout(Duration.ofMillis(requestTimeoutMs))
            .POST(HttpRequest.BodyPublishers.noBody())
            .build();
        final HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
        if (response.statusCode() >= 200 && response.statusCode() < 300)
        {
            LOG.info("[Aura Upload] Finalized run {} on {}", task.getRunId(), endpointUrl);
            return true;
        }
        return false;
    }

    private void handleFailure(final String reason, final ResultUploadTask task)
    {
        final int failures = consecutiveFailures.incrementAndGet();
        if (failures >= MAX_CONSECUTIVE_FAILURES)
        {
            tripCircuitBreaker(reason);
        }
        else
        {
            LOG.warn("[Aura Upload] [{}] Upload to {} failed ({}); will trip on next consecutive failure.",
                task.getTestLabel(), endpointUrl, reason);
        }
    }

    private void tripCircuitBreaker(final String reason)
    {
        final boolean tripped;
        progressLock.lock();
        try
        {
            if (state.getAndSet(EndpointState.TRIPPED) != EndpointState.TRIPPED)
            {
                final List<ResultUploadTask> drained = new ArrayList<>();
                queue.drainTo(drained);
                if (!drained.isEmpty())
                {
                    pendingCount.addAndGet(-drained.size());
                }
                lastProgressMs.set(System.currentTimeMillis());
                progressCondition.signalAll();
                tripped = true;
            }
            else
            {
                tripped = false;
            }
        }
        finally
        {
            progressLock.unlock();
        }
        if (tripped)
        {
            LOG.warn("[Aura Upload] Endpoint {} unreachable ({}) — disabling uploads for this run (results saved locally).",
                endpointUrl, reason);
        }
    }

    private void recordProgress()
    {
        lastProgressMs.set(System.currentTimeMillis());
        progressLock.lock();
        try
        {
            progressCondition.signalAll();
        }
        finally
        {
            progressLock.unlock();
        }
    }

    /**
     * Signals shutdown and waits for queued uploads to drain using a progress-resetting idle timeout
     * bounded by a hard maximum cap. Wakes immediately when the queue empties or the endpoint trips.
     *
     * @param idleTimeoutMs maximum time to wait without upload progress
     * @param maxCapMs absolute maximum time to wait regardless of progress
     */
    public void flushAndShutdown(final long idleTimeoutMs, final long maxCapMs)
    {
        final long startMs = System.currentTimeMillis();
        final long hardDeadlineMs = startMs + Math.max(1000L, maxCapMs);
        final long effectiveIdleMs = Math.max(500L, idleTimeoutMs);
        long lastLogMs = startMs;

        progressLock.lock();
        try
        {
            stopping.set(true);
            if (!started.get() || state.get() == EndpointState.TRIPPED)
            {
                return;
            }
            while (pendingCount.get() > 0 && state.get() != EndpointState.TRIPPED)
            {
                final long now = System.currentTimeMillis();
                final long remainingHard = hardDeadlineMs - now;
                final long remainingIdle = (lastProgressMs.get() + effectiveIdleMs) - now;
                if (remainingHard <= 0L || remainingIdle <= 0L)
                {
                    LOG.warn("[Aura Upload] Drain timeout reached for {} with {} item(s) still pending; exiting cleanly.",
                        endpointUrl, pendingCount.get());
                    break;
                }

                if (now - lastLogMs >= DRAIN_LOG_INTERVAL_MS)
                {
                    LOG.info("[Aura Upload] Finalizing uploads to {}: {} item(s) remaining...", endpointUrl, pendingCount.get());
                    lastLogMs = now;
                }

                final long waitMs = Math.min(Math.min(remainingHard, remainingIdle), DRAIN_LOG_INTERVAL_MS);
                progressCondition.await(waitMs, TimeUnit.MILLISECONDS);
            }
        }
        catch (final InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
        finally
        {
            progressLock.unlock();
        }

        final Thread t = this.workerThread;
        if (t != null && t.isAlive())
        {
            t.interrupt();
        }
    }

    private static String sanitizeThreadName(final String url)
    {
        return url.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
