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
package com.xceptance.neodymium.aura;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xceptance.neodymium.ai.console.InteractiveConsoleEngine;
import org.neodymium.ai.util.AtomicFileUtils;
import com.xceptance.neodymium.aura.dto.BrowserProfileDto;
import com.xceptance.neodymium.aura.dto.DatasetSelection;
import com.xceptance.neodymium.aura.dto.RunRequest;
import org.neodymium.common.browser.configuration.BrowserConfiguration;
import org.neodymium.common.browser.configuration.MultibrowserConfiguration;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.neodymium.ai.config.AiConfiguration;
import com.xceptance.neodymium.ai.console.InteractiveConsoleEngine;

/**
 * Service managing the test execution queue, starting test processes, monitoring output,
 * parsing test status statistics, and stopping execution.
 *
 * @author AI-generated: Antigravity
 * @author Xceptance GmbH 2026
 */
public final class AuraQueueService
{
    private static final Logger LOGGER = LoggerFactory.getLogger(AuraQueueService.class);
    private static final Pattern STATS_PATTERN = Pattern
            .compile("Tests run:\\s*(\\d+),\\s*Failures:\\s*(\\d+),\\s*Errors:\\s*(\\d+)(?:,\\s*Skipped:\\s*(\\d+))?");

    private final List<String> currentRunLogs = Collections.synchronizedList(new ArrayList<>());
    private final List<Map<String, Object>> currentRunEvents = Collections.synchronizedList(new ArrayList<>());
    private final List<String> completedFiles = Collections.synchronizedList(new ArrayList<>());

    private final AtomicReference<Process> activeProcess = new AtomicReference<>(null);
    private final AtomicInteger globalTestsRun = new AtomicInteger(0);
    private final AtomicInteger globalPassed = new AtomicInteger(0);
    private final AtomicInteger globalFailed = new AtomicInteger(0);
    private final AtomicInteger globalSkipped = new AtomicInteger(0);
    private final AtomicBoolean runningQueue = new AtomicBoolean(false);
    private final AtomicBoolean registeredAsManagerHost = new AtomicBoolean(false);
    private final AtomicBoolean manuallyStopped = new AtomicBoolean(false);
    private final AtomicBoolean cancelledCurrentTest = new AtomicBoolean(false);
    private final AtomicReference<String> activeFile = new AtomicReference<>("");
    private final AtomicReference<String> currentRunId = new AtomicReference<>("");
    private final AtomicReference<String> currentBatchName = new AtomicReference<>("");
    private final List<Consumer<String>> onRunCompletedListeners = new CopyOnWriteArrayList<>();

    /** Wall-clock start time in ms of the current (or most recent) queue run. */
    private final AtomicLong runStartTimeMs = new AtomicLong(0);

    /** Wall-clock duration in ms of the most recently completed queue run. */
    private final AtomicLong lastRunDurationMs = new AtomicLong(0);

    /** The RunRequest that initiated the most recent queue execution, used for archiving metadata. */
    private final AtomicReference<RunRequest> lastRunRequest = new AtomicReference<>(null);

    private final Set<File> createdTempFiles = Collections.synchronizedSet(new HashSet<>());
    private final Set<String> ingestedExecutionKeys = Collections.synchronizedSet(new HashSet<>());
    private final Object processLifecycleLock = new Object();
    private final AtomicReference<String> lastStoppedRunId = new AtomicReference<>("");

    private final AuraInteractiveService interactiveService;
    private volatile AuraFileService fileService;
    private volatile Path workspaceRoot;
    private volatile Path runsBaseDir;
    private QueueRunProgressListener queueRunProgressListener;

    public AuraQueueService(final AuraReportingService reportingService, final AuraInteractiveService interactiveService)
    {
        this.interactiveService = interactiveService;
    }

    /**
     * Sets the target test project workspace directory where temporary runners and Maven executions run.
     *
     * @param workspaceRoot path to the test project root directory, or {@code null} for CWD
     */
    public void setWorkspaceRoot(final Path workspaceRoot)
    {
        this.workspaceRoot = workspaceRoot != null ? workspaceRoot.toAbsolutePath().normalize() : null;
    }

    public Path getWorkspaceRoot()
    {
        return workspaceRoot;
    }

    /**
     * Sets the runs storage base directory forwarded to spawned test processes via
     * {@code -Dneodymium.ai.storageRuns.directory} and {@code -Daura.report.storage.runs.base-dir}.
     *
     * @param runsBaseDir path to the Aura runs storage directory, or {@code null} for default
     */
    public void setRunsBaseDir(final Path runsBaseDir)
    {
        this.runsBaseDir = runsBaseDir != null ? runsBaseDir.toAbsolutePath().normalize() : null;
    }

    public void markRegisteredAsManagerHost()
    {
        registeredAsManagerHost.set(true);
    }

    public Path getRunsBaseDir()
    {
        return runsBaseDir;
    }

    File resolveWorkspaceFile(final String path)
    {
        final File raw = new File(path);
        if (workspaceRoot != null && !raw.isAbsolute())
        {
            return workspaceRoot.resolve(path).toAbsolutePath().normalize().toFile();
        }
        return raw.getAbsoluteFile();
    }

    File resolveEffectiveRunsDir()
    {
        if (runsBaseDir != null)
        {
            return runsBaseDir.toAbsolutePath().normalize().toFile();
        }
        return new File(AiConfiguration.getInstance().getAuraStorageRunsDirectory());
    }

    /**
     * Injects the {@link AuraFileService} used to validate whether queued YAML files declare
     * executable steps before generating temporary test runners.
     *
     * @param fileService file service instance
     */
    public void setFileService(final AuraFileService fileService)
    {
        this.fileService = fileService;
    }

    private AuraFileService getEffectiveFileService()
    {
        if (this.fileService == null)
        {
            this.fileService = new AuraFileService();
        }
        return this.fileService;
    }

    private String resolveSkipReason(final AuraFileService effectiveFileService, final String file)
    {
        if (file == null || file.isBlank())
        {
            return null;
        }
        if (file.trim().toLowerCase(Locale.ROOT).endsWith(".steps"))
        {
            return "Fragment file (.steps) cannot be executed standalone";
        }
        final File resolved = effectiveFileService.findSourceTestFile(file);
        if (resolved != null && resolved.exists())
        {
            return effectiveFileService.getNonExecutableReason(resolved);
        }
        return null;
    }

    public static void deleteDirRecursively(final File file)
    {
        if (file == null || !file.exists())
        {
            return;
        }
        if (file.isDirectory())
        {
            final File[] children = file.listFiles();
            if (children != null)
            {
                for (final File child : children)
                {
                    deleteDirRecursively(child);
                }
            }
        }
        file.delete();
    }

    public String getCurrentRunId()
    {
        return currentRunId.get();
    }

    public void addRunCompletedListener(final Consumer<String> onRunCompletedListener)
    {
        if (onRunCompletedListener != null && !this.onRunCompletedListeners.contains(onRunCompletedListener))
        {
            this.onRunCompletedListeners.add(onRunCompletedListener);
        }
    }

    public void removeRunCompletedListener(final Consumer<String> onRunCompletedListener)
    {
        if (onRunCompletedListener != null)
        {
            this.onRunCompletedListeners.remove(onRunCompletedListener);
        }
    }

    public void setOnRunCompletedListener(final Consumer<String> onRunCompletedListener)
    {
        addRunCompletedListener(onRunCompletedListener);
    }

    public void setQueueRunProgressListener(final QueueRunProgressListener listener)
    {
        this.queueRunProgressListener = listener;
    }

    public List<String> getCurrentRunLogs()
    {
        return currentRunLogs;
    }

    public List<Map<String, Object>> getCurrentRunEvents()
    {
        return currentRunEvents;
    }

    public List<String> getCompletedFiles()
    {
        return completedFiles;
    }

    public AtomicReference<Process> getActiveProcessReference()
    {
        return activeProcess;
    }

    public Process getActiveProcess()
    {
        return activeProcess.get();
    }

    public int getGlobalTestsRun()
    {
        return globalTestsRun.get();
    }

    public int getGlobalPassed()
    {
        return globalPassed.get();
    }

    public int getGlobalFailed()
    {
        return globalFailed.get();
    }

    public int getGlobalSkipped()
    {
        return globalSkipped.get();
    }

    public boolean isRunningQueue()
    {
        return runningQueue.get();
    }

    public boolean isManuallyStopped()
    {
        return manuallyStopped.get();
    }

    public void setManuallyStopped(final boolean stopped)
    {
        manuallyStopped.set(stopped);
    }

    public String getActiveFile()
    {
        return activeFile.get();
    }

    public long getRunStartTimeMs()
    {
        return runStartTimeMs.get();
    }

    public long getLastRunDurationMs()
    {
        return lastRunDurationMs.get();
    }

    public RunRequest getLastRunRequest()
    {
        return lastRunRequest.get();
    }

    public String getCurrentBatchName()
    {
        return currentBatchName.get();
    }

    public String getLastStoppedRunId()
    {
        return lastStoppedRunId.get();
    }

    /**
     * Checks whether manual stop applies to the given run identifier, preserving isolation
     * for unrelated external runs when a previous queue run was stopped or when Stop was clicked while idle.
     *
     * @param runId the run identifier to check
     * @return {@code true} if execution is manually stopped for the given run (or no runId context is specified)
     */
    public boolean isRunManuallyStopped(final String runId)
    {
        if (!manuallyStopped.get())
        {
            return false;
        }
        if (runId == null || runId.isBlank())
        {
            return true;
        }
        final String cur = currentRunId.get();
        final String last = lastStoppedRunId.get();
        final String target = (cur != null && !cur.isBlank()) ? cur : last;
        if (target == null || target.isBlank())
        {
            // No specific queue run was stopped (e.g. Stop was invoked while idle / post-restart).
            // Avoid rejecting unrelated external runs that identify themselves with a concrete runId.
            return runningQueue.get();
        }
        final String trimmedTarget = target.trim();
        final String trimmedRunId = runId.trim();
        return trimmedTarget.equals(trimmedRunId)
            || InteractiveConsoleEngine.normalizeRunFolder(trimmedTarget)
                .equals(InteractiveConsoleEngine.normalizeRunFolder(trimmedRunId));
    }

