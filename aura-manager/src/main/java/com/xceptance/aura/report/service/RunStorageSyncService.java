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
package com.xceptance.aura.report.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xceptance.aura.report.entity.TestBaseBugEntity;
import com.xceptance.aura.report.entity.TestBaseVariationEntity;
import com.xceptance.aura.report.entity.TestBatchEntity;
import com.xceptance.aura.report.entity.TestRunEntity;
import com.xceptance.aura.report.entity.TestRunTagEntity;
import com.xceptance.aura.report.repository.TestBaseBugRepository;
import com.xceptance.aura.report.repository.TestBaseVariationRepository;
import com.xceptance.aura.report.repository.TestBatchRepository;
import com.xceptance.aura.report.repository.TestRunRepository;
import com.xceptance.aura.report.repository.TestRunTagRepository;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.neodymium.util.TagUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service analyzing report directories in storage, generating run.json files containing test execution data,
 * and synchronizing database records on startup and upon user refresh.
 *
 * Format aligned with console-execution-1.json schema while retaining all features (bugs, comments, failure details).
 *
 * @author AI-generated: Gemini 3.8 Flash (High)
 * @author Xceptance GmbH 2026
 */
@Service
public class RunStorageSyncService
{
    private static final Logger LOG = LoggerFactory.getLogger(RunStorageSyncService.class);

    private final TestRunRepository runRepository;
    private final TestBatchRepository batchRepository;
    private final TestBaseVariationRepository variationRepository;
    private final TestBaseBugRepository bugRepository;
    private final TestRunTagRepository tagRepository;
    private final LocalRunJsonStorageService localRunJsonStorageService;
    private final ObjectMapper objectMapper;

    @Value("${aura.report.storage.runs.base-dir:storage/runs/}")
    private String baseDir;

