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
package com.xceptance.aura.report.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Unit tests for {@link TestExecutionDto} deserialization and findings getters.
 *
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
public final class TestExecutionDtoTest
{
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    public void testDeserializationWithLinterAndPostFlightFindings() throws Exception
    {
        final String json = """
            {
                "id": "exec-1",
                "testClass": "com.xceptance.test.DemoTest",
                "testMethod": "testLogin",
                "title": "US Login",
                "status": "passed-clean",
                "linterFindings": [
                    {
                        "stepIndex": 5,
                        "lineNumber": 5,
                        "category": "VAGUE_TARGET",
                        "severity": "WARNING",
                        "message": "Target description is overly ambiguous.",
                        "rawInstruction": "click on \\"Log In\\"",
                        "resolvedInstruction": "click on \\"Log In\\"",
                        "suggestedRewrite": "click the \\"Log In\\" button in the top navigation bar",
                        "scope": "PRE_FLIGHT"
                    }
                ],
                "postFlightFindings": [
                    {
                        "stepIndex": 6,
                        "lineNumber": 6,
                        "category": "SLOW_STEP",
                        "severity": "INFO",
                        "message": "Step took 4,210 ms to stabilize and execute.",
                        "rawInstruction": "wait for search input",
                        "resolvedInstruction": "wait for search input",
                        "suggestedRewrite": "assert search input is visible",
                        "scope": "POST_FLIGHT"
                    }
                ]
            }
            """;

        final TestExecutionDto dto = objectMapper.readValue(json, TestExecutionDto.class);

        Assertions.assertNotNull(dto);
        Assertions.assertEquals("exec-1", dto.getId());
        Assertions.assertEquals("com.xceptance.test.DemoTest", dto.getTestClass());

        final JsonNode linterFindings = dto.getLinterFindings();
        Assertions.assertNotNull(linterFindings);
        Assertions.assertTrue(linterFindings.isArray());
        Assertions.assertEquals(1, linterFindings.size());
        Assertions.assertEquals("VAGUE_TARGET", linterFindings.get(0).path("category").asText());
        Assertions.assertEquals("WARNING", linterFindings.get(0).path("severity").asText());
        Assertions.assertEquals("click on \"Log In\"", linterFindings.get(0).path("rawInstruction").asText());
        Assertions.assertEquals("click the \"Log In\" button in the top navigation bar", linterFindings.get(0).path("suggestedRewrite").asText());

        final JsonNode postFlightFindings = dto.getPostFlightFindings();
        Assertions.assertNotNull(postFlightFindings);
        Assertions.assertTrue(postFlightFindings.isArray());
        Assertions.assertEquals(1, postFlightFindings.size());
        Assertions.assertEquals("SLOW_STEP", postFlightFindings.get(0).path("category").asText());
        Assertions.assertEquals("INFO", postFlightFindings.get(0).path("severity").asText());
        Assertions.assertEquals("assert search input is visible", postFlightFindings.get(0).path("suggestedRewrite").asText());

        // Verify JSON serialization ensures true JSON array output (not POJO metadata)
        final String serializedJson = objectMapper.writeValueAsString(dto);
        final JsonNode serializedTree = objectMapper.readTree(serializedJson);

        final JsonNode serializedLinter = serializedTree.path("linterFindings");
        Assertions.assertTrue(serializedLinter.isArray(), "linterFindings must serialize as a JSON array, got: " + serializedLinter);
        Assertions.assertEquals(1, serializedLinter.size());
        Assertions.assertEquals("VAGUE_TARGET", serializedLinter.get(0).path("category").asText());

        final JsonNode serializedPostFlight = serializedTree.path("postFlightFindings");
        Assertions.assertTrue(serializedPostFlight.isArray(), "postFlightFindings must serialize as a JSON array, got: " + serializedPostFlight);
        Assertions.assertEquals(1, serializedPostFlight.size());
        Assertions.assertEquals("SLOW_STEP", serializedPostFlight.get(0).path("category").asText());

        Assertions.assertTrue(dto.getLinterFindingsJson().contains("\"VAGUE_TARGET\""));
        Assertions.assertTrue(dto.getPostFlightFindingsJson().contains("\"SLOW_STEP\""));
    }

    @Test
    public void testDeserializationWithoutFindings() throws Exception
    {
        final String json = """
            {
                "id": "exec-clean",
                "testClass": "com.xceptance.test.DemoTest",
                "status": "passed-clean"
            }
            """;

        final TestExecutionDto dto = objectMapper.readValue(json, TestExecutionDto.class);

        Assertions.assertNotNull(dto);
        Assertions.assertEquals("exec-clean", dto.getId());
        Assertions.assertNull(dto.getLinterFindings());
        Assertions.assertNull(dto.getPostFlightFindings());
    }

    @Test
    public void testDefaultConstructorFindingsAreNull()
    {
        final TestExecutionDto dto = new TestExecutionDto();

        Assertions.assertNull(dto.getLinterFindings());
        Assertions.assertNull(dto.getPostFlightFindings());
    }

    @Test
    public void testDisplayModeMappings() throws Exception
    {
        // 1. REPLAY_WITH_HEALING with no healing -> PLAYBOOK
        final String jsonPlaybook = """
            {
                "id": "exec-pb",
                "testClass": "com.xceptance.test.DemoTest",
                "executionMode": "REPLAY_WITH_HEALING",
                "healed": false
            }
            """;
        final TestExecutionDto dtoPlaybook = objectMapper.readValue(jsonPlaybook, TestExecutionDto.class);
        Assertions.assertEquals("RECORDING", dtoPlaybook.getDisplayMode());

        // 2. REPLAY_WITH_HEALING with healing -> HEALED
        final String jsonHealed = """
            {
                "id": "exec-healed",
                "testClass": "com.xceptance.test.DemoTest",
                "executionMode": "REPLAY_WITH_HEALING",
                "healed": true
            }
            """;
        final TestExecutionDto dtoHealed = objectMapper.readValue(jsonHealed, TestExecutionDto.class);
        Assertions.assertEquals("HEALED", dtoHealed.getDisplayMode());

        // 3. LLM_RECORDING -> AI
        final String jsonAi = """
            {
                "id": "exec-ai",
                "testClass": "com.xceptance.test.DemoTest",
                "executionMode": "LLM_RECORDING"
            }
            """;
        final TestExecutionDto dtoAi = objectMapper.readValue(jsonAi, TestExecutionDto.class);
        Assertions.assertEquals("AI", dtoAi.getDisplayMode());

        // 4. No mode specified -> JAVA
        final String jsonJava = """
            {
                "id": "exec-java",
                "testClass": "com.xceptance.test.DemoTest"
            }
            """;
        final TestExecutionDto dtoJava = objectMapper.readValue(jsonJava, TestExecutionDto.class);
        Assertions.assertEquals("JAVA", dtoJava.getDisplayMode());

        // 5. REPLAY_STRICT -> RECORDING
        final String jsonStrict = """
            {
                "id": "exec-strict",
                "testClass": "com.xceptance.test.DemoTest",
                "executionMode": "REPLAY_STRICT"
            }
            """;
        final TestExecutionDto dtoStrict = objectMapper.readValue(jsonStrict, TestExecutionDto.class);
        Assertions.assertEquals("RECORDING", dtoStrict.getDisplayMode());

        // 6. FORCE_RECORDING / LLM_ONLY -> AI
        final String jsonForce = """
            {
                "id": "exec-force",
                "testClass": "com.xceptance.test.DemoTest",
                "executionMode": "FORCE_RECORDING"
            }
            """;
        final TestExecutionDto dtoForce = objectMapper.readValue(jsonForce, TestExecutionDto.class);
        Assertions.assertEquals("AI", dtoForce.getDisplayMode());

        // 7. Explicit RECORDING mode -> RECORDING
        final String jsonRecording = """
            {
                "id": "exec-recording",
                "testClass": "com.xceptance.test.DemoTest",
                "executionMode": "RECORDING"
            }
            """;
        final TestExecutionDto dtoRecording = objectMapper.readValue(jsonRecording, TestExecutionDto.class);
        Assertions.assertEquals("RECORDING", dtoRecording.getDisplayMode());
    }

