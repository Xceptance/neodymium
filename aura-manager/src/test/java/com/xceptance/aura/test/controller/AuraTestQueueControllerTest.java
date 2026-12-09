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
package com.xceptance.aura.test.controller;

import com.xceptance.neodymium.aura.dto.DatasetDto;
import com.xceptance.neodymium.aura.dto.YamlFileDto;
import jakarta.servlet.http.HttpServletResponse;
import com.xceptance.aura.report.entity.TestBatchEntity;
import com.xceptance.aura.report.entity.TestRunEntity;
import com.xceptance.aura.report.repository.TestBatchRepository;
import com.xceptance.aura.report.service.AuraReportDataService;
import com.xceptance.neodymium.aura.AuraFileService;
import com.xceptance.neodymium.aura.AuraInteractiveService;
import com.xceptance.neodymium.aura.AuraQueueService;
import com.xceptance.neodymium.aura.dto.DatasetSelection;
import com.xceptance.neodymium.aura.dto.RunRequest;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.neodymium.ai.config.ExecutionMode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.http.ResponseEntity;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * Unit tests for AuraTestQueueController default browser and execution mode behavior.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
public final class AuraTestQueueControllerTest
{
    private AuraQueueService queueService;
    private AuraFileService fileService;
    private AuraInteractiveService interactiveService;
    private TestBatchRepository batchRepository;
    private AuraReportDataService reportDataService;
    private AuraTestQueueController controller;

    @BeforeAll
    public static void beforeAll()
    {
        System.setProperty("neodymium.ai.test", "true");
    }

    @BeforeEach
    public void setUp()
    {
        this.interactiveService = new AuraInteractiveService();
        this.fileService = Mockito.mock(AuraFileService.class);
        this.queueService = new AuraQueueService(null, this.interactiveService);
        this.batchRepository = Mockito.mock(TestBatchRepository.class);
        this.reportDataService = Mockito.mock(AuraReportDataService.class);
        this.controller = new AuraTestQueueController(this.queueService, this.fileService, this.interactiveService, this.batchRepository, this.reportDataService);
    }

    @Test
    public final void testDefaultExecutionModeIsAuto()
    {
        Assertions.assertEquals("AUTO", controller.getExecutionMode(),
                "AuraTestQueueController execution mode must default to AUTO");
    }

    @Test
    public final void testSetExecutionModeViaApiConfigMode()
    {
        for (final ExecutionMode mode : ExecutionMode.values())
        {
            final HttpServletRequest req = Mockito.mock(HttpServletRequest.class);
            Mockito.when(req.getParameter("mode")).thenReturn(mode.name());
            Mockito.when(req.getParameterNames()).thenReturn(Collections.enumeration(List.of("mode")));

            final Model model = new ConcurrentModel();
            final String view = controller.setConfigMode(req, model);

            Assertions.assertEquals("fragments/queue :: configPanel", view);
            Assertions.assertEquals(mode.name(), controller.getExecutionMode());
            Assertions.assertEquals(mode.name(), model.getAttribute("executionMode"));
        }
    }

    @Test
    public final void testSetInvalidExecutionModeIsRejected()
    {
        final HttpServletRequest req = Mockito.mock(HttpServletRequest.class);
        Mockito.when(req.getParameter("mode")).thenReturn("INVALID_UNKNOWN_MODE");
        Mockito.when(req.getParameterNames()).thenReturn(Collections.enumeration(List.of("mode")));

        final Model model = new ConcurrentModel();
        controller.setConfigMode(req, model);

        Assertions.assertEquals("AUTO", controller.getExecutionMode(),
                "Invalid execution mode should be rejected, preserving existing mode");
    }

    @Test
    public final void testToggleConfigExecutionMode()
    {
        final HttpServletRequest req = Mockito.mock(HttpServletRequest.class);
        Mockito.when(req.getParameter("key")).thenReturn("mode");
        Mockito.when(req.getParameter("mode")).thenReturn("REPLAY_WITH_HEALING");
        Mockito.when(req.getParameterNames()).thenReturn(Collections.enumeration(List.of("key", "mode")));

        final Model model = new ConcurrentModel();
        controller.toggleConfig(req, model);

        Assertions.assertEquals("REPLAY_WITH_HEALING", controller.getExecutionMode());
    }

    @Test
    public final void testToggleConfigVideoOnlyOnFailure()
    {
        final HttpServletRequest req = Mockito.mock(HttpServletRequest.class);
        Mockito.when(req.getParameter("key")).thenReturn("videoOnlyOnFailure");
        Mockito.when(req.getParameterNames()).thenAnswer(inv -> Collections.enumeration(List.of("key")));

        final Model model = new ConcurrentModel();
        Assertions.assertTrue(controller.isVideoOnlyOnFailure(), "videoOnlyOnFailure should default to true");

        controller.toggleConfig(req, model);
        Assertions.assertFalse(controller.isVideoOnlyOnFailure(), "videoOnlyOnFailure should toggle to false");

        controller.toggleConfig(req, model);
        Assertions.assertTrue(controller.isVideoOnlyOnFailure(), "videoOnlyOnFailure should toggle back to true");
    }

    @Test
    public final void testQueueTemplateContainsAllSevenExecutionModes()
    {
        final SpringTemplateEngine engine = new SpringTemplateEngine();
        final ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        engine.setTemplateResolver(resolver);

        final Context context = new Context();
        context.setVariable("executionMode", "AUTO");
        context.setVariable("headless", true);
        context.setVariable("video", false);
        context.setVariable("videoOnlyOnFailure", true);
        context.setVariable("interactive", false);
        context.setVariable("queue", List.of());
        context.setVariable("totalRuns", 0);
        context.setVariable("running", false);
        context.setVariable("activeEditingFile", null);

        final String html = engine.process("fragments/queue", Collections.singleton("configPanel"), context);
        Assertions.assertNotNull(html);
        Assertions.assertTrue(html.contains("id=\"optVideoOnlyOnFailure\""),
            "queue.html must contain switch id optVideoOnlyOnFailure");
        for (final ExecutionMode mode : ExecutionMode.values())
        {
            Assertions.assertTrue(html.contains("value=\"" + mode.name() + "\""),
                    "queue.html must contain option value for " + mode.name());
        }
    }

    @Test
    public final void testDefaultBrowserSelectionIsChromeAndAvailable()
    {
        final Set<String> globalProfiles = controller.getGlobalBrowserProfiles();
        Assertions.assertNotNull(globalProfiles);
        Assertions.assertFalse(globalProfiles.isEmpty(), "Global browser profiles should not be empty");

        final String osName = System.getProperty("os.name", "").toLowerCase();
        if (!osName.contains("mac"))
        {
            Assertions.assertFalse(globalProfiles.contains("Safari_1920x1080"),
                    "Safari should never be selected by default on non-macOS platforms");
        }

        final String defaultProfile = globalProfiles.iterator().next().toLowerCase();
        Assertions.assertTrue(defaultProfile.contains("chrome"),
                "Default selected profile should be a Chrome profile, but got: " + defaultProfile);
    }

    @Test
    public final void testSetGlobalBrowserProfilesFiltersUnavailable()
    {
        final String osName = System.getProperty("os.name", "").toLowerCase();
        if (!osName.contains("mac"))
        {
            controller.setGlobalBrowserProfiles(List.of("Safari_1920x1080"));
            Assertions.assertFalse(controller.getGlobalBrowserProfiles().contains("Safari_1920x1080"),
                    "Unavailable Safari profile should be rejected in setGlobalBrowserProfiles");
        }
    }

    @Test
    public final void testToggleUnavailableBrowserProfileIsRejected()
    {
        final String osName = System.getProperty("os.name", "").toLowerCase();
        if (!osName.contains("mac"))
        {
            final HttpServletRequest req = Mockito.mock(HttpServletRequest.class);
            Mockito.when(req.getParameter("profile")).thenReturn("Safari_1920x1080");
            Mockito.when(req.getParameter("action")).thenReturn("add");
            Mockito.when(req.getParameterNames()).thenReturn(Collections.enumeration(List.of("profile", "action")));

            final Model model = new ConcurrentModel();
            controller.toggleBrowserProfile(req, model);

            Assertions.assertFalse(controller.getGlobalBrowserProfiles().contains("Safari_1920x1080"),
                    "Toggle action=add on unavailable profile must be rejected");
        }
    }

    @Test
    public final void testRemoveFromQueueRemovesOnlyTargetItemAndPopulatesModel()
    {
        final HttpServletRequest addReq1 = Mockito.mock(HttpServletRequest.class);
        Mockito.when(addReq1.getParameter("file")).thenReturn("Test1.yaml");
        Mockito.when(addReq1.getParameter("id")).thenReturn("ds1");
        Mockito.when(addReq1.getParameterNames()).thenReturn(Collections.enumeration(List.of("file", "id")));

        final HttpServletRequest addReq2 = Mockito.mock(HttpServletRequest.class);
        Mockito.when(addReq2.getParameter("file")).thenReturn("Test2.yaml");
        Mockito.when(addReq2.getParameter("id")).thenReturn("ds2");
        Mockito.when(addReq2.getParameterNames()).thenReturn(Collections.enumeration(List.of("file", "id")));

        final Model model = new ConcurrentModel();
        controller.toggleQueue(addReq1, model);
        controller.toggleQueue(addReq2, model);

        Assertions.assertEquals(2, controller.getSelectedQueue().size());

        final HttpServletRequest removeReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(removeReq.getParameter("index")).thenReturn("0");
        Mockito.when(removeReq.getParameterNames()).thenReturn(Collections.enumeration(List.of("index")));

        final Model removeModel = new ConcurrentModel();
        final String viewName = controller.removeFromQueue(removeReq, removeModel);

        Assertions.assertEquals("fragments/queue :: queueListContainerContent", viewName);
        Assertions.assertEquals(1, controller.getSelectedQueue().size());
        Assertions.assertEquals("Test2.yaml", controller.getSelectedQueue().get(0).file);

        Assertions.assertTrue(removeModel.containsAttribute("queue"));
        Assertions.assertEquals(controller.getSelectedQueue(), removeModel.getAttribute("queue"));
    }

