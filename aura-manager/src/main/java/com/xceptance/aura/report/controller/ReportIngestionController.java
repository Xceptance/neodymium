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
package com.xceptance.aura.report.controller;

import com.xceptance.aura.report.service.AuraReportDataService;
import com.xceptance.aura.report.service.LocalRunJsonStorageService;
import com.xceptance.aura.report.service.RunStorageSyncService;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriUtils;

/**
 * REST controller for live execution streaming, run lifecycle signals, attachment ingestion,
 * storage resyncing, and database management.
 *
 * @author Xceptance GmbH 2026
 */
@RestController
@RequestMapping("/api/v1")
public class ReportIngestionController
{
    private static final Logger LOG = LoggerFactory.getLogger(ReportIngestionController.class);
    private static final int LOCK_STRIPES = 64;
    private static final Object[] RUN_LOCKS = new Object[LOCK_STRIPES];

    static
    {
        for (int i = 0; i < LOCK_STRIPES; i++)
        {
            RUN_LOCKS[i] = new Object();
        }
    }

    private final AuraReportDataService reportDataService;
    private final RunStorageSyncService storageSyncService;
    private final LocalRunJsonStorageService runJsonStorageService;

    public ReportIngestionController(final AuraReportDataService reportDataService, final RunStorageSyncService storageSyncService)
    {
        this(reportDataService, storageSyncService, null);
    }

