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
package org.neodymium.ai.prompt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.client.ChatMessage;
import org.neodymium.ai.client.LlmRequest;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.ResponseSchema;
import org.neodymium.ai.client.SutAttachment;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.util.Neodymium;

/**
 * Dedicated unit tests for {@link LlmSanitizerHelper}.
 * Validates secret masking on outbound prompts and attachments, response unmasking,
 * and fail-closed context state handling.
 *
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
public class LlmSanitizerHelperTest
{
    private ExecutionContext previousContext;

    @BeforeEach
    public void setUp()
    {
        this.previousContext = ExecutionContext.getActiveContext();
        ExecutionContext.setActiveContext(null);
    }

    @AfterEach
    public void tearDown()
    {
        ExecutionContext.setActiveContext(this.previousContext);
    }

    @Test
    public void testSanitizeRequestWithNullRequest()
    {
        final SanitizedPayload payload = LlmSanitizerHelper.sanitizeRequest(null);
        assertNotNull(payload);
        assertNull(payload.sanitizedPrompt());
        assertNull(payload.sanitizedStateText());
    }

    @Test
    public void testSanitizeRequestWithoutActiveContextEmitsWarningAndPreservesPrompt()
    {
        final LlmRequest request = new LlmRequest("system", "User message with secret SecretValue123", List.of(), null, 0.0, 30);
        final SanitizedPayload payload = LlmSanitizerHelper.sanitizeRequest(request);

        assertNotNull(payload);
        assertEquals("User message with secret SecretValue123", payload.sanitizedPrompt());
        assertNull(payload.sanitizedStateText());
    }

    @Test
    public void testSanitizeRequestWithActiveContextMasksPromptSecrets()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("password", "SecretValue123", true);

        final ExecutionContext context = new ExecutionContext(sessionData);
        ExecutionContext.setActiveContext(context);

        final LlmRequest request = new LlmRequest("system", "Login using SecretValue123 in prompt", List.of(), null, 0.0, 30);
        final SanitizedPayload payload = LlmSanitizerHelper.sanitizeRequest(request);

        assertNotNull(payload);
        assertEquals("Login using [MASKED_VAR_password] in prompt", payload.sanitizedPrompt());
        assertNotNull(payload.maskToVariableMap());
        assertEquals("${password}", payload.maskToVariableMap().get("[MASKED_VAR_password]"));
    }

    @Test
    public void testToSanitizedRequestWithNullsReturnsOriginal()
    {
        final LlmRequest request = new LlmRequest("sys", "prompt", List.of(), null, 0.0, 30);
        assertSame(request, LlmSanitizerHelper.toSanitizedRequest(request, null));
        assertSame(null, LlmSanitizerHelper.toSanitizedRequest(null, new SanitizedPayload("clean", null, Map.of())));
    }

    @Test
    public void testToSanitizedRequestReplacesPromptAndTextAttachments()
    {
        final SessionData data = new SessionData();
        data.putDynamic("password", "SecretValue123", true);
        final ExecutionContext ctx = new ExecutionContext(data);
        ExecutionContext.setActiveContext(ctx);
        try
        {
            final String rawText = "Secret payload: SecretValue123";
            final String encodedRawText = Base64.getEncoder().encodeToString(rawText.getBytes(StandardCharsets.UTF_8));
            final SutAttachment textAtt = new SutAttachment("text/plain", "log.txt", encodedRawText);

            final LlmRequest request = new LlmRequest("sys", "Original raw message: SecretValue123", List.of(textAtt), null, 0.0, 30);
            final ContextSanitizer sanitizer = new DefaultContextSanitizer();
            final SanitizedPayload payload = sanitizer.sanitize(request.userMessage(), null, data);

            final LlmRequest sanitized = LlmSanitizerHelper.toSanitizedRequest(request, payload);

            assertNotNull(sanitized);
            assertEquals("Original raw message: [MASKED_VAR_password]", sanitized.userMessage());
            assertEquals(1, sanitized.attachments().size());

            final SutAttachment sanitizedAtt = sanitized.attachments().get(0);
            final String decodedAtt = new String(Base64.getDecoder().decode(sanitizedAtt.base64Data()), StandardCharsets.UTF_8);
            assertEquals("Secret payload: [MASKED_VAR_password]", decodedAtt);
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testUnmaskResponseRestoresPlaceholders()
    {
        final LlmResponse response = new LlmResponse("Click element with [MASKED_VAR_password]", null, "mock-model");
        final Map<String, String> maskMap = Map.of("[MASKED_VAR_password]", "${password}");

        final LlmResponse unmasked = LlmSanitizerHelper.unmaskResponse(response, maskMap);

        assertNotNull(unmasked);
        assertEquals("Click element with ${password}", unmasked.content());
    }

    @Test
    public void testUnmaskResponseWithNullsReturnsOriginal()
    {
        final LlmResponse response = new LlmResponse("content", null, "mock-model");
        assertSame(response, LlmSanitizerHelper.unmaskResponse(response, null));
        assertSame(response, LlmSanitizerHelper.unmaskResponse(response, Map.of()));
        assertNull(LlmSanitizerHelper.unmaskResponse(null, Map.of("[A]", "B")));
    }

    @Test
    public void testMaskSensitiveValuesPreventsRecursiveSelfMaskingWhenSecretIsSubstringOfKey()
    {
        final Map<String, String> sensitiveMap = Map.of("user.password", "password");
        final String inputWithExistingToken = "The token is [MASKED_VAR_user.password] and plain password.";

        final String masked = LlmSanitizerHelper.maskSensitiveValues(inputWithExistingToken, sensitiveMap);

        assertEquals("The token is [MASKED_VAR_user.password] and plain [MASKED_VAR_user.password].", masked);
        assertFalse(masked.contains("[MASKED_VAR_user.[MASKED_VAR_"), "Existing token must not be recursively masked");
    }

    @Test
    public void testMaskSensitiveValuesReplacesLongerSecretBeforeShorterSubstring()
    {
        // Unordered map where short secret could precede long secret
        final Map<String, String> sensitiveMap = Map.of(
            "shortSecret", "secret",
            "longSecret", "secret123"
        );
        final String input = "Sensitive payload: secret123";

        final String masked = LlmSanitizerHelper.maskSensitiveValues(input, sensitiveMap);

        assertEquals("Sensitive payload: [MASKED_VAR_longSecret]", masked);
        assertFalse(masked.contains("[MASKED_VAR_shortSecret]123"), "Long secret must not be partially masked by short substring");
    }

    @Test
    public void testMaskSensitiveValuesReturnsOriginalWhenNullOrEmpty()
    {
        assertNull(LlmSanitizerHelper.maskSensitiveValues(null, Map.of("k", "v")));
        assertEquals("", LlmSanitizerHelper.maskSensitiveValues("", Map.of("k", "v")));
        assertEquals("content", LlmSanitizerHelper.maskSensitiveValues("content", null));
        assertEquals("content", LlmSanitizerHelper.maskSensitiveValues("content", Map.of()));
    }

    @Test
    public void testMaskSensitiveValuesPreventsTokenCorruptionWhenSecretIsSubstringOfAnotherKey()
    {
        final Map<String, String> sensitiveMap = Map.of(
            "user.password", "SecretP@ss123",
            "user", "demoUser"
        );
        final String input = "Login demoUser with password SecretP@ss123 now.";

        final String masked = LlmSanitizerHelper.maskSensitiveValues(input, sensitiveMap);

        assertEquals("Login [MASKED_VAR_user] with password [MASKED_VAR_user.password] now.", masked);
        assertFalse(masked.contains("[MASKED_VAR_[MASKED_VAR_"), "Newly generated token must not be corrupted by subsequent secret");
    }

    @Test
    public void testToSanitizedRequestSanitizesToolCallArgumentsInConversation()
    {
        final ObjectMapper mapper = new ObjectMapper();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("db.password", "superSecretPass", true);

        final ExecutionContext ctx = new ExecutionContext(sessionData);
        ExecutionContext.setActiveContext(ctx);
        try
        {
            final ObjectNode args = mapper.createObjectNode();
            args.put("query", "CONNECT superSecretPass");
            final ToolCall tc = new ToolCall("call1", "db_exec", args);

            final ChatMessage assistantMsg = ChatMessage.assistant("Executing query", List.of(tc));
            final LlmRequest rawRequest = new LlmRequest(
                List.of(assistantMsg),
                List.of(),
                List.of(),
                ResponseSchema.TEXT,
                0.0,
                30,
                null
            );
            final SanitizedPayload payload = new SanitizedPayload("clean user", null, Map.of());

            final LlmRequest sanitizedRequest = LlmSanitizerHelper.toSanitizedRequest(rawRequest, payload);

            final ChatMessage sanitizedMsg = sanitizedRequest.messages().get(0);
            assertNotNull(sanitizedMsg.toolCalls());
            assertEquals(1, sanitizedMsg.toolCalls().size());
            final ToolCall sanitizedCall = sanitizedMsg.toolCalls().get(0);
            assertEquals("CONNECT [MASKED_VAR_db.password]", sanitizedCall.arguments().path("query").asText());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testMaskSensitiveValuesWithSingleDigitAndPunctuationSecrets()
    {
        final Map<String, String> sensitiveMap = Map.of(
            "digitZero", "0",
            "digitOne", "1",
            "semicolon", ";",
            "subVar", "VAR_"
        );
        final String input = "Code: 01 0 1; [MASKED_VAR_existing]; VAR_end";

        final String masked = LlmSanitizerHelper.maskSensitiveValues(input, sensitiveMap);

        assertEquals(
            "Code: 01 [MASKED_VAR_digitZero] [MASKED_VAR_digitOne][MASKED_VAR_semicolon] [MASKED_VAR_existing][MASKED_VAR_semicolon] [MASKED_VAR_subVar]end",
            masked
        );
        assertFalse(masked.contains("[MASKED_VAR_[MASKED_VAR_"), "Single-digit and substring secrets must not corrupt existing or newly generated mask tokens");
    }

    @Test
    public void testMaskSensitiveValuesWithDuplicateSecretValuesAcrossKeys()
    {
        final Map<String, String> sensitiveMap = Map.of(
            "user.password", "commonSecret",
            "confirm.password", "commonSecret"
        );
        final String input = "Values are commonSecret and commonSecret.";

        final String masked = LlmSanitizerHelper.maskSensitiveValues(input, sensitiveMap);

        // Deterministic secondary sorting selects alphabetically earliest key "confirm.password"
        assertEquals("Values are [MASKED_VAR_confirm.password] and [MASKED_VAR_confirm.password].", masked);
        assertFalse(masked.contains("commonSecret"));
    }

    @Test
    public void testMaskSensitiveValuesDeterministicTieBreaking()
    {
        final Map<String, String> sensitiveMap = Map.of(
            "z_key", "sameVal",
            "a_key", "sameVal"
        );
        final String input = "Value: sameVal";
        final String masked = LlmSanitizerHelper.maskSensitiveValues(input, sensitiveMap);
        assertEquals("Value: [MASKED_VAR_a_key]", masked,
            "When secrets have identical length, deterministic secondary sorting by key selects alphabetically first key");
    }

    @Test
    public void testToSanitizedRequestHandlesJsonEscapedCharactersInToolCallArguments()
    {
        final ObjectMapper mapper = new ObjectMapper();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("auth.token", "tok\"en\\123", true);

        final ExecutionContext ctx = new ExecutionContext(sessionData);
        ExecutionContext.setActiveContext(ctx);
        try
        {
            final ObjectNode args = mapper.createObjectNode();
            args.put("tokenHeader", "Bearer tok\"en\\123");
            final ToolCall tc = new ToolCall("callAuth", "http_request", args);

            final ChatMessage assistantMsg = ChatMessage.assistant("Calling API", List.of(tc));
            final LlmRequest rawRequest = new LlmRequest(
                List.of(assistantMsg),
                List.of(),
                List.of(),
                ResponseSchema.TEXT,
                0.0,
                30,
                null
            );
            final SanitizedPayload payload = new SanitizedPayload("clean prompt", null, Map.of());

            final LlmRequest sanitizedRequest = LlmSanitizerHelper.toSanitizedRequest(rawRequest, payload);

            final ChatMessage sanitizedMsg = sanitizedRequest.messages().get(0);
            assertNotNull(sanitizedMsg.toolCalls());
            final ToolCall sanitizedCall = sanitizedMsg.toolCalls().get(0);
            assertEquals("Bearer [MASKED_VAR_auth.token]", sanitizedCall.arguments().path("tokenHeader").asText());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testMaskJsonOrTextContentPreservesValidJsonWhenSecretIsNumericOrBoolean() throws Exception
    {
        final ObjectMapper mapper = new ObjectMapper();
        final Map<String, String> sensitiveMap = Map.of("pin", "1234", "flag", "true");

        // Valid JSON containing numeric 1234 and boolean true, plus a string "my pin is 1234"
        final String rawJson = "{\"pinCode\":1234,\"active\":true,\"message\":\"User pin is 1234\"}";

        // If raw string regex mask is performed on rawJson:
        // "{\"pinCode\":1234" -> "{\"pinCode\":[MASKED_VAR_pin]" which produces syntax-invalid JSON!
        // maskSensitiveValues raw produces:
        final String rawMasked = LlmSanitizerHelper.maskSensitiveValues(rawJson, sensitiveMap);
        // Assert that raw masking breaks JSON syntax
        Assertions.assertThrows(Exception.class, () -> mapper.readTree(rawMasked),
                "Direct string masking over JSON with numeric/boolean secrets corrupts JSON syntax");

        // The safe helper method maskJsonOrTextContent must preserve valid parseable JSON:
        final String safeMasked = LlmSanitizerHelper.maskJsonOrTextContent(rawJson, sensitiveMap);
        final JsonNode parsed = mapper.readTree(safeMasked);
        Assertions.assertTrue(parsed.isObject());
        Assertions.assertEquals(1234, parsed.path("pinCode").asInt());
        Assertions.assertTrue(parsed.path("active").asBoolean());
        Assertions.assertEquals("User pin is [MASKED_VAR_pin]", parsed.path("message").asText());

        // Plain text content without JSON delimiters should be masked as normal text
        final String plainText = "My pin is 1234 and active status is true.";
        final String maskedText = LlmSanitizerHelper.maskJsonOrTextContent(plainText, sensitiveMap);
        Assertions.assertEquals("My pin is [MASKED_VAR_pin] and active status is [MASKED_VAR_flag].", maskedText);
    }

    @Test
    public void testToSanitizedRequestPreservesValidJsonInMessagesWhenSecretIsNumericOrBoolean() throws Exception
    {
        final ObjectMapper mapper = new ObjectMapper();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("pin", "1234", true);
        sessionData.putDynamic("flag", "true", true);

        final ExecutionContext ctx = new ExecutionContext(sessionData);
        ExecutionContext.setActiveContext(ctx);
        try
        {
            final String rawJsonToolContent = "{\"pinCode\":1234,\"active\":true,\"message\":\"User pin is 1234\"}";
            final List<ChatMessage> messages = List.of(
                ChatMessage.system("System prompt"),
                ChatMessage.user("Initial user prompt"),
                ChatMessage.assistant("{\"thought\":\"running tool\",\"tool_call\":{\"name\":\"inspect\",\"arguments\":{}}}"),
                ChatMessage.tool("call-1", "inspect", rawJsonToolContent)
            );

            final LlmRequest request = new LlmRequest(messages, List.of(), List.of(), ResponseSchema.TEXT, 0.0, 30, null);
            final SanitizedPayload payload = new SanitizedPayload("Initial user prompt", "State", Map.of());

            final LlmRequest sanitizedRequest = LlmSanitizerHelper.toSanitizedRequest(request, payload);

            Assertions.assertNotNull(sanitizedRequest);
            final ChatMessage sanitizedToolMsg = sanitizedRequest.messages().get(3);
            Assertions.assertEquals(ChatMessage.Role.TOOL, sanitizedToolMsg.role());

            // Must parse as valid JSON without throwing syntax error
            final JsonNode parsed = mapper.readTree(sanitizedToolMsg.content());
            Assertions.assertTrue(parsed.isObject(), "Sanitized tool message content must remain valid JSON object");
            Assertions.assertEquals(1234, parsed.path("pinCode").asInt(), "Numeric literal 1234 must not be corrupted by masking");
            Assertions.assertTrue(parsed.path("active").asBoolean(), "Boolean literal true must not be corrupted by masking");
            Assertions.assertEquals("User pin is [MASKED_VAR_pin]", parsed.path("message").asText(), "String literal must be masked");
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testMaskJsonOrTextContentWithHybridJsonAndDiagnosticAlert() throws Exception
    {
        final ObjectMapper mapper = new ObjectMapper();
        final Map<String, String> sensitiveMap = Map.of(
            "pin", "1234",
            "secretToken", "s3cr3t"
        );

        final String hybridContent = "{\"status\":\"ERROR\",\"pinCode\":1234,\"reason\":\"Auth failed\"}\n\n⚠️ Passive Diagnostic Alert: Token s3cr3t was rejected!";
        final String masked = LlmSanitizerHelper.maskJsonOrTextContent(hybridContent, sensitiveMap);

        Assertions.assertTrue(masked.contains("\n\n"), "Hybrid payload must retain delimiter");
        final String[] parts = masked.split("\n\n", 2);
        final JsonNode jsonPart = mapper.readTree(parts[0]);
        Assertions.assertEquals(1234, jsonPart.path("pinCode").asInt(), "Numeric pinCode must remain valid number in JSON portion");
        Assertions.assertEquals("Auth failed", jsonPart.path("reason").asText());

        Assertions.assertEquals("⚠️ Passive Diagnostic Alert: Token [MASKED_VAR_secretToken] was rejected!", parts[1], "Trailing alert must be masked via text replacement");
    }

    @Test
    public void testMaskJsonStringReturnsOriginalStringReferenceWhenNoSecretsModified()
    {
        final Map<String, String> sensitiveMap = Map.of(
            "pin", "1234",
            "password", "secretPassword"
        );
        final String json = "{\"status\":\"SUCCESS\",\"data\":{\"code\":9999,\"message\":\"Operation finished cleanly\"}}";

        final String result = LlmSanitizerHelper.maskJsonOrTextContent(json, sensitiveMap);

        assertSame(json, result, "When no sensitive values are present, the original string reference must be returned without re-serialization");
    }

    @Test
    public void testMaskJsonOrTextContentWithPrettyPrintedJsonAndDiagnosticAlert() throws Exception
    {
        final ObjectMapper mapper = new ObjectMapper();
        final Map<String, String> sensitiveMap = Map.of(
            "pin", "1234",
            "token", "myToken"
        );

        final String prettyJsonWithAlert = "{\n  \"status\": \"FAILED\",\n\n  \"pinCode\": 1234,\n  \"note\": \"Check pin 1234\"\n}\n\n⚠️ Passive Diagnostic Alert: Token myToken failed.";
        final String masked = LlmSanitizerHelper.maskJsonOrTextContent(prettyJsonWithAlert, sensitiveMap);

        assertTrue(masked.contains("\n\n⚠️ Passive Diagnostic Alert:"), "Trailing alert delimiter must be preserved");
        final int lastSep = masked.lastIndexOf("\n\n");
        final String jsonPart = masked.substring(0, lastSep);
        final String alertPart = masked.substring(lastSep + 2);

        final JsonNode parsed = mapper.readTree(jsonPart);
        assertEquals(1234, parsed.path("pinCode").asInt(), "Numeric literal 1234 must not be corrupted by masking");
        assertEquals("Check pin [MASKED_VAR_pin]", parsed.path("note").asText(), "String literal must be masked");
        assertEquals("⚠️ Passive Diagnostic Alert: Token [MASKED_VAR_token] failed.", alertPart, "Alert must be masked");
    }

    @Test
    public void testUnmaskResponsePreservesTruncationMetadata()
    {
        final LlmResponse truncatedResponse = new LlmResponse(
            "Use [MASKED_VAR_password] then",
            null,
            "gemini-3.8-flash",
            List.of(),
            "Thinking with [MASKED_VAR_password]",
            true,
            "LENGTH"
        );
        final Map<String, String> maskMap = Map.of("[MASKED_VAR_password]", "${password}");

        final LlmResponse unmasked = LlmSanitizerHelper.unmaskResponse(truncatedResponse, maskMap);

        assertNotNull(unmasked);
        assertEquals("Use ${password} then", unmasked.content());
        assertEquals("Thinking with ${password}", unmasked.thinking());
        assertTrue(unmasked.isTruncated(), "Truncation flag must survive response unmasking");
        assertEquals("LENGTH", unmasked.finishReason(), "Finish reason must survive response unmasking");
    }

    @Test
    public void testMaskSensitiveForDisplayHandlesNullEmptyAndSensitiveSessionData()
    {
        assertNull(LlmSanitizerHelper.maskSensitiveForDisplay(null, new SessionData()));
        assertEquals("", LlmSanitizerHelper.maskSensitiveForDisplay("", new SessionData()));
        assertEquals("plain text", LlmSanitizerHelper.maskSensitiveForDisplay("plain text", null));

        final SessionData emptySession = new SessionData();
        emptySession.putDynamic("publicKey", "publicVal", false);
        assertEquals("Value publicVal", LlmSanitizerHelper.maskSensitiveForDisplay("Value publicVal", emptySession));

        final SessionData sensitiveSession = new SessionData();
        sensitiveSession.putDynamic("apiSecret", "SuperSecret123!", true);
        sensitiveSession.putDynamic("publicKey", "publicVal", false);

        assertEquals(
            "Using [MASKED_VAR_apiSecret] with publicVal",
            LlmSanitizerHelper.maskSensitiveForDisplay("Using SuperSecret123! with publicVal", sensitiveSession)
        );
        assertEquals(
            "Opening https://demoUser:[REDACTED]@staging.example.com/home",
            LlmSanitizerHelper.maskSensitiveForDisplay("Opening https://demoUser:InlineSecret42@staging.example.com/home", null)
        );
    }

    @Test
    public void testSanitizeAndUnmaskSensitiveConfigAndSystemPropertiesEndToEnd()
    {
        final String sysKey = "neodymium.test.helper.bearerToken";
        final String prevSys = System.getProperty(sysKey);
        Neodymium.clearThreadContext();
        try
        {
            Neodymium.configuration().setProperty("neodymium.basicauth.password", "BasicAuthPass!23");
            System.setProperty(sysKey, "BearerTok-556677");

            final SessionData sessionData = new SessionData();
            final ExecutionContext ctx = new ExecutionContext(sessionData);
            ExecutionContext.setActiveContext(ctx);

            final String resolvedPrompt = sessionData.resolveAvailableVariables(
                "Navigate to https://dev.example.com/en/home with basic auth username 'demo' and password '${neodymium.basicauth.password}' and header '${" + sysKey + "}'."
            );
            final LlmRequest rawRequest = new LlmRequest("sys", resolvedPrompt, List.of(), null, 0.0, 30);

            final SanitizedPayload payload = LlmSanitizerHelper.sanitizeRequest(rawRequest);
            final LlmRequest sanitizedRequest = LlmSanitizerHelper.toSanitizedRequest(rawRequest, payload);

            assertFalse(sanitizedRequest.userMessage().contains("BasicAuthPass!23"));
            assertFalse(sanitizedRequest.userMessage().contains("BearerTok-556677"));
            assertTrue(sanitizedRequest.userMessage().contains("[MASKED_VAR_neodymium.basicauth.password]"));
            assertTrue(sanitizedRequest.userMessage().contains("[MASKED_VAR_" + sysKey + "]"));

            // Simulate LLM echoing masked token in navigate(...) tool call arguments
            final ObjectMapper mapper = new ObjectMapper();
            final ObjectNode navArgs = mapper.createObjectNode();
            navArgs.put("url", "https://dev.example.com/en/home");
            navArgs.put("username", "demo");
            navArgs.put("password", "[MASKED_VAR_neodymium.basicauth.password]");
            final ToolCall maskedCall = new ToolCall("call-nav-1", "navigate", navArgs);

            final LlmResponse rawResponse = new LlmResponse("Navigating", null, "mock-model", List.of(maskedCall), null);
            final LlmResponse unmasked = LlmSanitizerHelper.unmaskResponse(rawResponse, payload.maskToVariableMap());

            assertEquals(1, unmasked.toolCalls().size());
            assertEquals(
                "${neodymium.basicauth.password}",
                unmasked.toolCalls().get(0).arguments().path("password").asText(),
                "Unmasked navigate tool call must restore ${neodymium.basicauth.password} placeholder"
            );
        }
        finally
        {
            Neodymium.clearThreadContext();
            if (prevSys == null)
            {
                System.clearProperty(sysKey);
            }
            else
            {
                System.setProperty(sysKey, prevSys);
            }
        }
    }

    @Test
    public void testMultiTurnInlineUrlCredentialsStayMaskedAcrossTurnsAndUnmaskForExecution()
    {
        final SessionData sessionData = new SessionData();
        final ExecutionContext ctx = new ExecutionContext(sessionData);
        ExecutionContext.setActiveContext(ctx);

        final ObjectMapper mapper = new ObjectMapper();

        // Turn 1: prompt contains hardcoded inline URL credential where username, password, and path share "demo"
        final ChatMessage turn1User = ChatMessage.user("Open https://demo:demo@staging.example.com/demo");
        final LlmRequest turn1Req = new LlmRequest(
            List.of(ChatMessage.system("sys"), turn1User),
            List.of(),
            List.of(),
            ResponseSchema.TEXT,
            0.0,
            30,
            null
        );

        final SanitizedPayload turn1Payload = LlmSanitizerHelper.sanitizeRequest(turn1Req);
        final LlmRequest turn1Sanitized = LlmSanitizerHelper.toSanitizedRequest(turn1Req, turn1Payload);

        assertEquals(
            "Open https://demo:[MASKED_URL_PASSWORD_1]@staging.example.com/demo",
            turn1Sanitized.userMessage()
        );

        // LLM responds with navigate(username, password="[MASKED_URL_PASSWORD_1]") and mentions token in content/thinking:
        // ToolCall arguments must unmask locally for execution, while content & thinking must stay masked.
        final ObjectNode navArgs = mapper.createObjectNode();
        navArgs.put("url", "https://staging.example.com/demo");
        navArgs.put("username", "demo");
        navArgs.put("password", "[MASKED_URL_PASSWORD_1]");
        final LlmResponse turn1Resp = new LlmResponse(
            "Navigating with [MASKED_URL_PASSWORD_1]",
            null,
            "mock-model",
            List.of(new ToolCall("c1", "navigate", navArgs)),
            "Thought using [MASKED_URL_PASSWORD_1]"
        );
        final LlmResponse turn1Unmasked = LlmSanitizerHelper.unmaskResponse(turn1Resp, turn1Payload.maskToVariableMap());
        final ToolCall executedNavCall = turn1Unmasked.toolCalls().get(0);
        assertEquals("demo", executedNavCall.arguments().path("password").asText());
        assertEquals("Navigating with [MASKED_URL_PASSWORD_1]", turn1Unmasked.content());
        assertEquals("Thought using [MASKED_URL_PASSWORD_1]", turn1Unmasked.thinking());

        // Turn 2: conversation now holds unmasked assistant ToolCall + tool result + new USER message
        final ObjectNode fillArgs = mapper.createObjectNode();
        fillArgs.put("selector", "#pass");
        fillArgs.put("text", "demo");
        final LlmRequest turn2Req = new LlmRequest(
            List.of(
                ChatMessage.system("sys demo"),
                turn1User,
                ChatMessage.assistant("Navigating", List.of(executedNavCall, new ToolCall("c2", "fill", fillArgs))),
                ChatMessage.tool("c1", "navigate", "{\"status\":\"SUCCESS\",\"url\":\"https://staging.example.com/demo\"}"),
                ChatMessage.user("Continue verification on demo page")
            ),
            List.of(),
            List.of(),
            ResponseSchema.TEXT,
            0.0,
            30,
            null
        );

        final SanitizedPayload turn2Payload = LlmSanitizerHelper.sanitizeRequest(turn2Req);
        final LlmRequest turn2Sanitized = LlmSanitizerHelper.toSanitizedRequest(turn2Req, turn2Payload);

        // System prompt, username, URL path, and follow-up text containing "demo" must NOT be corrupted
        assertEquals("sys demo", turn2Sanitized.messages().get(0).content());
        assertEquals(
            "Open https://demo:[MASKED_URL_PASSWORD_1]@staging.example.com/demo",
            turn2Sanitized.messages().get(1).content()
        );
        // navigate.password and fill.text must stay masked on Turn 2 while navigate.username stays "demo"
        assertEquals("demo", turn2Sanitized.messages().get(2).toolCalls().get(0).arguments().path("username").asText());
        assertEquals(
            "[MASKED_URL_PASSWORD_1]",
            turn2Sanitized.messages().get(2).toolCalls().get(0).arguments().path("password").asText()
        );
        assertEquals(
            "[MASKED_URL_PASSWORD_1]",
            turn2Sanitized.messages().get(2).toolCalls().get(1).arguments().path("text").asText()
        );
        assertEquals("Continue verification on demo page", turn2Sanitized.messages().get(4).content());
        assertEquals("demo", turn2Payload.maskToVariableMap().get("[MASKED_URL_PASSWORD_1]"));
    }

    @Test
    public void testRedactUrlCredentialsInAttachmentsAndFalsePositiveGuards()
    {
        // False-positive guards: ports with @ in path, IPv6 literals, mailto, already-masked, and placeholders
        assertEquals(
            "http://localhost:8080/api/users/me@example.com",
            LlmSanitizerHelper.redactUrlCredentials("http://localhost:8080/api/users/me@example.com")
        );
        assertEquals(
            "http://[::1]:8080/api/me@example.com",
            LlmSanitizerHelper.redactUrlCredentials("http://[::1]:8080/api/me@example.com")
        );
        assertEquals(
            "mailto:user:pass@example.com",
            LlmSanitizerHelper.redactUrlCredentials("mailto:user:pass@example.com")
        );
        assertEquals(
            "https://user:[MASKED_VAR_neodymium.basicauth.password]@host.com",
            LlmSanitizerHelper.redactUrlCredentials("https://user:[MASKED_VAR_neodymium.basicauth.password]@host.com")
        );
        assertEquals(
            "https://user:${neodymium.basicauth.password}@host.com",
            LlmSanitizerHelper.redactUrlCredentials("https://user:${neodymium.basicauth.password}@host.com")
        );

        // Composite bypass attempts containing ${ or [MASKED_ with raw secret text must still be redacted
        assertEquals(
            "https://user:[REDACTED]@host.com",
            LlmSanitizerHelper.redactUrlCredentials("https://user:myPass${123@host.com")
        );
        assertEquals(
            "https://user:[REDACTED]@host.com",
            LlmSanitizerHelper.redactUrlCredentials("https://user:[MASKED_VAR_a]RawSecret[MASKED_VAR_b]@host.com")
        );

        // Public maskJsonOrTextContent must redact inline URL credentials even when sensitiveMap is empty
        final String jsonWithUrlCred = "{\"url\":\"https://apiUser:RawJsonPass@api.example.com/v1\"}";
        assertEquals(
            "{\"url\":\"https://apiUser:[REDACTED]@api.example.com/v1\"}",
            LlmSanitizerHelper.maskJsonOrTextContent(jsonWithUrlCred, Map.of())
        );

        // Text attachments must be redacted even when SessionData has zero sensitive variables
        final SessionData emptySession = new SessionData();
        ExecutionContext.setActiveContext(new ExecutionContext(emptySession));

        final String rawLog = "Request failed for https://svcUser:TopSecretLogPass@internal.example.com/api";
        final String encoded = Base64.getEncoder().encodeToString(rawLog.getBytes(StandardCharsets.UTF_8));
        final SutAttachment att = new SutAttachment("text/plain", "console.log", encoded);

        final LlmRequest request = new LlmRequest("sys", "Inspect log", List.of(att), null, 0.0, 30);
        final SanitizedPayload payload = LlmSanitizerHelper.sanitizeRequest(request);
        final LlmRequest sanitized = LlmSanitizerHelper.toSanitizedRequest(request, payload);

        final String decoded = new String(
            Base64.getDecoder().decode(sanitized.attachments().get(0).base64Data()),
            StandardCharsets.UTF_8
        );
        assertEquals("Request failed for https://svcUser:[REDACTED]@internal.example.com/api", decoded);
    }

    @Test
    public void testMultiTurnUrlPasswordIndicesStayMonotonicAndHandleEmbeddedSecretsAndMaskedUsernames()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("secretUser", "hiddenAdmin", true);
        sessionData.putDynamic("partSecret", "CorePart", true);
        ExecutionContext.setActiveContext(new ExecutionContext(sessionData));

        // 1. Chronological multi-turn token stability + masked username + boundary-delimited secret in URL password
        final ChatMessage turn1User = ChatMessage.user("Open https://hiddenAdmin:passA@first.example.com");
        final ChatMessage turn2User = ChatMessage.user("Then open https://user2:pre-CorePart-Post@second.example.com and literal preCorePartPost");
        final LlmRequest multiTurnReq = new LlmRequest(
            List.of(
                ChatMessage.system("sys"),
                turn1User,
                ChatMessage.assistant("Opening [MASKED_URL_PASSWORD_1]"),
                turn2User
            ),
            List.of(),
            List.of(),
            ResponseSchema.TEXT,
            0.0,
            30,
            null
        );

        final SanitizedPayload payload = LlmSanitizerHelper.sanitizeRequest(multiTurnReq);
        final LlmRequest sanitized = LlmSanitizerHelper.toSanitizedRequest(multiTurnReq, payload);

        // Turn 1 keeps [MASKED_URL_PASSWORD_1] even when username is already [MASKED_VAR_secretUser]
        assertEquals(
            "Open https://[MASKED_VAR_secretUser]:[MASKED_URL_PASSWORD_1]@first.example.com",
            sanitized.messages().get(1).content()
        );
        // Turn 2 gets [MASKED_URL_PASSWORD_2] (never steals index 1 from Turn 1) and redacts concatenated CorePart
        assertEquals(
            "Then open https://user2:[MASKED_URL_PASSWORD_2]@second.example.com and literal pre[REDACTED]Post",
            sanitized.userMessage()
        );
        assertEquals("passA", payload.maskToVariableMap().get("[MASKED_URL_PASSWORD_1]"));

        // 2. Unmasking [MASKED_URL_PASSWORD_2] must also expand the embedded [MASKED_VAR_partSecret] -> ${partSecret}
        final ObjectMapper mapper = new ObjectMapper();
        final ObjectNode navArgs = mapper.createObjectNode();
        navArgs.put("url", "https://second.example.com");
        navArgs.put("username", "user2");
        navArgs.put("password", "[MASKED_URL_PASSWORD_2]");
        final LlmResponse resp = new LlmResponse(
            "Navigating",
            null,
            "mock-model",
            List.of(new ToolCall("c-embed", "navigate", navArgs)),
            null
        );
        final LlmResponse unmasked = LlmSanitizerHelper.unmaskResponse(resp, payload.maskToVariableMap());
        assertEquals("pre-${partSecret}-Post", unmasked.toolCalls().get(0).arguments().path("password").asText());

        // 3. Null ExecutionContext + null userMessage must still redact URL credentials in text attachments
        ExecutionContext.setActiveContext(null);
        final String attRaw = "Error calling https://noCtxUser:NoCtxSecret@host.example.com";
        final String attB64 = Base64.getEncoder().encodeToString(attRaw.getBytes(StandardCharsets.UTF_8));
        final LlmRequest noUserReq = new LlmRequest(
            "sys",
            null,
            List.of(new SutAttachment("text/plain", "err.log", attB64)),
            null,
            0.0,
            30
        );
        final SanitizedPayload noCtxPayload = LlmSanitizerHelper.sanitizeRequest(noUserReq);
        final LlmRequest noCtxSanitized = LlmSanitizerHelper.toSanitizedRequest(noUserReq, noCtxPayload);
        final String attDecoded = new String(
            Base64.getDecoder().decode(noCtxSanitized.attachments().get(0).base64Data()),
            StandardCharsets.UTF_8
        );
        assertEquals("Error calling https://noCtxUser:[REDACTED]@host.example.com", attDecoded);
    }

    @Test
    public void testStepScopedRequestRedactsUnreferencedSecretsAndPreservesNumericSubstrings()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("refSecret", "RefPass-555!", true);
        sessionData.putDynamic("unrefSecret", "UnrefSecret-999!", true);
        sessionData.putDynamic("secret.pin", "9017", true);

        final PlaybookStep step = new PlaybookStep("Enter ${refSecret} and verify order 82901749");
        final ExecutionContext ctx = new ExecutionContext(sessionData);
        ctx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
        ExecutionContext.setActiveContext(ctx);
        try
        {
            final String attB64 = Base64.getEncoder().encodeToString(
                "Attachment UnrefSecret-999! and RefPass-555!".getBytes(StandardCharsets.UTF_8));
            final LlmRequest request = new LlmRequest(
                List.of(
                    ChatMessage.system("sys"),
                    new ChatMessage(ChatMessage.Role.TOOL, "{\"val\":\"UnrefSecret-999!\",\"pin\":\"9017\",\"order\":\"82901749\"}", null, "tc-1", "query_dom", null),
                    ChatMessage.user("Step instruction uses RefPass-555!\n\n### Current Page State & Interactive Elements:\n<input value='UnrefSecret-999!'/>")
                ),
                List.of(),
                List.of(new SutAttachment("text/plain", "trace.txt", attB64)),
                ResponseSchema.TEXT,
                0.0,
                30,
                null
            );

            final SanitizedPayload payload = LlmSanitizerHelper.sanitizeRequest(request);
            final LlmRequest wireReq = LlmSanitizerHelper.toSanitizedRequest(request, payload);

            final String toolMsg = wireReq.messages().get(1).content();
            assertFalse(toolMsg.contains("UnrefSecret-999!"));
            assertTrue(toolMsg.contains("[REDACTED]"));
            assertTrue(toolMsg.contains("82901749"), "Numeric secret 9017 must not corrupt 82901749");
            assertTrue(toolMsg.contains("[REDACTED]") && !toolMsg.contains("[MASKED_VAR_secret.pin]"));

            final String userMsg = wireReq.userMessage();
            assertTrue(userMsg.contains("[MASKED_VAR_refSecret]"));
            assertTrue(userMsg.contains("[REDACTED]"));
            assertFalse(userMsg.contains("UnrefSecret-999!"));

            final String attDecoded = new String(
                Base64.getDecoder().decode(wireReq.attachments().get(0).base64Data()), StandardCharsets.UTF_8);
            assertEquals("Attachment [REDACTED] and [MASKED_VAR_refSecret]", attDecoded);

            final Set<String> reversibleKeys = LlmSanitizerHelper.resolveStepReversibleSensitiveKeys(ctx);
            assertNotNull(reversibleKeys);
            assertTrue(reversibleKeys.contains("refSecret"));
            assertFalse(reversibleKeys.contains("unrefSecret"));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testOutboundRedactsUrlEncodedEscapedAndAppendedNonTrivialSecretsWhilePreservingShortNumericSubstrings()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("apiPass", "SecretPass123", true);
        sessionData.putDynamic("unrefPass", "OtherSecret456!", true);
        sessionData.putDynamic("shortPin", "9017", true);

        final PlaybookStep step = new PlaybookStep("Enter ${apiPass} and verify order 82901749");
        final ExecutionContext ctx = new ExecutionContext(sessionData);
        ctx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
        ExecutionContext.setActiveContext(ctx);
        try
        {
            final String domSnippet = String.join(
                "\n",
                "Auth header: Bearer%20SecretPass123 and ?token%3DSecretPass123",
                "<input value=\"oldSecretPass123\"/>",
                "Escaped \\nSecretPass123 and \\u003dOtherSecret456!",
                "Encoded pin ?pin%3D9017 and unrelated order 82901749"
            );
            final LlmRequest request = new LlmRequest(
                "sys",
                "Enter SecretPass123\n\n### Current Page State & Interactive Elements:\n" + domSnippet,
                List.of(),
                null,
                0.0,
                30
            );

            final SanitizedPayload payload = LlmSanitizerHelper.sanitizeRequest(request);
            final LlmRequest wireReq = LlmSanitizerHelper.toSanitizedRequest(request, payload);
            final String out = wireReq.userMessage();

            assertFalse(out.contains("SecretPass123"), "Referenced non-trivial secret must never leak via encoding or concatenation");
            assertFalse(out.contains("OtherSecret456!"), "Unreferenced non-trivial secret must never leak");
            assertTrue(out.contains("[MASKED_VAR_apiPass]"), "Properly delimited prompt reference must remain reversible");
            assertTrue(out.contains("Bearer%20[REDACTED]"));
            assertTrue(out.contains("?token%3D[REDACTED]"));
            assertTrue(out.contains("<input value=\"old[REDACTED]\"/>"));
            assertTrue(out.contains("\\n[REDACTED]"));
            assertTrue(out.contains("\\u003d[REDACTED]"));
            assertTrue(out.contains("?pin%3D[REDACTED]"), "Percent-encoded short numeric secret must be redacted");
            assertTrue(out.contains("82901749"), "Short 4-digit PIN must not corrupt unrelated order numbers");
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testMultiTurnCurrentPageHeaderDoesNotPromoteUnreferencedSecretToAllowlist()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("refSecret", "RefPass-555!", true);
        sessionData.putDynamic("unrefSecret", "UnrefSecret-999!", true);
        sessionData.putDynamic("secret.pin", "9017", true);

        final PlaybookStep step = new PlaybookStep("Enter ${refSecret}");
        final ExecutionContext ctx = new ExecutionContext(sessionData);
        ctx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
        ExecutionContext.setActiveContext(ctx);
        try
        {
            final LlmRequest request = new LlmRequest(
                List.of(
                    ChatMessage.system("sys"),
                    ChatMessage.user("Enter RefPass-555!"),
                    ChatMessage.assistant("Entered"),
                    ChatMessage.user("### Current Page:\nURL: https://u:DomPass99@shop.example/?pin=9017\nTitle: Order 9017 UnrefSecret-999!")
                ),
                List.of(),
                null,
                ResponseSchema.TEXT,
                0.0,
                30,
                null
            );

            final SanitizedPayload payload = LlmSanitizerHelper.sanitizeRequest(request);
            final LlmRequest wireReq = LlmSanitizerHelper.toSanitizedRequest(request, payload);

            final String latestMsg = wireReq.userMessage();
            assertFalse(latestMsg.contains("DomPass99"));
            assertFalse(latestMsg.contains("9017"));
            assertFalse(latestMsg.contains("UnrefSecret-999!"));
            assertFalse(latestMsg.contains("[MASKED_VAR_secret.pin]"));
            assertFalse(latestMsg.contains("[MASKED_VAR_unrefSecret]"));
            assertFalse(latestMsg.contains("[MASKED_URL_PASSWORD_"));
            assertTrue(latestMsg.contains("https://u:[REDACTED]@shop.example/?pin=[REDACTED]"));
            assertTrue(latestMsg.contains("Title: Order [REDACTED] [REDACTED]"));

            assertTrue(wireReq.messages().get(1).content().contains("[MASKED_VAR_refSecret]"));
            assertFalse(payload.maskToVariableMap().containsKey("[MASKED_VAR_secret.pin]"));
            assertFalse(payload.maskToVariableMap().containsKey("[MASKED_VAR_unrefSecret]"));
            assertFalse(payload.maskToVariableMap().containsValue("DomPass99"));
            assertEquals("${refSecret}", payload.maskToVariableMap().get("[MASKED_VAR_refSecret]"));

            final Set<String> reversibleKeys = LlmSanitizerHelper.resolveStepReversibleSensitiveKeys(ctx);
            assertEquals(Set.of("refSecret"), reversibleKeys);
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testOutboundMaskingPreservesKnownPlaceholdersMatchingSecretValueWhileRedactingUnknownDomPlaceholders()
    {
        final ObjectMapper mapper = new ObjectMapper();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.password", "password", true);
        sessionData.putDynamic("demo.token", "token", true);
        sessionData.putDynamic("api.token", "RealToken!99", true);

        final PlaybookStep step = new PlaybookStep("Login with ${user.password} and header ${api.token}");
        final ExecutionContext ctx = new ExecutionContext(sessionData);
        ctx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
        ExecutionContext.setActiveContext(ctx);
        try
        {
            final ObjectNode tcArgs = mapper.createObjectNode()
                .put("password", "${user.password}")
                .put("token", "${api.token}");
            final ToolCall tc = new ToolCall("tc-auth", "fill_form", tcArgs);

            final String latestUserMsg = "### Test Instruction:\n"
                + "Login with ${user.password} and header ${api.token}\n"
                + "(Sensitive step parameter(s): ${user.password}, ${api.token})\n"
                + "Raw password should mask here.\n\n"
                + "### Current Page State & Interactive Elements:\n"
                + "<div>Untrusted ${RealToken!99} and ${SecretPass123}</div>";

            final LlmRequest request = new LlmRequest(
                List.of(
                    ChatMessage.system("sys"),
                    ChatMessage.user("Login with ${user.password} and ${api.token}"),
                    ChatMessage.assistant("Submitting credentials", List.of(tc)),
                    ChatMessage.user(latestUserMsg)
                ),
                List.of(),
                null,
                ResponseSchema.TEXT,
                0.0,
                30,
                null
            );

            final SanitizedPayload payload = LlmSanitizerHelper.sanitizeRequest(request);
            final LlmRequest wireReq = LlmSanitizerHelper.toSanitizedRequest(request, payload);
            final String out = wireReq.userMessage();

            assertTrue(out.contains("Login with ${user.password} and header ${api.token}"),
                "Known step placeholders must not be corrupted even when secret value equals key segment");
            assertTrue(out.contains("(Sensitive step parameter(s): ${user.password}, ${api.token})"));
            assertTrue(out.contains("Raw [MASKED_VAR_user.password] should mask here."),
                "Standalone literal secret outside ${...} must still be masked");
            assertFalse(out.contains("${user.[MASKED_VAR_"),
                "Placeholder ${user.password} must never become ${user.[MASKED_VAR_...]}");
            assertFalse(out.contains("${api.[REDACTED]}"),
                "Placeholder ${api.token} must never become ${api.[REDACTED]}");

            final JsonNode assistantToolArgs = wireReq.messages().get(2).toolCalls().get(0).arguments();
            assertEquals("${user.password}", assistantToolArgs.path("password").asText(),
                "Multi-turn assistant tool call placeholder ${user.password} must stay intact");
            assertEquals("${api.token}", assistantToolArgs.path("token").asText(),
                "Multi-turn assistant tool call placeholder ${api.token} must stay intact");

            assertFalse(out.contains("RealToken!99"),
                "Unknown ${RealToken!99} literal in untrusted DOM must not bypass masking");
            assertTrue(out.contains("${[MASKED_VAR_api.token]}"),
                "Known referenced secret inside untrusted unknown ${...} span must still be masked");

            final String displayMasked = LlmSanitizerHelper.maskSensitiveForDisplay(
                "Using ${user.password} with raw password", sessionData);
            assertEquals("Using ${user.password} with raw [MASKED_VAR_user.password]", displayMasked);
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testStoredSensitiveVariableNotReversibleInUntrustedDomOnUnrelatedLaterStep()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putStored("savedPin", "9017", true);

        final PlaybookStep unrelatedStep = new PlaybookStep("Inspect summary page");
        final ExecutionContext unrelatedCtx = new ExecutionContext(sessionData);
        unrelatedCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, unrelatedStep);
        ExecutionContext.setActiveContext(unrelatedCtx);
        try
        {
            final LlmRequest request = new LlmRequest(
                "sys",
                "Inspect summary page\n\n### Current Page State & Interactive Elements:\n<span>Code 9017</span>",
                List.of(),
                null,
                0.0,
                30
            );
            final SanitizedPayload payload = LlmSanitizerHelper.sanitizeRequest(request);
            final LlmRequest wireReq = LlmSanitizerHelper.toSanitizedRequest(request, payload);

            assertEquals(
                "Inspect summary page\n\n### Current Page State & Interactive Elements:\n<span>Code [REDACTED]</span>",
                wireReq.userMessage(),
                "Unreferenced stored secret on unrelated step must redact one-way to [REDACTED] in untrusted DOM"
            );
            assertFalse(payload.maskToVariableMap().containsKey("[MASKED_VAR_savedPin]"),
                "Unreferenced stored secret must not enter reverse map on unrelated step");
            assertTrue(LlmSanitizerHelper.resolveStepReversibleSensitiveKeys(unrelatedCtx).isEmpty());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }

        final PlaybookStep namedStep = new PlaybookStep("Verify savedPin in summary");
        final ExecutionContext namedCtx = new ExecutionContext(sessionData);
        namedCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, namedStep);
        ExecutionContext.setActiveContext(namedCtx);
        try
        {
            assertEquals(Set.of("savedPin"), LlmSanitizerHelper.resolveStepReversibleSensitiveKeys(namedCtx));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testAuxiliaryJudgeAssertionAndLinterSchemasNeverPromoteDomOrPromptSecrets()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("refSecret", "RefPass-555!", true);
        sessionData.putDynamic("unrefSecret", "UnrefSecret-999!", true);

        final PlaybookStep step = new PlaybookStep("Enter ${refSecret}");
        final ExecutionContext ctx = new ExecutionContext(sessionData);
        ctx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
        ExecutionContext.setActiveContext(ctx);
        try
        {
            for (final ResponseSchema schema : List.of(ResponseSchema.JUDGE, ResponseSchema.ASSERTION, ResponseSchema.LINTER))
            {
                final String userMsg = "## Execution Instruction\nEnter RefPass-555!\n\n"
                    + "## Proposed Action\nValue: UnrefSecret-999!\n\n"
                    + "## Live SUT Probe Telemetry (Turn 1 of 2)\nCandidate 1: text=\"UnrefSecret-999!\"\n\n"
                    + "## Current DOM Context\n<input value=\"UnrefSecret-999!\"/>";
                final LlmRequest req = new LlmRequest(
                    List.of(ChatMessage.system("sys"), ChatMessage.user(userMsg)),
                    List.of(),
                    null,
                    schema,
                    0.0,
                    30,
                    null
                );

                final SanitizedPayload payload = LlmSanitizerHelper.sanitizeRequest(req);
                final LlmRequest wireReq = LlmSanitizerHelper.toSanitizedRequest(req, payload);
                final String wireMsg = wireReq.userMessage();

                assertFalse(wireMsg.contains("UnrefSecret-999!"), schema + " must redact unreferenced secret");
                assertFalse(wireMsg.contains("[MASKED_VAR_unrefSecret]"), schema + " must not leak unreferenced var name");
                assertTrue(wireMsg.contains("[REDACTED]"));
                assertTrue(wireMsg.contains("[MASKED_VAR_refSecret]"));
                assertFalse(payload.maskToVariableMap().containsKey("[MASKED_VAR_unrefSecret]"));
                assertNull(ctx.getTransientData().get(ExecutionContext.KEY_PROMPT_MASKED_SENSITIVE_VARS),
                    schema + " must never populate KEY_PROMPT_MASKED_SENSITIVE_VARS");
                assertEquals(Set.of("refSecret"), LlmSanitizerHelper.resolveStepReversibleSensitiveKeys(ctx));
            }
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testToolResultHelpersWithKnownPlaceholderKeysPreserveNonSensitiveKeyCollidingPlaceholder()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.password", "password", true);
        sessionData.putDynamic("login.passwordHint", "Use your passphrase", false);

        final PlaybookStep step = new PlaybookStep("Enter ${user.password} using ${login.passwordHint}");
        final Set<String> knownKeys = LlmSanitizerHelper.collectKnownPlaceholderKeys(sessionData, step);

        final String maskedJson = LlmSanitizerHelper.maskJsonOrTextContent(
            "{\"error\":\"Valid variable(s): ${login.passwordHint}, ${user.password}; raw password\"}",
            sessionData.getRawSensitiveData(),
            Set.of("user.password"),
            knownKeys
        );
        assertEquals(
            "{\"error\":\"Valid variable(s): ${login.passwordHint}, ${user.password}; raw [MASKED_VAR_user.password]\"}",
            maskedJson
        );

        final String maskedAlert = LlmSanitizerHelper.maskSensitiveValues(
            "Alert ${login.passwordHint} raw password",
            sessionData.getRawSensitiveData(),
            Set.of("user.password"),
            null,
            knownKeys
        );
        assertEquals("Alert ${login.passwordHint} raw [MASKED_VAR_user.password]", maskedAlert);
    }

    @Test
    public void testOutboundMaskingRedactsBraceContainingSecretsInsideUnknownPlaceholderSpans()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("api.secret", "Pass}1234", true);
        sessionData.putDynamic("user.password", "password", true);
        sessionData.putDynamic("login.passwordHint", "Use your passphrase", false);

        final PlaybookStep step = new PlaybookStep("Enter ${user.password} with ${login.passwordHint}");
        final ExecutionContext ctx = new ExecutionContext(sessionData);
        ctx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
        ExecutionContext.setActiveContext(ctx);
        try
        {
            final String dom = "### Current Page State & Interactive Elements:\n"
                + "<script>const a='${a Pass}1234', b='${Pass}1234', c='${oldPass}1234';</script>\n"
                + "<span>Known: ${user.password} / ${login.passwordHint}</span>";
            final LlmRequest req = new LlmRequest(
                List.of(ChatMessage.system("sys"), ChatMessage.user(dom)),
                List.of(),
                null,
                ResponseSchema.TEXT,
                0.0,
                30,
                null
            );

            final SanitizedPayload payload = LlmSanitizerHelper.sanitizeRequest(req);
            final LlmRequest wireReq = LlmSanitizerHelper.toSanitizedRequest(req, payload);
            final String out = wireReq.userMessage();

            assertFalse(out.contains("Pass}1234"),
                "Secret containing '}' after an unclosed '${' must never leak in plaintext");
            assertTrue(out.contains("const a='${a [REDACTED]', b='${[REDACTED]', c='${old[REDACTED]';"),
                "All unknown '${...}' spans splitting a '}'-containing secret must redact cleanly");
            assertTrue(out.contains("Known: ${user.password} / ${login.passwordHint}"),
                "Known placeholders must remain preserved verbatim");
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }
}