    /**
     * Terminates any active queue execution and its subprocess tree during container shutdown.
     * Safe no-op when the queue is idle.
     */
    public void shutdown()
    {
        if (registeredAsManagerHost.compareAndSet(true, false))
        {
            InteractiveConsoleEngine.unregisterManagerHost(this.runsBaseDir);
        }
        if (!runningQueue.get() && activeProcess.get() == null)
        {
            return;
        }
        LOGGER.info("[Aura Server] Shutting down active queue execution and subprocess tree...");
        final Process p;
        synchronized (processLifecycleLock)
        {
            manuallyStopped.set(true);
            final String activeRun = currentRunId.get();
            if (activeRun != null && !activeRun.isBlank())
            {
                lastStoppedRunId.set(activeRun);
            }
            p = activeProcess.getAndSet(null);
        }
        final InteractiveConsoleEngine engine = interactiveService.getCurrentConsoleEngine();
        if (engine != null)
        {
            engine.abort();
        }
        if (p != null)
        {
            terminateProcessTree(p);
        }
        cleanupCreatedTempFiles();
    }

    /**
     * Terminates a spawned subprocess along with its entire descendant process tree (e.g., wrapper shell,
     * Maven, Surefire ForkedBooter, and browser drivers) to prevent orphaned background executions.
     *
     * @param process the root subprocess to terminate
     */
    public static void terminateProcessTree(final Process process)
    {
        if (process == null)
        {
            return;
        }

        final List<ProcessHandle> descendants = new ArrayList<>();
        ProcessHandle rootHandle = null;
        try
        {
            rootHandle = process.toHandle();
            if (rootHandle != null)
            {
                rootHandle.descendants().forEach(descendants::add);
            }
        }
        catch (final UnsupportedOperationException ignored)
        {
        }

        Collections.reverse(descendants);
        for (final ProcessHandle descendant : descendants)
        {
            if (descendant.isAlive())
            {
                try
                {
                    descendant.destroy();
                }
                catch (final Exception ignored)
                {
                }
            }
        }
        if (process.isAlive())
        {
            process.destroy();
        }

        final long graceDeadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        try
        {
            final long remainingMs = Math.max(1L, TimeUnit.NANOSECONDS.toMillis(graceDeadlineNanos - System.nanoTime()));
            if (process.isAlive())
            {
                process.waitFor(remainingMs, TimeUnit.MILLISECONDS);
            }
            for (final ProcessHandle descendant : descendants)
            {
                if (descendant.isAlive())
                {
                    final long descRemainingMs = TimeUnit.NANOSECONDS.toMillis(graceDeadlineNanos - System.nanoTime());
                    if (descRemainingMs <= 0L)
                    {
                        break;
                    }
                    try
                    {
                        descendant.onExit().get(descRemainingMs, TimeUnit.MILLISECONDS);
                    }
                    catch (final TimeoutException | ExecutionException ignored)
                    {
                    }
                }
            }
        }
        catch (final InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }

        final List<ProcessHandle> survivingDescendants = new ArrayList<>();
        if (rootHandle != null)
        {
            try
            {
                rootHandle.descendants().filter(ProcessHandle::isAlive).forEach(survivingDescendants::add);
            }
            catch (final UnsupportedOperationException ignored)
            {
            }
        }
        for (final ProcessHandle descendant : descendants)
        {
            if (descendant.isAlive() && !survivingDescendants.contains(descendant))
            {
                survivingDescendants.add(descendant);
            }
        }
        Collections.reverse(survivingDescendants);

        if (process.isAlive() || !survivingDescendants.isEmpty())
        {
            LOGGER.warn("[Aura Server] Subprocess tree did not stop gracefully on destroy, forcing termination...");
            for (final ProcessHandle descendant : survivingDescendants)
            {
                if (descendant.isAlive())
                {
                    try
                    {
                        descendant.destroyForcibly();
                    }
                    catch (final Exception ignored)
                    {
                    }
                }
            }
            if (process.isAlive())
            {
                process.destroyForcibly();
            }

            final long forceDeadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            try
            {
                final long forceRemainingMs = Math.max(1L, TimeUnit.NANOSECONDS.toMillis(forceDeadlineNanos - System.nanoTime()));
                if (process.isAlive())
                {
                    process.waitFor(forceRemainingMs, TimeUnit.MILLISECONDS);
                }
                for (final ProcessHandle descendant : survivingDescendants)
                {
                    if (descendant.isAlive())
                    {
                        final long descForceMs = TimeUnit.NANOSECONDS.toMillis(forceDeadlineNanos - System.nanoTime());
                        if (descForceMs <= 0L)
                        {
                            break;
                        }
                        try
                        {
                            descendant.onExit().get(descForceMs, TimeUnit.MILLISECONDS);
                        }
                        catch (final TimeoutException | ExecutionException ignored)
                        {
                        }
                    }
                }
            }
            catch (final InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
        }
        LOGGER.info("[Aura Server] Active test subprocess tree terminated.");
    }

    public void stopCurrentTest()
    {
        LOGGER.info("[Aura Server] Aborting active test subprocess...");
        cancelledCurrentTest.set(true);
        final InteractiveConsoleEngine engine = interactiveService.getCurrentConsoleEngine();
        if (engine != null)
        {
            engine.abort();
            final String activeRunId = (currentRunId.get() != null && !currentRunId.get().isBlank())
                ? currentRunId.get()
                : engine.getRunId();
            final String existingJson = engine.getCurrentStateJson();
            if (existingJson != null && !existingJson.isBlank() && !"{}".equals(existingJson.trim()))
            {
                try
                {
                    final ObjectMapper mapper = new ObjectMapper();
                    final JsonNode parsedNode = mapper.readTree(existingJson);
                    if (parsedNode instanceof ObjectNode objNode)
                    {
                        final String payloadRunId = objNode.path("runId").asText("");
                        final boolean runIdMatches = activeRunId == null || activeRunId.isBlank()
                            || payloadRunId.isBlank()
                            || payloadRunId.equals(activeRunId)
                            || InteractiveConsoleEngine.normalizeRunFolder(payloadRunId)
                                .equals(InteractiveConsoleEngine.normalizeRunFolder(activeRunId));
                        if (runIdMatches)
                        {
                            if (payloadRunId.isBlank() && activeRunId != null && !activeRunId.isBlank())
                            {
                                objNode.put("runId", activeRunId);
                            }
                            final String existingStatus = objNode.path("status").asText("");
                            final boolean existingRunActive = objNode.has("runActive")
                                && objNode.get("runActive").isBoolean()
                                && objNode.get("runActive").asBoolean();
                            if (!isFinalExecutionStatus(existingStatus) || existingRunActive)
                            {
                                objNode.put("runActive", false);
                                if (!isFinalExecutionStatus(existingStatus))
                                {
                                    objNode.put("status", "skipped");
                                    objNode.put("runnerStatus", "cancelled");
                                    objNode.put("message", "Test execution cancelled by user.");
                                }
                                engine.pushState(mapper.writeValueAsString(objNode));
                            }
                        }
                    }
                }
                catch (final Exception e)
                {
                    LOGGER.warn("[Aura Server] Failed to update active console engine state on stop: {}", e.getMessage());
                }
            }
        }
        broadcastLog("[WARN] Test execution cancelled by user.");
        final Process p;
        synchronized (processLifecycleLock)
        {
            p = activeProcess.getAndSet(null);
        }
        if (p != null)
        {
            terminateProcessTree(p);
        }
    }

    public void stopProcess()
    {
        LOGGER.info("[Aura Server] Setting manuallyStopped=true.");
        synchronized (processLifecycleLock)
        {
            manuallyStopped.set(true);
            final String activeRun = currentRunId.get();
            if (activeRun != null && !activeRun.isBlank())
            {
                lastStoppedRunId.set(activeRun);
            }
        }
        stopCurrentTest();
        cleanupCreatedTempFiles();
    }

    private void cleanupCreatedTempFiles()
    {
        synchronized (createdTempFiles)
        {
            for (final File f : createdTempFiles)
            {
                if (f != null && f.exists())
                {
                    f.delete();
                    LOGGER.info("[Aura Server] Deleted temporary test runner: {}", f.getAbsolutePath());
                }
            }
            createdTempFiles.clear();
        }
    }

    public void broadcastLog(final String line)
    {
        final String cleanLine = NeodymiumAuraManager.stripAnsi(line);
        currentRunLogs.add(cleanLine);
    }

    private void broadcastInteractiveConsoleReady(final String url)
    {
        final Map<String, Object> event = new HashMap<>();
        event.put("type", "interactiveConsoleReady");
        event.put("url", url);
        currentRunEvents.add(event);
    }

    public void executeQueue(final RunRequest req, final int serverPort)
    {
        if (runningQueue.getAndSet(true))
        {
            LOGGER.warn("[Aura Server] Cannot execute run queue: execution already in progress!");
            return;
        }

        globalTestsRun.set(0);
        globalPassed.set(0);
        globalFailed.set(0);
        globalSkipped.set(0);
        manuallyStopped.set(false);
        cancelledCurrentTest.set(false);
        lastStoppedRunId.set("");
        currentRunLogs.clear();
        currentRunEvents.clear();
        completedFiles.clear();
        ingestedExecutionKeys.clear();
        interactiveService.resetExecutionIndexes();

        final long startTime = System.currentTimeMillis();
        runStartTimeMs.set(startTime);
        lastRunDurationMs.set(0);
        final String generatedRunId = (req.targetRunId != null && !req.targetRunId.isBlank())
                ? req.targetRunId
                : "run_" + new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date(startTime));
        currentRunId.set(generatedRunId);
        lastRunRequest.set(req);

        final Thread thread = new Thread(() -> {
            final File tempRunnerDir = resolveWorkspaceFile("src/test/java/com/xceptance/neodymium/aura/sandbox");

            try
            {
                final File allureResultsDir = resolveWorkspaceFile("target/aura-sandbox/allure-results");
                if (allureResultsDir.exists())
                {
                    deleteDirRecursively(allureResultsDir);
                }
                final File allureReportSiteDir = resolveWorkspaceFile("target/aura-sandbox/site/allure-maven-plugin");
                if (allureReportSiteDir.exists())
                {
                    deleteDirRecursively(allureReportSiteDir);
                }
                final File defaultSiteDir = resolveWorkspaceFile("target/site/allure-maven-plugin");
                if (defaultSiteDir.exists())
                {
                    deleteDirRecursively(defaultSiteDir);
                }

                final List<DatasetSelection> preservedDatasets = new ArrayList<>();
                if (req.datasets != null)
                {
                    for (final DatasetSelection selection : req.datasets)
                    {
                        if (selection != null)
                        {
                            final DatasetSelection ds = new DatasetSelection();
                            ds.file = selection.file;
                            ds.id = selection.id;
                            ds.browserProfiles = (selection.browserProfiles != null && !selection.browserProfiles.isEmpty())
                                    ? new ArrayList<>(selection.browserProfiles)
                                    : null;
                            preservedDatasets.add(ds);
                        }
                    }
                }
                req.datasets = preservedDatasets;

                final AuraFileService effectiveFileService = getEffectiveFileService();
                final List<ExecutionBatch> batches = new ArrayList<>();
                final Set<String> loggedSkippedFiles = new HashSet<>();
                final List<DatasetSelection> executableSelections = new ArrayList<>();
                if (req.datasets != null)
                {
                    for (final DatasetSelection selection : req.datasets)
                    {
                        if (selection.file == null || selection.file.isBlank())
                        {
                            continue;
                        }
                        final String skipReason = resolveSkipReason(effectiveFileService, selection.file);
                        if (skipReason != null)
                        {
                            if (loggedSkippedFiles.add(selection.file))
                            {
                                LOGGER.warn("[Aura Server] Skipping non-executable YAML file [{}]: {}", selection.file, skipReason);
                                broadcastLog("[WARN] Skipping non-executable YAML file: " + selection.file + " (" + skipReason + ")");
                            }
                            continue;
                        }
                        executableSelections.add(selection);
                        final List<String> profiles = getEffectiveBrowserProfiles(selection, req.globalBrowserProfiles);

                        ExecutionBatch existingBatch = null;
                        if (!req.interactive)
                        {
                            for (final ExecutionBatch b : batches)
                            {
                                if (b.file.equals(selection.file) && b.targetProfiles.equals(profiles))
                                {
                                    existingBatch = b;
                                    break;
                                }
                            }
                        }

                        if (existingBatch != null)
                        {
                            if (selection.id != null && !selection.id.isBlank() && !existingBatch.datasetIds.contains(selection.id))
                            {
                                existingBatch.datasetIds.add(selection.id);
                            }
                        }
                        else
                        {
                            final ExecutionBatch batch = new ExecutionBatch(selection.file, profiles);
                            if (selection.id != null && !selection.id.isBlank())
                            {
                                batch.datasetIds.add(selection.id);
                            }
                            batches.add(batch);
                        }
                    }
                }
                req.datasets = executableSelections;

                if (batches.isEmpty())
                {
                    LOGGER.warn("[Aura Server] No executable YAML playbooks found in run request. Execution skipped.");
                    broadcastLog("[WARN] No executable YAML playbooks to run. Execution skipped.");
                    return;
                }

                LOGGER.info("[Aura Server] Starting execution of {} dataset(s) across {} batch(es) in queue.",
                        req.datasets.size(), batches.size());

                String suiteTagVal = "";
                if (req.tags != null)
                {
                    for (final Map.Entry<String, List<String>> tagEntry : req.tags.entrySet())
                    {
                        if (tagEntry.getKey() != null && ("suite".equalsIgnoreCase(tagEntry.getKey().trim()) || "batch".equalsIgnoreCase(tagEntry.getKey().trim())))
                        {
                            if (tagEntry.getValue() != null)
                            {
                                for (final String val : tagEntry.getValue())
                                {
                                    if (val != null && !val.isBlank()
                                            && !"Default".equalsIgnoreCase(val.trim())
                                            && !"Unknown".equalsIgnoreCase(val.trim())
                                            && !"Queue".equalsIgnoreCase(val.trim())
                                            && !"Suite".equalsIgnoreCase(val.trim())
                                            && !"ALL".equalsIgnoreCase(val.trim())
                                            && !"N/A".equalsIgnoreCase(val.trim()))
                                    {
                                        suiteTagVal = val.trim();
                                        break;
                                    }
                                }
                            }
                        }
                        if (!suiteTagVal.isBlank())
                        {
                            break;
                        }
                    }
                }

                final String configuredBatch = (req.batchName != null && !req.batchName.isBlank())
                        ? req.batchName.trim()
                        : System.getProperty("batchName", System.getProperty("neodymium.batchName", ""));

                final String resolvedBatch = (!configuredBatch.isBlank()
                        && !"Default".equalsIgnoreCase(configuredBatch)
                        && !"Unknown".equalsIgnoreCase(configuredBatch)
                        && !"Queue".equalsIgnoreCase(configuredBatch)
                        && !"Suite".equalsIgnoreCase(configuredBatch)
                        && !"ALL".equalsIgnoreCase(configuredBatch)
                        && !"N/A".equalsIgnoreCase(configuredBatch))
                        ? configuredBatch
                        : suiteTagVal;

                final String effectiveBatchName = resolvedBatch;
                currentBatchName.set(effectiveBatchName);

                final String effectiveEnv = (req.environment != null && !req.environment.isBlank())
                        ? req.environment.trim()
                        : System.getProperty("environment", System.getProperty("neodymium.environment", null));

                final String runId = generatedRunId;
                final List<File> runStorageDirs = List.of(
                    new File(resolveEffectiveRunsDir(), runId),
                    new File(resolveWorkspaceFile(AiConfiguration.getInstance().getConsoleExecutionLogsDirectory()), runId)
                );

                boolean runStarted = false;
                if (!manuallyStopped.get())
                {
                    runStarted = true;
                    if (queueRunProgressListener != null)
                    {
                        try
                        {
                            queueRunProgressListener.onRunStarted(generatedRunId, effectiveBatchName, effectiveEnv, req.tags);
                        }
                        catch (final Exception e)
                        {
                            LOGGER.warn("[Aura Server] QueueRunProgressListener.onRunStarted failed: {}", e.getMessage());
                        }
                    }
                }

                if (runStarted)
                {
                    for (int i = 0; i < batches.size(); i++)
                    {
                        if (manuallyStopped.get())
                        {
                            if (!Boolean.getBoolean("neodymium.ai.test"))
                            {
                                finalizeCancelledRunSnapshots(batches, i, runId, runStorageDirs, null, null);
                            }
                            else
                            {
                                clearRunActiveOnExistingSnapshots(runStorageDirs);
                            }
                            break;
                        }

                        final ExecutionBatch batch = batches.get(i);
                        final String file = batch.file;
                        final List<String> ids = batch.datasetIds;
                        final List<String> targetProfiles = batch.targetProfiles;

                        activeFile.set(file);

                        final boolean isTestMode = Boolean.getBoolean("neodymium.ai.test");
                        if (isTestMode)
                        {
                            LOGGER.info("[AI Manager Server] Test mode active. Simulating queue execution for {} with profiles {}", file, targetProfiles);
                            final long delayMs = Long.getLong("neodymium.ai.test.simulation.delayMs", 0L);
                            if (delayMs > 0)
                            {
                                try
                                {
                                    Thread.sleep(delayMs);
                                }
                                catch (final InterruptedException e)
                                {
                                    Thread.currentThread().interrupt();
                                }
                            }
                            if (manuallyStopped.get())
                            {
                                clearRunActiveOnExistingSnapshots(runStorageDirs);
                                break;
                            }
                            broadcastLog("[INFO] Test mode active: simulating Maven subprocess for " + file + " [Profiles: " + targetProfiles + "]");
                            final int simRuns = Math.max(1, ids.size()) * Math.max(1, targetProfiles.size());
                            broadcastLog("[INFO] Tests run: " + simRuns + ", Failures: 0, Errors: 0, Skipped: 0");
                            globalTestsRun.addAndGet(simRuns);
                            globalPassed.addAndGet(simRuns);
                            completedFiles.add(file);
                            continue;
                        }

                    // Generate temporary runner
                    final String safeName = file.replaceAll("[^a-zA-Z0-9]", "_");
                    final String className = "Aura_" + safeName + "_Test";
                    final File tempRunnerFile = new File(tempRunnerDir, className + ".java");

                    final StringBuilder browserAnnotations = new StringBuilder();
                    for (final String profile : targetProfiles)
                    {
                        browserAnnotations.append("@Browser(\"").append(profile.replace("\"", "\\\"")).append("\")\n");
                    }

                    tempRunnerDir.mkdirs();
                    final String runnerSource = "package com.xceptance.neodymium.aura.sandbox;\n\n" +
                            "import org.neodymium.common.browser.Browser;\n" +
                            "import org.neodymium.common.testdata.DataFolder;\n" +
                            "import org.neodymium.junit5.NeodymiumTest;\n" +
                            "import org.neodymium.ai.junit.NeodymiumAiTest;\n" +
                            "import org.junit.jupiter.api.DisplayName;\n\n" +
                            browserAnnotations.toString() +
                            "@DataFolder(\".\")\n" +
                            "@NeodymiumAiTest\n" +
                            "@DisplayName(\"YAML Test: " + file.replace("\"", "\\\"") + "\")\n" +
                            "public final class " + className + "\n" +
                            "{\n" +
                            "    @NeodymiumTest\n" +
                            "    public final void executeYamlTest() throws Throwable\n" +
                            "    {\n" +
                            "    }\n" +
                            "}\n";
                    Files.writeString(tempRunnerFile.toPath(), runnerSource, StandardCharsets.UTF_8);
                    LOGGER.info("[Aura Server] Created temporary test runner with profiles {}: {}",
                            targetProfiles, tempRunnerFile.getAbsolutePath());
                    createdTempFiles.add(tempRunnerFile);
                    tempRunnerFile.deleteOnExit();

                    final StringBuilder idFilterBuilder = new StringBuilder();
                    boolean hasIds = false;
                    for (int j = 0; j < ids.size(); j++)
                    {
                        if (ids.get(j) != null)
                        {
                            if (hasIds)
                            {
                                idFilterBuilder.append("|");
                            }
                            else
                            {
                                idFilterBuilder.append("^(");
                            }
                            idFilterBuilder.append(ids.get(j).replaceAll("([\\\\.*+?^${}()|\\[\\]])", "\\\\$1"));
                            hasIds = true;
                        }
                    }
                    if (hasIds)
                    {
                        idFilterBuilder.append(")$");
                    }

                    broadcastLog("\n[INFO] Spawning Maven Subprocess for YAML test: " + file + " [Datasets: " + ids
                            + "]...");

                    final List<String> command = new ArrayList<>();
                    final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(runId);
                    interactiveService.setCurrentConsoleEngine(engine);

                    final ObjectNode preBatchNode = new ObjectMapper().createObjectNode();
                    preBatchNode.put("name", effectiveBatchName);
                    preBatchNode.put("description", "");
                    preBatchNode.put("environment", "Default");
                    if (req.tags != null && !req.tags.isEmpty())
                    {
                        final ObjectNode tagsNode = preBatchNode.putObject("tags");
                        for (final Map.Entry<String, List<String>> tagEntry : req.tags.entrySet())
                        {
                            if (tagEntry.getKey() != null && !tagEntry.getKey().isBlank() && tagEntry.getValue() != null)
                            {
                                final ArrayNode tagArray = tagsNode.putArray(tagEntry.getKey().trim());
                                for (final String val : tagEntry.getValue())
                                {
                                    if (val != null && !val.isBlank())
                                    {
                                        tagArray.add(val.trim());
                                    }
                                }
                            }
                        }
                    }
                    for (final File runDir : runStorageDirs)
                    {
                        if (!runDir.exists())
                        {
                            runDir.mkdirs();
                        }
                        final File batchJsonFile = new File(runDir, "batch.json");
                        if (!batchJsonFile.exists())
                        {
                            try
                            {
                                new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(batchJsonFile, preBatchNode);
                            }
                            catch (final Exception e)
                            {
                                LOGGER.warn("[Aura Server] Failed to pre-create batch.json in {}: {}", runDir.getAbsolutePath(), e.getMessage());
                            }
                        }
                    }

                    if (req.interactive)
                    {
                        broadcastInteractiveConsoleReady("/interactive_console.html");
                    }

                    final String os = System.getProperty("os.name").toLowerCase();
                    if (os.contains("win"))
                    {
                        command.add("cmd.exe");
                        command.add("/c");
                        command.add("mvn");
                    }
                    else
                    {
                        if (new File("/usr/bin/stdbuf").exists() || new File("/bin/stdbuf").exists())
                        {
                            command.add("stdbuf");
                            command.add("-oL");
                            command.add("-eL");
                        }
                        command.add("mvn");
                    }
                    command.add("test");
                    command.add("-Dtest=com.xceptance.neodymium.aura.sandbox." + className);
                    command.add("-Dneodymium.testFileFilter=" + file.replace(".", "\\."));
                    command.add("-Dneodymium.ai.console.screenshotsDir=" + resolveWorkspaceFile("target/aura-sandbox/ai-console-screenshots").getAbsolutePath());
                    command.add("-Dneodymium.ai.report.endpoints=");
                    if (runsBaseDir != null)
                    {
                        final String resolvedRunsPath = runsBaseDir.toAbsolutePath().normalize().toString();
                        command.add("-Dneodymium.ai.storageRuns.directory=" + resolvedRunsPath);
                        command.add("-Daura.report.storage.runs.base-dir=" + resolvedRunsPath);
                    }
                    if (hasIds)
                    {
                        command.add("-Dneodymium.testIdFilter=" + idFilterBuilder.toString());
                    }
                    for (final String profile : targetProfiles)
                    {
                        command.add("-Dbrowserprofile." + profile + ".headless=" + req.headless);
                    }
                    command.add("-Dbrowserprofile.global.headless=" + req.headless);
                    command.add("-Dbrowserprofile.Default.headless=" + req.headless);
                    command.add("-Dselenide.headless=" + req.headless);
                    command.add("-Dneodymium.ai.interactive=" + req.interactive);
                    command.add("-Dvideo.enableFilming=" + req.video);
                    command.add("-Dvideo.filmAutomatically=" + req.video);
                    command.add("-Dgif.enableFilming=" + req.video);
                    command.add("-Dgif.filmAutomatically=" + req.video);
                    if (req.video)
                    {
                        if (req.videoOnlyOnFailure)
                        {
                            command.add("-Dvideo.appendAllRecordingsToAllureReport=false");
                            command.add("-Dvideo.attachOnlyOnFailure=true");
                            command.add("-Dgif.appendAllRecordingsToAllureReport=false");
                            command.add("-Dgif.attachOnlyOnFailure=true");
                        }
                        else
                        {
                            command.add("-Dvideo.appendAllRecordingsToAllureReport=true");
                            command.add("-Dvideo.attachOnlyOnFailure=false");
                            command.add("-Dgif.appendAllRecordingsToAllureReport=true");
                            command.add("-Dgif.attachOnlyOnFailure=false");
                        }
                    }
                    command.add("-Dneodymium.ai.executionMode=" + (req.executionMode != null ? req.executionMode : "LLM_RECORDING"));
                    command.add("-Dneodymium.managerActive=true");
                    command.add("-Dneodymium.ai.test=" + System.getProperty("neodymium.ai.test", "false"));
                    command.add("-Dneodymium.managerRunId=" + runId);
                    command.add("-Dneodymium.runId=" + runId);
                    command.add("-Dneodymium.managerUrl=http://localhost:" + serverPort);
                    command.add("-DbatchName=" + effectiveBatchName);
                    command.add("-Dneodymium.batchName=" + effectiveBatchName);
                    if (req.tags != null && !req.tags.isEmpty())
                    {
                        for (final Map.Entry<String, List<String>> tagEntry : req.tags.entrySet())
                        {
                            if (tagEntry.getKey() != null && !tagEntry.getKey().isBlank() && tagEntry.getValue() != null)
                            {
                                final String tagKey = tagEntry.getKey().trim();
                                final List<String> cleanVals = new ArrayList<>();
                                for (final String val : tagEntry.getValue())
                                {
                                    if (val != null && !val.isBlank())
                                    {
                                        cleanVals.add(val.trim());
                                    }
                                }
                                if (!cleanVals.isEmpty())
                                {
                                    command.add("-Dneodymium.tag." + tagKey + "=" + String.join(",", cleanVals));
                                }
                            }
                        }
                    }
                    command.add("-Dfile.encoding=UTF-8");
                    command.add("-Dsun.stdout.encoding=UTF-8");
                    command.add("-Dsun.stderr.encoding=UTF-8");
                    command.add("-Dnative.encoding=UTF-8");
                    command.add("-DforkCount=1");
                    command.add("-DreuseForks=true");
                    command.add("-Dsurefire.useFile=false");
                    command.add("-Dsurefire.streamLogs=true");
                    command.add("-Dsurefire.console.output.reporter.stdout=true");

                    LOGGER.info("[Aura Server] Executing command: {}", String.join(" ", command));
                    broadcastLog("[INFO] Command: " + String.join(" ", command));
                    broadcastLog("[INFO] ------------------------------------------------------------------------");

                    final ProcessBuilder pb = new ProcessBuilder(command);
                    if (workspaceRoot != null)
                    {
                        pb.directory(workspaceRoot.toAbsolutePath().normalize().toFile());
                    }
                    final String javaHome = System.getProperty("java.home");
                    if (javaHome != null && !javaHome.isBlank())
                    {
                        pb.environment().put("JAVA_HOME", javaHome);
                    }
                    pb.environment().put("MAVEN_OPTS",
                            "-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8");
                    pb.redirectErrorStream(true);

                    Process startedProcess = null;
                    IOException startError = null;
                    boolean abortedBeforeStart = false;
                    synchronized (processLifecycleLock)
                    {
                        if (manuallyStopped.get())
                        {
                            abortedBeforeStart = true;
                        }
                        else
                        {
                            try
                            {
                                startedProcess = pb.start();
                                activeProcess.set(startedProcess);
                            }
                            catch (final IOException e)
                            {
                                startError = e;
                            }
                        }
                    }
                    if (abortedBeforeStart)
                    {
                        broadcastLog("[WARN] Process execution aborted by user before subprocess startup.");
                        finalizeCancelledRunSnapshots(batches, i, runId, runStorageDirs, null, null);
                        break;
                    }
                    if (startError != null)
                    {
                        LOGGER.error("[Aura Server] Failed to start subprocess for " + file, startError);
                        broadcastLog("[ERROR] Failed to start process: " + startError.getMessage());
                        globalTestsRun.incrementAndGet();
                        globalFailed.incrementAndGet();
                        completedFiles.add(file);
                        continue;
                    }
                    final Process p = startedProcess;

                    // Scan for finished execution JSONs while the subprocess is still alive, so that
                    // completed tests show up in the run report without waiting for the whole batch
                    // (one Maven subprocess runs all datasets of a test file) to terminate.
                    final AtomicInteger batchIngestedRuns = new AtomicInteger(0);
                    final AtomicInteger batchReportedSurefireRuns = new AtomicInteger(0);
                    final AtomicBoolean midRunScanActive = new AtomicBoolean(true);
                    final Thread midRunScanThread;
                    if (queueRunProgressListener != null)
                    {
                        midRunScanThread = new Thread(() -> {
                            while (midRunScanActive.get())
                            {
                                try
                                {
                                    Thread.sleep(3000L);
                                }
                                catch (final InterruptedException e)
                                {
                                    Thread.currentThread().interrupt();
                                    return;
                                }
                                if (!midRunScanActive.get())
                                {
                                    return;
                                }
                                try
                                {
                                    ingestBatchExecutionFiles(queueRunProgressListener, runId, className, runStorageDirs, true, batchIngestedRuns, batchReportedSurefireRuns);
                                }
                                catch (final Exception e)
                                {
                                    LOGGER.warn("[Aura Server] Mid-run execution scan failed: {}", e.getMessage());
                                }
                            }
                        }, "AuraQueueMidRunExecutionScanner");
                        midRunScanThread.setDaemon(true);
                        midRunScanThread.start();
                    }
                    else
                    {
                        midRunScanThread = null;
                    }

                    final AtomicInteger fileTestsRun = new AtomicInteger(0);
                    final AtomicInteger fileFailures = new AtomicInteger(0);
                    final AtomicInteger fileErrors = new AtomicInteger(0);
                    final AtomicInteger fileSkipped = new AtomicInteger(0);

                    int prevReportedRuns = 0;
                    int prevReportedPassed = 0;
                    int prevReportedFailed = 0;
                    int prevReportedSkipped = 0;

                    final List<String> fileSubprocessLogs = new ArrayList<>();
                    try (final BufferedReader reader = new BufferedReader(
                            new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8)))
                    {
                        String line;
                        while ((line = reader.readLine()) != null)
                        {
                            broadcastLog(line);
                            fileSubprocessLogs.add(line);
                            LOGGER.info("[Aura Subprocess] {}", stripAnsi(line));

                            final String cleanLine = stripAnsi(line);
                            final Matcher consoleMatcher = java.util.regex.Pattern
                                    .compile("Interactive Console:\\s*(http://.*)").matcher(cleanLine);
                            if (consoleMatcher.find()
                                    && !AiConfiguration.getInstance().isManagerActive())
                            {
                                broadcastInteractiveConsoleReady(consoleMatcher.group(1));
                            }

                            final Matcher m = STATS_PATTERN.matcher(cleanLine);
                            if (m.find())
                            {
                                final int currentRuns = Integer.parseInt(m.group(1));
                                final int currentFailures = Integer.parseInt(m.group(2)) + Integer.parseInt(m.group(3));
                                final int currentSkipped = m.group(4) != null ? Integer.parseInt(m.group(4)) : 0;
                                final int currentPassed = Math.max(0, currentRuns - currentFailures - currentSkipped);

                                fileTestsRun.set(currentRuns);
                                fileFailures.set(Integer.parseInt(m.group(2)));
                                fileErrors.set(Integer.parseInt(m.group(3)));
                                fileSkipped.set(currentSkipped);

                                final int alreadyIngested = batchIngestedRuns.get();
                                final int uningestedCurrentRuns = Math.max(0, currentRuns - alreadyIngested);

                                if (uningestedCurrentRuns > prevReportedRuns)
                                {
                                    final int deltaToApply = uningestedCurrentRuns - prevReportedRuns;
                                    globalTestsRun.addAndGet(deltaToApply);
                                    final int deltaPassed = currentPassed - prevReportedPassed;
                                    final int deltaFailed = currentFailures - prevReportedFailed;
                                    final int deltaSkipped = currentSkipped - prevReportedSkipped;

                                    if (deltaPassed > 0)
                                    {
                                        globalPassed.addAndGet(Math.min(deltaPassed, deltaToApply));
                                    }
                                    if (deltaFailed > 0)
                                    {
                                        globalFailed.addAndGet(Math.min(deltaFailed, deltaToApply));
                                    }
                                    if (deltaSkipped > 0)
                                    {
                                        globalSkipped.addAndGet(Math.min(deltaSkipped, deltaToApply));
                                    }
                                }
                                prevReportedRuns = Math.max(prevReportedRuns, uningestedCurrentRuns);
                                batchReportedSurefireRuns.set(currentRuns);
                                prevReportedPassed = currentPassed;
                                prevReportedFailed = currentFailures;
                                prevReportedSkipped = currentSkipped;
                            }
                        }
                    }
                    catch (final IOException e)
                    {
                        final boolean isStopped = manuallyStopped.get() || !p.isAlive() || activeProcess.get() == null;
                        final boolean isExpectedStreamClose = e.getMessage() != null
                                && (e.getMessage().equalsIgnoreCase("Stream closed")
                                        || e.getMessage().toLowerCase().contains("pipe closed")
                                        || e.getMessage().toLowerCase().contains("bad file descriptor"));

                        if (isStopped || isExpectedStreamClose)
                        {
                            LOGGER.debug("[Aura Server] Subprocess stream closed for {} during process termination/stop: {}", file, e.getMessage());
                        }
                        else
                        {
                            LOGGER.error("[Aura Server] Error reading subprocess stream for " + file, e);
                            broadcastLog("[ERROR] Error reading process output: " + e.getMessage());
                        }
                    }

                    int exitCode = -1;
                    try
                    {
                        exitCode = p.waitFor();
                    }
                    catch (final InterruptedException e)
                    {
                        Thread.currentThread().interrupt();
                        LOGGER.warn("[Aura Server] Execution thread interrupted waiting for {}", file);
                        broadcastLog("[WARN] Thread interrupted while waiting for process completion.");
                    }

                    LOGGER.info("[Aura Server] Subprocess for {} completed with exit code: {}", file, exitCode);

                    midRunScanActive.set(false);
                    if (midRunScanThread != null)
                    {
                        midRunScanThread.interrupt();
                        try
                        {
                            midRunScanThread.join(2000L);
                        }
                        catch (final InterruptedException e)
                        {
                            Thread.currentThread().interrupt();
                        }
                    }

                    final boolean testWasCancelled = cancelledCurrentTest.getAndSet(false);

                    if (manuallyStopped.get())
                    {
                        broadcastLog("[WARN] Process execution aborted by user.");
                        synchronized (processLifecycleLock)
                        {
                            activeProcess.set(null);
                        }
                        finalizeCancelledRunSnapshots(batches, i, runId, runStorageDirs, batchIngestedRuns, batchReportedSurefireRuns);
                        break;
                    }

                    if (fileTestsRun.get() == 0 && batchIngestedRuns.get() == 0)
                    {
                        globalTestsRun.incrementAndGet();
                        if (testWasCancelled)
                        {
                            globalSkipped.incrementAndGet();
                            broadcastLog("[WARN] Test execution cancelled by user. Marked as skipped.");
                        }
                        else if (exitCode != 0)
                        {
                            globalFailed.incrementAndGet();
                            broadcastLog("[ERROR] Process exited with code " + exitCode + " and no tests were run.");
                        }
                        else
                        {
                            globalPassed.incrementAndGet();
                        }
                    }
                    else if (testWasCancelled)
                    {
                        globalSkipped.incrementAndGet();
                        broadcastLog("[WARN] Test execution cancelled by user. Marked as skipped.");
                    }

                    completedFiles.add(file);
                    synchronized (processLifecycleLock)
                    {
                        activeProcess.set(null);
                    }

                    final boolean isFailedRun = exitCode != 0 || fileFailures.get() > 0 || fileErrors.get() > 0;
                    final String extractedError = isFailedRun ? extractSubprocessErrorMessage(fileSubprocessLogs) : null;
                    updateExecutionSnapshotsAndFallbacks(
                            runId,
                            className,
                            ids,
                            targetProfiles,
                            runStorageDirs,
                            exitCode,
                            isFailedRun,
                            testWasCancelled,
                            extractedError);

                    if (queueRunProgressListener != null)
                    {
                        try
                        {
                            ingestBatchExecutionFiles(queueRunProgressListener, runId, className, runStorageDirs, false, batchIngestedRuns, batchReportedSurefireRuns);
                        }
                        catch (final Exception e)
                        {
                            LOGGER.warn("[Aura Server] QueueRunProgressListener.onTestExecutionCompleted failed for batch {}: {}", file, e.getMessage());
                        }
                    }
                }
                }

                if (runStarted)
                {
                    final String completedRunId = currentRunId.get();
                    final Map<String, Object> event = new HashMap<>();
                    event.put("type", "reportReady");
                    event.put("reportId", completedRunId);
                    synchronized (currentRunEvents)
                    {
                        currentRunEvents.add(event);
                    }

                    final boolean stopped = manuallyStopped.get();
                    if (stopped)
                    {
                        LOGGER.info("[Aura Server] Queue execution cancelled. Total: {}, Passed: {}, Failed: {}, Skipped: {}",
                                globalTestsRun.get(), globalPassed.get(), globalFailed.get(), globalSkipped.get());
                        broadcastLog("\n[WARN] Queue execution cancelled by user.");
                    }
                    else
                    {
                        LOGGER.info("[Aura Server] Queue execution completed. Total: {}, Passed: {}, Failed: {}",
                                globalTestsRun.get(), globalPassed.get(), globalFailed.get());
                        broadcastLog("\n[INFO] Queue execution completed.");
                    }

                    if (queueRunProgressListener != null)
                    {
                        try
                        {
                            if (stopped)
                            {
                                queueRunProgressListener.onRunCancelled(completedRunId);
                            }
                            else
                            {
                                queueRunProgressListener.onRunFinished(completedRunId);
                            }
                        }
                        catch (final Exception e)
                        {
                            LOGGER.warn("[Aura Server] QueueRunProgressListener completion callback failed: {}", e.getMessage());
                        }
                    }
                }
                else
                {
                    LOGGER.info("[Aura Server] Queue execution cancelled prior to startup for runId: {}", generatedRunId);
                    broadcastLog("\n[WARN] Queue execution cancelled before startup.");
                }
            }
            catch (final Exception e)
            {
                LOGGER.error("[Aura Server] Exception during queue execution", e);
                broadcastLog("[ERROR] Queue execution failed: " + e.getMessage());
            }
            finally
            {
                cleanupCreatedTempFiles();
                File parent = tempRunnerDir;
                while (parent != null && parent.getPath().replace('\\', '/').contains("src/test/java/com/xceptance/neodymium/aura/sandbox"))
                {
                    final File[] children = parent.listFiles();
                    if (children == null || children.length == 0)
                    {
                        parent.delete();
                        parent = parent.getParentFile();
                    }
                    else
                    {
                        break;
                    }
                }
                if (runStartTimeMs.get() > 0)
                {
                    lastRunDurationMs.set(Math.max(0, System.currentTimeMillis() - runStartTimeMs.get()));
                }
                final String completedRunId = currentRunId.get();
                synchronized (processLifecycleLock)
                {
                    if (manuallyStopped.get() && completedRunId != null && !completedRunId.isBlank())
                    {
                        lastStoppedRunId.set(completedRunId);
                    }
                    activeProcess.set(null);
                }
                runningQueue.set(false);
                activeFile.set("");
                currentRunId.set("");
                currentBatchName.set("");
                for (final Consumer<String> listener : onRunCompletedListeners)
                {
                    try
                    {
                        LOGGER.info("[Aura Server] Notifying run completion listener for runId: {}", completedRunId);
                        listener.accept(completedRunId);
                    }
                    catch (final Exception e)
                    {
                        LOGGER.error("[Aura Server] Error in onRunCompletedListener for runId {}: {}", completedRunId, e.getMessage(), e);
                    }
                }
            }
        });
        thread.setName("NeodymiumAuraQueueExecutor");
        thread.start();
    }

    /**
     * Inspects stored execution files following batch subprocess completion, marks non-final executions
     * with the appropriate outcome, and generates fallback execution records only for missing variations
     * strictly bounded by the expected batch variation count.
     *
     * @param runId active queue run identifier
     * @param className test class name
     * @param ids dataset identifiers requested for this batch
     * @param targetProfiles browser profiles targeted for execution
     * @param runStorageDirs directories where console execution JSONs are stored
     * @param exitCode subprocess exit code
     * @param isFailedRun true if process exited non-zero or failures/errors were reported
     * @param testWasCancelled true if execution was manually aborted
     * @param extractedError concise error message extracted from subprocess logs, if any
     */
    public void updateExecutionSnapshotsAndFallbacks(
            final String runId,
            final String className,
            final List<String> ids,
            final List<String> targetProfiles,
            final List<File> runStorageDirs,
            final int exitCode,
            final boolean isFailedRun,
            final boolean testWasCancelled,
            final String extractedError)
    {
        final String primaryBrowser = (!targetProfiles.isEmpty()) ? targetProfiles.get(0) : "Default";
        final String statusStr = testWasCancelled ? "skipped" : (isFailedRun ? "failed" : "passed");
        final ObjectMapper mapper = new ObjectMapper();

        for (final File baseDir : runStorageDirs)
        {
            final File classDir = new File(baseDir, className);
            if (!classDir.exists())
            {
                classDir.mkdirs();
            }
            final File[] existingExecs = classDir.listFiles((dir, name) -> name.startsWith("console-execution-") && name.endsWith(".json"));
            final int targetCount = Math.max(1, ids.size());

            if (existingExecs != null)
            {
                for (final File existingFile : existingExecs)
                {
                    try
                    {
                        final JsonNode node = mapper.readTree(existingFile);
                        if (node instanceof ObjectNode objNode)
                        {
                            final String currentStatus = objNode.has("status") ? objNode.get("status").asText("") : "";
                            final boolean isActualFailure = "failed".equalsIgnoreCase(currentStatus)
                                    || "failed-unknown".equalsIgnoreCase(currentStatus)
                                    || "failed-known".equalsIgnoreCase(currentStatus)
                                    || "error".equalsIgnoreCase(currentStatus);
                            final boolean isFinalStatus = isFinalExecutionStatus(currentStatus);
                            final boolean lacksFailureReason = !objNode.hasNonNull("failureReason")
                                    || objNode.get("failureReason").asText("").isBlank();
                            final boolean hasRunActiveTrue = objNode.has("runActive")
                                    && objNode.get("runActive").isBoolean()
                                    && objNode.get("runActive").asBoolean();

                            if (!isFinalStatus)
                            {
                                objNode.put("status", statusStr);
                                objNode.put("runnerStatus", testWasCancelled ? "cancelled" : statusStr);
                                objNode.put("runActive", false);
                                if (extractedError != null)
                                {
                                    objNode.put("failureReason", extractedError);
                                    objNode.put("error", extractedError);
                                }
                                else if (isFailedRun && lacksFailureReason)
                                {
                                    final String defaultFallback = "Test execution failed during setup (exit code " + exitCode + "). Check process logs or API configuration.";
                                    objNode.put("failureReason", defaultFallback);
                                    objNode.put("error", defaultFallback);
                                }
                                AtomicFileUtils.writeStringAtomic(existingFile.toPath(), mapper.writerWithDefaultPrettyPrinter().writeValueAsString(objNode));
                            }
                            else
                            {
                                boolean modified = false;
                                if (hasRunActiveTrue)
                                {
                                    objNode.put("runActive", false);
                                    modified = true;
                                }
                                if (isFailedRun && isActualFailure && lacksFailureReason)
                                {
                                    final String fallbackMessage = extractedError != null
                                            ? extractedError
                                            : "Test execution failed (exit code " + exitCode + "). Check process logs or API configuration.";
                                    objNode.put("failureReason", fallbackMessage);
                                    objNode.put("error", fallbackMessage);
                                    modified = true;
                                }
                                if (modified)
                                {
                                    AtomicFileUtils.writeStringAtomic(existingFile.toPath(), mapper.writerWithDefaultPrettyPrinter().writeValueAsString(objNode));
                                }
                            }
                        }
                    }
                    catch (final Exception e)
                    {
                        LOGGER.warn("[Aura Server] Could not update execution status in {}: {}", existingFile.getPath(), e.getMessage());
                    }
                }
            }

            final int existingCount = existingExecs != null ? existingExecs.length : 0;
            final int missingCount = Math.max(0, targetCount - existingCount);
            for (int k = 1, created = 0; created < missingCount; k++)
            {
                final File execJson = new File(classDir, "console-execution-" + k + ".json");
                if (!execJson.exists())
                {
                    final String fallbackReason = extractedError != null
                        ? extractedError
                        : (exitCode != 0 ? "Test execution failed during setup (exit code " + exitCode + "). Check process logs or API configuration." : "");
                    String escapedReason = "";
                    try
                    {
                        escapedReason = mapper.writeValueAsString(fallbackReason);
                    }
                    catch (final Exception ignored)
                    {
                        escapedReason = "\"" + fallbackReason.replace("\"", "\\\"") + "\"";
                    }
                    final String fallbackJson = String.format(
                        "{\"runId\":\"%s\",\"status\":\"%s\",\"runnerStatus\":\"%s\",\"runActive\":false,\"currentStepIndex\":0,\"testName\":\"%s\",\"browser\":\"%s\",\"timestamp\":\"%s\",\"failureReason\":%s,\"error\":%s}",
                        runId, statusStr, testWasCancelled ? "cancelled" : statusStr, className, primaryBrowser, new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").format(new Date()), escapedReason, escapedReason
                    );
                    try
                    {
                        AtomicFileUtils.writeStringAtomic(execJson.toPath(), fallbackJson);
                        created++;
                    }
                    catch (final Exception e)
                    {
                        LOGGER.warn("[Aura Server] Could not write fallback execution snapshot to {}: {}", baseDir.getPath(), e.getMessage());
                        break;
                    }
                }
            }
        }
    }

    private void finalizeCancelledRunSnapshots(
            final List<ExecutionBatch> batches,
            final int fromBatchIndex,
            final String runId,
            final List<File> runStorageDirs,
            final AtomicInteger batchIngestedRuns,
            final AtomicInteger batchReportedSurefireRuns)
    {
        clearRunActiveOnExistingSnapshots(runStorageDirs);

        for (int k = fromBatchIndex; k < batches.size(); k++)
        {
            final ExecutionBatch stopBatch = batches.get(k);
            final String stopFile = stopBatch.file;
            final String stopSafeName = stopFile.replaceAll("[^a-zA-Z0-9]", "_");
            final String stopClassName = "Aura_" + stopSafeName + "_Test";
            final String stopBrowser = (!stopBatch.targetProfiles.isEmpty()) ? stopBatch.targetProfiles.get(0) : "Default";

            markRunningOrMissingExecutionsAsSkipped(runStorageDirs, runId, stopClassName, stopBrowser);

            if (queueRunProgressListener != null)
            {
                try
                {
                    ingestBatchExecutionFiles(queueRunProgressListener, runId, stopClassName, runStorageDirs, false, batchIngestedRuns, batchReportedSurefireRuns);
                }
                catch (final Exception e)
                {
                    LOGGER.warn("[Aura Server] QueueRunProgressListener.onTestExecutionCompleted failed for batch {}: {}", stopFile, e.getMessage());
                }
            }
        }
    }

    private void clearRunActiveOnExistingSnapshots(final List<File> runStorageDirs)
    {
        if (runStorageDirs == null || runStorageDirs.isEmpty())
        {
            return;
        }
        final ObjectMapper mapper = new ObjectMapper();
        for (final File baseDir : runStorageDirs)
        {
            if (baseDir != null && baseDir.isDirectory())
            {
                clearRunActiveInDirectoryTree(baseDir, mapper);
            }
        }
    }

    private void clearRunActiveInDirectoryTree(final File dir, final ObjectMapper mapper)
    {
        final File[] children = dir.listFiles();
        if (children == null)
        {
            return;
        }
        for (final File child : children)
        {
            if (child.isDirectory())
            {
                clearRunActiveInDirectoryTree(child, mapper);
            }
            else if (child.isFile() && child.getName().endsWith(".json")
                    && !"run.json".equalsIgnoreCase(child.getName())
                    && !"batch.json".equalsIgnoreCase(child.getName()))
            {
                try
                {
                    final JsonNode node = mapper.readTree(child);
                    if (node instanceof ObjectNode rootNode)
                    {
                        final boolean hadRunActiveTrue = rootNode.has("runActive")
                                && rootNode.get("runActive").isBoolean()
                                && rootNode.get("runActive").asBoolean();
                        if (hadRunActiveTrue)
                        {
                            rootNode.put("runActive", false);
                            AtomicFileUtils.writeStringAtomic(child.toPath(), mapper.writerWithDefaultPrettyPrinter().writeValueAsString(rootNode));
                        }
                    }
                }
                catch (final Exception e)
                {
                    LOGGER.warn("[Aura Server] Failed to clear runActive flag in {}: {}", child.getAbsolutePath(), e.getMessage());
                }
            }
        }
    }

    /**
     * Inspects execution snapshots in storage for the given class and marks any non-final (running/in-progress)
     * execution as skipped/cancelled while clearing active run leases across finished executions.
     * If no execution snapshots exist, creates a fallback skipped snapshot with {@code runActive=false}.
     */
    private void markRunningOrMissingExecutionsAsSkipped(
            final List<File> runStorageDirs,
            final String runId,
            final String className,
            final String primaryBrowser)
    {
        final ObjectMapper mapper = new ObjectMapper();
        final String timestamp = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").format(new Date());

        for (final File baseDir : runStorageDirs)
        {
            final File classDir = new File(baseDir, className);
            if (!classDir.exists())
            {
                classDir.mkdirs();
            }

            final File[] existingFiles = classDir.listFiles((dir, name) -> name.startsWith("console-execution-") && name.endsWith(".json"));
            boolean markedAny = false;

            if (existingFiles != null && existingFiles.length > 0)
            {
                for (final File execJson : existingFiles)
                {
                    try
                    {
                        final JsonNode parsed = mapper.readTree(execJson);
                        if (parsed instanceof ObjectNode rootNode)
                        {
                            final String currentStatus = rootNode.has("status") ? rootNode.get("status").asText() : "";
                            final boolean hadRunActiveTrue = rootNode.has("runActive")
                                    && rootNode.get("runActive").isBoolean()
                                    && rootNode.get("runActive").asBoolean();

                            if (!isFinalExecutionStatus(currentStatus))
                            {
                                rootNode.put("status", "skipped");
                                rootNode.put("runnerStatus", "cancelled");
                                rootNode.put("runActive", false);
                                rootNode.put("message", "Test execution cancelled by user.");
                                AtomicFileUtils.writeStringAtomic(execJson.toPath(), mapper.writerWithDefaultPrettyPrinter().writeValueAsString(rootNode));
                            }
                            else if (hadRunActiveTrue)
                            {
                                rootNode.put("runActive", false);
                                AtomicFileUtils.writeStringAtomic(execJson.toPath(), mapper.writerWithDefaultPrettyPrinter().writeValueAsString(rootNode));
                            }
                            markedAny = true;
                        }
                    }
                    catch (final Exception e)
                    {
                        LOGGER.warn("[Aura Server] Failed to inspect/update execution snapshot {}: {}", execJson.getAbsolutePath(), e.getMessage());
                    }
                }
            }

            if (!markedAny)
            {
                final File fallbackFile = new File(classDir, "console-execution-1.json");
                if (!fallbackFile.exists())
                {
                    final String fallbackJson = String.format(
                        "{\"runId\":\"%s\",\"status\":\"skipped\",\"runnerStatus\":\"cancelled\",\"runActive\":false,\"currentStepIndex\":0,\"testClass\":\"%s\",\"testName\":\"%s\",\"browser\":\"%s\",\"timestamp\":\"%s\",\"message\":\"Test execution cancelled by user.\"}",
                        runId, className, className, primaryBrowser, timestamp
                    );
                    try
                    {
                        AtomicFileUtils.writeStringAtomic(fallbackFile.toPath(), fallbackJson);
                    }
                    catch (final Exception e)
                    {
                        LOGGER.warn("[Aura Server] Could not write fallback execution snapshot to {}: {}", baseDir.getPath(), e.getMessage());
                    }
                }
            }
        }
    }

    /**
     * Scans the given run storage directories for {@code console-execution-*.json} files of the current batch class
     * and reports every not yet ingested execution to the given listener.
     * <p>
     * When {@code onlyFinalStatus} is {@code true} (used for the periodic mid-run scan), only executions whose status
     * represents a final outcome are reported; files that are still running are skipped without being marked as
     * ingested so they are picked up by a later scan once they complete. When {@code false} (used after the batch
     * subprocess has exited), all parseable files are reported as before.
     *
     * @param listener the progress listener to notify
     * @param runId the current queue run id
     * @param className the batch runner class name
     * @param runStorageDirs the run storage base directories to scan
     * @param onlyFinalStatus whether to report only completed executions
     * @param batchIngestedRuns counter of ingested executions for the current batch
     * @param batchReportedSurefireRuns counter of executions reported by Surefire stdout for the current batch
     */
    private void ingestBatchExecutionFiles(
            final QueueRunProgressListener listener,
            final String runId,
            final String className,
            final List<File> runStorageDirs,
            final boolean onlyFinalStatus,
            final AtomicInteger batchIngestedRuns,
            final AtomicInteger batchReportedSurefireRuns)
    {
        final ObjectMapper mapper = new ObjectMapper();
        for (final File baseDir : runStorageDirs)
        {
            final File classDir = new File(baseDir, className);
            if (!classDir.isDirectory())
            {
                continue;
            }
            final File[] files = classDir.listFiles();
            if (files == null)
            {
                continue;
            }
            for (final File execFile : files)
            {
                if (!execFile.isFile() || !execFile.getName().endsWith(".json"))
                {
                    continue;
                }
                if ("run.json".equalsIgnoreCase(execFile.getName()) || "batch.json".equalsIgnoreCase(execFile.getName()))
                {
                    continue;
                }
                if (!execFile.canRead())
                {
                    continue;
                }
                final Map<String, Object> payload;
                try
                {
                    payload = mapper.readValue(execFile, new TypeReference<Map<String, Object>>() {});
                }
                catch (final Exception e)
                {
                    // File may be written concurrently by the subprocess; leave it unmarked so it is retried later.
                    LOGGER.warn("[Aura Server] Failed to parse execution JSON {}: {}", execFile.getAbsolutePath(), e.getMessage());
                    continue;
                }
                final String rawStatus = payload.get("status") != null ? String.valueOf(payload.get("status")) : "";
                if (onlyFinalStatus)
                {
                    if (!isFinalExecutionStatus(rawStatus))
                    {
                        continue;
                    }
                }
                if ("finished".equalsIgnoreCase(rawStatus) || "succeeded".equalsIgnoreCase(rawStatus))
                {
                    payload.put("status", "passed");
                }
                final String canonicalKey = className + "/" + execFile.getName();
                synchronized (ingestedExecutionKeys)
                {
                    if (ingestedExecutionKeys.contains(canonicalKey))
                    {
                        continue;
                    }
                    ingestedExecutionKeys.add(canonicalKey);

                    final int newlyIngested = (batchIngestedRuns != null) ? batchIngestedRuns.incrementAndGet() : 1;
                    final int surefireReported = (batchReportedSurefireRuns != null) ? batchReportedSurefireRuns.get() : 0;
                    if (newlyIngested > surefireReported)
                    {
                        final String finalStatus = String.valueOf(payload.get("status"));
                        globalTestsRun.incrementAndGet();
                        if ("passed".equalsIgnoreCase(finalStatus) || "passed-clean".equalsIgnoreCase(finalStatus)
                                || "passed-healed".equalsIgnoreCase(finalStatus) || "passed-ai".equalsIgnoreCase(finalStatus)
                                || "fixed-clean".equalsIgnoreCase(finalStatus) || "fixed-healed".equalsIgnoreCase(finalStatus)
                                || "fixed-ai".equalsIgnoreCase(finalStatus) || "succeeded-fixed".equalsIgnoreCase(finalStatus))
                        {
                            globalPassed.incrementAndGet();
                        }
                        else if ("skipped".equalsIgnoreCase(finalStatus) || "ignored".equalsIgnoreCase(finalStatus) || "cancelled".equalsIgnoreCase(finalStatus))
                        {
                            globalSkipped.incrementAndGet();
                        }
                        else
                        {
                            globalFailed.incrementAndGet();
                        }
                    }
                }
                if (!payload.containsKey("id") || payload.get("id") == null || String.valueOf(payload.get("id")).isBlank())
                {
                    if (payload.containsKey("testId") && payload.get("testId") != null && !String.valueOf(payload.get("testId")).isBlank())
                    {
                        payload.put("id", String.valueOf(payload.get("testId")).trim());
                    }
                    else if (payload.containsKey("datasetId") && payload.get("datasetId") != null && !String.valueOf(payload.get("datasetId")).isBlank())
                    {
                        payload.put("id", String.valueOf(payload.get("datasetId")).trim());
                    }
                    else
                    {
                        payload.put("id", execFile.getName().replaceAll("\\.json$", ""));
                    }
                }
                payload.put("runId", runId);
                if (!payload.containsKey("testClass") || payload.get("testClass") == null || String.valueOf(payload.get("testClass")).isBlank())
                {
                    payload.put("testClass", className);
                }
                listener.onTestExecutionCompleted(runId, payload);
            }
        }
    }

    /**
     * Determines whether the given execution status represents a final test outcome that is safe to ingest while the
     * batch subprocess is still running. Transient states such as "running" or "paused" are excluded because they
     * would be reported with a misleading final status and never be updated afterwards.
     *
     * @param status the status string from the execution JSON, may be {@code null}
     * @return {@code true} if the status represents a final outcome, {@code false} otherwise
     */
    private static boolean isFinalExecutionStatus(final String status)
    {
        if (status == null || status.isBlank())
        {
            return false;
        }
        return switch (status.toLowerCase())
        {
            case "passed", "failed", "error", "finished", "ignored", "skipped", "cancelled",
                 "passed-clean", "failed-known", "failed-unknown", "succeeded-fixed",
                 "succeeded", "fixed", "healed" -> true;
            default -> false;
        };
    }

    private static final class ExecutionBatch
    {
        final String file;
        final List<String> targetProfiles;
        final List<String> datasetIds = new ArrayList<>();

        ExecutionBatch(final String file, final List<String> targetProfiles)
        {
            this.file = file;
            this.targetProfiles = targetProfiles;
        }
    }

    public List<String> getEffectiveBrowserProfiles(final DatasetSelection selection, final List<String> globalProfiles)
    {
        final List<String> rawCandidates = new ArrayList<>();
        if (selection != null && selection.browserProfiles != null && !selection.browserProfiles.isEmpty())
        {
            rawCandidates.addAll(selection.browserProfiles);
        }
        else if (globalProfiles != null && !globalProfiles.isEmpty())
        {
            rawCandidates.addAll(globalProfiles);
        }

        final List<BrowserProfileDto> allProfiles = getAvailableBrowserProfiles();
        final Set<String> availableIds = new HashSet<>();
        for (final BrowserProfileDto dto : allProfiles)
        {
            if (dto.available)
            {
                availableIds.add(dto.id);
            }
        }

        final List<String> sanitized = new ArrayList<>();
        for (final String candidate : rawCandidates)
        {
            if (availableIds.contains(candidate))
            {
                sanitized.add(candidate);
            }
            else
            {
                LOGGER.warn("[Aura Server] Skipping unavailable browser profile '{}' for execution on current platform.", candidate);
            }
        }

        if (!sanitized.isEmpty())
        {
            return sanitized;
        }

        // Default to first available Chrome profile
        for (final BrowserProfileDto dto : allProfiles)
        {
            if (dto.available && ("chrome".equalsIgnoreCase(dto.browser) || dto.id.toLowerCase().contains("chrome")))
            {
                return List.of(dto.id);
            }
        }

        // Otherwise default to first available profile
        for (final BrowserProfileDto dto : allProfiles)
        {
            if (dto.available)
            {
                return List.of(dto.id);
            }
        }

        return List.of("Chrome_1024x768");
    }

    /**
     * Strips ANSI escape sequences and console control codes from a log line.
     *
     * @param line input text containing ANSI escape sequences
     * @return cleaned text with control sequences removed
     */
    public static String stripAnsi(final String line)
    {
        if (line == null)
        {
            return null;
        }
        final String clean = line.replaceAll("(?i)\\u001B\\[[;0-9]*[a-zA-Z]", "");
        final String cleanNoLeftover = clean.replaceAll("\\[[0-9]+(;[0-9]+)*[a-zA-Z]", "");
        return cleanNoLeftover.replaceAll("(?i)\\[[a-zA-Z](?![a-zA-Z0-9])", "");
    }

    /**
     * Resolves and maps all configured multibrowser profiles available to test executions.
     *
     * @return list of populated BrowserProfileDto representations
     */
    public List<BrowserProfileDto> getAvailableBrowserProfiles()
    {
        final MultibrowserConfiguration config = MultibrowserConfiguration.getInstance();
        final Map<String, BrowserConfiguration> rawProfiles = config.getBrowserProfiles();
        final List<BrowserProfileDto> list = new ArrayList<>();
        if (rawProfiles != null)
        {
            for (final Map.Entry<String, BrowserConfiguration> entry : rawProfiles.entrySet())
            {
                final String tag = entry.getKey();
                final BrowserConfiguration bc = entry.getValue();
                if (tag == null || tag.trim().isEmpty() || "default".equalsIgnoreCase(tag) || "global".equalsIgnoreCase(tag))
                {
                    continue;
                }
                final String name = bc.getName() != null && !bc.getName().trim().isEmpty() ? bc.getName() : tag;
                final String rawBrowserName = bc.getCapabilities() != null && bc.getCapabilities().getBrowserName() != null
                        ? bc.getCapabilities().getBrowserName().toLowerCase()
                        : "";
                final String tagLower = tag.toLowerCase();
                final String browser;
                if (tagLower.contains("galaxy") || tagLower.contains("iphone") || tagLower.contains("pixel")
                        || tagLower.contains("mobile") || tagLower.contains("nexus") || tagLower.contains("android")
                        || tagLower.contains("ipad") || rawBrowserName.contains("android") || rawBrowserName.contains("iphone")
                        || rawBrowserName.contains("ipad"))
                {
                    browser = "mobile";
                }
                else if (rawBrowserName.contains("chrome") || tagLower.startsWith("chrome") || tagLower.contains("_chrome")
                        || tagLower.contains("chromium"))
                {
                    browser = "chrome";
                }
                else if (rawBrowserName.contains("firefox") || tagLower.startsWith("ff") || tagLower.contains("firefox")
                        || tagLower.contains("_ff"))
                {
                    browser = "firefox";
                }
                else if (rawBrowserName.contains("safari") || tagLower.startsWith("safari") || tagLower.contains("_safari")
                        || tagLower.contains("webkit"))
                {
                    browser = "safari";
                }
                else if (rawBrowserName.contains("edge") || rawBrowserName.contains("microsoftedge") || tagLower.startsWith("edge")
                        || tagLower.contains("_edge"))
                {
                    browser = "edge";
                }
                else
                {
                    browser = "other";
                }

                final String res = (bc.getBrowserWidth() > 0 && bc.getBrowserHeight() > 0)
                        ? bc.getBrowserWidth() + "x" + bc.getBrowserHeight()
                        : "";
                final boolean isHeadless = bc.isHeadless();

                final BrowserAvailabilityChecker.CheckResult checkResult = BrowserAvailabilityChecker.check(tag, bc, browser);
                list.add(new BrowserProfileDto(tag, name, browser, res, isHeadless, checkResult.isAvailable(), checkResult.getReason()));
            }
        }
        return list;
    }

    /**
     * Inspects captured subprocess logs for failure/exception indicators and extracts a concise error message.
     *
     * @param logs the list of raw subprocess log lines
     * @return the extracted error message, or null if no exception/error pattern was detected
     */
    public static String extractSubprocessErrorMessage(final List<String> logs)
    {
        if (logs == null || logs.isEmpty())
        {
            return null;
        }

        final List<String> matchingLines = new ArrayList<>();
        synchronized (logs)
        {
            for (final String rawLine : logs)
            {
                if (rawLine == null)
                {
                    continue;
                }
                final String line = stripAnsi(rawLine).trim();
                final String upperLine = line.toUpperCase();

                // 1. Ignore warnings, JVM option noise, and logging framework headers
                if (upperLine.contains("WARN")
                        || upperLine.contains("WARNING")
                        || line.contains("Picked up _JAVA_OPTIONS")
                        || line.contains("SLF4J:"))
                {
                    continue;
                }

                // 2. Ignore Maven / Surefire infrastructure boilerplate and diagnostics
                if (line.contains("Failed to execute goal")
                        || line.contains("surefire-reports")
                        || line.contains("dump files")
                        || line.contains("-> [Help")
                        || line.contains("[Help 1]")
                        || line.contains("To see the full stack trace")
                        || line.contains("Re-run Maven using")
                        || line.contains("For more information about the errors")
                        || line.contains("cwiki.apache.org")
                        || line.contains("<<< FAILURE!")
                        || line.contains("<<< ERROR!")
                        || line.matches(".*Tests run:\\s*\\d+.*")
                        || line.equalsIgnoreCase("[ERROR] Errors:")
                        || line.equalsIgnoreCase("[ERROR] Failures:")
                        || line.equalsIgnoreCase("Errors:")
                        || line.equalsIgnoreCase("Failures:")
                        || line.contains("Spawning Maven Subprocess"))
                {
                    continue;
                }

                // 3. Match legitimate error lines, exception declarations, and root causes
                if (line.contains("Failed to parse playbook")
                        || line.contains("Caused by:")
                        || line.contains("Exception:")
                        || line.contains("Error:")
                        || line.contains("Throwable:")
                        || line.contains("AssertionFailedError")
                        || line.contains("ComparisonFailure")
                        || line.startsWith("[ERROR]"))
                {
                    String cleaned = line;
                    if (cleaned.startsWith("[Aura Subprocess] "))
                    {
                        cleaned = cleaned.substring("[Aura Subprocess] ".length()).trim();
                    }
                    if (cleaned.startsWith("[ERROR] "))
                    {
                        cleaned = cleaned.substring("[ERROR] ".length()).trim();
                    }
                    else if (cleaned.startsWith("[ERROR]"))
                    {
                        cleaned = cleaned.substring("[ERROR]".length()).trim();
                    }

                    if (!cleaned.isEmpty())
                    {
                        matchingLines.add(cleaned);
                    }
                }
            }
        }

        if (matchingLines.isEmpty())
        {
            return null;
        }

        // 4. Deduplicate and filter redundant summary lines
        final List<String> distinctLines = new ArrayList<>();
        for (final String line : matchingLines)
        {
            if (distinctLines.contains(line))
            {
                continue;
            }

            // If it's a Surefire summary marker like "TestClass.method()[1] » IllegalState ...",
            // skip it if the actual exception was already captured
            if (line.contains(" » "))
            {
                final String[] parts = line.split(" » ", 2);
                final String afterArrow = (parts.length > 1) ? parts[1].trim() : line;
                final int firstSpace = afterArrow.indexOf(' ');
                final String actualMessage = (firstSpace > 0) ? afterArrow.substring(firstSpace + 1).trim() : afterArrow;
                final boolean alreadyCovered = distinctLines.stream().anyMatch(existing ->
                        (!actualMessage.isEmpty() && existing.contains(actualMessage)) || existing.contains(afterArrow));
                if (alreadyCovered)
                {
                    continue;
                }
            }

            distinctLines.add(line);
        }

        final StringBuilder sb = new StringBuilder();
        for (final String match : distinctLines)
        {
            if (!sb.isEmpty())
            {
                sb.append("\n");
            }
            sb.append(match);
        }

        final String result = sb.toString().trim();
        return result.isEmpty() ? null : result;
    }
}
