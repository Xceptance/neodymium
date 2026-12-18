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
package org.neodymium.ai.tool.browser;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;
import org.openqa.selenium.InvalidSelectorException;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.WebDriverRunner;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Reproducing headless-browser tests for GitLab Issue #235 covering open Shadow DOM traversal
 * in {@code query_dom}, {@code inspect}, {@code mark_elements} ({@link VisualBadgeInjector}),
 * and marker-based {@code click}, {@code type}, and {@code inspect}.
 *
 * @author AI-generated: Claude 4.6 Sonnet
 * @author Xceptance GmbH 2026
 */
public class BrowserToolProviderShadowDomTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ToolRegistry registry;

    private String originalBrowser;

    private boolean originalHeadless;

    @BeforeEach
    public void setUp()
    {
        this.originalBrowser = Configuration.browser;
        this.originalHeadless = Configuration.headless;
        this.registry = new ToolRegistry();
        BrowserToolProvider.registerBrowserTools(this.registry);
    }

    @AfterEach
    public void tearDown()
    {
        if (WebDriverRunner.hasWebDriverStarted())
        {
            Selenide.closeWebDriver();
        }
        Configuration.browser = this.originalBrowser;
        Configuration.headless = this.originalHeadless;
    }

    private static void openBase64Html(final String html)
    {
        Configuration.browser = "chrome";
        Configuration.headless = true;
        final String encoded = Base64.getEncoder().encodeToString(html.getBytes(StandardCharsets.UTF_8));
        Selenide.open("data:text/html;base64," + encoded);
    }

    private JsonNode executeToolJson(final String toolName, final String callId, final ObjectNode args) throws Exception
    {
        final AiTool tool = this.registry.getTool(toolName).orElseThrow();
        final ToolResult result = tool.execute(new ToolCall(callId, toolName, args), null);
        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status(),
                toolName + " failed: " + result.content());
        return MAPPER.readTree(result.content());
    }

    @Test
    public void testQueryDomByTextFindsElementsInsideOpenShadowDom() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Text Query</title></head>
            <body>
              <div id="field::address" role="presentation">
                <label id="field::address::label">Address Container</label>
                <div class="input-host-wrapper">
                  <place-search-widget id="place-widget"></place-search-widget>
                </div>
              </div>
              <outer-panel id="outer-panel"></outer-panel>
              <script>
                class PlaceSearchWidget extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = `
                      <div class="shadow-inner">
                        <label for="addr-input">Enter address, city or postal code</label>
                        <input id="addr-input" type="text" placeholder="Enter address, city or postal code" style="width: 240px; height: 32px;">
                        <button class="shadow-search-btn" type="button" style="width: 110px; height: 32px;">Find Stores</button>
                      </div>
                    `;
                  }
                }
                customElements.define('place-search-widget', PlaceSearchWidget);

                class InnerBadge extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<span class="nested-text">Nested Shadow Control</span>';
                  }
                }
                customElements.define('inner-badge', InnerBadge);

                class OuterPanel extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<div class="outer-box"><inner-badge id="inner-badge"></inner-badge></div>';
                  }
                }
                customElements.define('outer-panel', OuterPanel);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final JsonNode buttonJson = executeToolJson("query_dom", "q-text-btn",
                MAPPER.createObjectNode().put("text", "Find Stores"));
        Assertions.assertTrue(buttonJson.path("matchCount").asInt() >= 1,
                "query_dom by text must discover button inside open shadowRoot: " + buttonJson);
        final JsonNode firstButtonMatch = buttonJson.path("matches").get(0);
        Assertions.assertEquals("button", firstButtonMatch.path("tag").asText());
        Assertions.assertTrue(firstButtonMatch.path("visible").asBoolean());
        Assertions.assertTrue(firstButtonMatch.path("text").asText().contains("Find Stores"));

        final JsonNode labelJson = executeToolJson("query_dom", "q-text-label",
                MAPPER.createObjectNode().put("text", "Enter address, city or postal code"));
        Assertions.assertTrue(labelJson.path("matchCount").asInt() >= 1,
                "query_dom by text must discover label inside open shadowRoot: " + labelJson);
        final JsonNode firstLabelMatch = labelJson.path("matches").get(0);
        Assertions.assertEquals("label", firstLabelMatch.path("tag").asText());
        Assertions.assertTrue(firstLabelMatch.path("visible").asBoolean());

        final JsonNode nestedJson = executeToolJson("query_dom", "q-text-nested",
                MAPPER.createObjectNode().put("text", "Nested Shadow Control"));
        Assertions.assertTrue(nestedJson.path("matchCount").asInt() >= 1,
                "query_dom by text must discover span inside nested open shadowRoots: " + nestedJson);
        final JsonNode firstNestedMatch = nestedJson.path("matches").get(0);
        Assertions.assertEquals("span", firstNestedMatch.path("tag").asText());
        Assertions.assertTrue(firstNestedMatch.path("visible").asBoolean());
    }

    @Test
    public void testQueryDomWithNoArgsDiscoversInteractiveElementsInsideOpenShadowDom() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Default Browse</title></head>
            <body>
              <section id="locator-shell">
                <place-search-widget id="place-widget"></place-search-widget>
              </section>
              <script>
                class PlaceSearchWidget extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = `
                      <input id="addr-input" type="text" placeholder="Enter address" style="width: 240px; height: 32px;">
                      <button class="shadow-search-btn" type="button" style="width: 110px; height: 32px;">Find Stores</button>
                    `;
                  }
                }
                customElements.define('place-search-widget', PlaceSearchWidget);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final JsonNode json = executeToolJson("query_dom", "q-no-args", MAPPER.createObjectNode());
        Assertions.assertTrue(json.path("matchCount").asInt() >= 2,
                "query_dom with no args must discover interactive shadow elements: " + json);

        boolean foundShadowInput = false;
        boolean foundShadowButton = false;
        for (final JsonNode match : json.path("matches"))
        {
            final String tag = match.path("tag").asText();
            final String outerHtml = match.path("outerHtml").asText();
            if ("input".equals(tag) && outerHtml.contains("addr-input"))
            {
                foundShadowInput = true;
            }
            if ("button".equals(tag) && outerHtml.contains("shadow-search-btn"))
            {
                foundShadowButton = true;
            }
        }
        Assertions.assertTrue(foundShadowInput, "No-arg query_dom must return shadow input #addr-input: " + json);
        Assertions.assertTrue(foundShadowButton, "No-arg query_dom must return shadow button .shadow-search-btn: " + json);
    }

    @Test
    public void testQueryDomCaseInsensitiveAttributeSelectorMatchesInsideOpenShadowDom() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Case-Insensitive Selector</title></head>
            <body>
              <place-search-widget id="place-widget"></place-search-widget>
              <script>
                class PlaceSearchWidget extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<input id="addr-input" type="text" placeholder="Enter address, city or postal code" style="width: 240px; height: 32px;">';
                  }
                }
                customElements.define('place-search-widget', PlaceSearchWidget);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final JsonNode json = executeToolJson("query_dom", "q-ci-attr",
                MAPPER.createObjectNode().put("selector", "input[placeholder*='ENTER ADDRESS']"));
        Assertions.assertEquals(1, json.path("matchCount").asInt(),
                "Case-insensitive attribute fallback in query_dom must match inside open shadowRoot: " + json);
        final JsonNode match = json.path("matches").get(0);
        Assertions.assertEquals("input", match.path("tag").asText());
        Assertions.assertTrue(match.path("outerHtml").asText().contains("addr-input"),
                "Matched element must be #addr-input: " + match);

        final JsonNode crossShadowJson = executeToolJson("query_dom", "q-ci-attr-cross-shadow",
                MAPPER.createObjectNode().put("selector", "place-search-widget input[placeholder*='ENTER ADDRESS']"));
        Assertions.assertEquals(1, crossShadowJson.path("matchCount").asInt(),
                "Cross-shadow compound case-insensitive selector must match inside open shadowRoot: " + crossShadowJson);
        final JsonNode crossMatch = crossShadowJson.path("matches").get(0);
        Assertions.assertEquals("input", crossMatch.path("tag").asText());
        Assertions.assertTrue(crossMatch.path("outerHtml").asText().contains("addr-input"),
                "Cross-shadow compound match must be #addr-input: " + crossMatch);
    }

    @Test
    public void testQueryDomCssFallbackSelectorFindsShadowElement() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM CSS Fallback Selector</title></head>
            <body>
              <place-search-widget id="place-widget"></place-search-widget>
              <script>
                class PlaceSearchWidget extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<input id="addr-input" type="text" placeholder="Enter address, city or postal code" style="width: 240px; height: 32px;">';
                  }
                }
                customElements.define('place-search-widget', PlaceSearchWidget);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final JsonNode json = executeToolJson("query_dom", "q-css-fallback",
                MAPPER.createObjectNode().put("selector", "input:placeholder-shown"));
        Assertions.assertEquals(1, json.path("matchCount").asInt(),
                "CSS fallback selector input:placeholder-shown must find matching element inside open shadowRoot: " + json);
        final JsonNode match = json.path("matches").get(0);
        Assertions.assertEquals("input", match.path("tag").asText());
        Assertions.assertTrue(match.path("outerHtml").asText().contains("addr-input"),
                "Matched element must be #addr-input: " + match);
    }

    @Test
    public void testQueryDomIncludeAncestorsCrossesShadowRootBoundaryToHost() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Include Ancestors</title></head>
            <body>
              <div id="address-field-wrapper">
                <place-search-widget id="place-widget"></place-search-widget>
              </div>
              <script>
                class PlaceSearchWidget extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<input id="direct-shadow-input" type="text" placeholder="City" style="width: 200px; height: 30px;">';
                  }
                }
                customElements.define('place-search-widget', PlaceSearchWidget);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final JsonNode oneLevel = executeToolJson("query_dom", "q-anc-1",
                MAPPER.createObjectNode()
                        .put("selector", "#direct-shadow-input")
                        .put("includeAncestors", 1));
        Assertions.assertEquals(1, oneLevel.path("matchCount").asInt());
        final JsonNode hostMatch = oneLevel.path("matches").get(0);
        Assertions.assertEquals("place-search-widget", hostMatch.path("tag").asText(),
                "includeAncestors=1 on direct ShadowRoot child must step to shadow host: " + hostMatch);
        Assertions.assertTrue(hostMatch.path("selector").asText().contains("place-widget"),
                "Host selector must reference #place-widget: " + hostMatch);

        final JsonNode twoLevels = executeToolJson("query_dom", "q-anc-2",
                MAPPER.createObjectNode()
                        .put("selector", "#direct-shadow-input")
                        .put("includeAncestors", 2));
        Assertions.assertEquals(1, twoLevels.path("matchCount").asInt());
        final JsonNode wrapperMatch = twoLevels.path("matches").get(0);
        Assertions.assertEquals("div", wrapperMatch.path("tag").asText(),
                "includeAncestors=2 must step past shadow host to light-DOM wrapper: " + wrapperMatch);
        Assertions.assertTrue(wrapperMatch.path("selector").asText().contains("address-field-wrapper"),
                "Wrapper selector must reference #address-field-wrapper: " + wrapperMatch);
    }

    @Test
    public void testQueryDomVisibilityRespectsShadowHostOpacityAndHudBoundary() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Visibility Ancestors</title></head>
            <body>
              <div id="faded-host-wrapper" style="opacity: 0.005;">
                <faded-widget id="faded-widget"></faded-widget>
              </div>
              <div class="neodymium-ai-hud">
                <hud-widget id="hud-widget"></hud-widget>
              </div>
              <script>
                class FadedWidget extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<input id="faded-input" type="text" style="width: 200px; height: 30px;">';
                  }
                }
                customElements.define('faded-widget', FadedWidget);

                class HudWidget extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<button id="hud-shadow-btn" type="button" style="width: 120px; height: 30px;">HUD Control</button>';
                  }
                }
                customElements.define('hud-widget', HudWidget);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final JsonNode fadedJson = executeToolJson("query_dom", "q-vis-opacity",
                MAPPER.createObjectNode().put("selector", "#faded-input"));
        Assertions.assertEquals(1, fadedJson.path("matchCount").asInt());
        Assertions.assertFalse(fadedJson.path("matches").get(0).path("visible").asBoolean(),
                "Shadow element inside light-DOM ancestor with opacity 0.005 (< 0.01) must report visible=false: " + fadedJson);

        final JsonNode hudJson = executeToolJson("query_dom", "q-vis-hud",
                MAPPER.createObjectNode().put("selector", "#hud-shadow-btn"));
        Assertions.assertEquals(1, hudJson.path("matchCount").asInt());
        Assertions.assertFalse(hudJson.path("matches").get(0).path("visible").asBoolean(),
                "Shadow element inside .neodymium-ai-hud must report visible=false: " + hudJson);
    }

    @Test
    public void testQueryDomAncestorSuppressionAndComposedDomOrderAcrossShadowBoundary() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Suppression and Order</title></head>
            <body>
              <div id="outer-shadow-host">Address Lookup</div>
              <div id="order-container">
                <order-widget id="host-a"></order-widget>
                <order-widget id="host-b"></order-widget>
              </div>
              <script>
                const outerHost = document.getElementById('outer-shadow-host');
                const outerShadow = outerHost.attachShadow({ mode: 'open' });
                outerShadow.innerHTML = '<slot></slot><button id="inner-shadow-btn" type="button" style="width: 140px; height: 30px;">Address Lookup</button>';

                class OrderWidget extends HTMLElement {
                  connectedCallback() {
                    if (this.shadowRoot) return;
                    const suffix = this.id === 'host-a' ? 'a' : 'b';
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<input id="input-' + suffix + '" type="text" style="width: 120px; height: 24px;">';
                  }
                }
                customElements.define('order-widget', OrderWidget);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final JsonNode suppressedJson = executeToolJson("query_dom", "q-suppress",
                MAPPER.createObjectNode()
                        .put("selector", "#outer-shadow-host, #inner-shadow-btn")
                        .put("text", "Address Lookup"));
        Assertions.assertEquals(1, suppressedJson.path("matchCount").asInt(),
                "Shadow host ancestor must be suppressed when inner shadow child also matches text: " + suppressedJson);
        Assertions.assertEquals("button", suppressedJson.path("matches").get(0).path("tag").asText());

        final JsonNode beforeReorder = executeToolJson("query_dom", "q-order-1",
                MAPPER.createObjectNode().put("selector", "input"));
        final int domIndexABefore = findDomIndexByOuterHtmlSubstring(beforeReorder, "input-a");
        final int domIndexBBefore = findDomIndexByOuterHtmlSubstring(beforeReorder, "input-b");
        Assertions.assertTrue(domIndexABefore < domIndexBBefore,
                "Before reorder, input-a domIndex (" + domIndexABefore + ") must precede input-b domIndex (" + domIndexBBefore + ")");

        final WebDriver driver = WebDriverRunner.getWebDriver();
        ((JavascriptExecutor) driver).executeScript(
                "document.getElementById('order-container').appendChild(document.getElementById('host-a'));");

        final JsonNode afterReorder = executeToolJson("query_dom", "q-order-2",
                MAPPER.createObjectNode().put("selector", "input"));
        final int domIndexAAfter = findDomIndexByOuterHtmlSubstring(afterReorder, "input-a");
        final int domIndexBAfter = findDomIndexByOuterHtmlSubstring(afterReorder, "input-b");
        Assertions.assertTrue(domIndexBAfter < domIndexAAfter,
                "After moving host-a after host-b, input-b domIndex (" + domIndexBAfter + ") must precede input-a domIndex (" + domIndexAAfter + ")");
    }

    @Test
    public void testInspectIncludesOpenShadowDomContentForHostAndWrapper() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Inspect</title></head>
            <body>
              <div id="field::address" role="presentation">
                <label id="field::address::label">Adresse, Stadt oder Postleitzahl eingeben</label>
                <div class="input-host-wrapper">
                  <place-search-widget id="place-widget"></place-search-widget>
                </div>
              </div>
              <script>
                class PlaceSearchWidget extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = `
                      <style>.x{color:red;}</style>
                      <div class="shadow-inner">
                        <input id="shadow-address-input" type="text" placeholder="Adresse, Stadt oder Postleitzahl eingeben" style="width: 240px; height: 32px;">
                        <button id="shadow-go-btn" type="button" style="width: 110px; height: 32px;">Find Stores</button>
                      </div>
                    `;
                  }
                }
                customElements.define('place-search-widget', PlaceSearchWidget);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final JsonNode hostInspect = executeToolJson("inspect", "inspect-host",
                MAPPER.createObjectNode().put("selector", "#place-widget"));
        final String hostHtml = hostInspect.path("outerHTML").asText();
        Assertions.assertTrue(hostHtml.contains("shadow-address-input"),
                "inspect on shadow host must include shadow input in outerHTML: " + hostHtml);
        Assertions.assertTrue(hostHtml.contains("Find Stores"),
                "inspect on shadow host must include shadow button text in outerHTML: " + hostHtml);
        Assertions.assertFalse(hostHtml.contains(".x{color:red;}"),
                "inspect must continue stripping <style> blocks inside shadow DOM: " + hostHtml);

        final JsonNode wrapperInspect = executeToolJson("inspect", "inspect-wrapper",
                MAPPER.createObjectNode().put("selector", "[id='field::address']"));
        final String wrapperHtml = wrapperInspect.path("outerHTML").asText();
        Assertions.assertTrue(wrapperHtml.contains("field::address::label"),
                "inspect on light-DOM wrapper must retain light-DOM label: " + wrapperHtml);
        Assertions.assertTrue(wrapperHtml.contains("shadow-address-input"),
                "inspect on light-DOM wrapper must include nested open shadow DOM content: " + wrapperHtml);
    }

    @Test
    public void testInspectPreservesLightTemplateContentAndExtractsHiddenShadowHostText() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Template and Hidden Inspect</title></head>
            <body>
              <div id="tpl-wrap">
                <template id="row-tpl"><style>.t{color:blue;}</style><span class="tpl-label">Template Row</span></template>
              </div>
              <hidden-shadow-host id="hidden-host" style="display: none;"></hidden-shadow-host>
              <script>
                class HiddenShadowHost extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<style>.h{display:block;}</style><button id="hidden-shadow-btn" type="button">Hidden Shadow Action</button>';
                  }
                }
                customElements.define('hidden-shadow-host', HiddenShadowHost);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final JsonNode tplInspect = executeToolJson("inspect", "inspect-tpl",
                MAPPER.createObjectNode().put("selector", "#tpl-wrap"));
        final String tplHtml = tplInspect.path("outerHTML").asText();
        final String tplText = tplInspect.path("text").asText();
        Assertions.assertTrue(tplHtml.contains("Template Row") && tplHtml.contains("class=\"tpl-label\""),
                "inspect must preserve light-DOM <template> content in outerHTML: " + tplHtml);
        Assertions.assertFalse(tplHtml.contains(".t{color:blue;}"),
                "inspect must sanitize <style> inside light-DOM <template>: " + tplHtml);
        Assertions.assertFalse(tplText.contains("Template Row"),
                "inspect text must not pull unrendered light-DOM <template> text: " + tplText);

        final JsonNode hiddenInspect = executeToolJson("inspect", "inspect-hidden-host",
                MAPPER.createObjectNode().put("selector", "#hidden-host"));
        final String hiddenHtml = hiddenInspect.path("outerHTML").asText();
        final String hiddenText = hiddenInspect.path("text").asText();
        Assertions.assertTrue(hiddenHtml.contains("hidden-shadow-btn") && hiddenHtml.contains("Hidden Shadow Action"),
                "inspect on hidden shadow host must include shadow content in outerHTML: " + hiddenHtml);
        Assertions.assertFalse(hiddenHtml.contains(".h{display:block;}"),
                "inspect must sanitize <style> inside hidden shadow host: " + hiddenHtml);
        Assertions.assertTrue(hiddenText.contains("Hidden Shadow Action"),
                "inspect on hidden shadow host must extract sanitized shadow text: " + hiddenText);
    }

    @Test
    public void testMarkElementsMarksAndPurgesInteractiveControlsInsideOpenShadowDom() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Mark Elements</title></head>
            <body>
              <section id="locator-section">
                <place-search-widget id="place-widget"></place-search-widget>
              </section>
              <div id="faded-mark-wrapper" style="opacity: 0.005;">
                <faded-mark-widget id="faded-mark-widget"></faded-mark-widget>
              </div>
              <script>
                class PlaceSearchWidget extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = `
                      <input id="shadow-mark-input" type="text" placeholder="Search" style="width: 220px; height: 32px;">
                      <button id="shadow-mark-btn" type="button" style="width: 100px; height: 32px;">Search</button>
                    `;
                  }
                }
                customElements.define('place-search-widget', PlaceSearchWidget);

                class FadedMarkWidget extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<button id="faded-mark-btn" type="button" style="width: 100px; height: 32px;">Faded</button>';
                  }
                }
                customElements.define('faded-mark-widget', FadedMarkWidget);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final JsonNode markOn = executeToolJson("mark_elements", "mark-on",
                MAPPER.createObjectNode().put("action", "on"));
        Assertions.assertTrue(markOn.path("markedCount").asInt() >= 2,
                "mark_elements must discover and mark interactive elements inside open shadowRoot: " + markOn);

        final WebDriver driver = WebDriverRunner.getWebDriver();
        final JavascriptExecutor js = (JavascriptExecutor) driver;
        final String inputMarker = (String) js.executeScript(
                "return document.getElementById('place-widget').shadowRoot.getElementById('shadow-mark-input').getAttribute('data-m');");
        final String btnMarker = (String) js.executeScript(
                "return document.getElementById('place-widget').shadowRoot.getElementById('shadow-mark-btn').getAttribute('data-m');");
        final Object fadedBtnMarker = js.executeScript(
                "return document.getElementById('faded-mark-widget').shadowRoot.getElementById('faded-mark-btn').getAttribute('data-m');");
        Assertions.assertNotNull(inputMarker, "Shadow input must be stamped with data-m");
        Assertions.assertFalse(inputMarker.isBlank(), "Shadow input data-m must be non-empty");
        Assertions.assertNotNull(btnMarker, "Shadow button must be stamped with data-m");
        Assertions.assertFalse(btnMarker.isBlank(), "Shadow button data-m must be non-empty");
        Assertions.assertNull(fadedBtnMarker,
                "Shadow button inside ancestor with opacity 0.005 (< 0.01) must not be marked");

        final JsonNode scopedMarkOn = executeToolJson("mark_elements", "mark-scoped",
                MAPPER.createObjectNode().put("action", "on").put("scope", "#place-widget"));
        Assertions.assertTrue(scopedMarkOn.path("markedCount").asInt() >= 2,
                "Scoped mark_elements on shadow host must mark interactive controls inside its shadowRoot: " + scopedMarkOn);

        js.executeScript(
                "document.getElementById('place-widget').shadowRoot.getElementById('shadow-mark-btn').setAttribute('data-m', '99');");
        executeToolJson("mark_elements", "mark-off",
                MAPPER.createObjectNode().put("action", "off"));
        final Object markerAfterOff = js.executeScript(
                "return document.getElementById('place-widget').shadowRoot.getElementById('shadow-mark-btn').getAttribute('data-m');");
        Assertions.assertNull(markerAfterOff,
                "mark_elements(off) must purge data-m attributes inside open shadow roots");
    }

    @Test
    public void testClickByMarkerTargetClicksControlInsideOpenShadowDom() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Marker Click</title></head>
            <body>
              <shadow-action-host id="action-host"></shadow-action-host>
              <span id="click-status">idle</span>
              <script>
                class ShadowActionHost extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<button id="shadow-click-btn" type="button" style="width: 140px; height: 40px;">Trigger Shadow Action</button>';
                    shadow.getElementById('shadow-click-btn').addEventListener('click', () => {
                      document.getElementById('click-status').textContent = 'clicked';
                    });
                  }
                }
                customElements.define('shadow-action-host', ShadowActionHost);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final WebDriver driver = WebDriverRunner.getWebDriver();
        final JavascriptExecutor js = (JavascriptExecutor) driver;
        js.executeScript(
                "document.getElementById('action-host').shadowRoot.getElementById('shadow-click-btn').setAttribute('data-m', '1');");

        final ReanchoringBridge.ReanchoredElement resolvedBeforeClick = ReanchoringBridge.resolveMarkedElement(driver, "1");
        Assertions.assertNotNull(resolvedBeforeClick,
                "ReanchoringBridge.resolveMarkedElement must resolve marked shadow button");
        Assertions.assertEquals("button", resolvedBeforeClick.tagName());

        final AiTool clickTool = this.registry.getTool("click").orElseThrow();
        final ToolResult result = clickTool.execute(
                new ToolCall("click-marker-1", "click", MAPPER.createObjectNode().put("target", "marker:1")),
                null);
        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status(),
                "click(target: 'marker:1') must succeed for marked element inside open shadowRoot: " + result.content());

        final String status = (String) js.executeScript("return document.getElementById('click-status').textContent;");
        Assertions.assertEquals("clicked", status, "Shadow button click handler must have fired");

        js.executeScript(
                "document.getElementById('click-status').textContent = 'idle';"
                + "document.getElementById('action-host').shadowRoot.getElementById('shadow-click-btn').setAttribute('data-m', '1\"x');");
        final ReanchoringBridge.ReanchoredElement resolvedQuoted = ReanchoringBridge.resolveMarkedElement(driver, "1\"x");
        Assertions.assertNotNull(resolvedQuoted,
                "ReanchoringBridge.resolveMarkedElement must escape quotes in marker IDs cleanly");
        final ToolResult quotedClickResult = clickTool.execute(
                new ToolCall("click-marker-quoted", "click", MAPPER.createObjectNode().put("target", "marker:1\"x")),
                null);
        Assertions.assertEquals(ToolResult.Status.SUCCESS, quotedClickResult.status(),
                "click(target: 'marker:1\"x') must escape quotes cleanly: " + quotedClickResult.content());
        final String quotedStatus = (String) js.executeScript("return document.getElementById('click-status').textContent;");
        Assertions.assertEquals("clicked", quotedStatus, "Shadow button click handler must fire for escaped marker ID");
    }

    @Test
    public void testTypeAndInspectByMarkerTargetOperateOnControlInsideOpenShadowDom() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Marker Type and Inspect</title></head>
            <body>
              <shadow-input-host id="input-host"></shadow-input-host>
              <script>
                class ShadowInputHost extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<input id="shadow-type-input" type="text" placeholder="Postal Code" style="width: 220px; height: 32px;">';
                  }
                }
                customElements.define('shadow-input-host', ShadowInputHost);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final WebDriver driver = WebDriverRunner.getWebDriver();
        final JavascriptExecutor js = (JavascriptExecutor) driver;
        js.executeScript(
                "document.getElementById('input-host').shadowRoot.getElementById('shadow-type-input').setAttribute('data-m', '1');");

        final JsonNode inspectJson = executeToolJson("inspect", "inspect-marker-1",
                MAPPER.createObjectNode().put("selector", "marker:1"));
        Assertions.assertTrue(inspectJson.path("outerHTML").asText().contains("shadow-type-input"),
                "inspect(selector: 'marker:1') must resolve marked input inside open shadowRoot: " + inspectJson);

        final JsonNode queryMarkerJson = executeToolJson("query_dom", "query-marker-1",
                MAPPER.createObjectNode().put("selector", "marker:1"));
        Assertions.assertEquals(1, queryMarkerJson.path("matchCount").asInt(),
                "query_dom(selector: 'marker:1') must match marked input inside open shadowRoot: " + queryMarkerJson);
        Assertions.assertTrue(queryMarkerJson.path("matches").get(0).path("outerHtml").asText().contains("shadow-type-input"),
                "query_dom(selector: 'marker:1') must return #shadow-type-input: " + queryMarkerJson);

        final JsonNode typeJson = executeToolJson("type", "type-marker-1",
                MAPPER.createObjectNode()
                        .put("selector", "marker:1")
                        .put("text", "10115"));
        Assertions.assertEquals("type", typeJson.path("action").asText());

        final String typedValue = (String) js.executeScript(
                "return document.getElementById('input-host').shadowRoot.getElementById('shadow-type-input').value;");
        Assertions.assertEquals("10115", typedValue,
                "type(selector: 'marker:1') must type into marked input inside open shadowRoot");

        final Object markerAfterType = js.executeScript(
                "return document.getElementById('input-host').shadowRoot.getElementById('shadow-type-input').getAttribute('data-m');");
        Assertions.assertNull(markerAfterType,
                "type(selector: 'marker:1') must clean up data-m attribute after marker re-anchoring");

        final long originalTimeout = Configuration.timeout;
        try
        {
            Configuration.timeout = 400L;
            final AiTool inspectTool = this.registry.getTool("inspect").orElseThrow();
            final ToolResult missingResult = inspectTool.execute(
                    new ToolCall("inspect-missing-marker", "inspect",
                            MAPPER.createObjectNode().put("selector", "marker:999")),
                    null);
            Assertions.assertEquals(ToolResult.Status.ERROR, missingResult.status(),
                    "Missing marker must return ERROR: " + missingResult.content());
            Assertions.assertFalse(missingResult.content().contains("Unknown pseudo-class"),
                    "Missing marker must not fall through into PlaywrightSelectorParser: " + missingResult.content());
        }
        finally
        {
            Configuration.timeout = originalTimeout;
        }
    }

    @Test
    public void testQueryDomComposedOrderForNestedShadowHostWithShadowAndLightChildren() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Nested Shadow Host Composed Order</title></head>
            <body>
              <outer-shell id="outer-shell"></outer-shell>
              <script>
                class InnerCard extends HTMLElement {
                  connectedCallback() {
                    if (this.shadowRoot) return;
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<button id="inner-shadow-first" type="button" style="width: 120px; height: 30px;">Inner Shadow</button><slot></slot>';
                  }
                }
                customElements.define('inner-card', InnerCard);

                class OuterShell extends HTMLElement {
                  connectedCallback() {
                    if (this.shadowRoot) return;
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<inner-card id="inner-card"><button id="inner-light-second" type="button" style="width: 120px; height: 30px;">Inner Light</button></inner-card>';
                  }
                }
                customElements.define('outer-shell', OuterShell);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final JsonNode reversedQuery = executeToolJson("query_dom", "q-nested-order-rev",
                MAPPER.createObjectNode().put("selector", "#inner-light-second, #inner-shadow-first"));
        final int shadowIdxRev = findDomIndexByOuterHtmlSubstring(reversedQuery, "inner-shadow-first");
        final int lightIdxRev = findDomIndexByOuterHtmlSubstring(reversedQuery, "inner-light-second");
        Assertions.assertTrue(shadowIdxRev < lightIdxRev,
                "Inner shadow child (" + shadowIdxRev + ") must precede inner light child (" + lightIdxRev
                + ") even when queried in reversed selector order");

        final JsonNode tagQuery = executeToolJson("query_dom", "q-nested-order-tag",
                MAPPER.createObjectNode().put("selector", "button"));
        final int shadowIdxTag = findDomIndexByOuterHtmlSubstring(tagQuery, "inner-shadow-first");
        final int lightIdxTag = findDomIndexByOuterHtmlSubstring(tagQuery, "inner-light-second");
        Assertions.assertTrue(shadowIdxTag < lightIdxTag,
                "Inner shadow child (" + shadowIdxTag + ") must precede inner light child (" + lightIdxTag
                + ") in tag query order");
    }

    @Test
    public void testReanchoringBridgeResolveElementAtPointPiercesOpenShadowDom()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Point Reanchoring</title></head>
            <body>
              <point-action-host id="point-host"></point-action-host>
              <script>
                class PointActionHost extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<button id="point-shadow-btn" type="button" style="width: 160px; height: 40px;"><span>Hit Shadow</span></button>';
                  }
                }
                customElements.define('point-action-host', PointActionHost);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final WebDriver driver = WebDriverRunner.getWebDriver();
        final JavascriptExecutor js = (JavascriptExecutor) driver;
        final Map<?, ?> coords = (Map<?, ?>) js.executeScript(
                "const span = document.getElementById('point-host').shadowRoot.querySelector('#point-shadow-btn span');"
                + "const r = span.getBoundingClientRect();"
                + "return { x: Math.round(r.left + r.width / 2), y: Math.round(r.top + r.height / 2) };");
        final int vx = ((Number) coords.get("x")).intValue();
        final int vy = ((Number) coords.get("y")).intValue();

        final ReanchoringBridge.ReanchoredElement resolved = ReanchoringBridge.resolveElementAtPoint(driver, vx, vy);
        Assertions.assertNotNull(resolved, "resolveElementAtPoint must pierce open shadowRoot");
        Assertions.assertEquals("button", resolved.tagName(),
                "resolveElementAtPoint must ascend from inner shadow <span> to <button>");
        Assertions.assertTrue(resolved.selector().contains("point-shadow-btn"),
                "Resolved selector must reference #point-shadow-btn, got: " + resolved.selector());
    }

    @Test
    public void testClickRejectsBlankMarkerIdWithoutClickingPageElement() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Blank Marker Rejection</title></head>
            <body>
              <button id="empty-marker-btn" data-m="" type="button" style="width: 120px; height: 32px;">Empty Marker</button>
              <button id="valid-btn" type="button" style="width: 120px; height: 32px;">Valid</button>
              <span id="click-status">idle</span>
              <script>
                document.getElementById('empty-marker-btn').addEventListener('click', () => {
                  document.getElementById('click-status').textContent = 'clicked';
                });
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        executeToolJson("mark_elements", "mark-on", MAPPER.createObjectNode().put("action", "on"));

        final AiTool clickTool = this.registry.getTool("click").orElseThrow();
        final InvalidSelectorException blankMarkerEx = Assertions.assertThrows(InvalidSelectorException.class,
                () -> clickTool.execute(
                        new ToolCall("click-blank-marker", "click", MAPPER.createObjectNode().put("target", "marker:")),
                        null));
        Assertions.assertTrue(blankMarkerEx.getMessage().contains("blank"));

        final InvalidSelectorException blankBadgeEx = Assertions.assertThrows(InvalidSelectorException.class,
                () -> clickTool.execute(
                        new ToolCall("click-blank-badge", "click", MAPPER.createObjectNode().put("target", "badge:   ")),
                        null));
        Assertions.assertTrue(blankBadgeEx.getMessage().contains("blank"));

        final String status = (String) ((JavascriptExecutor) WebDriverRunner.getWebDriver())
                .executeScript("return document.getElementById('click-status').textContent;");
        Assertions.assertEquals("idle", status, "Blank marker click must be rejected without clicking page elements");
    }

    private static int findDomIndexByOuterHtmlSubstring(final JsonNode queryResponse, final String expectedSubstring)
    {
        for (final JsonNode match : queryResponse.path("matches"))
        {
            if (match.path("outerHtml").asText().contains(expectedSubstring))
            {
                return match.path("domIndex").asInt(-1);
            }
        }
        Assertions.fail("Expected match containing '" + expectedSubstring + "' in response: " + queryResponse);
        return -1;
    }
}
