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
package org.neodymium.ai.integration.mock;

import static com.codeborne.selenide.Condition.text;
import static com.codeborne.selenide.Selenide.$;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.neodymium.ai.client.LlmCapability;
import org.neodymium.ai.client.LlmProvider;
import org.neodymium.ai.client.LlmRequest;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.MockLlmProvider;
import org.neodymium.ai.client.TokenUsage;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.junit.AiMode;
import org.neodymium.ai.junit.AiPlaybook;
import org.neodymium.ai.junit.NeodymiumAiTest;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.testing.BaseAiTest;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.common.browser.Browser;
import org.neodymium.util.Neodymium;

/**
 * End-to-end mock integration test reproducing GitHub issue #487 and GitLab #225 sentinel safety
 * across recording and strict replay.
 * Verifies that step-scoped sanitization ({@code DefaultActionSanitizer}) parameterizes the referenced
 * search variable cleanly without corrupting {@code .products table}, {@code "Editable"}, {@code "82901749"},
 * or {@code "82743000"} against unrelated session variables or secrets, and verifies that sentinel-free
 * prompts plus {@code ToolCallPlaceholderGuard} reject literal {@code [SENSITIVE_VALUE]} while persisting
 * valid Basic Auth placeholders across record and strict replay.
 *
 * @author AI-generated: GPT-5.4
 * @author Xceptance GmbH 2026
 */