    @Autowired
    public RunStorageSyncService(
        final TestRunRepository runRepository,
        final TestBatchRepository batchRepository,
        final TestBaseVariationRepository variationRepository,
        final TestBaseBugRepository bugRepository,
        final TestRunTagRepository tagRepository,
        final LocalRunJsonStorageService localRunJsonStorageService)
    {
        this.runRepository = runRepository;
        this.batchRepository = batchRepository;
        this.variationRepository = variationRepository;
        this.bugRepository = bugRepository;
        this.tagRepository = tagRepository;
        this.localRunJsonStorageService = localRunJsonStorageService;
        this.objectMapper = new ObjectMapper();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup()
    {
        LOG.info("Aura Report Manager startup: Analyzing storage directory '{}' for test executions...", baseDir);
        final int reconciledCount = reconcileOrphanedInProgressRunsOnStartup();
        final int importedCount = syncLocalRunStorage();
        LOG.info("Startup report analysis complete. Reconciled {} orphaned in-progress runs and synced {} run reports in database.",
            reconciledCount, importedCount);
    }

    /**
     * Reconciles database {@code IN_PROGRESS} test runs that were orphaned by a prior server shutdown or restart:
     * queue-triggered runs from a previous JVM instance are cancelled and cleaned up on disk, runs without any
     * execution JSON files on disk are marked {@code CANCELLED}, and stale non-active runs are finalized.
     *
     * @return number of orphaned runs reconciled
     */
    @Transactional
    public int reconcileOrphanedInProgressRunsOnStartup()
    {
        if (runRepository == null)
        {
            return 0;
        }
        int reconciledCount = 0;
        final List<TestRunEntity> allRuns = runRepository.findByIsDeletedFalseOrderByStartTimeMsDesc();
        for (final TestRunEntity run : allRuns)
        {
            if (run == null || !"IN_PROGRESS".equalsIgnoreCase(run.getStatus()))
            {
                continue;
            }
            final String runId = run.getId();
            if ("queue".equalsIgnoreCase(run.getTriggerSource()))
            {
                localRunJsonStorageService.cancelRunOnDisk(runId);
                run.setStatus("CANCELLED");
                run.setRunningCount(0);
                runRepository.save(run);
                reconciledCount++;
                LOG.info("Startup reconciliation: marked orphaned queue run '{}' as CANCELLED.", runId);
            }
            else if (!localRunJsonStorageService.hasExecutionJsonFilesOnDisk(runId))
            {
                run.setStatus("CANCELLED");
                run.setRunningCount(0);
                runRepository.save(run);
                reconciledCount++;
                LOG.info("Startup reconciliation: marked orphaned IN_PROGRESS run '{}' (no execution files on disk) as CANCELLED.", runId);
            }
            else if (!localRunJsonStorageService.isRunCurrentlyActiveOnDisk(runId))
            {
                if (importOrUpdateRunReport(runId))
                {
                    reconciledCount++;
                    LOG.info("Startup reconciliation: finalized stale IN_PROGRESS run '{}'.", runId);
                }
            }
        }
        return reconciledCount;
    }

    @Transactional
    public int syncLocalRunStorage()
    {
        final Path dir = Paths.get(baseDir);
        if (!Files.exists(dir) || !Files.isDirectory(dir))
        {
            LOG.info("Storage directory '{}' does not exist on disk. Skipping report storage sync.", baseDir);
            return 0;
        }

        int importedCount = 0;
        try (final Stream<Path> stream = Files.list(dir))
        {
            final List<Path> entries = stream.toList();

            for (final Path entry : entries)
            {
                if (Files.isDirectory(entry))
                {
                    final String runId = entry.getFileName().toString();
                    final Optional<TestRunEntity> existingRunOpt = runRepository.findById(runId);
                    if (localRunJsonStorageService.hasRunJsonFile(runId) && existingRunOpt.isPresent())
                    {
                        final TestRunEntity existingRun = existingRunOpt.get();
                        final boolean isDeleted = Boolean.TRUE.equals(existingRun.getIsDeleted());
                        final boolean isStale = localRunJsonStorageService.isRunJsonStale(runId);
                        final boolean isStillActive = "IN_PROGRESS".equalsIgnoreCase(existingRun.getStatus())
                            || (!"CANCELLED".equalsIgnoreCase(existingRun.getStatus()) && localRunJsonStorageService.isRunCurrentlyActiveOnDisk(runId));
                        if (!isDeleted && !isStale && !isStillActive && existingRun.getPassedHealedCount() != null && existingRun.getSucceededFixedHealedCount() != null
                            && existingRun.getFailedKnownHealedCount() != null && existingRun.getFailedUnknownHealedCount() != null)
                        {
                            LOG.debug("Skipping already initialized run report: runId={}", runId);
                            continue;
                        }
                    }
                    final boolean success = importOrUpdateRunReport(runId);
                    if (success)
                    {
                        importedCount++;
                    }
                }
            }
        }
        catch (final IOException e)
        {
            LOG.error("Error scanning storage directory {}: {}", baseDir, e.getMessage());
        }
        return importedCount;
    }

    @Transactional
    public boolean importOrUpdateRunReport(final String runId)
    {
        try
        {
            final Optional<TestRunEntity> preExistingOpt = runRepository != null ? runRepository.findById(runId) : Optional.empty();
            final boolean isPreCancelled = preExistingOpt.map(r -> "CANCELLED".equalsIgnoreCase(r.getStatus())).orElse(false);

            final File runDirFile = localRunJsonStorageService.getRunDir(runId).toFile();
            if (runDirFile.exists() && runDirFile.isDirectory())
            {
                if (isPreCancelled)
                {
                    localRunJsonStorageService.buildRunJsonContent(runDirFile, runId, true, false, true);
                }
                else
                {
                    localRunJsonStorageService.buildRunJsonContent(runDirFile, runId, true);
                }
            }

            final Optional<String> fullJsonOpt = localRunJsonStorageService.readRunJson(runId);
            if (fullJsonOpt.isEmpty())
            {
                LOG.debug("No valid run JSON found for runId '{}'. Skipping import.", runId);
                return false;
            }

            final JsonNode root = objectMapper.readTree(fullJsonOpt.get());

            final File runDir = new File(baseDir, runId);
            final LocalRunJsonStorageService.BatchInfo batchInfo = localRunJsonStorageService.resolveOrCreateBatchJson(runDir, null);

            final String batchName = root.path("batchName").asText(batchInfo.name);
            final String env = root.path("environment").asText(batchInfo.environment);
            final String batchDesc = batchInfo.description;
            final String trigger = root.path("trigger").asText(root.path("triggerSource").asText("Unknown"));

            final JsonNode summaryNode = root.path("summary");
            final int totalTests = summaryNode.path("total").asInt(0);
            final int pass = summaryNode.path("pass").asInt(0);
            final int fixed = summaryNode.path("fixed").asInt(0);
            final int known = summaryNode.path("known").asInt(0);
            final int unknown = summaryNode.path("unknown").asInt(0);
            final int ignored = summaryNode.path("ignored").asInt(0);
            final int passHealed = summaryNode.path("passHealed").asInt(summaryNode.path("passedHealed").asInt(0));
            final int fixedHealed = summaryNode.path("fixedHealed").asInt(summaryNode.path("succeededFixedHealed").asInt(0));
            final int knownHealed = summaryNode.path("knownHealed").asInt(summaryNode.path("failedKnownHealed").asInt(0));
            final int unknownHealed = summaryNode.path("unknownHealed").asInt(summaryNode.path("failedUnknownHealed").asInt(0));
            final int passAi = summaryNode.path("passAi").asInt(summaryNode.path("passedAi").asInt(0));
            final int fixedAi = summaryNode.path("fixedAi").asInt(summaryNode.path("succeededFixedAi").asInt(0));
            final int knownAi = summaryNode.path("knownAi").asInt(summaryNode.path("failedKnownAi").asInt(0));
            final int unknownAi = summaryNode.path("unknownAi").asInt(summaryNode.path("failedUnknownAi").asInt(0));
            final double passRate = summaryNode.path("passRate").asDouble(totalTests > 0 ? (double) (pass + fixed) / totalTests * 100.0 : 0.0);

            int sumLlmCalls = summaryNode.path("totalLlmCalls").asInt(0);
            long sumLlmTokens = summaryNode.path("totalLlmTokens").asLong(0L);
            double sumLlmCost = summaryNode.path("totalLlmCost").asDouble(0.0);

            if (sumLlmCalls == 0 && sumLlmTokens == 0L && sumLlmCost == 0.0)
            {
                final JsonNode execMetricsNode = root.path("executionMetrics");
                if (execMetricsNode.isObject())
                {
                    for (final JsonNode mNode : execMetricsNode)
                    {
                        sumLlmCalls += mNode.path("llmCallsCount").asInt(0);
                        sumLlmTokens += mNode.path("llmTotalTokens").asLong(0L);
                        sumLlmCost += mNode.path("llmCost").asDouble(0.0);
                    }
                }
            }

            final JsonNode execMetricsNode = root.path("executionMetrics");

            final List<JsonNode> execList = new ArrayList<>();
            if (execMetricsNode.isObject() && !execMetricsNode.isEmpty())
            {
                execMetricsNode.elements().forEachRemaining(execList::add);
            }
            else if (root.path("executions").isArray())
            {
                root.path("executions").elements().forEachRemaining(execList::add);
            }

            final Set<String> locSet = new LinkedHashSet<>();
            final JsonNode localesArr = root.path("locales");
            if (localesArr.isArray())
            {
                for (final JsonNode l : localesArr)
                {
                    final String val = l.asText().trim();
                    if (!val.isEmpty())
                    {
                        locSet.add(AuraReportDataService.normalizeLocation(val));
                    }
                }
            }
            if (!execList.isEmpty())
            {
                for (final JsonNode mNode : execList)
                {
                    final String loc = extractLocationFromNode(mNode);
                    if (!loc.isEmpty())
                    {
                        locSet.add(AuraReportDataService.normalizeLocation(loc));
                    }
                    if (mNode.has("tags") && mNode.path("tags").isObject())
                    {
                        final JsonNode locTag = mNode.path("tags").has("locale") ? mNode.path("tags").path("locale") : mNode.path("tags").path("location");
                        if (locTag.isArray())
                        {
                            for (final JsonNode el : locTag)
                            {
                                final String val = el.asText().trim();
                                if (!val.isEmpty())
                                {
                                    locSet.add(AuraReportDataService.normalizeLocation(val));
                                }
                            }
                        }
                    }
                }
            }
            if (locSet.isEmpty())
            {
                locSet.add("Default");
            }
            final String localesCsv = String.join(",", locSet);

            final Set<String> bSet = new LinkedHashSet<>();
            final JsonNode browsersArr = root.path("browsers");
            if (browsersArr.isArray())
            {
                for (final JsonNode b : browsersArr)
                {
                    final String val = b.asText().trim();
                    if (!val.isEmpty() && !"Unknown".equalsIgnoreCase(val))
                    {
                        bSet.add(AuraReportDataService.normalizeBrowser(val));
                    }
                }
            }
            if (!execList.isEmpty())
            {
                for (final JsonNode mNode : execList)
                {
                    String br = mNode.path("browser").asText("").trim();
                    if (br.isEmpty() || "Chrome".equalsIgnoreCase(br) || "Unknown".equalsIgnoreCase(br))
                    {
                        final String mId = mNode.path("id").asText("");
                        final String extracted = AuraReportDataService.extractBrowserFromIdOrKey(mId);
                        if (extracted != null && !extracted.isBlank())
                        {
                            br = extracted;
                        }
                    }
                    if (!br.isEmpty() && !"Unknown".equalsIgnoreCase(br))
                    {
                        bSet.add(AuraReportDataService.normalizeBrowser(br));
                    }
                }
            }
            if (bSet.size() > 1 && bSet.contains("Chrome") && bSet.stream().anyMatch(s -> s.startsWith("Chrome_")))
            {
                bSet.remove("Chrome");
            }
            if (bSet.isEmpty())
            {
                bSet.add("Chrome_1920x1080");
            }
            final String browsersCsv = String.join(",", bSet);

            final Set<String> aSet = new LinkedHashSet<>();
            if (!execList.isEmpty())
            {
                for (final JsonNode mNode : execList)
                {
                    final String area = mNode.has("areaName") && !mNode.path("areaName").asText().trim().isEmpty()
                        ? mNode.path("areaName").asText().trim()
                        : (mNode.has("area") && !mNode.path("area").asText().trim().isEmpty()
                            ? mNode.path("area").asText().trim()
                            : mNode.path("testArea").asText("").trim());
                    if (!area.isEmpty())
                    {
                        aSet.add(AuraReportDataService.normalizeArea(area));
                    }
                }
            }
            if (aSet.isEmpty())
            {
                aSet.add("Default");
            }
            final String areasCsv = String.join(",", aSet);

            Long minStartTimeMs = null;
            Long maxStartTimeMs = null;
            String earliestStartTimeStr = null;
            long durationOfLatestExecMs = 0L;

            for (final JsonNode exec : execList)
            {
                final Long execStartMs = parseStartTimeMs(exec);
                final long execDurationMs = exec.hasNonNull("duration") ? exec.path("duration").asLong(0L) : exec.path("durationMs").asLong(0L);

                String st = exec.path("startTime").asText("").trim();
                if (st.isEmpty() && exec.has("timestamp"))
                {
                    st = exec.path("timestamp").asText("").trim();
                }

                if (execStartMs != null && execStartMs > 0L)
                {
                    if (minStartTimeMs == null || execStartMs < minStartTimeMs)
                    {
                        minStartTimeMs = execStartMs;
                        earliestStartTimeStr = !st.isEmpty() ? st : null;
                    }
                    if (maxStartTimeMs == null || execStartMs >= maxStartTimeMs)
                    {
                        maxStartTimeMs = execStartMs;
                        durationOfLatestExecMs = execDurationMs;
                    }
                }
                else if (!st.isEmpty())
                {
                    if (earliestStartTimeStr == null || st.compareTo(earliestStartTimeStr) < 0)
                    {
                        earliestStartTimeStr = st;
                    }
                }
            }

            String timestampVal = null;
            if (earliestStartTimeStr != null && !earliestStartTimeStr.isBlank())
            {
                timestampVal = earliestStartTimeStr;
            }
            else if (minStartTimeMs != null && minStartTimeMs > 0L)
            {
                final LocalDateTime ldt = LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(minStartTimeMs),
                    ZoneId.systemDefault()
                );
                timestampVal = ldt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            }
            else
            {
                timestampVal = root.path("timestamp").asText(root.path("startTime").asText("")).trim();
            }
            if (timestampVal == null || timestampVal.isBlank())
            {
                timestampVal = "Recently";
            }
            final String timestamp = timestampVal;

            final String runEnv = env != null ? env : "ALL";
            final String runBatch = batchName != null ? batchName : "ALL";

            final Map<String, Long> runStartTimes = runRepository.findByIsDeletedFalseOrderByStartTimeMsDesc().stream()
                .collect(Collectors.toMap(
                    TestRunEntity::getId,
                    r -> r.getStartTimeMs() != null ? r.getStartTimeMs() : 0L,
                    (a, b) -> a
                ));

            final List<TestBaseBugEntity> allRunBugs = bugRepository.findByBatchNameInAndEnvironmentIn(List.of(runBatch, "ALL"), List.of(runEnv, "ALL"));

            final Map<String, List<TestBaseBugEntity>> dbBugsByVarId = allRunBugs.stream()
                .filter(b -> (b.getLinkedRunId() == null || AuraReportDataService.isRunAtOrAfter(runId, b.getLinkedRunId(), runStartTimes))
                          && (b.getRemovedRunId() == null || !AuraReportDataService.isRunAtOrAfter(runId, b.getRemovedRunId(), runStartTimes)))
                .collect(Collectors.groupingBy(TestBaseBugEntity::getVariationId));

            final Map<String, Set<String>> removedBugsByVarId = allRunBugs.stream()
                .filter(b -> b.getRemovedRunId() != null && AuraReportDataService.isRunAtOrAfter(runId, b.getRemovedRunId(), runStartTimes))
                .collect(Collectors.groupingBy(
                    TestBaseBugEntity::getVariationId,
                    Collectors.mapping(b -> AuraReportDataService.normalizeTicket(b.getBugTicket()), Collectors.toSet())
                ));

            int calcPass = 0;
            int calcFixed = 0;
            int calcKnown = 0;
            int calcUnknown = 0;
            int calcRunning = 0;
            int calcIgnored = 0;
            int calcPassHealed = 0;
            int calcFixedHealed = 0;
            int calcKnownHealed = 0;
            int calcUnknownHealed = 0;
            int calcPassAi = 0;
            int calcFixedAi = 0;
            int calcKnownAi = 0;
            int calcUnknownAi = 0;
            int calcPlaybook = 0;

            long sumDurationMs = 0L;
            final boolean isRunActive = !isPreCancelled && localRunJsonStorageService.isRunCurrentlyActiveOnDisk(runId);

            if (!execList.isEmpty())
            {
                for (final JsonNode exec : execList)
                {
                    final long execDurationMs = exec.hasNonNull("duration") ? exec.path("duration").asLong(0L) : exec.path("durationMs").asLong(0L);
                    sumDurationMs += execDurationMs;
                    final String execId = exec.path("id").asText("");
                    final String testClass = exec.path("testClass").asText("UnknownClass");
                    final String testMethod = LocalRunJsonStorageService.extractTestMethod(exec);
                    String rawTitle = exec.path("title").asText("").trim();
                    if (rawTitle.isEmpty())
                    {
                        rawTitle = exec.path("datasetId").asText("").trim();
                    }
                    if (rawTitle.isEmpty())
                    {
                        rawTitle = exec.path("testId").asText("").trim();
                    }
                    final String dataSet = !rawTitle.isEmpty() ? rawTitle : "Default";
                    final String rawLoc = extractLocationFromNode(exec);
                    final String location = AuraReportDataService.normalizeLocation(!rawLoc.isEmpty() ? rawLoc : "Default");
                    String rawBrowser = exec.path("browser").asText("").trim();
                    if (rawBrowser.isEmpty() || "Chrome".equalsIgnoreCase(rawBrowser) || "Unknown".equalsIgnoreCase(rawBrowser))
                    {
                        final String extracted = AuraReportDataService.extractBrowserFromIdOrKey(execId);
                        if (extracted != null && !extracted.isBlank())
                        {
                            rawBrowser = extracted;
                        }
                    }
                    final String browser = AuraReportDataService.normalizeBrowser(!rawBrowser.isEmpty() ? rawBrowser : "Chrome");
                    final String rawStatus = exec.path("status").asText("").trim();

                    final boolean isHealed = (exec.has("healed") && exec.path("healed").asBoolean(false))
                                          || (exec.has("healedStepsCount") && exec.path("healedStepsCount").asInt(0) > 0)
                                          || "healed".equalsIgnoreCase(rawStatus);

                    final String execMode = exec.path("executionMode").asText(exec.path("mode").asText("")).trim();
                    final int llmCalls = exec.path("llmCallsCount").asInt(exec.path("llmCalls").asInt(0));
                    final boolean isAi = !isHealed
                                      && ("AI".equalsIgnoreCase(execMode)
                                          || "LLM_RECORDING".equalsIgnoreCase(execMode)
                                          || "LLM_ONLY".equalsIgnoreCase(execMode)
                                          || "FORCE_RECORDING".equalsIgnoreCase(execMode)
                                          || llmCalls > 0);

                    final String varId = generateVariationId(testClass, testMethod, dataSet, location, browser);
                    final String varIdNoMethod = generateVariationId(testClass, null, dataSet, location, browser);
                    final List<TestBaseBugEntity> candidateActiveBugs = new ArrayList<>(dbBugsByVarId.getOrDefault(varId, List.of()));
                    for (final TestBaseBugEntity b : dbBugsByVarId.getOrDefault(varIdNoMethod, List.of()))
                    {
                        if (!candidateActiveBugs.contains(b))
                        {
                            candidateActiveBugs.add(b);
                        }
                    }

                    final Set<String> removedTickets = new HashSet<>(removedBugsByVarId.getOrDefault(varId, Set.of()));
                    removedTickets.addAll(removedBugsByVarId.getOrDefault(varIdNoMethod, Set.of()));

                    final Map<String, List<String>> execTags = exec.has("tags")
                        ? TagUtils.parseTags(exec.path("tags"))
                        : Collections.emptyMap();
                    final List<String> execJunitTags = new ArrayList<>();
                    if (exec.has("junitTags") && exec.path("junitTags").isArray())
                    {
                        for (final JsonNode jt : exec.path("junitTags"))
                        {
                            if (!jt.asText().isBlank())
                            {
                                execJunitTags.add(jt.asText().trim());
                            }
                        }
                    }

                    final List<TestBaseBugEntity> matchedBugs = new ArrayList<>();
                    final Set<String> matchedNormTickets = new HashSet<>();
                    for (final TestBaseBugEntity b : candidateActiveBugs)
                    {
                        if (TagUtils.matchesTagCriteria(execTags, execJunitTags, browser, location, b.getTagCriteria()))
                        {
                            matchedBugs.add(b);
                            matchedNormTickets.add(AuraReportDataService.normalizeTicket(b.getBugTicket()));
                        }
                    }

                    final Set<String> mismatchedTickets = new HashSet<>();
                    for (final TestBaseBugEntity b : candidateActiveBugs)
                    {
                        final String norm = AuraReportDataService.normalizeTicket(b.getBugTicket());
                        if (!matchedNormTickets.contains(norm))
                        {
                            mismatchedTickets.add(norm);
                        }
                    }

                    final Set<String> combinedBugs = new LinkedHashSet<>();
                    if (exec.has("bugs") && exec.path("bugs").isArray())
                    {
                        for (final JsonNode bugNode : exec.path("bugs"))
                        {
                            final String rawB = AuraReportDataService.extractTicket(bugNode);
                            final String normB = AuraReportDataService.normalizeTicket(rawB);
                            if (!rawB.isEmpty() && !removedTickets.contains(normB) && !mismatchedTickets.contains(normB))
                            {
                                combinedBugs.add(rawB);
                            }
                        }
                    }
                    for (final TestBaseBugEntity b : matchedBugs)
                    {
                        combinedBugs.add(b.getBugTicket());
                    }

                    final List<String> bugList = new ArrayList<>(combinedBugs);
                    final boolean hasBugs = !bugList.isEmpty();
                    final String bugsStr = hasBugs ? String.join(";", bugList) : "";

                    final String failureText = AuraReportDataService.extractFailureText(exec);
                    final int failedSteps = LocalRunJsonStorageService.extractStepsFailed(exec);
                    final int totalSteps = exec.has("totalStepsCount") ? exec.path("totalStepsCount").asInt(0) : 0;
                    final String effectiveStatus = AuraReportDataService.computeEffectiveStatus(rawStatus, totalSteps, failedSteps, hasBugs, failureText, isRunActive);

                    if ("failed-known".equals(effectiveStatus))
                    {
                        calcKnown++;
                        if (isHealed)
                        {
                            calcKnownHealed++;
                        }
                        else if (isAi)
                        {
                            calcKnownAi++;
                        }
                    }
                    else if ("failed-unknown".equals(effectiveStatus))
                    {
                        calcUnknown++;
                        if (isHealed)
                        {
                            calcUnknownHealed++;
                        }
                        else if (isAi)
                        {
                            calcUnknownAi++;
                        }
                    }
                    else if ("succeeded-fixed".equals(effectiveStatus))
                    {
                        calcFixed++;
                        if (isHealed)
                        {
                            calcFixedHealed++;
                        }
                        else if (isAi)
                        {
                            calcFixedAi++;
                        }
                    }
                    else if ("passed-clean".equals(effectiveStatus))
                    {
                        calcPass++;
                        if (isHealed)
                        {
                            calcPassHealed++;
                        }
                        else if (isAi)
                        {
                            calcPassAi++;
                        }
                    }
                    else if ("ignored".equals(effectiveStatus))
                    {
                        calcIgnored++;
                    }
                    else if ("running".equals(effectiveStatus))
                    {
                        calcRunning++;
                    }
                    else
                    {
                        calcUnknown++;
                        if (isHealed)
                        {
                            calcUnknownHealed++;
                        }
                        else if (isAi)
                        {
                            calcUnknownAi++;
                        }
                    }

                    if (testMethod != null && !testMethod.isBlank())
                    {
                        final Optional<TestBaseVariationEntity> varOpt = variationRepository.findById(varId);
                        final TestBaseVariationEntity varEntity;
                        if (varOpt.isPresent())
                        {
                            varEntity = varOpt.get();
                            if (dataSet != null && !dataSet.isBlank() && ("Default".equals(varEntity.getDataSetLabel()) || varEntity.getDataSetLabel() == null || varEntity.getDataSetLabel().isBlank()))
                            {
                                varEntity.setDataSetLabel(dataSet);
                            }
                            if (varEntity.getTestMethodName() == null || varEntity.getTestMethodName().isBlank())
                            {
                                varEntity.setTestMethodName(testMethod);
                            }
                        }
                        else
                        {
                            final String areaTag = (exec.has("areaName") && !exec.path("areaName").asText("").isBlank())
                                ? exec.path("areaName").asText("")
                                : "@General";
                            varEntity = new TestBaseVariationEntity(varId, testClass, testMethod, dataSet, areaTag, location, browser);
                        }
                        if (exec.has("subArea") && !exec.path("subArea").asText("").isBlank())
                        {
                            varEntity.setSubAreaTag(exec.path("subArea").asText(""));
                        }

                        final String calculatedMode;
                        if (isHealed)
                        {
                            calculatedMode = "HEALED";
                        }
                        else if (isAi)
                        {
                            calculatedMode = "AI";
                        }
                        else if ("PLAYBOOK".equalsIgnoreCase(execMode) || "REPLAY_STRICT".equalsIgnoreCase(execMode) || "REPLAY_WITH_HEALING".equalsIgnoreCase(execMode) || testClass.contains("_yaml_") || testClass.contains("_yml_"))
                        {
                            calculatedMode = "PLAYBOOK";
                        }
                        else
                        {
                            calculatedMode = "JAVA";
                        }

                        if ("PLAYBOOK".equalsIgnoreCase(calculatedMode) && !isHealed)
                        {
                            calcPlaybook++;
                        }

                        final Long runTimeMs = (minStartTimeMs != null && minStartTimeMs > 0L) ? minStartTimeMs : System.currentTimeMillis();
                        final Long currentVarTime = varEntity.getLastExecutedAt();
                        if (currentVarTime == null || runTimeMs >= currentVarTime)
                        {
                            varEntity.setLastExecutedAt(runTimeMs);
                            varEntity.setLastStatus("healed".equalsIgnoreCase(effectiveStatus) ? "passed-clean" : effectiveStatus);
                            varEntity.setHealed(isHealed);
                            varEntity.setExecutionMode(calculatedMode);
                        }
                        varEntity.setTotalExecutionsCount((varEntity.getTotalExecutionsCount() != null ? varEntity.getTotalExecutionsCount() : 0) + 1);

                        variationRepository.save(varEntity);
                    }
                }
            }

            final Optional<TestRunEntity> existingRunOpt = runRepository.findById(runId);
            final TestRunEntity runEntity;
            final Long initialStartMs = minStartTimeMs != null ? minStartTimeMs : parseTimestampToMs(timestamp);
            final boolean isDiskCancelled = "CANCELLED".equalsIgnoreCase(root.path("status").asText(""));
            final boolean isStillActive = !isPreCancelled && !isDiskCancelled && localRunJsonStorageService.isRunCurrentlyActiveOnDisk(runId);
            final String runStatus = (isPreCancelled || isDiskCancelled)
                ? "CANCELLED"
                : ((isStillActive || calcRunning > 0) ? "IN_PROGRESS" : "COMPLETED");

            if (existingRunOpt.isPresent())
            {
                runEntity = existingRunOpt.get();
                runEntity.setBatchName(batchName);
                runEntity.setEnvironment(env);
                if (trigger != null && !trigger.isBlank() && !"Unknown".equalsIgnoreCase(trigger))
                {
                    runEntity.setTriggerSource(trigger);
                }
                else if (runEntity.getTriggerSource() == null || runEntity.getTriggerSource().isBlank())
                {
                    runEntity.setTriggerSource(trigger);
                }
                runEntity.setTimestampLabel(timestamp);
                if (!"CANCELLED".equalsIgnoreCase(runEntity.getStatus()))
                {
                    runEntity.setStatus(runStatus);
                }
                if (minStartTimeMs != null)
                {
                    runEntity.setStartTimeMs(minStartTimeMs);
                }
            }
            else
            {
                runEntity = new TestRunEntity(
                    runId,
                    batchName,
                    runStatus,
                    trigger,
                    env,
                    localesCsv,
                    browsersCsv,
                    timestamp,
                    initialStartMs != null && initialStartMs > 0L ? initialStartMs : System.currentTimeMillis()
                );
            }

            final boolean hasExecCounts = !execList.isEmpty();
            final int finalTotal = hasExecCounts ? execList.size() : totalTests;
            final int finalPass = hasExecCounts ? calcPass : pass;
            final int finalFixed = hasExecCounts ? calcFixed : fixed;
            final int finalKnown = hasExecCounts ? calcKnown : known;
            final int finalUnknown = hasExecCounts ? calcUnknown : unknown;
            final int finalRunning = hasExecCounts ? calcRunning : summaryNode.path("running").asInt(0);
            final int finalIgnored = hasExecCounts ? calcIgnored : ignored;
            final int finalPassHealed = hasExecCounts ? calcPassHealed : passHealed;
            final int finalFixedHealed = hasExecCounts ? calcFixedHealed : fixedHealed;
            final int finalKnownHealed = hasExecCounts ? calcKnownHealed : knownHealed;
            final int finalUnknownHealed = hasExecCounts ? calcUnknownHealed : unknownHealed;
            final int finalPassAi = hasExecCounts ? calcPassAi : passAi;
            final int finalFixedAi = hasExecCounts ? calcFixedAi : fixedAi;
            final int finalKnownAi = hasExecCounts ? calcKnownAi : knownAi;
            final int finalUnknownAi = hasExecCounts ? calcUnknownAi : unknownAi;
            final int finalPlaybook = hasExecCounts ? calcPlaybook : 0;
            final double finalPassRate = finalTotal > 0 ? (double) Math.round((double)(finalPass + finalFixed) / finalTotal * 100.0) : passRate;

            final long calculatedRunDurationMs;
            if (minStartTimeMs != null && maxStartTimeMs != null && maxStartTimeMs >= minStartTimeMs)
            {
                calculatedRunDurationMs = (maxStartTimeMs - minStartTimeMs) + durationOfLatestExecMs;
            }
            else
            {
                calculatedRunDurationMs = sumDurationMs;
            }

            if (minStartTimeMs != null)
            {
                runEntity.setStartTimeMs(minStartTimeMs);
                runEntity.setEndTimeMs(maxStartTimeMs != null ? maxStartTimeMs + durationOfLatestExecMs : minStartTimeMs + calculatedRunDurationMs);
            }
            runEntity.setDurationMs(calculatedRunDurationMs);
            runEntity.setFormattedDuration(formatDurationMs(calculatedRunDurationMs));

            runEntity.setLocalesCsv(localesCsv);
            runEntity.setBrowsersCsv(browsersCsv);
            runEntity.setAreasCsv(areasCsv);
            runEntity.setTotalTests(finalTotal);
            runEntity.setPassedCount(finalPass);
            runEntity.setSucceededFixedCount(finalFixed);
            runEntity.setFailedKnownCount(finalKnown);
            runEntity.setFailedUnknownCount(finalUnknown);
            runEntity.setRunningCount(finalRunning);
            runEntity.setIgnoredCount(finalIgnored);
            runEntity.setPassedHealedCount(finalPassHealed);
            runEntity.setSucceededFixedHealedCount(finalFixedHealed);
            runEntity.setFailedKnownHealedCount(finalKnownHealed);
            runEntity.setFailedUnknownHealedCount(finalUnknownHealed);
            runEntity.setPassedAiCount(finalPassAi);
            runEntity.setSucceededFixedAiCount(finalFixedAi);
            runEntity.setFailedKnownAiCount(finalKnownAi);
            runEntity.setFailedUnknownAiCount(finalUnknownAi);
            runEntity.setPlaybookCount(finalPlaybook);
            runEntity.setPassRate(finalPassRate);
            runEntity.setTotalLlmCalls(sumLlmCalls);
            runEntity.setTotalLlmTokens(sumLlmTokens);
            runEntity.setTotalLlmCost(Math.ceil(sumLlmCost * 1000000.0) / 1000000.0);
            runEntity.setAttachmentsSyncedToS3(true);
            runEntity.setIsDeleted(false);

            runRepository.save(runEntity);

            final Optional<TestBatchEntity> batchOpt = batchRepository.findById(batchName);
            if (batchOpt.isPresent())
            {
                final TestBatchEntity b = batchOpt.get();
                b.setLatestRunId(runId);
                b.setEnvironment(env);
                b.setLocalesCsv(localesCsv);
                b.setBrowsersCsv(browsersCsv);
                if (batchDesc != null && !batchDesc.isEmpty())
                {
                    b.setDescription(batchDesc);
                }
                batchRepository.save(b);
            }
            else
            {
                batchRepository.save(new TestBatchEntity(
                    batchName,
                    env,
                    batchDesc != null && !batchDesc.isEmpty() ? batchDesc : "",
                    localesCsv,
                    browsersCsv,
                    runId
                ));
            }

            final List<TestRunTagEntity> tagEntities = new ArrayList<>();
            final Set<String> seenTagPairs = new HashSet<>();
            final Consumer<TestRunTagEntity> addTagSafe = t -> {
                if (t.getTagValue() == null || t.getTagValue().isBlank())
                {
                    return;
                }
                String trimmedVal = t.getTagValue().trim();
                if ("Default".equalsIgnoreCase(trimmedVal) || "Unknown".equalsIgnoreCase(trimmedVal))
                {
                    return;
                }
                if (t.getTagKey() != null && "area".equalsIgnoreCase(t.getTagKey().trim()))
                {
                    while (trimmedVal.startsWith("@"))
                    {
                        trimmedVal = trimmedVal.substring(1).trim();
                    }
                    t.setTagValue(trimmedVal);
                }
                if (trimmedVal.isEmpty() || "Default".equalsIgnoreCase(trimmedVal) || "Unknown".equalsIgnoreCase(trimmedVal))
                {
                    return;
                }
                final String composite = t.getTagKey().toLowerCase() + "::" + trimmedVal.toLowerCase();
                if (seenTagPairs.add(composite))
                {
                    tagEntities.add(t);
                }
            };

            // 1. Process root-level tags in run.json
            final JsonNode tagsNode = root.path("tags");
            if (tagsNode.isObject() && !tagsNode.isEmpty())
            {
                tagsNode.fields().forEachRemaining(entry -> {
                    final String tagKey = entry.getKey().trim();
                    final JsonNode valNode = entry.getValue();
                    if (valNode.isArray())
                    {
                        for (final JsonNode item : valNode)
                        {
                            final String tagVal = item.asText("").trim();
                            if (!tagKey.isEmpty() && !tagVal.isEmpty())
                            {
                                addTagSafe.accept(new TestRunTagEntity(runId, tagKey, tagVal));
                            }
                        }
                    }
                    else
                    {
                        final String tagVal = valNode.asText("").trim();
                        if (!tagKey.isEmpty() && !tagVal.isEmpty())
                        {
                            addTagSafe.accept(new TestRunTagEntity(runId, tagKey, tagVal));
                        }
                    }
                });
            }

            // 2. Process execution variation tags
            if (!execList.isEmpty())
            {
                for (final JsonNode mNode : execList)
                {
                    final JsonNode mTagsNode = mNode.path("tags");
                    if (mTagsNode.isObject() && !mTagsNode.isEmpty())
                    {
                        mTagsNode.fields().forEachRemaining(entry -> {
                            final String tagKey = entry.getKey().trim();
                            final JsonNode valNode = entry.getValue();
                            if (valNode.isArray())
                            {
                                for (final JsonNode item : valNode)
                                {
                                    final String tagVal = item.asText("").trim();
                                    if (!tagKey.isEmpty() && !tagVal.isEmpty())
                                    {
                                        addTagSafe.accept(new TestRunTagEntity(runId, tagKey, tagVal));
                                    }
                                }
                            }
                            else
                            {
                                final String tagVal = valNode.asText("").trim();
                                if (!tagKey.isEmpty() && !tagVal.isEmpty())
                                {
                                    addTagSafe.accept(new TestRunTagEntity(runId, tagKey, tagVal));
                                }
                            }
                        });
                    }
                }
            }

            // 3. Fallback standard Suite, Environment, Browser tags if present
            if (batchName != null && !batchName.isBlank()
                && !"Default".equalsIgnoreCase(batchName)
                && !"Unknown".equalsIgnoreCase(batchName)
                && !"Queue".equalsIgnoreCase(batchName))
            {
                addTagSafe.accept(new TestRunTagEntity(runId, "Suite", batchName.trim()));
            }
            if (AuraReportDataService.isRealEnvironment(env))
            {
                addTagSafe.accept(new TestRunTagEntity(runId, "Environment", env.trim()));
            }
            for (final String br : bSet)
            {
                if (!br.isBlank() && !"Unknown".equalsIgnoreCase(br))
                {
                    addTagSafe.accept(new TestRunTagEntity(runId, "Browser", br.trim()));
                }
            }
            for (final String loc : locSet)
            {
                if (!loc.isBlank() && !"Unknown".equalsIgnoreCase(loc) && !"Default".equalsIgnoreCase(loc))
                {
                    addTagSafe.accept(new TestRunTagEntity(runId, "Locale", loc.trim()));
                }
            }
            for (final String area : aSet)
            {
                if (AuraReportDataService.isRealArea(area))
                {
                    String cleanArea = area.trim();
                    while (cleanArea.startsWith("@"))
                    {
                        cleanArea = cleanArea.substring(1).trim();
                    }
                    addTagSafe.accept(new TestRunTagEntity(runId, "Area", cleanArea));
                }
            }
            tagRepository.deleteByRunId(runId);
            if (!tagEntities.isEmpty())
            {
                tagRepository.saveAll(tagEntities);
            }

            LOG.info("Imported/Updated run JSON report from storage into DB: runId={}, batch={}, totalTests={}, pass={}, fixed={}, known={}, unknown={}",
                runId, batchName, totalTests, pass, fixed, known, unknown);
            return true;
        }
        catch (final Exception e)
        {
            LOG.error("Failed to parse and import run report for runId {}: {}", runId, e.getMessage(), e);
            return false;
        }
    }