    @Test
    public void testAiDrivenAndStatusPredicates()
    {
        final TestExecutionDto execPassAi = new TestExecutionDto();
        execPassAi.setStatus("passed");
        execPassAi.setExecutionMode("LLM_RECORDING");

        Assertions.assertTrue(execPassAi.isAiDriven());
        Assertions.assertTrue(execPassAi.isPassAi());
        Assertions.assertFalse(execPassAi.isFixedAi());
        Assertions.assertFalse(execPassAi.isKnownAi());
        Assertions.assertFalse(execPassAi.isUnknownAi());

        final TestExecutionDto execFixedAi = new TestExecutionDto();
        execFixedAi.setStatus("succeeded-fixed");
        execFixedAi.setExecutionMode("LLM_RECORDING");

        Assertions.assertTrue(execFixedAi.isAiDriven());
        Assertions.assertFalse(execFixedAi.isPassAi());
        Assertions.assertTrue(execFixedAi.isFixedAi());
        Assertions.assertFalse(execFixedAi.isKnownAi());
        Assertions.assertFalse(execFixedAi.isUnknownAi());

        final TestExecutionDto execKnownAi = new TestExecutionDto();
        execKnownAi.setStatus("failed-known");
        execKnownAi.setExecutionMode("FORCE_RECORDING");

        Assertions.assertTrue(execKnownAi.isAiDriven());
        Assertions.assertFalse(execKnownAi.isPassAi());
        Assertions.assertFalse(execKnownAi.isFixedAi());
        Assertions.assertTrue(execKnownAi.isKnownAi());
        Assertions.assertFalse(execKnownAi.isUnknownAi());

        final TestExecutionDto execUnknownAi = new TestExecutionDto();
        execUnknownAi.setStatus("failed-unknown");
        execUnknownAi.setExecutionMode("LLM_ONLY");

        Assertions.assertTrue(execUnknownAi.isAiDriven());
        Assertions.assertFalse(execUnknownAi.isPassAi());
        Assertions.assertFalse(execUnknownAi.isFixedAi());
        Assertions.assertFalse(execUnknownAi.isKnownAi());
        Assertions.assertTrue(execUnknownAi.isUnknownAi());

        final TestExecutionDto execPlaybook = new TestExecutionDto();
        execPlaybook.setStatus("passed");
        execPlaybook.setExecutionMode("REPLAY_STRICT");

        Assertions.assertFalse(execPlaybook.isAiDriven());
        Assertions.assertFalse(execPlaybook.isPassAi());
        Assertions.assertFalse(execPlaybook.isFixedAi());
        Assertions.assertFalse(execPlaybook.isKnownAi());
        Assertions.assertFalse(execPlaybook.isUnknownAi());
    }

    @Test
    public void testFlakyDeserializationAndGetters() throws Exception
    {
        final String jsonFlaky = """
            {
                "id": "exec-flaky-1",
                "testClass": "com.xceptance.test.FlakyTest",
                "flaky": true,
                "flakyFailureCount": 3,
                "flakyTotalRuns": 5,
                "flakyReason": "Flaky test: failed in 3 of 5 previous runs (60%) due to unknown failures"
            }
            """;
        final TestExecutionDto dto = objectMapper.readValue(jsonFlaky, TestExecutionDto.class);
        Assertions.assertNotNull(dto);
        Assertions.assertTrue(dto.isFlaky());
        Assertions.assertTrue(dto.getFlaky());
        Assertions.assertEquals(3, dto.getFlakyFailureCount());
        Assertions.assertEquals(5, dto.getFlakyTotalRuns());
        Assertions.assertEquals("Flaky test: failed in 3 of 5 previous runs (60%) due to unknown failures", dto.getFlakyReason());

        // Verify serialization preserves flaky properties
        final String serialized = objectMapper.writeValueAsString(dto);
        final JsonNode tree = objectMapper.readTree(serialized);
        Assertions.assertTrue(tree.path("flaky").asBoolean());
        Assertions.assertEquals(3, tree.path("flakyFailureCount").asInt());
        Assertions.assertEquals(5, tree.path("flakyTotalRuns").asInt());
        Assertions.assertEquals("Flaky test: failed in 3 of 5 previous runs (60%) due to unknown failures", tree.path("flakyReason").asText());
    }

    @Test
    public void testSubAreaDirectPropertyDeserialization() throws Exception
    {
        final String json = """
            {
                "id": "exec-subarea-1",
                "testClass": "com.xceptance.test.SearchTest",
                "areaName": "@Search",
                "subArea": "@Browsing"
            }
            """;
        final TestExecutionDto dto = objectMapper.readValue(json, TestExecutionDto.class);
        Assertions.assertNotNull(dto);
        Assertions.assertEquals("Search", dto.getAreaName());
        Assertions.assertEquals("Browsing", dto.getSubArea());
    }

    @Test
    public void testSubAreaResolutionFromTagsArray() throws Exception
    {
        final String json = """
            {
                "id": "exec-subarea-2",
                "testClass": "com.xceptance.test.SearchTest",
                "tags": {
                    "Area": ["Search", "Browsing"]
                }
            }
            """;
        final TestExecutionDto dto = objectMapper.readValue(json, TestExecutionDto.class);
        Assertions.assertNotNull(dto);
        Assertions.assertEquals("Search", dto.getAreaName());
        Assertions.assertEquals("Browsing", dto.getSubArea());
    }

    @Test
    public void testSubAreaResolutionFromLocalDataBindings() throws Exception
    {
        final String json = """
            {
                "id": "exec-subarea-3",
                "testClass": "com.xceptance.test.SearchTest",
                "localDataBindings": {
                    "Area": "Search",
                    "subArea": "Browsing"
                }
            }
            """;
        final TestExecutionDto dto = objectMapper.readValue(json, TestExecutionDto.class);
        Assertions.assertNotNull(dto);
        Assertions.assertEquals("Search", dto.getAreaName());
        Assertions.assertEquals("Browsing", dto.getSubArea());
    }

    @Test
    public void testDeserializationWithObjectStructuredBugs() throws Exception
    {
        final String json = """
            {
                "id": "console-execution-34",
                "testClass": "OrderHistoryTest",
                "testMethod": "verifyCustomerOrderHistory",
                "title": "US",
                "browser": "Chrome_iPhoneX",
                "status": "failed-known",
                "bugs": [
                    {
                        "id": "HUG-85323",
                        "title": "Identified issue in OrderHistoryTest",
                        "url": "https://jira.xceptance.de/browse/HUG-85323",
                        "status": "Open"
                    }
                ]
            }
            """;
        final TestExecutionDto dto = objectMapper.readValue(json, TestExecutionDto.class);
        Assertions.assertNotNull(dto);
        Assertions.assertEquals("console-execution-34", dto.getId());
        Assertions.assertEquals("OrderHistoryTest", dto.getTestClass());
        Assertions.assertEquals("verifyCustomerOrderHistory", dto.getTestMethod());
        Assertions.assertEquals(1, dto.getBugs().size());
        Assertions.assertEquals("HUG-85323", dto.getBugs().get(0));
        Assertions.assertEquals(1, dto.getBugDetails().size());
        Assertions.assertEquals("HUG-85323", dto.getBugDetails().get(0).getTicket());
        Assertions.assertEquals("MAJOR", dto.getBugDetails().get(0).getSeverity());
    }

