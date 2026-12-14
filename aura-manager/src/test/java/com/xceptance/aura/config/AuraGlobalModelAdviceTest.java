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

import com.xceptance.aura.chat.dto.ChatMessageDto;
import com.xceptance.aura.chat.dto.ChatSessionDto;
import com.xceptance.aura.chat.dto.PendingConfirmationDto;
import com.xceptance.aura.chat.service.AuraChatService;
import com.xceptance.aura.chat.service.AuraChatSessionService;
import com.xceptance.aura.report.entity.TestRunEntity;
import com.xceptance.aura.report.entity.TestRunTagEntity;
import com.xceptance.aura.report.repository.TestRunRepository;
import com.xceptance.aura.report.service.AuraReportDataService;
import com.xceptance.aura.report.service.ReportDashboardSettingService;
import com.xceptance.neodymium.aura.AuraInteractiveService;
import com.xceptance.neodymium.aura.AuraQueueService;
import com.xceptance.neodymium.aura.AuraSettingsService;
import com.xceptance.neodymium.aura.dto.DatasetSelection;
import com.xceptance.neodymium.aura.dto.RunRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.data.domain.PageRequest;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Unit test verifying AuraGlobalModelAdvice controller advice model attribute population.
 *
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
public final class AuraGlobalModelAdviceTest
{
    private AuraQueueService queueService;
    private AuraGlobalModelAdvice advice;

    @BeforeAll
    public static void beforeAll()
    {
        System.setProperty("neodymium.ai.test", "true");
    }

    @BeforeEach
    public void setUp()
    {
        final AuraInteractiveService interactiveService = new AuraInteractiveService();
        this.queueService = new AuraQueueService(null, interactiveService);
        this.advice = new AuraGlobalModelAdvice(this.queueService);
    }

    @Test
    public final void testAddGlobalAttributesWhenNoRunActive()
    {
        final Model model = new ConcurrentModel();
        advice.addGlobalAttributes(model);

        Assertions.assertEquals(Boolean.FALSE, model.getAttribute("hasRunContext"));
        Assertions.assertEquals("", model.getAttribute("activeRunId"));
        Assertions.assertEquals("", model.getAttribute("activeBatchName"));
        Assertions.assertEquals("", model.getAttribute("activeRunStatus"));
        Assertions.assertEquals("", model.getAttribute("activeRunReportUrl"));
        Assertions.assertEquals(0, model.getAttribute("activeRunPassedCount"));
        Assertions.assertEquals(0, model.getAttribute("activeRunFailedCount"));
        Assertions.assertEquals(0, model.getAttribute("activeRunRunningCount"));
        Assertions.assertEquals(Boolean.FALSE, model.getAttribute("running"));
    }

    @Test
    public final void testAddGlobalAttributesWhenRunActiveWithBatchName()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("run_20261021_121942");
        Mockito.when(mockQueueService.getCurrentBatchName()).thenReturn("Wikipedia");
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(true);

        final AuraGlobalModelAdvice activeAdvice = new AuraGlobalModelAdvice(mockQueueService);
        final Model model = new ConcurrentModel();
        activeAdvice.addGlobalAttributes(model);

