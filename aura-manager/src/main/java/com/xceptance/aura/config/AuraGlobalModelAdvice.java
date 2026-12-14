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
package com.xceptance.aura.config;

import com.xceptance.aura.chat.dto.ChatSessionDto;
import com.xceptance.aura.chat.service.AuraChatService;
import com.xceptance.aura.chat.service.AuraChatSessionService;
import com.xceptance.aura.report.entity.TestRunEntity;
import com.xceptance.aura.report.repository.TestRunRepository;
import com.xceptance.aura.report.service.AuraReportDataService;
import com.xceptance.aura.report.service.ReportDashboardSettingService;
import com.xceptance.neodymium.aura.AuraQueueService;
import com.xceptance.neodymium.aura.AuraSettingsService;
import com.xceptance.neodymium.aura.dto.DatasetSelection;
import com.xceptance.neodymium.aura.dto.RunRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.io.OutputStream;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpEntity;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * Controller advice providing global model attributes for active run context, chat sessions,
 * and custom dashboard pages across all Aura Manager views.
 *
 * @author AI-generated: Gemini 3.8 Flash (High)
 * @author Xceptance GmbH 2026
 */
@ControllerAdvice(basePackages = "com.xceptance.aura")
public class AuraGlobalModelAdvice
{
    private static final int ACTIVE_IN_PROGRESS_QUERY_LIMIT = 20;
    private static final int RECENT_RUNS_QUERY_LIMIT = 5;

    private final AuraQueueService queueService;
    private final ReportDashboardSettingService dashboardSettingService;
    private final TestRunRepository runRepository;
    private final AuraReportDataService dataService;
    private final AuraChatSessionService chatSessionService;
    private final AuraChatService chatService;
    private final AuraSettingsService settingsService;

    @Autowired
    public AuraGlobalModelAdvice(
        final AuraQueueService queueService,
        @Autowired(required = false) final ReportDashboardSettingService dashboardSettingService,
        @Autowired(required = false) final TestRunRepository runRepository,
        @Autowired(required = false) final AuraReportDataService dataService,
        @Autowired(required = false) final AuraChatSessionService chatSessionService,
        @Autowired(required = false) final AuraChatService chatService,
        @Autowired(required = false) final AuraSettingsService settingsService)
    {
        this.queueService = queueService;
        this.dashboardSettingService = dashboardSettingService;
        this.runRepository = runRepository;
        this.dataService = dataService;
        this.chatSessionService = chatSessionService;
        this.chatService = chatService;
        this.settingsService = settingsService != null ? settingsService : new AuraSettingsService();
    }

    public AuraGlobalModelAdvice(
        final AuraQueueService queueService,
        final ReportDashboardSettingService dashboardSettingService,
        final TestRunRepository runRepository,
        final AuraReportDataService dataService,
        final AuraChatSessionService chatSessionService,
        final AuraChatService chatService)
    {
        this(queueService, dashboardSettingService, runRepository, dataService, chatSessionService, chatService, null);
    }

    public AuraGlobalModelAdvice(
        final AuraQueueService queueService,
        final ReportDashboardSettingService dashboardSettingService,
        final TestRunRepository runRepository,
        final AuraReportDataService dataService,
        final AuraSettingsService settingsService)
    {
        this(queueService, dashboardSettingService, runRepository, dataService, null, null, settingsService);
    }

    public AuraGlobalModelAdvice(
        final AuraQueueService queueService,
        final ReportDashboardSettingService dashboardSettingService,
        final TestRunRepository runRepository,
        final AuraReportDataService dataService)
    {
        this(queueService, dashboardSettingService, runRepository, dataService, null, null, null);
    }

    public AuraGlobalModelAdvice(
        final AuraQueueService queueService,
        final ReportDashboardSettingService dashboardSettingService)
    {
        this(queueService, dashboardSettingService, null, null, null, null, null);
    }

    public AuraGlobalModelAdvice(final AuraQueueService queueService)
    {
        this(queueService, null, null, null, null, null, null);
    }

