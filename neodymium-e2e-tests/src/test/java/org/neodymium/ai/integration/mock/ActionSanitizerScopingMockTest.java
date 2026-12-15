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
import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.neodymium.ai.client.LlmCapability;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.MockLlmProvider;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.junit.AiMode;
import org.neodymium.ai.junit.AiPlaybook;
import org.neodymium.ai.junit.NeodymiumAiTest;
import org.neodymium.ai.prompt.DefaultActionSanitizer;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.testing.BaseAiTest;
import org.neodymium.common.browser.Browser;
import org.neodymium.util.Neodymium;

/**
 * End-to-end mock integration test reproducing GitHub issue #487 across recording and strict replay.
 * Verifies that step-scoped sanitization parameterizes the referenced search variable cleanly without
 * corrupting {@code .products table}, {@code "Editable"}, {@code "82901749"}, or {@code "82743000"}
 * against unrelated session variables or secrets, and replays cleanly with a different dataset value.
 *
 * @author AI-generated: Claude Opus 4.6
 * @author Xceptance GmbH 2026
 */
@Browser("Chrome_headless")
@Tag("AuraIntegration")
@NeodymiumAiTest
@AiPlaybook(value = "programmatic", recordingFileName = "issue487_scoping_playbook")
public class ActionSanitizerScopingMockTest extends BaseAiTest
{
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
     * Starts a loopback HTTP server hosting the issue #487 HTML fixture.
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
        final String pageUrl = String.format("http://localhost:%d/issue487", fixturePort);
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
        Assertions.assertFalse(recordedJson.contains("http://localhost:"), "Recorded playbook must not hardcode localhost URL");
    }

    /**
     * Verifies Finding 3 end-to-end: when a single step uses {@code ${productName}} once in English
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
        final String pageUrl = String.format("http://localhost:%d/cart", fixturePort);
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
        final JsonNode stepsNode = new ObjectMapper().readTree(recordedJson);
        Assertions.assertTrue(stepsNode.isArray() && stepsNode.size() == 2,
            "Recorded cart playbook should contain 2 steps");

        final JsonNode verifyStep = stepsNode.get(1);
        Assertions.assertFalse(verifyStep.path("instruction").asText().contains("Running Shoes"),
            "Recorded step instruction must not hardcode row-1 product name");
        Assertions.assertFalse(verifyStep.path("rawInstruction").asText().contains("Running Shoes"),
            "Recorded rawInstruction must not hardcode row-1 product name");

        final JsonNode recordedAction = verifyStep.path("actions").get(0);
        Assertions.assertEquals(".cart-item:has-text('${productName}')", recordedAction.path("target").asText(),
            "Recorded Action target TEXT_MATCHER must stay parameterized for dataset replay");
        Assertions.assertEquals("${productName}", recordedAction.path("value").asText(),
            "Recorded Action value must stay parameterized");
        Assertions.assertEquals(".cart-item:has-text('${productName}')", recordedAction.path("bestCandidateLocator").asText(),
            "Recorded Action bestCandidateLocator must stay parameterized");
        Assertions.assertFalse(recordedAction.path("description").asText().contains("Running Shoes"),
            "Recorded Action description must not hardcode row-1 product name");

        final JsonNode recordedArgs = verifyStep.path("toolCalls").get(0).path("arguments");
        Assertions.assertEquals(".cart-item:has-text('${productName}')", recordedArgs.path("selector").asText(),
            "Recorded toolCall selector TEXT_MATCHER must stay parameterized for dataset replay");
        Assertions.assertEquals(".cart-item:has-text('${productName}')", recordedArgs.path("locator").asText(),
            "Recorded toolCall locator TEXT_MATCHER must stay parameterized for dataset replay");
        Assertions.assertEquals(".cart-item:has-text('${productName}')", recordedArgs.path("target").asText(),
            "Recorded toolCall target TEXT_MATCHER must stay parameterized for dataset replay");
        Assertions.assertEquals("${productName}", recordedArgs.path("expectedText").asText(),
            "Recorded toolCall expectedText must stay parameterized");
        Assertions.assertEquals("${productName}", recordedArgs.path("value").asText(),
            "Recorded toolCall value must stay parameterized");
        Assertions.assertEquals("${productName}", recordedArgs.path("text").asText(),
            "Recorded toolCall text must stay parameterized");
    }

    /**
     * Verifies Finding 2 (literal-fallback symmetry) end-to-end: when the LLM emits resolved literals
     * ({@code locator: ".cart-item:has-text('Running Shoes')"}, {@code value: "Running Shoes"}) instead
     * of placeholders under {@code occurrenceBudget = 1}, {@link DefaultActionSanitizer}
     * parameterizes both fields so strict replay succeeds for a second dataset row.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook(value = "programmatic", recordingFileName = "issue487_same_var_cart_literal_playbook")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT})
    public void testSameVariableLiteralFallbackPreservedAcrossRecordAndStrictReplay(final AiSession session) throws Exception
    {
        final String pageUrl = String.format("http://localhost:%d/cart", fixturePort);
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
        final JsonNode stepsNode = new ObjectMapper().readTree(recordedJson);
        Assertions.assertTrue(stepsNode.isArray() && stepsNode.size() == 2,
            "Recorded cart literal playbook should contain 2 steps");

        final JsonNode verifyStep = stepsNode.get(1);
        final JsonNode recordedAction = verifyStep.path("actions").get(0);
        Assertions.assertEquals(".cart-item:has-text('${productName}')", recordedAction.path("target").asText(),
            "Recorded Action target TEXT_MATCHER must be parameterized via whole-region allowance");
        Assertions.assertEquals("${productName}", recordedAction.path("value").asText());

        final JsonNode recordedArgs = verifyStep.path("toolCalls").get(0).path("arguments");
        Assertions.assertEquals(".cart-item:has-text('${productName}')", recordedArgs.path("selector").asText(),
            "Recorded toolCall selector TEXT_MATCHER must be parameterized via whole-region allowance");
        Assertions.assertEquals("${productName}", recordedArgs.path("expectedText").asText());
    }
}
