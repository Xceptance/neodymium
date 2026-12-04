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
package org.neodymium.ai.pipeline.steps;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.tool.ToolCall;

/**
 * Unit tests verifying sensitive tool-call argument masking in {@link AgentToolLoopStep}.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public class AgentToolLoopStepLogRedactionTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    public void testLiteralPasswordIsMaskedWhilePlaceholderAndNormalArgsRemainVisible()
    {
        Assertions.assertEquals("\"***\"",
                AgentToolLoopStep.formatToolCallArgForLog("password", TextNode.valueOf("mySecret123")));
        Assertions.assertEquals("\"***\"",
                AgentToolLoopStep.formatToolCallArgForLog("Password", TextNode.valueOf("mySecret123")));
        Assertions.assertEquals("\"***\"",
                AgentToolLoopStep.formatToolCallArgForLog("token", TextNode.valueOf("tok_live_abc")));
        Assertions.assertEquals("\"${basicAuthPass}\"",
                AgentToolLoopStep.formatToolCallArgForLog("password", TextNode.valueOf("${basicAuthPass}")));
        Assertions.assertEquals("\"https://example.com\"",
                AgentToolLoopStep.formatToolCallArgForLog("url", TextNode.valueOf("https://example.com")));
        Assertions.assertEquals("\"\"",
                AgentToolLoopStep.formatToolCallArgForLog("password", TextNode.valueOf("")));
        Assertions.assertEquals("\"***\"",
                AgentToolLoopStep.formatToolCallArgForLog("password", IntNode.valueOf(123456)));
    }

    @Test
    public void testEmbeddedUrlCredentialsAndNestedContainersAreMaskedRecursively()
    {
        Assertions.assertEquals("\"https://***@example.com/secure?email=a@b.com\"",
                AgentToolLoopStep.formatToolCallArgForLog("url",
                        TextNode.valueOf("https://alice:topSecret99@example.com/secure?email=a@b.com")));
        Assertions.assertEquals("\"https://***@example.com/secure?email=a@b.com\"",
                AgentToolLoopStep.formatToolCallArgForLog("url",
                        TextNode.valueOf("https://alice:p@ssword@example.com/secure?email=a@b.com")));
        Assertions.assertEquals("\"https://${basicUser}:${basicPass}@example.com/secure\"",
                AgentToolLoopStep.formatToolCallArgForLog("url",
                        TextNode.valueOf("https://${basicUser}:${basicPass}@example.com/secure")));

        final ObjectNode root = MAPPER.createObjectNode();
        root.put("url", "https://bob:nestedSecret@staging.example.com/app");
        final ObjectNode nestedAuth = root.putObject("auth");
        nestedAuth.put("password", "nestedSecretVal");
        nestedAuth.put("pass", 987654);
        nestedAuth.put("placeholder", "${basicPass}");
        final ArrayNode entries = root.putArray("entries");
        entries.addObject().put("api_key", "key_live_123").put("name", "item-1");
        entries.add("https://carol:arrSecret@example.com/path");

        final JsonNode redacted = AgentToolLoopStep.redactSensitiveArgsForLog(root);
        Assertions.assertEquals("https://***@staging.example.com/app", redacted.path("url").asText());
        Assertions.assertEquals("***", redacted.path("auth").path("password").asText());
        Assertions.assertEquals("***", redacted.path("auth").path("pass").asText());
        Assertions.assertEquals("${basicPass}", redacted.path("auth").path("placeholder").asText());
        Assertions.assertEquals("***", redacted.path("entries").get(0).path("api_key").asText());
        Assertions.assertEquals("item-1", redacted.path("entries").get(0).path("name").asText());
        Assertions.assertEquals("https://***@example.com/path", redacted.path("entries").get(1).asText());
        // Original tree must remain unmutated
        Assertions.assertEquals("nestedSecretVal", root.path("auth").path("password").asText());
        Assertions.assertEquals(987654, root.path("auth").path("pass").asInt());
    }

    @Test
    public void testThrashingWarningRedactsSensitiveArgsAndEmbeddedUrlCredentials()
    {
        final ObjectNode literalArgs = MAPPER.createObjectNode();
        literalArgs.put("url", "https://alice:topSecret@example.com/secure");
        literalArgs.put("username", "alice");
        literalArgs.put("password", "myLiteralSecret42");

        final String warning = AgentToolLoopStep.buildThrashingWarningMessage(
                new ToolCall("c1", "navigate", literalArgs));
        Assertions.assertFalse(warning.contains("topSecret"), "Embedded URL password must be redacted in warning");
        Assertions.assertFalse(warning.contains("myLiteralSecret42"), "Literal password arg must be redacted in warning");
        Assertions.assertTrue(warning.contains("https://***@example.com/secure"));
        Assertions.assertTrue(warning.contains("\"password\":\"***\""));
        // Original ToolCall arguments must remain unmutated
        Assertions.assertEquals("myLiteralSecret42", literalArgs.path("password").asText());

        final ObjectNode placeholderArgs = MAPPER.createObjectNode();
        placeholderArgs.put("url", "https://example.com/secure");
        placeholderArgs.put("username", "${basicUser}");
        placeholderArgs.put("password", "${basicPass}");

        final String placeholderWarning = AgentToolLoopStep.buildThrashingWarningMessage(
                new ToolCall("c2", "navigate", placeholderArgs));
        Assertions.assertTrue(placeholderWarning.contains("\"${basicPass}\""),
                "Variable placeholder password should remain visible in thrashing warning");
    }
}
