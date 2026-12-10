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
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.channels.ClosedByInterruptException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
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

    private enum UploadHttpResult
    {
        OK,
        CLIENT_REJECTED,
        SERVER_ERROR,
        SKIPPED_MISSING
    }

    private static final Logger LOG = LoggerFactory.getLogger(EndpointUploadWorker.class);
    private static final int MAX_CONSECUTIVE_FAILURES = 2;
    private static final long DRAIN_LOG_INTERVAL_MS = 3000L;
    private static final long SNAPSHOT_THRESHOLD_BYTES = 1024L * 1024L;
    private static final long STREAM_PROGRESS_HEARTBEAT_MS = 250L;

    private final String endpointUrl;
    private final String displayEndpointUrl;
    private final int connectTimeoutMs;
    private final int requestTimeoutMs;
    private final int attachmentTimeoutMs;
    private final BlockingQueue<ResultUploadTask> queue;
    private final Queue<ResultUploadTask> finishQueue = new ConcurrentLinkedQueue<>();
    private final Set<String> startedRunsOnEndpoint = ConcurrentHashMap.newKeySet();
    private final Map<String, ResultUploadTask> pendingStartTasks = new ConcurrentHashMap<>();
    private volatile HttpClient httpClient;

    private final AtomicReference<EndpointState> state = new AtomicReference<>(EndpointState.UNKNOWN);
    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicInteger pendingCount = new AtomicInteger(0);
    private final AtomicInteger rejectedAttachmentCount = new AtomicInteger(0);
    private final AtomicInteger rejectedExecutionCount = new AtomicInteger(0);
    private final AtomicInteger succeededExecutionCount = new AtomicInteger(0);
    private final AtomicInteger failedTaskCount = new AtomicInteger(0);
    private final AtomicLong lastProgressMs = new AtomicLong(System.currentTimeMillis());
    private final AtomicBoolean started = new AtomicBoolean(false);
    private final AtomicBoolean stopping = new AtomicBoolean(false);
    private final AtomicBoolean queueFullWarned = new AtomicBoolean(false);
    private final AtomicBoolean attachmentUploadInFlight = new AtomicBoolean(false);

    private final ReentrantLock progressLock = new ReentrantLock();
    private final Condition progressCondition = progressLock.newCondition();

    private volatile Thread workerThread;
    private boolean httpClientClosed;

    public EndpointUploadWorker(
        final String endpointUrl,
        final int connectTimeoutMs,
        final int requestTimeoutMs,
        final int queueCapacity)
    {
        this(endpointUrl, connectTimeoutMs, requestTimeoutMs, Math.max(requestTimeoutMs, 60000), queueCapacity);
    }

    public EndpointUploadWorker(
        final String endpointUrl,
        final int connectTimeoutMs,
        final int requestTimeoutMs,
        final int attachmentTimeoutMs,
        final int queueCapacity)
    {
        this.endpointUrl = endpointUrl.trim().replaceAll("/+$", "");
        this.displayEndpointUrl = redactEndpointUrl(this.endpointUrl);
        this.connectTimeoutMs = Math.max(500, connectTimeoutMs);
        this.requestTimeoutMs = Math.max(1000, requestTimeoutMs);
        this.attachmentTimeoutMs = Math.max(this.requestTimeoutMs, attachmentTimeoutMs);
        this.queue = new LinkedBlockingQueue<>(Math.max(1, queueCapacity));
    }

    private HttpClient getOrCreateHttpClient() throws InterruptedException
    {
        HttpClient client = this.httpClient;
        if (client != null)
        {
            return client;
        }
        synchronized (this)
        {
            if (httpClientClosed)
            {
                throw new InterruptedException("Upload worker shut down");
            }
            client = this.httpClient;
            if (client == null)
            {
                client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(this.connectTimeoutMs))
                    .build();
                this.httpClient = client;
            }
            return client;
        }
    }

    public String getEndpointUrl()
    {
        return endpointUrl;
    }

    public String getDisplayEndpointUrl()
    {
        return displayEndpointUrl;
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

    public int getRejectedExecutionCount()
    {
        return rejectedExecutionCount.get();
    }

    public int getSucceededExecutionCount()
    {
        return succeededExecutionCount.get();
    }

    public int getFailedTaskCount()
    {
        return failedTaskCount.get();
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
                    LOG.warn("[Aura Upload] Upload queue full for endpoint {} — dropping new tasks (results remain saved locally).", displayEndpointUrl);
                }
                return false;
            }
            if (task.getType() == ResultUploadTask.TaskType.START_RUN && task.getRunId() != null)
            {
                pendingStartTasks.putIfAbsent(task.getRunId(), task);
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

    /**
     * Enqueues a {@code FINISH_RUN} lifecycle task on an unbounded finish queue so run finalization
     * is never dropped even when the bounded execution queue reaches capacity.
     *
     * @param task the finish task to enqueue
     * @return {@code true} if queued, {@code false} if skipped because endpoint is tripped or stopping
     */
    public boolean enqueueFinish(final ResultUploadTask task)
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
            finishQueue.offer(task);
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
            final Thread t = new Thread(this::runLoop, "AuraResultUploader-" + sanitizeThreadName(displayEndpointUrl));
            t.setDaemon(true);
            this.workerThread = t;
            t.start();
        }
    }

    private void runLoop()
    {
        while (!Thread.currentThread().isInterrupted() && (!stopping.get() || !queue.isEmpty() || !finishQueue.isEmpty()))
        {
            try
            {
                ResultUploadTask task = queue.poll();
                if (task == null)
                {
                    task = finishQueue.poll();
                }
                if (task == null)
                {
                    if (stopping.get())
                    {
                        break;
                    }
                    task = queue.poll(50L, TimeUnit.MILLISECONDS);
                    if (task == null)
                    {
                        task = finishQueue.poll();
                    }
                    if (task == null)
                    {
                        continue;
                    }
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
                LOG.warn("[Aura Upload] Unexpected error in upload worker for {}: {}", displayEndpointUrl, t.getMessage());
            }
        }
    }

    private void processTask(final ResultUploadTask task) throws InterruptedException
    {
        if (state.get() == EndpointState.UNKNOWN)
        {
            if (!probeHealth())
            {
                failedTaskCount.incrementAndGet();
                tripCircuitBreaker("endpoint not reachable");
                return;
            }
            state.set(EndpointState.HEALTHY);
            recordProgress();
        }

        try
        {
            final UploadHttpResult result;
            switch (task.getType())
            {
                case START_RUN -> {
                    if (sendStartRun(task))
                    {
                        startedRunsOnEndpoint.add(task.getRunId());
                        pendingStartTasks.remove(task.getRunId());
                        result = UploadHttpResult.OK;
                    }
                    else
                    {
                        pendingStartTasks.putIfAbsent(task.getRunId(), task);
                        result = UploadHttpResult.SERVER_ERROR;
                    }
                }
                case EXECUTION -> {
                    final ResultUploadTask pendingStart = !startedRunsOnEndpoint.contains(task.getRunId())
                        ? pendingStartTasks.get(task.getRunId())
                        : null;
                    if (pendingStart != null)
                    {
                        if (sendStartRun(pendingStart))
                        {
                            startedRunsOnEndpoint.add(task.getRunId());
                            pendingStartTasks.remove(task.getRunId());
                            consecutiveFailures.set(0);
                            recordProgress();
                            result = sendExecutionAndAttachments(task);
                        }
                        else
                        {
                            result = UploadHttpResult.SERVER_ERROR;
                        }
                    }
                    else
                    {
                        result = sendExecutionAndAttachments(task);
                    }
                }
                case FINISH_RUN -> {
                    final boolean finished = sendFinishRun(task);
                    if (finished)
                    {
                        startedRunsOnEndpoint.remove(task.getRunId());
                        pendingStartTasks.remove(task.getRunId());
                    }
                    result = finished ? UploadHttpResult.OK : UploadHttpResult.SERVER_ERROR;
                }
                default -> result = UploadHttpResult.SERVER_ERROR;
            }

            if (result == UploadHttpResult.OK)
            {
                consecutiveFailures.set(0);
                if (task.getType() == ResultUploadTask.TaskType.EXECUTION)
                {
                    succeededExecutionCount.incrementAndGet();
                }
                recordProgress();
            }
            else if (result == UploadHttpResult.CLIENT_REJECTED)
            {
                consecutiveFailures.set(0);
                failedTaskCount.incrementAndGet();
                recordProgress();
            }
            else if (result == UploadHttpResult.SKIPPED_MISSING)
            {
                recordProgress();
            }
            else
            {
                handleFailure("HTTP non-2xx response", task);
            }
        }
        catch (final InterruptedException | ClosedByInterruptException e)
        {
            Thread.currentThread().interrupt();
            if (e instanceof InterruptedException ie)
            {
                throw ie;
            }
            throw new InterruptedException("Upload worker interrupted during file I/O");
        }
        catch (final Exception e)
        {
            handleFailure(e.getClass().getSimpleName() + ": " + sanitizeErrorMessage(e), task);
        }
    }

    private boolean probeHealth() throws InterruptedException
    {
        try
        {
            final HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpointUrl + "/api/v1/health"))
                .timeout(Duration.ofMillis(connectTimeoutMs))
                .GET()
                .build();
            final HttpResponse<Void> response = getOrCreateHttpClient().send(request, HttpResponse.BodyHandlers.discarding());
            return response.statusCode() >= 200 && response.statusCode() < 300;
        }
        catch (final InterruptedException | ClosedByInterruptException e)
        {
            Thread.currentThread().interrupt();
            if (e instanceof InterruptedException ie)
            {
                throw ie;
            }
            throw new InterruptedException("Health probe interrupted");
        }
        catch (final IllegalArgumentException e)
        {
            LOG.warn("[Aura Upload] Invalid endpoint URL '{}': {}", displayEndpointUrl, sanitizeErrorMessage(e));
            return false;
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
        final HttpResponse<Void> response = getOrCreateHttpClient().send(request, HttpResponse.BodyHandlers.discarding());
        return response.statusCode() >= 200 && response.statusCode() < 300;
    }

    private UploadHttpResult sendExecutionAndAttachments(final ResultUploadTask task) throws IOException, InterruptedException
    {
        final Path jsonPath = task.getExecutionJsonPath();
        if (jsonPath == null || !Files.isRegularFile(jsonPath))
        {
            LOG.warn("[Aura Upload] [{}] Execution JSON missing ({}); skipping upload.", task.getTestLabel(), jsonPath);
            return UploadHttpResult.SKIPPED_MISSING;
        }

        final String jsonContent;
        try
        {
            jsonContent = Files.readString(jsonPath, StandardCharsets.UTF_8);
        }
        catch (final NoSuchFileException e)
        {
            LOG.warn("[Aura Upload] [{}] Execution JSON disappeared ({}); skipping upload.", task.getTestLabel(), jsonPath);
            return UploadHttpResult.SKIPPED_MISSING;
        }
        final String encodedRunId = encodePathSegment(task.getRunId());
        final HttpRequest execRequest = HttpRequest.newBuilder()
            .uri(URI.create(endpointUrl + "/api/v1/runs/" + encodedRunId + "/executions"))
            .timeout(Duration.ofMillis(requestTimeoutMs))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(jsonContent, StandardCharsets.UTF_8))
            .build();
        final HttpResponse<Void> execResponse = getOrCreateHttpClient().send(execRequest, HttpResponse.BodyHandlers.discarding());
        final int execStatus = execResponse.statusCode();
        if (isPayloadRejectedStatus(execStatus))
        {
            LOG.warn("[Aura Upload] [{}] Execution JSON rejected by {} with HTTP {} — skipping without tripping circuit breaker.",
                task.getTestLabel(), displayEndpointUrl, execStatus);
            rejectedExecutionCount.incrementAndGet();
            return UploadHttpResult.CLIENT_REJECTED;
        }
        if (execStatus < 200 || execStatus >= 300)
        {
            return UploadHttpResult.SERVER_ERROR;
        }
        recordProgress();

        int rejectedAttachments = 0;
        int uploadedAttachments = 0;
        for (final Path attPath : task.getAttachmentPaths())
        {
            if (attPath != null && Files.isRegularFile(attPath))
            {
                final UploadHttpResult attResult = uploadSingleAttachment(
                    encodedRunId,
                    task.getAreaName(),
                    task.getTestClass(),
                    task.getAttachmentRootDir(),
                    attPath
                );
                if (attResult == UploadHttpResult.SERVER_ERROR)
                {
                    return UploadHttpResult.SERVER_ERROR;
                }
                if (attResult == UploadHttpResult.CLIENT_REJECTED)
                {
                    rejectedAttachments++;
                    rejectedAttachmentCount.incrementAndGet();
                }
                else if (attResult == UploadHttpResult.OK)
                {
                    uploadedAttachments++;
                }
                recordProgress();
            }
        }

        if (rejectedAttachments > 0)
        {
            LOG.warn("[Aura Upload] [{}] Uploaded execution JSON to {}, but {} attachment(s) were rejected (uploaded {} attachment(s)).",
                task.getTestLabel(), displayEndpointUrl, rejectedAttachments, uploadedAttachments);
        }
        else
        {
            LOG.info("[Aura Upload] [{}] Uploaded results to {}", task.getTestLabel(), displayEndpointUrl);
        }
        return UploadHttpResult.OK;
    }

    private UploadHttpResult uploadSingleAttachment(
        final String encodedRunId,
        final String areaName,
        final String testClass,
        final Path attachmentRootDir,
        final Path attPath)
        throws IOException, InterruptedException
    {
        final String relativeFilename = resolveRelativeAttachmentFilename(attachmentRootDir, attPath);
        final String dispositionFilename = sanitizeDispositionFilename(attPath.getFileName().toString());
        final String boundary = "----AuraUpload" + UUID.randomUUID().toString().replace("-", "");

        final ByteArrayOutputStream prefixOut = new ByteArrayOutputStream(512);
        if (areaName != null && !areaName.isBlank())
        {
            writeFormField(prefixOut, boundary, "areaName", areaName);
        }
        if (testClass != null && !testClass.isBlank())
        {
            writeFormField(prefixOut, boundary, "testClass", testClass);
        }
        writeFormField(prefixOut, boundary, "filename", relativeFilename);
        prefixOut.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        prefixOut.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + dispositionFilename + "\"\r\n").getBytes(StandardCharsets.UTF_8));
        prefixOut.write("Content-Type: application/octet-stream\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        final byte[] prefixBytes = prefixOut.toByteArray();
        final byte[] suffixBytes = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);

        final long fileSize;
        try
        {
            fileSize = Files.size(attPath);
        }
        catch (final NoSuchFileException e)
        {
            LOG.warn("[Aura Upload] Attachment '{}' disappeared before upload; skipping.", attPath);
            return UploadHttpResult.SKIPPED_MISSING;
        }

        final HttpResponse<Void> attResponse;
        attachmentUploadInFlight.set(true);
        try
        {
            if (fileSize <= SNAPSHOT_THRESHOLD_BYTES)
            {
                final byte[] fileBytes;
                try
                {
                    fileBytes = Files.readAllBytes(attPath);
                }
                catch (final NoSuchFileException e)
                {
                    LOG.warn("[Aura Upload] Attachment '{}' disappeared before upload; skipping.", attPath);
                    return UploadHttpResult.SKIPPED_MISSING;
                }
                final ByteArrayOutputStream bodyOut = new ByteArrayOutputStream(prefixBytes.length + fileBytes.length + suffixBytes.length);
                bodyOut.write(prefixBytes);
                bodyOut.write(fileBytes);
                bodyOut.write(suffixBytes);
                final HttpRequest attRequest = HttpRequest.newBuilder()
                    .uri(URI.create(endpointUrl + "/api/v1/runs/" + encodedRunId + "/attachments"))
                    .timeout(Duration.ofMillis(attachmentTimeoutMs))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(bodyOut.toByteArray()))
                    .build();
                attResponse = getOrCreateHttpClient().send(attRequest, HttpResponse.BodyHandlers.discarding());
            }
            else
            {
                final long contentLength = prefixBytes.length + fileSize + suffixBytes.length;
                final List<InputStream> openedStreams = Collections.synchronizedList(new ArrayList<>());
                try
                {
                    final HttpRequest attRequest = HttpRequest.newBuilder()
                        .uri(URI.create(endpointUrl + "/api/v1/runs/" + encodedRunId + "/attachments"))
                        .timeout(Duration.ofMillis(attachmentTimeoutMs))
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.fromPublisher(
                            HttpRequest.BodyPublishers.ofInputStream(() -> {
                                try
                                {
                                    final InputStream fileStream = new FixedLengthInputStream(
                                        new ProgressTrackingInputStream(Files.newInputStream(attPath)),
                                        fileSize,
                                        attPath.getFileName().toString()
                                    );
                                    openedStreams.add(fileStream);
                                    return new SequenceInputStream(Collections.enumeration(List.of(
                                        new ByteArrayInputStream(prefixBytes),
                                        fileStream,
                                        new ByteArrayInputStream(suffixBytes)
                                    )));
                                }
                                catch (final IOException e)
                                {
                                    throw new UncheckedIOException(e);
                                }
                            }),
                            contentLength
                        ))
                        .build();
                    attResponse = getOrCreateHttpClient().send(attRequest, HttpResponse.BodyHandlers.discarding());
                }
                catch (final UncheckedIOException | IOException e)
                {
                    if (hasCause(e, NoSuchFileException.class))
                    {
                        LOG.warn("[Aura Upload] Attachment '{}' disappeared during upload; skipping.", attPath);
                        return UploadHttpResult.SKIPPED_MISSING;
                    }
                    if (e instanceof IOException ioEx)
                    {
                        throw ioEx;
                    }
                    if (e.getCause() instanceof IOException causeIo)
                    {
                        throw causeIo;
                    }
                    throw new IOException(e);
                }
                finally
                {
                    closeStreamsQuietly(openedStreams);
                }
            }
        }
        finally
        {
            finishAttachmentUpload();
        }
        final int status = attResponse.statusCode();
        if (status >= 200 && status < 300)
        {
            return UploadHttpResult.OK;
        }
        if (isPayloadRejectedStatus(status))
        {
            LOG.warn("[Aura Upload] Attachment '{}' rejected by {} with HTTP {}", relativeFilename, displayEndpointUrl, status);
            return UploadHttpResult.CLIENT_REJECTED;
        }
        LOG.warn("[Aura Upload] Attachment '{}' upload to {} returned HTTP {}", relativeFilename, displayEndpointUrl, status);
        return UploadHttpResult.SERVER_ERROR;
    }

    private static boolean isPayloadRejectedStatus(final int status)
    {
        return status == 400 || status == 413 || status == 415 || status == 422;
    }

    private static void closeStreamsQuietly(final List<InputStream> streams)
    {
        synchronized (streams)
        {
            for (final InputStream stream : streams)
            {
                if (stream != null)
                {
                    try
                    {
                        stream.close();
                    }
                    catch (final IOException ignored)
                    {
                    }
                }
            }
        }
    }

    private final class ProgressTrackingInputStream extends FilterInputStream
    {
        private long lastHeartbeatMs = System.currentTimeMillis();

        private ProgressTrackingInputStream(final InputStream in)
        {
            super(in);
        }

        @Override
        public int read() throws IOException
        {
            final int b = super.read();
            if (b >= 0)
            {
                touchHeartbeat();
            }
            return b;
        }

        @Override
        public int read(final byte[] b, final int off, final int len) throws IOException
        {
            final int read = super.read(b, off, len);
            if (read > 0)
            {
                touchHeartbeat();
            }
            return read;
        }

        private void touchHeartbeat()
        {
            final long now = System.currentTimeMillis();
            if (now - lastHeartbeatMs >= STREAM_PROGRESS_HEARTBEAT_MS)
            {
                lastHeartbeatMs = now;
                lastProgressMs.set(now);
            }
        }
    }

    private static final class FixedLengthInputStream extends FilterInputStream
    {
        private final String attachmentName;
        private long remaining;
        private final AtomicBoolean closed = new AtomicBoolean(false);

        private FixedLengthInputStream(final InputStream in, final long expectedBytes, final String attachmentName)
        {
            super(in);
            this.attachmentName = attachmentName;
            this.remaining = Math.max(0L, expectedBytes);
        }

        @Override
        public int read() throws IOException
        {
            if (remaining <= 0L)
            {
                return -1;
            }
            final int b = super.read();
            if (b < 0)
            {
                throw new IOException("Attachment '" + attachmentName + "' shrank while streaming (" + remaining + " byte(s) short of Content-Length).");
            }
            remaining--;
            return b;
        }

        @Override
        public int read(final byte[] b, final int off, final int len) throws IOException
        {
            if (len <= 0)
            {
                return 0;
            }
            if (remaining <= 0L)
            {
                return -1;
            }
            final int cappedLen = (int) Math.min(len, remaining);
            final int read = super.read(b, off, cappedLen);
            if (read < 0)
            {
                throw new IOException("Attachment '" + attachmentName + "' shrank while streaming (" + remaining + " byte(s) short of Content-Length).");
            }
            remaining -= read;
            return read;
        }

        @Override
        public void close() throws IOException
        {
            if (!closed.compareAndSet(false, true))
            {
                return;
            }
            try
            {
                if (remaining == 0L && super.read() >= 0)
                {
                    LOG.warn("[Aura Upload] Attachment '{}' grew while streaming; truncated at initial byte length.", attachmentName);
                }
            }
            catch (final IOException ignored)
            {
                // Best-effort growth probe only
            }
            finally
            {
                super.close();
            }
        }
    }

    private static boolean hasCause(final Throwable error, final Class<? extends Throwable> targetType)
    {
        Throwable current = error;
        int depth = 0;
        while (current != null && depth < 16)
        {
            if (targetType.isInstance(current))
            {
                return true;
            }
            current = current.getCause();
            depth++;
        }
        return false;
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
        return rawFilename.replace("\r", "").replace("\n", "").replace("\\", "_").replace("\"", "_");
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
        final HttpResponse<Void> response = getOrCreateHttpClient().send(request, HttpResponse.BodyHandlers.discarding());
        if (response.statusCode() >= 200 && response.statusCode() < 300)
        {
            LOG.info("[Aura Upload] Finalized run {} on {}", task.getRunId(), displayEndpointUrl);
            return true;
        }
        return false;
    }

    private void handleFailure(final String reason, final ResultUploadTask task)
    {
        failedTaskCount.incrementAndGet();
        final int failures = consecutiveFailures.incrementAndGet();
        if (failures >= MAX_CONSECUTIVE_FAILURES)
        {
            tripCircuitBreaker(reason);
        }
        else
        {
            LOG.warn("[Aura Upload] [{}] Upload to {} failed ({}); will trip on next consecutive failure.",
                task.getTestLabel(), displayEndpointUrl, reason);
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
                int drainedCount = drained.size();
                while (finishQueue.poll() != null)
                {
                    drainedCount++;
                }
                if (drainedCount > 0)
                {
                    pendingCount.addAndGet(-drainedCount);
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
                displayEndpointUrl, reason);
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

    private void finishAttachmentUpload()
    {
        progressLock.lock();
        try
        {
            lastProgressMs.set(System.currentTimeMillis());
            attachmentUploadInFlight.set(false);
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
        try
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
                    final long activeIdleBudgetMs = attachmentUploadInFlight.get()
                        ? Math.max(effectiveIdleMs, attachmentTimeoutMs)
                        : effectiveIdleMs;
                    final long remainingIdle = (lastProgressMs.get() + activeIdleBudgetMs) - now;
                    if (remainingHard <= 0L || remainingIdle <= 0L)
                    {
                        LOG.warn("[Aura Upload] Drain timeout reached for {} with {} item(s) still pending; exiting cleanly.",
                            displayEndpointUrl, pendingCount.get());
                        break;
                    }

                    if (now - lastLogMs >= DRAIN_LOG_INTERVAL_MS)
                    {
                        LOG.info("[Aura Upload] Finalizing uploads to {}: {} item(s) remaining...", displayEndpointUrl, pendingCount.get());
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
                try
                {
                    t.join(500L);
                }
                catch (final InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                }
            }
        }
        finally
        {
            final HttpClient client;
            synchronized (this)
            {
                httpClientClosed = true;
                client = this.httpClient;
                this.httpClient = null;
            }
            if (client != null)
            {
                client.shutdownNow();
            }
        }
    }

    private String sanitizeErrorMessage(final Throwable error)
    {
        if (error == null || error.getMessage() == null)
        {
            return "";
        }
        String msg = error.getMessage();
        if (!endpointUrl.isEmpty() && msg.contains(endpointUrl))
        {
            msg = msg.replace(endpointUrl, displayEndpointUrl);
        }
        return msg;
    }

    static String redactEndpointUrl(final String rawUrl)
    {
        if (rawUrl == null || rawUrl.isBlank())
        {
            return "";
        }
        final String trimmed = rawUrl.trim();
        try
        {
            final URI uri = URI.create(trimmed);
            if (uri.getScheme() == null || uri.getHost() == null)
            {
                return redactRawUrlFallback(trimmed);
            }
            final StringBuilder sb = new StringBuilder();
            sb.append(uri.getScheme()).append("://").append(uri.getHost());
            if (uri.getPort() > 0)
            {
                sb.append(':').append(uri.getPort());
            }
            if (uri.getRawPath() != null && !uri.getRawPath().isEmpty())
            {
                sb.append(uri.getRawPath());
            }
            return sb.toString();
        }
        catch (final IllegalArgumentException e)
        {
            return redactRawUrlFallback(trimmed);
        }
    }

    private static String redactRawUrlFallback(final String raw)
    {
        final int queryIdx = raw.indexOf('?');
        final int fragIdx = raw.indexOf('#');
        int cutIdx = raw.length();
        if (queryIdx >= 0)
        {
            cutIdx = Math.min(cutIdx, queryIdx);
        }
        if (fragIdx >= 0)
        {
            cutIdx = Math.min(cutIdx, fragIdx);
        }
        final String withoutQuery = raw.substring(0, cutIdx);
        final int schemeEnd = withoutQuery.indexOf("://");
        if (schemeEnd < 0)
        {
            return withoutQuery;
        }
        final int authStart = schemeEnd + 3;
        final int pathStart = withoutQuery.indexOf('/', authStart);
        final String authority = pathStart >= 0
            ? withoutQuery.substring(authStart, pathStart)
            : withoutQuery.substring(authStart);
        final int atIdx = authority.lastIndexOf('@');
        if (atIdx < 0)
        {
            return withoutQuery;
        }
        return withoutQuery.substring(0, authStart)
            + authority.substring(atIdx + 1)
            + (pathStart >= 0 ? withoutQuery.substring(pathStart) : "");
    }

    private static String sanitizeThreadName(final String url)
    {
        return url.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
