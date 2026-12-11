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

import org.neodymium.ai.util.AtomicFileUtils;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.report.upload.RemoteResultUploadDispatcher;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.URI;
import java.net.URLEncoder;
import org.neodymium.ai.model.ExecutionAttachment;
import org.neodymium.util.Neodymium;

/**
 * Core engine for the Interactive Console.
 * 
 * <p>
 * Exposes two HTTP endpoints intended to be registered on either an
 * {@link InteractiveConsoleServer} (standalone mode) or the Neodymium Aura Manager's
 * embedded {@link HttpServer} (managed mode):
 * </p>
 * 
 * <ul>
 * <li>{@code GET /api/console/events} — Server-Sent Events (SSE) stream pushing
 * live state JSON to all connected browser clients. Clients should open this with
 * {@code new EventSource('/api/console/events')}.</li>
 * <li>{@code POST /api/console/action} — Receives a user-triggered command from
 * a browser client. The body must be a JSON object containing at minimum:
 * {@code "runId"}, {@code "pauseId"}, and {@code "action"}.</li>
 * </ul>
 *
 * <h2>Multi-tab / Multi-device Safety</h2>
 * 
 * <p>
 * Every time the Java test runner pauses and calls {@link #waitForAction(long)},
 * a fresh {@code pauseId} UUID is broadcast to
 * all SSE clients. The first POST
 * carrying the correct {@code runId} and {@code pauseId} wins; duplicate POSTs
 * for the same pause are silently rejected with HTTP 200 (action already
 * handled).
 * POSTs for a different {@code runId} are rejected with HTTP 409 and a
 * stale-tab
 * hint the browser UI can render as a warning.
 * </p>
 *
 * @author AI-generated: Claude Sonnet 4.5
 * @author AI-generated: Antigravity
 * 
 * @author Xceptance GmbH 2026
 */
public final class InteractiveConsoleEngine {
    private static final Logger LOG = LoggerFactory.getLogger(InteractiveConsoleEngine.class);