    @Test
    public void testDeserializationWithMixedBugsAndBugDetails() throws Exception
    {
        // 1. Array with mixed string and object
        final String jsonMixed = """
            {
                "id": "exec-mixed",
                "testClass": "DemoTest",
                "bugs": [
                    "BUG-PLAIN",
                    {
                        "ticket": "BUG-RICH",
                        "severity": "CRITICAL"
                    }
                ]
            }
            """;
        final TestExecutionDto dtoMixed = objectMapper.readValue(jsonMixed, TestExecutionDto.class);
        Assertions.assertNotNull(dtoMixed);
        Assertions.assertEquals(2, dtoMixed.getBugs().size());
        Assertions.assertTrue(dtoMixed.getBugs().contains("BUG-PLAIN"));
        Assertions.assertTrue(dtoMixed.getBugs().contains("BUG-RICH"));

        // 2. Single string bug
        final String jsonSingleString = """
            {
                "id": "exec-single-str",
                "testClass": "DemoTest",
                "bugs": "BUG-SINGLE"
            }
            """;
        final TestExecutionDto dtoSingleStr = objectMapper.readValue(jsonSingleString, TestExecutionDto.class);
        Assertions.assertNotNull(dtoSingleStr);
        Assertions.assertEquals(1, dtoSingleStr.getBugs().size());
        Assertions.assertEquals("BUG-SINGLE", dtoSingleStr.getBugs().get(0));

        // 3. Single object bug
        final String jsonSingleObj = """
            {
                "id": "exec-single-obj",
                "testClass": "DemoTest",
                "bugs": {
                    "id": "BUG-SINGLE-OBJ"
                }
            }
            """;
        final TestExecutionDto dtoSingleObj = objectMapper.readValue(jsonSingleObj, TestExecutionDto.class);
        Assertions.assertNotNull(dtoSingleObj);
        Assertions.assertEquals(1, dtoSingleObj.getBugs().size());
        Assertions.assertEquals("BUG-SINGLE-OBJ", dtoSingleObj.getBugs().get(0));

        // 4. bugDetails with "id" alias and custom severity
        final String jsonBugDetailsAlias = """
            {
                "id": "exec-details-alias",
                "testClass": "DemoTest",
                "bugDetails": [
                    {
                        "id": "HUG-9999",
                        "severity": "BLOCKER"
                    }
                ]
            }
            """;
        final TestExecutionDto dtoDetailsAlias = objectMapper.readValue(jsonBugDetailsAlias, TestExecutionDto.class);
        Assertions.assertNotNull(dtoDetailsAlias);
        Assertions.assertEquals(1, dtoDetailsAlias.getBugs().size());
        Assertions.assertEquals("HUG-9999", dtoDetailsAlias.getBugs().get(0));
        Assertions.assertEquals(1, dtoDetailsAlias.getBugDetails().size());
        Assertions.assertEquals("HUG-9999", dtoDetailsAlias.getBugDetails().get(0).getTicket());
        Assertions.assertEquals("BLOCKER", dtoDetailsAlias.getBugDetails().get(0).getSeverity());
    }

    @Test
    public void testBlocksAndStepsJsonAreIgnoredDuringSerialization() throws Exception
    {
        final TestExecutionDto dto = new TestExecutionDto();
        dto.setId("test-exec-1");
        dto.setBlocks(objectMapper.readTree("{\"steps\":[{\"title\":\"Step 1\"}]}"));
        dto.setSteps(objectMapper.readTree("[{\"title\":\"Step 1\"}]"));

        // Direct getters must still work programmatically
        Assertions.assertTrue(dto.getBlocksJson().contains("Step 1"));
        Assertions.assertTrue(dto.getStepsJson().contains("Step 1"));

        // Serialization must output clean, unescaped JSON structures without POJO metadata or duplicate *Json fields
        final String json = objectMapper.writeValueAsString(dto);
        final JsonNode tree = objectMapper.readTree(json);

        Assertions.assertTrue(tree.has("blocks"), "Serialized output must contain 'blocks'");
        final JsonNode blocksNode = tree.path("blocks");
        Assertions.assertTrue(blocksNode.isObject(), "'blocks' must serialize as a JSON object, got: " + blocksNode);
        Assertions.assertTrue(blocksNode.has("steps"), "'blocks' must contain 'steps' array, got: " + blocksNode);
        Assertions.assertEquals("Step 1", blocksNode.path("steps").get(0).path("title").asText());
        Assertions.assertFalse(blocksNode.has("array"), "'blocks' must NOT serialize JsonNode POJO metadata (array/containerNode)");
        Assertions.assertFalse(blocksNode.has("containerNode"), "'blocks' must NOT serialize JsonNode POJO metadata (containerNode)");
        Assertions.assertFalse(blocksNode.has("nodeType"), "'blocks' must NOT serialize JsonNode POJO metadata (nodeType)");

        Assertions.assertTrue(tree.has("steps"), "Serialized output must contain 'steps'");
        final JsonNode stepsNode = tree.path("steps");
        Assertions.assertTrue(stepsNode.isArray(), "'steps' must serialize as a JSON array, got: " + stepsNode);
        Assertions.assertEquals("Step 1", stepsNode.get(0).path("title").asText());
        Assertions.assertFalse(stepsNode.has("array"), "'steps' must NOT serialize JsonNode POJO metadata");

        Assertions.assertFalse(tree.has("blocksJson"), "Serialized output must NOT contain redundant 'blocksJson'");
        Assertions.assertFalse(tree.has("stepsJson"), "Serialized output must NOT contain redundant 'stepsJson'");

        // Verify round-trip deserialization preserves the structured blocks and steps
        final TestExecutionDto deserialized = objectMapper.readValue(json, TestExecutionDto.class);
        Assertions.assertNotNull(deserialized.getBlocks());
        Assertions.assertEquals("Step 1", deserialized.getBlocks().path("steps").get(0).path("title").asText());
        Assertions.assertNotNull(deserialized.getSteps());
        Assertions.assertEquals("Step 1", deserialized.getSteps().get(0).path("title").asText());
    }

    @Test
    public void testIsFinishedAndRunningStatusFallback()
    {
        final TestExecutionDto runningDto = new TestExecutionDto();
        runningDto.setStatus("running");
        Assertions.assertFalse(runningDto.isFinished());
        Assertions.assertEquals("running", runningDto.getStatus());

        final TestExecutionDto blankDto = new TestExecutionDto();
        blankDto.setStatus("");
        Assertions.assertFalse(blankDto.isFinished());
        Assertions.assertEquals("running", blankDto.getStatus());

        final TestExecutionDto inProgressDto = new TestExecutionDto();
        inProgressDto.setStatus("in_progress");
        Assertions.assertFalse(inProgressDto.isFinished());

        final TestExecutionDto passedDto = new TestExecutionDto();
        passedDto.setStatus("passed-clean");
        Assertions.assertTrue(passedDto.isFinished());

        final TestExecutionDto failedDto = new TestExecutionDto();
        failedDto.setStatus("failed-unknown");
        Assertions.assertTrue(failedDto.isFinished());
    }

