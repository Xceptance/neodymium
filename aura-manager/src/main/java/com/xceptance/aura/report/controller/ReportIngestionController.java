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
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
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
        final String batchName = payload != null ? payload.getOrDefault("batchName", "Default") : "Default";
        final String env = payload != null ? payload.getOrDefault("environment", "Default") : "Default";
        final String trigger = payload != null ? payload.getOrDefault("triggerSource", "Unknown") : "Unknown";
        final String runId = (requestedRunId != null && !requestedRunId.isBlank())
            ? reportDataService.startRun(requestedRunId, batchName, env, trigger)
            : reportDataService.startRun(batchName, env, trigger);
        return ResponseEntity.ok(Map.of("runId", runId, "status", "IN_PROGRESS", "message", "Run initialized successfully."));
    }

    @PostMapping("/runs/{runId}/executions")
    public ResponseEntity<Map<String, String>> addExecution(@PathVariable final String runId, @RequestBody final Map<String, Object> payload)
    {
        reportDataService.ingestExecution(runId, payload, true);
        return ResponseEntity.ok(Map.of("runId", runId, "status", "ACCEPTED"));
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
            return ResponseEntity.internalServerError().body(Map.of("status", "ERROR", "message", "Run storage service unavailable."));
        }
        if (file == null || file.isEmpty())
        {
            return ResponseEntity.badRequest().body(Map.of("status", "ERROR", "message", "Attachment file must not be empty."));
        }
        final String effectiveFilename = (filename != null && !filename.isBlank()) ? filename.trim() : file.getOriginalFilename();
        final String effectiveArea = (areaName != null && !areaName.isBlank()
                && !areaName.contains("..") && !areaName.contains("\\")
                && !areaName.contains(":") && areaName.indexOf('\0') < 0)
            ? areaName.trim().replace('/', '_')
            : areaName;
        try
        {
            runJsonStorageService.writeRunAttachment(runId, effectiveArea, testClass, effectiveFilename, file.getBytes());
            final String effectiveClass = (testClass != null && !testClass.isBlank()) ? testClass.trim() : "default";
            final String url = "/api/runs/" + runId + "/" + effectiveClass + "/" + effectiveFilename;
            return ResponseEntity.ok(Map.of("runId", runId, "filename", effectiveFilename, "url", url, "status", "ACCEPTED"));
        }
        catch (final IOException e)
        {
            return ResponseEntity.badRequest().body(Map.of("status", "ERROR", "message", e.getMessage()));
        }
    }

    @PostMapping("/runs/{runId}/finish")
    public ResponseEntity<Map<String, String>> finishRun(@PathVariable final String runId)
    {
        reportDataService.finishRun(runId);
        return ResponseEntity.ok(Map.of("runId", runId, "status", "COMPLETED", "message", "Run finished and saved to disk."));
    }

    @DeleteMapping("/runs/{runId}")
    public ResponseEntity<Map<String, String>> deleteRun(@PathVariable final String runId)
    {
        reportDataService.removeRunFromHistory(runId);
        return ResponseEntity.ok(Map.of("runId", runId, "status", "DELETED", "message", "Run removed from history."));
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
