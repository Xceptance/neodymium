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

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.WebDriverRunner;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Unit and headless browser tests verifying base64 data URI redaction, bulk media/SVG
 * sanitization, and length capping in {@link BrowserToolProvider}'s {@code inspect} and
 * {@code query_dom} tools.
 *
 * @author AI-generated: Gemini 4 Carbon
 * @author Xceptance GmbH 2026
 */
public class BrowserToolProviderInspectSanitizationTest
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

    @Test
    public void testInspectToolDescriptionDoesNotPromiseFullOuterHtml()
    {
        final AiTool inspectTool = this.registry.getTool("inspect").orElseThrow();
        final String desc = inspectTool.getDefinition().description();
        Assertions.assertNotNull(desc);
        Assertions.assertFalse(desc.toLowerCase().contains("full outerhtml"),
                "inspect tool description must not promise uncapped full outerHTML: " + desc);
        Assertions.assertTrue(desc.toLowerCase().contains("sanitized") || desc.toLowerCase().contains("capped"),
                "inspect tool description should mention sanitized/capped outerHTML: " + desc);
    }

    @Test
    public void testRedactBase64DataUrisHelper()
    {
        final String jpegPayload = "A".repeat(67_412);
        final String inputImg = "<img src=\"data:image/jpeg;base64," + jpegPayload + "\" alt=\"Photo\">";
        final String redactedImg = BrowserToolProvider.redactBase64DataUris(inputImg);
        Assertions.assertEquals("<img src=\"data:image/jpeg;base64,[omitted 67412 chars]\" alt=\"Photo\">", redactedImg);

        // SVG with charset parameter + empty mime type + CSS url() + multiline base64
        final String svgPayload = "PHN2Zz4=" + "\n  " + "PC9zdmc+";
        final String complexInput = "<div style=\"background:url('data:image/png;base64,iVBORw0KGgo=')\">"
                + "<img src=\"data:image/svg+xml;charset=utf-8;base64," + svgPayload + "\">"
                + "<img src=\"data:;base64,YWJjZA==\">"
                + "</div>";
        final String complexRedacted = BrowserToolProvider.redactBase64DataUris(complexInput);
        Assertions.assertTrue(complexRedacted.contains("url('data:image/png;base64,[omitted 12 chars]')"), complexRedacted);
        Assertions.assertTrue(complexRedacted.contains("data:image/svg+xml;charset=utf-8;base64,[omitted " + svgPayload.length() + " chars]"),
                complexRedacted);
        Assertions.assertTrue(complexRedacted.contains("data:;base64,[omitted 8 chars]"), complexRedacted);

        // srcset with descriptors (1x / 2x) must NOT swallow the whitespace or descriptors
        final String srcsetInput = "<img srcset=\"data:image/jpeg;base64,AAAA 1x, data:image/jpeg;base64,BBBBBB 2x\">";
        final String srcsetRedacted = BrowserToolProvider.redactBase64DataUris(srcsetInput);
        Assertions.assertEquals(
                "<img srcset=\"data:image/jpeg;base64,[omitted 4 chars] 1x, data:image/jpeg;base64,[omitted 6 chars] 2x\">",
                srcsetRedacted);

        // Non-base64 URLs, data-* attributes, plain data URIs, and already-redacted strings remain untouched
        final String untouched = "<div data-testid=\"card\" data-base64=\"not-a-uri\">"
                + "<img src=\"https://cdn.example.com/a.jpg\" alt=\"ok\">"
                + "<a href=\"data:text/plain,hello%20world\">link</a>"
                + "<span>data:image/jpeg;base64,[omitted 67412 chars]</span>"
                + "</div>";
        Assertions.assertEquals(untouched, BrowserToolProvider.redactBase64DataUris(untouched));
        Assertions.assertEquals(complexRedacted, BrowserToolProvider.redactBase64DataUris(complexRedacted),
                "Redaction must be idempotent");
    }

    @Test
    public void testInspectBrowserRedactsBase64AndPreservesLiveDom() throws Exception
    {
        Configuration.browser = "chrome";
        Configuration.headless = true;
        Selenide.open("about:blank");

        final String bigBase64 = "B".repeat(70_000);
        Selenide.executeJavaScript(
                "document.body.innerHTML = '<div id=\"editor\"><img id=\"preview\" alt=\"Puzzle Preview\" data-slot=\"1\"></div>';"
                        + "document.getElementById('preview').setAttribute('src', 'data:image/jpeg;base64,' + arguments[0]);",
                bigBase64);

        final AiTool inspectTool = this.registry.getTool("inspect").orElseThrow();
        final ToolResult result = inspectTool.execute(
                new ToolCall("call-inspect-b64", "inspect", MAPPER.createObjectNode().put("selector", "#editor")),
                null);

        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        final JsonNode json = MAPPER.readTree(result.content());
        final String outerHtml = json.path("outerHTML").asText();

        Assertions.assertTrue(outerHtml.contains("data:image/jpeg;base64,[omitted 70000 chars]"), outerHtml);
        Assertions.assertTrue(outerHtml.contains("alt=\"Puzzle Preview\""), outerHtml);
        Assertions.assertTrue(outerHtml.contains("data-slot=\"1\""), outerHtml);
        Assertions.assertTrue(outerHtml.length() < 500, "Sanitized outerHTML should be compact, was " + outerHtml.length());
        Assertions.assertTrue(json.path("originalOuterHtmlLength").asInt() > 70_000);
        Assertions.assertFalse(json.path("truncated").asBoolean(),
                "Redacted outerHTML fits under cap so truncated should be false");

        // Verify live DOM was NOT mutated by clone sanitization
        final Long liveSrcLength = Selenide.executeJavaScript(
                "return document.getElementById('preview').getAttribute('src').length;");
        Assertions.assertNotNull(liveSrcLength);
        Assertions.assertTrue(liveSrcLength > 70_000L, "Live DOM img src must remain intact, was " + liveSrcLength);
    }

    @Test
    public void testInspectBrowserStripsScriptsStylesSvgVectorsAndPictureSources() throws Exception
    {
        Configuration.browser = "chrome";
        Configuration.headless = true;
        Selenide.open("about:blank");

        final String megaPath = "M0 0 " + "L10 20 ".repeat(800);
        final String megaStyle = "display: block; " + "--var-x: 1px; ".repeat(60);
        final String megaState = "{\"items\":[" + "\"entry\",".repeat(350) + "\"end\"]}";
        final String megaImgSrcset = "https://cdn.example.com/400.jpg 400w, https://cdn.example.com/800.jpg 800w, "
                + "https://cdn.example.com/1200.jpg 1200w, https://cdn.example.com/1600.jpg 1600w";

        Selenide.executeJavaScript(
                "var root = document.createElement('div');"
                        + "root.setAttribute('data-testid', 'cockpit-xpdp');"
                        + "root.setAttribute('data-state', arguments[2]);"
                        + "root.innerHTML = '"
                        + "<script>window.__BIG_STATE__ = \"x\".repeat(50000);</script>"
                        + "<style>.pdp { background: red; }</style>"
                        + "<noscript><div>Fallback</div></noscript>"
                        + "<!-- SSR hydration comment -->"
                        + "<picture>"
                        + "  <source media=\"(min-width:1024px)\" srcset=\"https://cdn.example.com/1024.webp 1024w, https://cdn.example.com/2048.webp 2048w\">"
                        + "  <img id=\"main-img\" src=\"https://cdn.example.com/main.jpg\" alt=\"Highchair\">"
                        + "</picture>"
                        + "<img id=\"short-lazy-img\" srcset=\"https://cdn.example.com/thumb.jpg 1x\" alt=\"Thumb\">"
                        + "<svg class=\"icon-cart\" aria-label=\"Cart\" data-testid=\"svg-cart\"><title>Cart Icon</title><g><path></path></g></svg>"
                        + "<div id=\"hidden-drawer\" style=\"display: none;\" data-custom=\"keep-me\">Hidden Content</div>"
                        + "<div id=\"huge-style\">Styled</div>"
                        + "<button data-testid=\"whats-included\">Was gehört dazu?</button>';"
                        + "root.querySelector('#main-img').setAttribute('srcset', arguments[3]);"
                        + "root.querySelector('path').setAttribute('d', arguments[0]);"
                        + "root.querySelector('#huge-style').setAttribute('style', arguments[1]);"
                        + "document.body.innerHTML = '';"
                        + "document.body.appendChild(root);",
                megaPath, megaStyle, megaState, megaImgSrcset);

        final AiTool inspectTool = this.registry.getTool("inspect").orElseThrow();
        final ToolResult result = inspectTool.execute(
                new ToolCall("call-inspect-pdp", "inspect",
                        MAPPER.createObjectNode().put("selector", "[data-testid=\"cockpit-xpdp\"]")),
                null);

        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        final JsonNode json = MAPPER.readTree(result.content());
        final String outerHtml = json.path("outerHTML").asText();

        Assertions.assertFalse(outerHtml.contains("<script"), outerHtml);
        Assertions.assertFalse(outerHtml.contains("<style"), outerHtml);
        Assertions.assertFalse(outerHtml.contains("<noscript"), outerHtml);
        Assertions.assertFalse(outerHtml.contains("SSR hydration comment"), outerHtml);
        Assertions.assertFalse(outerHtml.contains("<source"), outerHtml);
        Assertions.assertFalse(outerHtml.contains("<path"), outerHtml);
        Assertions.assertFalse(outerHtml.contains("M0 0 L10 20"), outerHtml);

        Assertions.assertTrue(outerHtml.contains("src=\"https://cdn.example.com/main.jpg\""), outerHtml);
        Assertions.assertTrue(outerHtml.contains("alt=\"Highchair\""), outerHtml);
        Assertions.assertTrue(outerHtml.contains("[omitted "), outerHtml);
        Assertions.assertTrue(outerHtml.contains("https://cdn.example.com/thumb.jpg 1x"),
                "Short srcset on lazy image without src should be preserved: " + outerHtml);
        Assertions.assertTrue(outerHtml.contains("class=\"icon-cart\""), outerHtml);
        Assertions.assertTrue(outerHtml.contains("aria-label=\"Cart\""), outerHtml);
        Assertions.assertTrue(outerHtml.contains("data-testid=\"svg-cart\""), outerHtml);
        Assertions.assertTrue(outerHtml.contains("<title>Cart Icon</title>"), outerHtml);
        Assertions.assertTrue(outerHtml.contains("<!-- svg vector content omitted -->"), outerHtml);

        // Hidden elements and custom attributes MUST remain visible to inspect (unlike PageAnalyzer)
        Assertions.assertTrue(outerHtml.contains("id=\"hidden-drawer\""), outerHtml);
        Assertions.assertTrue(outerHtml.contains("display: none;"), outerHtml);
        Assertions.assertTrue(outerHtml.contains("data-custom=\"keep-me\""), outerHtml);

        // Oversized style and data-state attributes must be shortened
        Assertions.assertTrue(outerHtml.contains("data-state=\""), outerHtml);
        Assertions.assertFalse(outerHtml.contains(megaState), outerHtml);
        Assertions.assertFalse(outerHtml.contains(megaStyle), outerHtml);

        // Target button at bottom of PDP container must survive within budget
        Assertions.assertTrue(outerHtml.contains("Was gehört dazu?"), outerHtml);
        Assertions.assertFalse(json.path("truncated").asBoolean(),
                "Sanitized PDP wrapper should fit well under the 16 KB cap");
    }

    @Test
    public void testInspectBrowserEnforcesHardCapsOnOuterHtmlAndText() throws Exception
    {
        Configuration.browser = "chrome";
        Configuration.headless = true;
        Selenide.open("about:blank");

        Selenide.executeJavaScript(
                "var c = document.createElement('div');"
                        + "c.id = 'huge-list';"
                        + "for (var i = 0; i < 400; i++) {"
                        + "  var row = document.createElement('div');"
                        + "  row.className = 'item-row';"
                        + "  row.setAttribute('data-index', String(i));"
                        + "  row.textContent = 'Catalog row item number ' + i + ' with descriptive label text';"
                        + "  c.appendChild(row);"
                        + "}"
                        + "document.body.innerHTML = '';"
                        + "document.body.appendChild(c);");

        final AiTool inspectTool = this.registry.getTool("inspect").orElseThrow();
        final ToolResult result = inspectTool.execute(
                new ToolCall("call-inspect-cap", "inspect", MAPPER.createObjectNode().put("selector", "#huge-list")),
                null);

        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        final JsonNode json = MAPPER.readTree(result.content());
        final String outerHtml = json.path("outerHTML").asText();
        final String text = json.path("text").asText();

        Assertions.assertTrue(json.path("truncated").asBoolean(), "Oversized inspect output must set truncated=true");
        Assertions.assertTrue(json.path("originalOuterHtmlLength").asInt() > BrowserToolProvider.MAX_INSPECT_OUTER_HTML_CHARS);
        Assertions.assertTrue(outerHtml.contains("... [truncated, total "), outerHtml);
        Assertions.assertTrue(outerHtml.length() <= BrowserToolProvider.MAX_INSPECT_OUTER_HTML_CHARS + 64,
                "outerHTML length exceeded cap: " + outerHtml.length());
        Assertions.assertTrue(text.contains("... [truncated, total "), text);
        Assertions.assertTrue(text.length() <= BrowserToolProvider.MAX_INSPECT_TEXT_CHARS + 64,
                "text length exceeded cap: " + text.length());
        Assertions.assertTrue(json.path("note").asText().contains("query_dom"),
                "Truncation note should suggest narrower selector or query_dom: " + json.path("note").asText());
    }

    @Test
    public void testQueryDomRedactsBase64BeforeTruncation() throws Exception
    {
        Configuration.browser = "chrome";
        Configuration.headless = true;
        Selenide.open("about:blank");

        final String bigPng = "C".repeat(5_000);
        Selenide.executeJavaScript(
                "document.body.innerHTML = '<div class=\"slot\"><img id=\"slot-img\" alt=\"Slot 1\" data-testid=\"upload-slot-1\"></div>';"
                        + "document.getElementById('slot-img').setAttribute('src', 'data:image/png;base64,' + arguments[0]);",
                bigPng);

        final AiTool queryDomTool = this.registry.getTool("query_dom").orElseThrow();
        final ToolResult result = queryDomTool.execute(
                new ToolCall("call-qdom-b64", "query_dom", MAPPER.createObjectNode().put("selector", "img")),
                null);

        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        final JsonNode json = MAPPER.readTree(result.content());
        Assertions.assertEquals(1, json.path("matchCount").asInt());
        final String outerHtml = json.path("matches").get(0).path("outerHtml").asText();

        Assertions.assertTrue(outerHtml.contains("data:image/png;base64,[omitted 5000 chars]"), outerHtml);
        Assertions.assertTrue(outerHtml.contains("alt=\"Slot 1\""), outerHtml);
        Assertions.assertTrue(outerHtml.contains("data-testid=\"upload-slot-1\""), outerHtml);

        final Matcher m = Pattern.compile("\\[omitted 5000 chars\\]").matcher(outerHtml);
        Assertions.assertTrue(m.find(), outerHtml);
    }

    @Test
    public void testInspectBrowserSanitizesSpaAndNamespacedAttributesWithoutInvalidCharacterError() throws Exception
    {
        Configuration.browser = "chrome";
        Configuration.headless = true;
        Selenide.open("about:blank");

        final String bigAttr = "handler_" + "x".repeat(1_200);
        final String bigBase64 = "D".repeat(2_000);
        // HTML parser accepts SPA template attributes (@click, [ngStyle], (click), *ngIf) which Element.setAttribute rejects
        Selenide.executeJavaScript(
                "document.body.innerHTML = '<div id=\"spa-root\">"
                        + "<button id=\"spa-btn\" @click=\"\" [ngStyle]=\"\" (click)=\"\" *ngIf=\"true\">Go</button>"
                        + "<svg viewBox=\"0 0 10 10\"><a id=\"svg-link\" xlink:href=\"data:image/png;base64," + bigBase64 + "\">Link</a></svg>"
                        + "</div>';"
                        + "var btn = document.getElementById('spa-btn');"
                        + "for (var i = 0; i < btn.attributes.length; i++) {"
                        + "  var n = btn.attributes[i].name;"
                        + "  if (n === '@click' || n === '[ngstyle]' || n === '(click)') {"
                        + "    btn.attributes[i].value = arguments[0];"
                        + "  }"
                        + "}",
                bigAttr);

        final AiTool inspectTool = this.registry.getTool("inspect").orElseThrow();
        final ToolResult result = inspectTool.execute(
                new ToolCall("call-inspect-spa", "inspect", MAPPER.createObjectNode().put("selector", "#spa-root")),
                null);

        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status(), result.content());
        final JsonNode json = MAPPER.readTree(result.content());
        final String outerHtml = json.path("outerHTML").asText();
        Assertions.assertTrue(outerHtml.contains("[omitted "), outerHtml);
        Assertions.assertFalse(outerHtml.contains(bigAttr), outerHtml);
        Assertions.assertTrue(outerHtml.contains("data:image/png;base64,[omitted 2000 chars]"), outerHtml);
        Assertions.assertFalse(outerHtml.contains(bigBase64), outerHtml);
    }

    @Test
    public void testHoverAndFillFormMissingArgsReturnStructuredErrorStatus() throws Exception
    {
        final AiTool fillFormTool = this.registry.getTool("fill_form").orElseThrow();
        final ToolResult missingFieldsRes = fillFormTool.execute(
                new ToolCall("call-ff-1", "fill_form", MAPPER.createObjectNode()),
                null);
        Assertions.assertEquals(ToolResult.Status.ERROR, missingFieldsRes.status());
        Assertions.assertEquals("ERROR", MAPPER.readTree(missingFieldsRes.content()).path("status").asText());

        final ToolResult emptyFieldsRes = fillFormTool.execute(
                new ToolCall("call-ff-2", "fill_form", MAPPER.createObjectNode().set("fields", MAPPER.createArrayNode())),
                null);
        Assertions.assertEquals(ToolResult.Status.ERROR, emptyFieldsRes.status());
        Assertions.assertEquals("ERROR", MAPPER.readTree(emptyFieldsRes.content()).path("status").asText());

        final AiTool hoverTool = this.registry.getTool("hover").orElseThrow();
        final ToolResult hoverRes = hoverTool.execute(
                new ToolCall("call-hov-1", "hover", MAPPER.createObjectNode()),
                null);
        Assertions.assertEquals(ToolResult.Status.ERROR, hoverRes.status());
        Assertions.assertEquals("ERROR", MAPPER.readTree(hoverRes.content()).path("status").asText());
    }

    @Test
    public void testQueryDomReportsZeroHeightEmptyWrapperAsHiddenAndNonZeroElementAsVisible() throws Exception
    {
        Configuration.browser = "chrome";
        Configuration.headless = true;
        Selenide.open("about:blank");

        Selenide.executeJavaScript(
                "document.body.innerHTML = '"
                        + "<div class=\"js-cookies\" style=\"width: 1500px; height: 0px;\"></div>"
                        + "<div class=\"js-cookies-visible\" style=\"width: 200px; height: 40px;\">Visible Banner</div>"
                        + "';");

        final AiTool queryDomTool = this.registry.getTool("query_dom").orElseThrow();
        final ToolResult result = queryDomTool.execute(
                new ToolCall("call-qdom-zero-area", "query_dom",
                        MAPPER.createObjectNode().put("selector", "[class*='cookies']")),
                null);

        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status(), result.content());
        final JsonNode json = MAPPER.readTree(result.content());
        final JsonNode matches = json.path("matches");
        Assertions.assertEquals(2, matches.size(), result.content());

        boolean sawEmptyWrapperHidden = false;
        boolean sawVisibleBanner = false;
        for (final JsonNode match : matches)
        {
            final String selector = match.path("selector").asText();
            if (selector.contains("js-cookies-visible"))
            {
                sawVisibleBanner = match.path("visible").asBoolean();
            }
            else if (selector.contains("js-cookies"))
            {
                sawEmptyWrapperHidden = !match.path("visible").asBoolean();
            }
        }
        Assertions.assertTrue(sawEmptyWrapperHidden, "Zero-height empty wrapper must report visible=false: " + result.content());
        Assertions.assertTrue(sawVisibleBanner, "Non-zero banner must report visible=true: " + result.content());
    }
}