    @Test
    public void testTokenUsageAndResponsibilityDeserializationFromMetrics() throws Exception
    {
        final String json = """
            {
                "id": "exec-tokens-metrics",
                "testClass": "com.xceptance.test.FragmentTest",
                "status": "passed-clean",
                "metrics": {
                    "totalLlmCalls": 49,
                    "tokenUsageInput": 509249,
                    "tokenUsageOutput": 2100,
                    "tokenUsageCached": 39940,
                    "totalTokens": 511349,
                    "categories": {
                        "action": {
                            "calls": 32,
                            "inputTokens": 300000,
                            "outputTokens": 1500,
                            "cachedTokens": 17918,
                            "totalTokens": 301500,
                            "estimatedCostUsd": 0.0937
                        },
                        "verification": {
                            "calls": 16,
                            "inputTokens": 205775,
                            "outputTokens": 600,
                            "cachedTokens": 22022,
                            "totalTokens": 206375,
                            "estimatedCostUsd": 0.0620
                        },
                        "linter": {
                            "calls": 1,
                            "inputTokens": 3474,
                            "outputTokens": 0,
                            "cachedTokens": 0,
                            "totalTokens": 3474,
                            "estimatedCostUsd": 0.0010
                        }
                    }
                },
                "llmCalls": [
                    { "stepIndex": -1, "inputTokens": 3474, "outputTokens": 0 },
                    { "stepIndex": 1, "inputTokens": 10000, "outputTokens": 100 }
                ]
            }
            """;

        final TestExecutionDto dto = objectMapper.readValue(json, TestExecutionDto.class);

        Assertions.assertNotNull(dto);
        Assertions.assertEquals(49, dto.getLlmCallsCount());
        Assertions.assertEquals(509249L, dto.getInputTokensCount());
        Assertions.assertEquals(2100L, dto.getOutputTokensCount());
        Assertions.assertEquals(39940L, dto.getCachedTokensCount());
        Assertions.assertEquals(511349L, dto.getTotalTokensCount());

        Assertions.assertNotNull(dto.getLlmCalls());
        Assertions.assertTrue(dto.getLlmCalls().isArray());
        Assertions.assertEquals(2, dto.getLlmCalls().size());

        final String respJson = dto.getLlmResponsibilityJson();
        Assertions.assertFalse(respJson.isBlank());
        Assertions.assertTrue(respJson.contains("\"action\""));
        Assertions.assertTrue(respJson.contains("\"verification\""));
        Assertions.assertTrue(respJson.contains("\"linter\""));
        Assertions.assertFalse(respJson.contains("\"pesap\""));
    }

    @Test
    public void testTokenUsageDirectFieldsAndFallbacks() throws Exception
    {
        final String jsonDirect = """
            {
                "id": "exec-direct-tokens",
                "testClass": "com.xceptance.test.DirectTokensTest",
                "inputTokensCount": 1200,
                "outputTokensCount": 300,
                "cachedTokensCount": 150,
                "llmCallsCount": 5
            }
            """;

        final TestExecutionDto dto = objectMapper.readValue(jsonDirect, TestExecutionDto.class);

        Assertions.assertEquals(5, dto.getLlmCallsCount());
        Assertions.assertEquals(1200L, dto.getInputTokensCount());
        Assertions.assertEquals(300L, dto.getOutputTokensCount());
        Assertions.assertEquals(150L, dto.getCachedTokensCount());
        Assertions.assertEquals(1500L, dto.getTotalTokensCount());
        Assertions.assertEquals(1500L, dto.getLlmTotalTokens());
        Assertions.assertTrue(dto.isAiDriven());
    }

    @Test
    public void testCostAndTokensFallbacksFromMetricsAndLlmCalls() throws Exception
    {
        final String jsonMetricsOnly = """
            {
                "id": "exec-metrics-cost",
                "testClass": "com.xceptance.test.MetricsCostTest",
                "metrics": {
                    "estimatedCostUsd": 0.04567,
                    "totalLlmCalls": 3
                },
                "llmCalls": [
                    { "inputTokens": 1000, "outputTokens": 200 },
                    { "totalTokens": 800 }
                ]
            }
            """;

        final TestExecutionDto dto = objectMapper.readValue(jsonMetricsOnly, TestExecutionDto.class);

        Assertions.assertEquals(0.04567, dto.getLlmCost(), 0.00001);
        Assertions.assertEquals("0.0457", dto.getLlmCostFormatted());
        Assertions.assertEquals(3, dto.getLlmCallsCount());
        Assertions.assertEquals(2000L, dto.getTotalTokensCount());
        Assertions.assertEquals(2000L, dto.getLlmTotalTokens());
        Assertions.assertTrue(dto.isAiDriven());
    }

    @Test
    public void testSimpleClassNameExtraction()
    {
        final TestExecutionDto dto1 = new TestExecutionDto("id1", "com.xceptance.neodymium.aura.CheckoutTest", "title", "passed", "engine", "loc", "chrome", null, (List<String>) null);
        Assertions.assertEquals("CheckoutTest", dto1.getSimpleClassName());

        final TestExecutionDto dto2 = new TestExecutionDto("id2", "SampleClassWithoutPackage", "title", "passed", "engine", "loc", "chrome", null, (List<String>) null);
        Assertions.assertEquals("SampleClassWithoutPackage", dto2.getSimpleClassName());

        final TestExecutionDto dto3 = new TestExecutionDto();
        Assertions.assertEquals("DefaultClass", dto3.getSimpleClassName());

        final TestExecutionDto dto4 = new TestExecutionDto("id4", null, "title", "passed", "engine", "loc", "chrome", null, (List<String>) null);
        Assertions.assertEquals("DefaultClass", dto4.getSimpleClassName());
    }

    @Test
    public void testPlaybookContentDeserialization() throws Exception
    {
        final String json = """
            {
                "id": "playbook-exec-1",
                "testClass": "com.xceptance.test.PlaybookYamlTest",
                "playbookFile": "scripts/login.yaml",
                "playbookContent": "steps:\\n  - action: open('/login')\\n  - action: fill('#user', 'admin')"
            }
            """;
        final TestExecutionDto dto = this.objectMapper.readValue(json, TestExecutionDto.class);
        Assertions.assertNotNull(dto);
        Assertions.assertEquals("scripts/login.yaml", dto.getPlaybookFile());
        Assertions.assertEquals("steps:\n  - action: open('/login')\n  - action: fill('#user', 'admin')", dto.getPlaybookContent());
    }

    @Test
    public void testDeserializationWithAttachments() throws Exception
    {
        final String json = """
            {
                "id": "exec-att",
                "testClass": "com.xceptance.test.AttachmentTest",
                "title": "Attachment Demo",
                "status": "passed-clean",
                "attachments": [
                    {
                        "name": "video-1.mp4",
                        "path": "video-1.mp4",
                        "type": "video",
                        "contentType": "video/mp4",
                        "openByDefault": true,
                        "size": 1048576
                    },
                    {
                        "name": "playbook.yaml",
                        "path": "playbook.yaml",
                        "type": "yaml",
                        "contentType": "text/yaml",
                        "openByDefault": false,
                        "size": 2048
                    },
                    {
                        "name": "execution.log",
                        "path": "execution.log",
                        "type": "log",
                        "contentType": "text/plain",
                        "openByDefault": false,
                        "size": 5120
                    }
                ]
            }
            """;

        final TestExecutionDto dto = this.objectMapper.readValue(json, TestExecutionDto.class);

        Assertions.assertNotNull(dto);
        Assertions.assertEquals(3, dto.getAttachments().size());

        final TestExecutionDto.ExecutionAttachmentDto videoAtt = dto.getAttachments().get(0);
        Assertions.assertEquals("video-1.mp4", videoAtt.getName());
        Assertions.assertEquals("video", videoAtt.getType());
        Assertions.assertTrue(videoAtt.isOpenByDefault());
        Assertions.assertEquals(1048576L, videoAtt.getSize());
        Assertions.assertEquals("video-1.mp4", videoAtt.getRelativePath());
        Assertions.assertNull(videoAtt.getFileUri());
        Assertions.assertNull(videoAtt.getContent());

        final TestExecutionDto.ExecutionAttachmentDto yamlAtt = dto.getAttachments().get(1);
        Assertions.assertEquals("playbook.yaml", yamlAtt.getName());
        Assertions.assertEquals("yaml", yamlAtt.getType());
        Assertions.assertFalse(yamlAtt.isOpenByDefault());

        final TestExecutionDto.ExecutionAttachmentDto logAtt = dto.getAttachments().get(2);
        Assertions.assertEquals("execution.log", logAtt.getName());
        Assertions.assertEquals("log", logAtt.getType());
        Assertions.assertFalse(logAtt.isOpenByDefault());
    }

