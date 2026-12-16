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
package org.neodymium.ai.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link SystemPromptDeduplicator}.
 *
 * @author AI-generated: Gemini
 * @author Xceptance GmbH 2026
 */
public class SystemPromptDeduplicatorTest
{
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    @DisplayName("Jackson deduplicate and hydrate round-trips steps, subSteps, and top-level llmCalls with sequential IDs")
    public void testJacksonDeduplicateAndHydrateRoundTrip()
    {
        final String promptA = "Deterministic agent prompt A";
        final String promptB = "Visual verification prompt B";

        final ObjectNode root = OBJECT_MAPPER.createObjectNode();
        final ArrayNode topCalls = root.putArray("llmCalls");
        topCalls.addObject().put("systemPrompt", promptA).put("userPrompt", "u1");
        topCalls.addObject().put("systemPrompt", promptA).put("userPrompt", "u2");

        final ArrayNode steps = root.putArray("steps");
        final ObjectNode step0 = steps.addObject();
        step0.put("instruction", "Step 0");
        step0.putArray("llmCalls").addObject().put("systemPrompt", promptA).put("userPrompt", "s0");

        final ObjectNode subStep = step0.putArray("subSteps").addObject();
        subStep.put("instruction", "Substep 0");
        subStep.putArray("llmCalls").addObject().put("systemPrompt", promptB).put("userPrompt", "sub0");

        SystemPromptDeduplicator.deduplicate(root);

        final JsonNode promptsNode = root.get("systemPrompts");
        Assertions.assertNotNull(promptsNode);
        Assertions.assertEquals(2, promptsNode.size());
        Assertions.assertEquals(promptA, promptsNode.path("sp-1").asText());
        Assertions.assertEquals(promptB, promptsNode.path("sp-2").asText());

        Assertions.assertEquals("sp-1", root.path("llmCalls").get(0).path("systemPromptId").asText());
        Assertions.assertTrue(root.path("llmCalls").get(0).path("systemPrompt").isMissingNode());
        Assertions.assertEquals("sp-1", root.path("steps").get(0).path("llmCalls").get(0).path("systemPromptId").asText());
        Assertions.assertTrue(root.path("steps").get(0).path("llmCalls").get(0).path("systemPrompt").isMissingNode());
        Assertions.assertEquals("sp-2", root.path("steps").get(0).path("subSteps").get(0).path("llmCalls").get(0).path("systemPromptId").asText());
        Assertions.assertTrue(root.path("steps").get(0).path("subSteps").get(0).path("llmCalls").get(0).path("systemPrompt").isMissingNode());

        SystemPromptDeduplicator.hydrate(root);

        Assertions.assertEquals(promptA, root.path("llmCalls").get(0).path("systemPrompt").asText());
        Assertions.assertEquals(promptA, root.path("llmCalls").get(1).path("systemPrompt").asText());
        Assertions.assertEquals(promptA, root.path("steps").get(0).path("llmCalls").get(0).path("systemPrompt").asText());
        Assertions.assertEquals(promptB, root.path("steps").get(0).path("subSteps").get(0).path("llmCalls").get(0).path("systemPrompt").asText());
    }