    private String generateVariationId(final String testClass, final String testMethod, final String dataSet, final String location, final String browser)
    {
        return AuraReportDataService.generateVariationId(testClass, testMethod, dataSet, location, browser);
    }

    private String generateVariationId(final String testClass, final String dataSet, final String location, final String browser)
    {
        return AuraReportDataService.generateVariationId(testClass, null, dataSet, location, browser);
    }

    public static Long parseStartTimeMs(final JsonNode node)
    {
        if (node == null || !node.isObject())
        {
            return null;
        }

        for (final String key : List.of("startTimeMs", "startTime", "timestamp", "startDate", "time", "createdAt"))
        {
            if (node.hasNonNull(key))
            {
                final JsonNode valNode = node.get(key);
                if (valNode.isNumber())
                {
                    long val = valNode.asLong();
                    if (val > 0L)
                    {
                        if (val < 100000000000L)
                        {
                            val *= 1000L;
                        }
                        return val;
                    }
                }
                final String raw = valNode.asText("").trim();
                if (!raw.isEmpty())
                {
                    final Long parsed = parseTimestampToMs(raw);
                    if (parsed != null && parsed > 0L)
                    {
                        return parsed;
                    }
                }
            }
        }
        return null;
    }

    public static Long parseTimestampToMs(final String rawVal)
    {
        if (rawVal == null || rawVal.trim().isEmpty())
        {
            return null;
        }
        final String trimmed = rawVal.trim();
        try
        {
            double num = Double.parseDouble(trimmed);
            if (num > 0.0)
            {
                if (num < 1e11)
                {
                    num *= 1000.0;
                }
                return (long) num;
            }
        }
        catch (final NumberFormatException ignored)
        {
        }

        try
        {
            return Instant.parse(trimmed).toEpochMilli();
        }
        catch (final Exception ignored)
        {
        }

        for (final String pattern : List.of("yyyy-MM-dd'T'HH:mm:ss.SSSX", "yyyy-MM-dd'T'HH:mm:ssX", "yyyy-MM-dd HH:mm:ss.SSS", "yyyy-MM-dd HH:mm:ss", "yyyy/MM/dd HH:mm:ss", "yyyyMMdd_HHmmss"))
        {
            try
            {
                final LocalDateTime ldt = LocalDateTime.parse(trimmed, DateTimeFormatter.ofPattern(pattern));
                return ldt.toInstant(ZoneOffset.UTC).toEpochMilli();
            }
            catch (final Exception ignored)
            {
            }
        }
        return null;
    }