    @Test
    public void testAttachmentsSerializationAndDeserializationWithInlinedContentAndPaths() throws Exception
    {
        final TestExecutionDto.ExecutionAttachmentDto att = new TestExecutionDto.ExecutionAttachmentDto(
            "execution.log",
            "execution.log",
            "log",
            "text/plain",
            false,
            128L,
            "storage/runs/run-1/com.example.TestClass/execution.log",
            "file:///workspace/storage/runs/run-1/com.example.TestClass/execution.log",
            "[INFO] Step 1 passed\n[INFO] Step 2 passed"
        );

        final String json = this.objectMapper.writeValueAsString(att);
        final TestExecutionDto.ExecutionAttachmentDto deserialized = this.objectMapper.readValue(json, TestExecutionDto.ExecutionAttachmentDto.class);

        Assertions.assertNotNull(deserialized);
        Assertions.assertEquals("execution.log", deserialized.getName());
        Assertions.assertEquals("execution.log", deserialized.getPath());
        Assertions.assertEquals("log", deserialized.getType());
        Assertions.assertEquals("text/plain", deserialized.getContentType());
        Assertions.assertFalse(deserialized.isOpenByDefault());
        Assertions.assertEquals(128L, deserialized.getSize());
        Assertions.assertEquals("storage/runs/run-1/com.example.TestClass/execution.log", deserialized.getRelativePath());
        Assertions.assertEquals("file:///workspace/storage/runs/run-1/com.example.TestClass/execution.log", deserialized.getFileUri());
        Assertions.assertEquals("[INFO] Step 1 passed\n[INFO] Step 2 passed", deserialized.getContent());
    }

    /**
     * Verifies that an online LLM self-healed replay execution is classified strictly as
     * {@code HEALED} and is not double-counted as {@code AI-Driven} due to healing LLM token usage.
     */
    @Test
    public void testOnlineHealedReplayExecutionIsNotDoubleCountedAsAiDriven() throws Exception
    {
        final String json = """
            {
                "id": "exec-healed-replay-1",
                "testClass": "com.xceptance.test.SearchTest",
                "status": "healed",
                "executionMode": "REPLAY_WITH_HEALING",
                "healedStepsCount": 1,
                "llmCallsCount": 2,
                "llmTotalTokens": 230
            }
            """;

        final TestExecutionDto dto = this.objectMapper.readValue(json, TestExecutionDto.class);

        Assertions.assertEquals("HEALED", dto.getDisplayMode());
        Assertions.assertTrue(dto.isHealed());
        Assertions.assertFalse(dto.isAiDriven(),
            "Healed replay test using online LLM healing must not be double-counted as AI-driven");
    }

    @Test
    public void testThreadNameDeserializationAliasesAndSerialization() throws Exception
    {
        for (final String fieldName : List.of("threadName", "thread", "worker", "workerName"))
        {
            final String json = """
                {
                    "id": "exec-thread-1",
                    "testClass": "com.xceptance.test.ThreadTest",
                    "%s": "  pool-1-thread-4  "
                }
                """.formatted(fieldName);

            final TestExecutionDto dto = this.objectMapper.readValue(json, TestExecutionDto.class);
            Assertions.assertEquals("pool-1-thread-4", dto.getThreadName(),
                "Expected field '" + fieldName + "' to deserialize into trimmed threadName");

            final JsonNode tree = this.objectMapper.readTree(this.objectMapper.writeValueAsString(dto));
            Assertions.assertEquals("pool-1-thread-4", tree.path("threadName").asText(),
                "Expected threadName to serialize consistently");
        }
    }

    /**
     * Verifies deserialization of execution warnings and semantic verification results (including
     * nested sub-steps and stale passing verification suppression on failed steps), as well as
     * count retention when {@code setBlocks(null)} trims large execution payloads.
     */
    @Test
    public void testSemanticVerificationCountsWarningsAndRetainsAfterBlocksNull() throws Exception
    {
        final String json = """
            {
                "id": "exec-verif-1",
                "testClass": "com.xceptance.test.CheckoutTest",
                "status": "passed",
                "warnings": [
                    "Step 1: Verify cart — Mismatch",
                    "   ",
                    null
                ],
                "blocks": {
                    "before": [
                        {
                            "instruction": "Open shop",
                            "status": "passed",
                            "verificationResult": {
                                "passed": true,
                                "overallVerdict": { "passed": true, "summary": "Setup ok" }
                            }
                        }
                    ],
                    "steps": [
                        {
                            "instruction": "Verify cart",
                            "status": "passed",
                            "verificationResult": {
                                "passed": false,
                                "overallVerdict": { "passed": false, "summary": "Mismatch" }
                            }
                        },
                        {
                            "instruction": "Failed step with stale pass",
                            "status": "failed",
                            "verificationResult": {
                                "passed": true
                            }
                        },
                        {
                            "instruction": "Composite step",
                            "status": "passed",
                            "subSteps": [
                                {
                                    "instruction": "Sub 1",
                                    "status": "passed",
                                    "verificationResult": { "passed": true }
                                },
                                {
                                    "instruction": "Sub 2",
                                    "status": "healed",
                                    "verificationResult": { "passed": false }
                                }
                            ]
                        }
                    ]
                }
            }
            """;

        final TestExecutionDto dto = this.objectMapper.readValue(json, TestExecutionDto.class);
        Assertions.assertEquals(2, dto.getVerifiedStepsCount());
        Assertions.assertEquals(2, dto.getVerificationFailedStepsCount());
        Assertions.assertEquals(List.of("Step 1: Verify cart — Mismatch"), dto.getWarnings());
        Assertions.assertEquals(1, dto.getWarningsCount());

        final JsonNode warningsJsonNode = this.objectMapper.readTree(dto.getWarningsJson());
        Assertions.assertTrue(warningsJsonNode.isArray());
        Assertions.assertEquals(1, warningsJsonNode.size());
        Assertions.assertEquals("Step 1: Verify cart — Mismatch", warningsJsonNode.get(0).asText());

        dto.setBlocks(null);
        Assertions.assertEquals(2, dto.getVerifiedStepsCount(),
            "Cached verifiedStepsCount must survive setBlocks(null)");
        Assertions.assertEquals(2, dto.getVerificationFailedStepsCount(),
            "Cached verificationFailedStepsCount must survive setBlocks(null)");

        final JsonNode serialized = this.objectMapper.readTree(this.objectMapper.writeValueAsString(dto));
        Assertions.assertEquals(2, serialized.path("verifiedStepsCount").asInt());
        Assertions.assertEquals(2, serialized.path("verificationFailedStepsCount").asInt());
        Assertions.assertEquals(1, serialized.path("warningsCount").asInt());
        Assertions.assertEquals("Step 1: Verify cart — Mismatch", serialized.path("warnings").get(0).asText());
    }