    @Test
    @DisplayName("Gson deduplicateGson deduplicates blocks.before, blocks.steps, blocks.after, subSteps, and top-level llmCalls")
    public void testGsonDeduplicateAcrossBlocksAndSubSteps()
    {
        final String promptA = "Prompt Alpha";
        final String promptB = "Prompt Beta";

        final JsonObject root = new JsonObject();
        final JsonArray topCalls = new JsonArray();
        topCalls.add(gsonCall(promptA));
        root.add("llmCalls", topCalls);

        final JsonObject blocks = new JsonObject();
        blocks.add("before", gsonStepsWithCall(promptA, null));
        blocks.add("steps", gsonStepsWithCall(promptA, promptB));
        blocks.add("after", gsonStepsWithCall(promptB, null));
        root.add("blocks", blocks);

        SystemPromptDeduplicator.deduplicateGson(root);

        final JsonObject prompts = root.getAsJsonObject("systemPrompts");
        Assertions.assertNotNull(prompts);
        Assertions.assertEquals(2, prompts.size());
        Assertions.assertEquals(promptA, prompts.get("sp-1").getAsString());
        Assertions.assertEquals(promptB, prompts.get("sp-2").getAsString());

        Assertions.assertEquals("sp-1", root.getAsJsonArray("llmCalls").get(0).getAsJsonObject().get("systemPromptId").getAsString());
        Assertions.assertFalse(root.getAsJsonArray("llmCalls").get(0).getAsJsonObject().has("systemPrompt"));
        Assertions.assertEquals("sp-1", blocks.getAsJsonArray("before").get(0).getAsJsonObject().getAsJsonArray("llmCalls").get(0).getAsJsonObject().get("systemPromptId").getAsString());
        Assertions.assertEquals("sp-2", blocks.getAsJsonArray("steps").get(0).getAsJsonObject().getAsJsonArray("subSteps").get(0).getAsJsonObject().getAsJsonArray("llmCalls").get(0).getAsJsonObject().get("systemPromptId").getAsString());
        Assertions.assertEquals("sp-2", blocks.getAsJsonArray("after").get(0).getAsJsonObject().getAsJsonArray("llmCalls").get(0).getAsJsonObject().get("systemPromptId").getAsString());
    }

    @Test
    @DisplayName("Hydrate preserves legacy inline prompts and ignores missing systemPrompts map")
    public void testHydrateLegacyCompatibilityAndInlinePrecedence()
    {
        final ObjectNode legacyRoot = OBJECT_MAPPER.createObjectNode();
        legacyRoot.putArray("llmCalls").addObject().put("systemPrompt", "Legacy inline prompt");

        SystemPromptDeduplicator.hydrate(legacyRoot);
        Assertions.assertEquals("Legacy inline prompt", legacyRoot.path("llmCalls").get(0).path("systemPrompt").asText());

        final ObjectNode mixedRoot = OBJECT_MAPPER.createObjectNode();
        mixedRoot.putObject("systemPrompts").put("sp-1", "Map prompt");
        mixedRoot.putArray("llmCalls").addObject()
            .put("systemPrompt", "Inline prompt wins")
            .put("systemPromptId", "sp-1");

        SystemPromptDeduplicator.hydrate(mixedRoot);
        Assertions.assertEquals("Inline prompt wins", mixedRoot.path("llmCalls").get(0).path("systemPrompt").asText());
    }

    @Test
    @DisplayName("Blank or null systemPrompt entries are not registered and empty systemPrompts map is omitted")
    public void testBlankPromptsSkippedAndEmptyRegistryOmitted()
    {
        final ObjectNode root = OBJECT_MAPPER.createObjectNode();
        final ArrayNode calls = root.putArray("llmCalls");
        calls.addObject().put("systemPrompt", "   ");
        calls.addObject().putNull("systemPrompt");

        SystemPromptDeduplicator.deduplicate(root);
        Assertions.assertFalse(root.has("systemPrompts"));
        Assertions.assertFalse(calls.get(0).has("systemPromptId"));
        Assertions.assertFalse(calls.get(1).has("systemPromptId"));

        final ArrayNode stepsArr = OBJECT_MAPPER.createArrayNode();
        stepsArr.addObject().putArray("llmCalls").addObject().put("systemPrompt", "");
        final Map<String, String> extracted = SystemPromptDeduplicator.deduplicateStepsArray(stepsArr);
        Assertions.assertTrue(extracted.isEmpty());
    }

    private static JsonObject gsonCall(final String systemPrompt)
    {
        final JsonObject call = new JsonObject();
        call.addProperty("systemPrompt", systemPrompt);
        return call;
    }

    private static JsonArray gsonStepsWithCall(final String prompt, final String subPrompt)
    {
        final JsonArray steps = new JsonArray();
        final JsonObject step = new JsonObject();
        final JsonArray calls = new JsonArray();
        calls.add(gsonCall(prompt));
        step.add("llmCalls", calls);

        if (subPrompt != null)
        {
            final JsonArray subs = new JsonArray();
            final JsonObject sub = new JsonObject();
            final JsonArray subCalls = new JsonArray();
            subCalls.add(gsonCall(subPrompt));
            sub.add("llmCalls", subCalls);
            subs.add(sub);
            step.add("subSteps", subs);
        }

        steps.add(step);
        return steps;
    }
}