    @Autowired
    public ReportIngestionController(
        final AuraReportDataService reportDataService,
        final RunStorageSyncService storageSyncService,
        @Autowired(required = false) final LocalRunJsonStorageService runJsonStorageService)
    {
        this.reportDataService = reportDataService;
        this.storageSyncService = storageSyncService;
        this.runJsonStorageService = runJsonStorageService;
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health()
    {
        return ResponseEntity.ok(Map.of("status", "UP"));
    }

    @PostMapping("/runs/start")
    public ResponseEntity<Map<String, Object>> startRun(@RequestBody final Map<String, String> payload)
    {
        final String requestedRunId = payload != null ? payload.get("runId") : null;
        if (requestedRunId != null && !requestedRunId.isBlank() && !LocalRunJsonStorageService.isSafePathSegment(requestedRunId))
        {
            return ResponseEntity.badRequest().body(Map.of("status", "ERROR", "message", "Invalid runId."));
        }
        final String batchName = payload != null ? payload.getOrDefault("batchName", "Default") : "Default";
        final String env = payload != null ? payload.getOrDefault("environment", "Default") : "Default";
        final String trigger = payload != null ? payload.getOrDefault("triggerSource", "Unknown") : "Unknown";
        try
        {
            final String runId;
            final String status;
            synchronized (lockForRun(requestedRunId))
            {
                runId = (requestedRunId != null && !requestedRunId.isBlank())
                    ? reportDataService.startRun(requestedRunId.trim(), batchName, env, trigger)
                    : reportDataService.startRun(batchName, env, trigger);
                final String actualStatus = reportDataService.getRunStatus(runId);
                status = (actualStatus != null && !actualStatus.isBlank()) ? actualStatus : "IN_PROGRESS";
            }
            return ResponseEntity.ok(Map.of("runId", runId, "status", status, "message", "Run initialized successfully."));
        }
        catch (final IllegalArgumentException e)
        {
            return ResponseEntity.badRequest().body(Map.of("status", "ERROR", "message", e.getMessage() != null ? e.getMessage() : "Invalid startRun payload."));
        }
        catch (final Exception e)
        {
            LOG.error("Failed to start run '{}': {}", requestedRunId, e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("status", "ERROR", "message", "Failed to start run."));
        }
    }

    @PostMapping("/runs/{runId}/executions")
    public ResponseEntity<Map<String, String>> addExecution(@PathVariable final String runId, @RequestBody final Map<String, Object> payload)
    {
        if (!LocalRunJsonStorageService.isSafePathSegment(runId))
        {
            return errorResponse(HttpStatus.BAD_REQUEST, "Invalid runId.", "Invalid runId.");
        }
        if (payload == null)
        {
            return errorResponse(HttpStatus.BAD_REQUEST, "Execution payload must not be null.", "Invalid execution payload.");
        }
        final String safeRunId = runId.trim();
        try
        {
            synchronized (lockForRun(safeRunId))
            {
                reportDataService.ingestExecution(safeRunId, payload, true);
            }
            return ResponseEntity.ok(Map.of("runId", safeRunId, "status", "ACCEPTED"));
        }
        catch (final IllegalArgumentException e)
        {
            return errorResponse(HttpStatus.BAD_REQUEST, e.getMessage(), "Invalid execution payload.");
        }
        catch (final Exception e)
        {
            LOG.error("Failed to ingest execution for run '{}': {}", safeRunId, e.getMessage(), e);
            return errorResponse(HttpStatus.INTERNAL_SERVER_ERROR, null, "Failed to ingest execution.");
        }
    }

    @PostMapping("/runs/{runId}/attachments")
    public ResponseEntity<Map<String, String>> uploadAttachment(
        @PathVariable final String runId,
        @RequestParam(name = "areaName", required = false) final String areaName,
        @RequestParam(name = "testClass", required = false) final String testClass,
        @RequestParam(name = "filename", required = false) final String filename,
        @RequestParam("file") final MultipartFile file)
    {
        if (runJsonStorageService == null)
        {
            return errorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "Run storage service unavailable.", "Run storage service unavailable.");
        }
        if (!LocalRunJsonStorageService.isSafePathSegment(runId))
        {
            return errorResponse(HttpStatus.BAD_REQUEST, "Invalid runId.", "Invalid runId.");
        }
        if (file == null)
        {
            return errorResponse(HttpStatus.BAD_REQUEST, "Attachment file must not be missing.", "Attachment file must not be missing.");
        }
        if (hasUnsafeTraversalCharacters(areaName) || hasUnsafeTraversalCharacters(testClass))
        {
            return errorResponse(HttpStatus.BAD_REQUEST, "Unsafe areaName or testClass.", "Unsafe attachment metadata.");
        }
        final String safeRunId = runId.trim();
        final String rawFilename = (filename != null && !filename.isBlank()) ? filename : file.getOriginalFilename();
        final String effectiveFilename = rawFilename != null ? rawFilename.trim() : null;
        final String effectiveArea = AuraReportDataService.resolveDiskAreaSegment(areaName);
        String sanitizedClass = AuraReportDataService.sanitizeDiskSegment(testClass, null);
        if (effectiveArea != null && sanitizedClass == null)
        {
            sanitizedClass = "DefaultClass";
        }
        try (final InputStream in = file.getInputStream())
        {
            runJsonStorageService.writeRunAttachment(safeRunId, effectiveArea, sanitizedClass, effectiveFilename, in, lockForRun(safeRunId));
            final String responseClass = sanitizedClass != null ? sanitizedClass : "default";
            final String url = buildAttachmentServeUrl(safeRunId, effectiveArea, responseClass, effectiveFilename);
            return ResponseEntity.ok(Map.of(
                "runId", safeRunId,
                "filename", effectiveFilename != null ? effectiveFilename : "",
                "url", url,
                "status", "ACCEPTED"
            ));
        }
        catch (final IllegalArgumentException e)
        {
            return errorResponse(HttpStatus.BAD_REQUEST, e.getMessage(), "Invalid attachment upload.");
        }
        catch (final IOException e)
        {
            LOG.error("Failed to persist attachment '{}' for run '{}': {}", effectiveFilename, safeRunId, e.getMessage(), e);
            return errorResponse(HttpStatus.INTERNAL_SERVER_ERROR, null, "Failed to persist attachment.");
        }
    }