@Browser("Chrome_headless")
@Tag("AuraIntegration")
@NeodymiumAiTest
@AiPlaybook(value = "programmatic", recordingFileName = "issue487_scoping_playbook")
public class ActionSanitizerScopingMockTest extends BaseAiTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String BASIC_AUTH_USER = "neodymium";
    private static final String BASIC_AUTH_PASS = "BasicAuthSecret42!";

    private static final String FIXTURE_HTML = """
        <!DOCTYPE html>
        <html lang="en">
        <head>
            <meta charset="UTF-8">
            <title>Issue 487 Scoping Test</title>
        </head>
        <body>
            <input id="search" type="text" placeholder="Search products">
            <button id="apply-btn" type="button"
                onclick="document.getElementById('search-echo').innerText = document.getElementById('search').value;">
                Apply
            </button>
            <div class="products">
                <table>
                    <tbody>
                        <tr>
                            <td id="search-echo">initial</td>
                            <td id="state-cell">Editable</td>
                            <td id="order-id">82901749</td>
                            <td id="code-id">82743000</td>
                        </tr>
                    </tbody>
                </table>
            </div>
        </body>
        </html>
        """;

    private static HttpServer fixtureServer;
    private static int fixturePort;

    /**
     * Starts a loopback HTTP server hosting the issue #487 HTML fixture, cart fixture, and Basic Auth fixture.
     *
     * @throws IOException if the fixture server cannot bind to localhost
     */
    @BeforeAll
    public static synchronized void startFixtureServer() throws IOException
    {
        if (fixtureServer == null)
        {
            final byte[] bodyBytes = FIXTURE_HTML.getBytes(StandardCharsets.UTF_8);
            fixtureServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            fixtureServer.createContext("/issue487", exchange ->
            {
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                exchange.sendResponseHeaders(200, bodyBytes.length);
                try (final OutputStream out = exchange.getResponseBody())
                {
                    out.write(bodyBytes);
                }
            });
            final byte[] cartBytes = """
                <!DOCTYPE html>
                <html lang="en">
                <head><meta charset="UTF-8"><title>Cart Fixture</title></head>
                <body>
                    <ul class="cart">
                        <li class="cart-item">Running Shoes</li>
                        <li class="cart-item">Leather Jacket</li>
                    </ul>
                </body>
                </html>
                """.getBytes(StandardCharsets.UTF_8);
            fixtureServer.createContext("/cart", exchange ->
            {
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                exchange.sendResponseHeaders(200, cartBytes.length);
                try (final OutputStream out = exchange.getResponseBody())
                {
                    out.write(cartBytes);
                }
            });
            final String expectedHeader = "Basic " + Base64.getEncoder()
                .encodeToString((BASIC_AUTH_USER + ":" + BASIC_AUTH_PASS).getBytes(StandardCharsets.UTF_8));
            final byte[] authHtml = """
                <!DOCTYPE html>
                <html lang="en">
                <head><meta charset="UTF-8"><title>Basic Auth Fixture</title></head>
                <body>
                    <h1>Basic Auth Success</h1>
                    <div id="auth-user">neodymium</div>
                </body>
                </html>
                """.getBytes(StandardCharsets.UTF_8);
            fixtureServer.createContext("/basic-auth", exchange ->
            {
                final String auth = exchange.getRequestHeaders().getFirst("Authorization");
                if (expectedHeader.equals(auth))
                {
                    exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                    exchange.sendResponseHeaders(200, authHtml.length);
                    try (final OutputStream out = exchange.getResponseBody())
                    {
                        out.write(authHtml);
                    }
                }
                else
                {
                    exchange.getResponseHeaders().set("WWW-Authenticate", "Basic realm=\"TestRealm\"");
                    exchange.sendResponseHeaders(401, -1);
                }
            });
            fixtureServer.start();
            fixturePort = fixtureServer.getAddress().getPort();
        }
    }

    /**
     * Stops the loopback HTTP fixture server.
     */
    @AfterAll
    public static synchronized void stopFixtureServer()
    {
        if (fixtureServer != null)
        {
            fixtureServer.stop(0);
            fixtureServer = null;
        }
    }

    /**
     * Exercises recording with {@code searchTerm="table"} and strict replay with {@code searchTerm="chair"},
     * confirming only intended occurrences become {@code ${searchTerm}} while CSS tags, text substrings,
     * and numeric IDs remain concrete literals.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT})
    public void testRecordAndReplayWithDifferentDatasetPreservesTableAndLiteralTokens(final AiSession session) throws Exception
    {
        final String pageUrl = String.format("http://127.0.0.1:%d/issue487", fixturePort);
        final boolean isReplay = session.getExecutionMode() == ExecutionMode.REPLAY_STRICT;
        final String expectedSearchTerm = isReplay ? "chair" : "table";

        session.data().putDynamic("issue487.url", pageUrl, false);
        session.data().putDynamic("searchTerm", expectedSearchTerm, false);
        session.data().putDynamic("secret.pin", "9017", true);
        session.data().putDynamic("random", "3000", false);

        if (!isReplay)
        {
            final MockLlmProvider mock = (MockLlmProvider) session.getLlmRegistry().getProvider(LlmCapability.TEXT_ONLY);
            mock.clearResponses();

            // Step 1: Open fixture
            mock.addResponse(new LlmResponse("""
                {
                  "actions": [
                    {
                      "action": "NAVIGATE",
                      "target": "",
                      "value": "%s",
                      "reasoning": "Navigate to issue 487 test fixture"
                    }
                  ]
                }
                """.formatted(pageUrl), null, "mock"));

            // Step 2: Enter "${searchTerm}" -> LLM returns literal "table"; sanitizer must parameterize it
            mock.addResponse(new LlmResponse("""
                {
                  "actions": [
                    {
                      "action": "TYPE",
                      "locator": "#search",
                      "value": "table",
                      "reasoning": "Enter search term"
                    }
                  ]
                }
                """, null, "mock"));

            // Step 3: Click #apply-btn
            mock.addResponse(new LlmResponse("""
                {
                  "actions": [
                    {
                      "action": "CLICK",
                      "locator": "#apply-btn",
                      "value": "",
                      "reasoning": "Apply search filter"
                    }
                  ]
                }
                """, null, "mock"));

            // Step 4: Verify #search-echo shows "${searchTerm}"
            mock.addResponse(new LlmResponse("""
                {
                  "actions": [
                    {
                      "action": "ASSERT",
                      "target": ".products table #search-echo",
                      "value": "table",
                      "reasoning": "Verify echoed search term"
                    }
                  ]
                }
                """, null, "mock"));

            // Step 5: Verify .products table shows "Editable" (must NOT become .products ${searchTerm} or Edi${searchTerm})
            mock.addResponse(new LlmResponse("""
                {
                  "actions": [
                    {
                      "action": "ASSERT",
                      "target": ".products table #state-cell",
                      "value": "Editable",
                      "reasoning": "Verify cell state is Editable"
                    }
                  ]
                }
                """, null, "mock"));

            // Step 6: Verify order "82901749" and code "82743000" (must NOT embed ${secret.pin} or ${random})
            mock.addResponse(new LlmResponse("""
                {
                  "actions": [
                    {
                      "action": "ASSERT",
                      "target": ".products table #order-id",
                      "value": "82901749",
                      "reasoning": "Verify order number 82901749"
                    },
                    {
                      "action": "ASSERT",
                      "target": ".products table #code-id",
                      "value": "82743000",
                      "reasoning": "Verify code 82743000"
                    }
                  ]
                }
                """, null, "mock"));
        }

        session.execute("""
            data:
              - testId: issue487Data
            steps:
              - Open ${issue487.url} in the browser
              - 'Enter "${searchTerm}" into #search'
              - "Click #apply-btn"
              - 'Assert that .products table #search-echo shows "${searchTerm}"'
              - 'Assert that .products table shows "Editable"'
              - 'Assert that order "82901749" and code "82743000" stay literal'
            """);

        $("#search-echo").shouldHave(text(expectedSearchTerm));
        $("#state-cell").shouldHave(text("Editable"));
        $("#order-id").shouldHave(text("82901749"));
        $("#code-id").shouldHave(text("82743000"));

        flushRecording(session);

        final String browserProfile = Neodymium.getBrowserProfileName();
        final File recordingFile = getTestResourceFile("playbooks/integration/programmatic/issue487_scoping_playbook_" + browserProfile + ".json");
        Assertions.assertTrue(recordingFile.exists(), "Recorded playbook file should exist on disk: " + recordingFile.getPath());

        final String recordedJson = Files.readString(recordingFile.toPath(), StandardCharsets.UTF_8);
        Assertions.assertTrue(recordedJson.contains("${issue487.url}"), "Navigation URL should stay parameterized");
        Assertions.assertTrue(recordedJson.contains("\"${searchTerm}\""), "Search value should be parameterized");
        Assertions.assertTrue(recordedJson.contains("\".products table #state-cell\""),
            "CSS tag 'table' inside '.products table #state-cell' must remain literal");
        Assertions.assertTrue(recordedJson.contains("\"Editable\""),
            "Substring 'table' inside 'Editable' must remain literal");
        Assertions.assertTrue(recordedJson.contains("\"82901749\""),
            "Numeric secret substring '9017' must not corrupt '82901749'");
        Assertions.assertTrue(recordedJson.contains("\"82743000\""),
            "Unreferenced variable 'random=3000' must not corrupt '82743000'");
        Assertions.assertFalse(recordedJson.contains("${secret.pin}"), "Secret pin must not appear as partial placeholder");
        Assertions.assertFalse(recordedJson.contains("${random}"), "Unreferenced random variable must not appear");
        Assertions.assertFalse(recordedJson.contains("http://127.0.0.1:") || recordedJson.contains("http://localhost:"),
            "Recorded playbook must not hardcode local fixture URL");
    }

    /**
     * Verifies that when a single step uses {@code ${productName}} once in prose
     * ({@code Verify "${productName}" is listed in the cart}) and the LLM emits {@code assert_text} with
     * {@code selector: ".cart-item:has-text('${productName}')"} AND {@code expectedText: "${productName}"},
     * both occurrences remain parameterized in the recording so strict replay succeeds for a second dataset row.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook(value = "programmatic", recordingFileName = "issue487_same_var_cart_playbook")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT})
    public void testSameVariableSelectorAndAssertionPreservedAcrossRecordAndStrictReplay(final AiSession session) throws Exception
    {
        final String pageUrl = String.format("http://127.0.0.1:%d/cart", fixturePort);
        final boolean isReplay = session.getExecutionMode() == ExecutionMode.REPLAY_STRICT;
        final String product = isReplay ? "Leather Jacket" : "Running Shoes";

        session.data().putDynamic("cart.url", pageUrl, false);
        session.data().putDynamic("productName", product, false);

        if (!isReplay)
        {
            final MockLlmProvider mock = (MockLlmProvider) session.getLlmRegistry().getProvider(LlmCapability.TEXT_ONLY);
            mock.clearResponses();

            mock.addResponse(new LlmResponse("""
                {
                  "actions": [
                    {
                      "action": "NAVIGATE",
                      "target": "",
                      "value": "%s",
                      "reasoning": "Navigate to cart fixture"
                    }
                  ]
                }
                """.formatted(pageUrl), null, "mock"));

            mock.addResponse(new LlmResponse("""
                {
                  "actions": [
                    {
                      "action": "ASSERT_TEXT",
                      "locator": ".cart-item:has-text('${productName}')",
                      "value": "${productName}",
                      "reasoning": "Verify product row appears in cart"
                    }
                  ]
                }
                """, null, "mock"));
        }

        session.execute("""
            data:
              - testId: cartData
            steps:
              - Open ${cart.url} in the browser
              - 'Verify "${productName}" is listed in the cart'
            """);

        flushRecording(session);

        final String browserProfile = Neodymium.getBrowserProfileName();
        final File recordingFile = getTestResourceFile("playbooks/integration/programmatic/issue487_same_var_cart_playbook_" + browserProfile + ".json");
        Assertions.assertTrue(recordingFile.exists(), "Recorded cart playbook file should exist on disk");

        final String recordedJson = Files.readString(recordingFile.toPath(), StandardCharsets.UTF_8);
        final JsonNode stepsNode = MAPPER.readTree(recordedJson);
        Assertions.assertTrue(stepsNode.isArray() && stepsNode.size() == 2,
            "Recorded cart playbook should contain 2 steps");

        final JsonNode verifyStep = stepsNode.get(1);
        Assertions.assertFalse(verifyStep.path("instruction").asText().contains("Running Shoes"),
            "Recorded step instruction must not hardcode row-1 product name");
        Assertions.assertFalse(verifyStep.path("rawInstruction").asText().contains("Running Shoes"),
            "Recorded rawInstruction must not hardcode row-1 product name");

        final JsonNode recordedAction = verifyStep.path("actions").get(0);
        Assertions.assertEquals(".cart-item:has-text('${productName}')", recordedAction.path("target").asText(),
            "Recorded Action target must stay parameterized for dataset replay");
        Assertions.assertEquals("${productName}", recordedAction.path("value").asText(),
            "Recorded Action value must stay parameterized");
        Assertions.assertEquals(".cart-item:has-text('${productName}')", recordedAction.path("bestCandidateLocator").asText(),
            "Recorded Action bestCandidateLocator must stay parameterized");
        Assertions.assertFalse(recordedAction.path("description").asText().contains("Running Shoes"),
            "Recorded Action description must not hardcode row-1 product name");

        final JsonNode recordedArgs = verifyStep.path("toolCalls").get(0).path("arguments");
        Assertions.assertEquals(".cart-item:has-text('${productName}')", recordedArgs.path("selector").asText(),
            "Recorded toolCall selector must stay parameterized for dataset replay");
        Assertions.assertEquals(".cart-item:has-text('${productName}')", recordedArgs.path("locator").asText(),
            "Recorded toolCall locator must stay parameterized for dataset replay");
        Assertions.assertEquals(".cart-item:has-text('${productName}')", recordedArgs.path("target").asText(),
            "Recorded toolCall target must stay parameterized for dataset replay");
        Assertions.assertEquals("${productName}", recordedArgs.path("expectedText").asText(),
            "Recorded toolCall expectedText must stay parameterized");
        Assertions.assertEquals("${productName}", recordedArgs.path("value").asText(),
            "Recorded toolCall value must stay parameterized");
        Assertions.assertEquals("${productName}", recordedArgs.path("text").asText(),
            "Recorded toolCall text must stay parameterized");
    }

    /**
     * Verifies literal-fallback symmetry: when the LLM emits resolved literals
     * ({@code locator: ".cart-item:has-text('Running Shoes')"}, {@code value: "Running Shoes"}),
     * {@code DefaultActionSanitizer} parameterizes both exact quoted selector span and assertion value
     * so strict replay succeeds for a second dataset row.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook(value = "programmatic", recordingFileName = "issue487_same_var_cart_literal_playbook")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT})
    public void testSameVariableLiteralFallbackPreservedAcrossRecordAndStrictReplay(final AiSession session) throws Exception
    {
        final String pageUrl = String.format("http://127.0.0.1:%d/cart", fixturePort);
        final boolean isReplay = session.getExecutionMode() == ExecutionMode.REPLAY_STRICT;
        final String product = isReplay ? "Leather Jacket" : "Running Shoes";

        session.data().putDynamic("cart.url", pageUrl, false);
        session.data().putDynamic("productName", product, false);

        if (!isReplay)
        {
            final MockLlmProvider mock = (MockLlmProvider) session.getLlmRegistry().getProvider(LlmCapability.TEXT_ONLY);
            mock.clearResponses();

            mock.addResponse(new LlmResponse("""
                {
                  "actions": [
                    {
                      "action": "NAVIGATE",
                      "target": "",
                      "value": "%s",
                      "reasoning": "Navigate to cart fixture"
                    }
                  ]
                }
                """.formatted(pageUrl), null, "mock"));

            mock.addResponse(new LlmResponse("""
                {
                  "actions": [
                    {
                      "action": "ASSERT_TEXT",
                      "locator": ".cart-item:has-text('Running Shoes')",
                      "value": "Running Shoes",
                      "reasoning": "Verify product row appears in cart"
                    }
                  ]
                }
                """, null, "mock"));
        }

        session.execute("""
            data:
              - testId: cartLiteralData
            steps:
              - Open ${cart.url} in the browser
              - 'Verify "${productName}" is listed in the cart'
            """);

        flushRecording(session);

        final String browserProfile = Neodymium.getBrowserProfileName();
        final File recordingFile = getTestResourceFile("playbooks/integration/programmatic/issue487_same_var_cart_literal_playbook_" + browserProfile + ".json");
        Assertions.assertTrue(recordingFile.exists(), "Recorded cart literal playbook file should exist on disk");

        final String recordedJson = Files.readString(recordingFile.toPath(), StandardCharsets.UTF_8);
        final JsonNode stepsNode = MAPPER.readTree(recordedJson);
        Assertions.assertTrue(stepsNode.isArray() && stepsNode.size() == 2,
            "Recorded cart literal playbook should contain 2 steps");

        final JsonNode verifyStep = stepsNode.get(1);
        final JsonNode recordedAction = verifyStep.path("actions").get(0);
        Assertions.assertEquals(".cart-item:has-text('${productName}')", recordedAction.path("target").asText(),
            "Recorded Action target exact quoted span must be parameterized");
        Assertions.assertEquals("${productName}", recordedAction.path("value").asText());

        final JsonNode recordedArgs = verifyStep.path("toolCalls").get(0).path("arguments");
        Assertions.assertEquals(".cart-item:has-text('${productName}')", recordedArgs.path("selector").asText(),
            "Recorded toolCall selector exact quoted span must be parameterized");
        Assertions.assertEquals("${productName}", recordedArgs.path("expectedText").asText());
    }

    /**
     * Verifies gl-225 sentinel safety end-to-end: the LLM prompt never baits with literal {@code [SENSITIVE_VALUE]},
     * {@code ToolCallPlaceholderGuard} rejects a simulated literal {@code [SENSITIVE_VALUE]} password and accepts
     * the retry with {@code ${basicAuth.password}}, Basic Auth succeeds in Chrome, the recorded playbook persists
     * {@code ${basicAuth.password}} without secrets, and strict replay succeeds without LLM calls.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook(value = "programmatic", recordingFileName = "issue487_basic_auth_sentinel_playbook")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT})
    public void testBasicAuthSentinelBlockedInMockPromptAndPlaceholderPreservedAcrossRecordAndStrictReplay(final AiSession session) throws Exception
    {
        final String pageUrl = String.format("http://127.0.0.1:%d/basic-auth", fixturePort);
        final boolean isReplay = session.getExecutionMode() == ExecutionMode.REPLAY_STRICT;

        session.data().putDynamic("basicAuth.protectedUrl", pageUrl, false);
        session.data().putDynamic("basicAuth.user", BASIC_AUTH_USER, false);
        session.data().putDynamic("basicAuth.password", BASIC_AUTH_PASS, true);

        final List<LlmRequest> capturedRequests = new ArrayList<>();
        if (!isReplay)
        {
            final MockLlmProvider mock = (MockLlmProvider) session.getLlmRegistry().getProvider(LlmCapability.TEXT_ONLY);
            // Disable pre-flight linter so wrapping MockLlmProvider does not dequeue a test turn response
            session.data().putDynamic("neodymium.ai.linter.enabled", "false", false);
            mock.clearResponses();
            final LlmProvider recordingDelegate = new LlmProvider()
            {
                @Override
                public LlmResponse chat(final LlmRequest request) throws IOException
                {
                    final LlmResponse res = mock.chat(request);
                    if (mock.getLastRequest() != null)
                    {
                        capturedRequests.add(mock.getLastRequest());
                    }
                    return res;
                }

                @Override
                public Set<LlmCapability> getCapabilities()
                {
                    return mock.getCapabilities();
                }
            };
            session.getLlmRegistry().setDefaultProvider(recordingDelegate);
            session.getLlmRegistry().registerProvider(recordingDelegate);

            // Turn 1: Simulated sentinel hallucination must be blocked by ToolCallPlaceholderGuard
            final ObjectNode badNavArgs = MAPPER.createObjectNode()
                .put("url", pageUrl)
                .put("username", BASIC_AUTH_USER)
                .put("password", "[SENSITIVE_VALUE]");
            mock.addResponse(new LlmResponse("Attempt navigate with sentinel", new TokenUsage(10, 10, 20), "mock",
                List.of(new ToolCall("nav-bad", "navigate", badNavArgs))));

            // Turn 2: Retry with canonical placeholder succeeds and completes step
            final ObjectNode okNavArgs = MAPPER.createObjectNode()
                .put("url", "${basicAuth.protectedUrl}")
                .put("username", "${basicAuth.user}")
                .put("password", "${basicAuth.password}");
            mock.addResponse(new LlmResponse("Navigate with placeholders", new TokenUsage(10, 10, 20), "mock",
                List.of(
                    new ToolCall("nav-ok", "navigate", okNavArgs),
                    new ToolCall("done-1", "complete_step", MAPPER.createObjectNode().put("summary", "Authenticated")))));

            // Step 2: Verify heading
            mock.addResponse(new LlmResponse("Verify heading", new TokenUsage(10, 10, 20), "mock",
                List.of(
                    new ToolCall("assert-1", "assert_text", MAPPER.createObjectNode()
                        .put("selector", "h1")
                        .put("expectedText", "Basic Auth Success")),
                    new ToolCall("done-2", "complete_step", MAPPER.createObjectNode().put("summary", "Verified")))));
        }

        session.execute("""
            data:
              - testId: basicAuthData
            steps:
              - Open ${basicAuth.protectedUrl} using HTTP Basic Auth with username '${basicAuth.user}' and password '${basicAuth.password}'
              - 'Verify the page displays "Basic Auth Success"'
            """);

        $("h1").shouldHave(text("Basic Auth Success"));
        $("#auth-user").shouldHave(text(BASIC_AUTH_USER));

        flushRecording(session);

        if (!isReplay)
        {
            Assertions.assertTrue(capturedRequests.size() >= 2,
                "Expected Step 1 Turn 1 prompt and Turn 2 guard-feedback request, got " + capturedRequests.size());
            final LlmRequest step1Turn1 = capturedRequests.get(0);
            Assertions.assertFalse(step1Turn1.userMessage().contains("[SENSITIVE_VALUE]"),
                "Step 1 Basic Auth prompt must never emit literal [SENSITIVE_VALUE] bait");
            Assertions.assertTrue(step1Turn1.userMessage().contains("- basicAuth.password: (sensitive"),
                "Step 1 prompt must surface sentinel-free guidance for basicAuth.password");

            final LlmRequest step1Turn2 = capturedRequests.get(1);
            final String turn2History = step1Turn2.messages().stream()
                .map(msg -> msg.content() != null ? msg.content() : "")
                .reduce("", (a, b) -> a + "\n" + b);
            Assertions.assertTrue(turn2History.contains("masking sentinel") && turn2History.contains("${basicAuth.password}"),
                "Step 1 Turn 2 must reflect ToolCallPlaceholderGuard rejection feedback after Turn 1 sentinel attempt");
        }

        final String browserProfile = Neodymium.getBrowserProfileName();
        final File recordingFile = getTestResourceFile("playbooks/integration/programmatic/issue487_basic_auth_sentinel_playbook_" + browserProfile + ".json");
        Assertions.assertTrue(recordingFile.exists(), "Recorded Basic Auth playbook file should exist on disk");

        final String recordedJson = Files.readString(recordingFile.toPath(), StandardCharsets.UTF_8);
        final JsonNode stepsNode = MAPPER.readTree(recordedJson);
        Assertions.assertTrue(stepsNode.isArray() && stepsNode.size() == 2,
            "Recorded Basic Auth playbook should contain 2 steps");

        final JsonNode step1Args = stepsNode.get(0).path("toolCalls").get(0).path("arguments");
        Assertions.assertEquals("${basicAuth.protectedUrl}", step1Args.path("url").asText());
        Assertions.assertEquals("${basicAuth.user}", step1Args.path("username").asText());
        Assertions.assertEquals("${basicAuth.password}", step1Args.path("password").asText());

        final JsonNode step1Action = stepsNode.get(0).path("actions").get(0);
        Assertions.assertEquals("${basicAuth.protectedUrl}", step1Action.path("target").asText());
        Assertions.assertEquals("${basicAuth.user}", step1Action.path("toolCall").path("arguments").path("username").asText());
        Assertions.assertEquals("${basicAuth.password}", step1Action.path("toolCall").path("arguments").path("password").asText());

        Assertions.assertFalse(recordedJson.contains(BASIC_AUTH_PASS), "Recorded playbook must never persist plaintext password");
        Assertions.assertFalse(recordedJson.contains("[SENSITIVE_VALUE]"), "Recorded playbook must never persist sentinel");
    }

    /**
     * Verifies GitHub #487 Issue 1 end-to-end through the real {@code LlmSanitizerHelper} wire masking
     * and unmasking path inside {@code MockLlmProvider}: when an unreferenced secret {@code secret.pin="9017"}
     * causes outbound wire masking to rewrite {@code "82901749"} into {@code "82[MASKED_VAR_secret.pin]49"}
     * and the LLM echoes that masked token back in tool calls (unmasked to {@code "82${secret.pin}49"}),
     * execution still uses {@code "82901749"} while the recorded playbook unwinds the mid-alphanumeric splice
     * back to concrete {@code "82901749"} so strict replay succeeds even under a different dataset secret.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook(value = "programmatic", recordingFileName = "issue487_live_wire_echo_playbook")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT})
    public void testLiveLlmWireMaskingEchoRoundTripPreservesOrderNumberAcrossRecordAndStrictReplay(final AiSession session) throws Exception
    {
        final String pageUrl = String.format("http://127.0.0.1:%d/issue487", fixturePort);
        final boolean isReplay = session.getExecutionMode() == ExecutionMode.REPLAY_STRICT;

        session.data().putDynamic("issue487.url", pageUrl, false);
        session.data().putDynamic("secret.pin", isReplay ? "5555" : "9017", true);

        final List<LlmRequest> capturedWireRequests = new ArrayList<>();
        if (!isReplay)
        {
            final MockLlmProvider mock = (MockLlmProvider) session.getLlmRegistry().getProvider(LlmCapability.TEXT_ONLY);
            session.data().putDynamic("neodymium.ai.linter.enabled", "false", false);
            mock.clearResponses();
            final LlmProvider recordingDelegate = new LlmProvider()
            {
                @Override
                public LlmResponse chat(final LlmRequest request) throws IOException
                {
                    final LlmResponse res = mock.chat(request);
                    if (mock.getLastRequest() != null)
                    {
                        capturedWireRequests.add(mock.getLastRequest());
                    }
                    return res;
                }

                @Override
                public Set<LlmCapability> getCapabilities()
                {
                    return mock.getCapabilities();
                }
            };
            session.getLlmRegistry().setDefaultProvider(recordingDelegate);
            session.getLlmRegistry().registerProvider(recordingDelegate);

            // Step 1: Open ${issue487.url}
            mock.addResponse(new LlmResponse("Navigate to fixture", new TokenUsage(10, 10, 20), "mock",
                List.of(
                    new ToolCall("nav-1", "navigate", MAPPER.createObjectNode().put("url", "${issue487.url}")),
                    new ToolCall("done-1", "complete_step", MAPPER.createObjectNode().put("summary", "Opened")))));

            // Step 2 Turn 1: Enter "82901749" -> echo exact wire-masked token 82[MASKED_VAR_secret.pin]49
            mock.addResponse(new LlmResponse("Enter order 82[MASKED_VAR_secret.pin]49", new TokenUsage(10, 10, 20), "mock",
                List.of(
                    new ToolCall("fill-1", "fill", MAPPER.createObjectNode()
                        .put("selector", "#search")
                        .put("text", "82[MASKED_VAR_secret.pin]49")))));

            // Step 2 Turn 2: Click #apply-btn and complete Step 2
            mock.addResponse(new LlmResponse("Click apply button", new TokenUsage(10, 10, 20), "mock",
                List.of(
                    new ToolCall("click-1", "click", MAPPER.createObjectNode().put("selector", "#apply-btn")),
                    new ToolCall("done-2", "complete_step", MAPPER.createObjectNode().put("summary", "Entered")))));

            // Step 3: Assert #order-id shows 82901749 -> echo exact wire-masked token 82[MASKED_VAR_secret.pin]49
            mock.addResponse(new LlmResponse("Verify order 82[MASKED_VAR_secret.pin]49", new TokenUsage(10, 10, 20), "mock",
                List.of(
                    new ToolCall("assert-1", "assert_text", MAPPER.createObjectNode()
                        .put("selector", "#order-id")
                        .put("expectedText", "82[MASKED_VAR_secret.pin]49")),
                    new ToolCall("done-3", "complete_step", MAPPER.createObjectNode().put("summary", "Verified")))));
        }

        session.execute("""
            data:
              - testId: issue487WireEchoData
            steps:
              - Open ${issue487.url} in the browser
              - 'Enter "82901749" into #search and click #apply-btn'
              - 'Verify that #order-id shows "82901749"'
            """);

        $("#search-echo").shouldHave(text("82901749"));
        $("#order-id").shouldHave(text("82901749"));

        flushRecording(session);

        if (!isReplay)
        {
            Assertions.assertTrue(capturedWireRequests.size() >= 2,
                "Expected at least 2 wire requests captured");
            Assertions.assertTrue(capturedWireRequests.get(1).userMessage().contains("82[MASKED_VAR_secret.pin]49"),
                "Mock wire request must reproduce real LlmSanitizerHelper masking of 9017 inside 82901749");
        }

        final String browserProfile = Neodymium.getBrowserProfileName();
        final File recordingFile = getTestResourceFile("playbooks/integration/programmatic/issue487_live_wire_echo_playbook_" + browserProfile + ".json");
        Assertions.assertTrue(recordingFile.exists(), "Recorded wire-echo playbook file should exist on disk");

        final String recordedJson = Files.readString(recordingFile.toPath(), StandardCharsets.UTF_8);
        final JsonNode stepsNode = MAPPER.readTree(recordedJson);
        Assertions.assertTrue(stepsNode.isArray() && stepsNode.size() == 3,
            "Recorded wire-echo playbook should contain 3 steps");
        Assertions.assertEquals("82901749",
            stepsNode.get(1).path("toolCalls").get(0).path("arguments").path("text").asText(),
            "Recorded fill text must unwind mid-alnum wire splice back to 82901749");
        Assertions.assertEquals("82901749",
            stepsNode.get(1).path("actions").get(0).path("value").asText());
        Assertions.assertEquals("82901749",
            stepsNode.get(2).path("toolCalls").get(0).path("arguments").path("expectedText").asText());
        Assertions.assertFalse(recordedJson.contains("${secret.pin}"),
            "Recorded playbook must never persist leaked ${secret.pin} partial placeholder");
        Assertions.assertFalse(recordedJson.contains("[MASKED_VAR_"),
            "Recorded playbook must never persist wire masking tokens");
    }
}
