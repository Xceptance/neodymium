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
package org.neodymium.ai.executor.selenide;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.executor.selenide.frame.FrameContextManager;
import org.neodymium.ai.model.ContextLevel;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.WebDriverRunner;
import com.sun.net.httpserver.HttpServer;

/**
 * Reproducing headless-browser tests for GitLab Issue #235 verifying open Shadow DOM
 * traversal in {@code ai-scripts/neodymium-dom-helpers.js} and {@link PageAnalyzer}.
 *
 * @author AI-generated: Claude 4.6 Sonnet
 * @author Xceptance GmbH 2026
 */
public class ShadowDomCaptureAndHelpersTest
{
    private String originalBrowser;

    private boolean originalHeadless;

    @BeforeEach
    public void setUp()
    {
        this.originalBrowser = Configuration.browser;
        this.originalHeadless = Configuration.headless;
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

    private static String loadDomHelpersScript() throws IOException
    {
        try (final InputStream in = ShadowDomCaptureAndHelpersTest.class.getClassLoader()
                .getResourceAsStream("ai-scripts/neodymium-dom-helpers.js"))
        {
            Assertions.assertNotNull(in, "ai-scripts/neodymium-dom-helpers.js must exist on classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testDomHelpersGetElementIndexDistinguishesDirectShadowRootChildren() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>DOM Helpers Shadow Index</title></head>
            <body>
              <multi-input-host id="multi-host"></multi-input-host>
              <script>
                class MultiInputHost extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<input type="text" placeholder="First"><input type="text" placeholder="Second">';
                  }
                }
                customElements.define('multi-input-host', MultiInputHost);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final WebDriver driver = WebDriverRunner.getWebDriver();
        final String helpersJs = loadDomHelpersScript();
        final Map<String, Object> result = (Map<String, Object>) ((JavascriptExecutor) driver).executeScript(
                helpersJs + "\n"
                        + "const host = document.getElementById('multi-host');\n"
                        + "const inputs = host.shadowRoot.querySelectorAll('input');\n"
                        + "return {\n"
                        + "  idx0: getElementIndex(inputs[0]),\n"
                        + "  idx1: getElementIndex(inputs[1]),\n"
                        + "  fp0: fingerprint(inputs[0]),\n"
                        + "  fp1: fingerprint(inputs[1])\n"
                        + "};");

        final int idx0 = ((Number) result.get("idx0")).intValue();
        final int idx1 = ((Number) result.get("idx1")).intValue();
        final String fp0 = (String) result.get("fp0");
        final String fp1 = (String) result.get("fp1");

        Assertions.assertEquals(0, idx0, "First direct ShadowRoot child must have index 0");
        Assertions.assertEquals(1, idx1, "Second direct ShadowRoot child must have index 1");
        Assertions.assertNotEquals(fp0, fp1, "Sibling direct ShadowRoot children must produce distinct fingerprints");
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testDomHelpersGetAncestorPathCrossesShadowRootBoundaryToHost() throws Exception
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>DOM Helpers Shadow Ancestor Path</title></head>
            <body>
              <div class="billing-section">
                <address-widget class="billing-widget"></address-widget>
              </div>
              <div class="shipping-section">
                <address-widget class="shipping-widget"></address-widget>
              </div>
              <script>
                class AddressWidget extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<div class="field-wrap"><input type="text"></div>';
                  }
                }
                customElements.define('address-widget', AddressWidget);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final WebDriver driver = WebDriverRunner.getWebDriver();
        final String helpersJs = loadDomHelpersScript();
        final Map<String, Object> result = (Map<String, Object>) ((JavascriptExecutor) driver).executeScript(
                helpersJs + "\n"
                        + "const billingInput = document.querySelector('.billing-widget').shadowRoot.querySelector('input');\n"
                        + "const shippingInput = document.querySelector('.shipping-widget').shadowRoot.querySelector('input');\n"
                        + "return {\n"
                        + "  pathBilling: getAncestorPath(billingInput),\n"
                        + "  pathShipping: getAncestorPath(shippingInput),\n"
                        + "  fpBilling: fingerprint(billingInput),\n"
                        + "  fpShipping: fingerprint(shippingInput),\n"
                        + "  rootCount: collectOpenShadowRoots(document).length\n"
                        + "};");