    public static String formatDurationMs(final long totalMs)
    {
        if (totalMs <= 0L)
        {
            return "0 min 0 s";
        }
        final long totalSeconds = Math.round(totalMs / 1000.0);
        final long minutes = totalSeconds / 60L;
        final long seconds = totalSeconds % 60L;
        return minutes + " min " + seconds + " s";
    }

    static String extractLocationFromNode(final JsonNode node)
    {
        if (node == null || node.isMissingNode() || node.isNull())
        {
            return "";
        }
        if (node.has("locale") && !node.path("locale").asText().trim().isEmpty())
        {
            return node.path("locale").asText().trim();
        }
        if (node.has("location") && !node.path("location").asText().trim().isEmpty())
        {
            return node.path("location").asText().trim();
        }
        if (node.has("tags") && node.path("tags").isObject())
        {
            final JsonNode tagsNode = node.path("tags");
            final JsonNode locTag = tagsNode.has("locale") ? tagsNode.path("locale") : tagsNode.path("location");
            if (locTag.isArray() && locTag.size() > 0)
            {
                final String first = locTag.get(0).asText("").trim();
                if (!first.isEmpty())
                {
                    return first;
                }
            }
            else if (!locTag.isMissingNode() && !locTag.asText("").trim().isEmpty())
            {
                return locTag.asText("").trim();
            }
        }
        return "";
    }
}
