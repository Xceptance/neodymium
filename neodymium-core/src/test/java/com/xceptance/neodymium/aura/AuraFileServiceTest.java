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
package com.xceptance.neodymium.aura;

import com.xceptance.neodymium.aura.dto.DatasetDto;
import com.xceptance.neodymium.aura.dto.YamlFileDto;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import com.xceptance.neodymium.aura.AuraFileService.IssueSeverity;
import com.xceptance.neodymium.aura.AuraFileService.ValidationIssue;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for AuraFileService.
 *
 * @author AI-generated: Antigravity
 * @author Xceptance GmbH 2026
 */
public class AuraFileServiceTest
{
    @Test
    public void testCreateYamlFileCreatesEmptyFile() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final String fileName = "test_empty_creation_unit.yaml";

        try
        {
            fileService.createYamlFile(fileName);

            final String content = fileService.readYamlFileContent(fileName);
            Assertions.assertNotNull(content);
            Assertions.assertEquals("", content);
        }
        finally
        {
            fileService.deleteYamlFile(fileName);
        }
    }

    @Test
    public void testCreateYmlFileCreatesEmptyFile() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final String fileName = "test_empty_creation_unit.yml";

        try
        {
            fileService.createYamlFile(fileName);

            final String content = fileService.readYamlFileContent(fileName);
            Assertions.assertNotNull(content);
            Assertions.assertEquals("", content);
        }
        finally
        {
            fileService.deleteYamlFile(fileName);
        }
    }

    @Test
    public void testParsePlaybookSectionsWithEmptyContent()
    {
        final AuraFileService fileService = new AuraFileService();
        final Map<String, Object> sections = fileService.parsePlaybookSections("");

        Assertions.assertNotNull(sections);
        Assertions.assertEquals(List.of(), sections.get("beforeSteps"));
        Assertions.assertEquals(List.of(), sections.get("mainSteps"));
        Assertions.assertEquals(List.of(), sections.get("afterSteps"));
        Assertions.assertEquals(List.of(), sections.get("dataMatrix"));
        Assertions.assertEquals(List.of(), sections.get("varKeys"));
        Assertions.assertEquals(Map.of(), sections.get("fragmentVarScopes"));
    }

    @Test
    public void testParsePlaybookSectionsWithFragmentVariables()
    {
        final AuraFileService fileService = new AuraFileService();
        final String content = "steps:\n  - Open ${neodymium.url}\nvariables:\n  neodymium.url: defined\n  user: required";
        final Map<String, Object> sections = fileService.parsePlaybookSections(content);

        Assertions.assertNotNull(sections);
        Assertions.assertEquals(List.of("Open ${neodymium.url}"), sections.get("mainSteps"));
        final Map<String, String> expectedScopes = Map.of("neodymium.url", "defined", "user", "required");
        Assertions.assertEquals(expectedScopes, sections.get("fragmentVarScopes"));
    }

    @Test
    public void testParsePlaybookSectionsWithRawTextAndVariables()
    {
        final AuraFileService fileService = new AuraFileService();
        final String content = "- Open ${neodymium.url}\n- Type ${user}\nvariables:\n  neodymium.url: defined\n  user: required";
        final Map<String, Object> sections = fileService.parsePlaybookSections(content);

        Assertions.assertNotNull(sections);
        Assertions.assertEquals(List.of("Open ${neodymium.url}", "Type ${user}"), sections.get("mainSteps"));
        final Map<String, String> expectedScopes = Map.of("neodymium.url", "defined", "user", "required");
        Assertions.assertEquals(expectedScopes, sections.get("fragmentVarScopes"));
    }

    @Test
    public void testGetFilteredStepsFilesList() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final String stepFileName = "unit_test_fragment_search.steps";
        try
        {
            fileService.createYamlFile(stepFileName);
            fileService.saveYamlFileContent(stepFileName, "steps:\n  - Click login button\n");

            final List<String> allSteps = fileService.getFilteredStepsFilesList("");
            Assertions.assertNotNull(allSteps);
            Assertions.assertTrue(allSteps.stream().anyMatch(s -> s.contains(stepFileName)));

            final List<String> filteredByName = fileService.getFilteredStepsFilesList("unit_test_fragment");
            Assertions.assertTrue(filteredByName.stream().anyMatch(s -> s.contains(stepFileName)));

            final List<String> filteredByContent = fileService.getFilteredStepsFilesList("Click login button");
            Assertions.assertTrue(filteredByContent.stream().anyMatch(s -> s.contains(stepFileName)));

            final List<String> filteredNoMatch = fileService.getFilteredStepsFilesList("non_existent_search_query_xyz");
            Assertions.assertFalse(filteredNoMatch.stream().anyMatch(s -> s.contains(stepFileName)));
        }
        finally
        {
            fileService.deleteYamlFile(stepFileName);
        }
    }

    @Test
    public void testParsePlaybookSectionsWithFragmentIncludes()
    {
        final AuraFileService fileService = new AuraFileService();

        final String listYaml = "- Step 1\n- _include: fragments/child.steps\n- include: fragments/other.steps";
        final Map<String, Object> listSections = fileService.parsePlaybookSections(listYaml);
        Assertions.assertNotNull(listSections);
        Assertions.assertEquals(List.of("Step 1", "_include: fragments/child.steps", "_include: fragments/other.steps"), listSections.get("mainSteps"));

        final String singleIncludeYaml = "_include: fragments/header.steps";
        final Map<String, Object> singleSections = fileService.parsePlaybookSections(singleIncludeYaml);
        Assertions.assertNotNull(singleSections);
        Assertions.assertEquals(List.of("_include: fragments/header.steps"), singleSections.get("mainSteps"));
    }

    @Test
    public void testGetRequiredVariablesForFragment() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final String stepFileName = "unit_test_req_vars.steps";
        try
        {
            fileService.createYamlFile(stepFileName);
            final String yamlContent = "steps:\n  - Open ${neodymium.url}\n  - Type \"${username}\" into \"#user\"\n  - Type \"${password}\" into \"#pass\"\nvariables:\n  neodymium.url: defined\n  username: required\n";
            fileService.saveYamlFileContent(stepFileName, yamlContent);

            final List<String> reqVars = fileService.getRequiredVariablesForFragment(stepFileName);
            Assertions.assertNotNull(reqVars);
            Assertions.assertEquals(List.of("username", "password"), reqVars);

            final Map<String, String> reqMap = fileService.getFragmentRequiredVariablesMap();
            Assertions.assertNotNull(reqMap);
            Assertions.assertTrue(reqMap.containsKey(stepFileName));
            Assertions.assertEquals("username, password", reqMap.get(stepFileName));
        }
        finally
        {
            fileService.deleteYamlFile(stepFileName);
        }
    }

    @Test
    public void testParsePlaybookSectionsWithInlineColons()
    {
        final AuraFileService fileService = new AuraFileService();
        final String stepContent = "- Remove all non-numeric characters from ${numberOfAddedProducts} and store the result in numberOfAddedProducts (hint: use java method, no browser needed).\n"
            + "- Multiply ${numberOfAddedProducts} with ${quantityToAdd} and save the result in numberOfAddedProducts (hint: use java method, no browser needed).\n"
            + "- If ${addedProducts} is valid JSON, then merge ${productsAddedInTheRound} with ${addedProducts} and store in addedProducts (hint: use java method), else store ${productsAddedInTheRound} as addedProducts variable.";

        final Map<String, Object> sections = fileService.parsePlaybookSections(stepContent);
        Assertions.assertNotNull(sections);

        @SuppressWarnings("unchecked")
        final List<String> mainSteps = (List<String>) sections.get("mainSteps");
        Assertions.assertNotNull(mainSteps);
        Assertions.assertEquals(3, mainSteps.size());

        Assertions.assertEquals("Remove all non-numeric characters from ${numberOfAddedProducts} and store the result in numberOfAddedProducts (hint: use java method, no browser needed).", mainSteps.get(0));
        Assertions.assertEquals("Multiply ${numberOfAddedProducts} with ${quantityToAdd} and save the result in numberOfAddedProducts (hint: use java method, no browser needed).", mainSteps.get(1));
        Assertions.assertEquals("If ${addedProducts} is valid JSON, then merge ${productsAddedInTheRound} with ${addedProducts} and store in addedProducts (hint: use java method), else store ${productsAddedInTheRound} as addedProducts variable.", mainSteps.get(2));
    }

    @Test
    public void testRenameOrMoveYamlFile() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final String oldName = "test_rename_source.yaml";
        final String newName = "test_rename_target.yaml";

        try
        {
            fileService.createYamlFile(oldName);
            fileService.saveYamlFileContent(oldName, "steps:\n  - Open ${url}\n");
            fileService.setActiveEditingFile(oldName);

            final boolean success = fileService.renameOrMoveFile(oldName, newName);
            Assertions.assertTrue(success);
            Assertions.assertNull(fileService.readYamlFileContent(oldName));
            Assertions.assertNotNull(fileService.readYamlFileContent(newName));
            Assertions.assertEquals(newName, fileService.getActiveEditingFile());
        }
        finally
        {
            fileService.deleteYamlFile(oldName);
            fileService.deleteYamlFile(newName);
        }
    }

    @Test
    public void testRenameOrMoveStepsFileToSubfolder() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final String oldName = "test_move_fragment.steps";
        final String newName = "subfolder_test/moved_fragment.steps";

        try
        {
            fileService.createYamlFile(oldName);
            fileService.saveYamlFileContent(oldName, "steps:\n  - Click button\n");

            final boolean success = fileService.renameOrMoveFile(oldName, newName);
            Assertions.assertTrue(success);
            Assertions.assertNull(fileService.readYamlFileContent(oldName));
            Assertions.assertNotNull(fileService.readYamlFileContent(newName));
        }
        finally
        {
            fileService.deleteYamlFile(oldName);
            fileService.deleteYamlFile(newName);
        }
    }

    @Test
    public void testRenameOrMoveFileDestinationExistsThrowsException() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final String file1 = "test_exists_1.yaml";
        final String file2 = "test_exists_2.yaml";

        try
        {
            fileService.createYamlFile(file1);
            fileService.createYamlFile(file2);

            Assertions.assertThrows(IllegalArgumentException.class, () -> {
                fileService.renameOrMoveFile(file1, file2);
            });
        }
        finally
        {
            fileService.deleteYamlFile(file1);
            fileService.deleteYamlFile(file2);
        }
    }

    @Test
    public void testRenameOrMoveFileDirectoryTraversalThrowsException() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final String source = "test_traversal.yaml";

        try
        {
            fileService.createYamlFile(source);

            Assertions.assertThrows(SecurityException.class, () -> {
                fileService.renameOrMoveFile(source, "../../forbidden.yaml");
            });
        }
        finally
        {
            fileService.deleteYamlFile(source);
        }
    }

    @Test
    public void testUpdateFragmentReferences_updatesMatchingFiles() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final String fragmentOld = "fragments/login.steps";
        final String fragmentNew = "auth/login.steps";
        final String testFile = "test_ref_update_host.yaml";

        try
        {
            // Create a YAML test file that includes the fragment via _include:.
            fileService.createYamlFile(testFile);
            fileService.saveYamlFileContent(testFile,
                    "steps:\n  - _include: fragments/login.steps\n  - Open ${url}\n");

            final AuraFileService.UpdateFragmentRefsResult result =
                    fileService.updateFragmentReferences(fragmentOld, fragmentNew);

            Assertions.assertEquals(1, result.updatedFileCount());
            Assertions.assertEquals(1, result.updatedFiles().size());

            // The actual file content must contain the new path, not the old one.
            final String updated = fileService.readYamlFileContent(testFile);
            Assertions.assertNotNull(updated);
            Assertions.assertTrue(updated.contains(fragmentNew),
                    "Expected new fragment path in content");
            Assertions.assertFalse(updated.contains(fragmentOld),
                    "Expected old fragment path to be replaced");
        }
        finally
        {
            fileService.deleteYamlFile(testFile);
        }
    }

    @Test
    public void testUpdateFragmentReferences_noMatchingFiles_returnsZero() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final String testFile = "test_ref_update_nomatch.yaml";

        try
        {
            // Create a YAML file that does NOT reference the fragment.
            fileService.createYamlFile(testFile);
            fileService.saveYamlFileContent(testFile, "steps:\n  - Open ${url}\n");

            final AuraFileService.UpdateFragmentRefsResult result =
                    fileService.updateFragmentReferences("fragments/nonexistent.steps", "auth/nonexistent.steps");

            Assertions.assertEquals(0, result.updatedFileCount());
            Assertions.assertTrue(result.updatedFiles().isEmpty());
        }
        finally
        {
            fileService.deleteYamlFile(testFile);
        }
    }

    @Test
    public void testUpdateFragmentReferences_blankPaths_returnsZero() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();

        final AuraFileService.UpdateFragmentRefsResult result =
                fileService.updateFragmentReferences("", null);

        Assertions.assertEquals(0, result.updatedFileCount());
        Assertions.assertTrue(result.updatedFiles().isEmpty());
    }

    @Test
    public void testGetResourcesDirectoryResolvesDirectoryWithYamlFiles()
    {
        final AuraFileService fileService = new AuraFileService();
        final File resolvedDir = fileService.getResourcesDirectory();

        Assertions.assertNotNull(resolvedDir);
        Assertions.assertTrue(resolvedDir.exists());
        Assertions.assertTrue(resolvedDir.isDirectory());

        final List<YamlFileDto> yamlFiles = fileService.getYamlFilesList();
        Assertions.assertFalse(yamlFiles.isEmpty(), "Expected to discover YAML playbooks in resolved resources directory");
    }

    @Test
    public void testFindAndLoadPlaybookDetails()
    {
        final AuraFileService fileService = new AuraFileService();
        final File pbFile = fileService.findPlaybookFile("verla/SearchTest.yaml", "normal");
        Assertions.assertNotNull(pbFile, "Playbook JSON file for verla/SearchTest.yaml [normal] should be found");
        Assertions.assertTrue(fileService.hasPlaybook("verla/SearchTest.yaml", "normal"));

        final Map<String, Object> details = fileService.loadPlaybookDetails("verla/SearchTest.yaml", "normal");
        Assertions.assertNotNull(details);
        Assertions.assertEquals("verla/SearchTest.yaml", details.get("file"));
        Assertions.assertEquals("normal", details.get("datasetId"));
        Assertions.assertNotNull(details.get("steps"));
        Assertions.assertTrue(((Integer) details.get("totalSteps")) > 0);
        Assertions.assertNotNull(details.get("generatedAt"));
        Assertions.assertNotNull(details.get("lastModifiedEpoch"));
        Assertions.assertNotNull(details.get("testFileLastEdited"));
        Assertions.assertNotNull(details.get("testFileLastModifiedEpoch"));
    }

    @Test
    public void testLoadPlaybookDetailsWithHealedStepReconcilesOriginalTarget() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final File resourcesDir = fileService.getResourcesDirectory();
        final String testFileName = "test_healed_reconcile.yaml";
        final File testFile = new File(resourcesDir, testFileName);
        final File jsonFile = new File(resourcesDir, "test_healed_reconcile.json");

        try
        {
            Files.writeString(testFile.toPath(), "test:\n  - step: Click button\n", StandardCharsets.UTF_8);
            final String samplePlaybook = """
                [
                  {
                    "instruction": "Click button",
                    "status": "HEALED",
                    "actions": [
                      {
                        "type": "CLICK",
                        "target": "#healedButton",
                        "originalTarget": null,
                        "expectedTarget": null,
                        "healed": false
                      }
                    ],
                    "toolCalls": [
                      {
                        "callId": "c1",
                        "toolName": "click",
                        "arguments": {
                          "selector": "#brokenButton"
                        }
                      }
                    ]
                  }
                ]
                """;
            Files.writeString(jsonFile.toPath(), samplePlaybook, StandardCharsets.UTF_8);

            final Map<String, Object> details = fileService.loadPlaybookDetails(testFileName, null);
            Assertions.assertNotNull(details);
            Assertions.assertEquals(1, details.get("healedSteps"));
            Assertions.assertEquals(1, details.get("totalSteps"));

            final List<?> steps = (List<?>) details.get("steps");
            Assertions.assertEquals(1, steps.size());
            final Map<?, ?> step = (Map<?, ?>) steps.get(0);
            final List<?> actions = (List<?>) step.get("actions");
            Assertions.assertEquals(1, actions.size());

            final Map<?, ?> action = (Map<?, ?>) actions.get(0);
            Assertions.assertEquals("#healedButton", action.get("target"));
            Assertions.assertEquals("#brokenButton", action.get("expectedTarget"));
            Assertions.assertEquals("#brokenButton", action.get("originalTarget"));
            Assertions.assertEquals(true, action.get("healed"));
        }
        finally
        {
            if (testFile.exists())
            {
                testFile.delete();
            }
            if (jsonFile.exists())
            {
                jsonFile.delete();
            }
        }
    }

    @Test
    public final void testAcceptPlaybookHealingSingleStep() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final File resourcesDir = fileService.getResourcesDirectory();
        final String testFileName = "test_accept_healing.yaml";
        final File testFile = new File(resourcesDir, testFileName);
        final File jsonFile = new File(resourcesDir, "test_accept_healing.json");

        try
        {
            Files.writeString(testFile.toPath(), "test:\n  - step: Click button\n", StandardCharsets.UTF_8);
            final String samplePlaybook = """
                [
                  {
                    "instruction": "Click button",
                    "status": "HEALED",
                    "actions": [
                      {
                        "type": "CLICK",
                        "target": "#newButton",
                        "originalTarget": "#oldButton",
                        "expectedTarget": "#oldButton",
                        "healed": true
                      }
                    ],
                    "toolCalls": [
                      {
                        "callId": "c1",
                        "toolName": "click",
                        "arguments": {
                          "selector": "#oldButton"
                        }
                      }
                    ]
                  }
                ]
                """;
            Files.writeString(jsonFile.toPath(), samplePlaybook, StandardCharsets.UTF_8);

            final boolean accepted = fileService.acceptPlaybookHealing(testFileName, null, 0);
            Assertions.assertTrue(accepted);

            final Map<String, Object> details = fileService.loadPlaybookDetails(testFileName, null);
            Assertions.assertNotNull(details);
            Assertions.assertEquals(0, details.get("healedSteps"));
            Assertions.assertEquals(1, details.get("passedSteps"));

            final List<?> steps = (List<?>) details.get("steps");
            Assertions.assertEquals(1, steps.size());
            final Map<?, ?> step = (Map<?, ?>) steps.get(0);
            Assertions.assertEquals("SUCCESS", step.get("status"));

            final List<?> actions = (List<?>) step.get("actions");
            final Map<?, ?> action = (Map<?, ?>) actions.get(0);
            Assertions.assertEquals("#newButton", action.get("target"));
            Assertions.assertNull(action.get("expectedTarget"));
            Assertions.assertNull(action.get("healed"));

            // Check JSON content directly on disk
            final String updatedDiskContent = Files.readString(jsonFile.toPath(), StandardCharsets.UTF_8);
            Assertions.assertTrue(updatedDiskContent.contains("\"selector\" : \"#newButton\"") || updatedDiskContent.contains("\"selector\": \"#newButton\""));
            Assertions.assertFalse(updatedDiskContent.contains("#oldButton"));
        }
        finally
        {
            if (testFile.exists())
            {
                testFile.delete();
            }
            if (jsonFile.exists())
            {
                jsonFile.delete();
            }
        }
    }

    @Test
    public final void testAcceptPlaybookHealingAllSteps() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final File resourcesDir = fileService.getResourcesDirectory();
        final String testFileName = "test_accept_healing_all.yaml";
        final File testFile = new File(resourcesDir, testFileName);
        final File jsonFile = new File(resourcesDir, "test_accept_healing_all.json");

        try
        {
            Files.writeString(testFile.toPath(), "test:\n  - step: Click\n  - step: Type\n", StandardCharsets.UTF_8);
            final String samplePlaybook = """
                [
                  {
                    "instruction": "Click",
                    "status": "HEALED",
                    "actions": [
                      {
                        "type": "CLICK",
                        "target": "#newBtn",
                        "originalTarget": "#oldBtn",
                        "expectedTarget": "#oldBtn",
                        "healed": true
                      }
                    ],
                    "toolCalls": [
                      {
                        "callId": "c1",
                        "toolName": "click",
                        "arguments": {
                          "selector": "#oldBtn"
                        }
                      }
                    ]
                  },
                  {
                    "instruction": "Type",
                    "status": "SUCCESS",
                    "actions": [
                      {
                        "type": "TYPE",
                        "target": "#inputField",
                        "value": "hello"
                      }
                    ]
                  }
                ]
                """;
            Files.writeString(jsonFile.toPath(), samplePlaybook, StandardCharsets.UTF_8);

            final boolean accepted = fileService.acceptPlaybookHealing(testFileName, null, null);
            Assertions.assertTrue(accepted);

            final Map<String, Object> details = fileService.loadPlaybookDetails(testFileName, null);
            Assertions.assertNotNull(details);
            Assertions.assertEquals(0, details.get("healedSteps"));
            Assertions.assertEquals(2, details.get("passedSteps"));

            final List<?> steps = (List<?>) details.get("steps");
            Assertions.assertEquals(2, steps.size());
            Assertions.assertEquals("SUCCESS", ((Map<?, ?>) steps.get(0)).get("status"));
            Assertions.assertEquals("SUCCESS", ((Map<?, ?>) steps.get(1)).get("status"));
        }
        finally
        {
            if (testFile.exists())
            {
                testFile.delete();
            }
            if (jsonFile.exists())
            {
                jsonFile.delete();
            }
        }
    }

    @Test
    public void testParsePlaybookSectionsWithFoldedBlockScalarSteps()
    {
        final AuraFileService fileService = new AuraFileService();
        final String content = """
            steps:
              - Click the "Add to Cart" button.
              - >
                Verify the cart header is displayed.
                Verify the cart items section is displayed.
                Verify the product is displayed in the cart.
            """;

        final Map<String, Object> sections = fileService.parsePlaybookSections(content);
        Assertions.assertNotNull(sections);

        @SuppressWarnings("unchecked")
        final List<String> mainSteps = (List<String>) sections.get("mainSteps");
        Assertions.assertNotNull(mainSteps);
        Assertions.assertEquals(4, mainSteps.size(), "Folded block scalar lines must be parsed as individual discrete steps");
        Assertions.assertEquals("Click the \"Add to Cart\" button.", mainSteps.get(0));
        Assertions.assertEquals("Verify the cart header is displayed.", mainSteps.get(1));
        Assertions.assertEquals("Verify the cart items section is displayed.", mainSteps.get(2));
        Assertions.assertEquals("Verify the product is displayed in the cart.", mainSteps.get(3));
    }

    @Test
    public void testParsePlaybookSectionsWithFoldedBlockScalarChompedSteps()
    {
        final AuraFileService fileService = new AuraFileService();
        final String content = """
            steps:
              - >-
                Verify the cart header is displayed.
                Verify the cart items section is displayed.
            """;

        final Map<String, Object> sections = fileService.parsePlaybookSections(content);
        Assertions.assertNotNull(sections);

        @SuppressWarnings("unchecked")
        final List<String> mainSteps = (List<String>) sections.get("mainSteps");
        Assertions.assertNotNull(mainSteps);
        Assertions.assertEquals(2, mainSteps.size());
        Assertions.assertEquals("  - Verify the cart header is displayed.", mainSteps.get(0));
        Assertions.assertEquals("  - Verify the cart items section is displayed.", mainSteps.get(1));
    }

    @Test
    public void testParsePlaybookSectionsWithLiteralBlockScalarSteps()
    {
        final AuraFileService fileService = new AuraFileService();
        final String content = """
            steps:
              - |
                Verify subtotal is displayed.
                Verify total is displayed.
            """;

        final Map<String, Object> sections = fileService.parsePlaybookSections(content);
        Assertions.assertNotNull(sections);

        @SuppressWarnings("unchecked")
        final List<String> mainSteps = (List<String>) sections.get("mainSteps");
        Assertions.assertNotNull(mainSteps);
        Assertions.assertEquals(2, mainSteps.size());
        Assertions.assertEquals("Verify subtotal is displayed.", mainSteps.get(0));
        Assertions.assertEquals("Verify total is displayed.", mainSteps.get(1));
    }

    @Test
    public void testParsePlaybookSectionsWithHierarchicalMapSubSteps()
    {
        final AuraFileService fileService = new AuraFileService();
        final String content = """
            steps:
              - Detailed verification of the cart page:
                - Verify the cart header is displayed.
                - Verify the product is displayed in the cart.
            """;

        final Map<String, Object> sections = fileService.parsePlaybookSections(content);
        Assertions.assertNotNull(sections);

        @SuppressWarnings("unchecked")
        final List<String> mainSteps = (List<String>) sections.get("mainSteps");
        Assertions.assertNotNull(mainSteps);
        Assertions.assertEquals(3, mainSteps.size());
        Assertions.assertEquals("Detailed verification of the cart page:", mainSteps.get(0));
        Assertions.assertEquals("Verify the cart header is displayed.", mainSteps.get(1));
        Assertions.assertEquals("Verify the product is displayed in the cart.", mainSteps.get(2));
    }

    @Test
    public void testParsePlaybookSectionsPreservesCommentsAndSubSteps()
    {
        final AuraFileService fileService = new AuraFileService();
        final String content = """
            steps:
              # Add product to cart
              - Click the "Add to Cart" button.
              - Close bonus product modal or added to cart confirmation if displayed (optional)

              # Open cart
              - Click on the shopping cart icon in the header to open the cart and wait for cart loading to finish.

              # Detailed verification of the cart page
              - >-
                Verify the cart header is displayed.
                Verify the cart items section is displayed.
            """;

        final Map<String, Object> sections = fileService.parsePlaybookSections(content);
        Assertions.assertNotNull(sections);

        @SuppressWarnings("unchecked")
        final List<String> mainSteps = (List<String>) sections.get("mainSteps");
        Assertions.assertNotNull(mainSteps);
        Assertions.assertEquals(8, mainSteps.size(), "Must preserve comments and parse substeps");
        Assertions.assertEquals("# Add product to cart", mainSteps.get(0));
        Assertions.assertEquals("Click the \"Add to Cart\" button.", mainSteps.get(1));
        Assertions.assertEquals("Close bonus product modal or added to cart confirmation if displayed (optional)", mainSteps.get(2));
        Assertions.assertEquals("# Open cart", mainSteps.get(3));
        Assertions.assertEquals("Click on the shopping cart icon in the header to open the cart and wait for cart loading to finish.", mainSteps.get(4));
        Assertions.assertEquals("# Detailed verification of the cart page", mainSteps.get(5));
        Assertions.assertEquals("  - Verify the cart header is displayed.", mainSteps.get(6));
        Assertions.assertEquals("  - Verify the cart items section is displayed.", mainSteps.get(7));
    }

    @Test
    public void testParsePlaybookSectionsWithMultilineStepsAndFoldedSubsteps()
    {
        final AuraFileService fileService = new AuraFileService();
        final String content = """
            steps: |
              Open https://verla.xceptance.com/index.html
              Locate the first product card and click its 'Add to Cart' or 'Add' button.
              If the page is an PDP layout then _include: fragments/configure-pdp-product.steps, else _include: fragments/add-simple-product-to-cart.steps
              # Detailed verification of the cart page
              - >-
                Verify the cart header is displayed.
                Verify the cart items section is displayed.
              Click checkout button
            """;

        final Map<String, Object> sections = fileService.parsePlaybookSections(content);
        Assertions.assertNotNull(sections);
        Assertions.assertEquals(Boolean.FALSE, sections.get("hasError"));

        @SuppressWarnings("unchecked")
        final List<String> mainSteps = (List<String>) sections.get("mainSteps");
        Assertions.assertNotNull(mainSteps);
        Assertions.assertEquals(7, mainSteps.size(), "Must preserve multiline natural steps without hyphens and folded substeps");
        Assertions.assertEquals("Open https://verla.xceptance.com/index.html", mainSteps.get(0));
        Assertions.assertEquals("Locate the first product card and click its 'Add to Cart' or 'Add' button.", mainSteps.get(1));
        Assertions.assertEquals("If the page is an PDP layout then _include: fragments/configure-pdp-product.steps, else _include: fragments/add-simple-product-to-cart.steps", mainSteps.get(2));
        Assertions.assertEquals("# Detailed verification of the cart page", mainSteps.get(3));
        Assertions.assertEquals("  - Verify the cart header is displayed.", mainSteps.get(4));
        Assertions.assertEquals("  - Verify the cart items section is displayed.", mainSteps.get(5));
        Assertions.assertEquals("Click checkout button", mainSteps.get(6));
    }

    @Test
    public void testExtractAreaTagFromContent()
    {
        // Legacy @tag and #@tag formats are no longer recognized as area tags
        Assertions.assertNull(AuraFileService.extractAreaTag("#@Checkout\nsteps:\n  - step 1"));
        Assertions.assertNull(AuraFileService.extractAreaTag("  #@Checkout\nsteps:\n  - step 1"));
        Assertions.assertNull(AuraFileService.extractAreaTag("# @Checkout\nsteps:\n  - step 1"));
        Assertions.assertNull(AuraFileService.extractAreaTag("@Checkout\nsteps:\n  - step 1"));
        Assertions.assertNull(AuraFileService.extractAreaTag("  @Checkout\nsteps:\n  - step 1"));
        Assertions.assertNull(AuraFileService.extractAreaTag("#@Area_123\nsteps:\n  - step 1"));
        Assertions.assertNull(AuraFileService.extractAreaTag("#@Area-tag\nsteps:\n  - step 1"));

        // Attribution and author comments must never be interpreted as area tags
        Assertions.assertNull(AuraFileService.extractAreaTag("# @author Xceptance GmbH 2026\nsteps:\n  - step 1"));
        Assertions.assertNull(AuraFileService.extractAreaTag("# AI-generated: Gemini 2.5 Pro\n# @author Xceptance GmbH 2026\nsteps:\n  - step 1"));

        // Structured YAML tags are recognized
        Assertions.assertEquals("@Checkout", AuraFileService.extractAreaTag("tags:\n  area: Checkout\nsteps:\n  - step 1"));

        // Null and blank content
        Assertions.assertNull(AuraFileService.extractAreaTag(null));
        Assertions.assertNull(AuraFileService.extractAreaTag(""));
        Assertions.assertNull(AuraFileService.extractAreaTag("   \n\n  "));

        // Content without area tag
        Assertions.assertNull(AuraFileService.extractAreaTag("steps:\n  - step 1"));

        // Tag occurring inside or after section body should be ignored
        final String tagAfterSteps = "steps:\n  - step 1\n#@Checkout\n  - step 2";
        Assertions.assertNull(AuraFileService.extractAreaTag(tagAfterSteps));
    }

    @Test
    public void testAuthorCommentDoesNotYieldAreaTag()
    {
        final String yaml = """
            # @author Xceptance GmbH 2026
            # AI-generated: Gemini 2.5 Pro
            steps:
              - step 1
            """;
        Assertions.assertNull(AuraFileService.extractAreaTag(yaml));
        final List<String> tags = AuraFileService.extractAreaTags(yaml);
        Assertions.assertTrue(tags.isEmpty());
    }

    @Test
    public void testExtractAreaTagFromFileSystem() throws IOException
    {
        final File tempFile = File.createTempFile("playbook-area-", ".yaml");
        try
        {
            Files.writeString(tempFile.toPath(), "tags:\n  area: Search\n# Test file\nsteps:\n  - Open url\n", StandardCharsets.UTF_8);
            final String tag = AuraFileService.extractAreaTagFromFileSystem(tempFile.getAbsolutePath());
            Assertions.assertEquals("@Search", tag);

            // Non-existent file
            Assertions.assertNull(AuraFileService.extractAreaTagFromFileSystem("/invalid/path/nonexistent.yaml"));
        }
        finally
        {
            tempFile.delete();
        }
    }

    @Test
    public void testExtractAreaTagFromStructuredYamlTags() throws IOException
    {
        final String yamlWithTagList = """
            tags:
              Area:
                - Search
                - Browsing
            steps: |
              Select the language
            """;
        Assertions.assertEquals("@Search", AuraFileService.extractAreaTag(yamlWithTagList));
        Assertions.assertEquals(List.of("@Search", "@Browsing"), AuraFileService.extractAreaTags(yamlWithTagList));

        final String yamlWithTagScalar = """
            tags:
              area: Checkout
            steps: |
              Proceed to payment
            """;
        Assertions.assertEquals("@Checkout", AuraFileService.extractAreaTag(yamlWithTagScalar));
        Assertions.assertEquals(List.of("@Checkout"), AuraFileService.extractAreaTags(yamlWithTagScalar));

        final String yamlWithPrefixedTag = """
            tags:
              Area:
                - @Account
            steps: |
              Open profile
            """;
        Assertions.assertEquals("@Account", AuraFileService.extractAreaTag(yamlWithPrefixedTag));
        Assertions.assertEquals(List.of("@Account"), AuraFileService.extractAreaTags(yamlWithPrefixedTag));

        final File tempFile = File.createTempFile("playbook-structured-area-", ".yaml");
        try
        {
            Files.writeString(tempFile.toPath(), yamlWithTagList, StandardCharsets.UTF_8);
            final String tag = AuraFileService.extractAreaTagFromFileSystem(tempFile.getAbsolutePath());
            Assertions.assertEquals("@Search", tag);
            Assertions.assertEquals(List.of("@Search", "@Browsing"), AuraFileService.extractAreaTagsFromFileSystem(tempFile.getAbsolutePath()));
        }
        finally
        {
            tempFile.delete();
        }
    }

    @Test
    public void testParsePlaybookSectionsWithAreaTag()
    {
        final AuraFileService fileService = new AuraFileService();
        final String content = """
            tags:
              area: Checkout
            # Neodymium YAML Test Data File
            steps: |
              Open https://verla.xceptance.com
            """;

        final Map<String, Object> sections = fileService.parsePlaybookSections(content);
        Assertions.assertNotNull(sections);
        Assertions.assertEquals("@Checkout", sections.get("areaTag"));
        Assertions.assertEquals(Boolean.FALSE, sections.get("hasError"));

        @SuppressWarnings("unchecked")
        final List<String> mainSteps = (List<String>) sections.get("mainSteps");
        Assertions.assertNotNull(mainSteps);
        Assertions.assertEquals(1, mainSteps.size());
        Assertions.assertEquals("Open https://verla.xceptance.com", mainSteps.get(0));
    }

    @Test
    public final void testParsePlaybookSectionsWithPropertiesAndMeta()
    {
        final AuraFileService fileService = new AuraFileService();
        final String content = """
            _properties:
              neodymium.ai.tokenBudget.input: 1500000
              skipReplay: true

            _meta:
              author: "QA Team"
              tags:
                - smoke
                - checkout

            description: "Smoke test verifying guest checkout"

            promptAddon:
              visual: "Do not dismiss the modal before asserting banner"

            steps: |
              Open https://verla.xceptance.com
              Click checkout button
            """;

        final Map<String, Object> sections = fileService.parsePlaybookSections(content);
        Assertions.assertNotNull(sections);
        Assertions.assertEquals(Boolean.FALSE, sections.get("hasError"));

        final String propertiesYaml = (String) sections.get("propertiesYaml");
        Assertions.assertNotNull(propertiesYaml, "Must extract propertiesYaml");
        Assertions.assertTrue(propertiesYaml.contains("neodymium.ai.tokenBudget.input"), "Should contain tokenBudget property");
        Assertions.assertTrue(propertiesYaml.contains("skipReplay"), "Should contain skipReplay property");
        Assertions.assertFalse(propertiesYaml.startsWith("{"), "propertiesYaml must use clean block style, not flow JSON: " + propertiesYaml);

        @SuppressWarnings("unchecked")
        final List<Map<String, String>> propertiesList = (List<Map<String, String>>) sections.get("propertiesList");
        Assertions.assertNotNull(propertiesList, "Must extract propertiesList");
        Assertions.assertEquals(2, propertiesList.size());
        Assertions.assertEquals("neodymium.ai.tokenBudget.input", propertiesList.get(0).get("key"));
        Assertions.assertEquals("1500000", propertiesList.get(0).get("value"));
        Assertions.assertEquals("skipReplay", propertiesList.get(1).get("key"));
        Assertions.assertEquals("true", propertiesList.get(1).get("value"));

        final String metaYaml = (String) sections.get("metaYaml");
        Assertions.assertNotNull(metaYaml, "Must extract metaYaml");
        Assertions.assertTrue(metaYaml.contains("author"), "Should contain author");
        Assertions.assertTrue(metaYaml.contains("QA Team"), "Should contain QA Team");

        Assertions.assertEquals("Smoke test verifying guest checkout", sections.get("description"));

        final String promptAddonYaml = (String) sections.get("promptAddonYaml");
        Assertions.assertNotNull(promptAddonYaml, "Must extract promptAddonYaml");
        Assertions.assertTrue(promptAddonYaml.contains("visual"), "Should contain visual promptAddon");
    }

    @Test
    public void testParsePlaybookSectionsWithRootAndDatasetTags()
    {
        final AuraFileService fileService = new AuraFileService();
        final String content = """
            tags:
              tag3: value
              tag4:
                - value2
                - value3
            steps: |
              Open https://verla.xceptance.com
            data:
              -
                tags:
                  tag1: val1
                testId: "en"
                searchPhrase: "Neodymium magnet"
              -
                tags:
                  tag2:
                    - vA
                    - vB
                testId: "de"
                searchPhrase: "Magnet"
            """;

        final Map<String, Object> sections = fileService.parsePlaybookSections(content);
        Assertions.assertNotNull(sections);
        Assertions.assertEquals(Boolean.FALSE, sections.get("hasError"));

        @SuppressWarnings("unchecked")
        final Map<String, List<String>> rootTags = (Map<String, List<String>>) sections.get("rootTags");
        Assertions.assertNotNull(rootTags);
        Assertions.assertEquals(List.of("value"), rootTags.get("tag3"));
        Assertions.assertEquals(List.of("value2", "value3"), rootTags.get("tag4"));

        @SuppressWarnings("unchecked")
        final List<Map<String, List<String>>> datasetTagsList = (List<Map<String, List<String>>>) sections.get("datasetTagsList");
        Assertions.assertNotNull(datasetTagsList);
        Assertions.assertEquals(2, datasetTagsList.size());
        Assertions.assertEquals(List.of("val1"), datasetTagsList.get(0).get("tag1"));
        Assertions.assertEquals(List.of("vA", "vB"), datasetTagsList.get(1).get("tag2"));

        @SuppressWarnings("unchecked")
        final List<String> varKeys = (List<String>) sections.get("varKeys");
        Assertions.assertFalse(varKeys.contains("tags"));
        Assertions.assertTrue(varKeys.contains("testId"));
        Assertions.assertTrue(varKeys.contains("searchPhrase"));
    }

    @Test
    public void testExtractTagsInFileDetails() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final String fileName = "test_tags_extract.yaml";
        final String yamlContent = """
            tags:
              feature: checkout
              smoke: true
            steps:
              - Open https://example.com
            data:
              - testId: "us"
                tags:
                  tier: p1
              - testId: "de"
                tags:
                  tier: p2
            """;

        try
        {
            fileService.saveYamlFileContent(fileName, yamlContent);
            final File file = new File(fileService.getResourcesDirectory(), fileName);
            final Map<String, Object> details = fileService.getFileDetails(file);

            Assertions.assertNotNull(details);
            @SuppressWarnings("unchecked")
            final Map<String, List<String>> rootTags = (Map<String, List<String>>) details.get("rootTags");
            Assertions.assertNotNull(rootTags);
            Assertions.assertEquals(List.of("checkout"), rootTags.get("feature"));
            Assertions.assertEquals(List.of("true"), rootTags.get("smoke"));

            @SuppressWarnings("unchecked")
            final Map<String, List<String>> allTags = (Map<String, List<String>>) details.get("tags");
            Assertions.assertNotNull(allTags);
            Assertions.assertEquals(List.of("checkout"), allTags.get("feature"));
            Assertions.assertEquals(List.of("true"), allTags.get("smoke"));
            Assertions.assertEquals(List.of("p1", "p2"), allTags.get("tier"));

            @SuppressWarnings("unchecked")
            final List<DatasetDto> datasets = (List<DatasetDto>) details.get("datasets");
            Assertions.assertEquals(2, datasets.size());
            Assertions.assertEquals(List.of("p1"), datasets.get(0).tags.get("tier"));
            Assertions.assertEquals(List.of("p2"), datasets.get(1).tags.get("tier"));
        }
        finally
        {
            fileService.deleteYamlFile(fileName);
        }
    }

    @Test
    public final void testParsePlaybookSectionsWithRootVariablesAndLifecycleBlocks()
    {
        final AuraFileService fileService = new AuraFileService();
        final String content = """
            baseUrl: "https://verla.xceptance.com"
            browser: "Chrome_1920x1080"

            beforeAll: |
              Set up test database

            beforeEach: |
              Clear browser cookies

            steps: |
              Open ${baseUrl}
              Click search

            afterEach: |
              Log out user

            afterAll: |
              Tear down test database
            """;

        final Map<String, Object> sections = fileService.parsePlaybookSections(content);
        Assertions.assertNotNull(sections);
        Assertions.assertEquals(Boolean.FALSE, sections.get("hasError"));

        @SuppressWarnings("unchecked")
        final List<String> beforeSteps = (List<String>) sections.get("beforeSteps");
        Assertions.assertNotNull(beforeSteps);
        Assertions.assertTrue(beforeSteps.contains("Clear browser cookies"), "beforeSteps should contain beforeEach step");

        @SuppressWarnings("unchecked")
        final List<String> afterSteps = (List<String>) sections.get("afterSteps");
        Assertions.assertNotNull(afterSteps);
        Assertions.assertTrue(afterSteps.contains("Log out user"), "afterSteps should contain afterEach step");

        @SuppressWarnings("unchecked")
        final Map<String, Object> rootVariables = (Map<String, Object>) sections.get("rootVariables");
        Assertions.assertNotNull(rootVariables, "Must extract rootVariables");
        Assertions.assertEquals("https://verla.xceptance.com", rootVariables.get("baseUrl"));
        Assertions.assertEquals("Chrome_1920x1080", rootVariables.get("browser"));
    }

    @Test
    public final void testValidateFileContentRecognizesRootVariablesAndProperties()
    {
        final AuraFileService fileService = new AuraFileService();
        final String content = """
            baseUrl: "https://verla.xceptance.com"
            _properties:
              neodymium.ai.tokenBudget.input: 1000000

            steps: |
              Open ${baseUrl}
              Observe consistency (visual)
            """;

        final List<ValidationIssue> issues = fileService.validateFileContent("test.yaml", content);
        Assertions.assertNotNull(issues);
        final boolean hasUndefinedVarError = issues.stream().anyMatch(issue ->
                issue.severity() == IssueSeverity.ERROR && issue.message().contains("Undefined variable"));
        Assertions.assertFalse(hasUndefinedVarError, "baseUrl defined at root level should not be flagged as undefined variable");
    }

    @Test
    public final void testValidateFileContentDynamicVariableExtractionAndNaturalLanguageAs()
    {
        final AuraFileService fileService = new AuraFileService();

        // 1. Playbook using stored variables and whitelisted meta placeholders -> should be completely clean (no undefined variable errors)
        final String validContent = """
            _meta:
              author: "AI Team"
            steps: |
              Store text from #header as pageTitle
              Store "admin" as userRole
              Assert page contains ${pageTitle}
              Type ${userRole} into #role
              Assert page contains ${_meta.author}
              Assert page contains ${meta.author}
              Open ${neodymium.url}
            """;

        final List<ValidationIssue> validIssues = fileService.validateFileContent("validDynamic.yaml", validContent);
        Assertions.assertNotNull(validIssues);
        final boolean hasUndefinedInValid = validIssues.stream().anyMatch(issue ->
                issue.severity() == IssueSeverity.WARNING && (issue.context() != null || issue.message().contains("not defined")));
        Assertions.assertFalse(hasUndefinedInValid, "Stored variables and meta variables should not produce undefined variable warnings");

        // 2. Playbook using natural language 'as user' and 'as expected' followed by undeclared ${user} -> should report undefined variable warning
        final String invalidContent = """
            steps: |
              Click button as user
              Assert status is as expected
              Type ${user} into #username
              Assert text is ${expected}
            """;

        final List<ValidationIssue> invalidIssues = fileService.validateFileContent("invalidDynamic.yaml", invalidContent);
        Assertions.assertNotNull(invalidIssues);
        final List<String> undefinedVars = invalidIssues.stream()
                .filter(issue -> issue.severity() == IssueSeverity.WARNING && issue.context() != null)
                .map(ValidationIssue::context)
                .toList();

        Assertions.assertTrue(undefinedVars.contains("user"),
                "Undeclared variable 'user' should be flagged as undefined even though earlier step had 'as user'");
        Assertions.assertTrue(undefinedVars.contains("expected"),
                "Undeclared variable 'expected' should be flagged as undefined even though earlier step had 'as expected'");
    }

    @Test
    public final void testFilteredYamlFilesListWithListArg()
    {
        final AuraFileService fileService = new AuraFileService();
        final YamlFileDto file1 = new YamlFileDto("tests/alpha/Login.yaml", List.of());
        final YamlFileDto file2 = new YamlFileDto("tests/beta/Checkout.yaml", List.of());

        final List<YamlFileDto> list = List.of(file1, file2);

        final List<YamlFileDto> filtered = fileService.getFilteredYamlFilesList(list, "login");
        Assertions.assertEquals(1, filtered.size());
        Assertions.assertEquals("tests/alpha/Login.yaml", filtered.get(0).file);

        final List<YamlFileDto> allWhenEmpty = fileService.getFilteredYamlFilesList(list, "");
        Assertions.assertEquals(2, allWhenEmpty.size());
    }

    @Test
    public final void testYamlFilesListCachingAndInvalidation() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final String fileName = "test_caching_unit.yaml";

        try
        {
            fileService.createYamlFile(fileName);
            fileService.saveYamlFileContent(fileName, "steps:\n  - Step One");

            final List<YamlFileDto> firstScan = fileService.getYamlFilesList();
            final YamlFileDto firstEntry = firstScan.stream()
                    .filter(f -> fileName.equals(f.file))
                    .findFirst()
                    .orElse(null);
            Assertions.assertNotNull(firstEntry, "First scan should contain created file");

            final List<YamlFileDto> secondScan = fileService.getYamlFilesList();
            final YamlFileDto secondEntry = secondScan.stream()
                    .filter(f -> fileName.equals(f.file))
                    .findFirst()
                    .orElse(null);
            Assertions.assertNotNull(secondEntry, "Second scan should contain created file");
            Assertions.assertSame(firstEntry, secondEntry, "Second scan should return the cached YamlFileDto instance");

            fileService.saveYamlFileContent(fileName, "steps:\n  - Step Two");
            final List<YamlFileDto> thirdScan = fileService.getYamlFilesList();
            final YamlFileDto thirdEntry = thirdScan.stream()
                    .filter(f -> fileName.equals(f.file))
                    .findFirst()
                    .orElse(null);
            Assertions.assertNotNull(thirdEntry);
            Assertions.assertNotSame(firstEntry, thirdEntry, "Third scan should return a freshly parsed instance after save");
        }
        finally
        {
            fileService.deleteYamlFile(fileName);
        }
    }

    @Test
    public void testMatchesTagQuery()
    {
        final Map<String, List<String>> tags = Map.of(
            "feature", List.of("checkout"),
            "smoke", List.of("true"),
            "area", List.of("@Checkout"),
            "tier", List.of("p1", "critical")
        );

        // Exact key:value matches
        Assertions.assertTrue(AuraFileService.matchesTagQuery(tags, "feature:checkout"));
        Assertions.assertTrue(AuraFileService.matchesTagQuery(tags, "feature: checkout"));
        Assertions.assertTrue(AuraFileService.matchesTagQuery(tags, "feature=checkout"));
        Assertions.assertTrue(AuraFileService.matchesTagQuery(tags, "tag:feature:checkout"));
        Assertions.assertTrue(AuraFileService.matchesTagQuery(tags, "tags:smoke:true"));
        Assertions.assertTrue(AuraFileService.matchesTagQuery(tags, "tier:critical"));

        // Key only
        Assertions.assertTrue(AuraFileService.matchesTagQuery(tags, "feature"));
        Assertions.assertTrue(AuraFileService.matchesTagQuery(tags, "smoke"));

        // Value only
        Assertions.assertTrue(AuraFileService.matchesTagQuery(tags, "checkout"));
        Assertions.assertTrue(AuraFileService.matchesTagQuery(tags, "p1"));
        Assertions.assertTrue(AuraFileService.matchesTagQuery(tags, "@Checkout"));

        // Non-matches
        Assertions.assertFalse(AuraFileService.matchesTagQuery(tags, "feature:login"));
        Assertions.assertFalse(AuraFileService.matchesTagQuery(tags, "tier:p3"));
        Assertions.assertFalse(AuraFileService.matchesTagQuery(tags, "unrelated"));
        Assertions.assertFalse(AuraFileService.matchesTagQuery(null, "checkout"));
        Assertions.assertFalse(AuraFileService.matchesTagQuery(tags, ""));
    }

    @Test
    public void testExtractAvailableTestTags()
    {
        final YamlFileDto file1 = new YamlFileDto("test1.yaml", List.of(), false, null, false, Map.of(
            "feature", List.of("checkout"),
            "smoke", List.of("true")
        ));
        final YamlFileDto file2 = new YamlFileDto("test2.yaml", List.of(), false, null, false, Map.of(
            "feature", List.of("login"),
            "smoke", List.of("true")
        ));

        final List<String> available = AuraFileService.extractAvailableTestTags(List.of(file1, file2));
        Assertions.assertEquals(3, available.size());
        Assertions.assertEquals(List.of("feature:checkout", "feature:login", "smoke:true"), available);
    }

    @Test
    public void testParseSearchTokens()
    {
        Assertions.assertTrue(AuraFileService.parseSearchTokens(null).isEmpty());
        Assertions.assertTrue(AuraFileService.parseSearchTokens("").isEmpty());
        Assertions.assertTrue(AuraFileService.parseSearchTokens("   ").isEmpty());

        Assertions.assertEquals(List.of("checkout"), AuraFileService.parseSearchTokens("checkout"));
        Assertions.assertEquals(List.of("feature:checkout", "priority:high"), AuraFileService.parseSearchTokens("feature:checkout, priority:high"));
        Assertions.assertEquals(List.of("feature:checkout", "priority:high", "smoke"), AuraFileService.parseSearchTokens("feature:checkout; priority:high, smoke"));
        Assertions.assertEquals(List.of("tag:smoke", "env:staging"), AuraFileService.parseSearchTokens("tag:smoke env:staging"));
    }

    @Test
    public void testGetFilteredYamlFilesListWithMultipleTags()
    {
        final DatasetDto ds1 = new DatasetDto("ds1", "Dataset 1", false, false, null, Map.of(
            "feature", List.of("checkout"),
            "priority", List.of("high")
        ));
        final DatasetDto ds2 = new DatasetDto("ds2", "Dataset 2", false, false, null, Map.of(
            "feature", List.of("login"),
            "priority", List.of("low")
        ));
        final YamlFileDto bothTagsFile = new YamlFileDto("checkout_both.yaml", List.of(ds1, ds2), false, null, false, Map.of());

        final DatasetDto ds3 = new DatasetDto("ds3", "Dataset 3", false, false, null, Map.of("priority", List.of("high")));
        final YamlFileDto inheritedTagsFile = new YamlFileDto("checkout_inherited.yaml", List.of(ds3), false, null, false, Map.of(
            "feature", List.of("checkout")
        ));

        final DatasetDto ds4 = new DatasetDto("ds4", "Dataset 4", false, false, null, Map.of("feature", List.of("checkout")));
        final DatasetDto ds5 = new DatasetDto("ds5", "Dataset 5", false, false, null, Map.of("priority", List.of("high")));
        final YamlFileDto disjointTagsFile = new YamlFileDto("disjoint.yaml", List.of(ds4, ds5), false, null, false, Map.of());

        final List<YamlFileDto> files = List.of(bothTagsFile, inheritedTagsFile, disjointTagsFile);

        // Single tag query
        final List<YamlFileDto> singleMatch = AuraFileService.filterYamlFiles(files, "feature:checkout");
        Assertions.assertEquals(3, singleMatch.size());

        // Multi-tag conjunction query: bothTagsFile and inheritedTagsFile should match; disjointTagsFile should NOT match
        final List<YamlFileDto> multiMatch = AuraFileService.filterYamlFiles(files, "feature:checkout, priority:high");
        Assertions.assertEquals(2, multiMatch.size());
        Assertions.assertTrue(multiMatch.stream().anyMatch(f -> "checkout_both.yaml".equals(f.file)));
        Assertions.assertTrue(multiMatch.stream().anyMatch(f -> "checkout_inherited.yaml".equals(f.file)));
        Assertions.assertFalse(multiMatch.stream().anyMatch(f -> "disjoint.yaml".equals(f.file)));
    }

    @Test
    public void testUpdateFragmentReferencesInvalidatesCache() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final String testFile = "test_fragment_cache_invalidation.yaml";
        final String fragmentOld = "fragments/old.steps";
        final String fragmentNew = "fragments/new.steps";

        try
        {
            fileService.createYamlFile(testFile);
            fileService.saveYamlFileContent(testFile, "steps:\n  - _include: " + fragmentOld);

            final List<YamlFileDto> firstScan = fileService.getYamlFilesList();
            final YamlFileDto firstEntry = firstScan.stream()
                    .filter(f -> testFile.equals(f.file))
                    .findFirst()
                    .orElse(null);
            Assertions.assertNotNull(firstEntry);

            final List<YamlFileDto> secondScan = fileService.getYamlFilesList();
            final YamlFileDto secondEntry = secondScan.stream()
                    .filter(f -> testFile.equals(f.file))
                    .findFirst()
                    .orElse(null);
            Assertions.assertSame(firstEntry, secondEntry);

            fileService.updateFragmentReferences(fragmentOld, fragmentNew);

            final List<YamlFileDto> thirdScan = fileService.getYamlFilesList();
            final YamlFileDto thirdEntry = thirdScan.stream()
                    .filter(f -> testFile.equals(f.file))
                    .findFirst()
                    .orElse(null);
            Assertions.assertNotNull(thirdEntry);
            Assertions.assertNotSame(firstEntry, thirdEntry, "Cache should be invalidated after updating fragment references");
        }
        finally
        {
            fileService.deleteYamlFile(testFile);
        }
    }

    @Test
    public void testLoadPlaybookDetailsWithObjectRootedPlaybookJson() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final File resourcesDir = fileService.getResourcesDirectory();
        final String testFileName = "test_object_playbook.yaml";
        final File testFile = new File(resourcesDir, testFileName);
        final File jsonFile = new File(resourcesDir, "test_object_playbook.json");

        try
        {
            Files.writeString(testFile.toPath(), "test:\n  - step: Open URL\n", StandardCharsets.UTF_8);
            final String samplePlaybook = """
                {
                  "id": "com.xceptance.Test :: executeYamlTest :: default",
                  "steps": [
                    {
                      "promptLine": "Open https://example.com",
                      "reasoning": "Navigating to page",
                      "actions": [
                        {
                          "type": "NAVIGATE",
                          "target": "https://example.com",
                          "description": "Open https://example.com",
                          "durationMs": 150
                        }
                      ],
                      "status": "SUCCESS"
                    }
                  ]
                }
                """;
            Files.writeString(jsonFile.toPath(), samplePlaybook, StandardCharsets.UTF_8);

            final Map<String, Object> details = fileService.loadPlaybookDetails(testFileName, null);
            Assertions.assertNotNull(details, "Details map should not be null");
            Assertions.assertNull(details.get("error"), "Parsing should succeed with 0 errors: " + details.get("error"));
            Assertions.assertEquals("com.xceptance.Test :: executeYamlTest :: default", details.get("playbookId"));
            Assertions.assertEquals(1, details.get("totalSteps"));
            Assertions.assertEquals(1, details.get("passedSteps"));
            Assertions.assertEquals(0, details.get("healedSteps"));
            Assertions.assertEquals(0, details.get("failedSteps"));
            Assertions.assertEquals(150L, details.get("totalDurationMs"));

            @SuppressWarnings("unchecked")
            final List<Map<String, Object>> steps = (List<Map<String, Object>>) details.get("steps");
            Assertions.assertEquals(1, steps.size());
            final Map<String, Object> step = steps.get(0);
            Assertions.assertEquals("Open https://example.com", step.get("instruction"), "Instruction should be normalized from promptLine");
        }
        finally
        {
            testFile.delete();
            jsonFile.delete();
        }
    }

    @Test
    public void testAcceptPlaybookHealingWithObjectRootedPlaybookJson() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final File resourcesDir = fileService.getResourcesDirectory();
        final String testFileName = "test_object_healing.yaml";
        final File testFile = new File(resourcesDir, testFileName);
        final File jsonFile = new File(resourcesDir, "test_object_healing.json");

        try
        {
            Files.writeString(testFile.toPath(), "test:\n  - step: Click button\n", StandardCharsets.UTF_8);
            final String samplePlaybook = """
                {
                  "id": "com.xceptance.Test :: executeYamlTest :: healing_test",
                  "steps": [
                    {
                      "promptLine": "Click button",
                      "status": "HEALED",
                      "actions": [
                        {
                          "type": "CLICK",
                          "target": "#healedBtn",
                          "originalTarget": null,
                          "expectedTarget": null,
                          "healed": false
                        }
                      ],
                      "toolCalls": [
                        {
                          "callId": "c1",
                          "toolName": "click",
                          "arguments": {
                            "selector": "#oldBtn"
                          }
                        }
                      ]
                    }
                  ]
                }
                """;
            Files.writeString(jsonFile.toPath(), samplePlaybook, StandardCharsets.UTF_8);

            final Map<String, Object> details = fileService.loadPlaybookDetails(testFileName, null);
            Assertions.assertNotNull(details);
            Assertions.assertNull(details.get("error"));
            Assertions.assertEquals(1, details.get("healedSteps"));

            final boolean accepted = fileService.acceptPlaybookHealing(testFileName, null, 0, 0);
            Assertions.assertTrue(accepted, "Healing acceptance should return true");

            final String updatedContent = Files.readString(jsonFile.toPath(), StandardCharsets.UTF_8);
            Assertions.assertTrue(updatedContent.contains("\"id\" : \"com.xceptance.Test :: executeYamlTest :: healing_test\""), "Root ID should be preserved");

            final Map<String, Object> updatedDetails = fileService.loadPlaybookDetails(testFileName, null);
            Assertions.assertNotNull(updatedDetails);
            Assertions.assertEquals(0, updatedDetails.get("healedSteps"));
            Assertions.assertEquals(1, updatedDetails.get("passedSteps"));

            @SuppressWarnings("unchecked")
            final List<Map<String, Object>> updatedSteps = (List<Map<String, Object>>) updatedDetails.get("steps");
            final Map<String, Object> updatedStep = updatedSteps.get(0);
            Assertions.assertEquals("SUCCESS", updatedStep.get("status"));
        }
        finally
        {
            testFile.delete();
            jsonFile.delete();
        }
    }

    @Test
    public void testGetFileDetailsAndListDistinguishExecutableVsNonExecutableYamlFiles() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final File resourcesDir = fileService.getResourcesDirectory();
        final String folder = "test_exec_classify_" + UUID.randomUUID().toString().replace("-", "");
        final File tempDir = new File(resourcesDir, folder);
        Assertions.assertTrue(tempDir.mkdirs());
        try
        {
            final File dataOnlyFile = new File(tempDir, "data_only.yaml");
            Files.writeString(dataOnlyFile.toPath(), "data:\n  - testId: userA\n    username: alice\n  - testId: userB\n    username: bob\n", StandardCharsets.UTF_8);

            // Companion JSON sharing base name should not mark non-executable data YAML as having a playbook
            final File bogusPlaybookJson = new File(tempDir, "data_only.json");
            Files.writeString(bogusPlaybookJson.toPath(), "{\"steps\": []}", StandardCharsets.UTF_8);

            final File underscoreDataOnlyFile = new File(tempDir, "underscore_data_only.yaml");
            Files.writeString(underscoreDataOnlyFile.toPath(), "_data:\n  - user: charlie\n", StandardCharsets.UTF_8);

            final File perRowStepsOnlyFile = new File(tempDir, "per_row_steps_only.yaml");
            Files.writeString(perRowStepsOnlyFile.toPath(), "data:\n  - testId: row1\n    before:\n      - java prep()\n    steps: java run()\n", StandardCharsets.UTF_8);

            final File classicListFile = new File(tempDir, "classic_dataset_list.yaml");
            Files.writeString(classicListFile.toPath(), "- testId: c1\n  priorityKey: yamlValue\n- priorityKey: second\n", StandardCharsets.UTF_8);

            final File configOnlyFile = new File(tempDir, "config_only.yaml");
            Files.writeString(configOnlyFile.toPath(), "name: Shared Settings\ntimeoutMs: 5000\n", StandardCharsets.UTF_8);

            final File emptyFile = new File(tempDir, "empty_draft.yaml");
            Files.writeString(emptyFile.toPath(), "", StandardCharsets.UTF_8);

            final File commentOnlyStepsFile = new File(tempDir, "comment_only_steps.yaml");
            Files.writeString(commentOnlyStepsFile.toPath(), "# header\nsteps:\n  # - commented out step\n", StandardCharsets.UTF_8);

            final File validUnderscoreStepsFile = new File(tempDir, "valid_underscore_steps.yaml");
            Files.writeString(validUnderscoreStepsFile.toPath(), "_steps:\n  - Open homepage\n  - Verify header\n", StandardCharsets.UTF_8);

            final File validBeforeAfterFile = new File(tempDir, "valid_lifecycle.yaml");
            Files.writeString(validBeforeAfterFile.toPath(), "before:\n  - Login as user\n", StandardCharsets.UTF_8);

            // Root _include targeting valid .steps vs data-only .yaml vs cycle
            final File fragmentSteps = new File(tempDir, "shared_fragment.steps");
            Files.writeString(fragmentSteps.toPath(), "- Click Continue\n- Assert confirmation\n", StandardCharsets.UTF_8);

            final File rootIncludeValid = new File(tempDir, "include_valid.yaml");
            Files.writeString(rootIncludeValid.toPath(), "_include: shared_fragment.steps\n", StandardCharsets.UTF_8);

            final File rootIncludeDataOnly = new File(tempDir, "include_data_only.yaml");
            Files.writeString(rootIncludeDataOnly.toPath(), "_include: data_only.yaml\n", StandardCharsets.UTF_8);

            final File cycleA = new File(tempDir, "cycle_a.yaml");
            final File cycleB = new File(tempDir, "cycle_b.yaml");
            Files.writeString(cycleA.toPath(), "_include: cycle_b.yaml\n", StandardCharsets.UTF_8);
            Files.writeString(cycleB.toPath(), "_include: cycle_a.yaml\n", StandardCharsets.UTF_8);

            final Map<String, Object> dataDetails = fileService.getFileDetails(dataOnlyFile);
            Assertions.assertEquals(Boolean.FALSE, dataDetails.get("executable"));
            Assertions.assertEquals(0, dataDetails.get("totalSteps"));
            Assertions.assertTrue(String.valueOf(dataDetails.get("nonExecutableReason")).contains("Data-only"));

            Assertions.assertEquals(Boolean.FALSE, fileService.getFileDetails(underscoreDataOnlyFile).get("executable"));
            Assertions.assertEquals(Boolean.FALSE, fileService.getFileDetails(perRowStepsOnlyFile).get("executable"));
            Assertions.assertEquals(Boolean.FALSE, fileService.getFileDetails(classicListFile).get("executable"));
            Assertions.assertEquals(Boolean.FALSE, fileService.getFileDetails(configOnlyFile).get("executable"));
            Assertions.assertEquals(0, ((List<?>) fileService.getFileDetails(configOnlyFile).get("datasets")).size(),
                "Config-only non-executable map without data section must not fabricate Dataset 1");
            Assertions.assertEquals(Boolean.FALSE, fileService.getFileDetails(emptyFile).get("executable"));
            Assertions.assertEquals(Boolean.FALSE, fileService.getFileDetails(commentOnlyStepsFile).get("executable"));

            Assertions.assertEquals(Boolean.TRUE, fileService.getFileDetails(validUnderscoreStepsFile).get("executable"));
            Assertions.assertEquals(2, fileService.getFileDetails(validUnderscoreStepsFile).get("totalSteps"));
            Assertions.assertEquals(Boolean.TRUE, fileService.getFileDetails(validBeforeAfterFile).get("executable"));
            Assertions.assertEquals(Boolean.TRUE, fileService.getFileDetails(rootIncludeValid).get("executable"));
            Assertions.assertEquals(Boolean.FALSE, fileService.getFileDetails(rootIncludeDataOnly).get("executable"));
            Assertions.assertEquals(Boolean.FALSE, fileService.getFileDetails(cycleA).get("executable"));

            fileService.clearYamlFilesCache();
            final List<YamlFileDto> allFiles = fileService.getYamlFilesList();
            final YamlFileDto dataDto = allFiles.stream().filter(f -> (folder + "/data_only.yaml").equals(f.file)).findFirst().orElseThrow();
            Assertions.assertFalse(dataDto.isExecutable());
            Assertions.assertFalse(dataDto.hasPlaybook, "Non-executable YAML should not trigger companion JSON playbook detection");
            Assertions.assertEquals(2, dataDto.datasets.size());
            Assertions.assertNotNull(fileService.getNonExecutableReason(folder + "/data_only.yaml"));
            Assertions.assertFalse(fileService.isExecutablePlaybook(folder + "/data_only.yaml"));

            final YamlFileDto validDto = allFiles.stream().filter(f -> (folder + "/valid_underscore_steps.yaml").equals(f.file)).findFirst().orElseThrow();
            Assertions.assertTrue(validDto.isExecutable());
            Assertions.assertEquals(2, validDto.getTotalSteps());
            Assertions.assertNull(validDto.getNonExecutableReason());
            Assertions.assertNull(fileService.getNonExecutableReason(folder + "/valid_underscore_steps.yaml"));
            Assertions.assertTrue(fileService.isExecutablePlaybook(folder + "/valid_underscore_steps.yaml"));

            final List<YamlFileDto> executableOnly = fileService.getExecutableYamlFilesList();
            Assertions.assertTrue(executableOnly.stream().anyMatch(f -> (folder + "/valid_underscore_steps.yaml").equals(f.file)));
            Assertions.assertTrue(executableOnly.stream().anyMatch(f -> (folder + "/include_valid.yaml").equals(f.file)));
            Assertions.assertFalse(executableOnly.stream().anyMatch(f -> (folder + "/data_only.yaml").equals(f.file)));
            Assertions.assertFalse(executableOnly.stream().anyMatch(f -> (folder + "/classic_dataset_list.yaml").equals(f.file)));
            Assertions.assertFalse(executableOnly.stream().anyMatch(f -> (folder + "/empty_draft.yaml").equals(f.file)));
        }
        finally
        {
            AuraQueueService.deleteDirRecursively(tempDir);
            fileService.clearYamlFilesCache();
        }
    }

    @Test
    public void testParsePlaybookSectionsDoesNotTurnDataOnlyYamlIntoSteps()
    {
        final AuraFileService fileService = new AuraFileService();

        final Map<String, Object> dataMapSections = fileService.parsePlaybookSections(
            "data:\n  - testId: alpha\n    username: alice\n    password: secret\n"
        );
        Assertions.assertEquals(Boolean.FALSE, dataMapSections.get("hasError"));
        Assertions.assertEquals(Boolean.FALSE, dataMapSections.get("executable"));
        Assertions.assertEquals(List.of(), dataMapSections.get("mainSteps"), "data: YAML must not leak raw keys into mainSteps");
        Assertions.assertEquals(1, ((List<?>) dataMapSections.get("dataMatrix")).size());
        Assertions.assertTrue(String.valueOf(dataMapSections.get("nonExecutableReason")).contains("Data-only"));

        final Map<String, Object> classicListSections = fileService.parsePlaybookSections(
            "- testId: first\n  priorityKey: yamlValue\n"
        );
        Assertions.assertEquals(Boolean.FALSE, classicListSections.get("hasError"));
        Assertions.assertEquals(Boolean.FALSE, classicListSections.get("executable"));
        Assertions.assertEquals(List.of(), classicListSections.get("mainSteps"), "Classic top-level dataset list must not become mainSteps");
        Assertions.assertEquals(1, ((List<?>) classicListSections.get("dataMatrix")).size());

        // Unicode and leading-digit dataset keys must still be recognized as non-executable dataset lists,
        // while natural-language step lists with spaces before colons remain executable.
        final Map<String, Object> unicodeListSections = fileService.parsePlaybookSections(
            "- testId: de1\n  straße: Hauptstraße 1\n  größe: L\n  2faCode: \"123456\"\n"
        );
        Assertions.assertEquals(Boolean.FALSE, unicodeListSections.get("hasError"));
        Assertions.assertEquals(Boolean.FALSE, unicodeListSections.get("executable"));
        Assertions.assertEquals(List.of(), unicodeListSections.get("mainSteps"));
        Assertions.assertEquals(1, ((List<?>) unicodeListSections.get("dataMatrix")).size());

        final Map<String, Object> naturalLanguageStepsSections = fileService.parsePlaybookSections(
            "- Open URL: https://example.com\n- Click Submit\n"
        );
        Assertions.assertEquals(Boolean.FALSE, naturalLanguageStepsSections.get("hasError"));
        Assertions.assertEquals(Boolean.TRUE, naturalLanguageStepsSections.get("executable"));
    }

    @Test
    public void testParsePlaybookSectionsValidatesRootIncludeExecutabilityAndUnicodeDatasetList() throws IOException
    {
        final AuraFileService fileService = new AuraFileService();
        final File resourcesDir = fileService.getResourcesDirectory();
        final String folder = "test_sections_include_" + UUID.randomUUID().toString().replace("-", "");
        final File tempDir = new File(resourcesDir, folder);
        Assertions.assertTrue(tempDir.mkdirs());
        try
        {
            final File fragmentSteps = new File(tempDir, "shared.steps");
            Files.writeString(fragmentSteps.toPath(), "- Open https://example.com\n- Verify title\n", StandardCharsets.UTF_8);

            final File dataOnlyFile = new File(tempDir, "data_only.yaml");
            Files.writeString(dataOnlyFile.toPath(), "data:\n  - testId: u1\n    straße: Bahnhofstraße\n", StandardCharsets.UTF_8);

            final File unicodeListFile = new File(tempDir, "unicode_list.yaml");
            Files.writeString(unicodeListFile.toPath(), "- testId: u1\n  straße: Bahnhofstraße\n  2faCode: \"999999\"\n", StandardCharsets.UTF_8);

            final File includeValid = new File(tempDir, "include_valid.yaml");
            final String includeValidContent = "_include: shared.steps\n";
            Files.writeString(includeValid.toPath(), includeValidContent, StandardCharsets.UTF_8);

            final File includeDataOnly = new File(tempDir, "include_data_only.yaml");
            final String includeDataOnlyContent = "_include: data_only.yaml\n";
            Files.writeString(includeDataOnly.toPath(), includeDataOnlyContent, StandardCharsets.UTF_8);

            final File includeMissing = new File(tempDir, "include_missing.yaml");
            final String includeMissingContent = "_include: does_not_exist.steps\n";
            Files.writeString(includeMissing.toPath(), includeMissingContent, StandardCharsets.UTF_8);

            Assertions.assertEquals(Boolean.FALSE, fileService.getFileDetails(unicodeListFile).get("executable"));

            final Map<String, Object> validSections = fileService.parsePlaybookSections(includeValidContent, includeValid);
            Assertions.assertEquals(Boolean.TRUE, validSections.get("executable"));
            Assertions.assertEquals(List.of("_include: shared.steps"), validSections.get("mainSteps"));

            final Map<String, Object> dataIncSections = fileService.parsePlaybookSections(includeDataOnlyContent, includeDataOnly);
            Assertions.assertEquals(Boolean.FALSE, dataIncSections.get("executable"),
                "Root _include targeting data-only YAML must not be marked executable in editor sections");
            Assertions.assertEquals(List.of("_include: data_only.yaml"), dataIncSections.get("mainSteps"));
            Assertions.assertNotNull(dataIncSections.get("nonExecutableReason"));

            final Map<String, Object> missingIncSections = fileService.parsePlaybookSections(includeMissingContent, includeMissing);
            Assertions.assertEquals(Boolean.FALSE, missingIncSections.get("executable"),
                "Root _include targeting missing file must not be marked executable in editor sections");
        }
        finally
        {
            AuraQueueService.deleteDirRecursively(tempDir);
            fileService.clearYamlFilesCache();
        }
    }

    @Test
    public void testValidateFileContentResolvesSiblingAndParentRelativeIncludesFromSubdirectory() throws IOException
    {
        final Path tempRoot = Files.createTempDirectory("aura-file-service-include-test");
        try
        {
            final Path resourcesDir = tempRoot.resolve("resources");
            Files.createDirectories(resourcesDir.resolve("tests/checkout"));
            Files.createDirectories(resourcesDir.resolve("fragments"));
            Files.createDirectories(resourcesDir.resolve("ai-playbooks/shared"));
            Files.createDirectories(resourcesDir.resolve("wrongdir"));

            Files.writeString(resourcesDir.resolve("tests/checkout/billing.steps"), "steps:\n  - Enter billing address\n", StandardCharsets.UTF_8);
            Files.writeString(resourcesDir.resolve("fragments/auth.steps"), "steps:\n  - Login user\n", StandardCharsets.UTF_8);
            Files.writeString(resourcesDir.resolve("ai-playbooks/shared/header.steps"), "steps:\n  - Check header\n", StandardCharsets.UTF_8);
            Files.writeString(resourcesDir.resolve("wrongdir/only-by-basename.steps"), "steps:\n  - Wrong file\n", StandardCharsets.UTF_8);
            Files.writeString(tempRoot.resolve("outside.steps"), "steps:\n  - Secret outside step\n", StandardCharsets.UTF_8);

            final AuraFileService fileService = new AuraFileService(resourcesDir.toFile(), true);
            final String content = """
                steps:
                  - _include: billing.steps
                  - _include: ../../fragments/auth.steps
                  - _include: shared/header.steps
                """;
            final List<ValidationIssue> issues = fileService.validateFileContent("tests/checkout/order.yaml", content);
            Assertions.assertFalse(
                issues.stream().anyMatch(i -> i.severity() == IssueSeverity.ERROR),
                "Expected sibling, parent-relative, and ai-playbooks/-relative includes to resolve without errors, got: " + issues
            );

            // Misspelled directory must not resolve via fuzzy basename fallback
            final List<ValidationIssue> misspelledIssues = fileService.validateFileContent(
                "tests/checkout/order.yaml",
                "steps:\n  - _include: misspelled/only-by-basename.steps\n"
            );
            Assertions.assertTrue(
                misspelledIssues.stream().anyMatch(i -> i.severity() == IssueSeverity.ERROR && i.message().contains("Included file does not exist")),
                "Misspelled directory must fail include validation instead of fuzzy basename matching"
            );

            // Path traversal and self-directory references must be rejected
            Assertions.assertFalse(AuraFileService.isSafeRelativePath("."));
            Assertions.assertFalse(AuraFileService.isSafeRelativePath("tests/.."));
            final List<ValidationIssue> traversalIssues = fileService.validateFileContent(
                "tests/checkout/order.yaml",
                "steps:\n  - _include: ../../../outside.steps\n"
            );
            Assertions.assertTrue(
                traversalIssues.stream().anyMatch(i -> i.severity() == IssueSeverity.ERROR && i.message().contains("Included file does not exist")),
                "Traversal outside resources directory must be rejected"
            );
        }
        finally
        {
            AuraQueueService.deleteDirRecursively(tempRoot.toFile());
        }
    }
}