        final String pathBilling = (String) result.get("pathBilling");
        final String pathShipping = (String) result.get("pathShipping");
        final String fpBilling = (String) result.get("fpBilling");
        final String fpShipping = (String) result.get("fpShipping");
        final int rootCount = ((Number) result.get("rootCount")).intValue();

        Assertions.assertEquals(3, rootCount,
                "collectOpenShadowRoots(document) must collect document plus both open shadowRoots");
        Assertions.assertTrue(pathBilling.contains("address-widget.billing-widget"),
                "Ancestor path must cross ShadowRoot to host .billing-widget, got: " + pathBilling);
        Assertions.assertTrue(pathShipping.contains("address-widget.shipping-widget"),
                "Ancestor path must cross ShadowRoot to host .shipping-widget, got: " + pathShipping);
        Assertions.assertNotEquals(pathBilling, pathShipping,
                "Inputs inside distinct shadow hosts must have distinct ancestor paths");
        Assertions.assertNotEquals(fpBilling, fpShipping,
                "Inputs inside distinct shadow hosts must have distinct fingerprints");
    }

    @Test
    public void testPageAnalyzerCapturesShadowInputInsideDisplayContentsWrapperAndSlotFallback()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Display Contents and Slot</title></head>
            <body>
              <div id="field::address" role="presentation">
                <label id="field::address::label">Adresse, Stadt oder Postleitzahl eingeben</label>
                <div class="css-1fwj5cs" style="display: contents;">
                  <place-autocomplete-host id="places-host"></place-autocomplete-host>
                </div>
              </div>
              <script>
                class PlaceAutocompleteHost extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = `
                      <div class="shadow-contents-wrap" style="display: contents;">
                        <input id="shadow-address-input" type="text" placeholder="Adresse, Stadt oder Postleitzahl eingeben" style="width: 280px; height: 34px;">
                      </div>
                      <slot name="fallback-action">
                        <input id="slot-fallback-input" type="text" placeholder="Fallback Postal Code" style="width: 180px; height: 32px;">
                      </slot>
                    `;
                  }
                }
                customElements.define('place-autocomplete-host', PlaceAutocompleteHost);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final PageAnalyzer analyzer = new PageAnalyzer(WebDriverRunner.getWebDriver());
        final String standardDom = analyzer.captureSimplifiedDom(ContextLevel.STANDARD);
        final String leanDom = analyzer.captureSimplifiedDom(ContextLevel.LEAN);

        Assertions.assertNotNull(standardDom);
        Assertions.assertNotNull(leanDom);

        Assertions.assertTrue(standardDom.contains("shadow-address-input")
                && standardDom.contains("Adresse, Stadt oder Postleitzahl eingeben"),
                "STANDARD DOM must capture shadow input inside display: contents wrappers: " + standardDom);
        Assertions.assertTrue(standardDom.contains("slot-fallback-input")
                && standardDom.contains("Fallback Postal Code"),
                "STANDARD DOM must capture fallback input inside <slot>: " + standardDom);

        Assertions.assertTrue(leanDom.contains("shadow-address-input"),
                "LEAN DOM must capture shadow input inside display: contents wrappers: " + leanDom);
        Assertions.assertTrue(leanDom.contains("slot-fallback-input"),
                "LEAN DOM must capture fallback input inside <slot>: " + leanDom);
    }

    @Test
    public void testPageAnalyzerCapturesShadowFormInputInsideDisplayContentsChild()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Form Input</title></head>
            <body>
              <form id="locator-form">
                <address-form-widget id="form-widget"></address-form-widget>
              </form>
              <script>
                class AddressFormWidget extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = `
                      <div class="shadow-field-wrap" style="display: contents;">
                        <input id="form-shadow-input" name="address" type="text" placeholder="City or ZIP" style="width: 260px; height: 32px;">
                      </div>
                    `;
                  }
                }
                customElements.define('address-form-widget', AddressFormWidget);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final PageAnalyzer analyzer = new PageAnalyzer(WebDriverRunner.getWebDriver());
        final String standardDom = analyzer.captureSimplifiedDom(ContextLevel.STANDARD);
        final String minimalDom = analyzer.captureSimplifiedDom(ContextLevel.MINIMAL);

        Assertions.assertTrue(standardDom.contains("form-shadow-input") && standardDom.contains("City or ZIP"),
                "STANDARD DOM must capture shadow input inside light-DOM <form>: " + standardDom);
        Assertions.assertTrue(minimalDom.contains("form-shadow-input") && minimalDom.contains("City or ZIP"),
                "MINIMAL DOM must capture shadow input inside light-DOM <form>: " + minimalDom);
    }

    @Test
    public void testPageAnalyzerCapturesDataParentTextAcrossShadowBoundaryForDuplicateShadowButtons()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Parent Text Disambiguation</title></head>
            <body>
              <div class="store-card">
                <h3>Berlin Mitte Store</h3>
                <store-select-btn id="btn-berlin"></store-select-btn>
              </div>
              <div class="store-card">
                <h3>Munich Central Store</h3>
                <store-select-btn id="btn-munich"></store-select-btn>
              </div>
              <script>
                class StoreSelectBtn extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<button type="button" style="width: 90px; height: 30px;">Select</button>';
                  }
                }
                customElements.define('store-select-btn', StoreSelectBtn);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final WebDriver driver = WebDriverRunner.getWebDriver();
        final PageAnalyzer analyzer = new PageAnalyzer(driver);
        analyzer.captureSimplifiedDom(ContextLevel.STANDARD);

        final JavascriptExecutor js = (JavascriptExecutor) driver;
        final String berlinParentText = (String) js.executeScript(
                "return document.getElementById('btn-berlin').shadowRoot.querySelector('button').getAttribute('data-parent-text');");
        final String munichParentText = (String) js.executeScript(
                "return document.getElementById('btn-munich').shadowRoot.querySelector('button').getAttribute('data-parent-text');");

        Assertions.assertNotNull(berlinParentText, "Berlin shadow button must receive data-parent-text");
        Assertions.assertTrue(berlinParentText.contains("Berlin Mitte Store"),
                "Berlin shadow button data-parent-text must reference Berlin Mitte Store, got: " + berlinParentText);

        Assertions.assertNotNull(munichParentText, "Munich shadow button must receive data-parent-text");
        Assertions.assertTrue(munichParentText.contains("Munich Central Store"),
                "Munich shadow button data-parent-text must reference Munich Central Store, got: " + munichParentText);
    }

    @Test
    public void testPageAnalyzerCapturesIframeInsideOpenShadowDom() throws IOException
    {
        final String frameHtml = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow Frame</title></head>
            <body>
              <button id="frame-shadow-btn" type="button" style="width: 180px; height: 32px;">Inside Shadow Iframe</button>
            </body>
            </html>
            """;
        final String indexHtml = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Iframe Host</title></head>
            <body>
              <h1 id="light-heading">Map Shell</h1>
              <embedded-map-widget id="map-widget"></embedded-map-widget>
              <script>
                class EmbeddedMapWidget extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<iframe id="shadow-frame" src="/frame.html" style="width: 300px; height: 150px;"></iframe>';
                  }
                }
                customElements.define('embedded-map-widget', EmbeddedMapWidget);
              </script>
            </body>
            </html>
            """;

        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        registerHtmlRoute(server, "/index.html", indexHtml);
        registerHtmlRoute(server, "/frame.html", frameHtml);
        server.start();
        try
        {
            Configuration.browser = "chrome";
            Configuration.headless = true;
            Selenide.open("http://127.0.0.1:" + server.getAddress().getPort() + "/index.html");

            final WebDriver driver = WebDriverRunner.getWebDriver();
            final JavascriptExecutor js = (JavascriptExecutor) driver;

            final boolean frameReady = awaitCondition(
                    js,
                    "const f = document.getElementById('map-widget').shadowRoot.getElementById('shadow-frame');"
                            + "return !!(f && f.contentDocument && f.contentDocument.getElementById('frame-shadow-btn'));",
                    5_000L);
            Assertions.assertTrue(frameReady, "Same-origin iframe inside shadowRoot must finish loading");

            final Object frameHref = js.executeScript(
                    "return document.getElementById('map-widget').shadowRoot.getElementById('shadow-frame').contentWindow.location.href;");
            Assertions.assertNotNull(frameHref, "Same-origin iframe must have accessible contentWindow.location.href");

            final PageAnalyzer analyzer = new PageAnalyzer(driver);
            final String standardDom = analyzer.captureSimplifiedDom(ContextLevel.STANDARD);

            Assertions.assertTrue(standardDom.contains("Map Shell"),
                    "STANDARD DOM must capture light-DOM content on host page: " + standardDom);
            Assertions.assertTrue(standardDom.contains("frame-shadow-btn"),
                    "STANDARD DOM must traverse into iframe hosted inside open shadowRoot: " + standardDom);
            Assertions.assertTrue(standardDom.contains("Inside Shadow Iframe"),
                    "STANDARD DOM must include button text from iframe hosted inside open shadowRoot: " + standardDom);
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testPageAnalyzerDisambiguatesDuplicateIdIframesAcrossShadowHosts() throws IOException
    {
        final String frameHtmlA = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow Frame A</title></head>
            <body>
              <button id="btn-frame-a" type="button" style="width: 180px; height: 32px;">Alpha Frame Button</button>
            </body>
            </html>
            """;
        final String frameHtmlB = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow Frame B</title></head>
            <body>
              <button id="btn-frame-b" type="button" style="width: 180px; height: 32px;">Beta Frame Button</button>
            </body>
            </html>
            """;
        final String indexHtml = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Duplicate Shadow Iframe IDs</title></head>
            <body>
              <embedded-map-widget id="map-a" data-variant="a"></embedded-map-widget>
              <embedded-map-widget id="map-b" data-variant="b"></embedded-map-widget>
              <script>
                class EmbeddedMapWidget extends HTMLElement {
                  connectedCallback() {
                    if (this.shadowRoot) return;
                    const variant = this.getAttribute('data-variant');
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<div id="dup-wrap"><iframe id="shadow-frame" src="/frame.html?variant='
                      + variant + '" style="width: 300px; height: 150px;"></iframe></div>';
                  }
                }
                customElements.define('embedded-map-widget', EmbeddedMapWidget);
              </script>
            </body>
            </html>
            """;

        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        registerHtmlRoute(server, "/index.html", indexHtml);
        server.createContext("/frame.html", exchange -> {
            final String query = exchange.getRequestURI().getQuery();
            final String responseHtml = (query != null && query.contains("variant=b")) ? frameHtmlB : frameHtmlA;
            final byte[] body = responseHtml.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, body.length);
            try (final OutputStream out = exchange.getResponseBody())
            {
                out.write(body);
            }
        });
        server.start();
        try
        {
            Configuration.browser = "chrome";
            Configuration.headless = true;
            Selenide.open("http://127.0.0.1:" + server.getAddress().getPort() + "/index.html");

            final WebDriver driver = WebDriverRunner.getWebDriver();
            final JavascriptExecutor js = (JavascriptExecutor) driver;

            final boolean bothFramesReady = awaitCondition(
                    js,
                    "const fa = document.getElementById('map-a').shadowRoot.getElementById('shadow-frame');"
                            + "const fb = document.getElementById('map-b').shadowRoot.getElementById('shadow-frame');"
                            + "return !!(fa && fa.contentDocument && fa.contentDocument.getElementById('btn-frame-a')"
                            + " && fb && fb.contentDocument && fb.contentDocument.getElementById('btn-frame-b'));",
                    5_000L);
            Assertions.assertTrue(bothFramesReady, "Both shadow-hosted iframes must finish loading");

            final PageAnalyzer analyzer = new PageAnalyzer(driver);
            final String standardDom = analyzer.captureSimplifiedDom(ContextLevel.STANDARD);

            Assertions.assertTrue(standardDom.contains("btn-frame-a") && standardDom.contains("Alpha Frame Button"),
                    "STANDARD DOM must capture first duplicate-id shadow iframe content: " + standardDom);
            Assertions.assertTrue(standardDom.contains("btn-frame-b") && standardDom.contains("Beta Frame Button"),
                    "STANDARD DOM must capture second duplicate-id shadow iframe content: " + standardDom);
            Assertions.assertTrue(standardDom.contains("#map-a > div > iframe"),
                    "STANDARD DOM must disambiguate first shadow iframe path via host #map-a: " + standardDom);
            Assertions.assertTrue(standardDom.contains("#map-b > div > iframe"),
                    "STANDARD DOM must disambiguate second shadow iframe path via host #map-b: " + standardDom);
            Assertions.assertFalse(standardDom.contains("Frame: win_0:main >>> #shadow-frame)"),
                    "STANDARD DOM must not emit ambiguous non-unique #shadow-frame path: " + standardDom);
            Assertions.assertFalse(standardDom.contains("Frame: win_0:main >>> #dup-wrap > iframe)"),
                    "STANDARD DOM must not emit ambiguous non-unique #dup-wrap ancestor path: " + standardDom);

            try (final FrameContextManager.FrameScope ignored = FrameContextManager.enter(driver, "#map-a > div > iframe"))
            {
                Assertions.assertEquals(Boolean.TRUE,
                        js.executeScript("return document.getElementById('btn-frame-a') !== null && document.getElementById('btn-frame-b') === null;"),
                        "Emitted #map-a > div > iframe path must enter frame A");
            }

            try (final FrameContextManager.FrameScope ignored = FrameContextManager.enter(driver, "#map-b > div > iframe"))
            {
                Assertions.assertEquals(Boolean.TRUE,
                        js.executeScript("return document.getElementById('btn-frame-b') !== null && document.getElementById('btn-frame-a') === null;"),
                        "Emitted #map-b > div > iframe path must enter frame B");
            }
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    public void testPageAnalyzerSuppressesAssignedSlotFallbackWhileCapturingSlottedChild()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Shadow DOM Assigned Slot Suppression</title></head>
            <body>
              <slotted-panel-host id="slotted-host">
                <button id="slotted-btn" type="button" style="width: 140px; height: 32px;">Slotted Action</button>
              </slotted-panel-host>
              <script>
                class SlottedPanelHost extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = `
                      <div class="slot-wrapper">
                        <slot>
                          <button id="slot-fallback-btn" type="button" style="width: 140px; height: 32px;">Should Not Render</button>
                        </slot>
                      </div>
                    `;
                  }
                }
                customElements.define('slotted-panel-host', SlottedPanelHost);
              </script>
            </body>
            </html>
            """;
        openBase64Html(html);

        final PageAnalyzer analyzer = new PageAnalyzer(WebDriverRunner.getWebDriver());
        final String standardDom = analyzer.captureSimplifiedDom(ContextLevel.STANDARD);
        final String leanDom = analyzer.captureSimplifiedDom(ContextLevel.LEAN);

        Assertions.assertNotNull(standardDom);
        Assertions.assertNotNull(leanDom);

        final int firstStdIdx = standardDom.indexOf("slotted-btn");
        Assertions.assertTrue(firstStdIdx >= 0 && standardDom.contains("Slotted Action"),
                "STANDARD DOM must capture assigned slotted light-DOM child: " + standardDom);
        Assertions.assertEquals(-1, standardDom.indexOf("slotted-btn", firstStdIdx + 1),
                "STANDARD DOM must capture slotted light-DOM child only once: " + standardDom);
        Assertions.assertFalse(standardDom.contains("slot-fallback-btn") || standardDom.contains("Should Not Render"),
                "STANDARD DOM must suppress fallback inside assigned <slot>: " + standardDom);

        final int firstLeanIdx = leanDom.indexOf("slotted-btn");
        Assertions.assertTrue(firstLeanIdx >= 0,
                "LEAN DOM must capture assigned slotted light-DOM child: " + leanDom);
        Assertions.assertEquals(-1, leanDom.indexOf("slotted-btn", firstLeanIdx + 1),
                "LEAN DOM must capture slotted light-DOM child only once: " + leanDom);
        Assertions.assertFalse(leanDom.contains("slot-fallback-btn") || leanDom.contains("Should Not Render"),
                "LEAN DOM must suppress fallback inside assigned <slot>: " + leanDom);
    }

    @Test
    public void testPageAnalyzerEmitsPlaywrightCompatibleIdSelectorForColonIdShadowIframe() throws IOException
    {
        final String frameHtml = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Colon ID Shadow Frame</title></head>
            <body>
              <button id="frame-shadow-btn" type="button" style="width: 180px; height: 32px;">Inside Colon ID Frame</button>
            </body>
            </html>
            """;
        final String indexHtml = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Colon ID Shadow DOM Iframe Host</title></head>
            <body>
              <embedded-map-widget id="field::map-host"></embedded-map-widget>
              <script>
                class EmbeddedMapWidget extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<iframe id="field::shadow-frame" src="/frame.html" style="width: 300px; height: 150px;"></iframe>';
                  }
                }
                customElements.define('embedded-map-widget', EmbeddedMapWidget);
              </script>
            </body>
            </html>
            """;

        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        registerHtmlRoute(server, "/index.html", indexHtml);
        registerHtmlRoute(server, "/frame.html", frameHtml);
        server.start();
        try
        {
            Configuration.browser = "chrome";
            Configuration.headless = true;
            Selenide.open("http://127.0.0.1:" + server.getAddress().getPort() + "/index.html");

            final WebDriver driver = WebDriverRunner.getWebDriver();
            final JavascriptExecutor js = (JavascriptExecutor) driver;

            final boolean frameReady = awaitCondition(
                    js,
                    "const f = document.getElementById('field::map-host').shadowRoot.getElementById('field::shadow-frame');"
                            + "return !!(f && f.contentDocument && f.contentDocument.getElementById('frame-shadow-btn'));",
                    5_000L);
            Assertions.assertTrue(frameReady, "Colon-ID iframe inside shadowRoot must finish loading");

            final PageAnalyzer analyzer = new PageAnalyzer(driver);
            final String standardDom = analyzer.captureSimplifiedDom(ContextLevel.STANDARD);

            Assertions.assertTrue(standardDom.contains("frame-shadow-btn") && standardDom.contains("Inside Colon ID Frame"),
                    "STANDARD DOM must capture content from colon-ID shadow iframe: " + standardDom);
            Assertions.assertTrue(standardDom.contains("[id='field::shadow-frame']"),
                    "STANDARD DOM must emit Playwright-compatible [id='field::shadow-frame'] frame selector: " + standardDom);
            Assertions.assertFalse(standardDom.contains("#field\\:\\:shadow-frame"),
                    "STANDARD DOM must not emit backslash-escaped #id selector unsupported by PlaywrightSelectorLexer: " + standardDom);

            try (final FrameContextManager.FrameScope ignored = FrameContextManager.enter(driver, "[id='field::shadow-frame']"))
            {
                Assertions.assertEquals(Boolean.TRUE,
                        js.executeScript("return document.getElementById('frame-shadow-btn') !== null;"),
                        "Emitted [id='field::shadow-frame'] selector must enter shadow iframe cleanly");
            }
        }
        finally
        {
            server.stop(0);
        }
    }

    private static boolean awaitCondition(final JavascriptExecutor js, final String script, final long timeoutMs)
    {
        final long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline)
        {
            if (Boolean.TRUE.equals(js.executeScript(script)))
            {
                return true;
            }
            try
            {
                Thread.sleep(25L);
            }
            catch (final InterruptedException e)
            {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    private static void registerHtmlRoute(final HttpServer server, final String path, final String html)
    {
        final byte[] body = html.getBytes(StandardCharsets.UTF_8);
        server.createContext(path, exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, body.length);
            try (final OutputStream out = exchange.getResponseBody())
            {
                out.write(body);
            }
        });
    }
}