        Assertions.assertEquals(Boolean.TRUE, model.getAttribute("hasRunContext"));
        Assertions.assertEquals("run_20261021_121942", model.getAttribute("activeRunId"));
        Assertions.assertEquals("Wikipedia", model.getAttribute("activeBatchName"));
        Assertions.assertEquals("running", model.getAttribute("activeRunStatus"));
        Assertions.assertEquals("/run-report?runId=run_20261021_121942", model.getAttribute("activeRunReportUrl"));
        Assertions.assertEquals(Boolean.TRUE, model.getAttribute("running"));
    }

    @Test
    public final void testAddGlobalAttributesPopulatesApiKeyAndProjectMetadata()
    {
        final AuraSettingsService mockSettings = Mockito.mock(AuraSettingsService.class);
        Mockito.when(mockSettings.hasConfiguredApiKey()).thenReturn(true);
        Mockito.when(mockSettings.isApiKeyWarningIgnored()).thenReturn(false);
        Mockito.when(mockSettings.getProjectId()).thenReturn("my-project-1234abcd");

        final AuraGlobalModelAdvice customAdvice = new AuraGlobalModelAdvice(
            this.queueService, null, null, null, mockSettings);
        final Model model = new ConcurrentModel();
        customAdvice.addGlobalAttributes(model);

        Assertions.assertEquals(Boolean.TRUE, model.getAttribute("hasApiKey"));
        Assertions.assertEquals(Boolean.FALSE, model.getAttribute("apiKeyWarningIgnored"));
        Assertions.assertEquals("my-project-1234abcd", model.getAttribute("projectId"));
    }

    @Test
    public final void testExternalRunContextFallbackAndProgress()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("");
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(false);

        final TestRunRepository mockRunRepo = Mockito.mock(TestRunRepository.class);
        final TestRunEntity runningRun = new TestRunEntity();
        runningRun.setId("run_20261110_120000");
        runningRun.setBatchName("CliSuite");
        runningRun.setStatus("IN_PROGRESS");
        runningRun.setTotalTests(10);
        runningRun.setRunningCount(2);
        runningRun.setPassedCount(6);
        runningRun.setFailedUnknownCount(2);

        Mockito.when(mockRunRepo.findByStatusIgnoreCaseAndIsDeletedFalseOrderByStartTimeMsDesc(
            "IN_PROGRESS", PageRequest.of(0, 20))).thenReturn(List.of(runningRun));

        final AuraGlobalModelAdvice externalAdvice = new AuraGlobalModelAdvice(mockQueueService, null, mockRunRepo, null);
        final Model model = new ConcurrentModel();
        externalAdvice.addGlobalAttributes(model);

        Assertions.assertEquals(Boolean.TRUE, model.getAttribute("hasRunContext"));
        Assertions.assertEquals("run_20261110_120000", model.getAttribute("activeRunId"));
        Assertions.assertEquals("CliSuite", model.getAttribute("activeBatchName"));
        Assertions.assertEquals("running", model.getAttribute("activeRunStatus"));
        Assertions.assertEquals("/run-report?runId=run_20261110_120000", model.getAttribute("activeRunReportUrl"));
        Assertions.assertEquals(Boolean.TRUE, model.getAttribute("running"));
        Assertions.assertEquals(8, model.getAttribute("activeRunExecutedCount"));
        Assertions.assertEquals(10, model.getAttribute("activeRunScheduledCount"));
        Assertions.assertEquals(6, model.getAttribute("activeRunPassedCount"));
        Assertions.assertEquals(2, model.getAttribute("activeRunFailedCount"));
        Assertions.assertEquals(2, model.getAttribute("activeRunRunningCount"));
        Assertions.assertEquals("8 of 10 tests (2 running)", model.getAttribute("activeRunProgress"));
    }

    @Test
    public final void testExternalRunContextFallbackCompletedRun()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("");
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(false);

        final TestRunRepository mockRunRepo = Mockito.mock(TestRunRepository.class);
        final TestRunEntity completedRun = new TestRunEntity();
        completedRun.setId("run_20261110_110000");
        completedRun.setBatchName("SmokeBatch");
        completedRun.setStatus("COMPLETED");
        completedRun.setTotalTests(5);
        completedRun.setRunningCount(0);
        completedRun.setPassedCount(4);
        completedRun.setFailedKnownCount(1);

        Mockito.when(mockRunRepo.findByIsDeletedFalseOrderByStartTimeMsDesc(PageRequest.of(0, 5)))
            .thenReturn(List.of(completedRun));

        final AuraGlobalModelAdvice externalAdvice = new AuraGlobalModelAdvice(mockQueueService, null, mockRunRepo, null);
        final Model model = new ConcurrentModel();
        externalAdvice.addGlobalAttributes(model);

        Assertions.assertEquals(Boolean.TRUE, model.getAttribute("hasRunContext"));
        Assertions.assertEquals("run_20261110_110000", model.getAttribute("activeRunId"));
        Assertions.assertEquals("SmokeBatch", model.getAttribute("activeBatchName"));
        Assertions.assertEquals("finished", model.getAttribute("activeRunStatus"));
        Assertions.assertEquals(Boolean.FALSE, model.getAttribute("running"));
        Assertions.assertEquals(5, model.getAttribute("activeRunExecutedCount"));
        Assertions.assertEquals(5, model.getAttribute("activeRunScheduledCount"));
        Assertions.assertEquals(4, model.getAttribute("activeRunPassedCount"));
        Assertions.assertEquals(1, model.getAttribute("activeRunFailedCount"));
        Assertions.assertEquals(0, model.getAttribute("activeRunRunningCount"));
        Assertions.assertEquals("5 tests completed", model.getAttribute("activeRunProgress"));
    }

    @Test
    public final void testExternalRunContextWithStaleQueueStateAndDefaultBatchSuppression()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        // Leftover stale queue run ID in memory while queue is idle
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("stale_queue_run_999");
        Mockito.when(mockQueueService.getCurrentBatchName()).thenReturn("Default");
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(false);

        final TestRunRepository mockRunRepo = Mockito.mock(TestRunRepository.class);
        final TestRunEntity runningRun = new TestRunEntity();
        runningRun.setId("#run_from_console_125");
        runningRun.setBatchName("Default");
        runningRun.setStatus("IN_PROGRESS");
        runningRun.setTotalTests(3);
        runningRun.setRunningCount(1);

        Mockito.when(mockRunRepo.findByStatusIgnoreCaseAndIsDeletedFalseOrderByStartTimeMsDesc(
            "IN_PROGRESS", PageRequest.of(0, 20))).thenReturn(List.of(runningRun));

        final AuraGlobalModelAdvice externalAdvice = new AuraGlobalModelAdvice(mockQueueService, null, mockRunRepo, null);
        final Model model = new ConcurrentModel();
        externalAdvice.addGlobalAttributes(model);

        Assertions.assertEquals(Boolean.TRUE, model.getAttribute("hasRunContext"));
        Assertions.assertEquals("#run_from_console_125", model.getAttribute("activeRunId"));
        Assertions.assertEquals("", model.getAttribute("activeBatchName"));
        Assertions.assertEquals("running", model.getAttribute("activeRunStatus"));
        Assertions.assertEquals("/run-report?runId=#run_from_console_125", model.getAttribute("activeRunReportUrl"));
        Assertions.assertEquals(Boolean.TRUE, model.getAttribute("running"));
        Assertions.assertEquals(2, model.getAttribute("activeRunExecutedCount"));
        Assertions.assertEquals(3, model.getAttribute("activeRunScheduledCount"));
        Assertions.assertEquals("2 of 3 tests (1 running)", model.getAttribute("activeRunProgress"));
    }

    @Test
    public final void testAddGlobalAttributesHxRequestFlag()
    {
        final Model modelHx = new ConcurrentModel();
        advice.addGlobalAttributes("true", modelHx);
        Assertions.assertEquals(Boolean.TRUE, modelHx.getAttribute("isHxRequest"));

        final Model modelNonHx = new ConcurrentModel();
        advice.addGlobalAttributes(null, modelNonHx);
        Assertions.assertEquals(Boolean.FALSE, modelNonHx.getAttribute("isHxRequest"));

        final Model modelBlankHx = new ConcurrentModel();
        advice.addGlobalAttributes("  ", modelBlankHx);
        Assertions.assertEquals(Boolean.FALSE, modelBlankHx.getAttribute("isHxRequest"));
    }

    @Test
    public final void testActiveRunContextResolvesSuiteTagWhenBatchNameDefault()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("");
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(false);

        final TestRunRepository mockRunRepo = Mockito.mock(TestRunRepository.class);
        final TestRunEntity runningRun = new TestRunEntity();
        runningRun.setId("run_suite_tag_test");
        runningRun.setBatchName("Default");
        runningRun.setStatus("IN_PROGRESS");
        runningRun.setTotalTests(4);
        runningRun.setRunningCount(1);
        final TestRunTagEntity suiteTag = new TestRunTagEntity("run_suite_tag_test", "Suite", "CheckoutRegression");
        runningRun.setTags(List.of(suiteTag));

        Mockito.when(mockRunRepo.findByStatusIgnoreCaseAndIsDeletedFalseOrderByStartTimeMsDesc(
            "IN_PROGRESS", PageRequest.of(0, 20))).thenReturn(List.of(runningRun));

        final AuraGlobalModelAdvice externalAdvice = new AuraGlobalModelAdvice(mockQueueService, null, mockRunRepo, null);
        final Model model = new ConcurrentModel();
        externalAdvice.addGlobalAttributes(model);

        Assertions.assertEquals(Boolean.TRUE, model.getAttribute("hasRunContext"));
        Assertions.assertEquals("run_suite_tag_test", model.getAttribute("activeRunId"));
        Assertions.assertEquals("CheckoutRegression", model.getAttribute("activeBatchName"));
        Assertions.assertEquals("running", model.getAttribute("activeRunStatus"));
        Assertions.assertEquals("3 of 4 tests (1 running)", model.getAttribute("activeRunProgress"));
    }

    @Test
    public final void testQueueExecutionRealtimeProgressCountSync()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("run_queue_realtime_sync");
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(true);
        Mockito.when(mockQueueService.getCurrentBatchName()).thenReturn("");
        Mockito.when(mockQueueService.getGlobalTestsRun()).thenReturn(0);

        final RunRequest req = new RunRequest();
        final DatasetSelection ds1 = new DatasetSelection();
        final DatasetSelection ds2 = new DatasetSelection();
        final DatasetSelection ds3 = new DatasetSelection();
        req.datasets = List.of(ds1, ds2, ds3);
        req.tags = Map.of("Suite", List.of("OrderFlowSuite"));
        Mockito.when(mockQueueService.getLastRunRequest()).thenReturn(req);

        final TestRunRepository mockRunRepo = Mockito.mock(TestRunRepository.class);
        final TestRunEntity runningRun = new TestRunEntity();
        runningRun.setId("run_queue_realtime_sync");
        runningRun.setBatchName("Default");
        runningRun.setStatus("IN_PROGRESS");
        runningRun.setTotalTests(3);
        runningRun.setRunningCount(1);
        runningRun.setPassedCount(2);

        Mockito.when(mockRunRepo.findByIdAndIsDeletedFalse("run_queue_realtime_sync"))
            .thenReturn(Optional.of(runningRun));

        final AuraGlobalModelAdvice externalAdvice = new AuraGlobalModelAdvice(mockQueueService, null, mockRunRepo, null);
        final Model model = new ConcurrentModel();
        externalAdvice.addGlobalAttributes(model);

        Assertions.assertEquals(Boolean.TRUE, model.getAttribute("hasRunContext"));
        Assertions.assertEquals("run_queue_realtime_sync", model.getAttribute("activeRunId"));
        Assertions.assertEquals("OrderFlowSuite", model.getAttribute("activeBatchName"));
        Assertions.assertEquals("running", model.getAttribute("activeRunStatus"));
        Assertions.assertEquals(2, model.getAttribute("activeRunExecutedCount"));
        Assertions.assertEquals(3, model.getAttribute("activeRunScheduledCount"));
        Assertions.assertEquals("2 of 3 tests (1 running)", model.getAttribute("activeRunProgress"));
    }

    @Test
    public final void testAvailableIdentityTagsPopulationAndExclusions()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        final ReportDashboardSettingService mockSettingService = Mockito.mock(ReportDashboardSettingService.class);
        final TestRunRepository mockRunRepo = Mockito.mock(TestRunRepository.class);
        final AuraReportDataService mockDataService = Mockito.mock(AuraReportDataService.class);

        Mockito.when(mockSettingService.getExecutionIdentityDimensions()).thenReturn(List.of("browser"));
        Mockito.when(mockSettingService.getUniquenessDimensions()).thenReturn(List.of("browser"));

        Mockito.when(mockDataService.getAllTagKeys()).thenReturn(List.of("batch", "browser", "locale", "environment", "suite", "project"));
        Mockito.when(mockDataService.getCandidateCustomTags()).thenReturn(Map.of(
            "Project", List.of("Neodymium"),
            "Suite", List.of("Aura", "Console")
        ));

        final AuraGlobalModelAdvice globalAdvice = new AuraGlobalModelAdvice(mockQueueService, mockSettingService, mockRunRepo, mockDataService);
        final Model model = new ConcurrentModel();
        globalAdvice.addGlobalAttributes(model);

        @SuppressWarnings("unchecked")
        final List<String> availableIdentityTags = (List<String>) model.getAttribute("availableIdentityTags");
        Assertions.assertNotNull(availableIdentityTags);
        Assertions.assertTrue(availableIdentityTags.contains("Suite"));
        Assertions.assertTrue(availableIdentityTags.contains("Project"));
        Assertions.assertFalse(availableIdentityTags.contains("batch"));
        Assertions.assertFalse(availableIdentityTags.contains("browser"));
        Assertions.assertFalse(availableIdentityTags.contains("locale"));
        Assertions.assertFalse(availableIdentityTags.contains("environment"));
        final long projectCount = availableIdentityTags.stream().filter("Project"::equalsIgnoreCase).count();
        Assertions.assertEquals(1, projectCount);
        final long suiteCount = availableIdentityTags.stream().filter("Suite"::equalsIgnoreCase).count();
        Assertions.assertEquals(1, suiteCount);
    }

    @Test
    public final void testGlobalChatAttributesPopulatedWhenServicesConfigured()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        final AuraChatSessionService mockSessionService = Mockito.mock(AuraChatSessionService.class);
        final AuraChatService mockChatService = Mockito.mock(AuraChatService.class);

        final ChatSessionDto active = new ChatSessionDto("sess-global", "Overview", List.of(new ChatMessageDto("user", "Hi")));
        final PendingConfirmationDto pending = new PendingConfirmationDto("act-1", "delete_test", "a.yaml", 30L);
        Mockito.when(mockSessionService.getSessions()).thenReturn(List.of(active));
        Mockito.when(mockChatService.getPendingConfirmations("sess-global")).thenReturn(List.of(pending));

        final AuraGlobalModelAdvice globalAdvice = new AuraGlobalModelAdvice(
            mockQueueService, null, null, null, mockSessionService, mockChatService);
        final Model model = new ConcurrentModel();
        globalAdvice.addGlobalAttributes(model);

        Assertions.assertEquals(List.of(active), model.getAttribute("chatSessions"));
        Assertions.assertEquals("sess-global", model.getAttribute("currentSessionId"));
        Assertions.assertEquals(active.messages, model.getAttribute("chatMessages"));
        Assertions.assertEquals(List.of(pending), model.getAttribute("pendingConfirmations"));
    }

    @Test
    public final void testGlobalChatAttributesSkippedOnHxRequest()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        final AuraChatSessionService mockSessionService = Mockito.mock(AuraChatSessionService.class);
        final AuraChatService mockChatService = Mockito.mock(AuraChatService.class);

        final AuraGlobalModelAdvice globalAdvice = new AuraGlobalModelAdvice(
            mockQueueService, null, null, null, mockSessionService, mockChatService);
        final Model model = new ConcurrentModel();
        globalAdvice.addGlobalAttributes("true", model);

        Assertions.assertNull(model.getAttribute("chatSessions"));
        Assertions.assertNull(model.getAttribute("pendingConfirmations"));
        Mockito.verifyNoInteractions(mockSessionService, mockChatService);
    }

    @Test
    public final void testExternalRunContextWithNullFailureCountsDoesNotThrowNpe()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("");
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(false);

        final TestRunRepository mockRunRepo = Mockito.mock(TestRunRepository.class);
        final TestRunEntity runWithNullCounts = new TestRunEntity();
        runWithNullCounts.setId("run_null_counts");
        runWithNullCounts.setStatus("IN_PROGRESS");
        runWithNullCounts.setTotalTests(3);
        runWithNullCounts.setRunningCount(1);
        runWithNullCounts.setPassedCount(null);
        runWithNullCounts.setFailedKnownCount(null);
        runWithNullCounts.setFailedUnknownCount(null);

        Mockito.when(mockRunRepo.findByStatusIgnoreCaseAndIsDeletedFalseOrderByStartTimeMsDesc(
            "IN_PROGRESS", PageRequest.of(0, 20))).thenReturn(List.of(runWithNullCounts));

        final AuraGlobalModelAdvice advice = new AuraGlobalModelAdvice(mockQueueService, null, mockRunRepo, null);
        final Model model = new ConcurrentModel();
        Assertions.assertDoesNotThrow(() -> advice.addGlobalAttributes(model));

        Assertions.assertEquals(0, model.getAttribute("activeRunPassedCount"));
        Assertions.assertEquals(0, model.getAttribute("activeRunFailedCount"));
    }

    @Test
    public final void testActiveRunContextIncludesAiDrivenPassedCount()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("");
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(false);

        final TestRunRepository mockRunRepo = Mockito.mock(TestRunRepository.class);
        final TestRunEntity completedRun = new TestRunEntity();
        completedRun.setId("run_20261120_104813");
        completedRun.setBatchName("Browse");
        completedRun.setStatus("COMPLETED");
        completedRun.setTotalTests(2);
        completedRun.setRunningCount(0);
        completedRun.setPassedCount(2);
        completedRun.setPassedAiCount(1);

        Mockito.when(mockRunRepo.findByIsDeletedFalseOrderByStartTimeMsDesc(PageRequest.of(0, 5)))
            .thenReturn(List.of(completedRun));

        final AuraGlobalModelAdvice advice = new AuraGlobalModelAdvice(mockQueueService, null, mockRunRepo, null);
        final Model model = new ConcurrentModel();
        advice.addGlobalAttributes(model);

        Assertions.assertEquals(Boolean.TRUE, model.getAttribute("hasRunContext"));
        Assertions.assertEquals("run_20261120_104813", model.getAttribute("activeRunId"));
        Assertions.assertEquals("finished", model.getAttribute("activeRunStatus"));
        Assertions.assertEquals(2, model.getAttribute("activeRunExecutedCount"));
        Assertions.assertEquals(2, model.getAttribute("activeRunScheduledCount"));
        Assertions.assertEquals(2, model.getAttribute("activeRunPassedCount"));
        Assertions.assertEquals(0, model.getAttribute("activeRunFailedCount"));
        Assertions.assertEquals("2 tests completed", model.getAttribute("activeRunProgress"));
    }

    @Test
    public final void testManuallyStoppedSuppressesRunningEvenDuringTeardownOrAfterCurrentRunIdClears()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(true);
        Mockito.when(mockQueueService.isManuallyStopped()).thenReturn(true);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("");
        Mockito.when(mockQueueService.getLastStoppedRunId()).thenReturn("run_stopped_999");

        final TestRunRepository mockRunRepo = Mockito.mock(TestRunRepository.class);
        final TestRunEntity stoppedRun = new TestRunEntity();
        stoppedRun.setId("run_stopped_999");
        stoppedRun.setBatchName("Checkout");
        stoppedRun.setStatus("IN_PROGRESS");
        stoppedRun.setTotalTests(2);
        stoppedRun.setRunningCount(1);
        Mockito.when(mockRunRepo.findByStatusIgnoreCaseAndIsDeletedFalseOrderByStartTimeMsDesc(
            "IN_PROGRESS", PageRequest.of(0, 20))).thenReturn(List.of(stoppedRun));

        final AuraReportDataService mockDataService = Mockito.mock(AuraReportDataService.class);
        Mockito.when(mockDataService.isRunCurrentlyActiveOnDisk("run_stopped_999")).thenReturn(true);

        final AuraGlobalModelAdvice modelAdvice = new AuraGlobalModelAdvice(mockQueueService, null, mockRunRepo, mockDataService);
        final Model model = new ConcurrentModel();
        modelAdvice.addGlobalAttributes(model);

        Assertions.assertEquals(Boolean.FALSE, model.getAttribute("running"),
            "Manually stopped run must not be shown as running even while executor winds down or after currentRunId clears");
        Assertions.assertEquals("finished", model.getAttribute("activeRunStatus"));
    }

    @Test
    public final void testAddGlobalAttributesDoesNotLoadUnboundedRunHistoryOrHydrateAllRunTags()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(false);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("");

        final List<TestRunEntity> history = new ArrayList<>();
        for (int i = 0; i < 20; i++)
        {
            final TestRunEntity run = new TestRunEntity();
            run.setId("run_" + i);
            run.setBatchName("Batch_" + i);
            run.setStatus("COMPLETED");
            run.setTotalTests(4);
            run.setPassedCount(4);
            run.setIsDeleted(false);
            run.setStartTimeMs(1_700_000_020_000L - (i * 1_000L));
            history.add(run);
        }

        final TestRunRepository mockRunRepo = Mockito.mock(TestRunRepository.class);
        Mockito.when(mockRunRepo.findByIsDeletedFalseOrderByStartTimeMsDesc(PageRequest.of(0, 5)))
            .thenReturn(history.subList(0, 5));

        final AuraReportDataService mockDataService = Mockito.mock(AuraReportDataService.class);

        final AuraGlobalModelAdvice modelAdvice = new AuraGlobalModelAdvice(mockQueueService, null, mockRunRepo, mockDataService);
        final Model model = new ConcurrentModel();
        modelAdvice.addGlobalAttributes(model);

        @SuppressWarnings("unchecked")
        final ArgumentCaptor<List<TestRunEntity>> captor = ArgumentCaptor.forClass(List.class);
        Assertions.assertAll(
            () -> Assertions.assertEquals(Boolean.TRUE, model.getAttribute("hasRunContext")),
            () -> Assertions.assertEquals("run_0", model.getAttribute("activeRunId")),
            () -> Mockito.verify(mockRunRepo, Mockito.never()).findByIsDeletedFalseOrderByStartTimeMsDesc(),
            () -> {
                Mockito.verify(mockDataService, Mockito.times(1)).populateRunTags(captor.capture());
                Assertions.assertEquals(1, captor.getValue().size(),
                    "Expected populateRunTags to hydrate exactly 1 winning run, but hydrated " + captor.getValue().size());
                Assertions.assertEquals("run_0", captor.getValue().get(0).getId());
            });
    }

    @Test
    public final void testAddGlobalAttributesDoesNotDuplicateCandidateCustomTagQueries()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(false);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("");

        final TestRunRepository mockRunRepo = Mockito.mock(TestRunRepository.class);

        final AuraReportDataService mockDataService = Mockito.mock(AuraReportDataService.class);
        Mockito.when(mockDataService.getAllTagKeys()).thenReturn(List.of("Suite"));
        Mockito.when(mockDataService.getCandidateCustomTags()).thenReturn(Map.of("Suite", List.of("Smoke")));

        final AuraGlobalModelAdvice modelAdvice = new AuraGlobalModelAdvice(mockQueueService, null, mockRunRepo, mockDataService);
        modelAdvice.addGlobalAttributes(new ConcurrentModel());

        Mockito.verify(mockDataService, Mockito.atMostOnce()).getCandidateCustomTags();
        Mockito.verify(mockDataService, Mockito.atMostOnce()).getAllKnownTagMap();
    }

    @Test
    public final void testAddGlobalAttributesSkipsDirectResponseVoidHandler() throws Exception
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        final TestRunRepository mockRunRepo = Mockito.mock(TestRunRepository.class);
        final AuraReportDataService mockDataService = Mockito.mock(AuraReportDataService.class);
        final AuraGlobalModelAdvice modelAdvice = new AuraGlobalModelAdvice(mockQueueService, null, mockRunRepo, mockDataService);

        final DummyVoidHandlers dummyHandlers = new DummyVoidHandlers();
        final Method writeDirectMethod = DummyVoidHandlers.class.getMethod("writeDirect", HttpServletResponse.class);
        final HandlerMethod directHandler = new HandlerMethod(dummyHandlers, writeDirectMethod);
        final HttpServletRequest directRequest = Mockito.mock(HttpServletRequest.class);
        Mockito.when(directRequest.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE)).thenReturn(directHandler);

        final Model directModel = new ConcurrentModel();
        modelAdvice.addGlobalAttributes(null, directRequest, directModel);

        Assertions.assertTrue(directModel.asMap().isEmpty(),
            "Expected empty model for direct-response void handler, got " + directModel.asMap());
        Mockito.verifyNoInteractions(mockRunRepo, mockDataService);

        final Method defaultViewMethod = DummyVoidHandlers.class.getMethod("defaultView");
        final HandlerMethod viewHandler = new HandlerMethod(dummyHandlers, defaultViewMethod);
        final HttpServletRequest viewRequest = Mockito.mock(HttpServletRequest.class);
        Mockito.when(viewRequest.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE)).thenReturn(viewHandler);

        final Model viewModel = new ConcurrentModel();
        modelAdvice.addGlobalAttributes(null, viewRequest, viewModel);

        Assertions.assertTrue(viewModel.containsAttribute("hasRunContext"),
            "Expected default-view void handler without servlet response/stream parameter not to be skipped");
    }

    @Test
    @SuppressWarnings("unchecked")
    public final void testAddGlobalAttributesSkipsRedundantDistinctRunQueriesWhenKnownTagMapPresent()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(false);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("");

        final TestRunRepository mockRunRepo = Mockito.mock(TestRunRepository.class);
        Mockito.when(mockRunRepo.findDistinctAreasCsvByIsDeletedFalse()).thenReturn(List.of("Checkout"));

        final AuraReportDataService mockDataService = Mockito.mock(AuraReportDataService.class);
        Mockito.when(mockDataService.getAllKnownTagMap()).thenReturn(Map.of(
            "browser", List.of("Firefox"),
            "location", List.of("de_DE"),
            "environment", List.of("prod"),
            "area", List.of("Cart")
        ));

        final AuraGlobalModelAdvice modelAdvice = new AuraGlobalModelAdvice(mockQueueService, null, mockRunRepo, mockDataService);
        final Model model = new ConcurrentModel();
        modelAdvice.addGlobalAttributes(model);

        final List<String> candidateBrowsers = (List<String>) model.getAttribute("candidateBrowsers");
        final List<String> candidateLocales = (List<String>) model.getAttribute("candidateLocales");
        final List<String> candidateEnvs = (List<String>) model.getAttribute("candidateEnvs");
        final List<String> candidateAreas = (List<String>) model.getAttribute("candidateAreas");

        Assertions.assertAll(
            () -> Mockito.verify(mockRunRepo, Mockito.never()).findDistinctBrowsersCsvByIsDeletedFalse(),
            () -> Mockito.verify(mockRunRepo, Mockito.never()).findDistinctLocalesCsvByIsDeletedFalse(),
            () -> Mockito.verify(mockRunRepo, Mockito.never()).findDistinctEnvironmentsByIsDeletedFalse(),
            () -> Mockito.verify(mockRunRepo, Mockito.times(1)).findDistinctAreasCsvByIsDeletedFalse(),
            () -> Assertions.assertNotNull(candidateBrowsers),
            () -> Assertions.assertTrue(candidateBrowsers.contains("Firefox")),
            () -> Assertions.assertNotNull(candidateLocales),
            () -> Assertions.assertTrue(candidateLocales.contains("de_DE")),
            () -> Assertions.assertNotNull(candidateEnvs),
            () -> Assertions.assertTrue(candidateEnvs.contains("prod")),
            () -> Assertions.assertNotNull(candidateAreas),
            () -> Assertions.assertTrue(candidateAreas.contains("Cart")),
            () -> Assertions.assertTrue(candidateAreas.contains("Checkout")));
    }

    private static final class DummyVoidHandlers
    {
        public void writeDirect(final HttpServletResponse response)
        {
        }

        public void defaultView()
        {
        }
    }
}