    private static final long DEFAULT_TIMEOUT_MS = TimeUnit.HOURS.toMillis(1);
    private static final Gson GSON = new Gson();
    private static final DateTimeFormatter RUN_FOLDER_TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US);
    private static final int MAX_DERIVED_RUN_ID_LENGTH = 80;
    private static final Map<String, InteractiveConsoleEngine> ACTIVE_JUNIT_RUNS = new ConcurrentHashMap<>();
    private static final Map<String, String> LAST_UPLOADED_JSON_DIGEST = new ConcurrentHashMap<>();
    private static final Map<String, String> LAST_UPLOADED_ATTACHMENT_SIG = new ConcurrentHashMap<>();
    private static final Object UPLOAD_DEDUP_LOCK = new Object();

    /**
     * Regex fragment matching either a multi-fork/process scoped execution token
     * ({@code [f<fork>-]p<pid>[_<nonce4>]-<index>-<hash8>}) or a legacy numeric index ({@code \d+}).
     */
    public static final String EXECUTION_TOKEN_REGEX = "(?:f\\d+-)?p\\d+(?:_[0-9a-f]{4})?-\\d+-[0-9a-f]{8}|\\d+";
    private static final Pattern CONSOLE_EXECUTION_FILE_PATTERN = Pattern.compile("^console-execution-(" + EXECUTION_TOKEN_REGEX + ")\\.json$", Pattern.CASE_INSENSITIVE);
    private static final Pattern INDEXED_EXECUTION_ATTACHMENT_PATTERN = Pattern.compile("^(?:execution|video|playbook)-(" + EXECUTION_TOKEN_REGEX + ")\\.[^.]+$", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMERIC_ONLY_PATTERN = Pattern.compile("^\\d+$");
    private static final Pattern SUREFIRE_SESSION_PATTERN = Pattern.compile(
        "(?:^|\\s)(\\d{4})-(\\d{2})-(\\d{2})T(\\d{2})-(\\d{2})-(\\d{2})(?:_\\d{3})?-jvmRun(\\d+)(?:\\s|$)"
    );
    private static final String DEFAULT_PROCESS_TAG = computeDefaultProcessTag();
    private static volatile String processTagOverride;
    private static final Map<String, String> LAST_EXECUTION_TOKEN_BY_CLASS = new ConcurrentHashMap<>();
    private static final Map<String, ExecutionTargetRef> LAST_EXECUTION_BY_RUN = new ConcurrentHashMap<>();
    private static final Map<String, String> LEGACY_FILE_OWNERS = new ConcurrentHashMap<>();
    private static final AtomicReference<Path> CONFIGURED_RUNS_DIRECTORY = new AtomicReference<>();
    private static final List<Optional<Path>> MANAGER_HOST_STACK = new ArrayList<>();
    private static volatile boolean managerHostMode;
    private static volatile String activeRunFolder = initializeRunFolder();

    private record ExecutionTargetRef(String testClassFolder, String token)
    {
    }

    private static String computeDefaultProcessTag()
    {
        final long pid = ProcessHandle.current().pid();
        final String nonce4 = UUID.randomUUID().toString().replace("-", "").substring(0, 4).toLowerCase(Locale.ROOT);
        final String forkNumber = extractSurefireForkNumber(
            System.getProperty("surefire.forkNumber"),
            System.getProperty("sun.java.command")
        );
        if (forkNumber != null)
        {
            return "f" + forkNumber + "-p" + pid + "_" + nonce4;
        }
        return "p" + pid + "_" + nonce4;
    }

    static String extractSurefireForkNumber(final String rawForkProperty, final String sunJavaCommand)
    {
        if (rawForkProperty != null && NUMERIC_ONLY_PATTERN.matcher(rawForkProperty.trim()).matches())
        {
            return rawForkProperty.trim();
        }
        if (sunJavaCommand != null && !sunJavaCommand.isBlank())
        {
            final Matcher matcher = SUREFIRE_SESSION_PATTERN.matcher(sunJavaCommand);
            if (matcher.find())
            {
                return matcher.group(7);
            }
        }
        return null;
    }

    static void setProcessTagForTests(final String processTag)
    {
        processTagOverride = (processTag != null && !processTag.isBlank()) ? processTag.trim() : null;
    }

    static String getEffectiveProcessTag()
    {
        final String override = processTagOverride;
        return (override != null && !override.isBlank()) ? override : DEFAULT_PROCESS_TAG;
    }

    private static boolean isManagerHostModeActive()
    {
        if (managerHostMode)
        {
            return true;
        }
        synchronized (MANAGER_HOST_STACK)
        {
            return !MANAGER_HOST_STACK.isEmpty();
        }
    }

    /**
     * Enables or disables host-server mode for Aura Manager's own JVM so local proxied state writes
     * never recursively re-upload results to remote {@code neodymium.ai.report.endpoints}.
     *
     * @param enabled {@code true} when running inside Aura Manager's host JVM
     */
    public static void setManagerHostMode(final boolean enabled)
    {
        managerHostMode = enabled;
    }

    /**
     * Registers an active Aura Manager host context and optional runs directory fallback on a LIFO stack
     * so concurrent or sequential Spring contexts restore prior host paths cleanly on shutdown.
     *
     * @param runsDir normalized runs base directory, or {@code null}
     */
    public static void registerManagerHost(final Path runsDir)
    {
        final Path normDir = runsDir != null ? runsDir.toAbsolutePath().normalize() : null;
        synchronized (MANAGER_HOST_STACK)
        {
            MANAGER_HOST_STACK.add(Optional.ofNullable(normDir));
            if (normDir != null)
            {
                CONFIGURED_RUNS_DIRECTORY.set(normDir);
            }
        }
    }

    /**
     * Unregisters an Aura Manager host context and restores the configured runs directory to the most recent
     * still-active registered host (or {@code null} when no host contexts remain).
     *
     * @param expectedDir expected directory owned by the caller shutting down, or {@code null}
     */
    public static void unregisterManagerHost(final Path expectedDir)
    {
        final Optional<Path> expectedOpt = Optional.ofNullable(expectedDir != null ? expectedDir.toAbsolutePath().normalize() : null);
        synchronized (MANAGER_HOST_STACK)
        {
            int idxToRemove = -1;
            for (int i = MANAGER_HOST_STACK.size() - 1; i >= 0; i--)
            {
                if (MANAGER_HOST_STACK.get(i).equals(expectedOpt))
                {
                    idxToRemove = i;
                    break;
                }
            }
            if (idxToRemove >= 0)
            {
                MANAGER_HOST_STACK.remove(idxToRemove);
            }
            else
            {
                return;
            }

            Path restored = null;
            for (int i = MANAGER_HOST_STACK.size() - 1; i >= 0; i--)
            {
                final Optional<Path> entry = MANAGER_HOST_STACK.get(i);
                if (entry.isPresent())
                {
                    restored = entry.get();
                    break;
                }
            }
            CONFIGURED_RUNS_DIRECTORY.set(restored);
        }
    }

    /**
     * Configures a process-wide runs directory fallback used by proxied console state persistence when
     * no explicit {@code aura.storage.runs-dir} or {@code aura.report.storage.runs.base-dir} system
     * property is set on the JVM.
     *
     * @param runsDir normalized runs base directory, or {@code null} to clear
     */
    public static void setConfiguredRunsDirectory(final Path runsDir)
    {
        CONFIGURED_RUNS_DIRECTORY.set(runsDir != null ? runsDir.toAbsolutePath().normalize() : null);
    }

    /**
     * Clears the configured runs directory fallback if it matches {@code expectedDir} (or unconditionally when {@code null}).
     *
     * @param expectedDir expected directory owned by the caller shutting down, or {@code null}
     */
    public static void clearConfiguredRunsDirectory(final Path expectedDir)
    {
        if (expectedDir == null)
        {
            CONFIGURED_RUNS_DIRECTORY.set(null);
            return;
        }
        final Path normExpected = expectedDir.toAbsolutePath().normalize();
        CONFIGURED_RUNS_DIRECTORY.compareAndSet(normExpected, null);
    }

    private static String resolveEffectiveAuraStorageRunsDirectory()
    {
        if (System.getProperty("neodymium.ai.storageRuns.directory") != null
            || isNonBlank(System.getProperty("aura.storage.runs-dir"))
            || System.getProperty("aura.report.storage.runs.base-dir") != null)
        {
            return AiConfiguration.getInstance().getAuraStorageRunsDirectory();
        }
        final Path configured = CONFIGURED_RUNS_DIRECTORY.get();
        if (configured != null)
        {
            return configured.toString();
        }
        return AiConfiguration.getInstance().getAuraStorageRunsDirectory();
    }

    private static String initializeRunFolder()
    {
        return resolveRunFolder(System::getProperty, System::getenv, InteractiveConsoleEngine::currentTimestampRunFolder);
    }

    private static String currentTimestampRunFolder()
    {
        return "run_" + RUN_FOLDER_TIMESTAMP_FORMATTER.format(LocalDateTime.now());
    }

    /**
     * Resolves and normalizes an explicitly configured run folder from {@code neodymium.runId},
     * {@code neodymium.managerRunId}, or {@code aura.runId} using the given property lookup.
     *
     * @param propertyLookup lookup function returning property values by key, or {@code null}
     * @return the sanitized run folder ({@code run_*} or {@code run-*}), or {@code null} if none is set
     */
    public static String resolveExplicitRunFolder(final Function<String, String> propertyLookup)
    {
        if (propertyLookup != null)
        {
            for (final String key : List.of("neodymium.runId", "neodymium.managerRunId", "aura.runId"))
            {
                final String explicit = sanitizeRunFolderOrNull(propertyLookup.apply(key));
                if (explicit != null)
                {
                    return explicit;
                }
            }
        }
        return null;
    }

    static String extractSurefireSessionRunFolder(final String sunJavaCommand)
    {
        if (sunJavaCommand == null || sunJavaCommand.isBlank())
        {
            return null;
        }
        final Matcher matcher = SUREFIRE_SESSION_PATTERN.matcher(sunJavaCommand);
        if (matcher.find())
        {
            return "run_"
                + matcher.group(1) + matcher.group(2) + matcher.group(3)
                + "_"
                + matcher.group(4) + matcher.group(5) + matcher.group(6);
        }
        return null;
    }

    private static String resolveSurefireParentRunFolder()
    {
        return ProcessHandle.current()
            .parent()
            .flatMap(parent -> parent.info().startInstant())
            .map(InteractiveConsoleEngine::formatInstantRunFolder)
            .orElse(null);
    }

    private static String formatInstantRunFolder(final Instant instant)
    {
        return "run_" + RUN_FOLDER_TIMESTAMP_FORMATTER.format(instant.atZone(ZoneId.systemDefault()));
    }

    static String resolveRunFolder(
        final Function<String, String> propertyLookup,
        final Function<String, String> envLookup,
        final Supplier<String> timestampFallback)
    {
        final String explicit = resolveExplicitRunFolder(propertyLookup);
        if (explicit != null)
        {
            return explicit;
        }

        if (envLookup != null)
        {
            final String ghRunId = sanitizeSegmentCoreOrNull(envLookup.apply("GITHUB_RUN_ID"));
            if (ghRunId != null)
            {
                final String ghAttempt = sanitizeSegmentCoreOrNull(envLookup.apply("GITHUB_RUN_ATTEMPT"));
                final String raw = ghAttempt != null
                    ? "run_gh_" + ghRunId + "_" + ghAttempt
                    : "run_gh_" + ghRunId;
                return capDerivedRunId(raw);
            }

            final String glPipelineId = sanitizeSegmentCoreOrNull(envLookup.apply("CI_PIPELINE_ID"));
            if (glPipelineId != null)
            {
                return capDerivedRunId("run_gl_" + glPipelineId);
            }

            final String buildNumber = sanitizeSegmentCoreOrNull(envLookup.apply("BUILD_NUMBER"));
            if (buildNumber != null)
            {
                return capDerivedRunId("run_build_" + buildNumber);
            }
        }

        if (propertyLookup != null)
        {
            final String defaultRunId = sanitizeRunFolderOrNull(propertyLookup.apply("neodymium.defaultRunId"));
            if (defaultRunId != null)
            {
                return defaultRunId;
            }

            final String sunJavaCommand = propertyLookup.apply("sun.java.command");
            final String surefireSessionFolder = extractSurefireSessionRunFolder(sunJavaCommand);
            if (surefireSessionFolder != null)
            {
                return surefireSessionFolder;
            }

            final String surefireClassPath = propertyLookup.apply("surefire.real.class.path");
            if ((surefireClassPath != null && !surefireClassPath.isBlank())
                || (sunJavaCommand != null && (sunJavaCommand.contains("surefirebooter") || sunJavaCommand.contains("ForkedBooter"))))
            {
                final String parentRunFolder = resolveSurefireParentRunFolder();
                if (parentRunFolder != null)
                {
                    return parentRunFolder;
                }
            }
        }

        final String fallback = timestampFallback != null ? sanitizeRunFolderOrNull(timestampFallback.get()) : null;
        return fallback != null ? fallback : currentTimestampRunFolder();
    }

    static String sanitizeRunFolderOrNull(final String runId)
    {
        final String sanitized = sanitizeSegmentCoreOrNull(runId);
        if (sanitized == null)
        {
            return null;
        }
        return (sanitized.startsWith("run_") || sanitized.startsWith("run-")) ? sanitized : "run_" + sanitized;
    }

    private static String sanitizeSegmentCoreOrNull(final String raw)
    {
        if (raw == null || raw.isBlank() || raw.contains("${"))
        {
            return null;
        }
        String sanitized = raw.trim().replaceAll("[^a-zA-Z0-9._-]", "_");
        while (sanitized.contains(".."))
        {
            sanitized = sanitized.replace("..", "_");
        }
        sanitized = sanitized.replaceAll("^\\.+|\\.+$", "");
        if (sanitized.isBlank() || !sanitized.matches(".*[a-zA-Z0-9].*"))
        {
            return null;
        }
        return sanitized;
    }

    private static String capDerivedRunId(final String runId)
    {
        if (runId.length() <= MAX_DERIVED_RUN_ID_LENGTH)
        {
            return runId;
        }
        final String hash8 = sha256Hex(runId).substring(0, 8);
        return runId.substring(0, MAX_DERIVED_RUN_ID_LENGTH - 9) + "_" + hash8;
    }

    /**
     * Normalizes a raw run identifier into the canonical run folder name ({@code run_*} or {@code run-*}),
     * sanitizing path traversal or separator characters and falling back to {@link #getRunFolder()} when
     * null, blank, or lacking alphanumeric characters.
     *
     * @param runId the raw run identifier
     * @return the normalized safe run folder name
     */
    public static String normalizeRunFolder(final String runId)
    {
        final String sanitized = sanitizeRunFolderOrNull(runId);
        return sanitized != null ? sanitized : getRunFolder();
    }

    private static String extractPayloadRunFolder(final JsonObject parsedState)
    {
        if (parsedState != null && parsedState.has("runId"))
        {
            final JsonElement runIdElem = parsedState.get("runId");
            if (runIdElem != null && !runIdElem.isJsonNull() && runIdElem.isJsonPrimitive())
            {
                final String payloadRunId = runIdElem.getAsString();
                if (payloadRunId != null && !payloadRunId.isBlank())
                {
                    return normalizeRunFolder(payloadRunId);
                }
            }
        }
        return null;
    }

    public static String getRunFolder()
    {
        final String explicit = resolveExplicitRunFolder(System::getProperty);
        return explicit != null ? explicit : activeRunFolder;
    }

    public static void setRunFolder(final String runFolder)
    {
        if (runFolder != null && !runFolder.isBlank())
        {
            activeRunFolder = normalizeRunFolder(runFolder);
        }
    }

    public static void resetRunFolder()
    {
        activeRunFolder = initializeRunFolder();
        ACTIVE_JUNIT_RUNS.clear();
    }

    public String getEffectiveRunFolder()
    {
        if (this.runId != null && !this.runId.isBlank())
        {
            return normalizeRunFolder(this.runId);
        }
        return getRunFolder();
    }

    /**
     * Registers an active JUnit test run so outgoing state snapshots indicate that the run
     * is still in progress between individual test invocations.
     *
     * @param runId  the active test run identifier
     * @param engine the console engine associated with the run
     */
    public static void markRunActive(final String runId, final InteractiveConsoleEngine engine)
    {
        registerRunEngine(runId, engine, false);
    }

    /**
     * Checks whether a JUnit test run for the given run identifier is currently active in this JVM.
     *
     * @param runId the test run identifier
     * @return {@code true} if the JUnit run is active, {@code false} otherwise
     */
    public static boolean isJUnitRunActive(final String runId)
    {
        if (runId == null || runId.isBlank())
        {
            return false;
        }
        final String trimmed = runId.trim();
        final String normalized = normalizeRunFolder(trimmed);
        return ACTIVE_JUNIT_RUNS.containsKey(trimmed) || ACTIVE_JUNIT_RUNS.containsKey(normalized);
    }

    /**
     * Marks a JUnit test run as finished and pushes a final state update carrying
     * {@code "runActive": false} using the most recent engine that pushed state.
     *
     * @param runId the test run identifier
     */
    public static void markRunFinished(final String runId)
    {
        if (runId == null || runId.isBlank())
        {
            return;
        }
        final String trimmed = runId.trim();
        final String normalized = normalizeRunFolder(trimmed);
        final InteractiveConsoleEngine primaryEngine = ACTIVE_JUNIT_RUNS.remove(trimmed);
        final InteractiveConsoleEngine normalizedEngine = ACTIVE_JUNIT_RUNS.remove(normalized);
        final InteractiveConsoleEngine engine = primaryEngine != null ? primaryEngine : normalizedEngine;
        if (engine == null)
        {
            return;
        }

        final String currentJson = engine.getCurrentStateJson();
        if (currentJson == null || currentJson.isBlank() || "{}".equals(currentJson.trim()))
        {
            return;
        }

        try
        {
            final JsonObject parsedState = JsonParser.parseString(currentJson).getAsJsonObject();
            parsedState.addProperty("runActive", false);
            engine.pushState(GSON.toJson(parsedState));
        }
        catch (final Exception e)
        {
            LOG.warn("[InteractiveConsole] Failed to push run-finished marker for runId {}: {}", trimmed, e.getMessage());
        }
    }

    private static void registerRunEngine(final String runId, final InteractiveConsoleEngine engine, final boolean replaceExisting)
    {
        if (runId == null || runId.isBlank() || engine == null)
        {
            return;
        }
        final String trimmed = runId.trim();
        final String normalized = normalizeRunFolder(trimmed);
        if (replaceExisting)
        {
            ACTIVE_JUNIT_RUNS.put(trimmed, engine);
            if (!normalized.equals(trimmed))
            {
                ACTIVE_JUNIT_RUNS.put(normalized, engine);
            }
        }
        else
        {
            ACTIVE_JUNIT_RUNS.putIfAbsent(trimmed, engine);
            if (!normalized.equals(trimmed))
            {
                ACTIVE_JUNIT_RUNS.putIfAbsent(normalized, engine);
            }
        }
    }

    public static String extractTestClassFolder(final JsonObject json)
    {
        if (json != null)
        {
            if (json.has("testClass") && !json.get("testClass").isJsonNull())
            {
                final String tc = json.get("testClass").getAsString();
                if (tc != null && !tc.isBlank() && !"yaml".equalsIgnoreCase(tc.trim()))
                {
                    return resolveSafeClassFolder(tc);
                }
            }
            if (json.has("testFile") && !json.get("testFile").isJsonNull())
            {
                final String tf = json.get("testFile").getAsString();
                if (tf != null && !tf.isBlank())
                {
                    return resolveSafeClassFolder(tf);
                }
            }
            if (json.has("testName") && !json.get("testName").isJsonNull())
            {
                final String tn = json.get("testName").getAsString();
                if (tn != null && !tn.isBlank() && !"Live Test Run".equals(tn))
                {
                    return resolveSafeClassFolder(tn);
                }
            }
        }
        return "DefaultTestClass";
    }

    public static String extractTestClassFolder(final String rawTestName)
    {
        if (rawTestName != null && !rawTestName.isBlank())
        {
            return resolveSafeClassFolder(rawTestName);
        }
        return "DefaultTestClass";
    }

    private static String resolveSafeClassFolder(final String input)
    {
        String tn = input.trim();
        if (tn.contains("#"))
        {
            tn = tn.substring(0, tn.indexOf('#'));
        }
        if (tn.contains(" · "))
        {
            tn = tn.substring(0, tn.indexOf(" · "));
        }
        else if (tn.contains(" "))
        {
            tn = tn.substring(0, tn.indexOf(' '));
        }

        final String lower = tn.toLowerCase();
        if (lower.endsWith(".yaml") || lower.endsWith(".yml") || lower.endsWith(".steps"))
        {
            final String safeName = tn.replaceAll("[^a-zA-Z0-9]", "_");
            return "Aura_" + safeName + "_Test";
        }

        if (tn.contains("."))
        {
            tn = tn.substring(tn.lastIndexOf('.') + 1);
        }
        final String safeFolder = tn.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (!safeFolder.isBlank())
        {
            return safeFolder;
        }
        return "DefaultTestClass";
    }

    /** A unique identifier for the currently active test run. */

    private String runId;
    /**
     * The UUID generated on each pause, consumed by the first valid POST action.
     * {@code null} when not paused.
     */
    private final AtomicReference<String> currentPauseId = new AtomicReference<>(null);

    /**
     * The immediately preceding pause token. Retained to provide a graceful
     * acceptance window when rapid UI actions (e.g. applying a fix suggestion)
     * reference the token active when the dialog was launched before token rotation.
     */
    private final AtomicReference<String> previousPauseId = new AtomicReference<>(null);

    /** The actual LAN IP of this machine, detected on startup. */
    private final String lanIp;

    /**
     * The pending action deposited by a POST handler, picked up by the waiting
     * test-runner thread. {@code null} while paused and awaiting input.
     * Retained for backward compatibility with reflection-based test fixtures.
     */
    private final AtomicReference<JsonObject> pendingAction = new AtomicReference<>(null);

    /**
     * Queue of pending actions awaiting execution by the test runner.
     * Ensures multiple sequential structural operations (such as REORDER) are
     * preserved and processed in FIFO order.
     */
    private final ConcurrentLinkedQueue<JsonObject> pendingActions = new ConcurrentLinkedQueue<>();

    /**
     * The current state snapshot that is broadcast to SSE clients.
     * Updated by the test runner before each pause.
     */
    private volatile String currentStateJson = "{}";

    private volatile String executionLogContent;

    private final Map<String, String> executionLogByKey = new ConcurrentHashMap<>();

    private final Map<String, List<ExecutionAttachment>> cachedCustomAttachments = new ConcurrentHashMap<>();

    public void setExecutionLogContent(final String executionLogContent)
    {
        this.executionLogContent = executionLogContent;
    }

    public void setExecutionLogContent(final String executionKey, final String executionLogContent)
    {
        if (executionKey != null && !executionKey.isBlank())
        {
            if (executionLogContent != null)
            {
                this.executionLogByKey.put(executionKey, executionLogContent);
            }
            else
            {
                this.executionLogByKey.remove(executionKey);
            }
        }
        this.executionLogContent = executionLogContent;
    }

    public String getExecutionLogContent()
    {
        return this.executionLogContent;
    }

    private static final Map<String, Map<String, Integer>> CLASS_EXECUTION_INDEX_MAP = new ConcurrentHashMap<>();
    private static final Map<String, AtomicInteger> CLASS_EXECUTION_COUNTERS = new ConcurrentHashMap<>();

    /** Active SSE client output streams. */
    private final CopyOnWriteArrayList<OutputStream> sseClients = new CopyOnWriteArrayList<>();

    /**
     * Lock object for {@link Object#wait(long)} / {@link Object#notifyAll()}.
     * The test-runner thread waits on this; POST handlers notify it.
     */
    private final Object lock = new Object();

    /**
     * Creates a new engine for the given run ID.
     *
     * @param runId a unique identifier for the test run (e.g.
     *              {@code "run_2026-06-29_10-00-00"})
     */
    public InteractiveConsoleEngine(final String runId)
    {
        this.runId = runId;
        if (runId != null && !runId.isBlank())
        {
            setRunFolder(runId);
        }

        String detectedIp = "localhost";
        try
        {
            final InetAddress addr = getActualLocalIP();
            if (addr != null)
            {
                detectedIp = addr.getHostAddress();
            }
        }
        catch (final SocketException e)
        {
            LOG.warn("Failed to detect LAN IP for Interactive Console: {}", e.getMessage());
        }
        this.lanIp = detectedIp;
    }

    // -------------------------------------------------------------------------
    // Public API — called by the test runner
    // -------------------------------------------------------------------------

    /**
     * Returns the run ID this engine was created for.
     *
     * @return the run ID
     */
    public String getRunId()
    {
        return this.runId;
    }

    public void setRunId(final String runId)
    {
        this.runId = runId;
        if (runId != null && !runId.isBlank())
        {
            setRunFolder(runId);
        }
    }

    /**
     * Returns the detected LAN IP of this machine.
     *
     * @return the LAN IP string
     */

    public String getLanIp() {
        return this.lanIp;
    }

    /**
     * Pushes a new state snapshot to all connected SSE clients.
     * Call this whenever the test runner's state changes (new step started,
     * step completed, error, etc.) so the UI updates instantly.
     *
     * 
     * @param stateJson the full current state as a JSON string
     */
    public void pushState(final String stateJson) {
        String minified;
        try {
            final JsonObject state = JsonParser.parseString(stateJson).getAsJsonObject();

            // Inject the LAN IP so the UI can use it for QR codes/links
            state.addProperty("lanIp", this.lanIp);

            final boolean explicitRunInactive = state.has("runActive")
                && !state.get("runActive").isJsonNull()
                && state.get("runActive").isJsonPrimitive()
                && state.get("runActive").getAsJsonPrimitive().isBoolean()
                && !state.get("runActive").getAsBoolean();
            if (!explicitRunInactive && isJUnitRunActive(this.runId))
            {
                // Keep the run marked active across inter-test teardown/startup gaps until JUnit finishes all tests
                registerRunEngine(this.runId, this, true);
                state.addProperty("runActive", true);
            }

            final String statusStr = (state.has("status") && !state.get("status").isJsonNull())
                ? state.get("status").getAsString()
                : null;
            final boolean isRunning = "running".equalsIgnoreCase(statusStr);

            if (isRunning)
            {
                // Never retain or re-inject a pauseId when the state is actively executing
                updatePauseId(null);
                state.remove("pauseId");
            }
            else if (state.has("pauseId") && !state.get("pauseId").isJsonNull())
            {
                final String pid = state.get("pauseId").getAsString();
                if (pid != null && !pid.isEmpty())
                {
                    updatePauseId(pid);
                }
                else
                {
                    updatePauseId(null);
                    state.remove("pauseId");
                }
            }
            else
            {
                // If state does not provide an explicit pauseId, do not retain or re-inject stale tokens
                updatePauseId(null);
                state.remove("pauseId");
            }

            minified = GSON.toJson(state);
        } catch (final Exception e) {
            minified = stateJson.replace("\r", "").replace("\n", "");
        }
        
        this.currentStateJson = minified;
        
        if (AiConfiguration.getInstance().isManagerActive())
        {
            try
            {
                final String managerUrl = AiConfiguration.getInstance().getProperty("neodymium.managerUrl", null);
                final HttpClient client = HttpClient.newHttpClient();
                final HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(managerUrl + "/api/console/internal/pushState"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(minified, StandardCharsets.UTF_8))
                    .build();
                final HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200)
                {
                    final JsonObject respJson = JsonParser.parseString(response.body()).getAsJsonObject();
                    if (respJson.has("status") && "stopped".equals(respJson.get("status").getAsString()))
                    {
                        LOG.warn("[InteractiveConsole] Aura Manager requested stop. Exiting JVM...");
                        System.exit(0);
                    }
                }
            }
            catch (final Exception e)
            {
                LOG.error("Failed to proxy state to Aura Manager", e);
            }
            return;
        }

        saveLocalExecutionLog(minified);
        broadcastSseEvent("state", stripPlaybookContentForSse(minified));
    }

    private static String stripPlaybookContentForSse(final String json)
    {
        if (json == null || !json.contains("\"playbookContent\""))
        {
            return json;
        }
        try
        {
            final JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
            obj.remove("playbookContent");
            return obj.toString();
        }
        catch (final Exception e)
        {
            return json;
        }
    }

    /**
     * Reconciles the interactive console state with the test lifecycle outcome.
     *
     * @param testPassed true if JUnit completed the test method successfully
     * @param uncaughtException uncaught exception if test failed, or null
     */
    public void reconcileTestOutcome(final boolean testPassed, final Throwable uncaughtException)
    {
        if (this.currentStateJson == null || this.currentStateJson.isBlank())
        {
            return;
        }
        try
        {
            final JsonObject parsedState = JsonParser.parseString(this.currentStateJson).getAsJsonObject();
            final String currentStatus = parsedState.has("status") ? parsedState.get("status").getAsString() : "";

            boolean stateChanged = false;
            if (testPassed)
            {
                final boolean wasFailed = "failed".equalsIgnoreCase(currentStatus)
                    || "error".equalsIgnoreCase(currentStatus)
                    || "failed-unknown".equalsIgnoreCase(currentStatus)
                    || "failed-known".equalsIgnoreCase(currentStatus);
                final boolean wasRunning = "running".equalsIgnoreCase(currentStatus)
                    || "in_progress".equalsIgnoreCase(currentStatus)
                    || "executing".equalsIgnoreCase(currentStatus)
                    || "pending".equalsIgnoreCase(currentStatus)
                    || currentStatus.isBlank();
                if (wasFailed)
                {
                    parsedState.addProperty("status", "passed");
                    parsedState.addProperty("expectedFailure", true);
                    stateChanged = true;
                }
                else if (wasRunning)
                {
                    parsedState.addProperty("status", "passed");
                    stateChanged = true;
                }
            }
            else
            {
                final boolean wasPassed = "passed".equalsIgnoreCase(currentStatus)
                    || "healed".equalsIgnoreCase(currentStatus)
                    || "passed-clean".equalsIgnoreCase(currentStatus)
                    || "succeeded".equalsIgnoreCase(currentStatus)
                    || "succeeded-fixed".equalsIgnoreCase(currentStatus);
                final boolean wasRunning = "running".equalsIgnoreCase(currentStatus)
                    || "in_progress".equalsIgnoreCase(currentStatus)
                    || "executing".equalsIgnoreCase(currentStatus)
                    || "pending".equalsIgnoreCase(currentStatus)
                    || currentStatus.isBlank();
                if (wasPassed || wasRunning)
                {
                    parsedState.addProperty("status", "failed");
                    parsedState.addProperty("expectedFailure", false);
                    stateChanged = true;
                }
                if (uncaughtException != null && (!parsedState.has("failureReason") || parsedState.get("failureReason").isJsonNull()))
                {
                    parsedState.addProperty("failureReason", uncaughtException.getMessage() != null ? uncaughtException.getMessage() : uncaughtException.toString());
                    final StringWriter sw = new StringWriter();
                    uncaughtException.printStackTrace(new PrintWriter(sw));
                    parsedState.addProperty("failureStackTrace", sw.toString());
                    stateChanged = true;
                }
            }

            final String updatedJson = stateChanged ? parsedState.toString() : this.currentStateJson;
            this.currentStateJson = updatedJson;
            if (AiConfiguration.getInstance().isManagerActive())
            {
                if (stateChanged)
                {
                    pushState(updatedJson);
                }
                return;
            }
            saveLocalExecutionLog(updatedJson);
            if (stateChanged)
            {
                broadcastSseEvent("state", stripPlaybookContentForSse(updatedJson));
            }
        }
        catch (final Exception e)
        {
            LOG.warn("[InteractiveConsole] Failed to reconcile test outcome: {}", e.getMessage());
        }
    }

    private void saveLocalExecutionLog(final String minified)
    {
        if (AiConfiguration.getInstance().isConsoleExecutionLogsEnabled())
        {
            try
            {
                final String defaultResultsDirPath = System.getProperty("allure.results.directory", "target/aura-sandbox/allure-results");
                final File defaultResultsDir = new File(defaultResultsDirPath);
                if (!defaultResultsDir.exists())
                {
                    defaultResultsDir.mkdirs();
                }
                final JsonObject parsedState = JsonParser.parseString(minified).getAsJsonObject();
                final String executionKey = extractExecutionKey(parsedState);
                final String testClassFolder = extractTestClassFolder(parsedState);
                final String payloadRunFolder = extractPayloadRunFolder(parsedState);
                final String runFolder = payloadRunFolder != null ? payloadRunFolder : getEffectiveRunFolder();
                final int index = getExecutionIndex(runFolder + "::" + testClassFolder, executionKey);
                final String executionToken = buildExecutionToken(index, testClassFolder + "::" + executionKey);
                final int rootIndex = getExecutionIndex("__root__", runFolder + "::" + testClassFolder + "::" + executionKey);
                final String rootToken = buildExecutionToken(rootIndex, runFolder + "::" + testClassFolder + "::" + executionKey);
                String contentToSave = minified;

                // 1. Root file for compatibility in default allure.results.directory
                final File executionJson = new File(defaultResultsDir, "console-execution-" + rootToken + ".json");

                // 2. Structured run and test class folders in configured console logs directory
                final String configuredResultsDirPath = AiConfiguration.getInstance().getConsoleExecutionLogsDirectory();
                final File structuredDir = new File(configuredResultsDirPath, runFolder + "/" + testClassFolder);
                if (!structuredDir.exists())
                {
                    structuredDir.mkdirs();
                }
                final File structuredJson = new File(structuredDir, "console-execution-" + executionToken + ".json");

                // 3. Structured copy in configured target/ai-reports directory
                final String reportsDirPath = AiConfiguration.getInstance().getDiskReportDirectory();
                final File reportsDir = new File(reportsDirPath);
                final File reportsStructuredDir = new File(reportsDir, runFolder + "/" + testClassFolder);
                if (!reportsStructuredDir.exists())
                {
                    reportsStructuredDir.mkdirs();
                }
                final File reportsStructuredJson = new File(reportsStructuredDir, "console-execution-" + executionToken + ".json");

                // 4. Structured copy in Aura storage directory (always synced by default unless disabled via empty property)
                final String auraStorageRunsDirPath = resolveEffectiveAuraStorageRunsDirectory();
                final File auraBaseDir = new File(auraStorageRunsDirPath);
                final File auraStructuredDir = (auraBaseDir.exists() || !auraStorageRunsDirPath.isBlank())
                    ? new File(auraBaseDir, runFolder + "/" + testClassFolder)
                    : null;
                if (auraStructuredDir != null && !auraStructuredDir.exists())
                {
                    auraStructuredDir.mkdirs();
                }

                // Write execution.log if structured content is available, or global log fallback is enabled
                String logText = (executionKey != null && this.executionLogByKey.containsKey(executionKey))
                    ? this.executionLogByKey.get(executionKey)
                    : this.executionLogContent;
                if ((logText == null || logText.isBlank())
                    && AiConfiguration.getInstance().isConsoleExecutionLogsCaptureGlobalLogEnabled())
                {
                    final File aiLogFile = new File("target/neodymium-ai.log");
                    if (aiLogFile.exists() && aiLogFile.isFile())
                    {
                        try
                        {
                            logText = Files.readString(aiLogFile.toPath(), StandardCharsets.UTF_8);
                        }
                        catch (final Exception ignored)
                        {
                        }
                    }
                }
                final String execStatus = (parsedState.has("status") && !parsedState.get("status").isJsonNull())
                    ? parsedState.get("status").getAsString().trim()
                    : "";
                final boolean isTerminalStatus = !execStatus.isEmpty()
                    && !"running".equalsIgnoreCase(execStatus)
                    && !"in_progress".equalsIgnoreCase(execStatus)
                    && !"executing".equalsIgnoreCase(execStatus)
                    && !"pending".equalsIgnoreCase(execStatus)
                    && !"paused".equalsIgnoreCase(execStatus)
                    && !"waiting".equalsIgnoreCase(execStatus);
                final boolean remoteUploadEnabled = !isManagerHostModeActive() && !AiConfiguration.getInstance().isManagerActive();
                RemoteResultUploadDispatcher uploadDispatcher = null;
                if (remoteUploadEnabled && isTerminalStatus)
                {
                    try
                    {
                        uploadDispatcher = RemoteResultUploadDispatcher.getInstance();
                        if (uploadDispatcher.hasConfiguredEndpoints())
                        {
                            final String uploadLine = uploadDispatcher.describeUploadStatus();
                            if (!uploadLine.isEmpty())
                            {
                                logText = (logText == null || logText.isBlank()) ? uploadLine : (logText + "\n" + uploadLine);
                            }
                        }
                    }
                    catch (final Throwable uploadInitEx)
                    {
                        LOG.debug("[InteractiveConsole] Remote upload dispatcher unavailable during log flush: {}", uploadInitEx.getMessage());
                        uploadDispatcher = null;
                    }
                }
                final String indexedLogName = "execution-" + executionToken + ".log";
                if (logText != null && !logText.isBlank())
                {
                    writeStringIfChanged(logText, new File(structuredDir, indexedLogName));
                    tryWrite(logText, new File(reportsStructuredDir, indexedLogName));
                    if (auraStructuredDir != null)
                    {
                        tryWrite(logText, new File(auraStructuredDir, indexedLogName));
                    }

                    final File defaultLogFile = new File(structuredDir, "execution.log");
                    final String legacyLogOwnerKey = runFolder + "::" + testClassFolder + "::log";
                    final boolean ownsLegacyLog = !defaultLogFile.exists()
                        ? executionToken.equals(LEGACY_FILE_OWNERS.computeIfAbsent(legacyLogOwnerKey, k -> executionToken))
                        : executionToken.equals(LEGACY_FILE_OWNERS.get(legacyLogOwnerKey));
                    if (ownsLegacyLog)
                    {
                        writeStringIfChanged(logText, defaultLogFile);
                        tryWrite(logText, new File(reportsStructuredDir, "execution.log"));
                        if (auraStructuredDir != null)
                        {
                            tryWrite(logText, new File(auraStructuredDir, "execution.log"));
                        }
                    }
                }

                final String indexedPbName = "playbook-" + executionToken + ".yaml";
                if (parsedState.has("playbookContent") && !parsedState.get("playbookContent").isJsonNull())
                {
                    final String playbookYaml = parsedState.get("playbookContent").getAsString();
                    if (playbookYaml != null && !playbookYaml.isBlank())
                    {
                        writeStringIfChanged(playbookYaml, new File(structuredDir, indexedPbName));
                        tryWrite(playbookYaml, new File(reportsStructuredDir, indexedPbName));
                        if (auraStructuredDir != null)
                        {
                            tryWrite(playbookYaml, new File(auraStructuredDir, indexedPbName));
                        }

                        final File defaultPb = new File(structuredDir, "playbook.yaml");
                        final String legacyPbOwnerKey = runFolder + "::" + testClassFolder + "::pb";
                        final boolean ownsLegacyPb = !defaultPb.exists()
                            ? executionToken.equals(LEGACY_FILE_OWNERS.computeIfAbsent(legacyPbOwnerKey, k -> executionToken))
                            : executionToken.equals(LEGACY_FILE_OWNERS.get(legacyPbOwnerKey));
                        if (ownsLegacyPb)
                        {
                            writeStringIfChanged(playbookYaml, defaultPb);
                            tryWrite(playbookYaml, new File(reportsStructuredDir, "playbook.yaml"));
                            if (auraStructuredDir != null)
                            {
                                tryWrite(playbookYaml, new File(auraStructuredDir, "playbook.yaml"));
                            }
                        }
                    }
                }

                if (parsedState.has("videoUrl") && !parsedState.get("videoUrl").isJsonNull())
                {
                    final String videoName = parsedState.get("videoUrl").getAsString();
                    final File srcVideo = new File(structuredDir, videoName);
                    if (srcVideo.exists())
                    {
                        try
                        {
                            copyIfChanged(srcVideo, new File(reportsStructuredDir, videoName));
                            if (auraStructuredDir != null)
                            {
                                copyIfChanged(srcVideo, new File(auraStructuredDir, videoName));
                            }
                        }
                        catch (final Exception ignored)
                        {
                        }
                    }
                }

                // Build attachments list
                final JsonArray attachmentsArray = new JsonArray();

                // 1. Video attachment
                if (parsedState.has("videoUrl") && !parsedState.get("videoUrl").isJsonNull())
                {
                    final String videoName = parsedState.get("videoUrl").getAsString();
                    final File vf = new File(structuredDir, videoName);
                    if (vf.exists())
                    {
                        final JsonObject videoAtt = new JsonObject();
                        videoAtt.addProperty("name", videoName);
                        videoAtt.addProperty("path", videoName);
                        videoAtt.addProperty("type", "video");
                        videoAtt.addProperty("contentType", videoName.endsWith(".webm") ? "video/webm" : "video/mp4");
                        videoAtt.addProperty("openByDefault", true);
                        attachmentsArray.add(videoAtt);
                    }
                }

                // 2. Playbook YAML attachment
                final File indexedPbFile = new File(structuredDir, indexedPbName);
                if (indexedPbFile.exists())
                {
                    final JsonObject yamlAtt = new JsonObject();
                    yamlAtt.addProperty("name", "playbook.yaml");
                    yamlAtt.addProperty("path", indexedPbName);
                    yamlAtt.addProperty("type", "yaml");
                    yamlAtt.addProperty("contentType", "text/yaml");
                    yamlAtt.addProperty("openByDefault", false);
                    attachmentsArray.add(yamlAtt);
                }

                // 3. Execution Log attachment
                final File indexedLogFile = new File(structuredDir, indexedLogName);
                if (indexedLogFile.exists())
                {
                    final JsonObject logAtt = new JsonObject();
                    logAtt.addProperty("name", "execution.log");
                    logAtt.addProperty("path", indexedLogName);
                    logAtt.addProperty("type", "log");
                    logAtt.addProperty("contentType", "text/plain");
                    logAtt.addProperty("openByDefault", false);
                    attachmentsArray.add(logAtt);
                }

                // 4. Custom developer attachments from Neodymium.getAttachments() (cached per execution token for reconciliation)
                final String execCacheKey = runFolder + "::" + testClassFolder + "#" + executionToken;
                final List<ExecutionAttachment> threadAttachments = Neodymium.getAttachments();
                final List<ExecutionAttachment> customAttachments;
                if (!threadAttachments.isEmpty())
                {
                    this.cachedCustomAttachments.put(execCacheKey, threadAttachments);
                    customAttachments = threadAttachments;
                }
                else
                {
                    customAttachments = this.cachedCustomAttachments.getOrDefault(execCacheKey, Collections.emptyList());
                }
                for (final ExecutionAttachment att : customAttachments)
                {
                    final JsonObject attObj = new JsonObject();
                    attObj.addProperty("name", att.getName());
                    attObj.addProperty("path", att.getPath());
                    attObj.addProperty("type", att.getType());
                    attObj.addProperty("contentType", att.getContentType());
                    attObj.addProperty("openByDefault", att.isOpenByDefault());
                    attachmentsArray.add(attObj);

                    try
                    {
                        if (att.getSourceFile() != null && att.getSourceFile().exists())
                        {
                            final File src = att.getSourceFile();
                            copyIfChanged(src, new File(structuredDir, att.getPath()));
                            copyIfChanged(src, new File(reportsStructuredDir, att.getPath()));
                            if (auraStructuredDir != null)
                            {
                                copyIfChanged(src, new File(auraStructuredDir, att.getPath()));
                            }
                        }
                        else if (att.getTextContent() != null)
                        {
                            final byte[] textBytes = att.getTextContent().getBytes(StandardCharsets.UTF_8);
                            writeIfChanged(textBytes, att.getTextContent(), new File(structuredDir, att.getPath()));
                            writeIfChanged(textBytes, att.getTextContent(), new File(reportsStructuredDir, att.getPath()));
                            if (auraStructuredDir != null)
                            {
                                writeIfChanged(textBytes, att.getTextContent(), new File(auraStructuredDir, att.getPath()));
                            }
                        }
                    }
                    catch (final Exception attEx)
                    {
                        LOG.warn("[InteractiveConsole] Could not persist custom attachment {}: {}", att.getName(), attEx.getMessage());
                    }
                }

                parsedState.add("attachments", attachmentsArray);
                contentToSave = parsedState.toString();

                AtomicFileUtils.writeStringAtomic(executionJson, contentToSave);
                AtomicFileUtils.writeStringAtomic(structuredJson, contentToSave);
                tryWriteAtomic(reportsStructuredJson, contentToSave);
                final File auraStructuredJson = auraStructuredDir != null
                    ? new File(auraStructuredDir, "console-execution-" + executionToken + ".json")
                    : null;
                if (auraStructuredJson != null)
                {
                    tryWriteAtomic(auraStructuredJson, contentToSave);
                }
                LAST_EXECUTION_TOKEN_BY_CLASS.put(runFolder + "::" + testClassFolder, executionToken);
                LAST_EXECUTION_BY_RUN.put(runFolder, new ExecutionTargetRef(testClassFolder, executionToken));
                final boolean hasAuraJson = auraStructuredJson != null && auraStructuredJson.isFile();
                if (uploadDispatcher != null && uploadDispatcher.hasConfiguredEndpoints())
                {
                    try
                    {
                        final File uploadSourceDir = hasAuraJson ? auraStructuredDir : structuredDir;
                        final File uploadSourceJson = hasAuraJson ? auraStructuredJson : structuredJson;
                        final List<Path> uploadAttachments = collectAllAttachments(uploadSourceDir, attachmentsArray, executionToken);
                        final String[] uploadMeta = resolveUploadMetadata(parsedState);
                        final String uploadTestClass = resolveUploadTestClass(parsedState, testClassFolder);
                        final String label = testClassFolder + "#" + executionToken;
                        enqueueIfChanged(
                            uploadDispatcher,
                            runFolder,
                            uploadMeta[0],
                            uploadTestClass,
                            label,
                            uploadMeta[1],
                            uploadMeta[2],
                            uploadMeta[3],
                            uploadSourceJson,
                            uploadSourceDir,
                            uploadAttachments,
                            contentToSave
                        );
                    }
                    catch (final Throwable uploadEx)
                    {
                        LOG.debug("[InteractiveConsole] Remote upload enqueue skipped: {}", uploadEx.getMessage());
                    }
                }
            }
            catch (final Exception e)
            {
                LOG.warn("[InteractiveConsole] Failed to save local console execution log: {}", e.getMessage());
            }
        }
    }

    private static void copyIfChanged(final File src, final File dest) throws IOException
    {
        if (!dest.exists() || dest.length() != src.length() || dest.lastModified() < src.lastModified())
        {
            AtomicFileUtils.copyAtomic(src, dest);
        }
    }

    private static void tryWrite(final String content, final File dest)
    {
        try
        {
            if (dest.getParentFile() != null && !dest.getParentFile().exists())
            {
                dest.getParentFile().mkdirs();
            }
            if (dest.getParentFile() != null && dest.getParentFile().exists())
            {
                writeStringIfChanged(content, dest);
            }
        }
        catch (final Exception ignored)
        {
        }
    }

    private static void tryWriteAtomic(final File dest, final String content)
    {
        try
        {
            if (dest.getParentFile() != null && !dest.getParentFile().exists())
            {
                dest.getParentFile().mkdirs();
            }
            if (dest.getParentFile() != null && dest.getParentFile().exists())
            {
                AtomicFileUtils.writeStringAtomic(dest, content);
            }
        }
        catch (final Exception ignored)
        {
        }
    }

    private static void writeStringIfChanged(final String content, final File dest) throws IOException
    {
        final byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        writeIfChanged(bytes, content, dest);
    }

    private static void writeIfChanged(final byte[] bytes, final String content, final File dest) throws IOException
    {
        if (!dest.exists() || dest.length() != bytes.length
            || !Files.readString(dest.toPath(), StandardCharsets.UTF_8).equals(content))
        {
            AtomicFileUtils.writeStringAtomic(dest, content);
        }
    }

    /**
     * Relocates a completed video recording file into the active run storage directory
     * and updates the corresponding execution log JSON with video reference attributes.
     *
     * @param videoFile the completed video file to relocate
     * @param rawTestName the name of the test or recording target
     * @author AI-generated: Gemini 3.6 Flash
     * @author Xceptance GmbH 2026
     */
    public static void attachVideoToLatestExecutionLog(final File videoFile, final String rawTestName)
    {
        if (videoFile == null || !videoFile.exists())
        {
            return;
        }
        try
        {
            final String runFolder = getRunFolder();
            final String testClassFolder = extractTestClassFolder(rawTestName);
            final String ext = videoFile.getName().toLowerCase(Locale.ROOT).endsWith(".gif") ? ".gif" : ".mp4";
            final String knownClassToken = LAST_EXECUTION_TOKEN_BY_CLASS.get(runFolder + "::" + testClassFolder);
            final ExecutionTargetRef lastRunRef = LAST_EXECUTION_BY_RUN.get(runFolder);
            final String currentProcessTag = getEffectiveProcessTag();

            final String auraStorageRunsRoot = resolveEffectiveAuraStorageRunsDirectory();
            final List<String> storageRoots = List.of(
                auraStorageRunsRoot,
                AiConfiguration.getInstance().getConsoleExecutionLogsDirectory(),
                AiConfiguration.getInstance().getDiskReportDirectory(),
                System.getProperty("allure.results.directory", "target/aura-sandbox/allure-results")
            );

            boolean videoUploadEnqueued = false;
            for (final String rootPath : storageRoots)
            {
                if (rootPath == null || rootPath.isBlank())
                {
                    continue;
                }
                final boolean isAuraStorageRoot = rootPath.equals(auraStorageRunsRoot);
                final File runDir = new File(rootPath, runFolder);
                if (!runDir.exists() && !isAuraStorageRoot)
                {
                    continue;
                }
                if (!runDir.exists())
                {
                    runDir.mkdirs();
                }

                File targetTestDir = new File(runDir, testClassFolder);
                File targetJsonFile = null;
                String videoToken = null;

                if (knownClassToken != null)
                {
                    final File exactCandidate = new File(targetTestDir, "console-execution-" + knownClassToken + ".json");
                    if (exactCandidate.isFile())
                    {
                        targetJsonFile = exactCandidate;
                        videoToken = knownClassToken;
                    }
                }

                File[] jsonFiles = targetJsonFile == null && targetTestDir.exists()
                    ? targetTestDir.listFiles((dir, name) -> name.endsWith(".json") && !name.equals("index-data.json"))
                    : null;

                if (targetJsonFile == null && (jsonFiles == null || jsonFiles.length == 0) && runDir.exists())
                {
                    if (lastRunRef != null)
                    {
                        final File runExactDir = new File(runDir, lastRunRef.testClassFolder());
                        final File runExactJson = new File(runExactDir, "console-execution-" + lastRunRef.token() + ".json");
                        if (runExactJson.isFile())
                        {
                            targetTestDir = runExactDir;
                            targetJsonFile = runExactJson;
                            videoToken = lastRunRef.token();
                        }
                    }

                    if (targetJsonFile == null)
                    {
                        final File[] subDirs = runDir.listFiles(File::isDirectory);
                        if (subDirs != null && subDirs.length > 0)
                        {
                            final File[] matchedOwnSubdir = findBestSubdirectoryWithJsons(subDirs, currentProcessTag, true);
                            final File[] matchedAnySubdir = matchedOwnSubdir != null
                                ? matchedOwnSubdir
                                : findBestSubdirectoryWithJsons(subDirs, currentProcessTag, false);
                            if (matchedAnySubdir != null)
                            {
                                targetTestDir = matchedAnySubdir[0].getParentFile();
                                jsonFiles = matchedAnySubdir;
                            }
                        }
                    }
                }

                if (!targetTestDir.exists())
                {
                    targetTestDir.mkdirs();
                }

                if (targetJsonFile == null && jsonFiles != null && jsonFiles.length > 0)
                {
                    final TargetExecutionSelection selection = selectTargetExecutionJson(jsonFiles, currentProcessTag);
                    targetJsonFile = selection.jsonFile();
                    videoToken = selection.token();
                }

                if (videoToken == null || videoToken.isBlank())
                {
                    videoToken = (knownClassToken != null && !knownClassToken.isBlank()) ? knownClassToken : "1";
                }

                final String videoName = "video-" + videoToken + ext;
                final File destVideo = new File(targetTestDir, videoName);
                try
                {
                    AtomicFileUtils.copyAtomic(videoFile, destVideo);
                }
                catch (final Exception e)
                {
                    LOG.warn("[InteractiveConsole] Could not copy video file to {}: {}", destVideo.getAbsolutePath(), e.getMessage());
                }

                if (targetJsonFile != null && targetJsonFile.exists())
                {
                    try
                    {
                        final String jsonContent = Files.readString(targetJsonFile.toPath(), StandardCharsets.UTF_8);
                        final JsonObject parsedState = JsonParser.parseString(jsonContent).getAsJsonObject();
                        parsedState.addProperty("videoUrl", videoName);
                        parsedState.addProperty("videoPath", videoName);

                        if (parsedState.has("attachments") && parsedState.get("attachments").isJsonArray())
                        {
                            final JsonArray atts = parsedState.getAsJsonArray("attachments");
                            boolean found = false;
                            for (int aIdx = 0; aIdx < atts.size(); aIdx++)
                            {
                                final JsonElement el = atts.get(aIdx);
                                if (el.isJsonObject())
                                {
                                    final JsonObject obj = el.getAsJsonObject();
                                    final String p = obj.has("path") ? obj.get("path").getAsString() : "";
                                    final String n = obj.has("name") ? obj.get("name").getAsString() : "";
                                    if (videoName.equals(p) || videoName.equals(n))
                                    {
                                        found = true;
                                        break;
                                    }
                                }
                            }
                            if (!found)
                            {
                                final JsonObject videoAtt = new JsonObject();
                                videoAtt.addProperty("name", videoName);
                                videoAtt.addProperty("path", videoName);
                                videoAtt.addProperty("type", ext.endsWith("gif") ? "gif" : "video");
                                videoAtt.addProperty("contentType", ext.endsWith("gif") ? "image/gif" : "video/mp4");
                                videoAtt.addProperty("openByDefault", true);
                                atts.add(videoAtt);
                            }
                        }

                        final String updatedJson = parsedState.toString();
                        AtomicFileUtils.writeStringAtomic(targetJsonFile, updatedJson);
                        if (!videoUploadEnqueued && !isManagerHostModeActive() && !AiConfiguration.getInstance().isManagerActive())
                        {
                            final RemoteResultUploadDispatcher uploadDispatcher = RemoteResultUploadDispatcher.getInstance();
                            if (uploadDispatcher.hasConfiguredEndpoints())
                            {
                                final String[] uploadMeta = resolveUploadMetadata(parsedState);
                                final List<Path> videoAttachments = destVideo.isFile() ? List.of(destVideo.toPath()) : List.of();
                                final String resolvedClass = resolveUploadTestClass(parsedState, targetTestDir.getName());
                                final String label = targetTestDir.getName() + "#" + videoToken;
                                enqueueIfChanged(
                                    uploadDispatcher,
                                    runFolder,
                                    uploadMeta[0],
                                    resolvedClass,
                                    label,
                                    uploadMeta[1],
                                    uploadMeta[2],
                                    uploadMeta[3],
                                    targetJsonFile,
                                    targetTestDir,
                                    videoAttachments,
                                    updatedJson
                                );
                                videoUploadEnqueued = true;
                            }
                        }
                    }
                    catch (final Exception ignored)
                    {
                    }
                }
            }
        }
        catch (final Exception e)
        {
            LOG.warn("[InteractiveConsole] Could not attach video to execution log: {}", e.getMessage());
        }
    }

    private record TargetExecutionSelection(File jsonFile, String token)
    {
    }

    private static File[] findBestSubdirectoryWithJsons(final File[] subDirs, final String currentProcessTag, final boolean requireOwnProcessTag)
    {
        File[] bestJsons = null;
        long newestMod = -1L;
        for (final File subDir : subDirs)
        {
            final File[] jsons = subDir.listFiles((dir, name) -> name.endsWith(".json") && !name.equals("index-data.json"));
            if (jsons == null || jsons.length == 0)
            {
                continue;
            }
            for (final File jf : jsons)
            {
                if (requireOwnProcessTag)
                {
                    final String token = extractExecutionToken(jf.getName());
                    if (token == null || !token.startsWith(currentProcessTag + "-"))
                    {
                        continue;
                    }
                }
                if (jf.lastModified() > newestMod)
                {
                    newestMod = jf.lastModified();
                    bestJsons = jsons;
                }
            }
        }
        return bestJsons;
    }

    private static TargetExecutionSelection selectTargetExecutionJson(final File[] jsonFiles, final String currentProcessTag)
    {
        File ownBest = null;
        String ownToken = null;
        int ownBestIndex = -1;
        long ownNewestMod = -1L;

        File legacyBest = null;
        int legacyBestIndex = -1;

        File scopedBest = null;
        String scopedToken = null;
        long scopedNewestMod = -1L;

        File customBest = null;
        long customNewestMod = -1L;

        for (final File f : jsonFiles)
        {
            final String token = extractExecutionToken(f.getName());
            if (token != null)
            {
                if (currentProcessTag != null && token.startsWith(currentProcessTag + "-"))
                {
                    final int idx = extractEmbeddedExecutionIndex(token);
                    final long mod = f.lastModified();
                    if (ownBest == null || idx > ownBestIndex || (idx == ownBestIndex && mod >= ownNewestMod))
                    {
                        ownBest = f;
                        ownToken = token;
                        ownBestIndex = idx;
                        ownNewestMod = mod;
                    }
                }
                else if (NUMERIC_ONLY_PATTERN.matcher(token).matches())
                {
                    final int parsedIdx = extractEmbeddedExecutionIndex(token);
                    if (legacyBest == null || parsedIdx >= legacyBestIndex)
                    {
                        legacyBest = f;
                        legacyBestIndex = parsedIdx;
                    }
                }
                else
                {
                    final long mod = f.lastModified();
                    if (scopedBest == null || mod >= scopedNewestMod)
                    {
                        scopedBest = f;
                        scopedToken = token;
                        scopedNewestMod = mod;
                    }
                }
            }
            else
            {
                final long mod = f.lastModified();
                if (customBest == null || mod > customNewestMod)
                {
                    customBest = f;
                    customNewestMod = mod;
                }
            }
        }

        if (ownBest != null)
        {
            return new TargetExecutionSelection(ownBest, ownToken);
        }
        if (legacyBest != null)
        {
            return new TargetExecutionSelection(legacyBest, String.valueOf(Math.max(1, legacyBestIndex)));
        }
        if (scopedBest != null)
        {
            return new TargetExecutionSelection(scopedBest, scopedToken);
        }
        if (customBest != null)
        {
            return new TargetExecutionSelection(customBest, "1");
        }
        return new TargetExecutionSelection(jsonFiles[0], "1");
    }

    static void resetUploadTrackingForTests()
    {
        LAST_UPLOADED_JSON_DIGEST.clear();
        LAST_UPLOADED_ATTACHMENT_SIG.clear();
        synchronized (MANAGER_HOST_STACK)
        {
            MANAGER_HOST_STACK.clear();
            CONFIGURED_RUNS_DIRECTORY.set(null);
        }
        managerHostMode = false;
    }

    static List<Path> collectAllAttachments(final File auraStructuredDir, final JsonArray attachmentsArray, final int executionIndex)
    {
        return collectAllAttachments(auraStructuredDir, attachmentsArray, String.valueOf(executionIndex));
    }

    static List<Path> collectAllAttachments(final File auraStructuredDir, final JsonArray attachmentsArray, final String executionToken)
    {
        if (auraStructuredDir == null || !auraStructuredDir.isDirectory())
        {
            return List.of();
        }
        final Path normRoot = auraStructuredDir.toPath().toAbsolutePath().normalize();
        Path realRoot = normRoot;
        try
        {
            realRoot = normRoot.toRealPath();
        }
        catch (final IOException ignored)
        {
        }
        final Set<Path> seen = new LinkedHashSet<>();
        if (attachmentsArray != null)
        {
            for (final JsonElement attEl : attachmentsArray)
            {
                if (attEl != null && attEl.isJsonObject())
                {
                    final JsonElement pathEl = attEl.getAsJsonObject().get("path");
                    if (pathEl != null && !pathEl.isJsonNull() && pathEl.isJsonPrimitive())
                    {
                        final String attPathStr = pathEl.getAsString();
                        if (!attPathStr.isBlank())
                        {
                            try
                            {
                                final Path normAtt = normRoot.resolve(attPathStr.trim().replace('\\', '/')).normalize();
                                if (normAtt.startsWith(normRoot)
                                    && !normAtt.equals(normRoot)
                                    && Files.isRegularFile(normAtt)
                                    && normAtt.toRealPath().startsWith(realRoot)
                                    && isAttachmentForExecutionToken(normAtt.getFileName().toString(), executionToken, true))
                                {
                                    seen.add(normAtt);
                                }
                            }
                            catch (final IOException | InvalidPathException ignored)
                            {
                            }
                        }
                    }
                }
            }
        }
        try (final Stream<Path> walk = Files.walk(normRoot))
        {
            final Path effectiveRealRoot = realRoot;
            walk.filter(Files::isRegularFile)
                .filter(p -> !Files.isSymbolicLink(p))
                .filter(p -> !p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                .filter(p -> isAttachmentForExecutionToken(p.getFileName().toString(), executionToken, false))
                .map(p -> p.toAbsolutePath().normalize())
                .filter(p -> {
                    try
                    {
                        return p.startsWith(normRoot) && p.toRealPath().startsWith(effectiveRealRoot);
                    }
                    catch (final IOException e)
                    {
                        return false;
                    }
                })
                .forEach(seen::add);
        }
        catch (final IOException e)
        {
            LOG.debug("[InteractiveConsole] Could not scan attachments in {}: {}", auraStructuredDir, e.getMessage());
        }
        return new ArrayList<>(seen);
    }

    private static boolean isAttachmentForExecutionToken(
        final String fileName,
        final String executionToken,
        final boolean explicitlyDeclared)
    {
        if (fileName == null || ".index.lock".equalsIgnoreCase(fileName) || fileName.endsWith(".tmp"))
        {
            return false;
        }
        if ("execution.log".equalsIgnoreCase(fileName) || "playbook.yaml".equalsIgnoreCase(fileName))
        {
            if (explicitlyDeclared)
            {
                return true;
            }
            return executionToken == null || executionToken.isBlank() || "1".equals(executionToken);
        }
        final Matcher matcher = INDEXED_EXECUTION_ATTACHMENT_PATTERN.matcher(fileName);
        if (!matcher.matches())
        {
            return true;
        }
        if (executionToken == null || executionToken.isBlank())
        {
            return true;
        }
        return matcher.group(1).equalsIgnoreCase(executionToken);
    }

    private static String resolveUploadTestClass(final JsonObject parsedState, final String fallbackClassFolder)
    {
        final String rawClass = jsonString(parsedState, "testClass");
        if (rawClass != null && !"yaml".equalsIgnoreCase(rawClass))
        {
            final String sanitized = sanitizeMetadataSegment(rawClass);
            if (sanitized != null)
            {
                return sanitized;
            }
        }
        final String playbookFile = jsonString(parsedState, "playbookFile");
        if (playbookFile != null)
        {
            final String sanitized = sanitizeMetadataSegment(playbookFile);
            if (sanitized != null)
            {
                return sanitized;
            }
        }
        final String testFile = stripFragment(jsonString(parsedState, "testFile"));
        if (isPlaybookFilename(testFile))
        {
            final String sanitized = sanitizeMetadataSegment(testFile);
            if (sanitized != null)
            {
                return sanitized;
            }
        }
        final String testNamePrefix = extractYamlPrefixFromTestName(jsonString(parsedState, "testName"));
        if (testNamePrefix != null)
        {
            final String sanitized = sanitizeMetadataSegment(testNamePrefix);
            if (sanitized != null)
            {
                return sanitized;
            }
        }
        return fallbackClassFolder;
    }

    private static String[] resolveUploadMetadata(final JsonObject parsedState)
    {
        final String areaName = resolveUploadAreaName(parsedState);
        final String batchName = firstNonBlank(
            jsonString(parsedState, "batchName"),
            System.getProperty("neodymium.batchName"),
            System.getProperty("batchName"),
            "Default"
        );
        final String environment = firstNonBlank(
            jsonString(parsedState, "environment"),
            System.getProperty("neodymium.environment"),
            System.getProperty("environment"),
            "Default"
        );
        final boolean isCi = isNonBlank(System.getenv("CI"))
            || isNonBlank(System.getenv("JENKINS_URL"))
            || isNonBlank(System.getenv("GITHUB_ACTIONS"))
            || isNonBlank(System.getenv("GITLAB_CI"));
        final String triggerSource = isCi ? "ci" : "local";
        return new String[] { areaName, batchName, environment, triggerSource };
    }

    private static String resolveUploadAreaName(final JsonObject parsedState)
    {
        String candidate = jsonString(parsedState, "areaName");
        if (!isRealAreaValue(candidate) && parsedState != null && parsedState.has("tags") && parsedState.get("tags").isJsonObject())
        {
            final JsonObject tagsObj = parsedState.getAsJsonObject("tags");
            for (final Map.Entry<String, JsonElement> entry : tagsObj.entrySet())
            {
                if ("area".equalsIgnoreCase(entry.getKey()) && entry.getValue() != null && !entry.getValue().isJsonNull())
                {
                    if (entry.getValue().isJsonArray())
                    {
                        for (final JsonElement el : entry.getValue().getAsJsonArray())
                        {
                            if (el != null && el.isJsonPrimitive() && !el.getAsString().isBlank())
                            {
                                final String val = el.getAsString().trim();
                                if (isRealAreaValue(val))
                                {
                                    candidate = val;
                                    break;
                                }
                            }
                        }
                    }
                    else if (entry.getValue().isJsonPrimitive() && !entry.getValue().getAsString().isBlank())
                    {
                        final String val = entry.getValue().getAsString().trim();
                        if (isRealAreaValue(val))
                        {
                            candidate = val;
                        }
                    }
                    if (isRealAreaValue(candidate))
                    {
                        break;
                    }
                }
            }
        }
        if (!isRealAreaValue(candidate) && parsedState != null && parsedState.has("localDataBindings") && parsedState.get("localDataBindings").isJsonObject())
        {
            final JsonObject bindings = parsedState.getAsJsonObject("localDataBindings");
            candidate = firstNonBlank(jsonString(bindings, "areaName"), jsonString(bindings, "Area"));
        }
        if (candidate == null)
        {
            return null;
        }
        String cleaned = candidate.trim();
        while (cleaned.startsWith("@"))
        {
            cleaned = cleaned.substring(1).trim();
        }
        if (!isRealAreaValue(cleaned))
        {
            return null;
        }
        return sanitizeMetadataSegment(cleaned);
    }

    private static boolean isRealAreaValue(final String raw)
    {
        if (raw == null || raw.isBlank())
        {
            return false;
        }
        String cleaned = raw.trim();
        while (cleaned.startsWith("@"))
        {
            cleaned = cleaned.substring(1).trim();
        }
        return !cleaned.isEmpty()
            && !"Default".equalsIgnoreCase(cleaned)
            && !"General".equalsIgnoreCase(cleaned)
            && !"Browsing (default)".equalsIgnoreCase(cleaned);
    }

    private static String stripFragment(final String raw)
    {
        if (raw == null || raw.isBlank())
        {
            return null;
        }
        final int idx = raw.indexOf('#');
        final String stripped = (idx >= 0 ? raw.substring(0, idx) : raw).trim();
        return stripped.isEmpty() ? null : stripped;
    }

    private static boolean isPlaybookFilename(final String raw)
    {
        if (raw == null || raw.isBlank())
        {
            return false;
        }
        final String lower = raw.trim().toLowerCase(Locale.ROOT);
        return lower.endsWith(".yaml") || lower.endsWith(".yml") || lower.endsWith(".steps");
    }

    private static String extractYamlPrefixFromTestName(final String rawTestName)
    {
        if (rawTestName == null || rawTestName.isBlank())
        {
            return null;
        }
        String prefix = rawTestName.trim();
        if (prefix.contains("#"))
        {
            prefix = prefix.substring(0, prefix.indexOf('#'));
        }
        if (prefix.contains(" · "))
        {
            prefix = prefix.substring(0, prefix.indexOf(" · "));
        }
        else if (prefix.contains(" "))
        {
            prefix = prefix.substring(0, prefix.indexOf(' '));
        }
        prefix = prefix.trim();
        return isPlaybookFilename(prefix) ? prefix : null;
    }

    private static void enqueueIfChanged(
        final RemoteResultUploadDispatcher dispatcher,
        final String runFolder,
        final String areaName,
        final String testClassFolder,
        final String label,
        final String batchName,
        final String environment,
        final String triggerSource,
        final File jsonFile,
        final File attachmentRootDir,
        final List<Path> candidateAttachments,
        final String jsonContent)
    {
        if (dispatcher == null || jsonFile == null || !jsonFile.isFile())
        {
            return;
        }
        synchronized (UPLOAD_DEDUP_LOCK)
        {
            final String jsonKey = jsonFile.toPath().toAbsolutePath().normalize().toString();
            final String jsonDigest = sha256Hex(jsonContent != null ? jsonContent : "");
            final boolean jsonChanged = !jsonDigest.equals(LAST_UPLOADED_JSON_DIGEST.get(jsonKey));

            final String attachmentScopePrefix = (areaName != null ? areaName : "")
                + "|" + (testClassFolder != null ? testClassFolder : "") + "|";
            final List<Path> changedAttachments = new ArrayList<>();
            final Map<String, String> changedSigs = new HashMap<>();
            if (candidateAttachments != null)
            {
                for (final Path attPath : candidateAttachments)
                {
                    if (attPath != null && Files.isRegularFile(attPath))
                    {
                        final Path norm = attPath.toAbsolutePath().normalize();
                        final String sig = attachmentSignature(norm);
                        final String scopedKey = attachmentScopePrefix + norm.toString();
                        if (!sig.equals(LAST_UPLOADED_ATTACHMENT_SIG.get(scopedKey)))
                        {
                            changedAttachments.add(norm);
                            changedSigs.put(scopedKey, sig);
                        }
                    }
                }
            }

            if (!jsonChanged && changedAttachments.isEmpty())
            {
                return;
            }

            final boolean enqueued = dispatcher.enqueueExecution(
                runFolder,
                areaName,
                testClassFolder,
                label,
                batchName,
                environment,
                triggerSource,
                jsonFile.toPath(),
                attachmentRootDir != null ? attachmentRootDir.toPath() : jsonFile.toPath().getParent(),
                changedAttachments
            );
            if (enqueued)
            {
                LAST_UPLOADED_JSON_DIGEST.put(jsonKey, jsonDigest);
                LAST_UPLOADED_ATTACHMENT_SIG.putAll(changedSigs);
            }
        }
    }

    private static String attachmentSignature(final Path path)
    {
        try
        {
            return Files.size(path) + ":" + Files.getLastModifiedTime(path).toMillis();
        }
        catch (final IOException e)
        {
            return "0:0";
        }
    }

    private static String sha256Hex(final String content)
    {
        try
        {
            final MessageDigest md = MessageDigest.getInstance("SHA-256");
            final byte[] digest = md.digest((content != null ? content : "").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        }
        catch (final Exception e)
        {
            return String.format(Locale.ROOT, "%08x", content != null ? content.hashCode() : 0);
        }
    }

    static String buildExecutionToken(final int index, final String scopeSeed)
    {
        final String keyHash = sha256Hex(scopeSeed != null ? scopeSeed : "default").substring(0, 8);
        return getEffectiveProcessTag() + "-" + index + "-" + keyHash;
    }

    static String extractExecutionToken(final String fileName)
    {
        if (fileName == null || fileName.isBlank())
        {
            return null;
        }
        final Matcher matcher = CONSOLE_EXECUTION_FILE_PATTERN.matcher(fileName.trim());
        return matcher.matches() ? matcher.group(1) : null;
    }

    private static int extractEmbeddedExecutionIndex(final String token)
    {
        if (token == null || token.isBlank())
        {
            return -1;
        }
        if (NUMERIC_ONLY_PATTERN.matcher(token).matches())
        {
            try
            {
                return Integer.parseInt(token);
            }
            catch (final NumberFormatException ignored)
            {
                return -1;
            }
        }
        final int lastDash = token.lastIndexOf('-');
        final int secondLastDash = lastDash > 0 ? token.lastIndexOf('-', lastDash - 1) : -1;
        if (secondLastDash >= 0 && lastDash > secondLastDash + 1)
        {
            try
            {
                return Integer.parseInt(token.substring(secondLastDash + 1, lastDash));
            }
            catch (final NumberFormatException ignored)
            {
                return -1;
            }
        }
        return -1;
    }

    private static String sanitizeMetadataSegment(final String raw)
    {
        if (raw == null || raw.isBlank())
        {
            return null;
        }
        String sanitized = raw.trim()
            .replace("..", "_")
            .replace('/', '_')
            .replace('\\', '_')
            .replace(':', '_')
            .replace('\0', '_');
        while (sanitized.startsWith("."))
        {
            sanitized = sanitized.substring(1);
        }
        return sanitized.isBlank() ? null : sanitized;
    }

    private static String jsonString(final JsonObject obj, final String key)
    {
        if (obj != null && obj.has(key) && !obj.get(key).isJsonNull() && obj.get(key).isJsonPrimitive())
        {
            final String val = obj.get(key).getAsString();
            return (val != null && !val.isBlank()) ? val.trim() : null;
        }
        return null;
    }

    private static String firstNonBlank(final String... values)
    {
        for (final String v : values)
        {
            if (isNonBlank(v))
            {
                return v.trim();
            }
        }
        return null;
    }

    private static boolean isNonBlank(final String value)
    {
        return value != null && !value.isBlank();
    }

    private String extractExecutionKey(final JsonObject json)
    {
        if (json == null)
        {
            return "default";
        }
        String key = "";
        if (json.has("testFile") && !json.get("testFile").isJsonNull())
        {
            key += json.get("testFile").getAsString();
        }
        else if (json.has("testName") && !json.get("testName").isJsonNull())
        {
            final String testName = json.get("testName").getAsString();
            if (testName != null && !testName.isEmpty() && !"Live Test Run".equals(testName))
            {
                key += testName;
            }
        }
        if (json.has("testMethod") && !json.get("testMethod").isJsonNull() && json.get("testMethod").isJsonPrimitive())
        {
            final String testMethod = json.get("testMethod").getAsString();
            if (testMethod != null && !testMethod.isBlank() && !key.contains("#" + testMethod))
            {
                if (!key.isEmpty())
                {
                    key += "#";
                }
                key += testMethod;
            }
        }
        if (json.has("playbookFile") && !json.get("playbookFile").isJsonNull())
        {
            if (!key.isEmpty())
            {
                key += "_";
            }
            key += json.get("playbookFile").getAsString();
        }
        if (json.has("datasetId") && !json.get("datasetId").isJsonNull())
        {
            if (!key.isEmpty())
            {
                key += "_";
            }
            key += json.get("datasetId").getAsString();
        }
        if (json.has("browser") && !json.get("browser").isJsonNull())
        {
            final String browser = json.get("browser").getAsString();
            if (browser != null && !browser.isEmpty())
            {
                if (!key.isEmpty())
                {
                    key += "::";
                }
                key += browser;
            }
        }
        return key.isEmpty() ? "default" : key;
    }

    private int getExecutionIndex(final String testClassFolder, final String executionKey)
    {
        final String classKey = (testClassFolder != null && !testClassFolder.isBlank()) ? testClassFolder : "DefaultTestClass";
        if (executionKey == null || executionKey.isEmpty())
        {
            return 1;
        }
        final Map<String, Integer> classMap = CLASS_EXECUTION_INDEX_MAP.computeIfAbsent(classKey, k -> new ConcurrentHashMap<>());
        final AtomicInteger classCounter = CLASS_EXECUTION_COUNTERS.computeIfAbsent(classKey, k -> new AtomicInteger(0));
        return classMap.computeIfAbsent(executionKey, k -> classCounter.incrementAndGet());
    }

    public int getExecutionIndex(final String executionKey)
    {
        return getExecutionIndex("DefaultTestClass", executionKey);
    }

    public static void resetExecutionIndexes()
    {
        CLASS_EXECUTION_INDEX_MAP.clear();
        CLASS_EXECUTION_COUNTERS.clear();
        LAST_EXECUTION_TOKEN_BY_CLASS.clear();
        LAST_EXECUTION_BY_RUN.clear();
        LEGACY_FILE_OWNERS.clear();
        resetRunFolder();
    }
    
    public String getCurrentStateJson() {
        return this.currentStateJson;
    }

    /**
     * Blocks the calling thread (the test-runner thread) until a valid action
     * is received from a browser client, or until the timeout expires.
     *
     * <p>Before blocking, this method:</p>
     * <ol>
     *   <li>Generates a fresh {@code pauseId} UUID.</li>
     *   <li>Augments the current state JSON with the new {@code pauseId} and
     *       broadcasts it to all SSE clients so they can include it in their
     *       subsequent POST requests.</li>
     * </ol>
     /**
     * Pre-registers a pause token to avoid race conditions where the UI acts 
     * on the state SSE event before waitForAction is fully invoked.
     * @param pauseId the expected pause token
     */
    private void updatePauseId(final String newPauseId)
    {
        final String prev = this.currentPauseId.getAndSet(newPauseId);
        if (prev != null && !prev.equals(newPauseId))
        {
            this.previousPauseId.set(prev);
        }
    }

    public void registerPauseId(final String pauseId)
    {
        updatePauseId(pauseId);
        if (this.pendingActions.isEmpty())
        {
            this.pendingAction.set(null);
        }
    }

    /**
     * Returns the active pause token, or null if not paused.
     *
     * @return the active pause token string, or null
     */
    public String getCurrentPauseId()
    {
        return this.currentPauseId.get();
    }

    /**
     * Returns the immediately preceding pause token, or null if none.
     *
     * @return the previous pause token string, or null
     */
    public String getPreviousPauseId()
    {
        return this.previousPauseId.get();
    }

    /**
     * Blocks the current thread until an action is received from the UI.
     * Sends a Server-Sent Event (SSE) indicating the runner is paused.
     *
     * @param timeoutMs maximum time to wait in milliseconds; use
     *                  {@link #DEFAULT_TIMEOUT_MS} for the default 1-hour timeout
     * @return the raw {@link JsonObject} received from the POST body, never {@code null}
     * @throws InterruptedException if the thread is interrupted while waiting
     * @throws RuntimeException     if no action is received within the timeout
     */
    public JsonObject waitForAction(final String customPauseId, final long timeoutMs) throws InterruptedException
    {
        try
        {
            if (AiConfiguration.getInstance().isManagerActive())
            {
                try
                {
                    final String managerUrl = AiConfiguration.getInstance().getProperty("neodymium.managerUrl", null);
                    final HttpClient client = HttpClient.newBuilder()
                        .connectTimeout(java.time.Duration.ofSeconds(10))
                        .build();
                    String uriStr = managerUrl + "/api/console/internal/waitForAction";
                    if (customPauseId != null && !customPauseId.isEmpty())
                    {
                        uriStr += "?pauseId=" + URLEncoder.encode(customPauseId, StandardCharsets.UTF_8);
                    }
                    final HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(uriStr))
                        .timeout(java.time.Duration.ofMillis(timeoutMs + 5000))
                        .GET()
                        .build();
                    LOG.info("[InteractiveConsole] Proxying waitForAction to Manager at {}", managerUrl);
                    final HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                    if (response.statusCode() == 200)
                    {
                        final JsonObject action = JsonParser.parseString(response.body()).getAsJsonObject();
                        LOG.info("[InteractiveConsole] Action received from Manager: {}", action);
                        return action;
                    }
                    else
                    {
                        throw new RuntimeException("Manager returned error status: " + response.statusCode());
                    }
                }
                catch (InterruptedException e)
                {
                    throw e;
                }
                catch (Exception e)
                {
                    throw new RuntimeException("Failed to proxy waitForAction to Aura Manager", e);
                }
            }

            // Generate a fresh pause token and clear any stale pending action,
            // UNLESS the pauseId was already pre-registered.
            final String pauseId = (customPauseId != null && !customPauseId.isEmpty()) ? customPauseId : UUID.randomUUID().toString();
            if (!pauseId.equals(this.currentPauseId.get()))
            {
                updatePauseId(pauseId);
                if (this.pendingActions.isEmpty())
                {
                    this.pendingAction.set(null);
                }
            }

            // Broadcast the updated state including the new pauseId so all tabs know they can act.
            broadcastSseEvent("pause", buildPausePayload(pauseId));

            LOG.info("[InteractiveConsole] Paused — waiting for user action (runId={}, pauseId={})", this.runId, pauseId);

            synchronized (this.lock)
            {
                final long deadline = System.currentTimeMillis() + timeoutMs;
                while (this.pendingActions.isEmpty() && this.pendingAction.get() == null)
                {
                    final long remaining = deadline - System.currentTimeMillis();
                    if (remaining <= 0)
                    {
                        throw new RuntimeException(
                            "Interactive Console: no user action received within " + timeoutMs + " ms. Halting execution.");
                    }
                    this.lock.wait(Math.min(remaining, 5_000));
                }
            }

            JsonObject action = this.pendingActions.poll();
            if (action == null)
            {
                action = this.pendingAction.getAndSet(null);
            }
            else if (this.pendingAction.get() == action)
            {
                this.pendingAction.set(null);
            }
            LOG.info("[InteractiveConsole] Action received: {}", action);
            return action;
        }
        finally
        {
            // Invalidate the pause token so duplicate clicks are ignored and running state does not retain stale tokens.
            updatePauseId(null);
        }
    }

    public JsonObject waitForAction(final String customPauseId) throws InterruptedException
    {
        return waitForAction(customPauseId, DEFAULT_TIMEOUT_MS);
    }

    public JsonObject waitForAction(final long timeoutMs) throws InterruptedException
    {
        return waitForAction(null, timeoutMs);
    }

    public JsonObject waitForAction() throws InterruptedException
    {
        return waitForAction(null, DEFAULT_TIMEOUT_MS);
    }

    /**
     * Forcefully deposits an abort action and wakes up any waiting threads.
     *
     * @author AI-generated: Antigravity
     * @author Xceptance GmbH 2026
     */
    public void abort()
    {
        final JsonObject abortAction = new JsonObject();
        abortAction.addProperty("action", "ABORT");
        this.pendingActions.clear();
        this.pendingActions.offer(abortAction);
        this.pendingAction.set(abortAction);
        synchronized (this.lock)
        {
            this.lock.notifyAll();
        }
    }

    // -------------------------------------------------------------------------
    // HTTP Handler Factories — register these on your HttpServer
    // -------------------------------------------------------------------------

    /**
     * Returns an {@link HttpHandler} for the SSE endpoint ({@code GET /api/console/events}).
     * <p>
     * Register this on your server:
     * </p>
     * 
     * <pre>
     * server.createContext("/api/console/events", engine.createSseHandler());
     * </pre>
     *
     * @return the SSE handler
     */
    public HttpHandler createSseHandler()
    {
        return new SseHandler();
    }

    /**
     * Returns an {@link HttpHandler} for the action endpoint ({@code POST /api/console/action}).
     * <p>
     * Register this on your server:
     * </p>
     * 
     * <pre>
     * server.createContext("/api/console/action", engine.createActionHandler());
     * </pre>
     *
     * @return the action POST handler
     */
    public HttpHandler createActionHandler()
    {
        return new ActionHandler();
    }

    // -------------------------------------------------------------------------
    // SSE broadcasting
    // -------------------------------------------------------------------------

    /**
     * Broadcasts a single SSE event to all currently connected clients.
     * Disconnected clients are silently removed from the list.
     *
     * @param eventName the SSE {@code event:} field value
     * @param payloadJson      the SSE {@code data:} field value (typically a JSON string)
     */
    public void broadcastSseEvent(final String eventName, final String payloadJson)
    {
        if (AiConfiguration.getInstance().isManagerActive()) {
            try {
                final String managerUrl = AiConfiguration.getInstance().getProperty("neodymium.managerUrl", null);
                final JsonObject envelope = new JsonObject();
                envelope.addProperty("event", eventName);
                envelope.addProperty("payload", payloadJson);
                
                final HttpClient client = HttpClient.newHttpClient();
                final HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(managerUrl + "/api/console/internal/broadcast"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(envelope), StandardCharsets.UTF_8))
                    .build();
                client.send(request, HttpResponse.BodyHandlers.discarding());
            } catch (Exception e) {
                LOG.error("Failed to proxy SSE broadcast to Aura Manager", e);
            }
            return;
        }

        final String sseFrame = "event: " + eventName + "\ndata: " + payloadJson + "\n\n";
        final byte[] bytes = sseFrame.getBytes(StandardCharsets.UTF_8);

        final List<OutputStream> dead = new ArrayList<>();
        for (final OutputStream out : this.sseClients)
        {
            try
            {
                synchronized (out) {
                    out.write(bytes);
                    out.flush();
                }
            }
            catch (final IOException e)
            {
                dead.add(out);
            }
        }
        this.sseClients.removeAll(dead);
    }

    public record ActionResult(int statusCode, String responseBody)
    {
    }

    /**
     * Checks if the given action represents a structural playbook modification
     * rather than an execution-advancing operation.
     *
     * @param action the action string
     * @param req the action JSON payload
     * @return {@code true} if structural (REORDER, MOVE_STEP, ADD, EDIT on non-current step, etc.); {@code false} otherwise
     * @author AI-generated: Gemini 3.8 Flash
     * @author Xceptance GmbH 2026
     */
    public static boolean isStructuralAction(final String action, final JsonObject req)
    {
        if (action == null)
        {
            return false;
        }
        final String upper = action.trim().toUpperCase();
        if ("REORDER".equals(upper) || "MOVE_STEP".equals(upper) || "ADD".equals(upper)
                || "ADD_STEP".equals(upper) || "TOGGLE_BREAKPOINT".equals(upper)
                || "DUMP".equals(upper) || "SUGGEST_FIX".equals(upper))
        {
            return true;
        }
        if ("EDIT".equals(upper) || "UPDATE_STEP".equals(upper) || "SAVE_STEP".equals(upper))
        {
            if (req != null && req.has("isCurrentStep") && !req.get("isCurrentStep").isJsonNull()
                    && !req.get("isCurrentStep").getAsBoolean())
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Submits an action to the engine and deposits it to wake up any blocked test runner thread.
     *
     * @param req JSON object containing runId, pauseId, action, etc.
     * @return ActionResult containing HTTP status code and response body JSON
     * @author AI-generated: Antigravity
     * @author Xceptance GmbH 2026
     */
    public ActionResult submitAction(final JsonObject req)
    {
        final String incomingRunId = req != null && req.has("runId") && !req.get("runId").isJsonNull()
                ? req.get("runId").getAsString()
                : null;
        if (incomingRunId != null && !this.runId.equals(incomingRunId))
        {
            final String hint = "{\"error\":\"stale-tab\",\"activeRunId\":\"" + this.runId
                    + "\",\"message\":\"This tab is connected to an old test run. Refresh to the current run.\"}";
            return new ActionResult(409, hint);
        }

        final String action = req != null && req.has("action") && !req.get("action").isJsonNull()
                ? req.get("action").getAsString()
                : "";

        final String incomingPauseId = req != null && req.has("pauseId") && !req.get("pauseId").isJsonNull()
                ? req.get("pauseId").getAsString()
                : null;
        final String activePauseId = this.currentPauseId.get();
        final String prevPauseId = this.previousPauseId.get();

        final boolean structural = isStructuralAction(action, req);

        final boolean matchesActive = activePauseId != null && activePauseId.equals(incomingPauseId);
        final boolean matchesPrevious = prevPauseId != null && prevPauseId.equals(incomingPauseId);

        if (!structural && !matchesActive && !matchesPrevious)
        {
            LOG.info("[InteractiveConsole] Action rejected: inactive or mismatched pauseId. activePauseId={}, previousPauseId={}, incomingPauseId={}, action={}",
                    activePauseId, prevPauseId, incomingPauseId, action);
            return new ActionResult(200, "{\"status\":\"already-handled\"}");
        }

        if (matchesPrevious && !matchesActive)
        {
            LOG.info("[InteractiveConsole] Action accepted via preceding pause token grace window: incomingPauseId={}, activePauseId={}, action={}",
                    incomingPauseId, activePauseId, action);
        }
        else
        {
            LOG.info("[InteractiveConsole] Action accepted: pauseId={}, action={}, req={}", incomingPauseId, action, req);
        }
        this.pendingActions.offer(req);
        this.pendingAction.set(req);
        synchronized (this.lock)
        {
            this.lock.notifyAll();
        }

        return new ActionResult(200, "{\"status\":\"accepted\"}");
    }

    /**
     * Registers an SSE output stream to receive live events.
     *
     * @param out output stream
     * @author AI-generated: Antigravity
     * @author Xceptance GmbH 2026
     */
    public void addSseClient(final OutputStream out)
    {
        if (out != null)
        {
            this.sseClients.add(out);
        }
    }

    /**
     * Unregisters an SSE output stream.
     *
     * @param out output stream
     * @author AI-generated: Antigravity
     * @author Xceptance GmbH 2026
     */
    public void removeSseClient(final OutputStream out)
    {
        if (out != null)
        {
            this.sseClients.remove(out);
        }
    }

    /**
     * Checks if at least one SSE client is actively connected to this engine.
     *
     * @return {@code true} if at least one client output stream is registered
     * @author AI-generated: Antigravity
     * @author Xceptance GmbH 2026
     */
    public boolean hasSseClients()
    {
        return !this.sseClients.isEmpty();
    }

    /**
     * Builds the JSON payload broadcast to all SSE clients when the runner pauses.
     *
     * @param pauseId the freshly generated pause token
     * @return a compact JSON string containing {@code runId} and {@code pauseId}
     */
    public String buildPausePayload(final String pauseId)
    {
        return "{\"runId\":\"" + this.runId + "\",\"pauseId\":\"" + pauseId + "\"}";
    }

    // -------------------------------------------------------------------------
    // Inner handler classes
    // -------------------------------------------------------------------------

    /**
     * HTTP handler that opens a persistent SSE connection for a browser client and
     * keeps it alive, flushing any state updates immediately.
     */
    private final class SseHandler implements HttpHandler
    {
        @Override
        public void handle(final HttpExchange exchange) throws IOException
        {
            InteractiveConsoleServer.applyCorsHeaders(exchange, "GET, HEAD, OPTIONS");

            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod()))
            {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if ("HEAD".equalsIgnoreCase(exchange.getRequestMethod()))
            {
                exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=UTF-8");
                exchange.sendResponseHeaders(200, -1);
                return;
            }

            exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=UTF-8");
            exchange.getResponseHeaders().set("Cache-Control", "no-cache");
            exchange.getResponseHeaders().set("Connection", "keep-alive");
            exchange.sendResponseHeaders(200, 0); // 0 = chunked / streaming

            final OutputStream out = exchange.getResponseBody();
            sseClients.add(out);

            try
            {
                synchronized (out) {
                    // Immediately send the current state so the client is up-to-date on connect.
                    final String initial = "event: state\ndata: " + stripPlaybookContentForSse(currentStateJson) + "\n\n";
                    out.write(initial.getBytes(StandardCharsets.UTF_8));
                    out.flush();

                    // If a pause is already active, also send the pause event so a late-joining
                    // tab immediately knows the token it should use.
                    final String activePauseId = currentPauseId.get();
                    if (activePauseId != null)
                    {
                        final String pause = "event: pause\ndata: " + buildPausePayload(activePauseId) + "\n\n";
                        out.write(pause.getBytes(StandardCharsets.UTF_8));
                        out.flush();
                    }
                }

                // Keep the connection open until the client disconnects (write will throw).
                while (true)
                {
                    // Send a keep-alive comment every 15 s to prevent proxy timeouts.
                    Thread.sleep(15_000);
                    synchronized (out) {
                        out.write(": keep-alive\n\n".getBytes(StandardCharsets.UTF_8));
                        out.flush();
                    }
                }
            }
            catch (final InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
            catch (final IOException e)
            {
                // Client disconnected — normal, just clean up.
            }
            finally
            {
                sseClients.remove(out);
                try
                {
                    out.close();
                }
                catch (final IOException ignored)
                {
                }
            }
        }
    }

    /**
     * HTTP handler that receives a user action from a browser client via POST.
     *
     * <p>
     * Expected JSON body:
     * </p>
     * 
     * <pre>
     * {
     *   "runId":  "run_2026-06-29_...",   // must match the engine's runId
     *   "pauseId": "uuid-...",            // must match the current pause token
     *   "action": "RUN",                 // one of the DebugAction enum values
     *   ...                              // any additional action-specific fields
     * }
     * </pre>
     *
     * <p>
     * Possible response codes:
     * </p>
     * <ul>
     * <li>{@code 200} — Action accepted (or already handled — idempotent).</li>
     * <li>{@code 400} — Malformed request body.</li>
     * <li>{@code 409} — The {@code runId} does not match the currently active run.
     * The UI should display a stale-tab warning.</li>
     * </ul>
     */
    private final class ActionHandler implements HttpHandler {
        @Override
        public void handle(final HttpExchange exchange) throws IOException {
            InteractiveConsoleServer.applyCorsHeaders(exchange, "POST, OPTIONS");

            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }

            final String body;
            try {
                body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            } catch (final IOException e) {
                sendJson(exchange, 400, "{\"error\":\"Could not read request body\"}");
                return;
            }

            final JsonObject req;
            try {
                req = JsonParser.parseString(body).getAsJsonObject();
            } catch (final Exception e) {
                sendJson(exchange, 400, "{\"error\":\"Invalid JSON body\"}");
                return;
            }

            final ActionResult result = submitAction(req);
            sendJson(exchange, result.statusCode(), result.responseBody());
        }

        /**
         * Writes a JSON response with the given HTTP status code.
         *
         * @param exchange   the HTTP exchange
         * @param statusCode the HTTP status code
         * @param json       the JSON string to send as the response body
         * @throws IOException if writing fails
         */
        private void sendJson(final HttpExchange exchange, final int statusCode, final String json) throws IOException {
            final byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
            final boolean isHead = "HEAD".equalsIgnoreCase(exchange.getRequestMethod());
            exchange.sendResponseHeaders(statusCode, isHead ? -1 : bytes.length);
            if (!isHead) {
                try (final OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            }
        }
    }

    /**
     * Utility to find the actual local IP address of this machine, filtering out
     * loopback and virtual interfaces.
     *
     * @return the actual LAN IP address, or {@code null} if not found
     * @throws SocketException if an I/O error occurs
     */
    private static InetAddress getActualLocalIP() throws SocketException {
        final Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();

        for (final NetworkInterface netInterface : Collections.list(interfaces)) {
            // 1. Skip loopback (127.0.0.1) and inactive interfaces
            if (netInterface.isLoopback() || !netInterface.isUp()) {
                continue;
            }

            // 2. Filter out common virtual interfaces (Docker, WSL, VirtualBox, VPNs)
            final String displayName = netInterface.getDisplayName().toLowerCase();
            final String name = netInterface.getName().toLowerCase();
            if (displayName.contains("docker") || name.contains("docker") ||
                    displayName.contains("vbox") || name.contains("vbox") ||
                    displayName.contains("virtual") || name.contains("wsl") ||
                    displayName.contains("vnic") || displayName.contains("vethernet")) {
                continue;
            }

            // 3. Look through the IP addresses assigned to this valid interface
            final Enumeration<InetAddress> addresses = netInterface.getInetAddresses();
            for (final InetAddress address : Collections.list(addresses)) {
                // We usually want an IPv4 address for local networks
                if (address instanceof Inet4Address) {
                    // Double check it's not a loopback address
                    if (!address.isLoopbackAddress()) {
                        return address;
                    }
                }
            }
        }
        return null;
    }
}
