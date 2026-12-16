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
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Stateless utility that deduplicates repeated {@code systemPrompt} values across serialized JSON
 * payloads into a top-level {@code systemPrompts} lookup map and re-hydrates them at read boundaries.
 *
 * @author AI-generated: Gemini
 * @author Xceptance GmbH 2026
 */
public final class SystemPromptDeduplicator
{
    public static final String SYSTEM_PROMPTS_FIELD = "systemPrompts";
    public static final String SYSTEM_PROMPT_FIELD = "systemPrompt";
    public static final String SYSTEM_PROMPT_ID_FIELD = "systemPromptId";

    private static final String LEGACY_SYSTEM_PROMPT_ID_FIELD = "system_prompt_id";
    private static final String LLM_CALLS_FIELD = "llmCalls";
    private static final Set<String> SKIPPED_CONTAINER_FIELDS = Set.of(
        SYSTEM_PROMPTS_FIELD,
        "screenshots",
        "activeProperties",
        "dataBindings",
        "localDataBindings"
    );

    private SystemPromptDeduplicator()
    {
    }

    /**
     * Deduplicates all non-blank {@code systemPrompt} entries inside {@code llmCalls} arrays of the
     * given Jackson {@link ObjectNode} into a root-level {@code systemPrompts} map using deterministic
     * sequential IDs ({@code sp-1}, {@code sp-2}, ...).
     *
     * @param root the root JSON object to deduplicate in place
     */
    public static void deduplicate(final ObjectNode root)
    {
        if (root == null)
        {
            return;
        }

        final Map<String, String> promptToId = new LinkedHashMap<>();
        final Map<String, String> idToPrompt = new LinkedHashMap<>();
        seedExistingPrompts(root.get(SYSTEM_PROMPTS_FIELD), promptToId, idToPrompt);

        deduplicateJacksonNode(root, false, promptToId, idToPrompt);

        if (!idToPrompt.isEmpty())
        {
            final ObjectNode promptsNode = root.objectNode();
            for (final Map.Entry<String, String> entry : idToPrompt.entrySet())
            {
                promptsNode.put(entry.getKey(), entry.getValue());
            }
            root.set(SYSTEM_PROMPTS_FIELD, promptsNode);
        }
    }

    /**
     * Deduplicates all non-blank {@code systemPrompt} entries inside {@code llmCalls} arrays within a
     * Jackson {@link ArrayNode} of steps and returns the resulting {@code id -> systemPrompt} map.
     *
     * @param stepsArray the serialized steps array to deduplicate in place
     * @return unmodifiable map of sequential prompt IDs to prompt texts
     */
    public static Map<String, String> deduplicateStepsArray(final ArrayNode stepsArray)
    {
        if (stepsArray == null)
        {
            return Collections.emptyMap();
        }

        final Map<String, String> promptToId = new LinkedHashMap<>();
        final Map<String, String> idToPrompt = new LinkedHashMap<>();
        deduplicateJacksonNode(stepsArray, false, promptToId, idToPrompt);
        return Collections.unmodifiableMap(idToPrompt);
    }

    /**
     * Hydrates {@code systemPromptId} references back into inline {@code systemPrompt} fields using
     * the root-level {@code systemPrompts} map when an inline {@code systemPrompt} is absent or blank.
     *
     * @param root the root JSON node to hydrate in place
     */
    public static void hydrate(final JsonNode root)
    {
        if (root == null || !root.isObject())
        {
            return;
        }

        final JsonNode promptsNode = root.get(SYSTEM_PROMPTS_FIELD);
        if (promptsNode == null || !promptsNode.isObject() || promptsNode.isEmpty())
        {
            return;
        }

        hydrateJacksonNode(root, false, promptsNode);
    }

