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

import com.xceptance.aura.report.dto.RunReportDto;
import com.xceptance.aura.report.dto.TestExecutionDto;
import com.xceptance.aura.report.entity.TestBaseBugEntity;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

/**
 * Unit tests verifying that {@link AuraReportDataService} degrades gracefully when
 * {@link LocalRunJsonStorageService#getRunDir(String)} returns {@code null} or when
 * {@link LocalRunJsonStorageService} itself is {@code null}.
 *
 * @author AI-generated: Antigravity
 * @author Xceptance GmbH 2026
 */
public class AuraReportNullRunDirResilienceTest
{
    private TestRunRepository runRepository;
    private TestBatchRepository batchRepository;
    private TestBaseVariationRepository variationRepository;
    private TestBaseBugRepository bugRepository;
    private TestRunTagRepository tagRepository;
    private LocalRunJsonStorageService storageService;
    private AttachmentStorageService attachmentStorageService;
    private AuraReportDataService dataService;

    @BeforeEach
    public void setUp()
    {
        runRepository = Mockito.mock(TestRunRepository.class);
        batchRepository = Mockito.mock(TestBatchRepository.class);
        variationRepository = Mockito.mock(TestBaseVariationRepository.class);
        bugRepository = Mockito.mock(TestBaseBugRepository.class);
        tagRepository = Mockito.mock(TestRunTagRepository.class);
        storageService = Mockito.mock(LocalRunJsonStorageService.class);
        attachmentStorageService = Mockito.mock(AttachmentStorageService.class);

        dataService = new AuraReportDataService(
            runRepository,
            batchRepository,
            variationRepository,
            bugRepository,
            tagRepository,
            storageService,
            attachmentStorageService
        );
    }

    @Test
    public void testGetRunReportWithFailedExecutionsMissingSummaryHandlesNullRunDir()
    {
        final String runId = "RUN_NULL_DIR";
        final TestRunEntity run = new TestRunEntity(runId, "SmokeBatch", "COMPLETED", "CI", "Staging", "en_US", "Chrome", "10:00", 1000L);
        Mockito.when(runRepository.findById(runId)).thenReturn(Optional.of(run));
        Mockito.when(runRepository.findByIsDeletedFalseOrderByStartTimeMsDesc()).thenReturn(List.of(run));

        final String knownVarId = AuraReportDataService.generateVariationId(
            "com.example.KnownFailTest", "testKnown", "KnownCase", "US", "Chrome"
        );
        final TestBaseBugEntity activeBug = new TestBaseBugEntity(knownVarId, "BUG-42", "SmokeBatch", "Staging", 1000L, runId);
        Mockito.when(bugRepository.findByBatchNameInAndEnvironmentIn(Mockito.anyList(), Mockito.anyList()))
            .thenReturn(List.of(activeBug));

        final String runJson = """
            {
              "runId": "RUN_NULL_DIR",
              "batchName": "SmokeBatch",
              "executions": [
                {
                  "id": "exec-unknown",
                  "testClass": "com.example.UnknownFailTest",
                  "testMethod": "testUnknown",
                  "title": "UnknownCase",
                  "location": "US",
                  "browser": "Chrome",
                  "status": "failed-unknown"
                },
                {
                  "id": "exec-known",
                  "testClass": "com.example.KnownFailTest",
                  "testMethod": "testKnown",
                  "title": "KnownCase",
                  "location": "US",
                  "browser": "Chrome",
                  "status": "failed-known",
                  "bugs": ["BUG-42"]
                }
              ]
            }
            """;
        Mockito.when(storageService.readRunJson(runId)).thenReturn(Optional.of(runJson));

        final RunReportDto report = dataService.getRunReport(runId);

        Assertions.assertNotNull(report);
        Assertions.assertEquals(2, report.getExecutions().size());
        Assertions.assertEquals("failed-unknown", report.getExecutions().get(0).getStatus());
        Assertions.assertEquals("failed-known", report.getExecutions().get(1).getStatus());
        Mockito.verify(storageService, Mockito.never()).scanForTestExecJsonFiles(Mockito.any(), Mockito.anyList());
    }

    @Test
    public void testGetExecutionDetailsHandlesNullRunDirAndNullStorageService()
    {
        final String runId = "RUN_EXEC_LOOKUP";
        final String runJson = """
            {
              "runId": "RUN_EXEC_LOOKUP",
              "executions": [
                {
                  "id": "exec-1",
                  "testClass": "com.example.CheckoutTest",
                  "testMethod": "testCheckout",
                  "title": "Guest",
                  "location": "US",
                  "browser": "Chrome",
                  "status": "failed-unknown"
                }
              ]
            }
            """;
        Mockito.when(storageService.readRunJson(runId)).thenReturn(Optional.of(runJson));

        final TestExecutionDto fallbackDto = dataService.getExecutionDetails(runId, "exec-1");
        Assertions.assertNotNull(fallbackDto);
        Assertions.assertEquals("exec-1", fallbackDto.getId());

        final AuraReportDataService serviceWithNullStorage = new AuraReportDataService(
            runRepository,
            batchRepository,
            variationRepository,
            bugRepository,
            tagRepository,
            null,
            attachmentStorageService
        );
        Assertions.assertNull(serviceWithNullStorage.getExecutionDetails(runId, "exec-1"));
    }

