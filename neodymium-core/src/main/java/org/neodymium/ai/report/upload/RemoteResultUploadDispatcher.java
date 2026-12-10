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

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.neodymium.ai.config.AiConfiguration;

/**
 * Encapsulated, lazy, non-breaking dispatcher that coordinates asynchronous result uploads
 * across one or more configured Aura Manager endpoints.
 * <p>
 * Remains completely inactive (zero threads created) when no endpoints are configured
 * or no test results are enqueued.
 * </p>
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public final class RemoteResultUploadDispatcher
{
    private static volatile RemoteResultUploadDispatcher instance;

    private final List<EndpointUploadWorker> workers;
    private final long idleDrainTimeoutMs;
    private final long maxDrainTimeoutMs;
    private final Set<String> startedRuns = ConcurrentHashMap.newKeySet();
    private final Object runStartLock = new Object();
    private final AtomicBoolean shutdownHookRegistered = new AtomicBoolean(false);
    private final AtomicBoolean shutdownExecuted = new AtomicBoolean(false);
    private volatile Thread shutdownHookThread;

    public static RemoteResultUploadDispatcher getInstance()
    {
        if (instance == null)
        {
            synchronized (RemoteResultUploadDispatcher.class)
            {
                if (instance == null)
                {
                    final AiConfiguration cfg = AiConfiguration.getInstance();
                    instance = new RemoteResultUploadDispatcher(
                        cfg.getReportUploadEndpoints(),
                        cfg.getReportUploadConnectTimeoutMs(),
                        cfg.getReportUploadRequestTimeoutMs(),
                        cfg.getReportUploadAttachmentTimeoutMs(),
                        cfg.getReportUploadIdleDrainTimeoutMs(),
                        cfg.getReportUploadMaxDrainTimeoutMs(),
                        cfg.getReportUploadQueueCapacity(),
                        true
                    );
                }
            }
        }
        return instance;
    }

    /**
     * Resets the singleton instance (intended for testing).
     */
    public static void resetInstanceForTests()
    {
        synchronized (RemoteResultUploadDispatcher.class)
        {
            if (instance != null)
            {
                final Thread hook = instance.shutdownHookThread;
                instance.flushAndShutdown();
                if (hook != null)
                {
                    try
                    {
                        Runtime.getRuntime().removeShutdownHook(hook);
                    }
                    catch (final IllegalStateException | SecurityException ignored)
                    {
                    }
                    instance.shutdownHookThread = null;
                }
                instance = null;
            }
        }
    }

    public RemoteResultUploadDispatcher(
        final List<String> endpoints,
        final int connectTimeoutMs,
        final int requestTimeoutMs,
        final long idleDrainTimeoutMs,
        final long maxDrainTimeoutMs,
        final int queueCapacity,
        final boolean registerJvmShutdownHook)
    {
        this(
            endpoints,
            connectTimeoutMs,
            requestTimeoutMs,
            Math.max(requestTimeoutMs, 60000),
            idleDrainTimeoutMs,
            maxDrainTimeoutMs,
            queueCapacity,
            registerJvmShutdownHook
        );
    }

    public RemoteResultUploadDispatcher(
        final List<String> endpoints,
        final int connectTimeoutMs,
        final int requestTimeoutMs,
        final int attachmentTimeoutMs,
        final long idleDrainTimeoutMs,
        final long maxDrainTimeoutMs,
        final int queueCapacity,
        final boolean registerJvmShutdownHook)
    {
        final List<EndpointUploadWorker> created = new ArrayList<>();
        if (endpoints != null)
        {
            final Set<String> uniqueNormalized = new LinkedHashSet<>();
            for (final String ep : endpoints)
            {
                if (ep != null && !ep.isBlank())
                {
                    final String normalized = ep.trim().replaceAll("/+$", "");
                    if (!normalized.isEmpty())
                    {
                        uniqueNormalized.add(normalized);
                    }
                }
            }
            for (final String normalizedEp : uniqueNormalized)
            {
                created.add(new EndpointUploadWorker(normalizedEp, connectTimeoutMs, requestTimeoutMs, attachmentTimeoutMs, queueCapacity));
            }
        }
        this.workers = List.copyOf(created);
        this.idleDrainTimeoutMs = idleDrainTimeoutMs;
        this.maxDrainTimeoutMs = maxDrainTimeoutMs;

        if (registerJvmShutdownHook && !this.workers.isEmpty())
        {
            ensureShutdownHook();
        }
    }

    public boolean hasConfiguredEndpoints()
    {
        return !workers.isEmpty();
    }

    public List<EndpointUploadWorker> getWorkers()
    {
        return workers;
    }

    /**
     * Produces a concise single-line upload status message suitable for embedding in a test's AI execution log.
     *
     * @return formatted status line, or empty string when no endpoints are configured
     */
    public String describeUploadStatus()
    {
        if (workers.isEmpty())
        {
            return "";
        }
        final List<String> active = new ArrayList<>();
        final List<String> unreachable = new ArrayList<>();
        for (final EndpointUploadWorker w : workers)
        {
            final String redacted = redactEndpointUrl(w.getEndpointUrl());
            if (w.getState() == EndpointUploadWorker.EndpointState.TRIPPED)
            {
                unreachable.add(redacted);
            }
            else
            {
                active.add(redacted);
            }
        }
        final StringBuilder sb = new StringBuilder();
        if (!active.isEmpty())
        {
            sb.append("[Aura Upload] Queued results for ").append(active);
        }
        if (!unreachable.isEmpty())
        {
            if (!sb.isEmpty())
            {
                sb.append(" | ");
            }
            sb.append("[Aura Upload] Skipped unreachable endpoint(s): ").append(unreachable);
        }
        return sb.toString();
    }

    /**
     * Enqueues a completed test execution and its attachments to all active endpoints.
     * Automatically sends an idempotent {@code START_RUN} once per run ID before the first execution.
     *
     * @param runId the unique run identifier
     * @param testClass the test class folder/name
     * @param testLabel human-readable test label for console logs
     * @param executionJsonPath path to the persisted execution JSON file on disk
     * @param attachmentPaths list of attachment file paths on disk
     * @return {@code true} if at least one worker accepted the execution task
     */
    public boolean enqueueExecution(
        final String runId,
        final String testClass,
        final String testLabel,
        final Path executionJsonPath,
        final List<Path> attachmentPaths)
    {
        final Path defaultRoot = executionJsonPath != null ? executionJsonPath.getParent() : null;
        return enqueueExecution(
            runId,
            null,
            testClass,
            testLabel,
            "Default",
            "Default",
            "remote",
            executionJsonPath,
            defaultRoot,
            attachmentPaths
        );
    }

    /**
     * Enqueues a completed test execution and its attachments with full run and folder metadata.
     * Automatically sends an idempotent {@code START_RUN} once per run ID before any {@code EXECUTION}
     * task for that run can be queued by concurrent threads.
     *
     * @param runId the unique run identifier
     * @param areaName optional area/category folder name
     * @param testClass the test class folder/name
     * @param testLabel human-readable test label for console logs
     * @param batchName batch display name for run initialization
     * @param environment execution environment name
     * @param triggerSource trigger source label (e.g. {@code local}, {@code ci}, {@code cli-upload})
     * @param executionJsonPath path to the persisted execution JSON file on disk
     * @param attachmentRootDir root directory used to compute relative attachment paths
     * @param attachmentPaths list of attachment file paths on disk
     * @return {@code true} if at least one worker accepted the execution task
     */
    public boolean enqueueExecution(
        final String runId,
        final String areaName,
        final String testClass,
        final String testLabel,
        final String batchName,
        final String environment,
        final String triggerSource,
        final Path executionJsonPath,
        final Path attachmentRootDir,
        final List<Path> attachmentPaths)
    {
        if (workers.isEmpty() || runId == null || runId.isBlank() || executionJsonPath == null)
        {
            return false;
        }

        final String effectiveBatch = (batchName != null && !batchName.isBlank()) ? batchName.trim() : "Default";
        final String effectiveEnv = (environment != null && !environment.isBlank()) ? environment.trim() : "Default";
        final String effectiveTrigger = (triggerSource != null && !triggerSource.isBlank()) ? triggerSource.trim() : "remote";

        synchronized (runStartLock)
        {
            if (shutdownExecuted.get())
            {
                return false;
            }
            if (startedRuns.add(runId))
            {
                final ResultUploadTask startTask = ResultUploadTask.startRun(runId, effectiveBatch, effectiveEnv, effectiveTrigger);
                for (final EndpointUploadWorker worker : workers)
                {
                    worker.enqueue(startTask);
                }
            }
            final ResultUploadTask execTask = ResultUploadTask.execution(
                runId,
                areaName,
                testClass,
                testLabel != null ? testLabel : testClass,
                executionJsonPath,
                attachmentRootDir != null ? attachmentRootDir : executionJsonPath.getParent(),
                attachmentPaths
            );
            boolean accepted = false;
            for (final EndpointUploadWorker worker : workers)
            {
                if (worker.enqueue(execTask))
                {
                    accepted = true;
                }
            }
            return accepted;
        }
    }

    /**
     * Enqueues finish signals for all runs initiated by this dispatcher and drains every worker
     * using the configured progress-resetting idle timeout and hard max cap.
     */
    public void flushAndShutdown()
    {
        if (workers.isEmpty())
        {
            return;
        }
        synchronized (runStartLock)
        {
            if (!shutdownExecuted.compareAndSet(false, true))
            {
                return;
            }
            for (final String runId : startedRuns)
            {
                final ResultUploadTask finishTask = ResultUploadTask.finishRun(runId);
                for (final EndpointUploadWorker worker : workers)
                {
                    worker.enqueueFinish(finishTask);
                }
            }
        }
        if (workers.size() == 1)
        {
            workers.getFirst().flushAndShutdown(idleDrainTimeoutMs, maxDrainTimeoutMs);
            return;
        }

        final List<Thread> drainThreads = new ArrayList<>(workers.size());
        for (final EndpointUploadWorker worker : workers)
        {
            final Thread drainThread = new Thread(
                () -> worker.flushAndShutdown(idleDrainTimeoutMs, maxDrainTimeoutMs),
                "AuraResultUploader-Drain-" + worker.getEndpointUrl().replaceAll("[^a-zA-Z0-9._-]", "_")
            );
            drainThread.setDaemon(true);
            drainThread.start();
            drainThreads.add(drainThread);
        }
        final long joinDeadlineMs = System.currentTimeMillis() + Math.max(1000L, maxDrainTimeoutMs) + 1000L;
        for (final Thread drainThread : drainThreads)
        {
            final long remainingMs = joinDeadlineMs - System.currentTimeMillis();
            if (remainingMs <= 0L)
            {
                break;
            }
            try
            {
                drainThread.join(remainingMs);
            }
            catch (final InterruptedException e)
            {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private void ensureShutdownHook()
    {
        if (shutdownHookRegistered.compareAndSet(false, true))
        {
            final Thread hook = new Thread(this::flushAndShutdown, "AuraResultUploader-ShutdownHook");
            try
            {
                Runtime.getRuntime().addShutdownHook(hook);
                this.shutdownHookThread = hook;
            }
            catch (final IllegalStateException | SecurityException ignored)
            {
                this.shutdownHookThread = null;
            }
        }
    }

    private static String redactEndpointUrl(final String rawUrl)
    {
        if (rawUrl == null || rawUrl.isBlank())
        {
            return "";
        }
        try
        {
            final URI uri = URI.create(rawUrl.trim());
            if (uri.getScheme() == null || uri.getHost() == null)
            {
                return rawUrl.trim();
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
            return rawUrl.trim();
        }
    }
}
