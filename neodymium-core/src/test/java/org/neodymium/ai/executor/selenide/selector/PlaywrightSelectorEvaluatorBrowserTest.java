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
package org.neodymium.ai.executor.selenide.selector;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.WebDriverRunner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

/**
 * Browser-backed integration tests for {@link PlaywrightSelectorEvaluatorLoader},
 * verifying transparent Shadow DOM piercing, text matching, and role evaluation.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
public class PlaywrightSelectorEvaluatorBrowserTest
{
    @BeforeEach
    public void setUp()
    {
        Configuration.headless = true;
        Configuration.browser = "chrome";

        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Playwright Selector Evaluator Test</title></head>
            <body>
              <div id="regular-container">
                <h2>Regular Light DOM Title</h2>
                <button id="regular-button" aria-label="Regular Action">Submit Order</button>
                <a href="index.html">VÉRLA.</a>
              </div>

              <!-- Custom Web Component with Open Shadow Root -->
              <c-custom-login id="login-comp"></c-custom-login>

              <script>
                class CustomLogin extends HTMLElement {
                  constructor() {
                    super();
                    const shadow = this.attachShadow({mode: 'open'});
                    shadow.innerHTML = `
                      <div class="login-wrapper">
                        <label for="shadow-user">Shadow User</label>
                        <input id="shadow-user" type="text" placeholder="Enter username">
                        <button class="shadow-login-btn" type="button">Log In Now</button>
                      </div>
                    `;
                  }
                }
                customElements.define('c-custom-login', CustomLogin);
              </script>
            </body>
            </html>
            """;

        Selenide.open("data:text/html;charset=utf-8," + html);
    }

    @AfterEach
    public void tearDown()
    {
        Selenide.closeWebDriver();
    }

    @Test
    public void testCssPiercesOpenShadowDom()
    {
        final WebDriver driver = WebDriverRunner.getWebDriver();
        final List<WebElement> results = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "button.shadow-login-btn");

        Assertions.assertEquals(1, results.size(), "Should find the button inside the shadow root");
        Assertions.assertEquals("Log In Now", results.get(0).getText().trim());
    }

    @Test
    public void testTextPiercesOpenShadowDom()
    {
        final WebDriver driver = WebDriverRunner.getWebDriver();
        final List<WebElement> results = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "text=Log In Now");

        Assertions.assertEquals(1, results.size(), "Should find button via text= inside shadow root");
        Assertions.assertEquals("button", results.get(0).getTagName().toLowerCase());
    }

    @Test
    public void testXPathDoesNotPierceShadowDom()
    {
        final WebDriver driver = WebDriverRunner.getWebDriver();
        final List<WebElement> results = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "xpath=//button[@class='shadow-login-btn']");

        Assertions.assertTrue(results.isEmpty(), "XPath must NOT pierce open shadow roots");
    }

    @Test
    public void testRoleSelectorInsideShadowDom()
    {
        final WebDriver driver = WebDriverRunner.getWebDriver();
        final List<WebElement> results = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "role=button[name=\"Log In Now\"]");

        Assertions.assertEquals(1, results.size(), "Should find button via role and computed accessible name in shadow DOM");
    }

    @Test
    public void testRoleHeadingInLightDom()
    {
        final WebDriver driver = WebDriverRunner.getWebDriver();
        final List<WebElement> results = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "role=heading[level=2]");

        Assertions.assertEquals(1, results.size());
        Assertions.assertEquals("Regular Light DOM Title", results.get(0).getText().trim());
    }

    @Test
    public void testVerlaLogoSelectorMatches()
    {
        final WebDriver driver = WebDriverRunner.getWebDriver();
        final List<WebElement> results = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "a[href=\"index.html\"]:contains(\"VÉRLA\")");

        Assertions.assertEquals(1, results.size(), "Should match VÉRLA link without bogus class errors");
        Assertions.assertEquals("VÉRLA.", results.get(0).getText().trim());
    }

    @Test
    public void testChainedSelectorWithCapture()
    {
        final WebDriver driver = WebDriverRunner.getWebDriver();
        final List<WebElement> results = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "*#login-comp >> button.shadow-login-btn");

        Assertions.assertEquals(1, results.size(), "Should capture the intermediate #login-comp element");
        Assertions.assertEquals("c-custom-login", results.get(0).getTagName().toLowerCase());
    }

    @Test
    public void testHasPseudoClass()
    {
        final WebDriver driver = WebDriverRunner.getWebDriver();
        final List<WebElement> results = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "div:has(#regular-button)");

        Assertions.assertEquals(1, results.size(), "Should find #regular-container containing the button");
        Assertions.assertEquals("regular-container", results.get(0).getAttribute("id"));
    }

    @Test
    public void testVisiblePseudoClass()
    {
        final WebDriver driver = WebDriverRunner.getWebDriver();
        final List<WebElement> results = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "button:visible");

        Assertions.assertEquals(2, results.size(), "Both the regular button and shadow login button are visible");
    }

    @Test
    public void testRightOfLayoutPseudoClass()
    {
        final WebDriver driver = WebDriverRunner.getWebDriver();
        final List<WebElement> results = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "a:right-of(#regular-button)");

        Assertions.assertEquals(1, results.size(), "Link should be located to the right of the button");
        Assertions.assertEquals("VÉRLA.", results.get(0).getText().trim());
    }

    @Test
    public void testTextIsExactMatchExcludesSubstrings()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"></head>
            <body>
              <div class="dropdown">
                <button class="size-btn" type="button" data-size="S">S</button>
                <button class="size-btn" type="button" data-size="L">L</button>
                <button class="size-btn" type="button" data-size="XL">XL</button>
              </div>
            </body>
            </html>
            """;
        Selenide.open("data:text/html;charset=utf-8," + html);
        final WebDriver driver = WebDriverRunner.getWebDriver();

        final List<WebElement> resultsL = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "button.size-btn:text-is(\"L\")");
        Assertions.assertEquals(1, resultsL.size(), "button.size-btn:text-is(\"L\") must match only 'L' and not 'XL'");
        Assertions.assertEquals("L", resultsL.get(0).getText().trim());

        final List<WebElement> resultsXL = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "button.size-btn:text-is(\"XL\")");
        Assertions.assertEquals(1, resultsXL.size(), "button.size-btn:text-is(\"XL\") must match 'XL'");
        Assertions.assertEquals("XL", resultsXL.get(0).getText().trim());

        final List<WebElement> resultsSingleQuote = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "button.size-btn:text-is('L')");
        Assertions.assertEquals(1, resultsSingleQuote.size(), "Single-quoted :text-is('L') must match 'L'");

        final List<WebElement> resultsExactText = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "button.size-btn:exact-text(\"L\")");
        Assertions.assertEquals(1, resultsExactText.size(), ":exact-text(\"L\") must match 'L'");
    }

    @Test
    public void testTextIsWithChildWrapper()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"></head>
            <body>
              <button id="wrapped-btn" type="button"><span>Submit Order</span></button>
            </body>
            </html>
            """;
        Selenide.open("data:text/html;charset=utf-8," + html);
        final WebDriver driver = WebDriverRunner.getWebDriver();

        final List<WebElement> results = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "button:text-is(\"Submit Order\")");
        Assertions.assertEquals(1, results.size(), "button:text-is must return button even when text is inside child <span>");
        Assertions.assertEquals("wrapped-btn", results.get(0).getAttribute("id"));
    }

    @Test
    public void testChainedHasTextNestedContainersExcludeParent()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"></head>
            <body>
              <div id="virtual-list-container" class="virtual-scroll-viewport">
                <div id="virtual-content" class="virtual-content">
                  <div class="virtual-item" id="item-38">
                    <div class="item-title">Product #38: Plasma Conduit</div>
                    <button id="select-product-38" class="select-btn">Select</button>
                  </div>
                  <div class="virtual-item" id="item-42">
                    <div class="item-title">Product #42: Quantum Sensor</div>
                    <button id="select-product-42" class="select-btn">Select</button>
                  </div>
                </div>
              </div>
            </body>
            </html>
            """;
        Selenide.open("data:text/html;base64," + Base64.getEncoder().encodeToString(html.getBytes(StandardCharsets.UTF_8)));
        final WebDriver driver = WebDriverRunner.getWebDriver();

        // 1. Verify specific class container matches item-42
        final List<WebElement> containerResults = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "div.virtual-item:has-text(\"Product #42\")");
        Assertions.assertEquals(1, containerResults.size(), "div.virtual-item:has-text should match only item-42");
        Assertions.assertEquals("item-42", containerResults.get(0).getAttribute("id"));

        // 2. Verify chained selector selects only item-42's Select button, never item-38 from ancestor container
        final List<WebElement> buttonResults = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "div:has-text(\"Product #42\") >> button:has-text(\"Select\")");
        Assertions.assertEquals(1, buttonResults.size(), "Chained selector must resolve only Product #42's button");
        Assertions.assertEquals("select-product-42", buttonResults.get(0).getAttribute("id"));

        // 3. Verify captured clause *div:has-text(...) prunes outer virtual-list-container and captures item-42
        final List<WebElement> capturedResults = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "*div:has-text(\"Product #42\") >> button:has-text(\"Select\")");
        Assertions.assertEquals(1, capturedResults.size(), "Captured container selector must resolve to item-42");
        Assertions.assertEquals("item-42", capturedResults.get(0).getAttribute("id"));
    }

    @Test
    public void testCssDescendantCombinatorPiercesShadowBoundary()
    {
        final WebDriver driver = WebDriverRunner.getWebDriver();

        // 1. Host in light DOM, descendant in shadow DOM
        final List<WebElement> results = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "c-custom-login .shadow-login-btn");
        Assertions.assertEquals(1, results.size(), "Should find button via host descendant combinator");
        Assertions.assertEquals("Log In Now", results.get(0).getText().trim());

        // 2. Host ID in light DOM, input in shadow DOM
        final List<WebElement> inputResults = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "#login-comp input");
        Assertions.assertEquals(1, inputResults.size(), "Should find input via host ID descendant combinator");
        Assertions.assertEquals("shadow-user", inputResults.get(0).getAttribute("id"));

        // 3. Child combinator across shadow boundary: host > direct shadow child
        final List<WebElement> wrapperResults = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "c-custom-login > .login-wrapper");
        Assertions.assertEquals(1, wrapperResults.size(), "Should find direct shadow child via child combinator");
        Assertions.assertEquals("login-wrapper", wrapperResults.get(0).getAttribute("class"));

        // 4. Multi-level combinator: host > wrapper button
        final List<WebElement> chainedResults = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "c-custom-login > .login-wrapper button");
        Assertions.assertEquals(1, chainedResults.size(), "Should find button through multi-level combinator across shadow root");
        Assertions.assertEquals("Log In Now", chainedResults.get(0).getText().trim());
    }

    @Test
    public void testTripleNestedShadowRootsCombinator()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"></head>
            <body>
              <c-portal id="portal-app"></c-portal>
              <script>
                class CInput extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({mode: 'open'});
                    shadow.innerHTML = '<div class="wrap"><input id="field-input" type="email"></div>';
                  }
                }
                customElements.define('c-input', CInput);

                class CStepper extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({mode: 'open'});
                    shadow.innerHTML = '<div class="form"><c-input id="email-field"></c-input></div>';
                  }
                }
                customElements.define('c-stepper', CStepper);

                class CPortal extends HTMLElement {
                  connectedCallback() {
                    const shadow = this.attachShadow({mode: 'open'});
                    shadow.innerHTML = '<div class="card"><c-stepper id="auth-stepper"></c-stepper></div>';
                  }
                }
                customElements.define('c-portal', CPortal);
              </script>
            </body>
            </html>
            """;
        Selenide.open("data:text/html;base64," + Base64.getEncoder().encodeToString(html.getBytes(StandardCharsets.UTF_8)));
        final WebDriver driver = WebDriverRunner.getWebDriver();

        // Query deep nested component and input inside it
        final List<WebElement> inputResults = PlaywrightSelectorEvaluatorLoader.evaluate(driver, "c-input#email-field input");
        Assertions.assertEquals(1, inputResults.size(), "Should find input in triple nested shadow roots");
        Assertions.assertEquals("field-input", inputResults.get(0).getAttribute("id"));
    }

    @Test
    public void testHasWithRelativeChildAndNestedTextIsAndHasText()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"></head>
            <body>
              <div id="page-wrapper">
                <div id="order-summary">
                  <h3>Order Summary</h3>
                  <div id="totals-list">
                    <div id="subtotal-row"><span>Subtotal</span><span>$59.99</span></div>
                    <div id="shipping-row"><span>Subtotal Discount</span><span>$0.00</span></div>
                    <div id="total-row"><span>Total</span><span>$59.99</span></div>
                  </div>
                </div>
              </div>
            </body>
            </html>
            """;
        final WebDriver driver = openBase64Html(html);

        final List<WebElement> subtotalAmount = evaluateViaPlaywrightBy(driver, "div:has(> span:text-is(\"Subtotal\")) > span:nth-child(2)");
        Assertions.assertEquals(1, subtotalAmount.size(), "Should match exact Subtotal amount span");
        Assertions.assertEquals("$59.99", subtotalAmount.get(0).getText().trim());

        final List<WebElement> subtotalRow = evaluateViaPlaywrightBy(driver, "div:has(> span:text-is(\"Subtotal\"))");
        Assertions.assertEquals(1, subtotalRow.size(), "Direct child > inside :has() must exclude ancestor wrappers and substring matches");
        Assertions.assertEquals("subtotal-row", subtotalRow.get(0).getAttribute("id"));

        final List<WebElement> summaryExact = evaluateViaPlaywrightBy(driver, "div:has(> h3:text-is(\"Order Summary\"))");
        Assertions.assertEquals(1, summaryExact.size(), "Should match only #order-summary with direct h3:text-is");
        Assertions.assertEquals("order-summary", summaryExact.get(0).getAttribute("id"));

        final List<WebElement> summaryHasText = evaluateViaPlaywrightBy(driver, "div:has(> h3:has-text(\"Order Summary\"))");
        Assertions.assertEquals(1, summaryHasText.size(), "Should match only #order-summary with direct h3:has-text");
        Assertions.assertEquals("order-summary", summaryHasText.get(0).getAttribute("id"));
    }

    @Test
    public void testHasWithNestedCombinatorsMultipleHasCommasAndQuotedParens()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"></head>
            <body>
              <div id="outer-container">
                <div id="summary-card">
                  <h3>Order Summary</h3>
                  <div id="rows-wrapper">
                    <div id="subtotal-row" class="summary-row"><span>Subtotal</span><span>$59.99</span></div>
                    <div id="discount-row" class="summary-row"><span>Discount (10%)</span><span>-$6.00</span></div>
                    <div id="note-row" class="summary-row"><span>Note: &quot;Final&quot;</span><span>Confirmed</span></div>
                  </div>
                  <section id="direct-section">
                    <div id="section-row"><span>Nested Item</span><span>$10.00</span></div>
                  </section>
                </div>
              </div>
            </body>
            </html>
            """;
        final WebDriver driver = openBase64Html(html);

        final List<WebElement> multiLevel = evaluateViaPlaywrightBy(driver, "div:has(> div > span:text-is(\"Subtotal\"))");
        Assertions.assertEquals(1, multiLevel.size(), "Multi-level relative child combinator inside :has() should match #rows-wrapper");
        Assertions.assertEquals("rows-wrapper", multiLevel.get(0).getAttribute("id"));

        final List<WebElement> doublyNested = evaluateViaPlaywrightBy(driver, "section:has(> div:has(> span:text-is(\"Nested Item\")))");
        Assertions.assertEquals(1, doublyNested.size(), "Doubly nested :has() should match #direct-section");
        Assertions.assertEquals("direct-section", doublyNested.get(0).getAttribute("id"));

        final List<WebElement> multipleHas = evaluateViaPlaywrightBy(driver, "div:has(> span:text-is(\"Subtotal\")):has(> span:text-is(\"$59.99\"))");
        Assertions.assertEquals(1, multipleHas.size(), "Multiple :has() clauses on one element should all be enforced");
        Assertions.assertEquals("subtotal-row", multipleHas.get(0).getAttribute("id"));

        final List<WebElement> commaBranches = evaluateViaPlaywrightBy(driver, "div:has(> h2:text-is(\"Missing\"), > h3:text-is(\"Order Summary\"))");
        Assertions.assertEquals(1, commaBranches.size(), "Comma-separated relative branches inside :has() should match #summary-card");
        Assertions.assertEquals("summary-card", commaBranches.get(0).getAttribute("id"));

        final List<WebElement> quotedParens = evaluateViaPlaywrightBy(driver, "div:has(> span:text-is(\"Discount (10%)\"))");
        Assertions.assertEquals(1, quotedParens.size(), "Quoted parentheses inside nested :text-is() must stay balanced");
        Assertions.assertEquals("discount-row", quotedParens.get(0).getAttribute("id"));

        final List<WebElement> escapedQuotes = evaluateViaPlaywrightBy(driver, "div:has(> span:text-is(\"Note: \\\"Final\\\"\"))");
        Assertions.assertEquals(1, escapedQuotes.size(), "Escaped quotes inside nested :text-is() must stay balanced");
        Assertions.assertEquals("note-row", escapedQuotes.get(0).getAttribute("id"));

        final List<WebElement> negatedHas = evaluateViaPlaywrightBy(driver, "div.summary-row:not(:has(> span:text-is(\"Subtotal\")))");
        Assertions.assertEquals(2, negatedHas.size(), ":not(:has(...)) must exclude #subtotal-row and retain remaining summary rows");
        Assertions.assertEquals("discount-row", negatedHas.get(0).getAttribute("id"));
        Assertions.assertEquals("note-row", negatedHas.get(1).getAttribute("id"));
    }

    @Test
    public void testHasWithRelativeSiblingCombinators()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"></head>
            <body>
              <div id="card">
                <h3 id="title-heading">Summary</h3>
                <p id="details-p">Details here</p>
                <div id="footer-div">Footer notes</div>
              </div>
              <div id="row">
                <span id="lbl">Subtotal</span>
                <span id="val">$59.99</span>
              </div>
            </body>
            </html>
            """;
        final WebDriver driver = openBase64Html(html);

        final List<WebElement> adjHeading = evaluateViaPlaywrightBy(driver, "h3:has(+ p:has-text(\"Details\"))");
        Assertions.assertEquals(1, adjHeading.size(), "Leading + combinator inside :has() should match adjacent <p>");
        Assertions.assertEquals("title-heading", adjHeading.get(0).getAttribute("id"));

        final List<WebElement> adjSpan = evaluateViaPlaywrightBy(driver, "span:text-is(\"Subtotal\"):has(+ span:text-is(\"$59.99\"))");
        Assertions.assertEquals(1, adjSpan.size(), "Leading + combinator should match #lbl adjacent to $59.99");
        Assertions.assertEquals("lbl", adjSpan.get(0).getAttribute("id"));

        final List<WebElement> nonAdj = evaluateViaPlaywrightBy(driver, "h3:has(+ div:has-text(\"Footer\"))");
        Assertions.assertTrue(nonAdj.isEmpty(), "Leading + combinator must not match non-adjacent sibling");

        final List<WebElement> generalSib = evaluateViaPlaywrightBy(driver, "h3:has(~ div:has-text(\"Footer\"))");
        Assertions.assertEquals(1, generalSib.size(), "Leading ~ combinator inside :has() should match subsequent sibling");
        Assertions.assertEquals("title-heading", generalSib.get(0).getAttribute("id"));
    }

    @Test
    public void testHasWithRelativeChildPiercesOpenShadowDom()
    {
        final WebDriver driver = WebDriverRunner.getWebDriver();
        final List<WebElement> results = evaluateViaPlaywrightBy(driver, "c-custom-login:has(> .login-wrapper > button:text-is(\"Log In Now\"))");

        Assertions.assertEquals(1, results.size(), ":has(> ...) must traverse direct children inside open Shadow DOM");
        Assertions.assertEquals("login-comp", results.get(0).getAttribute("id"));
    }

    @Test
    public void testExactTextLeafVsAncestorHasTextAndDivTableOrdinal()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"></head>
            <body>
              <div class="products-grid">
                <div id="card-1" class="product-card-bad">
                  <div class="inner-wrap">
                    <div class="product-title-bad">Minimalist Linen Shirt</div>
                    <div id="add-1" class="add-btn">Add</div>
                  </div>
                </div>
                <div id="card-2" class="product-card-bad">
                  <div class="inner-wrap">
                    <div class="product-title-bad">Structured Wool Coat</div>
                    <div id="add-2" class="add-btn">Add</div>
                  </div>
                </div>
              </div>
              <div id="tailwind-order-table" class="tw-table">
                <div class="tw-grid tw-header"><div>Order Ref</div><div>Action</div></div>
                <div class="tw-grid tw-row"><div class="order-ref">REF-101</div><div><button id="btn-101">Inspect</button></div></div>
                <div class="tw-grid tw-row"><div class="order-ref">REF-102</div><div><button id="btn-102">Inspect</button></div></div>
                <div class="tw-grid tw-row"><div class="order-ref">REF-103</div><div><button id="btn-103">Inspect</button></div></div>
                <div class="tw-grid tw-row"><div class="order-ref">REF-104</div><div><button id="btn-104">Inspect</button></div></div>
              </div>
            </body>
            </html>
            """;
        final WebDriver driver = openBase64Html(html);

        final List<WebElement> exactLeafBtns = evaluateViaPlaywrightBy(driver, "div:text-is(\"Add\")");
        Assertions.assertEquals(2, exactLeafBtns.size(), "div:text-is('Add') must match only the leaf add controls, never wrappers");
        Assertions.assertEquals("add-1", exactLeafBtns.get(0).getAttribute("id"));
        Assertions.assertEquals("add-2", exactLeafBtns.get(1).getAttribute("id"));

        final List<WebElement> ancestorHasText = evaluateViaPlaywrightBy(driver, "div:has-text(\"Add\")");
        Assertions.assertEquals(7, ancestorHasText.size(), "Bare div:has-text('Add') includes ancestor containers in document order");
        Assertions.assertEquals("products-grid", ancestorHasText.get(0).getAttribute("class"));

        final List<WebElement> nthRowButton = evaluateViaPlaywrightBy(driver, "#tailwind-order-table .tw-row >> nth=2 >> button");
        Assertions.assertEquals(1, nthRowButton.size(), "0-based >> nth=2 on .tw-row must resolve the 3rd data row button");
        Assertions.assertEquals("btn-103", nthRowButton.get(0).getAttribute("id"));

        final List<WebElement> nthOfTypeButton = evaluateViaPlaywrightBy(driver, "#tailwind-order-table .tw-row:nth-of-type(3) button");
        Assertions.assertEquals(1, nthOfTypeButton.size(), ":nth-of-type(3) counts the header div and shifts to the 2nd data row");
        Assertions.assertEquals("btn-102", nthOfTypeButton.get(0).getAttribute("id"));
    }

    @Test
    public void testNeodymiumAutomationIdsInsideNativeFunctionalPseudos()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"></head>
            <body>
              <div id="first" class="item" data-ai="xc101" data-note="#xc101">First</div>
              <div id="second" class="item" data-ai="xc102">Second</div>
              <div id="third" class="item" data-ai="xc103">Third</div>
            </body>
            </html>
            """;
        final WebDriver driver = openBase64Html(html);

        final List<WebElement> notXc = evaluateViaPlaywrightBy(driver, "div.item:not(#xc101)");
        Assertions.assertEquals(2, notXc.size(), ":not(#xc101) must rewrite #xc101 to [data-ai=\"xc101\"]");
        Assertions.assertEquals("second", notXc.get(0).getAttribute("id"));
        Assertions.assertEquals("third", notXc.get(1).getAttribute("id"));

        final List<WebElement> isXc = evaluateViaPlaywrightBy(driver, "div:is(#xc101, #xc102)");
        Assertions.assertEquals(2, isXc.size(), ":is(#xc101, #xc102) must rewrite both automation IDs");
        Assertions.assertEquals("first", isXc.get(0).getAttribute("id"));
        Assertions.assertEquals("second", isXc.get(1).getAttribute("id"));

        final List<WebElement> whereXc = evaluateViaPlaywrightBy(driver, "div:where(#xc102)");
        Assertions.assertEquals(1, whereXc.size(), ":where(#xc102) must rewrite automation ID");
        Assertions.assertEquals("second", whereXc.get(0).getAttribute("id"));

        final List<WebElement> literalAttrNotRewritten = evaluateViaPlaywrightBy(driver, "div.item:not([data-note=\"#xc101\"])");
        Assertions.assertEquals(2, literalAttrNotRewritten.size(), "Quoted #xc inside attribute selector must not be rewritten");
        Assertions.assertEquals("second", literalAttrNotRewritten.get(0).getAttribute("id"));
    }

    @Test
    public void testNthMatchPreservesPrecedingPseudosAndDeduplicatesShadowDom()
    {
        final WebDriver defaultDriver = WebDriverRunner.getWebDriver();
        final List<WebElement> firstShadowAwareButton = evaluateViaPlaywrightBy(defaultDriver, ":nth-match(button, 1)");
        Assertions.assertEquals(1, firstShadowAwareButton.size(), ":nth-match(button, 1) must return exactly 1 element even with open Shadow DOMs");
        Assertions.assertEquals("regular-button", firstShadowAwareButton.get(0).getAttribute("id"));

        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"></head>
            <body>
              <div id="btn-scope">
                <button id="b1">One</button>
                <button id="b2" style="display:none">Two</button>
                <button id="b3">Three</button>
                <div id="shadow-host"></div>
              </div>
              <script>
                const host = document.getElementById('shadow-host');
                const shadow = host.attachShadow({ mode: 'open' });
                shadow.innerHTML = '<button id="shadow-btn">Shadow</button>';
              </script>
            </body>
            </html>
            """;
        final WebDriver driver = openBase64Html(html);

        final List<WebElement> hiddenSecond = evaluateViaPlaywrightBy(driver, "button:visible:nth-match(button, 2)");
        Assertions.assertTrue(hiddenSecond.isEmpty(), "Preceding :visible must not be dropped by :nth-match when 2nd button is hidden");

        final List<WebElement> visibleFirst = evaluateViaPlaywrightBy(driver, "button:visible:nth-match(button, 1)");
        Assertions.assertEquals(1, visibleFirst.size(), "button:visible:nth-match(button, 1) should match visible #b1");
        Assertions.assertEquals("b1", visibleFirst.get(0).getAttribute("id"));

        final List<WebElement> secondVisible = evaluateViaPlaywrightBy(driver, ":nth-match(button:visible, 2)");
        Assertions.assertEquals(1, secondVisible.size(), ":nth-match(button:visible, 2) should match #b3");
        Assertions.assertEquals("b3", secondVisible.get(0).getAttribute("id"));

        final List<WebElement> scopedDescendantNth = evaluateViaPlaywrightBy(driver, "#btn-scope :nth-match(button, 1)");
        Assertions.assertEquals(1, scopedDescendantNth.size(), "Descendant :nth-match must not duplicate across open Shadow DOM");
        Assertions.assertEquals("b1", scopedDescendantNth.get(0).getAttribute("id"));

        final List<WebElement> shadowFourth = evaluateViaPlaywrightBy(driver, "#btn-scope :nth-match(button, 4)");
        Assertions.assertEquals(1, shadowFourth.size(), "Descendant :nth-match should still pierce into open Shadow DOM");
        Assertions.assertEquals("shadow-btn", shadowFourth.get(0).getAttribute("id"));
    }

    @Test
    public void testComplexSelectorsInsideNotIsAndWhereWithCustomPseudos()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"></head>
            <body>
              <header>
                <span id="hdr-sub">Subtotal</span>
              </header>
              <section>
                <span id="sec-sub">Subtotal</span>
                <div>
                  <div>
                    <span id="deep-span">Deep Value</span>
                  </div>
                </div>
              </section>
            </body>
            </html>
            """;
        final WebDriver driver = openBase64Html(html);

        final List<WebElement> notInHeader = evaluateViaPlaywrightBy(driver, "span:not(header span:has-text(\"Subtotal\"))");
        Assertions.assertEquals(2, notInHeader.size(), ":not(header span:has-text(...)) must exclude #hdr-sub");
        Assertions.assertEquals("sec-sub", notInHeader.get(0).getAttribute("id"));
        Assertions.assertEquals("deep-span", notInHeader.get(1).getAttribute("id"));

        final List<WebElement> isInSection = evaluateViaPlaywrightBy(driver, "span:is(section > span:text-is(\"Subtotal\"))");
        Assertions.assertEquals(1, isInSection.size(), ":is(section > span:text-is(...)) must match only #sec-sub");
        Assertions.assertEquals("sec-sub", isInSection.get(0).getAttribute("id"));

        final List<WebElement> whereDeep = evaluateViaPlaywrightBy(driver, "span:where(div div span:has-text(\"Deep\"))");
        Assertions.assertEquals(1, whereDeep.size(), ":where(div div span:has-text(...)) must match #deep-span");
        Assertions.assertEquals("deep-span", whereDeep.get(0).getAttribute("id"));

        final List<WebElement> invalidLeadingCombinatorNot = evaluateViaPlaywrightBy(driver, "span:not(> span:has-text(\"Subtotal\"))");
        Assertions.assertTrue(invalidLeadingCombinatorNot.isEmpty(), "Invalid leading relative combinator inside :not(...) must fail closed");
    }

    @Test
    public void testChainedNthAndVisiblePreserveOuterContainersAndDescendantPruning()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"></head>
            <body>
              <div id="plp-product-grid">
                <div class="product-card-bad" id="prod-info-1" data-card="1">
                  <div id="img-wrap-1" onclick="void(0)" style="height:40px;"><svg viewBox="0 0 100 100"></svg></div>
                  <div id="body-wrap-1">
                    <div class="product-title-bad">Linen Shirt</div>
                    <div class="product-price-bad">$15.99</div>
                    <div class="add-btn product-quick-add" id="add-1">Add</div>
                  </div>
                </div>
                <div class="product-card-bad" id="prod-info-2" data-card="2">
                  <div id="img-wrap-2" onclick="void(0)" style="height:40px;"><svg viewBox="0 0 100 100"></svg></div>
                  <div id="body-wrap-2">
                    <div class="product-title-bad">Wool Coat</div>
                    <div class="product-price-bad">$25.99</div>
                    <div class="add-btn product-quick-add" id="add-2">Add</div>
                  </div>
                </div>
              </div>

              <div id="plp-product-grid-with-hidden">
                <div id="hidden-banner" style="display:none">
                  <div id="hidden-inner">Hidden Promo</div>
                </div>
                <div class="product-card-bad" id="vis-card-1">
                  <div id="vis-img-wrap-1" style="height:40px;"><svg viewBox="0 0 100 100"></svg></div>
                  <div id="vis-price-1">$15.99</div>
                </div>
                <div class="product-card-bad" id="vis-card-2">
                  <div id="vis-price-2">$25.99</div>
                </div>
              </div>

              <div id="virtual-list-container">
                <div id="virtual-content">
                  <div class="virtual-item" id="item-38">
                    <div class="item-title">Product #38</div>
                    <button id="select-product-38" type="button">Select</button>
                  </div>
                  <div class="virtual-item" id="item-42">
                    <div class="item-title">Product #42</div>
                    <button id="select-product-42" type="button">Select</button>
                  </div>
                </div>
              </div>
            </body>
            </html>
            """;
        final WebDriver driver = openBase64Html(html);

        // 1. Chained >> nth=0 must NOT prune outer product card divs to inner leaf divs
        final List<WebElement> firstGridDiv = evaluateViaPlaywrightBy(driver, "#plp-product-grid >> div >> nth=0");
        Assertions.assertEquals(1, firstGridDiv.size(), "Chained >> nth=0 must resolve exactly one element");
        Assertions.assertEquals("prod-info-1", firstGridDiv.get(0).getAttribute("id"),
                "#plp-product-grid >> div >> nth=0 must return the first outer product card, not an inner empty div");
        Assertions.assertTrue(firstGridDiv.get(0).getText().contains("$15.99"),
                "First product card must contain $15.99 text");

        // 2. Chained >> nth=1 resolves 2nd div in DOM order (#img-wrap-1), and >> *nth=0 / >> NTH= 0 also preserve outer card
        final List<WebElement> secondGridDiv = evaluateViaPlaywrightBy(driver, "#plp-product-grid >> div >> nth=1");
        Assertions.assertEquals(1, secondGridDiv.size());
        Assertions.assertEquals("img-wrap-1", secondGridDiv.get(0).getAttribute("id"));

        final List<WebElement> capturedNthZero = evaluateViaPlaywrightBy(driver, "#plp-product-grid >> div >> *nth=0");
        Assertions.assertEquals(1, capturedNthZero.size());
        Assertions.assertEquals("prod-info-1", capturedNthZero.get(0).getAttribute("id"));

        final List<WebElement> upperNthZero = evaluateViaPlaywrightBy(driver, "#plp-product-grid >> div >> NTH= 0");
        Assertions.assertEquals(1, upperNthZero.size());
        Assertions.assertEquals("prod-info-1", upperNthZero.get(0).getAttribute("id"));

        // 3. Chained >> nth=-1 resolves the last div and *div >> nth=-1 / >> nth=0 propagate collection filtering to capture
        final List<WebElement> lastGridDiv = evaluateViaPlaywrightBy(driver, "#plp-product-grid >> div >> nth=-1");
        Assertions.assertEquals(1, lastGridDiv.size());
        Assertions.assertEquals("add-2", lastGridDiv.get(0).getAttribute("id"));

        final List<WebElement> capturedWithNthMinusOne = evaluateViaPlaywrightBy(driver, "#plp-product-grid >> *div >> nth=-1");
        Assertions.assertEquals(1, capturedWithNthMinusOne.size(),
                "*div >> nth=-1 must propagate nth=-1 filter to captured elements without pruning outer containers first");
        Assertions.assertEquals("add-2", capturedWithNthMinusOne.get(0).getAttribute("id"));

        final List<WebElement> capturedWithNthZero = evaluateViaPlaywrightBy(driver, "#plp-product-grid >> *div >> nth=0");
        Assertions.assertEquals(1, capturedWithNthZero.size());
        Assertions.assertEquals("prod-info-1", capturedWithNthZero.get(0).getAttribute("id"));

        final List<WebElement> capturedOutOfBounds = evaluateViaPlaywrightBy(driver, "#plp-product-grid >> *div >> nth=999");
        Assertions.assertTrue(capturedOutOfBounds.isEmpty(),
                "Out-of-bounds >> nth=999 after *div must return empty captured list");

        // 4. Chained >> visible=true >> nth=0 skips hidden div without pruning outer visible product card
        final List<WebElement> firstVisibleCard = evaluateViaPlaywrightBy(driver, "#plp-product-grid-with-hidden >> div >> visible=true >> nth=0");
        Assertions.assertEquals(1, firstVisibleCard.size());
        Assertions.assertEquals("vis-card-1", firstVisibleCard.get(0).getAttribute("id"),
                ">> visible=true must skip hidden divs without pruning outer visible product cards");
        Assertions.assertTrue(firstVisibleCard.get(0).getText().contains("$15.99"));

        final List<WebElement> capturedVisibleDivs = evaluateViaPlaywrightBy(driver, "#plp-product-grid-with-hidden >> *div >> visible=true");
        Assertions.assertEquals(5, capturedVisibleDivs.size(),
                "*div >> visible=true must exclude hidden divs while preserving outer visible cards");
        Assertions.assertEquals("vis-card-1", capturedVisibleDivs.get(0).getAttribute("id"));
        final List<String> capturedVisibleIds = capturedVisibleDivs.stream().map(e -> e.getAttribute("id")).toList();
        Assertions.assertFalse(capturedVisibleIds.contains("hidden-banner"));
        Assertions.assertFalse(capturedVisibleIds.contains("hidden-inner"));

        final List<WebElement> firstHiddenDiv = evaluateViaPlaywrightBy(driver, "#plp-product-grid-with-hidden >> div >> visible=false >> nth=0");
        Assertions.assertEquals(1, firstHiddenDiv.size());
        Assertions.assertEquals("hidden-banner", firstHiddenDiv.get(0).getAttribute("id"),
                ">> visible=false >> nth=0 must preserve outer hidden container");

        // 5. Descendant queries (including after >> visible=true) still prune outer containers per DEF-20261015-1825
        final List<WebElement> virtualButton = evaluateViaPlaywrightBy(driver, "div:has-text(\"Product #42\") >> visible=true >> button:has-text(\"Select\")");
        Assertions.assertEquals(1, virtualButton.size(),
                "div:has-text(...) >> visible=true >> button:... must still prune outer virtual-list containers");
        Assertions.assertEquals("select-product-42", virtualButton.get(0).getAttribute("id"));

        final List<WebElement> capturedVirtualItem = evaluateViaPlaywrightBy(driver, "*div:has-text(\"Product #42\") >> visible=true >> button:has-text(\"Select\")");
        Assertions.assertEquals(1, capturedVirtualItem.size(),
                "*div:has-text(...) >> visible=true >> button:... must propagate pruning to captured element");
        Assertions.assertEquals("item-42", capturedVirtualItem.get(0).getAttribute("id"));
    }

    @Test
    public void testVisibleAndRoleExcludeInteractiveElementsInsideDisplayNoneAncestors()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8">
              <style>
                .modal-overlay { display: none; }
                .modal-overlay.active { display: flex; }
              </style>
            </head>
            <body>
              <div class="modal-overlay" id="search-modal-overlay">
                <div class="modal">
                  <button id="search-modal-close" type="button" aria-label="Close search modal">&times;</button>
                </div>
              </div>
              <div class="modal-overlay" id="marketing-modal-overlay">
                <div class="modal">
                  <button id="marketing-modal-close" type="button" aria-label="Close marketing modal">&times;</button>
                </div>
              </div>
              <div class="modal-overlay active" id="country-modal-overlay">
                <div class="modal">
                  <button id="country-modal-close" type="button" aria-label="Close region modal">&times;</button>
                </div>
              </div>
              <div id="hidden-form" style="display: none">
                <input id="hidden-input" type="text">
                <a id="hidden-link" href="#x">Hidden Link</a>
                <select id="hidden-select"><option>A</option></select>
                <textarea id="hidden-textarea">Hidden</textarea>
              </div>
              <div id="visible-form">
                <input id="visible-input" type="text">
                <a id="visible-link" href="#y">Visible Link</a>
                <select id="visible-select"><option>B</option></select>
                <textarea id="visible-textarea">Visible</textarea>
              </div>
              <c-hidden-modal id="shadow-hidden-host" style="display: none"></c-hidden-modal>
              <script>
                class HiddenModal extends HTMLElement {
                  connectedCallback() {
                    if (this.shadowRoot) return;
                    const shadow = this.attachShadow({ mode: 'open' });
                    shadow.innerHTML = '<button id="shadow-hidden-close" type="button" aria-label="Close shadow modal">&times;</button>';
                  }
                }
                customElements.define('c-hidden-modal', HiddenModal);
              </script>
            </body>
            </html>
            """;
        final WebDriver driver = openBase64Html(html);

        final List<WebElement> closeButtonsVisible = evaluateViaPlaywrightBy(driver, "button:has-text(\"×\"):visible");
        Assertions.assertEquals(1, closeButtonsVisible.size(), "Only the active modal close button must match button:has-text('×'):visible");
        Assertions.assertEquals("country-modal-close", closeButtonsVisible.get(0).getAttribute("id"));

        final List<WebElement> visibleButtons = evaluateViaPlaywrightBy(driver, "button:visible");
        Assertions.assertEquals(1, visibleButtons.size(), "button:visible must exclude buttons inside display:none light/shadow ancestors");
        Assertions.assertEquals("country-modal-close", visibleButtons.get(0).getAttribute("id"));

        final List<WebElement> visibleInputs = evaluateViaPlaywrightBy(driver, "input:visible");
        Assertions.assertEquals(1, visibleInputs.size(), "input:visible must exclude inputs inside display:none ancestors");
        Assertions.assertEquals("visible-input", visibleInputs.get(0).getAttribute("id"));

        final List<WebElement> visibleLinks = evaluateViaPlaywrightBy(driver, "a:visible");
        Assertions.assertEquals(1, visibleLinks.size(), "a:visible must exclude links inside display:none ancestors");
        Assertions.assertEquals("visible-link", visibleLinks.get(0).getAttribute("id"));

        final List<WebElement> visibleSelects = evaluateViaPlaywrightBy(driver, "select:visible");
        Assertions.assertEquals(1, visibleSelects.size(), "select:visible must exclude selects inside display:none ancestors");
        Assertions.assertEquals("visible-select", visibleSelects.get(0).getAttribute("id"));

        final List<WebElement> visibleTextareas = evaluateViaPlaywrightBy(driver, "textarea:visible");
        Assertions.assertEquals(1, visibleTextareas.size(), "textarea:visible must exclude textareas inside display:none ancestors");
        Assertions.assertEquals("visible-textarea", visibleTextareas.get(0).getAttribute("id"));

        final List<WebElement> chainedVisibleTrue = evaluateViaPlaywrightBy(driver, "button >> visible=true");
        Assertions.assertEquals(1, chainedVisibleTrue.size(), "button >> visible=true must match only the active modal close button");
        Assertions.assertEquals("country-modal-close", chainedVisibleTrue.get(0).getAttribute("id"));

        final List<WebElement> chainedVisibleFalse = evaluateViaPlaywrightBy(driver, "button >> visible=false");
        Assertions.assertEquals(3, chainedVisibleFalse.size(), "button >> visible=false must match the three buttons inside display:none ancestors");
        final List<String> hiddenIds = chainedVisibleFalse.stream().map(el -> el.getAttribute("id")).toList();
        Assertions.assertTrue(hiddenIds.contains("search-modal-close"));
        Assertions.assertTrue(hiddenIds.contains("marketing-modal-close"));
        Assertions.assertTrue(hiddenIds.contains("shadow-hidden-close"));

        final List<WebElement> roleVisible = evaluateViaPlaywrightBy(driver, "role=button[name=\"Close\"]");
        Assertions.assertEquals(1, roleVisible.size(), "role=button without include-hidden must exclude buttons inside display:none ancestors");
        Assertions.assertEquals("country-modal-close", roleVisible.get(0).getAttribute("id"));

        final List<WebElement> roleIncludeHidden = evaluateViaPlaywrightBy(driver, "role=button[name=\"Close\"][include-hidden=true]");
        Assertions.assertEquals(4, roleIncludeHidden.size(), "role=button with include-hidden=true must include hidden modal buttons");
    }

    @Test
    public void testVisibleHandlesZeroSizeInteractiveControlsVisibilityCollapseAndVisibilityOverride()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"></head>
            <body>
              <button id="visible-btn" type="button">Visible</button>
              <button id="zero-size-btn" type="button" style="width:0;height:0;padding:0;border:0;margin:0;overflow:hidden;font-size:0;line-height:0;"></button>
              <button id="collapsed-btn" type="button" style="visibility: collapse">Collapsed</button>
              <div id="vis-hidden-parent" style="visibility: hidden">
                <button id="inherited-hidden-btn" type="button">Inherited Hidden</button>
                <button id="override-visible-btn" type="button" style="visibility: visible">Override Visible</button>
              </div>
            </body>
            </html>
            """;
        final WebDriver driver = openBase64Html(html);

        final List<String> visibleIds = evaluateViaPlaywrightBy(driver, "button:visible").stream()
                .map(el -> el.getAttribute("id"))
                .toList();
        Assertions.assertEquals(
                List.of("visible-btn", "override-visible-btn"),
                visibleIds,
                "button:visible must reject 0x0 and visibility:collapse buttons while preserving visibility:visible descendants of visibility:hidden parents"
        );
    }

    @Test
    public void testAttributeCaseInsensitiveFlagEvaluatesViaPlaywrightByWithVisible()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8">
              <style>
                .modal-overlay { display: none; }
                .modal-overlay.active { display: flex; }
              </style>
            </head>
            <body>
              <div class="modal-overlay" id="hidden-modal">
                <button id="hidden-close" type="button" aria-label="Close search modal">&times;</button>
              </div>
              <div class="modal-overlay active" id="active-modal">
                <button id="active-close" type="button" aria-label="close region modal">&times;</button>
              </div>
            </body>
            </html>
            """;
        final WebDriver driver = openBase64Html(html);

        final List<WebElement> caseInsensitiveVisible = evaluateViaPlaywrightBy(driver, "button[aria-label*=\"Close\" i]:visible");
        Assertions.assertEquals(1, caseInsensitiveVisible.size(), "Case-insensitive attribute flag [aria-label*=\"Close\" i]:visible must match active modal close button");
        Assertions.assertEquals("active-close", caseInsensitiveVisible.get(0).getAttribute("id"));

        final List<WebElement> caseSensitiveVisible = evaluateViaPlaywrightBy(driver, "button[aria-label*=\"Close\" s]:visible");
        Assertions.assertTrue(caseSensitiveVisible.isEmpty(), "Case-sensitive flag [aria-label*=\"Close\" s]:visible must not match lowercase 'close region modal'");
    }

    @Test
    public void testVisibleExcludesOpacityZeroAncestorAndDisplayNoneWithVisibleChildWhilePreservingSelfOpacityZeroInput()
    {
        final String html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"></head>
            <body>
              <div style="opacity: 0">
                <button id="opacity-ancestor-btn" type="button">Faded Modal Button</button>
              </div>
              <div style="display: none">
                <button id="display-none-vis-child" type="button" style="visibility: visible">Never Visible</button>
              </div>
              <button id="normal-visible-btn" type="button">Normal Visible</button>
              <input id="self-opacity-zero-file" type="file" style="opacity: 0; width: 120px; height: 32px">
            </body>
            </html>
            """;
        final WebDriver driver = openBase64Html(html);

        final List<String> visibleButtons = evaluateViaPlaywrightBy(driver, "button:visible").stream()
                .map(el -> el.getAttribute("id"))
                .toList();
        Assertions.assertEquals(
                List.of("normal-visible-btn"),
                visibleButtons,
                "button:visible must exclude opacity:0 ancestors and display:none ancestors even when child has visibility:visible"
        );

        final List<WebElement> fadedRole = evaluateViaPlaywrightBy(driver, "role=button[name=\"Faded Modal Button\"]");
        Assertions.assertTrue(fadedRole.isEmpty(), "role=button without include-hidden must exclude buttons inside opacity:0 ancestors");

        final List<String> visibleInputs = evaluateViaPlaywrightBy(driver, "input:visible").stream()
                .map(el -> el.getAttribute("id"))
                .toList();
        Assertions.assertEquals(
                List.of("self-opacity-zero-file"),
                visibleInputs,
                "input:visible must preserve self opacity:0 inputs with non-zero hit geometry"
        );
    }

    private static WebDriver openBase64Html(final String html)
    {
        Selenide.open("data:text/html;base64," + Base64.getEncoder().encodeToString(html.getBytes(StandardCharsets.UTF_8)));
        return WebDriverRunner.getWebDriver();
    }

    private static List<WebElement> evaluateViaPlaywrightBy(final WebDriver driver, final String selector)
    {
        return PlaywrightBy.of(selector).findElements(driver);
    }
}
