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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xceptance.aura.config.AuraManagerProperties;
import com.xceptance.aura.report.dto.RunReportDto;
import com.xceptance.aura.report.dto.TestExecutionDto;
import com.xceptance.aura.report.entity.TestBaseVariationEntity;
import com.xceptance.aura.report.entity.TestRunEntity;
import com.xceptance.aura.report.repository.TestBaseVariationRepository;
import com.xceptance.aura.report.repository.TestRunRepository;
import com.xceptance.aura.report.service.AuraReportDataService;
import com.xceptance.aura.report.service.LocalFolderAttachmentStorageService;
import com.xceptance.aura.report.service.LocalRunJsonStorageService;
import com.xceptance.aura.report.service.RunStorageSyncService;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Integration tests verifying self-contained HTTP result and attachment ingestion
 * via {@link ReportIngestionController} without any shared filesystem with the test runner.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
@SpringBootTest
public class ReportIngestionControllerIntegrationTest
{
    @TempDir
    static Path tempHome;

    @DynamicPropertySource
    static void configureTempHome(final DynamicPropertyRegistry registry)
    {
        registry.add("aura.home", () -> tempHome.toAbsolutePath().toString());
    }

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private TestRunRepository runRepository;

    @Autowired
    private TestBaseVariationRepository variationRepository;

    @Autowired
    private LocalRunJsonStorageService runJsonStorageService;

    @Autowired
    private AuraReportDataService reportDataService;

    private MockMvc mockMvc;

    @BeforeEach
    public void setUp()
    {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
    }