    @ModelAttribute
    public void addGlobalAttributes(
        @RequestHeader(value = "HX-Request", required = false) final String hxRequest,
        final HttpServletRequest request,
        final Model model)
    {
        if (isNonViewRequest(request))
        {
            return;
        }
        if (model != null)
        {
            final boolean isHxRequest = hxRequest != null && !hxRequest.isBlank();
            model.addAttribute("isHxRequest", isHxRequest);
        }
        if (dashboardSettingService != null && model != null)
        {
            model.addAttribute("customPages", dashboardSettingService.getCustomPages());
            model.addAttribute("rootCustomPages", dashboardSettingService.getRootCustomPages());
            model.addAttribute("defaultWidgetsCount", dashboardSettingService.getDashboardWidgets().size());
        }
        else if (model != null)
        {
            model.addAttribute("customPages", Collections.emptyList());
            model.addAttribute("rootCustomPages", Collections.emptyList());
            model.addAttribute("defaultWidgetsCount", 0);
        }
        if (settingsService != null && model != null)
        {
            model.addAttribute("hasApiKey", settingsService.hasConfiguredApiKey());
            model.addAttribute("apiKeyWarningIgnored", settingsService.isApiKeyWarningIgnored());
            model.addAttribute("projectId", settingsService.getProjectId());
        }
        if (model != null && !"true".equalsIgnoreCase(hxRequest) && !model.containsAttribute("candidateBrowsers"))
        {
            populateCandidateFilterAttributes(model);
        }
        if (model != null)
        {
            final boolean isQueueRunning = queueService != null
                && queueService.isRunningQueue()
                && !queueService.isManuallyStopped();
            final String curQueueRunId = queueService != null ? queueService.getCurrentRunId() : null;
            final String lastStoppedId = queueService != null ? queueService.getLastStoppedRunId() : null;
            final String stoppedRunId = (curQueueRunId != null && !curQueueRunId.isBlank()) ? curQueueRunId : lastStoppedId;
            String activeRunId = isQueueRunning ? curQueueRunId : null;
            boolean running = isQueueRunning;
            String currentBatch = isQueueRunning ? queueService.getCurrentBatchName() : null;
            Integer executedCount = isQueueRunning ? queueService.getGlobalTestsRun() : null;
            Integer scheduledCount = null;
            if (isQueueRunning && queueService.getLastRunRequest() != null)
            {
                final RunRequest lastReq = queueService.getLastRunRequest();
                if (lastReq.datasets != null)
                {
                    int totalRuns = 0;
                    final int defaultProfileCount = (lastReq.globalBrowserProfiles != null && !lastReq.globalBrowserProfiles.isEmpty())
                            ? lastReq.globalBrowserProfiles.size()
                            : 1;
                    for (final DatasetSelection sel : lastReq.datasets)
                    {
                        if (sel != null)
                        {
                            final int profileCount = (sel.browserProfiles != null && !sel.browserProfiles.isEmpty())
                                    ? sel.browserProfiles.size()
                                    : defaultProfileCount;
                            totalRuns += profileCount;
                        }
                    }
                    scheduledCount = totalRuns > 0 ? totalRuns : lastReq.datasets.size();
                }
                if (currentBatch == null || !AuraReportDataService.isRealBatch(currentBatch))
                {
                    currentBatch = AuraReportDataService.resolveEffectiveBatchNameFromMap(currentBatch, lastReq.tags);
                }
            }

            final String queueRunId = activeRunId;
            TestRunEntity activeEntity = null;
            TestRunEntity latestRun = null;
            if (runRepository != null)
            {
                if (queueRunId != null && !queueRunId.isBlank())
                {
                    activeEntity = runRepository.findByIdAndIsDeletedFalse(queueRunId).orElse(null);
                }
                List<TestRunEntity> inProgressRuns = Collections.emptyList();
                if (activeEntity == null)
                {
                    inProgressRuns = safeList(runRepository.findByStatusIgnoreCaseAndIsDeletedFalseOrderByStartTimeMsDesc(
                        "IN_PROGRESS", PageRequest.of(0, ACTIVE_IN_PROGRESS_QUERY_LIMIT)));
                    activeEntity = inProgressRuns.stream()
                        .filter(r -> dataService == null || dataService.isRunCurrentlyActiveOnDisk(r.getId()))
                        .findFirst()
                        .orElse(null);
                }
                List<TestRunEntity> recentRuns = Collections.emptyList();
                if (activeEntity == null)
                {
                    recentRuns = safeList(runRepository.findByIsDeletedFalseOrderByStartTimeMsDesc(
                        PageRequest.of(0, RECENT_RUNS_QUERY_LIMIT)));
                    if (dataService != null)
                    {
                        activeEntity = recentRuns.stream()
                            .filter(r -> !"CANCELLED".equalsIgnoreCase(r.getStatus()) && dataService.isRunCurrentlyActiveOnDisk(r.getId()))
                            .findFirst()
                            .orElse(null);
                    }
                }
                if (activeEntity == null && (isQueueRunning || dataService == null))
                {
                    activeEntity = inProgressRuns.stream().findFirst().orElse(null);
                }
                if (activeEntity == null && !running && !recentRuns.isEmpty())
                {
                    latestRun = recentRuns.get(0);
                }
            }
            else if (dataService != null)
            {
                final List<TestRunEntity> allRuns = safeList(dataService.getAllRuns());
                if (queueRunId != null && !queueRunId.isBlank())
                {
                    activeEntity = allRuns.stream()
                        .filter(r -> queueRunId.equals(r.getId()))
                        .findFirst()
                        .orElse(null);
                }
                if (activeEntity == null)
                {
                    activeEntity = allRuns.stream()
                        .filter(r -> "IN_PROGRESS".equalsIgnoreCase(r.getStatus())
                            && dataService.isRunCurrentlyActiveOnDisk(r.getId()))
                        .findFirst()
                        .orElse(null);
                }
                if (activeEntity == null)
                {
                    activeEntity = allRuns.stream()
                        .limit(RECENT_RUNS_QUERY_LIMIT)
                        .filter(r -> !"CANCELLED".equalsIgnoreCase(r.getStatus()) && dataService.isRunCurrentlyActiveOnDisk(r.getId()))
                        .findFirst()
                        .orElse(null);
                }
                if (activeEntity == null && isQueueRunning)
                {
                    activeEntity = allRuns.stream()
                        .filter(r -> "IN_PROGRESS".equalsIgnoreCase(r.getStatus()))
                        .findFirst()
                        .orElse(null);
                }
                if (activeEntity == null && !running && !allRuns.isEmpty())
                {
                    latestRun = allRuns.get(0);
                }
            }

            if (activeEntity != null && dataService != null)
            {
                dataService.populateRunTags(List.of(activeEntity));
            }
            else if (activeEntity == null && !running && latestRun != null && dataService != null)
            {
                dataService.populateRunTags(List.of(latestRun));
            }

            String progressText = "";
            int passedCount = 0;
            int failedCount = 0;
            int skippedCount = 0;
            int runningCount = 0;
            if (activeEntity != null)
            {
                if (activeRunId == null || activeRunId.isBlank())
                {
                    activeRunId = activeEntity.getId();
                }
                final boolean isCurrentRunStopped = queueService != null && queueService.isManuallyStopped()
                    && (stoppedRunId != null && !stoppedRunId.isBlank() && stoppedRunId.equals(activeEntity.getId()));
                running = !isCurrentRunStopped && (isQueueRunning
                    || (!"CANCELLED".equalsIgnoreCase(activeEntity.getStatus())
                        && (dataService == null || dataService.isRunCurrentlyActiveOnDisk(activeEntity.getId()))));
                if (currentBatch == null || !AuraReportDataService.isRealBatch(currentBatch))
                {
                    currentBatch = AuraReportDataService.resolveEffectiveBatchName(activeEntity.getBatchName(), activeEntity.getTags());
                    if ((currentBatch == null || !AuraReportDataService.isRealBatch(currentBatch)) && dataService != null)
                    {
                        currentBatch = AuraReportDataService.resolveEffectiveBatchNameFromMap(activeEntity.getBatchName(), dataService.getRunTagsMap(activeEntity.getId()));
                    }
                }

                runningCount = activeEntity.getRunningCountSafe();
                final int total = activeEntity.getTotalTestsSafe();
                final int entityExecuted = Math.max(0, total - runningCount);
                if (executedCount == null || entityExecuted > executedCount)
                {
                    executedCount = entityExecuted;
                }
                if (scheduledCount == null && total > 0)
                {
                    scheduledCount = total;
                }
                final int activePass = (activeEntity.getPassedCount() != null)
                    ? activeEntity.getPassedCount()
                    : (activeEntity.getPassedCleanCount() + activeEntity.getPassedHealedCountSafe() + activeEntity.getPassedAiCountSafe());
                final int activeFixed = (activeEntity.getSucceededFixedCount() != null)
                    ? activeEntity.getSucceededFixedCount()
                    : (activeEntity.getFixedCleanCount() + activeEntity.getFixedHealedCountSafe() + activeEntity.getFixedAiCountSafe());
                passedCount = activePass + activeFixed;
                final int activeFailKnown = activeEntity.getFailedKnownCount() != null ? activeEntity.getFailedKnownCount() : 0;
                final int activeFailUnknown = activeEntity.getFailedUnknownCount() != null ? activeEntity.getFailedUnknownCount() : 0;
                failedCount = activeFailKnown + activeFailUnknown;
                skippedCount = activeEntity.getIgnoredCount() != null ? activeEntity.getIgnoredCount() : 0;

                if (running)
                {
                    if (scheduledCount != null && scheduledCount > 0)
                    {
                        if (runningCount > 0)
                        {
                            progressText = executedCount + " of " + scheduledCount + " tests (" + runningCount + " running)";
                        }
                        else
                        {
                            progressText = executedCount + " of " + scheduledCount + " tests";
                        }
                    }
                    else if (runningCount > 0)
                    {
                        progressText = executedCount + " executed (" + runningCount + " running)";
                    }
                    else
                    {
                        progressText = executedCount + " executed";
                    }
                }
                else
                {
                    progressText = executedCount + " tests completed";
                }
            }
            else if (running)
            {
                if (executedCount == null)
                {
                    executedCount = 0;
                }
                if (scheduledCount != null && scheduledCount > 0)
                {
                    progressText = executedCount + " of " + scheduledCount + " tests";
                }
                else
                {
                    progressText = executedCount + " executed";
                }
            }
            else if (latestRun != null)
            {
                activeRunId = latestRun.getId();
                running = false;
                currentBatch = AuraReportDataService.resolveEffectiveBatchName(latestRun.getBatchName(), latestRun.getTags());
                if ((currentBatch == null || !AuraReportDataService.isRealBatch(currentBatch)) && dataService != null)
                {
                    currentBatch = AuraReportDataService.resolveEffectiveBatchNameFromMap(latestRun.getBatchName(), dataService.getRunTagsMap(latestRun.getId()));
                }
                executedCount = latestRun.getTotalTestsSafe();
                scheduledCount = latestRun.getTotalTestsSafe();
                final int latestPass = (latestRun.getPassedCount() != null)
                    ? latestRun.getPassedCount()
                    : (latestRun.getPassedCleanCount() + latestRun.getPassedHealedCountSafe() + latestRun.getPassedAiCountSafe());
                final int latestFixed = (latestRun.getSucceededFixedCount() != null)
                    ? latestRun.getSucceededFixedCount()
                    : (latestRun.getFixedCleanCount() + latestRun.getFixedHealedCountSafe() + latestRun.getFixedAiCountSafe());
                passedCount = latestPass + latestFixed;
                final int latestFailKnown = latestRun.getFailedKnownCount() != null ? latestRun.getFailedKnownCount() : 0;
                final int latestFailUnknown = latestRun.getFailedUnknownCount() != null ? latestRun.getFailedUnknownCount() : 0;
                failedCount = latestFailKnown + latestFailUnknown;
                skippedCount = latestRun.getIgnoredCount() != null ? latestRun.getIgnoredCount() : 0;
                runningCount = 0;
                progressText = executedCount + " tests completed";
            }

            final String effectiveBatch = (currentBatch != null && AuraReportDataService.isRealBatch(currentBatch)) ? currentBatch.trim() : "";
            if (activeRunId != null && !activeRunId.isEmpty())
            {
                model.addAttribute("activeRunId", activeRunId);
                model.addAttribute("activeBatchName", effectiveBatch);
                model.addAttribute("activeRunStatus", running ? "running" : "finished");
                model.addAttribute("activeRunReportUrl", "/run-report?runId=" + activeRunId);
                model.addAttribute("activeRunProgress", progressText);
                model.addAttribute("activeRunExecutedCount", executedCount);
                model.addAttribute("activeRunScheduledCount", scheduledCount);
                model.addAttribute("activeRunPassedCount", passedCount);
                model.addAttribute("activeRunFailedCount", failedCount);
                model.addAttribute("activeRunSkippedCount", skippedCount);
                model.addAttribute("activeRunRunningCount", running ? runningCount : 0);
                model.addAttribute("hasRunContext", true);
            }
            else
            {
                model.addAttribute("activeRunId", "");
                model.addAttribute("activeBatchName", "");
                model.addAttribute("activeRunStatus", "");
                model.addAttribute("activeRunReportUrl", "");
                model.addAttribute("activeRunProgress", "");
                model.addAttribute("activeRunExecutedCount", 0);
                model.addAttribute("activeRunScheduledCount", 0);
                model.addAttribute("activeRunPassedCount", 0);
                model.addAttribute("activeRunFailedCount", 0);
                model.addAttribute("activeRunSkippedCount", 0);
                model.addAttribute("activeRunRunningCount", 0);
                model.addAttribute("hasRunContext", false);
            }
            model.addAttribute("running", running);
            model.addAttribute("hasParseError", false);
            model.addAttribute("parseErrorMessage", "");
            model.addAttribute("editorMode", "visual");

            if (!"true".equalsIgnoreCase(hxRequest) && !model.containsAttribute("chatSessions"))
            {
                final List<ChatSessionDto> chatSessions = this.chatSessionService != null
                    ? this.chatSessionService.getSessions()
                    : Collections.emptyList();
                final String currentSessionId = chatSessions.isEmpty() ? "" : chatSessions.get(0).id;
                model.addAttribute("chatSessions", chatSessions);
                model.addAttribute("currentSessionId", currentSessionId);
                model.addAttribute("chatMessages", chatSessions.isEmpty() ? Collections.emptyList() : chatSessions.get(0).messages);
                model.addAttribute("pendingConfirmations",
                    (this.chatService != null && !currentSessionId.isEmpty())
                        ? this.chatService.getPendingConfirmations(currentSessionId)
                        : Collections.emptyList());
            }
        }
    }