    @Test
    public final void testMoveQueuePopulatesModel()
    {
        final HttpServletRequest addReq1 = Mockito.mock(HttpServletRequest.class);
        Mockito.when(addReq1.getParameter("file")).thenReturn("Test1.yaml");
        Mockito.when(addReq1.getParameter("id")).thenReturn("ds1");
        Mockito.when(addReq1.getParameterNames()).thenReturn(Collections.enumeration(List.of("file", "id")));

        final HttpServletRequest addReq2 = Mockito.mock(HttpServletRequest.class);
        Mockito.when(addReq2.getParameter("file")).thenReturn("Test2.yaml");
        Mockito.when(addReq2.getParameter("id")).thenReturn("ds2");
        Mockito.when(addReq2.getParameterNames()).thenReturn(Collections.enumeration(List.of("file", "id")));

        final Model model = new ConcurrentModel();
        controller.toggleQueue(addReq1, model);
        controller.toggleQueue(addReq2, model);

        final HttpServletRequest moveReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(moveReq.getParameter("index")).thenReturn("0");
        Mockito.when(moveReq.getParameter("direction")).thenReturn("down");
        Mockito.when(moveReq.getParameterNames()).thenReturn(Collections.enumeration(List.of("index", "direction")));

        final Model moveModel = new ConcurrentModel();
        final String viewName = controller.moveQueue(moveReq, moveModel);

        Assertions.assertEquals("fragments/queue :: queueListContainerContent", viewName);
        Assertions.assertEquals("Test2.yaml", controller.getSelectedQueue().get(0).file);
        Assertions.assertTrue(moveModel.containsAttribute("queue"));
        Assertions.assertEquals(controller.getSelectedQueue(), moveModel.getAttribute("queue"));
    }

    @Test
    public final void testRenderPlaybookSidePanelPopulatesModel()
    {
        final Map<String, Object> details = new HashMap<>();
        details.put("file", "verla/SearchTest.yaml");
        details.put("datasetId", "normal");
        details.put("totalSteps", 3);
        details.put("steps", List.of());

        Mockito.when(this.fileService.loadPlaybookDetails("verla/SearchTest.yaml", "normal")).thenReturn(details);
        Mockito.when(this.fileService.hasPlaybook("verla/SearchTest.yaml", "normal")).thenReturn(true);

        Assertions.assertTrue(this.controller.hasPlaybook("verla/SearchTest.yaml", "normal"));

        final Model model = new ConcurrentModel();
        final String viewName = this.controller.renderPlaybookSidePanel("verla/SearchTest.yaml", "normal", model);

        Assertions.assertEquals("fragments/side-panel-playbook :: playbookSidePanel", viewName);
        Assertions.assertTrue(model.containsAttribute("playbook"));
        Assertions.assertEquals(details, model.getAttribute("playbook"));
        Assertions.assertEquals("verla/SearchTest.yaml", model.getAttribute("file"));
        Assertions.assertEquals("normal", model.getAttribute("datasetId"));
    }

    @Test
    public final void testAcceptHealingInPlaybook()
    {
        final Map<String, Object> details = new HashMap<>();
        details.put("file", "verla/SearchTest.yaml");
        details.put("datasetId", "normal");
        details.put("totalSteps", 1);
        details.put("healedSteps", 0);

        Mockito.when(this.fileService.acceptPlaybookHealing("verla/SearchTest.yaml", "normal", 0, null)).thenReturn(true);
        Mockito.when(this.fileService.loadPlaybookDetails("verla/SearchTest.yaml", "normal")).thenReturn(details);

        final Model model = new ConcurrentModel();
        final String viewName = this.controller.acceptHealing("verla/SearchTest.yaml", "normal", 0, null, model);

        Mockito.verify(this.fileService).acceptPlaybookHealing("verla/SearchTest.yaml", "normal", 0, null);
        Mockito.verify(this.fileService).loadPlaybookDetails("verla/SearchTest.yaml", "normal");

        Assertions.assertEquals("fragments/side-panel-playbook :: playbookSidePanel", viewName);
        Assertions.assertTrue(model.containsAttribute("playbook"));
        Assertions.assertEquals(details, model.getAttribute("playbook"));
    }

    @Test
    public final void testSidePanelPlaybookTemplateRendersWithoutHealedOrFailedProperties()
    {
        final SpringTemplateEngine engine = new SpringTemplateEngine();
        final ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        engine.setTemplateResolver(resolver);

        final Map<String, Object> step = new LinkedHashMap<>();
        step.put("instruction", "Click button");
        step.put("status", "SUCCESS");
        // deliberately omit "healed" and "failed" to simulate raw unhealed JSON map deserialization

        final Map<String, Object> action = new LinkedHashMap<>();
        action.put("type", "CLICK");
        action.put("target", "#myBtn");
        step.put("actions", List.of(action));

        final Map<String, Object> playbook = new HashMap<>();
        playbook.put("playbookPath", "path/to/pb.json");
        playbook.put("totalSteps", 1);
        playbook.put("passedSteps", 1);
        playbook.put("healedSteps", 0);
        playbook.put("failedSteps", 0);
        playbook.put("steps", List.of(step));

        final Context context = new Context();
        context.setVariable("playbook", playbook);
        context.setVariable("file", "test.yaml");
        context.setVariable("datasetId", "default");

        final String html = engine.process("fragments/side-panel-playbook", Collections.singleton("playbookSidePanel"), context);
        Assertions.assertNotNull(html);
        Assertions.assertTrue(html.contains("Click button"));
        Assertions.assertTrue(html.contains("#myBtn"));
    }

    @Test
    public final void testSaveQueueAsBatchEmptyQueue()
    {
        final ResponseEntity<Map<String, Object>> response = controller.saveQueueAsBatch("SmokeBatch", "Staging", "desc");
        Assertions.assertEquals(400, response.getStatusCode().value());
        Assertions.assertEquals("error", response.getBody().get("status"));
        Assertions.assertTrue(response.getBody().get("message").toString().contains("empty queue"));
    }

    @Test
    public final void testSaveQueueAsBatchBlankName()
    {
        controller.getRunQueue().add(new DatasetSelection("test.yaml", "d1"));
        final ResponseEntity<Map<String, Object>> response = controller.saveQueueAsBatch("   ", "Staging", "desc");
        Assertions.assertEquals(400, response.getStatusCode().value());
        Assertions.assertEquals("error", response.getBody().get("status"));
        Assertions.assertTrue(response.getBody().get("message").toString().contains("Batch name is required"));
    }

    @Test
    public final void testSaveQueueAsBatchSuccess()
    {
        controller.getRunQueue().add(new DatasetSelection("test.yaml", "d1"));
        Mockito.when(batchRepository.findById("SmokeBatch")).thenReturn(Optional.empty());

        final ResponseEntity<Map<String, Object>> response = controller.saveQueueAsBatch("SmokeBatch", "Staging", "Smoke test suite");

        Assertions.assertEquals(200, response.getStatusCode().value());
        Assertions.assertEquals("success", response.getBody().get("status"));
        Assertions.assertEquals("SmokeBatch", response.getBody().get("batchName"));
        Mockito.verify(batchRepository).save(Mockito.any(TestBatchEntity.class));
        Assertions.assertFalse(Files.exists(Paths.get("storage/batches")), "storage/batches should not be created on disk");
        Assertions.assertFalse(Files.exists(Paths.get("aura-manager/storage/batches")), "aura-manager/storage/batches should not be created on disk");
    }

    @Test
    public final void testRunBatchNotFound()
    {
        Mockito.when(batchRepository.findById("NonExistent")).thenReturn(Optional.empty());
        final ResponseEntity<Map<String, Object>> response = controller.runBatch("NonExistent");
        Assertions.assertEquals(404, response.getStatusCode().value());
        Assertions.assertEquals("error", response.getBody().get("status"));
    }

    @Test
    public final void testRunBatchSuccess()
    {
        final TestBatchEntity entity = new TestBatchEntity("SmokeBatch", "Staging", "Smoke description", "Default", "Chrome", null,
                "[{\"file\":\"test.yaml\",\"id\":\"d1\",\"browserProfiles\":[\"chrome\"]}]");
        Mockito.when(batchRepository.findById("SmokeBatch")).thenReturn(Optional.of(entity));

        final ResponseEntity<Map<String, Object>> response = controller.runBatch("SmokeBatch");
        Assertions.assertEquals(200, response.getStatusCode().value());
        Assertions.assertEquals("success", response.getBody().get("status"));
        Assertions.assertEquals("SmokeBatch", response.getBody().get("batchName"));
    }

