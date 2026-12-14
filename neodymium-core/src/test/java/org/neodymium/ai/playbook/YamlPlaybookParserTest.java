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
package org.neodymium.ai.playbook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.model.Playbook;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.resources.InMemoryResourceManager;

/**
 * Unit tests for {@link YamlPlaybookParser}.
 * Validates parsing of step hierarchies and datasets from YAML string content,
 * including strict format validation and empty playbook rejection.
 *
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
public class YamlPlaybookParserTest
{
    @Test
    public void testParseValidYamlPlaybook() throws IOException
    {
        final String yamlContent = """
            steps:
              - instruction: "Open demo store homepage"
                actions:
                  - type: "NAVIGATE"
                    target: "http://localhost:8080"
              - instruction: "Click login button"
                actions:
                  - type: "CLICK"
                    target: "#login-btn"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("test-playbook.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("test-playbook.yaml", manager);

        assertNotNull(playbook, "Parsed playbook should not be null.");
        assertEquals(2, playbook.getSteps().size(), "Should parse 2 top-level playbook steps.");
        assertEquals("Open demo store homepage", playbook.getSteps().get(0).getInstruction());
        assertEquals(1, playbook.getSteps().get(0).getActions().size());
        assertEquals("NAVIGATE", playbook.getSteps().get(0).getActions().get(0).getType());
        assertEquals("Click login button", playbook.getSteps().get(1).getInstruction());
        assertEquals(1, playbook.getSteps().get(1).getActions().size());
        assertEquals("CLICK", playbook.getSteps().get(1).getActions().get(0).getType());
    }

    @Test
    public void testParseStringSteps() throws IOException
    {
        final String yamlContent = """
            steps:
              - "Open homepage"
              - "Click button"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("test-string-playbook.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("test-string-playbook.yaml", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getSteps().size());
        assertEquals("Open homepage", playbook.getSteps().get(0).getInstruction());
        assertEquals("Click button", playbook.getSteps().get(1).getInstruction());
    }

    @Test
    public void testParseEmptyPlaybookThrowsException() throws Exception
    {
        final String yamlContent = """
            steps: []
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("empty-playbook.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> {
            parser.parse("empty-playbook.yaml", manager);
        });

        assertEquals("Playbook cannot be empty: empty-playbook.yaml parsed to 0 executable steps.", ex.getMessage());
    }

    @Test
    public void testParseInvalidStepMapShapeThrowsException() throws Exception
    {
        final String yamlContent = """
            steps:
              - invalid_key1: "value 1"
                invalid_key2: "value 2"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("invalid-map-playbook.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> {
            parser.parse("invalid-map-playbook.yaml", manager);
        });

        assertTrue(ex.getMessage().contains("Invalid playbook step format in file: invalid-map-playbook.yaml"));
    }

    @Test
    public void testParseEmptyJsonPlaybookThrowsException() throws Exception
    {
        final String jsonContent = "[]";

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("empty-recording.json", jsonContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> {
            parser.parse("empty-recording.json", manager);
        });

        assertEquals("Playbook cannot be empty: empty-recording.json parsed to 0 executable steps.", ex.getMessage());
    }

    @Test
    public void testParsePlaybookWithBeforeAndSteps() throws IOException
    {
        final String yamlContent = """
            before: |
              Open https://www.example.com
              Select English
            steps: |
              Click button
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("before-steps.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("before-steps.yaml", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getBeforeSteps().size());
        assertEquals(1, playbook.getSteps().size());
        assertEquals(3, playbook.getAllSteps().size());
        assertEquals("Open https://www.example.com", playbook.getBeforeSteps().get(0).getInstruction());
        assertEquals("Select English", playbook.getBeforeSteps().get(1).getInstruction());
        assertEquals("Click button", playbook.getSteps().get(0).getInstruction());
        assertEquals("before", playbook.getBeforeSteps().get(0).getBlock());
        assertEquals("before", playbook.getBeforeSteps().get(1).getBlock());
        assertEquals("steps", playbook.getSteps().get(0).getBlock());
    }

    @Test
    public void testParsePlaybookWithBeforeStepsAndAfter() throws IOException
    {
        final String yamlContent = """
            before: |
              Open https://www.example.com
              Accept cookies
            steps: |
              Search for product
              Add to cart
            after: |
              Clear cookies
              Close banner
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("lifecycle-playbook.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("lifecycle-playbook.yaml", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getBeforeSteps().size());
        assertEquals(2, playbook.getSteps().size());
        assertEquals(2, playbook.getAfterSteps().size());
        assertEquals(6, playbook.getAllSteps().size());
        assertEquals("Open https://www.example.com", playbook.getBeforeSteps().get(0).getInstruction());
        assertEquals("Accept cookies", playbook.getBeforeSteps().get(1).getInstruction());
        assertEquals("Search for product", playbook.getSteps().get(0).getInstruction());
        assertEquals("Add to cart", playbook.getSteps().get(1).getInstruction());
        assertEquals("Clear cookies", playbook.getAfterSteps().get(0).getInstruction());
        assertEquals("Close banner", playbook.getAfterSteps().get(1).getInstruction());
        assertEquals("before", playbook.getBeforeSteps().get(0).getBlock());
        assertEquals("steps", playbook.getSteps().get(0).getBlock());
        assertEquals("after", playbook.getAfterSteps().get(0).getBlock());
    }

    @Test
    public void testParsePlaybookWithAllBeforeAliases() throws IOException
    {
        final String yamlContent = """
            before: |
              Step before
            beforeEach: |
              Step beforeEach
            _beforeEach: |
              Step _beforeEach
            _beforeAll: |
              Step _beforeAll
            steps: |
              Main step
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("before-aliases.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("before-aliases.yaml", manager);

        assertNotNull(playbook);
        assertEquals(4, playbook.getBeforeSteps().size());
        assertEquals(1, playbook.getSteps().size());
        assertEquals(5, playbook.getAllSteps().size());
        assertEquals("Step before", playbook.getBeforeSteps().get(0).getInstruction());
        assertEquals("Step beforeEach", playbook.getBeforeSteps().get(1).getInstruction());
        assertEquals("Step _beforeEach", playbook.getBeforeSteps().get(2).getInstruction());
        assertEquals("Step _beforeAll", playbook.getBeforeSteps().get(3).getInstruction());
        assertEquals("Main step", playbook.getSteps().get(0).getInstruction());
    }

    @Test
    public void testParsePlaybookWithAllAfterAliases() throws IOException
    {
        final String yamlContent = """
            steps: |
              Main step
            after: |
              Step after
            afterEach: |
              Step afterEach
            _afterEach: |
              Step _afterEach
            _afterAll: |
              Step _afterAll
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("after-aliases.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("after-aliases.yaml", manager);

        assertNotNull(playbook);
        assertEquals(1, playbook.getSteps().size());
        assertEquals(4, playbook.getAfterSteps().size());
        assertEquals(5, playbook.getAllSteps().size());
        assertEquals("Main step", playbook.getSteps().get(0).getInstruction());
        assertEquals("Step after", playbook.getAfterSteps().get(0).getInstruction());
        assertEquals("Step afterEach", playbook.getAfterSteps().get(1).getInstruction());
        assertEquals("Step _afterEach", playbook.getAfterSteps().get(2).getInstruction());
        assertEquals("Step _afterAll", playbook.getAfterSteps().get(3).getInstruction());
    }

    @Test
    public void testParsePlaybookWithStructuredActionsInBeforeAndAfter() throws IOException
    {
        final String yamlContent = """
            before:
              - instruction: "Open home page"
                actions:
                  - type: "NAVIGATE"
                    target: "https://example.com"
            steps:
              - instruction: "Click login button"
                actions:
                  - type: "CLICK"
                    target: "#login-btn"
            after:
              - instruction: "Clear session"
                actions:
                  - type: "CLEAR_COOKIES"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("structured-lifecycle.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("structured-lifecycle.yaml", manager);

        assertNotNull(playbook);
        assertEquals(1, playbook.getBeforeSteps().size());
        assertEquals(1, playbook.getSteps().size());
        assertEquals(1, playbook.getAfterSteps().size());
        assertEquals(3, playbook.getAllSteps().size());
        assertEquals("Open home page", playbook.getBeforeSteps().get(0).getInstruction());
        assertEquals(1, playbook.getBeforeSteps().get(0).getActions().size());
        assertEquals("NAVIGATE", playbook.getBeforeSteps().get(0).getActions().get(0).getType());

        assertEquals("Click login button", playbook.getSteps().get(0).getInstruction());
        assertEquals(1, playbook.getSteps().get(0).getActions().size());
        assertEquals("CLICK", playbook.getSteps().get(0).getActions().get(0).getType());

        assertEquals("Clear session", playbook.getAfterSteps().get(0).getInstruction());
        assertEquals(1, playbook.getAfterSteps().get(0).getActions().size());
        assertEquals("CLEAR_COOKIES", playbook.getAfterSteps().get(0).getActions().get(0).getType());
    }

    @Test
    public void testParsePlaybookWithIncludesInBeforeAndAfter() throws IOException
    {
        final String mainYaml = """
            before: |
              _include: setup.yaml
            steps: |
              Main step
            after: |
              _include: teardown.yaml
            """;

        final String setupYaml = """
            steps: |
              Setup step 1
              Setup step 2
            """;

        final String teardownYaml = """
            steps: |
              Teardown step 1
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("main.yaml", mainYaml);
        manager.write("setup.yaml", setupYaml);
        manager.write("teardown.yaml", teardownYaml);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("main.yaml", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getBeforeSteps().size());
        assertEquals(1, playbook.getSteps().size());
        assertEquals(1, playbook.getAfterSteps().size());
        assertEquals(4, playbook.getAllSteps().size(), "Should parse 4 inlined steps across before, steps, and after blocks");

        assertEquals("Setup step 1", playbook.getBeforeSteps().get(0).getInstruction());
        assertEquals("setup.yaml", playbook.getBeforeSteps().get(0).getSourceFile());

        assertEquals("Setup step 2", playbook.getBeforeSteps().get(1).getInstruction());
        assertEquals("setup.yaml", playbook.getBeforeSteps().get(1).getSourceFile());

        assertEquals("Main step", playbook.getSteps().get(0).getInstruction());
        assertEquals("main.yaml", playbook.getSteps().get(0).getSourceFile());

        assertEquals("Teardown step 1", playbook.getAfterSteps().get(0).getInstruction());
        assertEquals("teardown.yaml", playbook.getAfterSteps().get(0).getSourceFile());
    }

    @Test
    public void testParseYamlAnchorList() throws IOException
    {
        final String yamlContent = """
            search: &search
              - "Enter query into search box"
              - "Click submit search"
              - "Verify results page is shown"

            steps:
              - "Open homepage"
              - *search
              - "Open another page"
              - *search
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("anchor-list-playbook.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("anchor-list-playbook.yaml", manager);

        assertNotNull(playbook);
        assertEquals(8, playbook.getSteps().size(), "Should expand nested list anchors into sequential steps");
        assertEquals("Open homepage", playbook.getSteps().get(0).getInstruction());
        assertEquals("Enter query into search box", playbook.getSteps().get(1).getInstruction());
        assertEquals("Click submit search", playbook.getSteps().get(2).getInstruction());
        assertEquals("Verify results page is shown", playbook.getSteps().get(3).getInstruction());
        assertEquals("Open another page", playbook.getSteps().get(4).getInstruction());
        assertEquals("Enter query into search box", playbook.getSteps().get(5).getInstruction());
        assertEquals("Click submit search", playbook.getSteps().get(6).getInstruction());
        assertEquals("Verify results page is shown", playbook.getSteps().get(7).getInstruction());
    }

    @Test
    public void testParseYamlAnchorBlockScalar() throws IOException
    {
        final String yamlContent = """
            search: &search |
              Enter query into search box
              Click submit search

            steps:
              - "Open homepage"
              - *search
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("anchor-block-playbook.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("anchor-block-playbook.yaml", manager);

        assertNotNull(playbook);
        assertEquals(3, playbook.getSteps().size(), "Should split multiline block scalar in list into individual steps");
        assertEquals("Open homepage", playbook.getSteps().get(0).getInstruction());
        assertEquals("Enter query into search box", playbook.getSteps().get(1).getInstruction());
        assertEquals("Click submit search", playbook.getSteps().get(2).getInstruction());
    }

    /**
     * Anchor/alias reuse across three site variants with data sets. This mirrors the structure of
     * {@code verla/SearchTest_German.yaml} in the e2e module, but is kept inline because the core module
     * must not depend on resources that live in {@code neodymium-e2e-tests}.
     */
    @Test
    public void testParseSearchTestGermanYaml() throws IOException
    {
        final String yamlContent = """
            search: &search
              - Gib "${searchQuery}" in das Suchfeld ein.
              - Ein Suchvorschlag-Dropdown ist sichtbar und enthält mindestens 6 Einträge.
              - Klicke auf "View All", um alle Suchergebnisse zu sehen.
              - Eine Suchergebnisseite wird angezeigt und zeigt die Suchergebnisse für "${searchQuery}".
              - Ein Feld für die Anzahl der Suchergebnisse wird angezeigt.
              - Die Anzahl der Ergebnisse '${resultCount}' ist zu sehen.
              - Auf der linken Seite wird eine Box mit Kategorien, Farben, Preis und Angebot angezeigt (visual-full).

            steps:
              - Öffne ${verla.url}/verla-perfect/index.html
              - Öffne das Länder-Dropdown.
              - Klicke "${country}".
              - Die gezeigte Landesflagge ist die Flagge von "${country}" (visual).
              - *search

              - Öffne ${verla.url}/verla-normal/index.html
              - *search

              - Öffne ${verla.url}/verla-bad/index.html
              - *search

            data:
              - testId: "US"
                country: "United States"
                searchQuery: "minimalist"
                resultCount: 33
              - testId: "DE"
                country: "Germany"
                searchQuery: "sandfarben"
                resultCount: 41
              - testId: "FIN"
                country: "Finland"
                searchQuery: "moderni"
                resultCount: 35
            """;
        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("SearchTest_German.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("SearchTest_German.yaml", manager);

        assertNotNull(playbook);
        // 4 initial steps + 7 search steps + 1 open step + 7 search steps + 1 open step + 7 search steps = 27 steps
        assertEquals(27, playbook.getSteps().size());
        assertEquals(3, playbook.getDataSets().size());
        assertEquals("US", playbook.getDataSets().get(0).get("testId").value());
    }

    @Test
    public void testParseGroupedStepsMultilineBlock() throws IOException
    {
        final String yamlContent = """
            steps: |
              1. Open demo store homepage
              Add first product to cart:
                - Locate the first product card and hover over it
                - Click its 'Add to Cart' button
                - When this string '${testId}' is not equal 'bad', click the size 'S'
              Verify cart count is '1'
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("grouped-multiline.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("grouped-multiline.yaml", manager);

        assertNotNull(playbook);
        assertEquals(3, playbook.getSteps().size(), "Should parse 3 top-level steps");
        assertEquals("1. Open demo store homepage", playbook.getSteps().get(0).getInstruction());
        assertFalse(playbook.getSteps().get(0).hasSubSteps());

        final PlaybookStep groupStep = playbook.getSteps().get(1);
        assertEquals("Add first product to cart", groupStep.getInstruction(), "Trailing colon should be stripped from goal header");
        assertTrue(groupStep.hasSubSteps(), "Group step must have sub-steps");
        assertEquals(3, groupStep.getSubSteps().size(), "Should have 3 child milestones");
        assertEquals("Locate the first product card and hover over it", groupStep.getSubSteps().get(0).getInstruction());
        assertEquals("Click its 'Add to Cart' button", groupStep.getSubSteps().get(1).getInstruction());
        assertEquals("When this string '${testId}' is not equal 'bad', click the size 'S'", groupStep.getSubSteps().get(2).getInstruction());
        assertEquals(groupStep, groupStep.getSubSteps().get(0).getParent(), "Child step parent reference must point to group step");

        assertEquals("Verify cart count is '1'", playbook.getSteps().get(2).getInstruction());
        assertFalse(playbook.getSteps().get(2).hasSubSteps());
    }

    @Test
    public void testParseGroupedStepsStructuredYaml() throws IOException
    {
        final String yamlContent = """
            steps:
              - "Open demo store homepage"
              - Add first product to cart:
                  - "Locate the first product card and hover over it"
                  - "Click its 'Add to Cart' button"
              - "Verify cart count is '1'"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("grouped-structured.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("grouped-structured.yaml", manager);

        assertNotNull(playbook);
        assertEquals(3, playbook.getSteps().size());
        assertEquals("Open demo store homepage", playbook.getSteps().get(0).getInstruction());

        final PlaybookStep groupStep = playbook.getSteps().get(1);
        assertEquals("Add first product to cart", groupStep.getInstruction());
        assertTrue(groupStep.hasSubSteps());
        assertEquals(2, groupStep.getSubSteps().size());
        assertEquals("Locate the first product card and hover over it", groupStep.getSubSteps().get(0).getInstruction());
        assertEquals("Click its 'Add to Cart' button", groupStep.getSubSteps().get(1).getInstruction());
        assertEquals(groupStep, groupStep.getSubSteps().get(0).getParent());

        assertEquals("Verify cart count is '1'", playbook.getSteps().get(2).getInstruction());
    }

    @Test
    public void testParseGroupedStepsWithInstructionAndSubSteps() throws IOException
    {
        final String yamlContent = """
            steps:
              - instruction: "Select product variant and purchase"
                subSteps:
                  - "Select size M"
                  - "Select color Blue"
                  - "Click Add to Cart"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("instruction-substeps.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("instruction-substeps.yaml", manager);

        assertNotNull(playbook);
        assertEquals(1, playbook.getSteps().size());

        final PlaybookStep groupStep = playbook.getSteps().get(0);
        assertEquals("Select product variant and purchase", groupStep.getInstruction());
        assertTrue(groupStep.hasSubSteps());
        assertEquals(3, groupStep.getSubSteps().size());
        assertEquals("Select size M", groupStep.getSubSteps().get(0).getInstruction());
        assertEquals("Select color Blue", groupStep.getSubSteps().get(1).getInstruction());
        assertEquals("Click Add to Cart", groupStep.getSubSteps().get(2).getInstruction());
    }

    @Test
    public void testDuplicateStepInstructionsResolveDistinctLineNumbers() throws IOException
    {
        final String yamlContent = """
            steps: |
              Locate the promo code input field:
                - and type '10p-off' into it.
                - Submit the form.

              Locate the promo code input field:
                - clear its content
                - type 'FREEGIFT' into it
                - Assert promo line item is shown (bug).
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("duplicate-steps.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("duplicate-steps.yaml", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getSteps().size());

        final PlaybookStep firstOccurrence = playbook.getSteps().get(0);
        final PlaybookStep secondOccurrence = playbook.getSteps().get(1);

        assertEquals("Locate the promo code input field", firstOccurrence.getInstruction());
        assertEquals("Locate the promo code input field", secondOccurrence.getInstruction());

        assertEquals(2, firstOccurrence.getLineNumber());
        assertEquals(6, secondOccurrence.getLineNumber());

        assertTrue(secondOccurrence.isBug());
        assertFalse(firstOccurrence.isBug());
    }

    @Test
    public void testLegacyJsonRecordingNormalizationWithParentBugFlag() throws Exception
    {
        final String legacyJson = """
            [
              {
                "instruction": "Locate the promo code input field",
                "bug": true,
                "subSteps": [
                  {
                    "instruction": "clear its content",
                    "bug": false
                  },
                  {
                    "instruction": "Assert promo line item is shown",
                    "bug": true
                  }
                ]
              }
            ]
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("recording.json", legacyJson);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("recording.json", manager);

        assertNotNull(playbook);
        assertEquals(1, playbook.getSteps().size());

        final PlaybookStep parent = playbook.getSteps().get(0);
        assertTrue(parent.isBug(), "Parent should still evaluate to true when queried dynamically");

        final PlaybookStep sub0 = parent.getSubSteps().get(0);
        assertFalse(sub0.isBug(), "sub0 must be normalized to false and not inherit bug from parent");

        final PlaybookStep sub1 = parent.getSubSteps().get(1);
        assertTrue(sub1.isBug(), "sub1 must preserve its own bug flag");
    }

    @Test
    public void testParsePlaybookWithRootProperties() throws IOException
    {
        final String yamlContent = """
            _properties:
              neodymium.ai.tokenBudget.input: 1500000
              neodymium:
                ai:
                  tokenBudget:
                    output: 75000
              skipReplay: true

            steps:
              - "Open homepage"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("properties-playbook.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("properties-playbook.yaml", manager);

        assertNotNull(playbook);
        assertEquals(1, playbook.getSteps().size());
        assertEquals(1, playbook.getDataSets().size(), "Should generate a default dataset when _properties is present without data");

        final Map<String, SessionData.DataEntry> dataset = playbook.getDataSets().get(0);
        assertEquals("1500000", dataset.get("neodymium.ai.tokenBudget.input").value());
        assertEquals("75000", dataset.get("neodymium.ai.tokenBudget.output").value());
        assertEquals("true", dataset.get("neodymium.ai.skipReplay").value());
    }

    @Test
    public void testParsePlaybookWithPropertiesAndDataRows() throws IOException
    {
        final String yamlContent = """
            _properties:
              neodymium.ai.tokenBudget.input: 1000000

            steps:
              - "Open homepage"

            data:
              - testId: "row1"
                searchTerm: "Vitamin"
              - testId: "row2"
                searchTerm: "Moisturizer"
                _properties:
                  neodymium.ai.tokenBudget.input: 2500000
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("properties-data-playbook.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("properties-data-playbook.yaml", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getDataSets().size());

        final Map<String, SessionData.DataEntry> row1 = playbook.getDataSets().get(0);
        assertEquals("row1", row1.get("testId").value());
        assertEquals("Vitamin", row1.get("searchTerm").value());
        assertEquals("1000000", row1.get("neodymium.ai.tokenBudget.input").value(), "Row 1 should inherit root _properties");

        final Map<String, SessionData.DataEntry> row2 = playbook.getDataSets().get(1);
        assertEquals("row2", row2.get("testId").value());
        assertEquals("Moisturizer", row2.get("searchTerm").value());
        assertEquals("2500000", row2.get("neodymium.ai.tokenBudget.input").value(), "Row 2 should override root _properties");
    }

    @Test
    public void testParsePlaybookWithPropertiesKeywordAndUnderscoreData() throws IOException
    {
        final String yamlContent = """
            properties:
              tokenBudget.input: 1200000

            steps:
              - "Open homepage"

            _data:
              - testId: "rowA"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("properties-alt-playbook.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("properties-alt-playbook.yaml", manager);

        assertNotNull(playbook);
        assertEquals(1, playbook.getDataSets().size());

        final Map<String, SessionData.DataEntry> row = playbook.getDataSets().get(0);
        assertEquals("rowA", row.get("testId").value());
        assertEquals("1200000", row.get("tokenBudget.input").value());
    }

    /**
     * Verifies that steps resolved from a statically-parsed {@code _include:} directive are inlined
     * directly into the top-level playbook steps list without synthetic container wrapper nodes,
     * retaining their original source file name and line number, and having no parent.
     */
    @Test
    public void testStaticIncludeStepsAreInlinedWithOriginalSourceLocation() throws IOException
    {
        final String hostYaml = """
            steps:
              - "Navigate to homepage"
              - include: shared-login.yaml
              - "Verify dashboard"
            """;

        final String includedYaml = """
            steps:
              - "Enter username"
              - "Enter password"
              - "Click login"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("host.yaml", hostYaml);
        manager.write("shared-login.yaml", includedYaml);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("host.yaml", manager);

        final List<PlaybookStep> steps = playbook.getSteps();

        // We expect 5 steps: "Navigate to homepage", 3 login steps, "Verify dashboard"
        assertEquals(5, steps.size(), "Parsed step count should equal inlined steps without include wrappers");

        // Step 0: "Navigate to homepage" — native host step
        assertEquals("host.yaml", steps.get(0).getSourceFile());
        assertNull(steps.get(0).getParent());

        // Steps 1..3: Included login steps from shared-login.yaml
        assertEquals("Enter username", steps.get(1).getInstruction());
        assertEquals("shared-login.yaml", steps.get(1).getSourceFile());
        assertNull(steps.get(1).getParent());
        assertFalse(steps.get(1).hasSubSteps());

        assertEquals("Enter password", steps.get(2).getInstruction());
        assertEquals("shared-login.yaml", steps.get(2).getSourceFile());
        assertNull(steps.get(2).getParent());
        assertFalse(steps.get(2).hasSubSteps());

        assertEquals("Click login", steps.get(3).getInstruction());
        assertEquals("shared-login.yaml", steps.get(3).getSourceFile());
        assertNull(steps.get(3).getParent());
        assertFalse(steps.get(3).hasSubSteps());

        // Step 4: "Verify dashboard" — native host step
        assertEquals("Verify dashboard", steps.get(4).getInstruction());
        assertEquals("host.yaml", steps.get(4).getSourceFile());
        assertNull(steps.get(4).getParent());
    }

    /**
     * Verifies that nested static includes (include inside include) inline recursively all the way up
     * to the top level, with each step preserving its origin file and line number.
     */
    @Test
    public void testNestedStaticIncludeStepsAreInlinedRecursively() throws IOException
    {
        final String hostYaml = """
            steps:
              - "Setup"
              - include: middle.yaml
            """;

        final String middleYaml = """
            steps:
              - "Middle step"
              - include: leaf.yaml
            """;

        final String leafYaml = """
            steps:
              - "Leaf step A"
              - "Leaf step B"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("host.yaml", hostYaml);
        manager.write("middle.yaml", middleYaml);
        manager.write("leaf.yaml", leafYaml);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("host.yaml", manager);

        final List<PlaybookStep> steps = playbook.getSteps();

        // "Setup" (host.yaml), "Middle step" (middle.yaml), "Leaf step A" (leaf.yaml), "Leaf step B" (leaf.yaml)
        assertEquals(4, steps.size(), "Nested static includes should expand to 4 top-level inlined steps");

        assertEquals("host.yaml", steps.get(0).getSourceFile());
        assertEquals("middle.yaml", steps.get(1).getSourceFile());
        assertEquals("leaf.yaml", steps.get(2).getSourceFile());
        assertEquals("leaf.yaml", steps.get(3).getSourceFile());

        for (final PlaybookStep step : steps)
        {
            assertNull(step.getParent());
            assertFalse(step.hasSubSteps());
        }
    }

    @Test
    public void testParseIncludedStepListFragment() throws IOException
    {
        final String hostYaml = """
            steps: |
              Navigate to homepage
              Accept cookies
              _include: checkout.steps
            """;

        final String checkoutSteps = """
            - Select payment method
            - Enter payment credentials
            - Confirm order
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("stokkeTest.yml", hostYaml);
        manager.write("checkout.steps", checkoutSteps);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("stokkeTest.yml", manager);

        final List<PlaybookStep> steps = playbook.getSteps();
        assertEquals(5, steps.size(), "Should expand included list fragment steps into 5 total steps");
        assertEquals("Navigate to homepage", steps.get(0).getInstruction());
        assertEquals("Accept cookies", steps.get(1).getInstruction());
        assertEquals("Select payment method", steps.get(2).getInstruction());
        assertEquals("Enter payment credentials", steps.get(3).getInstruction());
        assertEquals("Confirm order", steps.get(4).getInstruction());
    }

    @Test
    public void testParseYamlListStepWithInlineColonAndInclude() throws IOException
    {
        final String hostYaml = """
            steps:
              - Start checkout.
              - If checkout page is not loaded, click retry and _include: fragments/restart.steps
              - Validate checkout page is loaded.
            """;

        final String restartSteps = """
            - Click start checkout again
            - Save error message
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("host.yml", hostYaml);
        manager.write("fragments/restart.steps", restartSteps);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("host.yml", manager);

        final List<PlaybookStep> steps = playbook.getSteps();
        assertEquals(3, steps.size());
        assertEquals("Start checkout.", steps.get(0).getInstruction());
        assertEquals("If checkout page is not loaded, click retry and _include: fragments/restart.steps", steps.get(1).getInstruction());
        assertEquals("Validate checkout page is loaded.", steps.get(2).getInstruction());
    }

    @Test
    public void testParseYamlListStepWithParentheticalHintColon() throws IOException
    {
        final String yamlContent = """
            steps:
              - Generate random email address (hint: use java method)
              - Enter email ${randomEmail} address and continue.
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("hint-playbook.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("hint-playbook.yaml", manager);

        final List<PlaybookStep> steps = playbook.getSteps();
        assertEquals(2, steps.size());
        assertEquals("Generate random email address (hint: use java method)", steps.get(0).getInstruction());
        assertEquals("Enter email ${randomEmail} address and continue.", steps.get(1).getInstruction());
    }

    @Test
    public void testParseMultilineStringWithBulletedInclude() throws IOException
    {
        final String hostYaml = """
            steps: |
              - _include: fragments/open-pdp.yaml
              - Verify the product name headline is visible.
            """;

        final String fragmentYaml = """
            steps:
              - Open homepage in the browser
              - Click on the first product card.
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("host.yaml", hostYaml);
        manager.write("fragments/open-pdp.yaml", fragmentYaml);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("host.yaml", manager);

        final List<PlaybookStep> steps = playbook.getSteps();
        assertEquals(3, steps.size(), "Should expand bulleted include inside multiline string scalar into 3 inlined steps");
        assertEquals("Open homepage in the browser", steps.get(0).getInstruction());
        assertEquals("Click on the first product card.", steps.get(1).getInstruction());
        assertEquals("Verify the product name headline is visible.", steps.get(2).getInstruction());
    }

    @Test
    public void testUnresolvedIncludeDirectiveThrowsException() throws IOException
    {
        final String badIncludeYaml = """
            steps:
              - "_include: fragments/missing-file.yaml"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("bad-include.yaml", badIncludeYaml);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Exception ex = assertThrows(Exception.class, () -> {
            parser.parse("bad-include.yaml", manager);
        });

        assertNotNull(ex.getMessage());
    }

    @Test
    public void testJsonRecordedStepsStatusResetToPendingOnParse() throws IOException
    {
        final String jsonContent = """
            [
              {
                "instruction": "Step 1: Open page",
                "status": "SUCCESS",
                "durationMs": 5432,
                "startTimeMs": 1700000000000
              },
              {
                "instruction": "Step 2: Click button",
                "status": "HEALED",
                "durationMs": 1234,
                "startTimeMs": 1700000005432
              }
            ]
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("recorded.json", jsonContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("recorded.json", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getSteps().size());

        final PlaybookStep s1 = playbook.getSteps().get(0);
        assertEquals(PlaybookStepStatus.PENDING, s1.getStatus(), "Step 1 status must be reset to PENDING");
        assertEquals(PlaybookStepStatus.SUCCESS, s1.getRecordedStatus(), "Step 1 recordedStatus must preserve SUCCESS");
        assertNull(s1.getDurationMs(), "Step 1 duration must be reset to null");
        assertNull(s1.getStartTimeMs(), "Step 1 startTimeMs must be reset to null");

        final PlaybookStep s2 = playbook.getSteps().get(1);
        assertEquals(PlaybookStepStatus.PENDING, s2.getStatus(), "Step 2 status must be reset to PENDING");
        assertEquals(PlaybookStepStatus.HEALED, s2.getRecordedStatus(), "Step 2 recordedStatus must preserve HEALED");
        assertNull(s2.getDurationMs(), "Step 2 duration must be reset to null");
        assertNull(s2.getStartTimeMs(), "Step 2 startTimeMs must be reset to null");
    }

    @Test
    public void testJsonRecordedStepsPreserveRecordedFailureReasonAcrossReset() throws IOException
    {
        final String jsonContent = """
            [
              {
                "instruction": "Step 1: Failing step",
                "status": "FAILED",
                "failed": true,
                "failureReason": "Target element not found",
                "durationMs": 1000,
                "startTimeMs": 1700000000000
              }
            ]
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("failed-recorded.json", jsonContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("failed-recorded.json", manager);

        assertNotNull(playbook);
        assertEquals(1, playbook.getSteps().size());

        final PlaybookStep s1 = playbook.getSteps().get(0);
        assertEquals(PlaybookStepStatus.PENDING, s1.getStatus(), "Status must be reset to PENDING for new execution");
        assertFalse(s1.isFailed(), "Failed flag must be reset to false for new execution");
        assertNull(s1.getFailureReason(), "Failure reason must be reset to null for new execution");
        assertEquals(PlaybookStepStatus.FAILED, s1.getRecordedStatus(), "Recorded status must be preserved");
        assertEquals("Target element not found", s1.getRecordedFailureReason(), "Recorded failure reason must be preserved");
    }

    @Test
    public void testJsonRecordedStepsOverwriteStalePendingRecordedStatusOnReset() throws IOException
    {
        final String jsonContent = """
            [
              {
                "instruction": "Step 1: Legacy failing step",
                "status": "FAILED",
                "failed": true,
                "failureReason": "Missing element",
                "recordedStatus": "PENDING",
                "recordedFailureReason": "   "
              }
            ]
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("stale-recorded-status.json", jsonContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("stale-recorded-status.json", manager);

        assertNotNull(playbook);
        assertEquals(1, playbook.getSteps().size());

        final PlaybookStep s1 = playbook.getSteps().get(0);
        assertEquals(PlaybookStepStatus.PENDING, s1.getStatus(), "Status must be reset to PENDING for new execution");
        assertFalse(s1.isFailed(), "Failed flag must be reset to false for new execution");
        assertNull(s1.getFailureReason(), "Failure reason must be reset to null for new execution");
        assertEquals(PlaybookStepStatus.FAILED, s1.getRecordedStatus(), "Stale recordedStatus=PENDING must be replaced by terminal status");
        assertEquals("Missing element", s1.getRecordedFailureReason(), "Blank recordedFailureReason must be replaced by failureReason");
    }

    @Test
    public void testParsePlaybookWithFoldedBlockScalarSteps() throws IOException
    {
        final String yamlContent = """
            steps:
              - Click the "Add to Cart" button.
              - >-
                Verify the cart header is displayed.
                Verify the cart items section is displayed.
                Verify the product is displayed in the cart.
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("self-include-test.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("self-include-test.yaml", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getSteps().size(), "Folded block scalar lines must be grouped under a composite parent step");
        assertEquals("Click the \"Add to Cart\" button.", playbook.getSteps().get(0).getInstruction());
        final PlaybookStep parent = playbook.getSteps().get(1);
        assertEquals("Detailed verification", parent.getInstruction());
        assertTrue(parent.hasSubSteps());
        assertEquals(3, parent.getSubSteps().size());
        assertEquals("Verify the cart header is displayed.", parent.getSubSteps().get(0).getInstruction());
        assertEquals("Verify the cart items section is displayed.", parent.getSubSteps().get(1).getInstruction());
        assertEquals("Verify the product is displayed in the cart.", parent.getSubSteps().get(2).getInstruction());
        assertEquals(parent, parent.getSubSteps().get(0).getParent());
    }

    @Test
    public void testParsePlaybookWithCommentPrecedingFoldedBlockScalar() throws IOException
    {
        final String yamlContent = """
            steps:
              - Click the "Add to Cart" button.
              # Detailed verification of the cart page
              - >-
                Verify the cart header is displayed.
                Verify the cart items section is displayed.
                Verify the product is displayed in the cart.
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("self-include-comment.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("self-include-comment.yaml", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getSteps().size());
        assertEquals("Click the \"Add to Cart\" button.", playbook.getSteps().get(0).getInstruction());
        final PlaybookStep parent = playbook.getSteps().get(1);
        assertEquals("Detailed verification of the cart page", parent.getInstruction());
        assertTrue(parent.hasSubSteps());
        assertEquals(3, parent.getSubSteps().size());
        assertEquals("Verify the cart header is displayed.", parent.getSubSteps().get(0).getInstruction());
        assertEquals(parent, parent.getSubSteps().get(0).getParent());
    }

    @Test
    public void testParsePlaybookWithFoldedBlockScalarChompedSteps() throws IOException
    {
        final String yamlContent = """
            steps:
              - >-
                Verify the cart header is displayed.
                Verify the cart items section is displayed.
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("chomped-folded.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("chomped-folded.yaml", manager);

        assertNotNull(playbook);
        assertEquals(1, playbook.getSteps().size());
        final PlaybookStep parent = playbook.getSteps().get(0);
        assertTrue(parent.hasSubSteps());
        assertEquals(2, parent.getSubSteps().size());
        assertEquals("Verify the cart header is displayed.", parent.getSubSteps().get(0).getInstruction());
        assertEquals("Verify the cart items section is displayed.", parent.getSubSteps().get(1).getInstruction());
    }

    @Test
    public void testParsePlaybookWithInlineCommentOnFoldedBlockScalar() throws IOException
    {
        final String yamlContent = """
            steps:
              - >- # Cart verification
                Verify the cart header is displayed.
                Verify the cart items section is displayed.
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("inline-comment-folded.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("inline-comment-folded.yaml", manager);

        assertNotNull(playbook);
        assertEquals(1, playbook.getSteps().size());
        final PlaybookStep parent = playbook.getSteps().get(0);
        assertEquals("Cart verification", parent.getInstruction());
        assertTrue(parent.hasSubSteps());
        assertEquals(2, parent.getSubSteps().size());
        assertEquals("Verify the cart header is displayed.", parent.getSubSteps().get(0).getInstruction());
        assertEquals("Verify the cart items section is displayed.", parent.getSubSteps().get(1).getInstruction());
    }

    @Test
    public void testParsePlaybookWithLiteralBlockScalarSteps() throws IOException
    {
        final String yamlContent = """
            steps:
              - |
                Verify subtotal is displayed.
                Verify total is displayed.
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("literal-scalar.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("literal-scalar.yaml", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getSteps().size(), "Literal scalar without - >- must parse as normal steps");
        assertFalse(playbook.getSteps().get(0).hasSubSteps());
        assertEquals("Verify subtotal is displayed.", playbook.getSteps().get(0).getInstruction());
        assertFalse(playbook.getSteps().get(1).hasSubSteps());
        assertEquals("Verify total is displayed.", playbook.getSteps().get(1).getInstruction());
    }

    @Test
    public void testParsePlaybookWithPlainFoldedScalarWithoutDashIsNormalSteps() throws IOException
    {
        final String yamlContent = """
            steps:
              - >
                Step 1
                Step 2
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("plain-folded.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("plain-folded.yaml", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getSteps().size(), "Folded scalar without - >- must parse as normal steps");
        assertFalse(playbook.getSteps().get(0).hasSubSteps());
        assertEquals("Step 1", playbook.getSteps().get(0).getInstruction());
        assertFalse(playbook.getSteps().get(1).hasSubSteps());
        assertEquals("Step 2", playbook.getSteps().get(1).getInstruction());
    }

    @Test
    public void testParsePlaybookWithMultilineBlockScalarAndFoldedSubsteps() throws IOException
    {
        final String yamlContent = """
            steps: |
              Open https://verla.xceptance.com/index.html
              Locate product card and click Add
              # Verification block
              - >-
                Verify the cart header is displayed.
                Verify the cart items section is displayed.
              Click checkout button
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("multiline-substeps.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("multiline-substeps.yaml", manager);

        assertNotNull(playbook);
        assertEquals(4, playbook.getSteps().size(), "Must parse 3 top-level steps and 1 parent step containing substeps");
        assertEquals("Open https://verla.xceptance.com/index.html", playbook.getSteps().get(0).getInstruction());
        assertFalse(playbook.getSteps().get(0).hasSubSteps());

        assertEquals("Locate product card and click Add", playbook.getSteps().get(1).getInstruction());
        assertFalse(playbook.getSteps().get(1).hasSubSteps());

        final PlaybookStep parent = playbook.getSteps().get(2);
        assertEquals("Verification block", parent.getInstruction());
        assertTrue(parent.hasSubSteps());
        assertEquals(2, parent.getSubSteps().size());
        assertEquals("Verify the cart header is displayed.", parent.getSubSteps().get(0).getInstruction());
        assertEquals("Verify the cart items section is displayed.", parent.getSubSteps().get(1).getInstruction());

        assertEquals("Click checkout button", playbook.getSteps().get(3).getInstruction());
        assertFalse(playbook.getSteps().get(3).hasSubSteps());
    }

    @Test
    public void testParsePlaybookWithArrowSubstepsAndComment() throws IOException
    {
        final String yamlContent = """
            steps: |
              Navigate to homepage
              # Detailed verification of the cart page
              ->-
              Verify the cart header is displayed.
              Verify the cart items section is displayed.
              Verify the product is displayed in the cart.
              - Click checkout button
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("arrow-with-comment.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("arrow-with-comment.yaml", manager);

        assertNotNull(playbook);
        assertEquals(3, playbook.getSteps().size(), "Must contain 3 top-level steps: Navigate, parent arrow step, and Click checkout");
        assertEquals("Navigate to homepage", playbook.getSteps().get(0).getInstruction());
        assertFalse(playbook.getSteps().get(0).hasSubSteps());

        final PlaybookStep parent = playbook.getSteps().get(1);
        assertEquals("Detailed verification of the cart page", parent.getInstruction());
        assertTrue(parent.hasSubSteps());
        assertEquals(3, parent.getSubSteps().size());
        assertEquals("Verify the cart header is displayed.", parent.getSubSteps().get(0).getInstruction());
        assertEquals("Verify the cart items section is displayed.", parent.getSubSteps().get(1).getInstruction());
        assertEquals("Verify the product is displayed in the cart.", parent.getSubSteps().get(2).getInstruction());
        assertEquals(parent, parent.getSubSteps().get(0).getParent());

        assertEquals("Click checkout button", playbook.getSteps().get(2).getInstruction());
        assertFalse(playbook.getSteps().get(2).hasSubSteps());
    }

    @Test
    public void testParsePlaybookWithArrowSubstepsWithoutComment() throws IOException
    {
        final String yamlContent = """
            steps: |
              Navigate to homepage
              ->-
              Verify the cart header is displayed.
              Verify the cart items section is displayed.
              - Click checkout button
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("arrow-without-comment.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("arrow-without-comment.yaml", manager);

        assertNotNull(playbook);
        assertEquals(3, playbook.getSteps().size());
        assertEquals("Navigate to homepage", playbook.getSteps().get(0).getInstruction());

        final PlaybookStep parent = playbook.getSteps().get(1);
        assertEquals("Substeps begining with Verify the cart header is displayed.", parent.getInstruction());
        assertTrue(parent.hasSubSteps());
        assertEquals(2, parent.getSubSteps().size());
        assertEquals("Verify the cart header is displayed.", parent.getSubSteps().get(0).getInstruction());
        assertEquals("Verify the cart items section is displayed.", parent.getSubSteps().get(1).getInstruction());
        assertEquals(parent, parent.getSubSteps().get(0).getParent());

        assertEquals("Click checkout button", playbook.getSteps().get(2).getInstruction());
    }

    @Test
    public void testParsePlaybookWithArrowSubstepsInlineAndTermination() throws IOException
    {
        final String yamlContent = """
            steps: |
              ->- Verify header is displayed.
              Verify items section is displayed.
              - Continue to payment
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("arrow-inline.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("arrow-inline.yaml", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getSteps().size());
        final PlaybookStep parent = playbook.getSteps().get(0);
        assertEquals("Substeps begining with Verify header is displayed.", parent.getInstruction());
        assertTrue(parent.hasSubSteps());
        assertEquals(2, parent.getSubSteps().size());
        assertEquals("Verify header is displayed.", parent.getSubSteps().get(0).getInstruction());
        assertEquals("Verify items section is displayed.", parent.getSubSteps().get(1).getInstruction());
        assertEquals("Continue to payment", playbook.getSteps().get(1).getInstruction());
    }

    @Test
    public void testParsePlaybookWithArrowSubstepsIncludingFragments() throws IOException
    {
        final String fragmentContent = """
            - Set quantity to 1
            - Click add to cart button
            """;
        final String mainYaml = """
            steps: |
              # Add to cart
              - >-
                Open search field
                Type yoyo into search field
                _include: fragments/cart.steps
              - Proceed to checkout
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("fragments/cart.steps", fragmentContent);
        manager.write("main.yaml", mainYaml);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("main.yaml", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getSteps().size(), "Should have 2 top-level steps (composite + checkout)");

        final PlaybookStep parent = playbook.getSteps().get(0);
        assertEquals("Add to cart", parent.getInstruction());
        assertTrue(parent.hasSubSteps(), "Parent step should have sub-steps");
        assertEquals(4, parent.getSubSteps().size(), "Should have 4 sub-steps (2 direct + 2 from include)");
        assertEquals("Open search field", parent.getSubSteps().get(0).getInstruction());
        assertEquals("Type yoyo into search field", parent.getSubSteps().get(1).getInstruction());
        assertEquals("Set quantity to 1", parent.getSubSteps().get(2).getInstruction());
        assertEquals("Click add to cart button", parent.getSubSteps().get(3).getInstruction());

        for (final PlaybookStep child : parent.getSubSteps())
        {
            assertEquals(parent, child.getParent(), "Child step parent reference should point to composite parent");
        }

        assertEquals("Proceed to checkout", playbook.getSteps().get(1).getInstruction());
    }

    @Test
    public void testParseYamlListStepWithLiteralBlockScalarAndIndentedSubSteps() throws IOException
    {
        final String yamlContent = """
            steps:
              - "Open checkout page"
              - |-
                Fill shipping address form:
                  Enter first name 'John'
                  Enter last name 'Doe'
              - "Submit order"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("literal-scalar-substeps.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("literal-scalar-substeps.yaml", manager);

        assertNotNull(playbook);
        final List<PlaybookStep> steps = playbook.getSteps();
        assertEquals(3, steps.size(), "Should parse 3 top-level steps");
        assertEquals("Open checkout page", steps.get(0).getInstruction());

        final PlaybookStep parentStep = steps.get(1);
        assertEquals("Fill shipping address form", parentStep.getInstruction(), "Trailing colon should be stripped from goal header");
        assertTrue(parentStep.hasSubSteps(), "Multiline string with indented lines inside a list item must parse into child sub-steps");
        assertEquals(2, parentStep.getSubSteps().size());
        assertEquals("Enter first name 'John'", parentStep.getSubSteps().get(0).getInstruction());
        assertEquals("Enter last name 'Doe'", parentStep.getSubSteps().get(1).getInstruction());
        assertEquals(parentStep, parentStep.getSubSteps().get(0).getParent());

        assertEquals("Submit order", steps.get(2).getInstruction());
    }

    @Test
    public void testParsePlaybookWithBeforeAndAfterBlocks() throws IOException
    {
        final String yamlContent = """
            before:
              - "Open login page"
              - "Verify logo is displayed"
            steps:
              - "Enter username and password"
              - "Click submit"
            after:
              - "Click logout"
              - "Clean up session cookies"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("lifecycle-playbook.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("lifecycle-playbook.yaml", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getBeforeSteps().size(), "Should parse 2 before steps");
        assertEquals(2, playbook.getSteps().size(), "Should parse 2 core steps");
        assertEquals(2, playbook.getAfterSteps().size(), "Should parse 2 after steps");
        assertEquals(6, playbook.getAllSteps().size(), "Should aggregate 6 total steps in getAllSteps");

        assertEquals("Open login page", playbook.getBeforeSteps().get(0).getInstruction());
        assertEquals("before", playbook.getBeforeSteps().get(0).getBlock());
        assertEquals("Verify logo is displayed", playbook.getBeforeSteps().get(1).getInstruction());
        assertEquals("before", playbook.getBeforeSteps().get(1).getBlock());

        assertEquals("Enter username and password", playbook.getSteps().get(0).getInstruction());
        assertEquals("steps", playbook.getSteps().get(0).getBlock());
        assertEquals("Click submit", playbook.getSteps().get(1).getInstruction());
        assertEquals("steps", playbook.getSteps().get(1).getBlock());

        assertEquals("Click logout", playbook.getAfterSteps().get(0).getInstruction());
        assertEquals("after", playbook.getAfterSteps().get(0).getBlock());
        assertEquals("Clean up session cookies", playbook.getAfterSteps().get(1).getInstruction());
        assertEquals("after", playbook.getAfterSteps().get(1).getBlock());
    }

    @Test
    public void testParseJsonRecordingWithBeforeAndAfterBlocks() throws IOException
    {
        final String jsonContent = """
            [
              {
                "instruction": "Setup test database",
                "block": "before"
              },
              {
                "instruction": "Execute core transaction",
                "block": "steps"
              },
              {
                "instruction": "Teardown test database",
                "block": "after"
              }
            ]
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("lifecycle-recording.json", jsonContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("lifecycle-recording.json", manager);

        assertNotNull(playbook);
        assertEquals(1, playbook.getBeforeSteps().size(), "Should partition before step");
        assertEquals(1, playbook.getSteps().size(), "Should partition core step");
        assertEquals(1, playbook.getAfterSteps().size(), "Should partition after step");

        assertEquals("Setup test database", playbook.getBeforeSteps().get(0).getInstruction());
        assertEquals("before", playbook.getBeforeSteps().get(0).getBlock());

        assertEquals("Execute core transaction", playbook.getSteps().get(0).getInstruction());
        assertEquals("steps", playbook.getSteps().get(0).getBlock());

        assertEquals("Teardown test database", playbook.getAfterSteps().get(0).getInstruction());
        assertEquals("after", playbook.getAfterSteps().get(0).getBlock());
    }


    @Test
    public void testParseYamlPlaybookWithRootTags() throws IOException
    {
        final String yamlContent = """
            tags:
              tag3: value
              tag4:
                - value2
                - value3
            steps:
              - instruction: "Open cart"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("root-tags-test.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("root-tags-test.yaml", manager);

        assertNotNull(playbook);
        assertNotNull(playbook.getTags());
        assertEquals(List.of("value"), playbook.getTags().get("tag3"));
        assertEquals(List.of("value2", "value3"), playbook.getTags().get("tag4"));
        assertEquals(1, playbook.getSteps().size());
    }

    @Test
    public void testParseYamlPlaybookWithDatasetTagsAndInheritance() throws IOException
    {
        final String yamlContent = """
            tags:
              tag3: rootVal
              tag4:
                - valRoot1
                - valRoot2
            steps:
              - instruction: "Open cart"
            data:
              - tags:
                  tag1: datasetVal1
                  tag2:
                    - datasetVal2
                    - datasetVal3
                testId: "variation1"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("dataset-tags-test.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("dataset-tags-test.yaml", manager);

        assertNotNull(playbook);
        assertEquals(1, playbook.getDataSets().size());
        final Map<String, SessionData.DataEntry> dataset = playbook.getDataSets().get(0);
        assertEquals("variation1", dataset.get("testId").value());
        @SuppressWarnings("unchecked")
        final Map<String, List<String>> rowTags = (Map<String, List<String>>) dataset.get("tags").value();
        assertNotNull(rowTags);
        assertEquals(List.of("datasetVal1"), rowTags.get("tag1"));
        assertEquals(List.of("datasetVal2", "datasetVal3"), rowTags.get("tag2"));
        assertEquals(List.of("rootVal"), rowTags.get("tag3"));
        assertEquals(List.of("valRoot1", "valRoot2"), rowTags.get("tag4"));
    }

    @Test
    public void testParseYamlPlaybookWithCliTagOverride() throws IOException
    {
        System.setProperty("neodymium.tag.tag1", "cliOverrideVal");
        try
        {
            final String yamlContent = """
                tags:
                  tag1: yamlVal
                steps:
                  - instruction: "Open cart"
                data:
                  - testId: "variation1"
                """;

            final InMemoryResourceManager manager = new InMemoryResourceManager();
            manager.write("cli-override-test.yaml", yamlContent);

            final YamlPlaybookParser parser = new YamlPlaybookParser();
            final Playbook playbook = parser.parse("cli-override-test.yaml", manager);

            assertNotNull(playbook);
            final Map<String, SessionData.DataEntry> dataset = playbook.getDataSets().get(0);
            @SuppressWarnings("unchecked")
            final Map<String, List<String>> rowTags = (Map<String, List<String>>) dataset.get("tags").value();
            assertNotNull(rowTags);
            assertEquals(List.of("cliOverrideVal"), rowTags.get("tag1"));
        }
        finally
        {
            System.clearProperty("neodymium.tag.tag1");
        }
    }

    @Test
    public void testParseYamlPlaybookWithAreaTagInTags() throws IOException
    {
        final String yamlContent = """
            tags:
              area: "@Checkout"
            steps:
              - instruction: "Open cart"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("area-tag-test.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("area-tag-test.yaml", manager);

        assertNotNull(playbook);
        assertEquals("@Checkout", playbook.getAreaName());
    }

    @Test
    public void testParseYamlPlaybookWithoutTags() throws IOException
    {
        final String yamlContent = """
            # Neodymium YAML Test Data File
            steps:
              - instruction: "Open cart"
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("no-tags-test.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("no-tags-test.yaml", manager);

        assertNotNull(playbook);
        assertNotNull(playbook.getTags());
        assertTrue(playbook.getTags().isEmpty());
        assertNull(playbook.getAreaName());
        assertEquals(1, playbook.getSteps().size());
    }

    @Test
    public void testParseObjectRootedJsonPlaybook() throws IOException
    {
        final String jsonContent = """
            {
              "id": "com.xceptance.Test :: executeYamlTest :: sample",
              "steps": [
                {
                  "promptLine": "Open https://www.wikipedia.org",
                  "reasoning": "Step 1 reasoning",
                  "actions": [
                    {
                      "type": "NAVIGATE",
                      "value": ["https://www.wikipedia.org"]
                    }
                  ]
                },
                {
                  "promptLine": "Click Search",
                  "reasoning": "Step 2 reasoning",
                  "actions": [
                    {
                      "type": "CLICK",
                      "target": "#search"
                    }
                  ]
                }
              ]
            }
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("object-playbook.json", jsonContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("object-playbook.json", manager);

        assertNotNull(playbook);
        assertEquals(2, playbook.getSteps().size());
        assertEquals("Open https://www.wikipedia.org", playbook.getSteps().get(0).getInstruction());
        assertEquals("Click Search", playbook.getSteps().get(1).getInstruction());
        assertEquals(1, playbook.getSteps().get(0).getActions().size());
        assertEquals("NAVIGATE", playbook.getSteps().get(0).getActions().get(0).getType());
    }

    @Test
    public void testParsePlaybookStepsWithSquareBracketsAndColonHints() throws IOException
    {
        final String yamlContent = """
            steps:
              - Enter credit card (hint selector: [data-cse='encryptedCardNumber' iframe]) ${creditCardNumber}.
              - [data-cse='encryptedCardNumber'] Click element
              - Click button (hint: [id='submit'])
              - "Already quoted step [data-test='btn']"
              - Click submit
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("brackets-playbook.yaml", yamlContent);

        final YamlPlaybookParser parser = new YamlPlaybookParser();
        final Playbook playbook = parser.parse("brackets-playbook.yaml", manager);

        assertNotNull(playbook);
        assertEquals(5, playbook.getSteps().size());
        assertEquals("Enter credit card (hint selector: [data-cse='encryptedCardNumber' iframe]) ${creditCardNumber}.", playbook.getSteps().get(0).getInstruction());
        assertEquals("[data-cse='encryptedCardNumber'] Click element", playbook.getSteps().get(1).getInstruction());
        assertEquals("Click button (hint: [id='submit'])", playbook.getSteps().get(2).getInstruction());
        assertEquals("Already quoted step [data-test='btn']", playbook.getSteps().get(3).getInstruction());
        assertEquals("Click submit", playbook.getSteps().get(4).getInstruction());
    }

    @Test
    public void testBackfillMissingSourcePathsDisambiguatesDuplicateBasenames() throws IOException
    {
        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("suite/main.yaml", """
            steps:
              - _include: auth/common.steps
              - _include: checkout/common.steps
            """);
        manager.write("suite/auth/common.steps", """
            - Click Login
            - Duplicate line step
            """);
        manager.write("suite/checkout/common.steps", """
            - If voucher, _include: voucher.steps
            - Duplicate line step
            """);
        manager.write("suite/main.json", """
            [
              {"instruction":"Click Login","sourceFile":"common.steps","lineNumber":1,"block":"steps"},
              {"instruction":"If voucher, _include: voucher.steps","sourceFile":"common.steps","lineNumber":1,"block":"steps"},
              {"instruction":"Duplicate line step","sourceFile":"common.steps","lineNumber":2,"block":"steps"}
            ]
            """);

        final Playbook merged = new YamlPlaybookParser().parse("suite/main.json", manager);
        assertEquals(3, merged.getSteps().size());

        assertEquals("suite/auth/common.steps", merged.getSteps().get(0).getSourcePath(),
            "First fragment step should resolve to auth/common.steps");
        assertEquals("suite/checkout/common.steps", merged.getSteps().get(1).getSourcePath(),
            "Line-1 collision with distinct instruction must disambiguate to checkout/common.steps");
        assertNull(merged.getSteps().get(2).getSourcePath(),
            "Truly ambiguous step (same basename, line, and instruction) must remain null rather than mis-attributing");
    }

    @Test
    public void testLegacyActionListJsonSourcePathHandling() throws IOException
    {
        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("suite/legacy-actions.json", """
            [
              {"type":"CLICK","target":"#a","stepInstruction":"Root step","stepLine":1},
              {"type":"CLICK","target":"#b","stepInstruction":"Path step","stepFile":"fragments\\\\win.steps","stepLine":2},
              {"type":"CLICK","target":"#c","stepInstruction":"Basename fragment","stepFile":"frag.steps","stepLine":3}
            ]
            """);

        final Playbook playbook = new YamlPlaybookParser().parse("suite/legacy-actions.json", manager);
        assertEquals(3, playbook.getSteps().size());

        assertEquals("legacy-actions.json", playbook.getSteps().get(0).getSourceFile());
        assertEquals("suite/legacy-actions.json", playbook.getSteps().get(0).getSourcePath());

        assertEquals("fragments\\win.steps", playbook.getSteps().get(1).getSourceFile());
        assertEquals("fragments/win.steps", playbook.getSteps().get(1).getSourcePath());

        assertEquals("frag.steps", playbook.getSteps().get(2).getSourceFile());
        assertNull(playbook.getSteps().get(2).getSourcePath());
    }

    @Test
    public void testYamlPropertiesClassifySensitiveEntriesAndIgnoreNonSecretFlags() throws IOException
    {
        final String yamlContent = """
            properties:
              neodymium.basicauth.password: "RootBasicSecret!1"
              neodymium.ai.maxOutputTokens: 4096
              maskPassword: true
              neodymium.ai.apiKey: "   "
            data:
              - locale: de
                properties:
                  neodymium.proxy.socket.password: "RowProxySecret!2"
                  neodymium.basicauth.username: "demoUser"
            steps:
              - Open homepage
            """;

        final InMemoryResourceManager manager = new InMemoryResourceManager();
        manager.write("sensitive-properties.yaml", yamlContent);

        final Playbook playbook = new YamlPlaybookParser().parse("sensitive-properties.yaml", manager);
        assertEquals(1, playbook.getDataSets().size());

        final Map<String, SessionData.DataEntry> ds = playbook.getDataSets().get(0);
        assertTrue(ds.get("neodymium.basicauth.password").sensitive(), "Root sensitive property must be marked sensitive");
        assertTrue(ds.get("neodymium.proxy.socket.password").sensitive(), "Row sensitive property must be marked sensitive");
        assertFalse(ds.get("neodymium.ai.maxOutputTokens").sensitive(), "Token limit property must not be marked sensitive");
        assertFalse(ds.get("maskPassword").sensitive(), "Boolean flag property must not be marked sensitive");
        assertFalse(ds.get("neodymium.ai.apiKey").sensitive(), "Blank property must not be marked sensitive");
        assertFalse(ds.get("neodymium.basicauth.username").sensitive(), "Username property must not be marked sensitive");
    }
}