    @Test
    public void testHealthEndpointReportsUp() throws Exception
    {
        mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/health"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.status").value("UP"));
    }

    @Test
    public void testFullRemoteRunIngestionLifecycleAndAttachmentServing() throws Exception
    {
        final String runId = "remote-ci-run-42";

        // 1. Start run with explicit runId (and verify idempotent second start)
        final String startBody = """
            {
              "runId": "remote-ci-run-42",
              "batchName": "CI-Nightly",
              "environment": "STG",
              "triggerSource": "ci"
            }
            """;
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content(startBody))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.runId").value(runId))
            .andExpect(MockMvcResultMatchers.jsonPath("$.status").value("IN_PROGRESS"));

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content(startBody))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.runId").value(runId));

        // 2. Push execution JSON (and verify idempotent retry overwrite)
        final String execBody = """
            {
              "id": "exec-checkout-1",
              "areaName": "Checkout",
              "testClass": "RemoteCheckoutTest",
              "testMethod": "completeOrder",
              "title": "Guest_US",
              "status": "passed",
              "browser": "Chrome_1920x1080",
              "location": "US",
              "durationMs": 2450
            }
            """;
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(execBody))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.status").value("ACCEPTED"));

        final Path persistedExec = tempHome.resolve("storage/runs").resolve(runId)
            .resolve("Checkout").resolve("RemoteCheckoutTest").resolve("exec-checkout-1.json");
        Assertions.assertTrue(Files.exists(persistedExec), "Ingested execution JSON must be persisted on disk");

        // 3. Upload attachment via multipart and verify it is immediately servable via /api/runs/...
        final MockMultipartFile logAttachment = new MockMultipartFile(
            "file",
            "execution.log",
            "text/plain",
            "Step 1: Open homepage\nStep 2: Complete order\n".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(logAttachment)
                .param("testClass", "RemoteCheckoutTest")
                .param("filename", "execution.log"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.status").value("ACCEPTED"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.url").value("/api/runs/" + runId + "/RemoteCheckoutTest/execution.log"));

        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/{testClass}/{filename}", runId, "RemoteCheckoutTest", "execution.log"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("Step 1: Open homepage\nStep 2: Complete order\n"));

        // 4. Reject path traversal on attachment upload
        final MockMultipartFile evilAttachment = new MockMultipartFile(
            "file",
            "../escape.txt",
            "text/plain",
            "bad".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(evilAttachment)
                .param("testClass", "RemoteCheckoutTest")
                .param("filename", "../escape.txt"))
            .andExpect(MockMvcResultMatchers.status().isBadRequest());

        // 5. Finish run and verify run.json + DB state
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/finish", runId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.status").value("COMPLETED"));

        Assertions.assertTrue(runJsonStorageService.hasRunJsonFile(runId), "run.json should be materialized on finish");
        final Optional<TestRunEntity> entityOpt = runRepository.findById(runId);
        Assertions.assertTrue(entityOpt.isPresent());
        Assertions.assertEquals("COMPLETED", entityOpt.get().getStatus());
        Assertions.assertEquals("CI-Nightly", entityOpt.get().getBatchName());
        Assertions.assertEquals(runId, entityOpt.get().getRunJsonPath());

        // 6. Verify the ingested run is rendered in both the batch history UI (/) and run report UI (/run-report)
        mockMvc.perform(MockMvcRequestBuilders.get("/"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string(Matchers.containsString(runId)))
            .andExpect(MockMvcResultMatchers.content().string(Matchers.containsString("CI-Nightly")));

        mockMvc.perform(MockMvcRequestBuilders.get("/run-report").param("runId", runId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string(Matchers.containsString(runId)))
            .andExpect(MockMvcResultMatchers.content().string(Matchers.containsString("RemoteCheckoutTest")))
            .andExpect(MockMvcResultMatchers.content().string(Matchers.containsString("Guest_US")));
    }

    @Test
    public void testExecutionIngestionAutoInitializesMissingRunInDatabase() throws Exception
    {
        final String runId = "remote-auto-init-run-99";
        final String execBody = """
            {
              "id": "exec-auto-1",
              "areaName": "Search",
              "testClass": "SearchTest",
              "testMethod": "searchCatalog",
              "title": "DE_Default",
              "status": "passed",
              "browser": "Chrome",
              "location": "DE",
              "durationMs": 800
            }
            """;
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(execBody))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.status").value("ACCEPTED"));

        final Optional<TestRunEntity> entityOpt = runRepository.findById(runId);
        Assertions.assertTrue(entityOpt.isPresent(), "Run entity must be auto-created when execution arrives without prior /start");
        Assertions.assertEquals(1, entityOpt.get().getTotalTests());

        mockMvc.perform(MockMvcRequestBuilders.get("/"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string(Matchers.containsString(runId)));

        mockMvc.perform(MockMvcRequestBuilders.get("/run-report").param("runId", runId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string(Matchers.containsString("SearchTest")))
            .andExpect(MockMvcResultMatchers.content().string(Matchers.containsString("DE_Default")));
    }

    @Test
    public void testAreaNameAndNestedAttachmentUploadAndServing() throws Exception
    {
        final Properties mainProps = new Properties();
        final Path mainPropsPath = Files.exists(Path.of("src/main/resources/application.properties"))
            ? Path.of("src/main/resources/application.properties")
            : Path.of("aura-manager/src/main/resources/application.properties");
        try (final InputStream in = Files.newInputStream(mainPropsPath))
        {
            mainProps.load(in);
        }
        Assertions.assertEquals("250MB", mainProps.getProperty("spring.servlet.multipart.max-file-size"));
        Assertions.assertEquals("250MB", mainProps.getProperty("spring.servlet.multipart.max-request-size"));

        final String runId = "remote-nested-att-run-7";
        final MockMultipartFile nestedScreenshot = new MockMultipartFile(
            "file",
            "step1.png",
            "image/png",
            "fake-png-content".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(nestedScreenshot)
                .param("areaName", "Checkout")
                .param("testClass", "NestedUiTest")
                .param("filename", "screenshots/step1.png"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.status").value("ACCEPTED"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.url").value("/api/runs/" + runId + "/NestedUiTest/screenshots/step1.png?area=Checkout"));

        final Path expectedFile = tempHome.resolve("storage/runs")
            .resolve(runId)
            .resolve("Checkout")
            .resolve("NestedUiTest")
            .resolve("screenshots")
            .resolve("step1.png");
        Assertions.assertTrue(Files.exists(expectedFile), "Attachment with areaName and nested path must persist on disk");

        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/{testClass}/screenshots/step1.png", runId, "NestedUiTest"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("fake-png-content"));

        final MockMultipartFile traversalFile = new MockMultipartFile(
            "file",
            "escape.txt",
            "text/plain",
            "bad".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(traversalFile)
                .param("areaName", "Checkout")
                .param("testClass", "NestedUiTest")
                .param("filename", "screenshots/../../escape.txt"))
            .andExpect(MockMvcResultMatchers.status().isBadRequest());
    }

    @Test
    public void testSlashContainingTestClassPersistsToDiskAndRetryDoesNotDoubleCountVariation() throws Exception
    {
        final String runId = "remote-slash-dedup-run-11";
        final String initialExec = """
            {
              "id": "exec-slash-1",
              "areaName": "Checkout/Cart",
              "testClass": "tests/checkout/guest.yaml",
              "testMethod": "executeYaml",
              "title": "Guest_US",
              "status": "passed",
              "browser": "Chrome_1920x1080",
              "location": "US",
              "durationMs": 1500
            }
            """;
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(initialExec))
            .andExpect(MockMvcResultMatchers.status().isOk());

        // Simulate post-video re-upload of the same execution
        final String updatedExec = """
            {
              "id": "exec-slash-1",
              "areaName": "Checkout/Cart",
              "testClass": "tests/checkout/guest.yaml",
              "testMethod": "executeYaml",
              "title": "Guest_US",
              "status": "passed",
              "browser": "Chrome_1920x1080",
              "location": "US",
              "durationMs": 1500,
              "videoUrl": "video-1.mp4"
            }
            """;
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(updatedExec))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/finish", runId))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final MockMultipartFile slashAreaLog = new MockMultipartFile(
            "file",
            "execution.log",
            "text/plain",
            "slash area log".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(slashAreaLog)
                .param("areaName", "Checkout/Cart")
                .param("testClass", "tests_checkout_guest.yaml")
                .param("filename", "execution.log"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final Path expectedLog = tempHome.resolve("storage/runs").resolve(runId)
            .resolve("Checkout_Cart").resolve("tests_checkout_guest.yaml").resolve("execution.log");
        Assertions.assertTrue(Files.exists(expectedLog), "Slash-containing areaName attachment must normalize to Checkout_Cart");

        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/{testClass}/execution.log", runId, "tests_checkout_guest.yaml"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("slash area log"));

        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(slashAreaLog)
                .param("areaName", "../evil")
                .param("testClass", "tests_checkout_guest.yaml")
                .param("filename", "execution.log"))
            .andExpect(MockMvcResultMatchers.status().isBadRequest());

        final Path persistedExec = tempHome.resolve("storage/runs").resolve(runId)
            .resolve("Checkout_Cart").resolve("tests_checkout_guest.yaml").resolve("exec-slash-1.json");
        Assertions.assertTrue(Files.exists(persistedExec), "Slash-containing area/class must be sanitized and persisted");
        Assertions.assertTrue(runJsonStorageService.hasRunJsonFile(runId));

        final Optional<TestRunEntity> runOpt = runRepository.findById(runId);
        Assertions.assertTrue(runOpt.isPresent());
        Assertions.assertEquals(1, runOpt.get().getTotalTests());

        final String varId = AuraReportDataService.generateVariationId(
            "tests/checkout/guest.yaml", "executeYaml", "Guest_US", "US", "Chrome_1920x1080"
        );
        final Optional<TestBaseVariationEntity> varOpt = variationRepository.findById(varId);
        Assertions.assertTrue(varOpt.isPresent());
        Assertions.assertEquals(1, varOpt.get().getTotalExecutionsCount(),
            "Replacing an already-ingested execution in the same run must not double-count variation history");
    }

    @Test
    public void testUnsafeRunIdRejectedAcrossAllIngestionEndpoints() throws Exception
    {
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"runId\":\"../escape\"}"))
            .andExpect(MockMvcResultMatchers.status().isBadRequest());

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"runId\":\".\"}"))
            .andExpect(MockMvcResultMatchers.status().isBadRequest());

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", ".")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"bad\",\"status\":\"passed\"}"))
            .andExpect(MockMvcResultMatchers.status().isBadRequest());

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", "bad:run")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"bad\",\"status\":\"passed\"}"))
            .andExpect(MockMvcResultMatchers.status().isBadRequest());

        final MockMultipartFile okFile = new MockMultipartFile("file", "a.txt", "text/plain", "hi".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", ".")
                .file(okFile)
                .param("filename", "a.txt"))
            .andExpect(MockMvcResultMatchers.status().isBadRequest());

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/finish", "."))
            .andExpect(MockMvcResultMatchers.status().isBadRequest());

        Assertions.assertFalse(Files.exists(tempHome.resolve("storage/escape")));
    }

    @Test
    public void testCrossAreaAttachmentDisambiguationAndSlashAreaRunJsonRoundTrip() throws Exception
    {
        final String runId = "remote-cross-area-run-19";
        final String execOne = """
            {
              "id": "exec-area-1",
              "areaName": "Area/One",
              "testClass": "tests/checkout/guest.yaml",
              "testMethod": "executeYaml",
              "title": "Case_One",
              "status": "passed",
              "browser": "Chrome",
              "location": "US"
            }
            """;
        final String execTwo = """
            {
              "id": "exec-area-2",
              "areaName": "Area/Two",
              "testClass": "tests/checkout/guest.yaml",
              "testMethod": "executeYaml",
              "title": "Case_Two",
              "status": "passed",
              "browser": "Chrome",
              "location": "DE"
            }
            """;
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(execOne))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(execTwo))
            .andExpect(MockMvcResultMatchers.status().isOk());

        // Upload attachments using raw slash-containing testClass and areaName
        final MockMultipartFile logOne = new MockMultipartFile("file", "execution.log", "text/plain", "log-from-area-one".getBytes(StandardCharsets.UTF_8));
        final MockMultipartFile logTwo = new MockMultipartFile("file", "execution.log", "text/plain", "log-from-area-two".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(logOne)
                .param("areaName", "Area/One")
                .param("testClass", "tests/checkout/guest.yaml")
                .param("filename", "execution.log"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.url").value("/api/runs/" + runId + "/tests_checkout_guest.yaml/execution.log?area=Area_One"));

        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(logTwo)
                .param("areaName", "Area/Two")
                .param("testClass", "tests/checkout/guest.yaml")
                .param("filename", "execution.log"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/{testClass}/execution.log", runId, "tests_checkout_guest.yaml")
                .param("area", "Area/One"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("log-from-area-one"));

        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/{testClass}/execution.log", runId, "tests_checkout_guest.yaml")
                .param("area", "Area/Two"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("log-from-area-two"));

        // Verify two slash-area folders sharing identical execution filename (console-execution-1.json)
        // round-trip cleanly via buildRunJsonContent + readRunJson without colliding
        final String sharedNameRunId = "slash-shared-exec-filename-20";
        final Path areaOneDir = tempHome.resolve("storage/runs").resolve(sharedNameRunId).resolve("Area_One").resolve("SharedTest");
        final Path areaTwoDir = tempHome.resolve("storage/runs").resolve(sharedNameRunId).resolve("Area_Two").resolve("SharedTest");
        Files.createDirectories(areaOneDir);
        Files.createDirectories(areaTwoDir);
        Files.writeString(areaOneDir.resolve("console-execution-1.json"),
            "{\"id\":\"shared-1\",\"areaName\":\"Area/One\",\"testClass\":\"SharedTest\",\"title\":\"A1\",\"status\":\"passed\"}",
            StandardCharsets.UTF_8);
        Files.writeString(areaTwoDir.resolve("console-execution-1.json"),
            "{\"id\":\"shared-2\",\"areaName\":\"Area/Two\",\"testClass\":\"SharedTest\",\"title\":\"A2\",\"status\":\"passed\"}",
            StandardCharsets.UTF_8);

        final Optional<String> runJsonOpt = runJsonStorageService.readRunJson(sharedNameRunId);
        Assertions.assertTrue(runJsonOpt.isPresent());
        final JsonNode runRoot = new ObjectMapper().readTree(runJsonOpt.get());
        Assertions.assertEquals(2, runRoot.path("summary").path("total").asInt());
        Assertions.assertEquals(2, runRoot.path("executionMetrics").size());
        final Set<String> observedAreas = new HashSet<>();
        runRoot.path("executionMetrics").elements().forEachRemaining(m -> observedAreas.add(m.path("areaName").asText()));
        Assertions.assertTrue(observedAreas.contains("Area/One"));
        Assertions.assertTrue(observedAreas.contains("Area/Two"));

        // Verify a single-level class folder with nested screenshots/ is not misclassified as an area
        final String soloRunId = "solo-class-nested-screenshots-21";
        final Path soloClassDir = tempHome.resolve("storage/runs").resolve(soloRunId).resolve("SoloClass");
        Files.createDirectories(soloClassDir.resolve("screenshots"));
        Files.writeString(soloClassDir.resolve("console-execution-1.json"),
            "{\"id\":\"solo-1\",\"title\":\"Solo\",\"status\":\"passed\"}",
            StandardCharsets.UTF_8);
        Files.writeString(soloClassDir.resolve("screenshots/step1.png"), "png", StandardCharsets.UTF_8);

        final Optional<String> soloJsonOpt = runJsonStorageService.readRunJson(soloRunId);
        Assertions.assertTrue(soloJsonOpt.isPresent());
        final JsonNode soloRoot = new ObjectMapper().readTree(soloJsonOpt.get());
        final JsonNode firstMetric = soloRoot.path("executionMetrics").elements().next();
        Assertions.assertEquals("Default", firstMetric.path("areaName").asText());
        Assertions.assertEquals("SoloClass", firstMetric.path("testClass").asText());
    }

    @Test
    public void testYamlAndFqcnAttachmentResolutionPreservesSimpleNameAndDiskAttachments() throws Exception
    {
        final String runId = "remote-yaml-fqcn-run-31";
        final String yamlExec = """
            {
              "id": "exec-yaml-1",
              "areaName": "Checkout",
              "testClass": "tests/checkout/guest.yaml",
              "testMethod": "executeYaml",
              "title": "Guest_YAML",
              "status": "passed",
              "attachments": [
                { "name": "execution.log", "path": "execution.log", "type": "log", "contentType": "text/plain" }
              ]
            }
            """;
        final String fqcnExec = """
            {
              "id": "exec-fqcn-1",
              "areaName": "Checkout",
              "testClass": "com.example.shop.CheckoutFlowTest",
              "testMethod": "checkout",
              "title": "Guest_Java",
              "status": "passed",
              "attachments": [
                { "name": "execution.log", "path": "execution.log", "type": "log", "contentType": "text/plain" }
              ]
            }
            """;
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(yamlExec))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(fqcnExec))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final MockMultipartFile yamlLog = new MockMultipartFile("file", "execution.log", "text/plain", "yaml-log-bytes".getBytes(StandardCharsets.UTF_8));
        final MockMultipartFile fqcnLog = new MockMultipartFile("file", "execution.log", "text/plain", "fqcn-log-bytes".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(yamlLog)
                .param("areaName", "Checkout")
                .param("testClass", "tests_checkout_guest.yaml")
                .param("filename", "execution.log"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(fqcnLog)
                .param("areaName", "Checkout")
                .param("testClass", "com.example.shop.CheckoutFlowTest")
                .param("filename", "execution.log"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/finish", runId))
            .andExpect(MockMvcResultMatchers.status().isOk());

        // Serving by simple class name (for FQCN) and by sanitized YAML name must both succeed
        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/{testClass}/execution.log", runId, "CheckoutFlowTest")
                .param("area", "Checkout"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("fqcn-log-bytes"));

        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/{testClass}/execution.log", runId, "tests_checkout_guest.yaml")
                .param("area", "Checkout"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("yaml-log-bytes"));

        // Verify report DTO preserves YAML extension and execution details resolve disk attachments with sizes
        final RunReportDto report = reportDataService.getRunReport(runId);
        final TestExecutionDto yamlSummary = report.getExecutions().stream()
            .filter(e -> "exec-yaml-1".equals(e.getId()))
            .findFirst()
            .orElseThrow();
        Assertions.assertEquals("tests/checkout/guest.yaml", yamlSummary.getSimpleClassName());

        final TestExecutionDto yamlDetails = reportDataService.getExecutionDetails(runId, "exec-yaml-1");
        Assertions.assertNotNull(yamlDetails);
        Assertions.assertFalse(yamlDetails.getAttachments().isEmpty(), "YAML execution attachments must resolve on disk");
        Assertions.assertEquals("yaml-log-bytes", yamlDetails.getAttachments().getFirst().getContent());
        Assertions.assertTrue(yamlDetails.getAttachments().getFirst().getSize() > 0L);

        final TestExecutionDto fqcnDetails = reportDataService.getExecutionDetails(runId, "exec-fqcn-1");
        Assertions.assertNotNull(fqcnDetails);
        Assertions.assertFalse(fqcnDetails.getAttachments().isEmpty(), "FQCN execution attachments must resolve on disk");
        Assertions.assertEquals("fqcn-log-bytes", fqcnDetails.getAttachments().getFirst().getContent());
        Assertions.assertTrue(fqcnDetails.getAttachments().getFirst().getSize() > 0L);
    }

    @Test
    public void testExplicitAreaParameterTakesPrecedenceOverFlatClassFile() throws Exception
    {
        final String runId = "remote-area-precedence-32";
        final MockMultipartFile flatLog = new MockMultipartFile("file", "execution.log", "text/plain", "flat-log".getBytes(StandardCharsets.UTF_8));
        final MockMultipartFile areaLog = new MockMultipartFile("file", "execution.log", "text/plain", "checkout-area-log".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(flatLog)
                .param("testClass", "PrecedenceTest")
                .param("filename", "execution.log"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(areaLog)
                .param("areaName", "Checkout")
                .param("testClass", "PrecedenceTest")
                .param("filename", "execution.log"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/{testClass}/execution.log", runId, "PrecedenceTest")
                .param("area", "Checkout"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("checkout-area-log"));

        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/{testClass}/execution.log", runId, "PrecedenceTest"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("flat-log"));
    }

    @Test
    public void testLateExecutionAfterFinishPreservesTotalsAndNullClassDefaultsSafely() throws Exception
    {
        final String runId = "remote-post-finish-33";
        for (int i = 1; i <= 2; i++)
        {
            final String execJson = """
                {
                  "id": "exec-init-%d",
                  "areaName": "Search",
                  "testClass": "LateMergeTest",
                  "testMethod": "m%d",
                  "title": "Case_%d",
                  "status": "passed",
                  "browser": "Chrome",
                  "location": "DE"
                }
                """.formatted(i, i, i);
            mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(execJson))
                .andExpect(MockMvcResultMatchers.status().isOk());
        }

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/finish", runId))
            .andExpect(MockMvcResultMatchers.status().isOk());

        // Late shard arrives after /finish — must NOT wipe DB totalTests down to 1
        final String lateExecJson = """
            {
              "id": "exec-late-3",
              "areaName": "Search",
              "testClass": "LateMergeTest",
              "testMethod": "m3",
              "title": "Case_3",
              "status": "passed",
              "browser": "Chrome",
              "location": "US"
            }
            """;
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(lateExecJson))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final TestRunEntity afterLate = runRepository.findById(runId).orElseThrow();
        Assertions.assertEquals(3, afterLate.getTotalTests(), "Late post-finish execution must refresh DB totalTests immediately without wiping down to 1");
        final RunReportDto immediateReport = reportDataService.getRunReport(runId);
        Assertions.assertEquals(3, immediateReport.getTotalCount(), "Late execution must be visible in report immediately even within same mtime tick");

        // Second /finish recalculates from full disk run (3 total) without double-counting variation 1
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/finish", runId))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final TestRunEntity afterSecondFinish = runRepository.findById(runId).orElseThrow();
        Assertions.assertEquals(3, afterSecondFinish.getTotalTests());
        Assertions.assertEquals(3, afterSecondFinish.getPassedCount());

        final String var1Id = AuraReportDataService.generateVariationId("LateMergeTest", "m1", "Case_1", "DE", "Chrome");
        Assertions.assertEquals(1, variationRepository.findById(var1Id).orElseThrow().getTotalExecutionsCount());

        // Attachment with areaName and null testClass defaults to DefaultClass and returns servable URL with ?area=
        final MockMultipartFile areaOnlyFile = new MockMultipartFile("file", "note.txt", "text/plain", "area-only-note".getBytes(StandardCharsets.UTF_8));
        final String uploadBody = mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(areaOnlyFile)
                .param("areaName", "Search")
                .param("filename", "note.txt"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.url").value("/api/runs/" + runId + "/DefaultClass/note.txt?area=Search"))
            .andReturn()
            .getResponse()
            .getContentAsString();
        final String returnedUrl = new ObjectMapper().readTree(uploadBody).path("url").asText();
        mockMvc.perform(MockMvcRequestBuilders.get(returnedUrl))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("area-only-note"));
    }

    @Test
    public void testExplicitAreaBlocksCrossAreaLeakageWhenMissingButAllowsSyntheticDefaultForFlatRuns() throws Exception
    {
        final String runId = "remote-area-isolation-35";
        final MockMultipartFile areaAVideo = new MockMultipartFile("file", "video-1.mp4", "video/mp4", "area-a-video".getBytes(StandardCharsets.UTF_8));
        final MockMultipartFile areaBLog = new MockMultipartFile("file", "execution.log", "text/plain", "area-b-log".getBytes(StandardCharsets.UTF_8));
        final MockMultipartFile flatLog = new MockMultipartFile("file", "flat.log", "text/plain", "flat-log".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(areaAVideo)
                .param("areaName", "AreaA")
                .param("testClass", "SharedClass")
                .param("filename", "video-1.mp4"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(areaBLog)
                .param("areaName", "AreaB")
                .param("testClass", "SharedClass")
                .param("filename", "execution.log"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(flatLog)
                .param("testClass", "FlatClass")
                .param("filename", "flat.log"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        // Missing video-1.mp4 under AreaB must return 404 instead of leaking AreaA's video
        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/{testClass}/video-1.mp4", runId, "SharedClass")
                .param("area", "AreaB"))
            .andExpect(MockMvcResultMatchers.status().isNotFound());

        // AreaA still serves its own video
        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/{testClass}/video-1.mp4", runId, "SharedClass")
                .param("area", "AreaA"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("area-a-video"));

        // Synthetic default area from UI still resolves flat class files
        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/{testClass}/flat.log", runId, "FlatClass")
                .param("area", "Browsing (default)"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("flat-log"));
    }

    @Test
    public void testNestedNonExecutionJsonAttachmentUnderFlatClassDoesNotTriggerAreaClassification() throws Exception
    {
        final String runId = "remote-nested-json-att-36";
        final String flatExec = """
            {
              "id": "exec-flat-json-1",
              "testClass": "FlatJsonClass",
              "testMethod": "runTest",
              "title": "Case_Flat",
              "status": "passed",
              "attachments": [
                { "name": "payload.json", "path": "debug/payload.json", "type": "json" }
              ]
            }
            """;

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(flatExec))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final MockMultipartFile nestedJson = new MockMultipartFile(
            "file",
            "payload.json",
            "application/json",
            "{\"request\":\"GET /cart\",\"items\":[1,2]}".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(nestedJson)
                .param("testClass", "FlatJsonClass")
                .param("filename", "debug/payload.json"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/finish", runId))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final RunReportDto report = reportDataService.getRunReport(runId);
        Assertions.assertNotNull(report);
        Assertions.assertEquals(1, report.getExecutions().size());
        final TestExecutionDto exec = report.getExecutions().getFirst();
        Assertions.assertEquals("FlatJsonClass", exec.getTestClass());
        Assertions.assertTrue(
            exec.getAreaName() == null || "Default".equalsIgnoreCase(exec.getAreaName()) || "Browsing (default)".equalsIgnoreCase(exec.getAreaName()),
            "FlatJsonClass must not be misclassified as areaName when debug/payload.json exists; got: " + exec.getAreaName()
        );
    }

    @Test
    public void testUploadAttachmentReturns500OnServerIoErrorAnd400OnUnsafePath() throws Exception
    {
        final String runId = "remote-io-error-37";
        final MockMultipartFile badRelative = new MockMultipartFile("file", "note.txt", "text/plain", "data".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(badRelative)
                .param("testClass", "SafeClass")
                .param("filename", "../escape.txt"))
            .andExpect(MockMvcResultMatchers.status().isBadRequest());

        final LocalRunJsonStorageService failingStorage = Mockito.mock(LocalRunJsonStorageService.class);
        Mockito.when(failingStorage.writeRunAttachment(
                Mockito.anyString(),
                Mockito.nullable(String.class),
                Mockito.nullable(String.class),
                Mockito.anyString(),
                Mockito.any(InputStream.class),
                Mockito.any()))
            .thenThrow(new IOException("Simulated disk full"));

        final ReportIngestionController controller = new ReportIngestionController(
            reportDataService,
            Mockito.mock(RunStorageSyncService.class),
            failingStorage
        );
        final ResponseEntity<Map<String, String>> response = controller.uploadAttachment(runId, "Area", "Cls", "shot.png", badRelative);
        Assertions.assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
    }

    @Test
    public void testConcurrentStartRunRequestsWithSameRunIdAreIdempotent() throws Exception
    {
        final String runId = "remote-concurrent-start-34";
        final int threads = 6;
        final CountDownLatch ready = new CountDownLatch(threads);
        final CountDownLatch go = new CountDownLatch(1);
        final ExecutorService pool = Executors.newFixedThreadPool(threads);
        final List<Future<Integer>> futures = new ArrayList<>();
        try
        {
            for (int i = 0; i < threads; i++)
            {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await(5, TimeUnit.SECONDS);
                    return mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/start")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"runId\":\"" + runId + "\",\"batchName\":\"Parallel\",\"environment\":\"STG\"}"))
                        .andReturn()
                        .getResponse()
                        .getStatus();
                }));
            }
            ready.await(5, TimeUnit.SECONDS);
            go.countDown();
            for (final Future<Integer> f : futures)
            {
                Assertions.assertEquals(200, f.get(15, TimeUnit.SECONDS));
            }
        }
        finally
        {
            pool.shutdown();
        }
    }

    @Test
    public void testTagsAreaAtPrefixDefaultAreaMultiBrowserAndYamlTestClassEndToEnd() throws Exception
    {
        final String runId = "remote-tags-area-multibrowser-38";
        // 1. Execution with @-prefixed areaName and "testClass": "yaml" + "playbookFile"
        final String taggedYamlExec = """
            {
              "testClass": "yaml",
              "playbookFile": "tests/checkout/guest.yaml",
              "testName": "tests/checkout/guest.yaml · Guest_US",
              "datasetId": "Guest_US",
              "title": "Guest_US",
              "areaName": "@Checkout",
              "tags": { "area": ["Checkout"] },
              "browser": "Chrome",
              "location": "US",
              "status": "passed",
              "attachments": [
                { "name": "execution.log", "path": "execution.log", "type": "log" }
              ]
            }
            """;
        // 2. Second browser sharing same datasetId ("Guest_US") and tagless (default area)
        final String flatChromeExec = """
            {
              "testClass": "SharedDatasetTest",
              "testMethod": "run",
              "datasetId": "Guest_US",
              "title": "Guest_US",
              "browser": "Chrome",
              "location": "US",
              "status": "passed",
              "attachments": [
                { "name": "video-1.mp4", "path": "video-1.mp4", "type": "video" }
              ]
            }
            """;
        final String flatFirefoxExec = """
            {
              "testClass": "SharedDatasetTest",
              "testMethod": "run",
              "datasetId": "Guest_US",
              "title": "Guest_US",
              "browser": "Firefox",
              "location": "US",
              "status": "passed"
            }
            """;

        for (final String body : List.of(taggedYamlExec, flatChromeExec, flatFirefoxExec))
        {
            mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
                .andExpect(MockMvcResultMatchers.status().isOk());
        }

        // Upload attachments: @Checkout should strip @ and align with Checkout; tagless has no areaName
        final MockMultipartFile yamlLog = new MockMultipartFile("file", "execution.log", "text/plain", "yaml-checkout-log".getBytes(StandardCharsets.UTF_8));
        final MockMultipartFile flatVideo = new MockMultipartFile("file", "video-1.mp4", "video/mp4", "flat-default-video".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(yamlLog)
                .param("areaName", "@Checkout")
                .param("testClass", "tests_checkout_guest.yaml")
                .param("filename", "execution.log"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(flatVideo)
                .param("testClass", "SharedDatasetTest")
                .param("filename", "video-1.mp4"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/finish", runId))
            .andExpect(MockMvcResultMatchers.status().isOk());

        // Multi-browser SharedDatasetTest must NOT overwrite Chrome with Firefox (totalTests == 3)
        final RunReportDto report = reportDataService.getRunReport(runId);
        Assertions.assertEquals(3, report.getTotalCount(), "All 3 executions (including both browsers with same datasetId) must persist");
        Assertions.assertTrue(
            report.getExecutions().stream()
                .anyMatch(e -> "tests/checkout/guest.yaml".equals(e.getTestClass()) && "Checkout".equals(e.getAreaName())),
            "YAML execution must resolve testClass from playbookFile and areaName from tags.area"
        );

        // No spurious <runId>/Default/ folder created on disk
        Assertions.assertFalse(Files.exists(tempHome.resolve("storage/runs").resolve(runId).resolve("Default")));

        // UI queries ?area=Checkout (for yaml testClass resolved from playbookFile) and ?area=Default (for tagless)
        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/{testClass}/execution.log", runId, "tests_checkout_guest.yaml")
                .param("area", "Checkout"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("yaml-checkout-log"));

        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/{testClass}/video-1.mp4", runId, "SharedDatasetTest")
                .param("area", "Default"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("flat-default-video"));

        // 0-byte attachment is accepted (HTTP 200) and saved safely; reserved root metadata filenames are rejected (HTTP 400)
        final MockMultipartFile zeroByteAtt = new MockMultipartFile("file", "empty-marker.log", "text/plain", new byte[0]);
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(zeroByteAtt)
                .param("testClass", "SharedDatasetTest")
                .param("filename", "empty-marker.log"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        for (final String reserved : List.of("run.json", "batch.json", "index-data.json"))
        {
            final MockMultipartFile reservedFile = new MockMultipartFile("file", reserved, "application/json", "{}".getBytes(StandardCharsets.UTF_8));
            mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                    .file(reservedFile)
                    .param("filename", reserved))
                .andExpect(MockMvcResultMatchers.status().isBadRequest());
        }

        // Attached JSON files containing "id" and "status" must NOT become phantom executions or misclassify flat classes as areas
        final String classWithApiPayload = """
            {
              "testClass": "ApiPayloadClassTest",
              "testMethod": "verifyApi",
              "title": "US",
              "browser": "Chrome",
              "location": "US",
              "status": "passed",
              "attachments": [
                { "name": "api/resp.json", "path": "api/resp.json", "type": "json" },
                { "name": "sib.json", "path": "sib.json", "type": "json" }
              ]
            }
            """;
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(classWithApiPayload))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(new MockMultipartFile("file", "resp.json", "application/json", "{\"id\":\"api-1\",\"status\":\"200\"}".getBytes(StandardCharsets.UTF_8)))
                .param("testClass", "ApiPayloadClassTest")
                .param("filename", "api/resp.json"))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(new MockMultipartFile("file", "sib.json", "application/json", "{\"id\":\"sib-1\",\"status\":\"passed\"}".getBytes(StandardCharsets.UTF_8)))
                .param("testClass", "ApiPayloadClassTest")
                .param("filename", "sib.json"))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/finish", runId))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final RunReportDto reportAfterApiAttachments = reportDataService.getRunReport(runId);
        Assertions.assertEquals(4, reportAfterApiAttachments.getTotalCount(), "Attached JSONs with id/status must not create phantom executions");
        Assertions.assertTrue(
            reportAfterApiAttachments.getExecutions().stream()
                .anyMatch(e -> "ApiPayloadClassTest".equals(e.getTestClass()) && "Default".equals(e.getAreaName())),
            "Flat ApiPayloadClassTest with nested api/resp.json must keep Default area and ApiPayloadClassTest class"
        );

        // Orphaned startup CANCELLED run (0 tests, not in liveRunBuffer after restart) rescues back to IN_PROGRESS for >=2 executions and finishes COMPLETED
        final String orphanRunId = "remote-startup-orphan-39";
        final TestRunEntity orphanEntity = new TestRunEntity(
            orphanRunId, "OrphanBatch", "CANCELLED", "remote", "PROD", "US", "Chrome", "Just Now", System.currentTimeMillis()
        );
        orphanEntity.setTotalTests(0);
        runRepository.save(orphanEntity);

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", orphanRunId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(flatChromeExec))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", orphanRunId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(flatFirefoxExec))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/finish", orphanRunId))
            .andExpect(MockMvcResultMatchers.status().isOk());
        final TestRunEntity finishedOrphan = runRepository.findById(orphanRunId).orElseThrow();
        Assertions.assertEquals("COMPLETED", finishedOrphan.getStatus());
        Assertions.assertEquals(2, finishedOrphan.getTotalTests());

        // Finished runs whose execution JSON carried runActive=true must stay COMPLETED immediately after /finish
        // and even when a late detached execution arrives carrying runActive=true within the 120s lease window
        final String runActiveFinishId = "remote-run-active-finish-40";
        final String activeExecOne = """
            {
              "testClass": "ActiveLeaseFinishTest",
              "testMethod": "stepOne",
              "datasetId": "Case1",
              "title": "Case1",
              "browser": "Chrome",
              "location": "US",
              "status": "passed",
              "runActive": true
            }
            """;
        final String activeExecLate = """
            {
              "testClass": "ActiveLeaseFinishTest",
              "testMethod": "stepTwo",
              "datasetId": "Case2",
              "title": "Case2",
              "browser": "Chrome",
              "location": "US",
              "status": "passed",
              "runActive": true
            }
            """;

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runActiveFinishId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(activeExecOne))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/finish", runActiveFinishId))
            .andExpect(MockMvcResultMatchers.status().isOk());

        Assertions.assertFalse(runJsonStorageService.isRunCurrentlyActiveOnDisk(runActiveFinishId),
            "finishRun must clear runActive=true disk lease immediately");
        final TestRunEntity completedImmediately = runRepository.findById(runActiveFinishId).orElseThrow();
        Assertions.assertEquals("COMPLETED", completedImmediately.getStatus(),
            "finishRun must stay COMPLETED even when uploaded execution carried runActive=true");

        final RunReportDto immediateReport = reportDataService.getRunReport(runActiveFinishId);
        Assertions.assertEquals(1, immediateReport.getTotalCount());
        Assertions.assertEquals("COMPLETED", runRepository.findById(runActiveFinishId).orElseThrow().getStatus(),
            "getRunReport within 2 minutes of finishRun must not revert COMPLETED back to IN_PROGRESS");

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runActiveFinishId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(activeExecLate))
            .andExpect(MockMvcResultMatchers.status().isOk());
        Assertions.assertFalse(runJsonStorageService.isRunCurrentlyActiveOnDisk(runActiveFinishId),
            "Late detached execution on COMPLETED run must not re-enable active disk lease");
        final TestRunEntity stillCompleted = runRepository.findById(runActiveFinishId).orElseThrow();
        Assertions.assertEquals("COMPLETED", stillCompleted.getStatus());
        Assertions.assertEquals(2, stillCompleted.getTotalTests());
    }

    @Test
    public void testHardeningCspSandboxWebpCrossPackageDedupReservedIdsAndCancelledPreservation() throws Exception
    {
        // 1. Uploaded .html and .xml carry Content-Security-Policy: sandbox + nosniff; .webp returns image/webp;
        //    /runs/** static handler also carries sandbox + nosniff; cross-package suffix lookup returns 404
        final String secRunId = "remote-security-and-isolation-41";
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"runId\":\"" + secRunId + "\",\"batchName\":\"SecBatch\",\"environment\":\"QA\"}"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", secRunId)
                .file(new MockMultipartFile("file", "page.html", "text/html", "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8)))
                .param("testClass", "com.foo.CheckoutTest")
                .param("filename", "page.html"))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", secRunId)
                .file(new MockMultipartFile("file", "payload.xml", "application/xml", "<root/>".getBytes(StandardCharsets.UTF_8)))
                .param("testClass", "com.foo.CheckoutTest")
                .param("filename", "payload.xml"))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", secRunId)
                .file(new MockMultipartFile("file", "shot.webp", "image/webp", new byte[] { 1, 2, 3 }))
                .param("testClass", "com.foo.CheckoutTest")
                .param("filename", "shot.webp"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/com.foo.CheckoutTest/page.html", secRunId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string("Content-Security-Policy", "sandbox"))
            .andExpect(MockMvcResultMatchers.header().string("X-Content-Type-Options", "nosniff"));

        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/com.foo.CheckoutTest/payload.xml", secRunId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string("Content-Security-Policy", "sandbox"))
            .andExpect(MockMvcResultMatchers.header().string("X-Content-Type-Options", "nosniff"));

        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/com.foo.CheckoutTest/shot.webp", secRunId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().contentType("image/webp"));

        // Cross-package isolation: com.bar.CheckoutTest must NOT fall back to com.foo.CheckoutTest
        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/com.bar.CheckoutTest/shot.webp", secRunId))
            .andExpect(MockMvcResultMatchers.status().isNotFound());

        // Static /runs/** resource handler enforces CSP sandbox and nosniff
        final Path staticHtml = tempHome.resolve("storage/attachments/runs").resolve(secRunId).resolve("static.html");
        Files.createDirectories(staticHtml.getParent());
        Files.writeString(staticHtml, "<html><script>alert(1)</script></html>", StandardCharsets.UTF_8);
        mockMvc.perform(MockMvcRequestBuilders.get("/runs/{runId}/static.html", secRunId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string("Content-Security-Policy", "sandbox"))
            .andExpect(MockMvcResultMatchers.header().string("X-Content-Type-Options", "nosniff"));

        // 2. Variation identity update (running title="default" -> passed title="DataSet #1") must NOT leave phantom skipped execution
        final String dedupRunId = "remote-variation-update-dedup-42";
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", dedupRunId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "testClass": "VariationUpdateTest",
                      "testMethod": "runFlow",
                      "title": "default",
                      "browser": "Chrome",
                      "location": "US",
                      "status": "running",
                      "runActive": true
                    }
                    """))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", dedupRunId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "testClass": "VariationUpdateTest",
                      "testMethod": "runFlow",
                      "title": "DataSet #1",
                      "browser": "Chrome",
                      "location": "US",
                      "status": "passed",
                      "runActive": false
                    }
                    """))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/finish", dedupRunId))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final TestRunEntity dedupFinished = runRepository.findById(dedupRunId).orElseThrow();
        Assertions.assertEquals(1, dedupFinished.getTotalTests(), "Variation update must replace prior disk file instead of creating phantom skipped test");
        Assertions.assertEquals(1, dedupFinished.getPassedCount());
        Assertions.assertEquals(0, dedupFinished.getIgnoredCount());

        // 3. Reserved execution ID ("run"), URL attachments[].path, and relativePath JSON attachment do not drop or crash run
        final String reservedRunId = "remote-reserved-and-url-att-43";
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", reservedRunId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "id": "run",
                      "testClass": "ReservedIdTest",
                      "testMethod": "execute",
                      "title": "Case1",
                      "browser": "Chrome",
                      "location": "US",
                      "status": "passed",
                      "attachments": [
                        { "name": "external", "path": "https://example.com/a?b=1", "type": "link" },
                        { "name": "rel.json", "path": "/api/runs/x/ReservedIdTest/rel.json", "relativePath": "rel.json", "type": "json" }
                      ]
                    }
                    """))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", reservedRunId)
                .file(new MockMultipartFile("file", "rel.json", "application/json", "{\"id\":\"att-rel\",\"status\":\"200\"}".getBytes(StandardCharsets.UTF_8)))
                .param("testClass", "ReservedIdTest")
                .param("filename", "rel.json"))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/finish", reservedRunId))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final RunReportDto reservedReport = reportDataService.getRunReport(reservedRunId);
        Assertions.assertEquals(1, reservedReport.getTotalCount(), "Reserved exec ID must be preserved and relativePath JSON attachment excluded");

        // 4. Late execution on CANCELLED run preserves CANCELLED status in DB and on disk
        final String cancelledRunId = "remote-cancelled-late-44";
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", cancelledRunId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "testClass": "CancelledRunTest",
                      "testMethod": "first",
                      "title": "First",
                      "browser": "Chrome",
                      "location": "US",
                      "status": "passed"
                    }
                    """))
            .andExpect(MockMvcResultMatchers.status().isOk());
        reportDataService.cancelRun(cancelledRunId);
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", cancelledRunId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "testClass": "CancelledRunTest",
                      "testMethod": "second",
                      "title": "Second",
                      "browser": "Chrome",
                      "location": "US",
                      "status": "passed"
                    }
                    """))
            .andExpect(MockMvcResultMatchers.status().isOk());

        Assertions.assertEquals("CANCELLED", runRepository.findById(cancelledRunId).orElseThrow().getStatus());
        final String cancelledRunJson = runJsonStorageService.readRunJson(cancelledRunId).orElseThrow();
        Assertions.assertTrue(cancelledRunJson.contains("\"CANCELLED\""), "Disk run.json must remain CANCELLED after late execution");

        // 5. Auto-generated runIds in same second are unique, and DELETE validates unsafe runId
        final String startRes1 = mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andReturn().getResponse().getContentAsString();
        final String startRes2 = mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andReturn().getResponse().getContentAsString();
        final ObjectMapper mapper = new ObjectMapper();
        final String autoId1 = mapper.readTree(startRes1).get("runId").asText();
        final String autoId2 = mapper.readTree(startRes2).get("runId").asText();
        Assertions.assertNotEquals(autoId1, autoId2, "Auto-generated runIds within the same second must not collide");

        mockMvc.perform(MockMvcRequestBuilders.delete("/api/v1/runs/{runId}", ".."))
            .andExpect(MockMvcResultMatchers.status().isBadRequest());

        // 6. Symlinked class folder escaping run directory returns 404, and ;.pdf matrix param still enforces CSP sandbox
        final Path outsideSecretDir = Files.createTempDirectory("aura-outside-secret");
        final Path outsideSecretFile = outsideSecretDir.resolve("secret.txt");
        Files.writeString(outsideSecretFile, "top-secret", StandardCharsets.UTF_8);
        try
        {
            final Path runStorageDir = tempHome.resolve("storage/runs").resolve(secRunId);
            Files.createDirectories(runStorageDir);
            final Path symlinkClassDir = runStorageDir.resolve("SymlinkClass");
            boolean symlinkCreated = false;
            try
            {
                Files.createSymbolicLink(symlinkClassDir, outsideSecretDir);
                symlinkCreated = true;
            }
            catch (final IOException | UnsupportedOperationException ignored)
            {
            }
            try
            {
                if (symlinkCreated)
                {
                    mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/SymlinkClass/secret.txt", secRunId))
                        .andExpect(MockMvcResultMatchers.status().isNotFound());
                }
            }
            finally
            {
                Files.deleteIfExists(symlinkClassDir);
            }
        }
        finally
        {
            Files.deleteIfExists(outsideSecretFile);
            Files.deleteIfExists(outsideSecretDir);
        }

        mockMvc.perform(MockMvcRequestBuilders.get("/runs/{runId}/static.html;.pdf", secRunId))
            .andExpect(MockMvcResultMatchers.header().string("Content-Security-Policy", "sandbox"));
    }

    @Test
    public void testCspSandboxScopedToStaticRunResourcesOnly() throws Exception
    {
        final String runId = "csp-scope-run-1";
        final Path staticDir = tempHome.resolve("storage/attachments/runs").resolve(runId);
        Files.createDirectories(staticDir);
        Files.writeString(staticDir.resolve("static.html"), "<html><body>hi</body></html>", StandardCharsets.UTF_8);
        Files.writeString(staticDir.resolve("doc.pdf"), "%PDF-1.4", StandardCharsets.UTF_8);

        mockMvc.perform(MockMvcRequestBuilders.post("/runs/refresh"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().doesNotExist("Content-Security-Policy"));

        mockMvc.perform(MockMvcRequestBuilders.get("/runs/{runId}/static.html", runId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(MockMvcResultMatchers.header().string("Content-Security-Policy", "sandbox"));

        mockMvc.perform(MockMvcRequestBuilders.get("/runs/{runId}/doc.pdf", runId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(MockMvcResultMatchers.header().doesNotExist("Content-Security-Policy"));
    }

    @Test
    public void testAreaNameWithPlusEncodesPercent2BAndServesHttp200() throws Exception
    {
        final String runId = "plus-area-run-1";
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"runId\":\"" + runId + "\"}"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final MockMultipartFile shot = new MockMultipartFile("file", "shot.png", "image/png", "png".getBytes(StandardCharsets.UTF_8));
        final String resp = mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(shot)
                .param("areaName", "Search+Filter")
                .param("testClass", "PlusAreaTest")
                .param("filename", "shot.png"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.url").value("/api/runs/" + runId + "/PlusAreaTest/shot.png?area=Search%2BFilter"))
            .andReturn().getResponse().getContentAsString();

        final String returnedUrl = new ObjectMapper().readTree(resp).get("url").asText();
        mockMvc.perform(MockMvcRequestBuilders.get(URI.create(returnedUrl)))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("png"));
    }

    @Test
    public void testLiveInProgressMultiBrowserExecutionsWithSharedIdNotOverwritten() throws Exception
    {
        final String runId = "live-multibrowser-shared-id-1";
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"runId\":\"" + runId + "\"}"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final String chromeExec = """
            {
              "id": "shared-live-1",
              "testClass": "MultiBrowserLiveTest",
              "testMethod": "verifyFlow",
              "title": "DE",
              "browser": "Chrome",
              "status": "running"
            }
            """;
        final String firefoxExec = """
            {
              "id": "shared-live-1",
              "testClass": "MultiBrowserLiveTest",
              "testMethod": "verifyFlow",
              "title": "DE",
              "browser": "Firefox",
              "status": "running"
            }
            """;
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(chromeExec))
            .andExpect(MockMvcResultMatchers.status().isOk());
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(firefoxExec))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final RunReportDto report = reportDataService.getRunReport(runId);
        Assertions.assertNotNull(report);
        Assertions.assertEquals(2, report.getTotalCount(), "Live multi-browser executions with shared id must not overwrite each other");
        Assertions.assertTrue(report.getExecutions().stream().anyMatch(e -> "Chrome".equalsIgnoreCase(e.getBrowser())));
        Assertions.assertTrue(report.getExecutions().stream().anyMatch(e -> "Firefox".equalsIgnoreCase(e.getBrowser())));
    }

    @Test
    public void testSummaryOnlyArchivedRunRejectsLateExecutionAndPreservesRunJson() throws Exception
    {
        final String runId = "summary-only-archive-1";
        final Path runDir = tempHome.resolve("storage/runs").resolve(runId);
        Files.createDirectories(runDir);
        final String originalRunJson = """
            {
              "runId": "summary-only-archive-1",
              "status": "COMPLETED",
              "summary": { "total": 2, "passed": 2, "failed": 0, "skipped": 0, "running": 0 },
              "executions": [
                { "id": "arch-1", "testClass": "ArchivedTest", "status": "passed" },
                { "id": "arch-2", "testClass": "ArchivedTest", "status": "passed" }
              ]
            }
            """;
        final Path runJsonPath = runDir.resolve("run.json");
        Files.writeString(runJsonPath, originalRunJson, StandardCharsets.UTF_8);

        final TestRunEntity archived = new TestRunEntity(
            runId, "ArchivedBatch", "COMPLETED", "local", "PROD", "US", "Chrome", "Just Now", System.currentTimeMillis()
        );
        archived.setTotalTests(2);
        archived.setPassedCount(2);
        runRepository.save(archived);

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/{runId}/executions", runId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"late-1\",\"testClass\":\"LateTest\",\"status\":\"passed\"}"))
            .andExpect(MockMvcResultMatchers.status().isBadRequest());

        Assertions.assertTrue(Files.exists(runJsonPath), "Archived summary-only run.json must not be deleted");
        final JsonNode preserved = new ObjectMapper().readTree(runJsonPath.toFile());
        Assertions.assertEquals(2, preserved.path("executions").size(), "Archived executions must remain intact");
    }

    @Test
    public void testNestedRunFileFallbackCannotBypassTestClassAndAreaScoping() throws Exception
    {
        final String runId = "nested-scope-isolation-1";
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"runId\":\"" + runId + "\"}"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(new MockMultipartFile("file", "secret.log", "text/plain", "areaA-secret".getBytes(StandardCharsets.UTF_8)))
                .param("areaName", "AreaA")
                .param("testClass", "ClassA")
                .param("filename", "secret.log"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(new MockMultipartFile("file", "public.log", "text/plain", "areaB-public".getBytes(StandardCharsets.UTF_8)))
                .param("areaName", "AreaB")
                .param("testClass", "ClassB")
                .param("filename", "public.log"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/ClassB/AreaA/ClassA/secret.log", runId))
            .andExpect(MockMvcResultMatchers.status().isNotFound());
        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/ClassB/AreaA/ClassA/secret.log", runId)
                .param("area", "AreaB"))
            .andExpect(MockMvcResultMatchers.status().isNotFound());
        mockMvc.perform(MockMvcRequestBuilders.get("/api/runs/{runId}/ClassA/secret.log", runId)
                .param("area", "AreaA"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("areaA-secret"));
    }

    @Test
    public void testSymlinkedStorageRootAllowsWritesWhileCrossRunSymlinkIsRejected(@TempDir final Path localTemp) throws Exception
    {
        final Path realRuns = Files.createDirectories(localTemp.resolve("real-runs"));
        final Path symlinkRuns = localTemp.resolve("symlink-runs");
        final Path realAtt = Files.createDirectories(localTemp.resolve("real-att"));
        final Path symlinkAtt = localTemp.resolve("symlink-att");
        boolean symlinkSupported = true;
        try
        {
            Files.createSymbolicLink(symlinkRuns, realRuns);
            Files.createSymbolicLink(symlinkAtt, realAtt);
        }
        catch (final IOException | UnsupportedOperationException e)
        {
            symlinkSupported = false;
        }
        Assumptions.assumeTrue(symlinkSupported, "Symlink creation not supported in test environment");

        final AuraManagerProperties props = new AuraManagerProperties();
        props.getStorage().setRunsDir(symlinkRuns.toString());
        props.getStorage().setAttachmentsDir(symlinkAtt.toString());

        final LocalRunJsonStorageService runStorage = new LocalRunJsonStorageService(props);
        final Path written = runStorage.writeExecutionJson("new-sym-run", null, "SymTest", "exec-1", "{\"id\":\"exec-1\",\"status\":\"passed\"}");
        Assertions.assertTrue(Files.exists(written), "Writing new run under symlinked runs root must succeed");

        final LocalFolderAttachmentStorageService attStorage = new LocalFolderAttachmentStorageService(props);
        final String storedUrl = attStorage.storeAttachment("new-sym-run", "sub/shot..1.png", "ok".getBytes(StandardCharsets.UTF_8), "image/png");
        Assertions.assertEquals("/runs/new-sym-run/sub/shot..1.png", storedUrl);
        Assertions.assertTrue(attStorage.readAttachment("new-sym-run", "sub/shot..1.png").isPresent());

        // Cross-run symlink inside runs root must still be rejected
        final Path attRunsRoot = Files.createDirectories(realAtt.resolve("runs"));
        final Path runB = Files.createDirectories(attRunsRoot.resolve("runB"));
        Files.writeString(runB.resolve("secret.png"), "secret", StandardCharsets.UTF_8);
        Files.createSymbolicLink(attRunsRoot.resolve("runA"), runB);
        Assertions.assertTrue(attStorage.readAttachment("runA", "secret.png").isEmpty(), "Cross-run symlink read must be rejected");
        Assertions.assertEquals("", attStorage.storeAttachment("runA", "evil.png", "x".getBytes(StandardCharsets.UTF_8), "image/png"));
    }

    @Test
    public void testMixedCategoryDirectoryWithDirectAndSubdirExecutionsClassifiesArea() throws Exception
    {
        final String runId = "mixed-category-area-1";
        final Path runDir = tempHome.resolve("storage/runs").resolve(runId);
        Files.createDirectories(runDir.resolve("Checkout/SubClass"));
        Files.writeString(
            runDir.resolve("Checkout/direct.json"),
            "{\"id\":\"direct-1\",\"testClass\":\"DirectClass\",\"status\":\"passed\"}",
            StandardCharsets.UTF_8
        );
        Files.writeString(
            runDir.resolve("Checkout/SubClass/sub.json"),
            "{\"id\":\"sub-1\",\"testClass\":\"SubClass\",\"status\":\"passed\"}",
            StandardCharsets.UTF_8
        );

        final Optional<String> builtJsonOpt = runJsonStorageService.buildRunJsonContent(runDir.toFile(), runId, true, false, false);
        Assertions.assertTrue(builtJsonOpt.isPresent());
        final JsonNode root = new ObjectMapper().readTree(builtJsonOpt.get());
        boolean directHasCheckoutArea = false;
        for (final JsonNode metric : root.path("executionMetrics"))
        {
            if ("DirectClass".equals(metric.path("testClass").asText()))
            {
                directHasCheckoutArea = "Checkout".equals(metric.path("areaName").asText());
            }
        }
        Assertions.assertTrue(directHasCheckoutArea, "Mixed category directory must classify direct.json under area 'Checkout'");
    }

    @Test
    public void testCancelRunOnDiskDoesNotCorruptJsonAttachment() throws Exception
    {
        final String runId = "cancel-preserves-json-att-1";
        final Path classDir = tempHome.resolve("storage/runs").resolve(runId).resolve("ApiTest");
        Files.createDirectories(classDir);
        Files.writeString(
            classDir.resolve("console-execution-1.json"),
            """
            {
              "id": "exec-1",
              "testClass": "ApiTest",
              "status": "running",
              "attachments": [
                { "name": "api-response.json", "path": "api-response.json", "type": "json" }
              ]
            }
            """,
            StandardCharsets.UTF_8
        );
        final String rawAttachmentJson = "{\"orderId\":\"123\",\"amount\":42}";
        final Path attFile = classDir.resolve("api-response.json");
        Files.writeString(attFile, rawAttachmentJson, StandardCharsets.UTF_8);

        runJsonStorageService.cancelRunOnDisk(runId);

        final JsonNode preserved = new ObjectMapper().readTree(attFile.toFile());
        Assertions.assertEquals("123", preserved.path("orderId").asText());
        Assertions.assertEquals(42, preserved.path("amount").asInt());
        Assertions.assertTrue(preserved.path("status").isMissingNode(), "JSON attachment must not be mutated with status");
        Assertions.assertTrue(preserved.path("runnerStatus").isMissingNode(), "JSON attachment must not be mutated with runnerStatus");
    }

    @Test
    public void testClasslessNestedAttachmentUploadReturnsServableUrl() throws Exception
    {
        final String runId = "classless-nested-att-1";
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/runs/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"runId\":\"" + runId + "\"}"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final MockMultipartFile nested = new MockMultipartFile(
            "file",
            "step1.png",
            "image/png",
            "classless-png-bytes".getBytes(StandardCharsets.UTF_8)
        );
        final String resp = mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/runs/{runId}/attachments", runId)
                .file(nested)
                .param("filename", "screenshots/step1.png"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.url").value("/api/runs/" + runId + "/default/screenshots/step1.png"))
            .andReturn().getResponse().getContentAsString();

        final String returnedUrl = new ObjectMapper().readTree(resp).get("url").asText();
        mockMvc.perform(MockMvcRequestBuilders.get(URI.create(returnedUrl)))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("classless-png-bytes"));
    }
}