    @PostMapping("/runs/{runId}/finish")
    public ResponseEntity<Map<String, String>> finishRun(@PathVariable final String runId)
    {
        if (!LocalRunJsonStorageService.isSafePathSegment(runId))
        {
            return errorResponse(HttpStatus.BAD_REQUEST, "Invalid runId.", "Invalid runId.");
        }
        final String safeRunId = runId.trim();
        try
        {
            final String status;
            synchronized (lockForRun(safeRunId))
            {
                reportDataService.finishRun(safeRunId);
                final String actualStatus = reportDataService.getRunStatus(safeRunId);
                status = (actualStatus != null && !actualStatus.isBlank()) ? actualStatus : "COMPLETED";
            }
            return ResponseEntity.ok(Map.of("runId", safeRunId, "status", status, "message", "Run finished and saved to disk."));
        }
        catch (final IllegalArgumentException e)
        {
            return errorResponse(HttpStatus.BAD_REQUEST, e.getMessage(), "Invalid runId.");
        }
        catch (final Exception e)
        {
            LOG.error("Failed to finalize run '{}': {}", safeRunId, e.getMessage(), e);
            return errorResponse(HttpStatus.INTERNAL_SERVER_ERROR, null, "Failed to finalize run.");
        }
    }

    private static Object lockForRun(final String runId)
    {
        final String key = (runId != null && !runId.isBlank()) ? runId.trim() : "__auto__";
        return RUN_LOCKS[Math.floorMod(key.hashCode(), LOCK_STRIPES)];
    }

    private static String buildAttachmentServeUrl(
        final String runId,
        final String areaName,
        final String testClass,
        final String relativeFilename)
    {
        final StringBuilder sb = new StringBuilder("/api/runs/");
        sb.append(UriUtils.encodePathSegment(runId, StandardCharsets.UTF_8));
        sb.append('/');
        sb.append(UriUtils.encodePathSegment(testClass, StandardCharsets.UTF_8));
        if (relativeFilename != null && !relativeFilename.isBlank())
        {
            for (final String seg : relativeFilename.split("/", -1))
            {
                if (!seg.isEmpty())
                {
                    sb.append('/').append(UriUtils.encodePathSegment(seg, StandardCharsets.UTF_8));
                }
            }
        }
        if (areaName != null && !areaName.isBlank())
        {
            sb.append("?area=").append(URLEncoder.encode(areaName, StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return sb.toString();
    }

    private static boolean hasUnsafeTraversalCharacters(final String raw)
    {
        if (raw == null || raw.isBlank())
        {
            return false;
        }
        final String trimmed = raw.trim();
        if (".".equals(trimmed)
            || trimmed.contains("\\")
            || trimmed.contains(":")
            || trimmed.indexOf('\0') >= 0)
        {
            return true;
        }
        for (final String seg : trimmed.split("/", -1))
        {
            if ("..".equals(seg) || ".".equals(seg))
            {
                return true;
            }
        }
        return false;
    }

    private static ResponseEntity<Map<String, String>> errorResponse(
        final HttpStatus status,
        final String message,
        final String fallback)
    {
        final String safeMessage = (message != null && !message.isBlank()) ? message : fallback;
        return ResponseEntity.status(status).body(Map.of("status", "ERROR", "message", safeMessage));
    }

    @DeleteMapping("/runs/{runId}")
    public ResponseEntity<Map<String, String>> deleteRun(@PathVariable final String runId)
    {
        if (!LocalRunJsonStorageService.isSafePathSegment(runId))
        {
            return errorResponse(HttpStatus.BAD_REQUEST, "Invalid runId.", "Invalid runId.");
        }
        final String safeRunId = runId.trim();
        synchronized (lockForRun(safeRunId))
        {
            reportDataService.removeRunFromHistory(safeRunId);
        }
        return ResponseEntity.ok(Map.of("runId", safeRunId, "status", "DELETED", "message", "Run removed from history."));
    }

    @PostMapping("/storage/resync")
    public ResponseEntity<Map<String, Object>> resyncStorage()
    {
        final int importedCount = storageSyncService.syncLocalRunStorage();
        return ResponseEntity.ok(Map.of("importedCount", importedCount, "message", "Storage re-sync completed. Imported " + importedCount + " new run reports."));
    }

    @PostMapping("/database/clear")
    public ResponseEntity<Map<String, Object>> clearDatabase()
    {
        reportDataService.clearAllDatabaseEntries();
        return ResponseEntity.ok(Map.of("status", "CLEARED", "message", "All entries removed from all database tables."));
    }
}