    /**
     * Verifies compact {@code run.json} deserialization preserves cached semantic verification and
     * warning counts when {@code blocks} is omitted.
     */
    @Test
    public void testCompactRunJsonVerificationAndWarningCountsWithoutBlocks() throws Exception
    {
        final String compactJson = """
            {
                "id": "exec-compact-verif",
                "testClass": "com.xceptance.test.CompactTest",
                "status": "passed-clean",
                "verifiedStepsCount": 4,
                "verificationFailedStepsCount": 2,
                "warningsCount": 3
            }
            """;

        final TestExecutionDto dto = this.objectMapper.readValue(compactJson, TestExecutionDto.class);
        Assertions.assertEquals(4, dto.getVerifiedStepsCount());
        Assertions.assertEquals(2, dto.getVerificationFailedStepsCount());
        Assertions.assertEquals(3, dto.getWarningsCount());
        Assertions.assertTrue(dto.getWarnings().isEmpty());
        Assertions.assertEquals("", dto.getWarningsJson());
    }

    @Test
    public void testRunReportDisplayHelpersLabelsEnvAndDataset() throws Exception
    {
        final String yamlJson = """
            {
                "id": "exec-yaml",
                "testClass": "com.xceptance.neodymium.aura.sandbox.Aura_tests_account_LoginTest_yaml_Test",
                "testMethod": "executeYamlTest",
                "title": "DEU",
                "location": "Default",
                "browser": "CHROME_1500X1000",
                "status": "passed-clean"
            }
            """;
        final TestExecutionDto yamlDto = this.objectMapper.readValue(yamlJson, TestExecutionDto.class);
        Assertions.assertEquals("LoginTest", yamlDto.getDisplayTestLabel());
        Assertions.assertEquals("DEU", yamlDto.getDisplayDataset());
        Assertions.assertEquals("CHROME_1500X1000", yamlDto.getDisplayEnvironment());

        final String playbookJson = """
            {
                "id": "exec-pb-file",
                "playbookFile": "tests/account/RegisteredWishlistFromPLPTest.yaml",
                "testClass": "com.xceptance.neodymium.aura.sandbox.Aura_tests_account_RegisteredWishlistFromPLPTest_yaml_Test",
                "testMethod": "executeYamlTest",
                "title": "Default",
                "location": "DE",
                "browser": "Firefox",
                "status": "failed-unknown"
            }
            """;
        final TestExecutionDto pbDto = this.objectMapper.readValue(playbookJson, TestExecutionDto.class);
        Assertions.assertEquals("RegisteredWishlistFromPLPTest", pbDto.getDisplayTestLabel());
        Assertions.assertEquals("", pbDto.getDisplayDataset());
        Assertions.assertEquals("Firefox · DE", pbDto.getDisplayEnvironment());

        final String javaJson = """
            {
                "id": "exec-java-method",
                "testClass": "com.xceptance.shop.CheckoutTest",
                "testMethod": "testGuestCheckout",
                "title": "[US-Guest]",
                "location": "Unknown",
                "browser": "Unknown",
                "status": "passed-clean"
            }
            """;
        final TestExecutionDto javaDto = this.objectMapper.readValue(javaJson, TestExecutionDto.class);
        Assertions.assertEquals("CheckoutTest.testGuestCheckout", javaDto.getDisplayTestLabel());
        Assertions.assertEquals("US-Guest", javaDto.getDisplayDataset());
        Assertions.assertEquals("", javaDto.getDisplayEnvironment());

        final String underscoredYamlJson = """
            {
                "id": "exec-underscored",
                "testClass": "com.xceptance.neodymium.aura.sandbox.Aura_tests_checkout_Guest_Checkout_Test_yaml_Test",
                "testMethod": "executeYamlTest",
                "title": "[Data Set: DEU]",
                "status": "passed-clean"
            }
            """;
        final TestExecutionDto underscoredDto = this.objectMapper.readValue(underscoredYamlJson, TestExecutionDto.class);
        Assertions.assertEquals("Guest_Checkout_Test", underscoredDto.getDisplayTestLabel());
        Assertions.assertEquals("DEU", underscoredDto.getDisplayDataset());

        final String regionSuffixYamlJson = """
            {
                "id": "exec-region-suffix",
                "testClass": "com.xceptance.neodymium.aura.sandbox.Aura_tests_account_TC01_Login_DE_yaml_Test",
                "testMethod": "executeYamlTest",
                "title": "[Data Set: default]",
                "status": "passed-clean"
            }
            """;
        final TestExecutionDto regionSuffixDto = this.objectMapper.readValue(regionSuffixYamlJson, TestExecutionDto.class);
        Assertions.assertEquals("TC01_Login_DE", regionSuffixDto.getDisplayTestLabel());
        Assertions.assertEquals("", regionSuffixDto.getDisplayDataset());

        final String relPathClassJson = """
            {
                "id": "exec-rel-path",
                "testClass": "tests/account/LoginTest.yaml",
                "testMethod": "executeYamlTest",
                "status": "passed-clean"
            }
            """;
        final TestExecutionDto relPathDto = this.objectMapper.readValue(relPathClassJson, TestExecutionDto.class);
        Assertions.assertEquals("LoginTest", relPathDto.getDisplayTestLabel());
    }

