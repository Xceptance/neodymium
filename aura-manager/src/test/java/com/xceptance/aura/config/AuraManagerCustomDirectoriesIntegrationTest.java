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

import com.sun.net.httpserver.HttpServer;
import com.xceptance.aura.chat.service.AuraChatSessionService;
import com.xceptance.aura.report.dto.TestClassInfoDto;
import com.xceptance.aura.report.entity.TestRunEntity;
import com.xceptance.aura.report.repository.TestRunRepository;
import com.xceptance.aura.report.service.AttachmentStorageService;
import com.xceptance.aura.report.service.LocalRunJsonStorageService;
import com.xceptance.aura.report.service.NeodymiumAuraFileService;
import com.xceptance.aura.report.service.NeodymiumAuraQueueService;
import com.xceptance.aura.report.service.RunStorageSyncService;
import com.xceptance.neodymium.ai.console.InteractiveConsoleEngine;
import com.xceptance.neodymium.aura.AuraFileService;
import com.xceptance.neodymium.aura.AuraQueueService;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.playbook.linter.PlaybookLinter;
import org.neodymium.ai.playbook.linter.PlaybookLinterResult;
import org.neodymium.ai.report.upload.RemoteResultUploadDispatcher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Spring integration test verifying that Aura Manager operates cleanly when both
 * {@code aura.home} (manager data) and {@code aura.workspace.root} (test project files)
 * point to external directories completely outside {@code user.dir}.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
@SpringBootTest
public class AuraManagerCustomDirectoriesIntegrationTest
{
    @TempDir
    static Path tempHome;

    @TempDir
    static Path tempWorkspace;

    @DynamicPropertySource
    static void configureCustomDirectories(final DynamicPropertyRegistry registry) throws IOException
    {
        Files.createDirectories(tempWorkspace.resolve("src/test/resources/tests"));
        Files.createDirectories(tempWorkspace.resolve("src/test/java/com/example"));
        Files.createDirectories(tempWorkspace.resolve("src/main/resources/com/xceptance/neodymium/aura/data"));
        Files.createDirectories(tempWorkspace.resolve("config"));

        registry.add("aura.home", () -> tempHome.toAbsolutePath().toString());
        registry.add("aura.workspace.root", () -> tempWorkspace.toAbsolutePath().toString());
    }

    @Autowired
    private AuraManagerProperties properties;

    @Autowired
    private LocalRunJsonStorageService runJsonStorageService;

    @Autowired
    private RunStorageSyncService runStorageSyncService;

    @Autowired
    private AttachmentStorageService attachmentStorageService;

    @Autowired
    private AuraChatSessionService chatSessionService;

    @Autowired
    private AuraFileService auraFileService;

    @Autowired
    private NeodymiumAuraFileService neodymiumAuraFileService;

    @Autowired
    private AuraQueueService auraQueueService;

    @Autowired
    private NeodymiumAuraQueueService neodymiumAuraQueueService;

    @Autowired
    private PlaybookLinter playbookLinter;

    @Autowired
    private TestRunRepository runRepository;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Test
    public void testAllStorageAndWorkspacePathsUseCustomDirectories() throws Exception
    {
        Assertions.assertEquals(tempHome.toAbsolutePath().normalize(), properties.resolveHomeDir().toAbsolutePath().normalize());
        Assertions.assertEquals(tempHome.resolve("storage/runs").toAbsolutePath().normalize(), runJsonStorageService.getBaseDirPath().toAbsolutePath().normalize());
        Assertions.assertEquals(tempWorkspace.resolve("src/test/resources").toAbsolutePath().normalize(), auraFileService.getResourcesDirectory().toPath().toAbsolutePath().normalize());

        // 1. Run storage sync reads from custom aura.home/storage/runs
        final String runId = "custom-home-run-01";
        final Path execDir = tempHome.resolve("storage/runs").resolve(runId).resolve("Checkout").resolve("CustomCheckoutTest");
        Files.createDirectories(execDir);
        Files.writeString(
            execDir.resolve("exec-1.json"),
            """
            {
              "id": "exec-1",
              "testClass": "CustomCheckoutTest",
              "testMethod": "checkoutFlow",
              "title": "DE_Guest",
              "status": "passed",
              "browser": "Chrome_1920x1080",
              "location": "DE",
              "durationMs": 1200
            }
            """,
            StandardCharsets.UTF_8
        );

        final int synced = runStorageSyncService.syncLocalRunStorage();
        Assertions.assertTrue(synced >= 1, "Expected at least one run synced from custom aura.home");
        final Optional<TestRunEntity> entityOpt = runRepository.findById(runId);
        Assertions.assertTrue(entityOpt.isPresent(), "Synced run should exist in H2 DB under custom aura.home");

        // 2. Attachments are stored under custom aura.home/storage/attachments and served via /runs/**
        final String url = attachmentStorageService.storeAttachment(runId, "hello.txt", "custom-home-payload".getBytes(StandardCharsets.UTF_8), "text/plain");
        Assertions.assertEquals("/runs/" + runId + "/hello.txt", url);
        Assertions.assertTrue(Files.exists(tempHome.resolve("storage/attachments/runs").resolve(runId).resolve("hello.txt")));

        final MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        mockMvc.perform(MockMvcRequestBuilders.get(url))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string("custom-home-payload"));