    @Test
    public final void testGetStatusStreamIncludesBatchName()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("run_123456");
        Mockito.when(mockQueueService.getCurrentBatchName()).thenReturn("Wikipedia");
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(true);

        final AuraTestQueueController testController = new AuraTestQueueController(
            mockQueueService, this.fileService, this.interactiveService, this.batchRepository, this.reportDataService
        );

        final ResponseEntity<Map<String, Object>> response = testController.getStatusStream(null, 0, 0);

        Assertions.assertEquals(200, response.getStatusCode().value());
        final Map<String, Object> body = response.getBody();
        Assertions.assertNotNull(body);
        @SuppressWarnings("unchecked")
        final Map<String, Object> statusObj = (Map<String, Object>) body.get("status");
        Assertions.assertNotNull(statusObj);
        Assertions.assertEquals("Wikipedia", statusObj.get("batchName"));
        Assertions.assertEquals("run_123456", statusObj.get("runId"));
        Assertions.assertEquals(0, statusObj.get("runningCount"));
    }

    @Test
    public final void testGetStatusStreamIncludesRunningCountFromActiveRun()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("run_active_progress");
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(true);

        final AuraReportDataService mockReportService = Mockito.mock(AuraReportDataService.class);
        final TestRunEntity activeEntity = new TestRunEntity();
        activeEntity.setId("run_active_progress");
        activeEntity.setStatus("IN_PROGRESS");
        activeEntity.setTotalTests(10);
        activeEntity.setRunningCount(3);
        activeEntity.setPassedCount(5);
        activeEntity.setFailedUnknownCount(2);

        Mockito.when(mockReportService.getAllRuns()).thenReturn(List.of(activeEntity));
        Mockito.when(mockReportService.isRunCurrentlyActiveOnDisk("run_active_progress")).thenReturn(true);

        final AuraTestQueueController testController = new AuraTestQueueController(
            mockQueueService, this.fileService, this.interactiveService, this.batchRepository, mockReportService
        );

        final ResponseEntity<Map<String, Object>> response = testController.getStatusStream(null, 0, 0);
        Assertions.assertEquals(200, response.getStatusCode().value());
        final Map<String, Object> body = response.getBody();
        Assertions.assertNotNull(body);
        @SuppressWarnings("unchecked")
        final Map<String, Object> statusObj = (Map<String, Object>) body.get("status");
        Assertions.assertNotNull(statusObj);
        Assertions.assertEquals(3, statusObj.get("runningCount"));
        Assertions.assertEquals(5, statusObj.get("passed"));
        Assertions.assertEquals(2, statusObj.get("failed"));
        Assertions.assertEquals(7, statusObj.get("executedCount"));
        Assertions.assertEquals(10, statusObj.get("scheduledCount"));
    }

    @Test
    public final void testGetStatusStreamWithNullFailureCountsDoesNotThrow()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("run_null_failures");
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(true);

        final AuraReportDataService mockReportService = Mockito.mock(AuraReportDataService.class);
        final TestRunEntity activeEntity = new TestRunEntity();
        activeEntity.setId("run_null_failures");
        activeEntity.setStatus("IN_PROGRESS");
        activeEntity.setTotalTests(5);
        activeEntity.setRunningCount(1);
        activeEntity.setPassedCount(null);
        activeEntity.setFailedKnownCount(null);
        activeEntity.setFailedUnknownCount(null);

        Mockito.when(mockReportService.getAllRuns()).thenReturn(List.of(activeEntity));
        Mockito.when(mockReportService.isRunCurrentlyActiveOnDisk("run_null_failures")).thenReturn(true);

        final AuraTestQueueController testController = new AuraTestQueueController(
            mockQueueService, this.fileService, this.interactiveService, this.batchRepository, mockReportService
        );

        final ResponseEntity<Map<String, Object>> response = Assertions.assertDoesNotThrow(() -> testController.getStatusStream(null, 0, 0));
        Assertions.assertEquals(200, response.getStatusCode().value());
        final Map<String, Object> body = response.getBody();
        Assertions.assertNotNull(body);
        @SuppressWarnings("unchecked")
        final Map<String, Object> statusObj = (Map<String, Object>) body.get("status");
        Assertions.assertNotNull(statusObj);
        Assertions.assertEquals(0, statusObj.get("failed"));
        Assertions.assertEquals(0, statusObj.get("passed"));
    }

    @Test
    public final void testGetStatusStreamIncludesAiDrivenPassedCount()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        Mockito.when(mockQueueService.getCurrentRunId()).thenReturn("run_ai_test");
        Mockito.when(mockQueueService.isRunningQueue()).thenReturn(false);

        final AuraReportDataService mockReportService = Mockito.mock(AuraReportDataService.class);
        final TestRunEntity activeEntity = new TestRunEntity();
        activeEntity.setId("run_ai_test");
        activeEntity.setStatus("COMPLETED");
        activeEntity.setTotalTests(2);
        activeEntity.setRunningCount(0);
        activeEntity.setPassedCount(2);
        activeEntity.setPassedAiCount(1);

        Mockito.when(mockReportService.getAllRuns()).thenReturn(List.of(activeEntity));

        final AuraTestQueueController testController = new AuraTestQueueController(
            mockQueueService, this.fileService, this.interactiveService, this.batchRepository, mockReportService
        );

        final ResponseEntity<Map<String, Object>> response = testController.getStatusStream(null, 0, 0);
        Assertions.assertEquals(200, response.getStatusCode().value());
        final Map<String, Object> body = response.getBody();
        Assertions.assertNotNull(body);
        @SuppressWarnings("unchecked")
        final Map<String, Object> statusObj = (Map<String, Object>) body.get("status");
        Assertions.assertNotNull(statusObj);
        Assertions.assertEquals(2, statusObj.get("passed"));
        Assertions.assertEquals(0, statusObj.get("failed"));
        Assertions.assertEquals(2, statusObj.get("executedCount"));
        Assertions.assertEquals(2, statusObj.get("scheduledCount"));
    }

    @Test
    public final void testQueueRunTagsAddRemoveClear()
    {
        final Model model = new ConcurrentModel();

        // 1. Add single tag
        final HttpServletRequest addReq1 = Mockito.mock(HttpServletRequest.class);
        Mockito.when(addReq1.getParameter("key")).thenReturn("Environment");
        Mockito.when(addReq1.getParameter("value")).thenReturn("Staging");
        Mockito.when(addReq1.getParameterNames()).thenReturn(Collections.enumeration(List.of("key", "value")));
        controller.addQueueTag("Environment", "Staging", addReq1, model);

        Assertions.assertTrue(controller.getRunTags().containsKey("Environment"));
        Assertions.assertEquals(List.of("Staging"), controller.getRunTags().get("Environment"));

        // 2. Append value to existing tag key
        final HttpServletRequest addReq2 = Mockito.mock(HttpServletRequest.class);
        Mockito.when(addReq2.getParameter("key")).thenReturn("Environment");
        Mockito.when(addReq2.getParameter("value")).thenReturn("Production");
        Mockito.when(addReq2.getParameterNames()).thenReturn(Collections.enumeration(List.of("key", "value")));
        controller.addQueueTag("Environment", "Production", addReq2, model);

        Assertions.assertEquals(List.of("Staging", "Production"), controller.getRunTags().get("Environment"));

        // 3. Add comma-separated values
        final HttpServletRequest addReq3 = Mockito.mock(HttpServletRequest.class);
        Mockito.when(addReq3.getParameter("key")).thenReturn("Release");
        Mockito.when(addReq3.getParameter("value")).thenReturn("2026.10, smoke");
        Mockito.when(addReq3.getParameterNames()).thenReturn(Collections.enumeration(List.of("key", "value")));
        controller.addQueueTag("Release", "2026.10, smoke", addReq3, model);

        Assertions.assertEquals(List.of("2026.10", "smoke"), controller.getRunTags().get("Release"));

        // 4. Remove a specific value
        final HttpServletRequest remReq1 = Mockito.mock(HttpServletRequest.class);
        Mockito.when(remReq1.getParameter("key")).thenReturn("Environment");
        Mockito.when(remReq1.getParameter("value")).thenReturn("Staging");
        Mockito.when(remReq1.getParameterNames()).thenReturn(Collections.enumeration(List.of("key", "value")));
        controller.removeQueueTag("Environment", "Staging", remReq1, model);

        Assertions.assertEquals(List.of("Production"), controller.getRunTags().get("Environment"));

        // 5. Remove an entire tag key when value is blank/null
        final HttpServletRequest remReq2 = Mockito.mock(HttpServletRequest.class);
        Mockito.when(remReq2.getParameter("key")).thenReturn("Release");
        Mockito.when(remReq2.getParameterNames()).thenReturn(Collections.enumeration(List.of("key")));
        controller.removeQueueTag("Release", null, remReq2, model);

        Assertions.assertFalse(controller.getRunTags().containsKey("Release"));

        // 6. Clear all tags
        controller.clearQueueTags(model);
        Assertions.assertTrue(controller.getRunTags().isEmpty());
    }

    @Test
    public final void testStartExecutionPropagatesRunTagsToQueueService()
    {
        final AuraQueueService mockQueueService = Mockito.mock(AuraQueueService.class);
        final AuraTestQueueController testController = new AuraTestQueueController(
            mockQueueService, this.fileService, this.interactiveService, this.batchRepository, this.reportDataService
        );

        // Add a tag to queue
        final HttpServletRequest addReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(addReq.getParameter("key")).thenReturn("Area");
        Mockito.when(addReq.getParameter("value")).thenReturn("Checkout");
        Mockito.when(addReq.getParameterNames()).thenReturn(Collections.enumeration(List.of("key", "value")));
        testController.addQueueTag("Area", "Checkout", addReq, new ConcurrentModel());

        // Put a dataset in queue
        testController.getRunQueue().add(new DatasetSelection("test.yaml", "d1"));

        final HttpServletRequest runReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(runReq.getParameterNames()).thenReturn(Collections.emptyEnumeration());

        testController.startExecution(runReq, new ConcurrentModel());

        final ArgumentCaptor<RunRequest> captor = ArgumentCaptor.forClass(RunRequest.class);
        Mockito.verify(mockQueueService).executeQueue(captor.capture(), Mockito.anyInt());

        final RunRequest passedReq = captor.getValue();
        Assertions.assertNotNull(passedReq);
        Assertions.assertNotNull(passedReq.tags);
        Assertions.assertTrue(passedReq.tags.containsKey("Area"));
        Assertions.assertEquals(List.of("Checkout"), passedReq.tags.get("Area"));
    }

    @Test
    public final void testQueueAndSelectionTemplatesDoNotContainSaveQueueAsBatchButtons()
    {
        final SpringTemplateEngine engine = new SpringTemplateEngine();
        final ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        engine.setTemplateResolver(resolver);

        final Context context = new Context();
        context.setVariable("executionMode", "AUTO");
        context.setVariable("headless", true);
        context.setVariable("video", false);
        context.setVariable("interactive", false);
        context.setVariable("queue", List.of(new DatasetSelection("test.yaml", "d1")));
        context.setVariable("totalRuns", 1);
        context.setVariable("running", false);
        context.setVariable("activeEditingFile", null);
        context.setVariable("runTags", Map.of("Environment", List.of("Staging")));

        // Check queue fragment configPanel
        final String queueHtml = engine.process("fragments/queue", Collections.singleton("configPanel"), context);
        Assertions.assertNotNull(queueHtml);
        Assertions.assertFalse(queueHtml.contains("saveQueueAsBatchBtn"),
                "queue config panel must not contain saveQueueAsBatchBtn");
        Assertions.assertTrue(queueHtml.contains("addRunTagConfigBtn"),
                "queue config panel must contain addRunTagConfigBtn");
        Assertions.assertTrue(queueHtml.contains("Environment: Staging"),
                "queue config panel must render tag chips");

        // Check queue fragment queueListContainerContent
        final String queueListHtml = engine.process("fragments/queue", Collections.singleton("queueListContainerContent"), context);
        Assertions.assertNotNull(queueListHtml);
        Assertions.assertFalse(queueListHtml.contains("saveQueueAsBatchBtn"),
                "queue list container must not contain saveQueueAsBatchBtn");
        Assertions.assertFalse(queueListHtml.contains("addQueueTagBtn"),
                "queue list container must not contain redundant addQueueTagBtn");
        Assertions.assertFalse(queueListHtml.contains("configPanel"),
                "queueListContainerContent must not contain configPanel to prevent UI duplication in the middle column");
        Assertions.assertFalse(queueListHtml.contains("browserProfilesScrollContainer"),
                "queueListContainerContent must not contain browser profiles container");
    }

    @Test
    public final void testGetConfigPanelReturnsConfigPanelFragment()
    {
        final Model model = new ConcurrentModel();
        final String viewName = controller.getConfigPanel(model);
        Assertions.assertEquals("fragments/queue :: configPanel", viewName);
        Assertions.assertNotNull(model.getAttribute("globalBrowserProfiles"));
        Assertions.assertNotNull(model.getAttribute("runTags"));
    }

    @Test
    public final void testToggleFolderSelectsAllDescendants()
    {
        final DatasetDto d1 = new DatasetDto("admin", "Admin", false);
        final DatasetDto d2 = new DatasetDto("user", "User", false);
        final YamlFileDto file1 = new YamlFileDto("smoke/LoginTest.yaml", List.of(d1, d2));

        final DatasetDto d3 = new DatasetDto("default", "Default", false);
        final YamlFileDto file2 = new YamlFileDto("smoke/sub/CheckTest.yaml", List.of(d3));

        final DatasetDto d4 = new DatasetDto("item1", "Item 1", false);
        final YamlFileDto otherFile = new YamlFileDto("checkout/CartTest.yaml", List.of(d4));

        Mockito.when(this.fileService.getYamlFilesList()).thenReturn(List.of(file1, file2, otherFile));

        final HttpServletRequest req = Mockito.mock(HttpServletRequest.class);
        Mockito.when(req.getParameter("folder")).thenReturn("smoke");
        Mockito.when(req.getParameterNames()).thenReturn(Collections.enumeration(List.of("folder")));

        final Model model = new ConcurrentModel();
        final String viewName = this.controller.toggleFolderQueue(req, model);

        Assertions.assertEquals("fragments/queue :: queueListContainerContent", viewName);
        final List<DatasetSelection> queue = this.controller.getSelectedQueue();
        Assertions.assertEquals(3, queue.size(), "All datasets in smoke folder and subfolders must be selected");
        Assertions.assertTrue(queue.stream().anyMatch(s -> "smoke/LoginTest.yaml".equals(s.file) && "admin".equals(s.id)));
        Assertions.assertTrue(queue.stream().anyMatch(s -> "smoke/LoginTest.yaml".equals(s.file) && "user".equals(s.id)));
        Assertions.assertTrue(queue.stream().anyMatch(s -> "smoke/sub/CheckTest.yaml".equals(s.file) && "default".equals(s.id)));
        Assertions.assertFalse(queue.stream().anyMatch(s -> "checkout/CartTest.yaml".equals(s.file)));
    }

    @Test
    public final void testToggleFolderDeselectsAllWhenAlreadySelected()
    {
        final DatasetDto d1 = new DatasetDto("admin", "Admin", false);
        final YamlFileDto file1 = new YamlFileDto("smoke/LoginTest.yaml", List.of(d1));

        Mockito.when(this.fileService.getYamlFilesList()).thenReturn(List.of(file1));

        final HttpServletRequest req1 = Mockito.mock(HttpServletRequest.class);
        Mockito.when(req1.getParameter("folder")).thenReturn("smoke");
        Mockito.when(req1.getParameterNames()).thenReturn(Collections.enumeration(List.of("folder")));

        final Model model1 = new ConcurrentModel();
        this.controller.toggleFolderQueue(req1, model1);
        Assertions.assertEquals(1, this.controller.getSelectedQueue().size());

        final HttpServletRequest req2 = Mockito.mock(HttpServletRequest.class);
        Mockito.when(req2.getParameter("folder")).thenReturn("smoke");
        Mockito.when(req2.getParameterNames()).thenReturn(Collections.enumeration(List.of("folder")));

        final Model model2 = new ConcurrentModel();
        this.controller.toggleFolderQueue(req2, model2);
        Assertions.assertTrue(this.controller.getSelectedQueue().isEmpty(), "Queue should be empty after toggling off");
    }

    @Test
    public final void testToggleFolderExplicitCheckedParam()
    {
        final DatasetDto d1 = new DatasetDto("admin", "Admin", false);
        final YamlFileDto file1 = new YamlFileDto("smoke/LoginTest.yaml", List.of(d1));

        Mockito.when(this.fileService.getYamlFilesList()).thenReturn(List.of(file1));

        final HttpServletRequest deselectReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(deselectReq.getParameter("folder")).thenReturn("smoke");
        Mockito.when(deselectReq.getParameter("checked")).thenReturn("false");
        Mockito.when(deselectReq.getParameterNames()).thenReturn(Collections.enumeration(List.of("folder", "checked")));

        final Model model1 = new ConcurrentModel();
        this.controller.toggleFolderQueue(deselectReq, model1);
        Assertions.assertTrue(this.controller.getSelectedQueue().isEmpty());

        final HttpServletRequest selectReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(selectReq.getParameter("folder")).thenReturn("smoke");
        Mockito.when(selectReq.getParameter("checked")).thenReturn("true");
        Mockito.when(selectReq.getParameterNames()).thenReturn(Collections.enumeration(List.of("folder", "checked")));

        final Model model2 = new ConcurrentModel();
        this.controller.toggleFolderQueue(selectReq, model2);
        Assertions.assertEquals(1, this.controller.getSelectedQueue().size());
    }

    @Test
    public final void testToggleFolderIgnoresErrorFiles()
    {
        final DatasetDto d1 = new DatasetDto("d1", "Dataset 1", false);
        final YamlFileDto validFile = new YamlFileDto("smoke/ValidTest.yaml", List.of(d1));
        final YamlFileDto errorFile = new YamlFileDto("smoke/BrokenTest.yaml", List.of(), true, "Syntax error");

        Mockito.when(this.fileService.getYamlFilesList()).thenReturn(List.of(validFile, errorFile));

        final HttpServletRequest req = Mockito.mock(HttpServletRequest.class);
        Mockito.when(req.getParameter("folder")).thenReturn("smoke");
        Mockito.when(req.getParameterNames()).thenReturn(Collections.enumeration(List.of("folder")));

        final Model model = new ConcurrentModel();
        this.controller.toggleFolderQueue(req, model);

        final List<DatasetSelection> queue = this.controller.getSelectedQueue();
        Assertions.assertEquals(1, queue.size());
        Assertions.assertEquals("smoke/ValidTest.yaml", queue.get(0).file);
    }

    @Test
    public final void testToggleFolderWithSearchQueryOnlySelectsMatchingFiles()
    {
        final DatasetDto d1 = new DatasetDto("login1", "Login 1", false);
        final YamlFileDto loginFile = new YamlFileDto("tests/smoke/LoginTest.yaml", List.of(d1));
        final DatasetDto d2 = new DatasetDto("logout1", "Logout 1", false);
        final YamlFileDto logoutFile = new YamlFileDto("tests/smoke/LogoutTest.yaml", List.of(d2));

        Mockito.when(this.fileService.getYamlFilesList()).thenReturn(List.of(loginFile, logoutFile));
        Mockito.when(this.fileService.getFilteredYamlFilesList("login")).thenReturn(List.of(loginFile));
        Mockito.when(this.fileService.getFilteredYamlFilesList(Mockito.anyList(), Mockito.eq("login"))).thenReturn(List.of(loginFile));

        final HttpServletRequest req = Mockito.mock(HttpServletRequest.class);
        Mockito.when(req.getParameter("folder")).thenReturn("tests/smoke");
        Mockito.when(req.getParameter("q")).thenReturn("login");
        Mockito.when(req.getParameterNames()).thenReturn(Collections.enumeration(List.of("folder", "q")));

        final Model model = new ConcurrentModel();
        this.controller.toggleFolderQueue(req, model);

        final List<DatasetSelection> queue = this.controller.getSelectedQueue();
        Assertions.assertEquals(1, queue.size(), "Only matching files for query 'login' should be queued");
        Assertions.assertEquals("tests/smoke/LoginTest.yaml", queue.get(0).file);
    }

    @Test
    public final void testFolderSelectionStatesCalculatesCorrectTriState()
    {
        final DatasetDto d1 = new DatasetDto("d1", "Dataset 1", false);
        final DatasetDto d2 = new DatasetDto("d2", "Dataset 2", false);
        final YamlFileDto file1 = new YamlFileDto("tests/smoke/LoginTest.yaml", List.of(d1, d2));

        final DatasetDto d3 = new DatasetDto("d3", "Dataset 3", false);
        final YamlFileDto file2 = new YamlFileDto("tests/smoke/LogoutTest.yaml", List.of(d3));

        final DatasetDto d4 = new DatasetDto("d4", "Dataset 4", false);
        final YamlFileDto file3 = new YamlFileDto("tests/checkout/CartTest.yaml", List.of(d4));

        Mockito.when(this.fileService.getYamlFilesList()).thenReturn(List.of(file1, file2, file3));

        // Initial state: nothing queued -> all unchecked
        Map<String, String> states = this.controller.getFolderSelectionStates();
        Assertions.assertEquals("unchecked", states.get("tests"));
        Assertions.assertEquals("unchecked", states.get("tests/smoke"));
        Assertions.assertEquals("unchecked", states.get("tests/checkout"));

        // Queue d1 of LoginTest.yaml
        final DatasetSelection sel1 = new DatasetSelection();
        sel1.file = "tests/smoke/LoginTest.yaml";
        sel1.id = "d1";
        this.controller.getSelectedQueue().add(sel1);

        states = this.controller.getFolderSelectionStates();
        Assertions.assertEquals("indeterminate", states.get("tests"));
        Assertions.assertEquals("indeterminate", states.get("tests/smoke"));
        Assertions.assertEquals("unchecked", states.get("tests/checkout"));

        // Queue d2 of LoginTest and d3 of LogoutTest -> smoke is fully selected
        final DatasetSelection sel2 = new DatasetSelection();
        sel2.file = "tests/smoke/LoginTest.yaml";
        sel2.id = "d2";
        this.controller.getSelectedQueue().add(sel2);

        final DatasetSelection sel3 = new DatasetSelection();
        sel3.file = "tests/smoke/LogoutTest.yaml";
        sel3.id = "d3";
        this.controller.getSelectedQueue().add(sel3);

        states = this.controller.getFolderSelectionStates();
        Assertions.assertEquals("checked", states.get("tests/smoke"));
        Assertions.assertEquals("indeterminate", states.get("tests"));
        Assertions.assertEquals("unchecked", states.get("tests/checkout"));

        // Queue d4 of CartTest -> everything is selected
        final DatasetSelection sel4 = new DatasetSelection();
        sel4.file = "tests/checkout/CartTest.yaml";
        sel4.id = "d4";
        this.controller.getSelectedQueue().add(sel4);

        states = this.controller.getFolderSelectionStates();
        Assertions.assertEquals("checked", states.get("tests/smoke"));
        Assertions.assertEquals("checked", states.get("tests/checkout"));
        Assertions.assertEquals("checked", states.get("tests"));
    }

    @Test
    public final void testSetFolderStatesTriggerSetsHxTriggerHeader()
    {
        final DatasetDto d1 = new DatasetDto("d1", "Dataset 1", false);
        final YamlFileDto file1 = new YamlFileDto("tests/smoke/LoginTest.yaml", List.of(d1));
        Mockito.when(this.fileService.getYamlFilesList()).thenReturn(List.of(file1));

        final HttpServletRequest req = Mockito.mock(HttpServletRequest.class);
        Mockito.when(req.getParameter("folder")).thenReturn("tests/smoke");
        Mockito.when(req.getParameterNames()).thenReturn(Collections.enumeration(List.of("folder")));

        final HttpServletResponse resp = Mockito.mock(HttpServletResponse.class);
        final Model model = new ConcurrentModel();

        this.controller.toggleFolderQueue(req, resp, model);

        Mockito.verify(resp).setHeader(Mockito.eq("HX-Trigger"), Mockito.contains("folderStatesUpdated"));
        Mockito.verify(resp).setHeader(Mockito.eq("HX-Trigger"), Mockito.contains("folderTotalsUpdated"));
    }

    @Test
    public final void testGetFolderTotalDatasets()
    {
        final DatasetDto d1 = new DatasetDto("d1", "Dataset 1", false);
        final DatasetDto d2 = new DatasetDto("d2", "Dataset 2", false);
        final YamlFileDto file1 = new YamlFileDto("tests/smoke/LoginTest.yaml", List.of(d1, d2));

        final DatasetDto d3 = new DatasetDto("d3", "Dataset 3", false);
        final YamlFileDto file2 = new YamlFileDto("tests/smoke/LogoutTest.yaml", List.of(d3));

        final DatasetDto d4 = new DatasetDto("d4", "Dataset 4", false);
        final YamlFileDto file3 = new YamlFileDto("tests/checkout/CartTest.yaml", List.of(d4));

        Mockito.when(this.fileService.getYamlFilesList()).thenReturn(List.of(file1, file2, file3));

        final Map<String, Integer> totals = this.controller.getFolderTotalDatasets();
        Assertions.assertEquals(4, totals.get("tests"));
        Assertions.assertEquals(3, totals.get("tests/smoke"));
        Assertions.assertEquals(1, totals.get("tests/checkout"));

        final String json = this.controller.getFolderTotalDatasetsJson();
        Assertions.assertTrue(json.contains("\"tests\":4"));
        Assertions.assertTrue(json.contains("\"tests/smoke\":3"));
        Assertions.assertTrue(json.contains("\"tests/checkout\":1"));
    }

    @Test
    public final void testGetFolderSelectionStatesWithWholeFileSelection()
    {
        final DatasetDto d1 = new DatasetDto("d1", "Dataset 1", false);
        final DatasetDto d2 = new DatasetDto("d2", "Dataset 2", false);
        final YamlFileDto file1 = new YamlFileDto("tests/smoke/LoginTest.yaml", List.of(d1, d2));
        final YamlFileDto file2 = new YamlFileDto("tests/smoke/LogoutTest.yaml", List.of());

        Mockito.when(this.fileService.getYamlFilesList()).thenReturn(List.of(file1, file2));

        final DatasetSelection sel1 = new DatasetSelection();
        sel1.file = "tests/smoke/LoginTest.yaml";
        sel1.id = "";
        this.controller.getSelectedQueue().add(sel1);

        Map<String, String> states = this.controller.getFolderSelectionStates();
        Assertions.assertEquals("indeterminate", states.get("tests"));
        Assertions.assertEquals("indeterminate", states.get("tests/smoke"));

        final DatasetSelection sel2 = new DatasetSelection();
        sel2.file = "tests/smoke/LogoutTest.yaml";
        sel2.id = null;
        this.controller.getSelectedQueue().add(sel2);

        states = this.controller.getFolderSelectionStates();
        Assertions.assertEquals("checked", states.get("tests"));
        Assertions.assertEquals("checked", states.get("tests/smoke"));
    }

    @Test
    public final void testToggleFolderQueueWithExistingWholeFileSelection()
    {
        final DatasetDto d1 = new DatasetDto("d1", "Dataset 1", false);
        final DatasetDto d2 = new DatasetDto("d2", "Dataset 2", false);
        final YamlFileDto file1 = new YamlFileDto("tests/smoke/LoginTest.yaml", List.of(d1, d2));

        Mockito.when(this.fileService.getYamlFilesList()).thenReturn(List.of(file1));

        final DatasetSelection wildcard = new DatasetSelection();
        wildcard.file = "tests/smoke/LoginTest.yaml";
        wildcard.id = "";
        this.controller.getSelectedQueue().add(wildcard);

        final HttpServletRequest req = Mockito.mock(HttpServletRequest.class);
        Mockito.when(req.getParameter("folder")).thenReturn("tests/smoke");
        Mockito.when(req.getParameterNames()).thenReturn(Collections.enumeration(List.of("folder")));

        final Model model = new ConcurrentModel();
        this.controller.toggleFolderQueue(req, model);

        final List<DatasetSelection> queue = this.controller.getSelectedQueue();
        Assertions.assertTrue(queue.isEmpty(), "Folder should be deselected without duplicate dataset entries added");
    }

    @Test
    public final void testToggleFolderQueueWithDatasetSpecificFilter()
    {
        final DatasetDto d1 = new DatasetDto("valid-user", "Login as Valid User", false);
        final DatasetDto d2 = new DatasetDto("admin-user", "Login as Admin User", false);
        final YamlFileDto file1 = new YamlFileDto("tests/smoke/LoginTest.yaml", List.of(d1, d2));

        Mockito.when(this.fileService.getYamlFilesList()).thenReturn(List.of(file1));
        Mockito.when(this.fileService.getFilteredYamlFilesList(Mockito.anyList(), Mockito.eq("admin"))).thenReturn(List.of(file1));

        final HttpServletRequest req = Mockito.mock(HttpServletRequest.class);
        Mockito.when(req.getParameter("folder")).thenReturn("tests/smoke");
        Mockito.when(req.getParameter("q")).thenReturn("admin");
        Mockito.when(req.getParameterNames()).thenReturn(Collections.enumeration(List.of("folder", "q")));

        final Model model = new ConcurrentModel();
        this.controller.toggleFolderQueue(req, model);

        final List<DatasetSelection> queue = this.controller.getSelectedQueue();
        Assertions.assertEquals(1, queue.size(), "Only matching dataset 'admin-user' should be queued");
        Assertions.assertEquals("admin-user", queue.get(0).id);
        Assertions.assertEquals("tests/smoke/LoginTest.yaml", queue.get(0).file);
    }

    @Test
    public final void testStopExecutionHaltsQueueAndReturnsRunControls()
    {
        final Model model = new ConcurrentModel();
        final String view = this.controller.stopExecution(model);

        Assertions.assertEquals("fragments/queue :: runControls", view);
        Assertions.assertTrue(this.queueService.isManuallyStopped(),
                "AuraQueueService must be flagged as manually stopped after controller stopExecution is invoked");
        Assertions.assertEquals(Boolean.FALSE, model.getAttribute("running"),
                "Model 'running' attribute must be false");
    }

    @Test
    public final void testQueueTemplateRendersStopExecutionButtonAttributes()
    {
        final SpringTemplateEngine engine = new SpringTemplateEngine();
        final ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        engine.setTemplateResolver(resolver);

        // Case 1: Running state -> stop button should have d-flex and onclick="stopQueue()" without duplicate hx-post="/api/stop"
        final Context contextRunning = new Context();
        contextRunning.setVariable("running", true);
        contextRunning.setVariable("queue", List.of());
        contextRunning.setVariable("totalRuns", 0);
        contextRunning.setVariable("activeEditingFile", null);

        final String htmlRunning = engine.process("fragments/queue", Collections.singleton("runControlsContent"), contextRunning);
        Assertions.assertNotNull(htmlRunning);
        Assertions.assertTrue(htmlRunning.contains("id=\"stopQueueBtn\""), "Fragment must contain stopQueueBtn");
        Assertions.assertTrue(htmlRunning.contains("onclick=\"stopQueue()\""), "stopQueueBtn must contain onclick=\"stopQueue()\"");
        Assertions.assertFalse(htmlRunning.contains("hx-post=\"/api/stop\""), "stopQueueBtn must not duplicate POST /api/stop via hx-post");
        Assertions.assertTrue(htmlRunning.contains("Stop Execution"), "stopQueueBtn must have 'Stop Execution' label");
        Assertions.assertTrue(htmlRunning.contains("d-flex"), "stopQueueBtn must be visible (d-flex) when running");

        // Case 2: Idle state -> stop button should have d-none
        final Context contextIdle = new Context();
        contextIdle.setVariable("running", false);
        contextIdle.setVariable("queue", List.of());
        contextIdle.setVariable("totalRuns", 0);
        contextIdle.setVariable("activeEditingFile", null);

        final String htmlIdle = engine.process("fragments/queue", Collections.singleton("runControlsContent"), contextIdle);
        Assertions.assertNotNull(htmlIdle);
        Assertions.assertTrue(htmlIdle.contains("d-none"), "stopQueueBtn must be hidden (d-none) when not running");
    }

    @Test
    public final void testManuallyStoppedSuppressesRunningInStatusStream()
    {
        final AuraQueueService queueSpy = Mockito.spy(this.queueService);
        Mockito.doReturn("run-stop-test").when(queueSpy).getCurrentRunId();
        final AuraTestQueueController testController = new AuraTestQueueController(
            queueSpy, this.fileService, this.interactiveService, this.batchRepository, this.reportDataService
        );

        final TestRunEntity runEntity = new TestRunEntity(
            "run-stop-test", "SmokeBatch", "IN_PROGRESS", "queue", "dev", "en_US", "chrome", "15:00", System.currentTimeMillis()
        );
        Mockito.when(reportDataService.getAllRuns()).thenReturn(List.of(runEntity));
        Mockito.when(reportDataService.isRunCurrentlyActiveOnDisk("run-stop-test")).thenReturn(true);

        // Case 1: Not manually stopped -> reports running = true
        queueSpy.setManuallyStopped(false);
        final ResponseEntity<Map<String, Object>> res1 = testController.getStatusStream("client-1", 0, 0);
        final Map<?, ?> statusMap1 = (Map<?, ?>) res1.getBody().get("status");
        Assertions.assertEquals(Boolean.TRUE, statusMap1.get("running"), "Status stream must report running=true when active on disk and not stopped");

        // Case 2: Manually stopped for this run -> reports running = false
        queueSpy.setManuallyStopped(true);
        final ResponseEntity<Map<String, Object>> res2 = testController.getStatusStream("client-1", 0, 0);
        final Map<?, ?> statusMap2 = (Map<?, ?>) res2.getBody().get("status");
        Assertions.assertEquals(Boolean.FALSE, statusMap2.get("running"), "Status stream must report running=false when manually stopped for this run");

        // Case 3: A different run started on disk is NOT suppressed by an old stopped run
        final TestRunEntity diffRunEntity = new TestRunEntity(
            "run-new-cli", "CliBatch", "IN_PROGRESS", "cli", "dev", "en_US", "chrome", "15:05", System.currentTimeMillis()
        );
        Mockito.when(reportDataService.getAllRuns()).thenReturn(List.of(diffRunEntity));
        Mockito.when(reportDataService.isRunCurrentlyActiveOnDisk("run-new-cli")).thenReturn(true);
        final ResponseEntity<Map<String, Object>> res3 = testController.getStatusStream("client-1", 0, 0);
        final Map<?, ?> statusMap3 = (Map<?, ?>) res3.getBody().get("status");
        Assertions.assertEquals(Boolean.TRUE, statusMap3.get("running"), "A new standalone CLI run must NOT be suppressed by an old stopped queue run");
    }

    @Test
    public final void testStopExecutionCancelsActiveRun()
    {
        final AuraQueueService queueSpy = Mockito.spy(this.queueService);
        Mockito.doReturn("run-abort-123").when(queueSpy).getCurrentRunId();
        final AuraTestQueueController testController = new AuraTestQueueController(
            queueSpy, this.fileService, this.interactiveService, this.batchRepository, this.reportDataService
        );

        final Model model = new ConcurrentModel();
        testController.stopExecution(model);

        Assertions.assertTrue(queueSpy.isManuallyStopped(), "queueService must be set to manuallyStopped");
        Mockito.verify(reportDataService).cancelRun("run-abort-123");
    }

    @Test
    public final void testStopExecutionCancelsDbInProgressAndDiskActiveRunsWhenCurrentRunIdIsBlank()
    {
        final AuraQueueService queueSpy = Mockito.spy(this.queueService);
        Mockito.doReturn("").when(queueSpy).getCurrentRunId();

        final TestRunEntity inProgressRun = new TestRunEntity(
            "run-post-restart-1", "SmokeBatch", "IN_PROGRESS", "queue", "dev", "en_US", "chrome", "15:00", System.currentTimeMillis()
        );
        final TestRunEntity diskActiveCompletedRun = new TestRunEntity(
            "run-orphan-disk-2", "SmokeBatch", "COMPLETED", "queue", "dev", "en_US", "chrome", "14:55", System.currentTimeMillis() - 10_000L
        );
        final TestRunEntity finishedRun = new TestRunEntity(
            "run-finished-3", "SmokeBatch", "COMPLETED", "queue", "dev", "en_US", "chrome", "14:00", System.currentTimeMillis() - 300_000L
        );

        Mockito.when(this.reportDataService.getAllRuns()).thenReturn(List.of(inProgressRun, diskActiveCompletedRun, finishedRun));
        Mockito.when(this.reportDataService.isRunCurrentlyActiveOnDisk("run-orphan-disk-2")).thenReturn(true);
        Mockito.when(this.reportDataService.isRunCurrentlyActiveOnDisk("run-finished-3")).thenReturn(false);

        final AuraTestQueueController testController = new AuraTestQueueController(
            queueSpy, this.fileService, this.interactiveService, this.batchRepository, this.reportDataService
        );

        final Model model = new ConcurrentModel();
        testController.stopExecution(model);

        Mockito.verify(this.reportDataService).cancelRun("run-post-restart-1");
        Mockito.verify(this.reportDataService).clearRunActiveOnDisk("run-orphan-disk-2");
        Mockito.verify(this.reportDataService, Mockito.never()).cancelRun("run-orphan-disk-2");
        Mockito.verify(this.reportDataService, Mockito.never()).cancelRun("run-finished-3");
        Mockito.verify(this.reportDataService, Mockito.never()).clearRunActiveOnDisk("run-finished-3");
        Assertions.assertEquals(Boolean.FALSE, model.getAttribute("running"));
    }

    @Test
    public final void testLastStoppedRunIdSuppressesRunningInStatusStreamAfterCurrentRunIdClears()
    {
        final AuraQueueService queueSpy = Mockito.spy(this.queueService);
        Mockito.doReturn("").when(queueSpy).getCurrentRunId();
        Mockito.doReturn("run-cleared-after-stop").when(queueSpy).getLastStoppedRunId();
        Mockito.doReturn(true).when(queueSpy).isRunningQueue();
        Mockito.doReturn(true).when(queueSpy).isManuallyStopped();

        final TestRunEntity runEntity = new TestRunEntity(
            "run-cleared-after-stop", "SmokeBatch", "IN_PROGRESS", "queue", "dev", "en_US", "chrome", "15:00", System.currentTimeMillis()
        );
        Mockito.when(this.reportDataService.getAllRuns()).thenReturn(List.of(runEntity));
        Mockito.when(this.reportDataService.isRunCurrentlyActiveOnDisk("run-cleared-after-stop")).thenReturn(true);

        final AuraTestQueueController testController = new AuraTestQueueController(
            queueSpy, this.fileService, this.interactiveService, this.batchRepository, this.reportDataService
        );

        final ResponseEntity<Map<String, Object>> res = testController.getStatusStream("client-1", 0, 0);
        final Map<?, ?> statusMap = (Map<?, ?>) res.getBody().get("status");
        Assertions.assertEquals(Boolean.FALSE, statusMap.get("running"),
            "Status stream must keep running=false for lastStoppedRunId even after currentRunId is cleared");
    }

    @Test
    public final void testStartExecutionRunCurrentWithActiveFileInFileService()
    {
        final AuraQueueService mockQueue = Mockito.mock(AuraQueueService.class);
        final AuraFileService mockFileService = Mockito.mock(AuraFileService.class);
        Mockito.when(mockFileService.getActiveEditingFile()).thenReturn("tests/activeTest.yaml");

        final AuraTestQueueController testController = new AuraTestQueueController(
            mockQueue, mockFileService, this.interactiveService, this.batchRepository, this.reportDataService
        );

        final HttpServletRequest runReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(runReq.getParameter("runCurrent")).thenReturn("true");
        Mockito.when(runReq.getParameterNames()).thenReturn(Collections.enumeration(List.of("runCurrent")));

        testController.startExecution(runReq, new ConcurrentModel());

        final ArgumentCaptor<RunRequest> captor = ArgumentCaptor.forClass(RunRequest.class);
        Mockito.verify(mockQueue).executeQueue(captor.capture(), Mockito.anyInt());

        final RunRequest req = captor.getValue();
        Assertions.assertNotNull(req);
        Assertions.assertEquals(1, req.datasets.size());
        Assertions.assertEquals("tests/activeTest.yaml", req.datasets.get(0).file);
        Assertions.assertNull(req.datasets.get(0).id);
    }

    @Test
    public final void testStartExecutionRunCurrentWithExplicitFileParameter()
    {
        final AuraQueueService mockQueue = Mockito.mock(AuraQueueService.class);
        final AuraFileService mockFileService = Mockito.mock(AuraFileService.class);
        Mockito.when(mockFileService.getActiveEditingFile()).thenReturn("tests/activeOld.yaml");

        final AuraTestQueueController testController = new AuraTestQueueController(
            mockQueue, mockFileService, this.interactiveService, this.batchRepository, this.reportDataService
        );

        final HttpServletRequest runReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(runReq.getParameter("runCurrent")).thenReturn("true");
        Mockito.when(runReq.getParameter("file")).thenReturn("tests/explicitOverride.yaml");
        Mockito.when(runReq.getParameterNames()).thenReturn(Collections.enumeration(List.of("runCurrent", "file")));

        testController.startExecution(runReq, new ConcurrentModel());

        final ArgumentCaptor<RunRequest> captor = ArgumentCaptor.forClass(RunRequest.class);
        Mockito.verify(mockQueue).executeQueue(captor.capture(), Mockito.anyInt());

        final RunRequest req = captor.getValue();
        Assertions.assertNotNull(req);
        Assertions.assertEquals(1, req.datasets.size());
        Assertions.assertEquals("tests/explicitOverride.yaml", req.datasets.get(0).file);
    }

    @Test
    public final void testStartExecutionRunCurrentWithBlankOrNullFileFailsSafely()
    {
        final AuraQueueService mockQueue = Mockito.mock(AuraQueueService.class);
        final AuraFileService mockFileService = Mockito.mock(AuraFileService.class);
        Mockito.when(mockFileService.getActiveEditingFile()).thenReturn("");

        final AuraTestQueueController testController = new AuraTestQueueController(
            mockQueue, mockFileService, this.interactiveService, this.batchRepository, this.reportDataService
        );

        final HttpServletRequest runReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(runReq.getParameter("runCurrent")).thenReturn("true");
        Mockito.when(runReq.getParameterNames()).thenReturn(Collections.enumeration(List.of("runCurrent")));

        testController.startExecution(runReq, new ConcurrentModel());

        Mockito.verify(mockQueue, Mockito.never()).executeQueue(Mockito.any(), Mockito.anyInt());
    }

    @Test
    public final void testStartExecutionRunCurrentExpandsMultipleDatasetsFromYamlFile()
    {
        final AuraQueueService mockQueue = Mockito.mock(AuraQueueService.class);
        final AuraFileService mockFileService = Mockito.mock(AuraFileService.class);
        Mockito.when(mockFileService.getActiveEditingFile()).thenReturn("tests/examples/wikipedia_search.yml");

        final DatasetDto d1 = new DatasetDto("wikipedia_search_example_1", "wikipedia_search_example_1", true);
        final DatasetDto d2 = new DatasetDto("wikipedia_search_example_2", "wikipedia_search_example_2", true);
        final YamlFileDto yamlFile = new YamlFileDto("tests/examples/wikipedia_search.yml", List.of(d1, d2));
        Mockito.when(mockFileService.getYamlFilesList()).thenReturn(List.of(yamlFile));

        final AuraTestQueueController testController = new AuraTestQueueController(
            mockQueue, mockFileService, this.interactiveService, this.batchRepository, this.reportDataService
        );

        final HttpServletRequest runReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(runReq.getParameter("runCurrent")).thenReturn("true");
        Mockito.when(runReq.getParameterNames()).thenReturn(Collections.enumeration(List.of("runCurrent")));

        testController.startExecution(runReq, new ConcurrentModel());

        final ArgumentCaptor<RunRequest> captor = ArgumentCaptor.forClass(RunRequest.class);
        Mockito.verify(mockQueue).executeQueue(captor.capture(), Mockito.anyInt());

        final RunRequest req = captor.getValue();
        Assertions.assertNotNull(req);
        Assertions.assertEquals(2, req.datasets.size());
        Assertions.assertEquals("tests/examples/wikipedia_search.yml", req.datasets.get(0).file);
        Assertions.assertEquals("wikipedia_search_example_1", req.datasets.get(0).id);
        Assertions.assertEquals("tests/examples/wikipedia_search.yml", req.datasets.get(1).file);
        Assertions.assertEquals("wikipedia_search_example_2", req.datasets.get(1).id);
    }

    @Test
    public final void testGetStatusStreamScheduledCountCalculatedWithProfilesAndDatasets()
    {
        final AuraQueueService mockQueue = Mockito.mock(AuraQueueService.class);
        final AuraFileService mockFileService = Mockito.mock(AuraFileService.class);
        final AuraReportDataService mockReportService = Mockito.mock(AuraReportDataService.class);

        Mockito.when(mockQueue.isRunningQueue()).thenReturn(true);
        Mockito.when(mockQueue.getCurrentRunId()).thenReturn("run_test_123");

        final RunRequest req = new RunRequest();
        final DatasetSelection s1 = new DatasetSelection();
        s1.file = "tests/test.yaml";
        s1.id = "d1";
        final DatasetSelection s2 = new DatasetSelection();
        s2.file = "tests/test.yaml";
        s2.id = "d2";
        req.datasets = List.of(s1, s2);
        req.globalBrowserProfiles = List.of("Chrome_1024x768", "Firefox_1024x768");
        Mockito.when(mockQueue.getLastRunRequest()).thenReturn(req);

        final AuraTestQueueController testController = new AuraTestQueueController(
            mockQueue, mockFileService, this.interactiveService, this.batchRepository, mockReportService
        );

        final ResponseEntity<Map<String, Object>> resp = testController.getStatusStream("client-1", 0, 0);
        Assertions.assertNotNull(resp);
        Assertions.assertNotNull(resp.getBody());
        @SuppressWarnings("unchecked")
        final Map<String, Object> statusObj = (Map<String, Object>) resp.getBody().get("status");
        Assertions.assertNotNull(statusObj);
        // 2 datasets * 2 browser profiles = 4 scheduled runs
        Assertions.assertEquals(4, statusObj.get("scheduledCount"));
    }

    @Test
    public final void testQueueTemplateRunCurrentButtonConditionalHidesWhenBlank()
    {
        final SpringTemplateEngine engine = new SpringTemplateEngine();
        final ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        engine.setTemplateResolver(resolver);

        final Context context = new Context();
        context.setVariable("executionMode", "AUTO");
        context.setVariable("headless", true);
        context.setVariable("video", false);
        context.setVariable("interactive", false);
        context.setVariable("queue", Collections.emptyList());
        context.setVariable("totalRuns", 0);
        context.setVariable("running", false);
        context.setVariable("activeEditingFile", "");
        context.setVariable("runTags", Collections.emptyMap());

        final String runControlsHtml = engine.process("fragments/queue", Collections.singleton("runControlsContent"), context);
        Assertions.assertNotNull(runControlsHtml);
        Assertions.assertTrue(runControlsHtml.contains("id=\"runCurrentTestBtn\""));
        // When activeEditingFile is empty string, the button must carry d-none class and NOT d-flex
        Assertions.assertTrue(runControlsHtml.contains("d-none"), "runCurrentTestBtn must be hidden via d-none when activeEditingFile is empty");
    }

    @Test
    public final void testQueueSelectionAndFolderTotalsExcludeNonExecutableYamlFiles()
    {
        final DatasetDto validDs = new DatasetDto("ds1", "Valid DS", true);
        final YamlFileDto validExec = new YamlFileDto("tests/suite/Login.yaml", List.of(validDs));
        final DatasetDto dataDs1 = new DatasetDto("u1", "User 1", true);
        final DatasetDto dataDs2 = new DatasetDto("u2", "User 2", true);
        final YamlFileDto dataOnly = new YamlFileDto("tests/suite/UsersData.yaml", List.of(dataDs1, dataDs2),
            false, null, false, Map.of(), Map.of(), false, 0, "Data-only YAML");
        final YamlFileDto dataFolderOnly = new YamlFileDto("tests/fixtures/OnlyData.yaml", List.of(dataDs1),
            false, null, false, Map.of(), Map.of(), false, 0, "Data-only YAML");

        Mockito.when(fileService.getYamlFilesList()).thenReturn(List.of(validExec, dataOnly, dataFolderOnly));

        // Direct toggle and toggleAll on non-executable file must not add anything
        final HttpServletRequest toggleReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(toggleReq.getParameter("file")).thenReturn("tests/suite/UsersData.yaml");
        Mockito.when(toggleReq.getParameter("id")).thenReturn("u1");
        Mockito.when(toggleReq.getParameterNames()).thenReturn(Collections.enumeration(List.of("file", "id")));
        controller.toggleQueue(toggleReq, new ConcurrentModel());
        Assertions.assertTrue(controller.getRunQueue().isEmpty(), "Non-executable dataset must not be queued");

        final HttpServletRequest toggleAllReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(toggleAllReq.getParameter("file")).thenReturn("tests/suite/UsersData.yaml");
        Mockito.when(toggleAllReq.getParameterNames()).thenReturn(Collections.enumeration(List.of("file")));
        controller.toggleAllQueue(toggleAllReq, Mockito.mock(HttpServletResponse.class), new ConcurrentModel());
        Assertions.assertTrue(controller.getRunQueue().isEmpty(), "toggleAllQueue must ignore non-executable YAML");

        // Folder toggle and totals must count/select only runnable playbooks
        final HttpServletRequest folderReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(folderReq.getParameter("folder")).thenReturn("tests/suite");
        Mockito.when(folderReq.getParameter("checked")).thenReturn("true");
        Mockito.when(folderReq.getParameterNames()).thenReturn(Collections.enumeration(List.of("folder", "checked")));
        controller.toggleFolderQueue(folderReq, Mockito.mock(HttpServletResponse.class), new ConcurrentModel());

        Assertions.assertEquals(1, controller.getRunQueue().size(), "Only runnable file dataset should be queued by folder toggle");
        Assertions.assertEquals("tests/suite/Login.yaml", controller.getRunQueue().get(0).file);

        final Map<String, Integer> totals = controller.getFolderTotalDatasets();
        Assertions.assertEquals(1, totals.get("tests/suite"));
        Assertions.assertFalse(totals.containsKey("tests/fixtures"), "Folder containing only non-executable files should have no runnable total");

        final Map<String, String> folderStates = controller.getFolderSelectionStates();
        Assertions.assertEquals("checked", folderStates.get("tests/suite"));
    }

    @Test
    public final void testExecutionAndBatchRefuseNonExecutableYamlFiles()
    {
        final AuraQueueService mockQueue = Mockito.mock(AuraQueueService.class);
        final AuraFileService mockFileService = Mockito.mock(AuraFileService.class);
        final YamlFileDto dataOnly = new YamlFileDto("tests/data/Users.yaml", List.of(new DatasetDto("u1", "User 1", true)),
            false, null, false, Map.of(), Map.of(), false, 0, "Data-only YAML");
        Mockito.when(mockFileService.getYamlFilesList()).thenReturn(List.of(dataOnly));
        Mockito.when(mockFileService.getActiveEditingFile()).thenReturn("tests/data/Users.yaml");

        final AuraTestQueueController localController = new AuraTestQueueController(
            mockQueue, mockFileService, this.interactiveService, this.batchRepository, this.reportDataService
        );

        // runCurrent on non-executable file must be rejected
        final HttpServletRequest runCurrentReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(runCurrentReq.getParameter("runCurrent")).thenReturn("true");
        Mockito.when(runCurrentReq.getParameterNames()).thenReturn(Collections.enumeration(List.of("runCurrent")));
        localController.startExecution(runCurrentReq, new ConcurrentModel());
        Mockito.verify(mockQueue, Mockito.never()).executeQueue(Mockito.any(), Mockito.anyInt());

        // Queued non-executable item must also be filtered out before executeQueue
        localController.getRunQueue().add(new DatasetSelection("tests/data/Users.yaml", "u1"));
        final HttpServletRequest runQueueReq = Mockito.mock(HttpServletRequest.class);
        Mockito.when(runQueueReq.getParameterNames()).thenReturn(Collections.enumeration(List.of()));
        localController.startExecution(runQueueReq, new ConcurrentModel());
        Mockito.verify(mockQueue, Mockito.never()).executeQueue(Mockito.any(), Mockito.anyInt());

        // saveQueueAsBatch and runBatch must refuse when only non-executable files are present
        final ResponseEntity<Map<String, Object>> saveResp = localController.saveQueueAsBatch("DataBatch", "Staging", "desc");
        Assertions.assertEquals(400, saveResp.getStatusCode().value());

        final TestBatchEntity entity = new TestBatchEntity("DataBatch", "Staging", "desc", "Default", "Chrome", null,
                "[{\"file\":\"tests/data/Users.yaml\",\"id\":\"u1\"}]");
        Mockito.when(batchRepository.findById("DataBatch")).thenReturn(Optional.of(entity));
        localController.getRunQueue().clear();
        final ResponseEntity<Map<String, Object>> runBatchResp = localController.runBatch("DataBatch");
        Assertions.assertEquals(400, runBatchResp.getStatusCode().value());
        Mockito.verify(mockQueue, Mockito.never()).executeQueue(Mockito.any(), Mockito.anyInt());
    }

    @Test
    public final void testQueueTemplateDisablesRunCurrentButtonWhenNonExecutable()
    {
        final SpringTemplateEngine engine = new SpringTemplateEngine();
        final ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        engine.setTemplateResolver(resolver);

        final Context context = new Context();
        context.setVariable("executionMode", "AUTO");
        context.setVariable("headless", true);
        context.setVariable("video", false);
        context.setVariable("interactive", false);
        context.setVariable("queue", Collections.emptyList());
        context.setVariable("totalRuns", 0);
        context.setVariable("running", false);
        context.setVariable("activeEditingFile", "tests/data/Users.yaml");
        context.setVariable("activeEditingFileExecutable", false);
        context.setVariable("runTags", Collections.emptyMap());

        final String runControlsHtml = engine.process("fragments/queue", Collections.singleton("runControlsContent"), context);
        Assertions.assertNotNull(runControlsHtml);
        Assertions.assertTrue(runControlsHtml.contains("id=\"runCurrentTestBtn\""));
        Assertions.assertTrue(runControlsHtml.contains("disabled=\"disabled\"") || runControlsHtml.contains(" disabled"),
                "runCurrentTestBtn must be disabled when activeEditingFileExecutable is false");
    }
}