    /**
     * Deduplicates all non-blank {@code systemPrompt} entries inside {@code llmCalls} arrays of the
     * given Gson {@link JsonObject} into a root-level {@code systemPrompts} object using deterministic
     * sequential IDs ({@code sp-1}, {@code sp-2}, ...).
     *
     * @param root the root Gson object to deduplicate in place
     */
    public static void deduplicateGson(final JsonObject root)
    {
        if (root == null)
        {
            return;
        }

        final Map<String, String> promptToId = new LinkedHashMap<>();
        final Map<String, String> idToPrompt = new LinkedHashMap<>();
        seedExistingGsonPrompts(root.get(SYSTEM_PROMPTS_FIELD), promptToId, idToPrompt);

        deduplicateGsonElement(root, false, promptToId, idToPrompt);

        if (!idToPrompt.isEmpty())
        {
            final JsonObject promptsObj = new JsonObject();
            for (final Map.Entry<String, String> entry : idToPrompt.entrySet())
            {
                promptsObj.addProperty(entry.getKey(), entry.getValue());
            }
            root.add(SYSTEM_PROMPTS_FIELD, promptsObj);
        }
    }

    private static void seedExistingPrompts(
        final JsonNode promptsNode,
        final Map<String, String> promptToId,
        final Map<String, String> idToPrompt)
    {
        if (promptsNode == null || !promptsNode.isObject())
        {
            return;
        }

        final var fields = promptsNode.fields();
        while (fields.hasNext())
        {
            final Map.Entry<String, JsonNode> entry = fields.next();
            final String key = entry.getKey();
            final JsonNode valNode = entry.getValue();
            if (key != null && !key.isBlank() && valNode != null && valNode.isTextual() && !valNode.asText().isBlank())
            {
                final String text = valNode.asText();
                idToPrompt.put(key, text);
                promptToId.putIfAbsent(text, key);
            }
        }
    }

    private static void seedExistingGsonPrompts(
        final JsonElement promptsEl,
        final Map<String, String> promptToId,
        final Map<String, String> idToPrompt)
    {
        if (promptsEl == null || !promptsEl.isJsonObject())
        {
            return;
        }

        final JsonObject promptsObj = promptsEl.getAsJsonObject();
        for (final Map.Entry<String, JsonElement> entry : promptsObj.entrySet())
        {
            final String key = entry.getKey();
            final String text = extractGsonString(entry.getValue());
            if (key != null && !key.isBlank() && text != null && !text.isBlank())
            {
                idToPrompt.put(key, text);
                promptToId.putIfAbsent(text, key);
            }
        }
    }

    private static void deduplicateJacksonNode(
        final JsonNode node,
        final boolean insideLlmCalls,
        final Map<String, String> promptToId,
        final Map<String, String> idToPrompt)
    {
        if (node == null)
        {
            return;
        }

        if (node instanceof ObjectNode obj)
        {
            if (insideLlmCalls)
            {
                final JsonNode spNode = obj.get(SYSTEM_PROMPT_FIELD);
                if (spNode != null && spNode.isTextual() && !spNode.asText().isBlank())
                {
                    final String id = registerSequentialPrompt(spNode.asText(), promptToId, idToPrompt);
                    obj.remove(SYSTEM_PROMPT_FIELD);
                    obj.put(SYSTEM_PROMPT_ID_FIELD, id);
                }
            }

            final var fields = obj.fields();
            while (fields.hasNext())
            {
                final Map.Entry<String, JsonNode> entry = fields.next();
                final String fieldName = entry.getKey();
                if (SKIPPED_CONTAINER_FIELDS.contains(fieldName))
                {
                    continue;
                }
                final JsonNode child = entry.getValue();
                if (child != null && (child.isObject() || child.isArray()))
                {
                    final boolean childIsLlmCalls = LLM_CALLS_FIELD.equals(fieldName) && child.isArray();
                    deduplicateJacksonNode(child, childIsLlmCalls, promptToId, idToPrompt);
                }
            }
        }
        else if (node instanceof ArrayNode arr)
        {
            for (final JsonNode element : arr)
            {
                deduplicateJacksonNode(element, insideLlmCalls, promptToId, idToPrompt);
            }
        }
    }