    @Test
    public void testDisplayFailureSummaryDistillsBoilerplateAndFallsBackToBlocks() throws Exception
    {
        final String seleniumFailJson = """
            {
                "id": "exec-fail-reason",
                "testClass": "com.xceptance.shop.WishlistTest",
                "status": "failed-unknown",
                "failureReason": "org.openqa.selenium.TimeoutException: Expected element .wishlist-badge to be visible\\nBuild info: version: '4.25.0'\\nSession ID: abc-123\\nVisual Root Cause Analysis (RCA):\\nLong explanation here",
                "blocks": {
                    "steps": [
                        { "instruction": "Open PLP", "status": "passed" },
                        { "instruction": "Verify wishlist badge", "status": "failed" }
                    ]
                }
            }
            """;
        final TestExecutionDto failDto = this.objectMapper.readValue(seleniumFailJson, TestExecutionDto.class);
        // Must survive setBlocks(null) as performed by AuraReportDataService.getRunReport()
        failDto.setBlocks(null);
        Assertions.assertEquals(
            "Step 2 (Verify wishlist badge) — TimeoutException: Expected element .wishlist-badge to be visible",
            failDto.getDisplayFailureSummary()
        );

        final String snippetPriorityJson = """
            {
                "id": "exec-fail-snippet",
                "testClass": "com.xceptance.shop.WishlistTest",
                "status": "failed-known",
                "failureSnippet": "Element not found: #add-to-cart",
                "failureReason": "Longer raw failure reason"
            }
            """;
        final TestExecutionDto snippetDto = this.objectMapper.readValue(snippetPriorityJson, TestExecutionDto.class);
        Assertions.assertEquals("Element not found: #add-to-cart", snippetDto.getDisplayFailureSummary());

        final String blockFallbackJson = """
            {
                "id": "exec-fail-block",
                "testClass": "com.xceptance.shop.WishlistTest",
                "status": "failed-unknown",
                "blocks": {
                    "steps": [
                        { "instruction": "Submit child form", "status": "failed", "failureReason": "Validation error on birthdate" }
                    ]
                }
            }
            """;
        final TestExecutionDto blockDto = this.objectMapper.readValue(blockFallbackJson, TestExecutionDto.class);
        blockDto.setBlocks(null);
        Assertions.assertEquals(
            "Step 1 (Submit child form) — Validation error on birthdate",
            blockDto.getDisplayFailureSummary()
        );

        final String subStepFailJson = """
            {
                "id": "exec-fail-substep",
                "testClass": "com.xceptance.shop.CheckoutTest",
                "status": "failed-unknown",
                "blocks": {
                    "steps": [
                        { "instruction": "Open checkout", "status": "passed" },
                        {
                            "instruction": "Complete payment fragment",
                            "status": "failed",
                            "subSteps": [
                                { "instruction": "Fill card", "status": "passed" },
                                { "instruction": "Click confirm", "status": "failed", "failureReason": "com.codeborne.selenide.ex.ElementNotFound: button.confirm" }
                            ]
                        }
                    ]
                }
            }
            """;
        final TestExecutionDto subStepDto = this.objectMapper.readValue(subStepFailJson, TestExecutionDto.class);
        subStepDto.setBlocks(null);
        Assertions.assertEquals(
            "Step 2 (Click confirm) — ElementNotFound: button.confirm",
            subStepDto.getDisplayFailureSummary()
        );

        final String rcaLeadingJson = """
            {
                "id": "exec-fail-rca-leading",
                "testClass": "com.xceptance.shop.CheckoutTest",
                "status": "failed-unknown",
                "failureReason": "**Root Cause Analysis:** Cart button disabled due to validation banner"
            }
            """;
        final TestExecutionDto rcaLeadingDto = this.objectMapper.readValue(rcaLeadingJson, TestExecutionDto.class);
        Assertions.assertEquals(
            "Cart button disabled due to validation banner",
            rcaLeadingDto.getDisplayFailureSummary()
        );

        final String passedWithStaleReasonJson = """
            {
                "id": "exec-pass-stale",
                "testClass": "com.xceptance.shop.WishlistTest",
                "status": "passed-clean",
                "failureReason": "Stale transient warning"
            }
            """;
        final TestExecutionDto passedDto = this.objectMapper.readValue(passedWithStaleReasonJson, TestExecutionDto.class);
        Assertions.assertEquals("", passedDto.getDisplayFailureSummary());
    }

    @Test
    public void testAiCostCompactFormattingAndFailureFirstSortOrder() throws Exception
    {
        final String failJson = """
            {
                "id": "e-fail",
                "testClass": "com.xceptance.shop.ZetaTest",
                "status": "failed-unknown",
                "llmCallsCount": 34,
                "llmTotalTokens": 733135,
                "llmCost": 0.4180
            }
            """;
        final String knownJson = """
            {
                "id": "e-known",
                "testClass": "com.xceptance.shop.AlphaTest",
                "status": "failed-known",
                "bugs": ["BUG-42"],
                "llmCallsCount": 65,
                "llmTotalTokens": 1172704,
                "llmCost": 0.6690
            }
            """;
        final String passJson = """
            {
                "id": "e-pass",
                "testClass": "com.xceptance.shop.BetaTest",
                "status": "passed-clean",
                "llmCallsCount": 1,
                "llmTotalTokens": 450,
                "llmCost": 0.0012
            }
            """;
        final String boundaryJson = """
            {
                "id": "e-boundary",
                "testClass": "com.xceptance.shop.BoundaryTest",
                "status": "passed-clean",
                "llmCallsCount": 10,
                "llmTotalTokens": 999500,
                "llmCost": 0.00999
            }
            """;
        final String classicJson = """
            {
                "id": "e-classic",
                "testClass": "com.xceptance.shop.ClassicTest",
                "status": "passed-clean"
            }
            """;

        final TestExecutionDto failDto = this.objectMapper.readValue(failJson, TestExecutionDto.class);
        final TestExecutionDto knownDto = this.objectMapper.readValue(knownJson, TestExecutionDto.class);
        final TestExecutionDto passDto = this.objectMapper.readValue(passJson, TestExecutionDto.class);
        final TestExecutionDto boundaryDto = this.objectMapper.readValue(boundaryJson, TestExecutionDto.class);
        final TestExecutionDto classicDto = this.objectMapper.readValue(classicJson, TestExecutionDto.class);

        final Locale previousDefault = Locale.getDefault();
        try
        {
            Locale.setDefault(Locale.GERMANY);
            Assertions.assertEquals("$0.42", failDto.getLlmCostDisplay());
            Assertions.assertEquals("733k tok", failDto.getLlmTokensCompact());
            Assertions.assertEquals("34 calls · 733,135 tokens ($0.4180)", failDto.getAiUsageTooltip());

            Assertions.assertEquals("$0.67", knownDto.getLlmCostDisplay());
            Assertions.assertEquals("1.17M tok", knownDto.getLlmTokensCompact());

            Assertions.assertEquals("$0.0012", passDto.getLlmCostDisplay());
            Assertions.assertEquals("450 tok", passDto.getLlmTokensCompact());

            Assertions.assertEquals("$0.01", boundaryDto.getLlmCostDisplay());
            Assertions.assertEquals("1.00M tok", boundaryDto.getLlmTokensCompact());
        }
        finally
        {
            Locale.setDefault(previousDefault);
        }

        Assertions.assertEquals("", classicDto.getLlmCostDisplay());
        Assertions.assertEquals("", classicDto.getLlmTokensCompact());

        final List<TestExecutionDto> sorted = new ArrayList<>(List.of(classicDto, passDto, knownDto, failDto));
        sorted.sort(TestExecutionDto::compareForRunReport);
        Assertions.assertEquals(List.of("e-fail", "e-known", "e-pass", "e-classic"), sorted.stream().map(TestExecutionDto::getId).toList());
    }