    @Test
    public void testBuildExecutionDetailsDtoHandlesNullRunDirOnPlaybookAndAttachmentResolution(@TempDir final Path tempDir)
        throws IOException
    {
        final String runId = "RUN_BUILD_DTO";
        final Path execFile = tempDir.resolve("exec-1.json");
        final String execJson = """
            {
              "id": "exec-1",
              "testClass": "com.example.PlaybookTest",
              "testMethod": "testPlaybook",
              "title": "Default",
              "location": "US",
              "browser": "Chrome",
              "status": "failed-unknown",
              "attachments": [
                {
                  "name": "execution.log",
                  "path": "execution.log",
                  "type": "log"
                }
              ]
            }
            """;
        Files.writeString(execFile, execJson);

        Mockito.when(storageService.getRunDir(runId)).thenReturn(tempDir, (Path) null, (Path) null);
        Mockito.doAnswer(invocation -> {
            final List<File> outFiles = invocation.getArgument(1);
            outFiles.add(execFile.toFile());
            return null;
        }).when(storageService).scanForTestExecJsonFiles(Mockito.any(), Mockito.anyList());

        final TestExecutionDto details = dataService.getExecutionDetails(runId, "exec-1");

        Assertions.assertNotNull(details);
        Assertions.assertEquals("exec-1", details.getId());
        Assertions.assertNotNull(details.getAttachments());
        Assertions.assertTrue(details.getAttachments().isEmpty());
    }

    @Test
    public void testAddAndRemoveBugToExecutionHandleNullRunDir()
    {
        final String runId = "RUN_BUG_LINKS";
        final TestRunEntity run = new TestRunEntity(runId, "BugBatch", "COMPLETED", "CI", "Staging", "en_US", "Chrome", "10:00", 1000L);
        Mockito.when(runRepository.findById(runId)).thenReturn(Optional.of(run));

        final String runJson = """
            {
              "runId": "RUN_BUG_LINKS",
              "batchName": "BugBatch",
              "executions": [
                {
                  "id": "exec-1",
                  "testClass": "com.example.CartTest",
                  "testMethod": "testAddItem",
                  "title": "Default",
                  "location": "US",
                  "browser": "Chrome",
                  "status": "failed-unknown"
                }
              ]
            }
            """;
        Mockito.when(storageService.readRunJson(runId)).thenReturn(Optional.of(runJson));

        final TestExecutionDto linked = dataService.addBugToExecution(runId, "exec-1", "NEO-249");
        Assertions.assertNotNull(linked);
        Assertions.assertEquals("exec-1", linked.getId());

        final TestExecutionDto unlinked = dataService.removeBugFromExecution(runId, "exec-1", "NEO-249");
        Assertions.assertNotNull(unlinked);
        Assertions.assertEquals("exec-1", unlinked.getId());

        Mockito.verify(storageService, Mockito.atLeast(2)).getRunDir(runId);
        Mockito.verify(storageService, Mockito.never()).buildRunJsonContent(
            Mockito.any(), Mockito.anyString(), Mockito.anyBoolean(), Mockito.anyBoolean()
        );
    }

    @Test
    public void testSaveRunReportToDiskAndGetRunTagsMapHandleNullRunDir()
    {
        final String runId = "RUN_SAVE_AND_TAGS";
        final TestExecutionDto exec = new TestExecutionDto();
        exec.setId("exec-1");
        exec.setStatus("failed-unknown");
        final RunReportDto report = new RunReportDto(
            runId, "SmokeBatch", "10:00", "5s", 1, 0, 0, 0, 1, 0, List.of(exec)
        );

        Assertions.assertDoesNotThrow(() -> dataService.saveRunReportToDisk(runId, report));
        Mockito.verify(storageService).getRunDir(runId);
        Mockito.verify(storageService, Mockito.never()).updateExecutionInRun(
            Mockito.anyString(), Mockito.anyString(), Mockito.any()
        );

        Mockito.when(tagRepository.findByRunId(runId)).thenReturn(List.of(
            new TestRunTagEntity(runId, "Branch", "develop")
        ));
        final Map<String, List<String>> tags = dataService.getRunTagsMap(runId);
        Assertions.assertEquals(List.of("develop"), tags.get("branch"));

        final AuraReportDataService serviceWithNullStorage = new AuraReportDataService(
            runRepository,
            batchRepository,
            variationRepository,
            bugRepository,
            tagRepository,
            null,
            attachmentStorageService
        );
        Assertions.assertDoesNotThrow(() -> serviceWithNullStorage.saveRunReportToDisk(runId, report));
        Assertions.assertEquals(List.of("develop"), serviceWithNullStorage.getRunTagsMap(runId).get("branch"));
    }
}