        // Verify the synced run from custom aura.home renders in both batch history (/) and run report (/run-report)
        mockMvc.perform(MockMvcRequestBuilders.get("/"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string(Matchers.containsString(runId)));

        mockMvc.perform(MockMvcRequestBuilders.get("/run-report").param("runId", runId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.content().string(Matchers.containsString("CustomCheckoutTest")))
            .andExpect(MockMvcResultMatchers.content().string(Matchers.containsString("DE_Guest")));

        // 3. Chat history persists under custom aura.home/chat-history
        final var session = chatSessionService.createSession("Custom Home Session");
        Assertions.assertTrue(Files.exists(tempHome.resolve("chat-history").resolve(session.id + ".json")));

        // 4. Native workspace file detection uses custom aura.workspace.root and blocks traversal
        Files.writeString(tempWorkspace.resolve("src/test/java/com/example/ExternalWorkspaceTest.java"), "public class ExternalWorkspaceTest {}", StandardCharsets.UTF_8);
        Files.writeString(tempWorkspace.resolve("src/main/resources/com/xceptance/neodymium/aura/data/sample.yaml"), "key: value\n", StandardCharsets.UTF_8);

        final List<TestClassInfoDto> detected = neodymiumAuraFileService.detectTestClasses();
        Assertions.assertTrue(detected.stream().anyMatch(c -> "ExternalWorkspaceTest".equals(c.getSimpleName())));

        final List<String> dataFiles = neodymiumAuraFileService.listTestDataFiles();
        Assertions.assertTrue(dataFiles.contains("sample.yaml"));
        Assertions.assertEquals("key: value\n", neodymiumAuraFileService.readFileContent("sample.yaml"));
        Assertions.assertEquals("", neodymiumAuraFileService.readFileContent("../../../../etc/passwd"));

        // 5. Queued test execution services inherit custom aura.workspace.root and aura.home runs directory
        final Path expectedRunsDir = tempHome.resolve("storage/runs").toAbsolutePath().normalize();
        Assertions.assertEquals(tempWorkspace.toAbsolutePath().normalize(), auraQueueService.getWorkspaceRoot());
        Assertions.assertEquals(expectedRunsDir, auraQueueService.getRunsBaseDir());
        final List<String> mvnCmd = neodymiumAuraQueueService.buildMavenCommand("SampleTest", "Chrome");
        Assertions.assertTrue(
            mvnCmd.contains("-Daura.report.storage.runs.base-dir=" + expectedRunsDir),
            "Spawned Maven command must forward custom runs dir: " + mvnCmd
        );
        Assertions.assertTrue(
            mvnCmd.contains("-Dneodymium.ai.storageRuns.directory=" + expectedRunsDir),
            "Spawned Maven command must forward high-precedence runs dir: " + mvnCmd
        );
        Assertions.assertTrue(
            mvnCmd.contains("-Dneodymium.ai.report.endpoints="),
            "Spawned Maven command must suppress local self-upload endpoints: " + mvnCmd
        );
        Assertions.assertFalse(
            mvnCmd.contains("-Dneodymium.managerActive=true"),
            "NeodymiumAuraQueueService without managerUrl must not set managerActive=true: " + mvnCmd
        );

        // 6. Proxied InteractiveConsoleEngine pushState writes to custom aura.home/storage/runs (not CWD)
        // and managerHostMode suppresses any remote self-upload feedback loop even when endpoints property is set
        final AtomicInteger loopRequests = new AtomicInteger(0);
        final HttpServer feedbackTrap = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        feedbackTrap.createContext("/", exchange -> {
            loopRequests.incrementAndGet();
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        feedbackTrap.start();

        final String proxiedRunId = "run-proxied-custom-home-02";
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(proxiedRunId);
        try
        {
            System.setProperty("neodymium.ai.report.endpoints", "http://127.0.0.1:" + feedbackTrap.getAddress().getPort());
            AiConfiguration.resetInstance();
            engine.pushState("""
                {
                  "testName": "ProxiedCustomHomeTest",
                  "testClass": "ProxiedCustomHomeTest",
                  "status": "passed",
                  "runId": "%s"
                }
                """.formatted(proxiedRunId));
            final Path proxiedClassDir = expectedRunsDir.resolve(proxiedRunId).resolve("ProxiedCustomHomeTest");
            try (final Stream<Path> files = Files.list(proxiedClassDir))
            {
                Assertions.assertTrue(
                    files.anyMatch(p -> {
                        final String name = p.getFileName().toString();
                        return name.startsWith("console-execution-") && name.endsWith(".json");
                    }),
                    "Proxied pushState must persist execution JSON under custom aura.home/storage/runs"
                );
            }
            if (RemoteResultUploadDispatcher.getInstance().hasConfiguredEndpoints())
            {
                RemoteResultUploadDispatcher.getInstance().flushAndShutdown();
            }
            Assertions.assertEquals(0, loopRequests.get(), "Manager host JVM must never self-upload proxied results");
        }
        finally
        {
            feedbackTrap.stop(0);
            System.clearProperty("neodymium.ai.report.endpoints");
            AiConfiguration.resetInstance();
            RemoteResultUploadDispatcher.resetInstanceForTests();
            InteractiveConsoleEngine.resetRunFolder();
        }

        // 7. Strict AuraFileService for explicit workspace does not fall back to CWD when directory does not yet exist
        final Path missingTestsDir = tempWorkspace.resolve("missing-tests-dir").toAbsolutePath().normalize();
        final AuraFileService strictFileService = new AuraFileService(missingTestsDir.toFile(), true);
        Assertions.assertEquals(missingTestsDir, strictFileService.getResourcesDirectory().toPath().toAbsolutePath().normalize());
        Assertions.assertTrue(
            strictFileService.getAllResourceDirectories().isEmpty(),
            "Strict AuraFileService must not leak host CWD module resource directories"
        );

        // 8. Workspace-scoped PlaybookLinter bean reads from custom aura.workspace.root/config without mutating global AiConfiguration
        Files.writeString(
            tempWorkspace.resolve("config/ai.properties"),
            """
            neodymium.ai.provider = gemini
            neodymium.ai.linter.provider = mock
            """,
            StandardCharsets.UTF_8
        );
        final String originalProvider = System.getProperty("neodymium.ai.provider");
        System.setProperty("neodymium.ai.provider", "gemini");
        AiConfiguration.resetInstance();
        try
        {
            final PlaybookLinterResult lintResult = playbookLinter.lintWithResult(List.of(new PlaybookStep("Click button")), "Workspace Lint");
            Assertions.assertTrue(lintResult.successful(), "PlaybookLinter bean must read external workspace config/ai.properties");
            Assertions.assertEquals("gemini", AiConfiguration.getInstance().getProvider("linter"),
                "External workspace PlaybookLinter must not mutate global AiConfiguration");
        }
        finally
        {
            if (originalProvider != null)
            {
                System.setProperty("neodymium.ai.provider", originalProvider);
            }
            else
            {
                System.clearProperty("neodymium.ai.provider");
            }
            AiConfiguration.resetInstance();
        }
    }
}
