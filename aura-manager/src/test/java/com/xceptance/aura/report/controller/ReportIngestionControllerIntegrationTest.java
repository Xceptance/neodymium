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

import com.xceptance.aura.report.entity.TestBaseVariationEntity;
import com.xceptance.aura.report.entity.TestRunEntity;
import com.xceptance.aura.report.repository.TestBaseVariationRepository;
import com.xceptance.aura.report.repository.TestRunRepository;
import com.xceptance.aura.report.service.AuraReportDataService;
import com.xceptance.aura.report.service.LocalRunJsonStorageService;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Properties;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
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
        try (final InputStream in = Files.newInputStream(Path.of("src/main/resources/application.properties")))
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
            .andExpect(MockMvcResultMatchers.jsonPath("$.url").value("/api/runs/" + runId + "/NestedUiTest/screenshots/step1.png"));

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
}