    /**
     * Backward-compatible overload for {@link #addGlobalAttributes(String, HttpServletRequest, Model)}
     * without an {@link HttpServletRequest}.
     *
     * @param hxRequest optional HTMX request header value
     * @param model Spring MVC model
     */
    public void addGlobalAttributes(final String hxRequest, final Model model)
    {
        addGlobalAttributes(hxRequest, null, model);
    }

    /**
     * Backward-compatible overload for {@link #addGlobalAttributes(String, HttpServletRequest, Model)}
     * without HTMX request header or {@link HttpServletRequest}.
     *
     * @param model Spring MVC model
     */
    public void addGlobalAttributes(final Model model)
    {
        addGlobalAttributes(null, null, model);
    }

    private void populateCandidateFilterAttributes(final Model model)
    {
        final Set<String> bSet = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        final Set<String> lSet = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        final Set<String> eSet = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        final Set<String> aSet = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        final List<String> availableIdentityTags = new ArrayList<>();

        final Map<String, List<String>> allKnown = dataService != null ? dataService.getAllKnownTagMap() : null;
        final boolean hasKnownTagMap = allKnown != null && !allKnown.isEmpty();

        if (runRepository != null)
        {
            if (!hasKnownTagMap)
            {
                for (final String browsersCsv : safeList(runRepository.findDistinctBrowsersCsvByIsDeletedFalse()))
                {
                    Arrays.stream(browsersCsv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(bSet::add);
                }
                for (final String localesCsv : safeList(runRepository.findDistinctLocalesCsvByIsDeletedFalse()))
                {
                    Arrays.stream(localesCsv.split(","))
                        .map(String::trim)
                        .filter(AuraReportDataService::isRealLocale)
                        .forEach(lSet::add);
                }
                for (final String env : safeList(runRepository.findDistinctEnvironmentsByIsDeletedFalse()))
                {
                    if (AuraReportDataService.isRealEnvironment(env))
                    {
                        eSet.add(env.trim());
                    }
                }
            }
            for (final String areasCsv : safeList(runRepository.findDistinctAreasCsvByIsDeletedFalse()))
            {
                Arrays.stream(areasCsv.split(","))
                    .map(String::trim)
                    .filter(AuraReportDataService::isRealArea)
                    .map(AuraReportDataService::normalizeArea)
                    .forEach(aSet::add);
            }
        }
        if (allKnown != null)
        {
            bSet.addAll(safeList(allKnown.get("browser")));
            for (final String loc : safeList(allKnown.get("location")))
            {
                if (AuraReportDataService.isRealLocale(loc))
                {
                    lSet.add(loc.trim());
                }
            }
            for (final String env : safeList(allKnown.get("environment")))
            {
                if (AuraReportDataService.isRealEnvironment(env))
                {
                    eSet.add(env.trim());
                }
            }
            for (final String area : safeList(allKnown.get("area")))
            {
                if (AuraReportDataService.isRealArea(area))
                {
                    aSet.add(AuraReportDataService.normalizeArea(area));
                }
            }
        }
        if (bSet.isEmpty())
        {
            bSet.add("Chrome");
        }
        final List<String> candidateLocales = new ArrayList<>(lSet);
        final List<String> candidateEnvs = new ArrayList<>(eSet);
        final List<String> candidateAreas = new ArrayList<>();
        for (final String a : aSet)
        {
            if (AuraReportDataService.isRealArea(a))
            {
                candidateAreas.add(a);
            }
        }

        final Map<String, List<String>> rawCustomTags = (dataService != null)
            ? dataService.getCandidateCustomTags()
            : null;
        final Map<String, List<String>> candidateCustomTags = rawCustomTags != null
            ? rawCustomTags
            : Collections.emptyMap();

        if (dataService != null)
        {
            final List<String> rawKeys = new ArrayList<>(safeList(dataService.getAllTagKeys()));
            rawKeys.addAll(candidateCustomTags.keySet());
            for (final String key : rawKeys)
            {
                final String trimmedKey = (key != null) ? key.trim() : "";
                if (!trimmedKey.isBlank()
                    && !"batch".equalsIgnoreCase(trimmedKey) && !"batchname".equalsIgnoreCase(trimmedKey)
                    && !"browser".equalsIgnoreCase(trimmedKey)
                    && !"locale".equalsIgnoreCase(trimmedKey) && !"location".equalsIgnoreCase(trimmedKey)
                    && !"environment".equalsIgnoreCase(trimmedKey) && !"env".equalsIgnoreCase(trimmedKey)
                    && availableIdentityTags.stream().noneMatch(existing -> existing.equalsIgnoreCase(trimmedKey)))
                {
                    final String displayKey = (trimmedKey.length() > 1 && Character.isLowerCase(trimmedKey.charAt(0)))
                        ? Character.toUpperCase(trimmedKey.charAt(0)) + trimmedKey.substring(1)
                        : trimmedKey;
                    availableIdentityTags.add(displayKey);
                }
            }
        }
        availableIdentityTags.sort(String.CASE_INSENSITIVE_ORDER);

        model.addAttribute("candidateBrowsers", new ArrayList<>(bSet));
        model.addAttribute("candidateLocales", candidateLocales);
        model.addAttribute("candidateEnvs", candidateEnvs);
        model.addAttribute("candidateAreas", candidateAreas);
        model.addAttribute("availableIdentityTags", availableIdentityTags);
        model.addAttribute("candidateCustomTags", candidateCustomTags);
    }

    /**
     * Checks whether the matched Spring MVC handler produces a non-view response
     * ({@link RestController}, {@link ResponseBody}, {@link HttpEntity}, {@link ResponseBodyEmitter},
     * {@link StreamingResponseBody}, or a direct-response {@code void}/{@link Void} handler accepting
     * {@link ServletResponse}, {@link OutputStream}, or {@link Writer}).
     *
     * @param request current HTTP servlet request, or {@code null}
     * @return {@code true} if the handler writes directly without rendering a view template
     */
    public static boolean isNonViewRequest(final HttpServletRequest request)
    {
        if (request == null)
        {
            return false;
        }
        final Object handler = request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE);
        if (handler instanceof final HandlerMethod handlerMethod)
        {
            final Class<?> beanType = handlerMethod.getBeanType();
            final Class<?> returnType = handlerMethod.getMethod().getReturnType();
            return AnnotatedElementUtils.hasAnnotation(beanType, RestController.class)
                || AnnotatedElementUtils.hasAnnotation(beanType, ResponseBody.class)
                || AnnotatedElementUtils.hasAnnotation(handlerMethod.getMethod(), ResponseBody.class)
                || HttpEntity.class.isAssignableFrom(returnType)
                || ResponseBodyEmitter.class.isAssignableFrom(returnType)
                || StreamingResponseBody.class.isAssignableFrom(returnType)
                || isDirectResponseVoidHandler(handlerMethod, returnType);
        }
        return false;
    }

    private static boolean isDirectResponseVoidHandler(final HandlerMethod handlerMethod, final Class<?> returnType)
    {
        if (!void.class.equals(returnType) && !Void.class.equals(returnType))
        {
            return false;
        }
        for (final Class<?> paramType : handlerMethod.getMethod().getParameterTypes())
        {
            if (ServletResponse.class.isAssignableFrom(paramType)
                || OutputStream.class.isAssignableFrom(paramType)
                || Writer.class.isAssignableFrom(paramType))
            {
                return true;
            }
        }
        return false;
    }

    private static <T> List<T> safeList(final List<T> source)
    {
        if (source == null || source.isEmpty())
        {
            return Collections.emptyList();
        }
        return source.stream().filter(Objects::nonNull).toList();
    }
}