    private static void hydrateJacksonNode(
        final JsonNode node,
        final boolean insideLlmCalls,
        final JsonNode promptsNode)
    {
        if (node == null)
        {
            return;
        }

        if (node instanceof ObjectNode obj)
        {
            if (insideLlmCalls || obj.has(SYSTEM_PROMPT_ID_FIELD) || obj.has(LEGACY_SYSTEM_PROMPT_ID_FIELD))
            {
                final JsonNode existingSp = obj.get(SYSTEM_PROMPT_FIELD);
                final boolean hasInlinePrompt = existingSp != null && existingSp.isTextual() && !existingSp.asText().isBlank();
                if (!hasInlinePrompt)
                {
                    JsonNode idNode = obj.get(SYSTEM_PROMPT_ID_FIELD);
                    if (idNode == null || !idNode.isTextual() || idNode.asText().isBlank())
                    {
                        idNode = obj.get(LEGACY_SYSTEM_PROMPT_ID_FIELD);
                    }
                    if (idNode != null && idNode.isTextual() && !idNode.asText().isBlank())
                    {
                        final JsonNode promptVal = promptsNode.get(idNode.asText());
                        if (promptVal != null && promptVal.isTextual() && !promptVal.asText().isBlank())
                        {
                            obj.put(SYSTEM_PROMPT_FIELD, promptVal.asText());
                        }
                    }
                }
            }

            final var fields = obj.fields();
            while (fields.hasNext())
            {
                final Map.Entry<String, JsonNode> entry = fields.next();
                final String fieldName = entry.getKey();
                if (SKIPPED_CONTAINER_FIELDS.contains(fieldName))
                {
                    continue;
                }
                final JsonNode child = entry.getValue();
                if (child != null && (child.isObject() || child.isArray()))
                {
                    final boolean childIsLlmCalls = LLM_CALLS_FIELD.equals(fieldName) && child.isArray();
                    hydrateJacksonNode(child, childIsLlmCalls, promptsNode);
                }
            }
        }
        else if (node instanceof ArrayNode arr)
        {
            for (final JsonNode element : arr)
            {
                hydrateJacksonNode(element, insideLlmCalls, promptsNode);
            }
        }
    }

    private static void deduplicateGsonElement(
        final JsonElement element,
        final boolean insideLlmCalls,
        final Map<String, String> promptToId,
        final Map<String, String> idToPrompt)
    {
        if (element == null || element.isJsonNull())
        {
            return;
        }

        if (element.isJsonObject())
        {
            final JsonObject obj = element.getAsJsonObject();
            if (insideLlmCalls)
            {
                final String rawPrompt = extractGsonString(obj.get(SYSTEM_PROMPT_FIELD));
                if (rawPrompt != null && !rawPrompt.isBlank())
                {
                    final String id = registerSequentialPrompt(rawPrompt, promptToId, idToPrompt);
                    obj.remove(SYSTEM_PROMPT_FIELD);
                    obj.addProperty(SYSTEM_PROMPT_ID_FIELD, id);
                }
            }

            for (final Map.Entry<String, JsonElement> entry : obj.entrySet())
            {
                final String fieldName = entry.getKey();
                if (SKIPPED_CONTAINER_FIELDS.contains(fieldName))
                {
                    continue;
                }
                final JsonElement child = entry.getValue();
                if (child != null && (child.isJsonObject() || child.isJsonArray()))
                {
                    final boolean childIsLlmCalls = LLM_CALLS_FIELD.equals(fieldName) && child.isJsonArray();
                    deduplicateGsonElement(child, childIsLlmCalls, promptToId, idToPrompt);
                }
            }
        }
        else if (element.isJsonArray())
        {
            final JsonArray arr = element.getAsJsonArray();
            for (final JsonElement child : arr)
            {
                deduplicateGsonElement(child, insideLlmCalls, promptToId, idToPrompt);
            }
        }
    }

    private static String extractGsonString(final JsonElement el)
    {
        if (el != null && el.isJsonPrimitive())
        {
            final JsonPrimitive primitive = el.getAsJsonPrimitive();
            if (primitive.isString())
            {
                return primitive.getAsString();
            }
        }
        return null;
    }

    private static String registerSequentialPrompt(
        final String prompt,
        final Map<String, String> promptToId,
        final Map<String, String> idToPrompt)
    {
        final String existing = promptToId.get(prompt);
        if (existing != null)
        {
            return existing;
        }

        int index = idToPrompt.size() + 1;
        String candidate = "sp-" + index;
        while (idToPrompt.containsKey(candidate))
        {
            index++;
            candidate = "sp-" + index;
        }

        idToPrompt.put(candidate, prompt);
        promptToId.put(prompt, candidate);
        return candidate;
    }
}