    @Test
    public void testFailureSummaryAndDtoEdgeCasesPass2() throws Exception
    {
        // 1. Optional and expectedFailure steps are skipped while preserving 1-based step numbering; passed:false triggers failure
        final String skippedAndBooleanFailJson = """
            {
                "id": "e-step-flags",
                "status": "failed-unknown",
                "errorMessage": "Step into checkout failed\\n\\tat com.example.CheckoutTest.run(CheckoutTest.java:42)",
                "blocks": {
                    "steps": [
                        { "instruction": "Dismiss optional cookie banner", "status": "failed", "optional": true, "errorMessage": "Optional ignore" },
                        { "instruction": "Expected probe failure", "status": "failed", "expectedFailure": true, "errorMessage": "Expected ignore" },
                        { "instruction": "Proceed to payment", "passed": false }
                    ]
                }
            }
            """;
        final TestExecutionDto stepFlagsDto = this.objectMapper.readValue(skippedAndBooleanFailJson, TestExecutionDto.class);
        Assertions.assertEquals(
            "Step 3 (Proceed to payment) — Step into checkout failed",
            stepFlagsDto.getDisplayFailureSummary()
        );

        // 2. Existing Step N or Before/After prefixes are not double-prefixed
        final String prePrefixedBeforeJson = """
            {
                "id": "e-before-prefixed",
                "status": "failed-unknown",
                "failureReason": "Before (Login) — Session expired",
                "blocks": {
                    "before": [
                        { "instruction": "Login", "status": "failed" }
                    ],
                    "steps": []
                }
            }
            """;
        final TestExecutionDto beforePrefixedDto = this.objectMapper.readValue(prePrefixedBeforeJson, TestExecutionDto.class);
        Assertions.assertEquals("Before (Login) — Session expired", beforePrefixedDto.getDisplayFailureSummary());

        // 3. Stacked leading headers are stripped without truncating mid-sentence occurrences
        final String stackedHeadersJson = """
            {
                "id": "e-stacked-headers",
                "status": "failed-unknown",
                "failureReason": "Visual Root Cause Analysis (RCA): **Root Cause Analysis:** Button missing; see **Root Cause Analysis:** section for screenshot\\nBuild info: version: '4.25'"
            }
            """;
        final TestExecutionDto stackedDto = this.objectMapper.readValue(stackedHeadersJson, TestExecutionDto.class);
        Assertions.assertEquals(
            "Button missing; see **Root Cause Analysis:** section for screenshot",
            stackedDto.getDisplayFailureSummary()
        );

        // 4. Exact BigDecimal ceiling rounding avoids 0.0004 -> $0.0005 IEEE-754 drift
        final TestExecutionDto exactFourTenThousandths = this.objectMapper.readValue("""
            { "id": "e-cost-4", "status": "passed-clean", "llmCallsCount": 1, "llmTotalTokens": 100, "llmCost": 0.0004 }
            """, TestExecutionDto.class);
        Assertions.assertEquals("0.0004", exactFourTenThousandths.getLlmCostFormatted());
        Assertions.assertEquals("$0.0004", exactFourTenThousandths.getLlmCostDisplay());

        final TestExecutionDto exactTwentyNine = this.objectMapper.readValue("""
            { "id": "e-cost-29", "status": "passed-clean", "llmCallsCount": 1, "llmTotalTokens": 200, "llmCost": 0.0029 }
            """, TestExecutionDto.class);
        Assertions.assertEquals("0.0029", exactTwentyNine.getLlmCostFormatted());
        Assertions.assertEquals("$0.0029", exactTwentyNine.getLlmCostDisplay());

        // 5. Dataset with two bracketed groups preserves both intact
        final TestExecutionDto multiBracketDataset = this.objectMapper.readValue("""
            { "id": "e-brackets", "testClass": "com.example.CheckoutTest", "title": "[DEU] [Guest]" }
            """, TestExecutionDto.class);
        Assertions.assertEquals("[DEU] [Guest]", multiBracketDataset.getDisplayDataset());

        // 6. AreaSummaryDto.getSortedExecutions() collects subArea executions cleanly
        final TestClassSummaryDto subCls = new TestClassSummaryDto(
            "com.example.SubTest", "subCls", "Default",
            1, 0, 0, 0, 1, 0, 0, List.of(stepFlagsDto)
        );
        final SubAreaSummaryDto subArea = new SubAreaSummaryDto(
            "@Checkout", "subGroupCheckout", 1, 0, 0, 0, 1, 0, 0, List.of(subCls)
        );
        final AreaSummaryDto areaWithSubAreas = new AreaSummaryDto(
            "@Shop", "areaGroupShop", "Default",
            1, 0, 0, 0, 1, 0, 0, List.of(), List.of(subArea)
        );
        Assertions.assertEquals(
            List.of("e-step-flags"),
            areaWithSubAreas.getSortedExecutions().stream().map(TestExecutionDto::getId).toList()
        );

        // 7. Overlapping area.testClasses and subAreas referencing same TestExecutionDto must NOT duplicate rows
        final TestClassSummaryDto areaCls = new TestClassSummaryDto(
            "com.example.SubTest", "areaCls", "Default",
            1, 0, 0, 0, 1, 0, 0, List.of(stepFlagsDto)
        );
        final TestClassSummaryDto subWrappedCls = new TestClassSummaryDto(
            "com.example.SubTest", "subWrappedCls", "Default",
            1, 0, 0, 0, 1, 0, 0, List.of(stepFlagsDto)
        );
        final SubAreaSummaryDto wrappedSubArea = new SubAreaSummaryDto(
            "@Checkout", "subGroupCheckoutDup", 1, 0, 0, 0, 1, 0, 0, List.of(subWrappedCls)
        );
        final AreaSummaryDto overlappingArea = new AreaSummaryDto(
            "@Shop", "areaGroupShopDup", "Default",
            1, 0, 0, 0, 1, 0, 0, List.of(areaCls), List.of(wrappedSubArea)
        );
        Assertions.assertEquals(
            List.of("e-step-flags"),
            overlappingArea.getSortedExecutions().stream().map(TestExecutionDto::getId).toList()
        );

        // 8. Healed/skipped steps with residual error text must not override the real failing step
        final String healedBeforeRealFailJson = """
            {
                "id": "e-healed-then-fail",
                "status": "failed-unknown",
                "blocks": {
                    "steps": [
                        { "instruction": "Click login", "status": "healed", "passed": true, "errorMessage": "Old locator timed out before heal" },
                        { "instruction": "Optional popup check", "status": "skipped", "errorMessage": "Skipped warning" },
                        { "instruction": "Submit order", "status": "failed", "failureReason": "Order button remained disabled" }
                    ]
                }
            }
            """;
        final TestExecutionDto healedThenFailDto = this.objectMapper.readValue(healedBeforeRealFailJson, TestExecutionDto.class);
        Assertions.assertEquals(
            "Step 3 (Submit order) — Order button remained disabled",
            healedThenFailDto.getDisplayFailureSummary()
        );
        final String passedHealedJson = """
            {
                "id": "e-healed-pass",
                "status": "passed-clean",
                "healed": true,
                "blocks": {
                    "steps": [
                        { "instruction": "Click login", "status": "healed", "passed": true, "errorMessage": "Old locator timed out before heal" }
                    ]
                }
            }
            """;
        final TestExecutionDto passedHealedDto = this.objectMapper.readValue(passedHealedJson, TestExecutionDto.class);
        Assertions.assertEquals("", passedHealedDto.getDisplayFailureSummary());

        // 9. Root-level YAML wrapper names preserve underscores; subfolder YAML wrapper names strip lowercase folder prefix
        final TestExecutionDto rootUnderscoreYaml = this.objectMapper.readValue("""
            { "id": "e-yaml-root-1", "testClass": "com.example.Aura_tests_Checkout_Guest_Test_yaml_Test", "testMethod": "executeYamlTest", "status": "passed-clean" }
            """, TestExecutionDto.class);
        Assertions.assertEquals("Checkout_Guest_Test", rootUnderscoreYaml.getDisplayTestLabel());

        final TestExecutionDto rootCodePrefixYaml = this.objectMapper.readValue("""
            { "id": "e-yaml-root-2", "testClass": "com.example.Aura_tests_TC01_Login_DE_yaml_Test", "testMethod": "executeYamlTest", "status": "passed-clean" }
            """, TestExecutionDto.class);
        Assertions.assertEquals("TC01_Login_DE", rootCodePrefixYaml.getDisplayTestLabel());

        final TestExecutionDto subfolderYaml = this.objectMapper.readValue("""
            { "id": "e-yaml-sub", "testClass": "com.example.Aura_tests_account_checkout_TC01_Login_DE_yaml_Test", "testMethod": "executeYamlTest", "status": "passed-clean" }
            """, TestExecutionDto.class);
        Assertions.assertEquals("TC01_Login_DE", subfolderYaml.getDisplayTestLabel());

        // 10. Versioned JDK 21 module stack frames are stripped from failure summaries
        final TestExecutionDto jpmsFrameDto = this.objectMapper.readValue("""
            {
                "id": "e-jpms-frame",
                "status": "failed-unknown",
                "errorMessage": "Assertion failed: total mismatch\\n\\tat java.base@21.0.2/java.lang.Thread.run(Thread.java:1583)"
            }
            """, TestExecutionDto.class);
        Assertions.assertEquals("Assertion failed: total mismatch", jpmsFrameDto.getDisplayFailureSummary());
    }
}

