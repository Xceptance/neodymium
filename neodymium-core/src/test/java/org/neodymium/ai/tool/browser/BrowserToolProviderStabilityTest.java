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

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.WebDriverRunner;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import org.openqa.selenium.Dimension;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.Point;
import org.openqa.selenium.Rectangle;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebElement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolDefinition;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.executor.selenide.selector.PlaywrightBy;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ConclusiveFailureException;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.replay.PlaybookToolReplayer;
import org.neodymium.ai.tool.SimpleToolContext;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.interactions.Interactive;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;
import org.openqa.selenium.InvalidSelectorException;
import org.openqa.selenium.NoSuchSessionException;
import org.openqa.selenium.NoSuchWindowException;
import org.openqa.selenium.StaleElementReferenceException;

/**
 * Unit tests verifying stability enhancements in {@link BrowserToolProvider},
 * including optional assertion selectors, multi-match resolution, label association,
 * and click/type execution resiliency.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public class BrowserToolProviderStabilityTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ToolRegistry registry;

    @BeforeEach
    public void setUp()
    {
        this.registry = new ToolRegistry();
        BrowserToolProvider.registerBrowserTools(this.registry);
    }

    @AfterEach
    public void tearDown()
    {
        if (WebDriverRunner.hasWebDriverStarted())
        {
            WebDriverRunner.closeWebDriver();
        }
    }

    private interface MockJsDriver extends WebDriver, JavascriptExecutor, Interactive
    {
    }

    private interface MockJsScreenshotDriver extends WebDriver, JavascriptExecutor, Interactive, TakesScreenshot
    {
    }

    /**
     * Creates a dynamic proxy that safely implements {@code Object.equals}, {@code hashCode},
     * and {@code toString} so Selenide's driver registry cleanup never receives {@code null}
     * for {@code equals()}.
     *
     * @param iface interface to proxy
     * @param delegate handler for interface methods
     * @param <T> interface type
     * @return proxy instance
     */
    private static <T> T createProxy(final Class<T> iface, final InvocationHandler delegate)
    {
        return iface.cast(Proxy.newProxyInstance(
            BrowserToolProviderStabilityTest.class.getClassLoader(),
            new Class<?>[] { iface },
            (proxy, method, args) ->
            {
                final String name = method.getName();
                if ("equals".equals(name))
                {
                    return args != null && args.length == 1 && proxy == args[0];
                }
                if ("hashCode".equals(name))
                {
                    return System.identityHashCode(proxy);
                }
                if ("toString".equals(name))
                {
                    return iface.getSimpleName() + "@" + Integer.toHexString(System.identityHashCode(proxy));
                }
                return delegate.invoke(proxy, method, args);
            }
        ));
    }

    @Test
    public void testAssertTextToolSchemaMakesSelectorOptional()
    {
        final AiTool tool = this.registry.getTool("browser_assert_text").orElseThrow();
        final ToolDefinition def = tool.getDefinition();
        final JsonNode schema = def.parametersSchema();
        final JsonNode required = schema.path("required");

        Assertions.assertTrue(required.isArray(), "Required fields must be an array");
        boolean hasExpectedText = false;
        boolean hasSelector = false;
        for (final JsonNode item : required)
        {
            if ("expectedText".equals(item.asText()))
            {
                hasExpectedText = true;
            }
            if ("selector".equals(item.asText()))
            {
                hasSelector = true;
            }
        }
        Assertions.assertTrue(hasExpectedText, "'expectedText' must remain required");
        Assertions.assertFalse(hasSelector, "'selector' must be optional to allow page-wide assertion without brittle locators");
    }

    @Test
    public void testAssertTextTitleRegexWithMockDriver() throws Exception
    {
        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    if ("getTitle".equals(method.getName()))
                    {
                        return "VÉRLA Apparel - Order Confirmation #V-98765-DE";
                    }
                    if ("getCurrentUrl".equals(method.getName()))
                    {
                        return "https://localhost:8543/verla/confirmation.html";
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final AiTool tool = this.registry.getTool("browser_assert_text").orElseThrow();
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "title");
        args.put("expectedText", "V-[0-9]+-DE");
        args.put("regex", true);

        final ToolCall call = new ToolCall("call-title-regex", "browser_assert_text", args);
        final ToolResult result = tool.execute(call, null);

        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        final JsonNode json = MAPPER.readTree(result.content());
        Assertions.assertEquals("SUCCESS", json.path("status").asText());
        Assertions.assertEquals("assert_text", json.path("action").asText());
        Assertions.assertTrue(json.path("matched").asBoolean());
    }

    @Test
    public void testCleanRegexPatternUtility()
    {
        Assertions.assertEquals("V-[0-9]+-US", BrowserToolProvider.cleanRegexPattern("/V-[0-9]+-US/"));
        Assertions.assertEquals("\\$27\\.58", BrowserToolProvider.cleanRegexPattern("\\\\$27\\.58"));
        Assertions.assertEquals("Simple Text", BrowserToolProvider.cleanRegexPattern("Simple Text"));
        Assertions.assertEquals("", BrowserToolProvider.cleanRegexPattern(null));
        Assertions.assertEquals("", BrowserToolProvider.cleanRegexPattern("   "));
        Assertions.assertEquals("abc", BrowserToolProvider.cleanRegexPattern("/abc/"));
    }

    @Test
    public void testAssertTextTitleMismatchThrowsAssertionError()
    {
        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    if ("getTitle".equals(method.getName()))
                    {
                        return "VÉRLA Apparel - Order Confirmation #V-98765-DE";
                    }
                    if ("getCurrentUrl".equals(method.getName()))
                    {
                        return "https://localhost:8543/verla/confirmation.html";
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final AiTool tool = this.registry.getTool("browser_assert_text").orElseThrow();
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "title");
        args.put("expectedText", "V-[0-9]+-FR");
        args.put("regex", true);

        final ToolCall call = new ToolCall("call-title-mismatch", "browser_assert_text", args);
        final AssertionError error = Assertions.assertThrows(AssertionError.class, () -> tool.execute(call, null));
        Assertions.assertTrue(error.getMessage().contains("does not match regex pattern"));
    }

    @Test
    public void testUnescapeLiteralTextUtility()
    {
        Assertions.assertEquals("$27.58", BrowserToolProvider.unescapeLiteralText("\\$27.58"));
        Assertions.assertEquals("(1)", BrowserToolProvider.unescapeLiteralText("\\(1\\)"));
        Assertions.assertEquals("[Cart]", BrowserToolProvider.unescapeLiteralText("\\[Cart\\]"));
        Assertions.assertEquals("Plain Text", BrowserToolProvider.unescapeLiteralText("Plain Text"));
        Assertions.assertNull(BrowserToolProvider.unescapeLiteralText(null));
    }

    @Test
    public void testAssertTextPageWideWithoutSelectorMatchesTitleFallback() throws Exception
    {
        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    if ("getTitle".equals(method.getName()))
                    {
                        return "VÉRLA - Modern Premium Apparel";
                    }
                    if ("getCurrentUrl".equals(method.getName()))
                    {
                        return "https://localhost:8543/verla-perfect/index.html";
                    }
                    if ("findElement".equals(method.getName()))
                    {
                        throw new NoSuchElementException("Not in body");
                    }
                    if ("findElements".equals(method.getName()))
                    {
                        return Collections.emptyList();
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final AiTool tool = this.registry.getTool("browser_assert_text").orElseThrow();
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("expectedText", "VÉRLA - Modern Premium Apparel");

        final ToolCall call = new ToolCall("call-title-fallback", "browser_assert_text", args);
        final ToolResult result = tool.execute(call, null);

        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        final JsonNode json = MAPPER.readTree(result.content());
        Assertions.assertEquals("SUCCESS", json.path("status").asText());
        Assertions.assertEquals("assert_text", json.path("action").asText());
        Assertions.assertEquals("page", json.path("target").asText());
    }

    @Test
    public void testAssertTextWaitsForAsyncTargetElementUpdateEvenIfTextIsPresentElsewhereOnPage() throws Exception
    {
        final AtomicInteger pollCount = new AtomicInteger(0);

        final WebElement targetElement = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getText".equals(name))
                    {
                        // First 2 polls return "CART 0", 3rd poll returns "CART 1"
                        return pollCount.incrementAndGet() >= 3 ? "CART 1" : "CART 0";
                    }
                    if ("isDisplayed".equals(name))
                    {
                        return true;
                    }
                    if ("isEnabled".equals(name))
                    {
                        return true;
                    }
                    if ("getAttribute".equals(name))
                    {
                        final String attr = (String) args[0];
                        if ("id".equals(attr))
                        {
                            return "cart-btn-anchor";
                        }
                        if ("value".equals(attr))
                        {
                            return "";
                        }
                        return null;
                    }
                    if ("getTagName".equals(name))
                    {
                        return "a";
                    }
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    return null;
                }
        );

        final WebElement bodyElement = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getText".equals(name))
                    {
                        // Body already contains "CART 1" elsewhere on the page
                        return "Some other section has CART 1";
                    }
                    if ("isDisplayed".equals(name))
                    {
                        return true;
                    }
                    if ("getTagName".equals(name))
                    {
                        return "body";
                    }
                    if ("getAttribute".equals(name))
                    {
                        return null;
                    }
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getTitle".equals(name))
                    {
                        return "Store Page";
                    }
                    if ("getCurrentUrl".equals(name))
                    {
                        return "https://localhost:8543/verla/index.html";
                    }
                    if ("findElement".equals(name))
                    {
                        final Object by = args[0];
                        if (by != null && by.toString().contains("body"))
                        {
                            return bodyElement;
                        }
                        return targetElement;
                    }
                    if ("findElements".equals(name))
                    {
                        final Object by = args[0];
                        if (by != null && by.toString().contains("body"))
                        {
                            return List.of(bodyElement);
                        }
                        if (by != null && by.toString().contains("cart-btn-anchor"))
                        {
                            return List.of(targetElement);
                        }
                        return Collections.emptyList();
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final AiTool tool = this.registry.getTool("browser_assert_text").orElseThrow();
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "#cart-btn-anchor");
        args.put("expectedText", "CART 1");

        final ToolCall call = new ToolCall("call-async-poll", "browser_assert_text", args);
        final ToolResult result = tool.execute(call, null);

        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        final JsonNode json = MAPPER.readTree(result.content());
        Assertions.assertEquals("SUCCESS", json.path("status").asText());
        Assertions.assertEquals("assert_text", json.path("action").asText());
        Assertions.assertTrue(json.path("matched").asBoolean());
        Assertions.assertTrue(pollCount.get() >= 3, "Should have polled at least 3 times until element updated instead of aborting");
    }

    @Test
    public void testAssertTextThrowsAssertionErrorWhenSelectorDoesNotMatchEvenIfTextExistsElsewhereOnPage()
    {
        final long originalTimeout = Configuration.timeout;
        try
        {
            Configuration.timeout = 200;

            final WebElement targetElement = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("getText".equals(name))
                        {
                            return "Neodym";
                        }
                        if ("isDisplayed".equals(name))
                        {
                            return true;
                        }
                        if ("isEnabled".equals(name))
                        {
                            return true;
                        }
                        if ("getAttribute".equals(name))
                        {
                            final String attr = (String) args[0];
                            if ("id".equals(attr))
                            {
                                return "firstHeading";
                            }
                            return null;
                        }
                        if ("getTagName".equals(name))
                        {
                            return "h1";
                        }
                        if ("findElements".equals(name))
                        {
                            return Collections.emptyList();
                        }
                        return null;
                    }
            );

            final WebElement bodyElement = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("getText".equals(name))
                        {
                            return "Weitergeleitet von Neodymium. Neodym ist ein chemisches Element.";
                        }
                        if ("isDisplayed".equals(name))
                        {
                            return true;
                        }
                        if ("getTagName".equals(name))
                        {
                            return "body";
                        }
                        if ("findElements".equals(name))
                        {
                            return Collections.emptyList();
                        }
                        return null;
                    }
            );

            final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("getTitle".equals(name))
                        {
                            return "Neodym - Wikipedia";
                        }
                        if ("getCurrentUrl".equals(name))
                        {
                            return "https://de.wikipedia.org/wiki/Neodym";
                        }
                        if ("findElement".equals(name))
                        {
                            final Object by = args[0];
                            if (by != null && by.toString().contains("body"))
                            {
                                return bodyElement;
                            }
                            return targetElement;
                        }
                        if ("findElements".equals(name))
                        {
                            final Object by = args[0];
                            if (by != null && by.toString().contains("body"))
                            {
                                return List.of(bodyElement);
                            }
                            if (by != null && by.toString().contains("firstHeading"))
                            {
                                return List.of(targetElement);
                            }
                            return Collections.emptyList();
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(mockDriver);

            final AiTool tool = this.registry.getTool("browser_assert_text").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#firstHeading");
            args.put("expectedText", "Neodymium");

            final ToolCall call = new ToolCall("call-assert-headline-mismatch", "browser_assert_text", args);
            final AssertionError err = Assertions.assertThrows(AssertionError.class, () -> tool.execute(call, null));
            Assertions.assertTrue(err.getMessage().contains("Expected text/pattern \"Neodymium\" was not found on selector \"#firstHeading\""),
                    "Expected assertion error message to reference selector and missing text, but was: " + err.getMessage());
        }
        finally
        {
            Configuration.timeout = originalTimeout;
        }
    }

    @Test
    public void testCleanSelectorUtility()
    {
        Assertions.assertEquals("article[data-ai=\"xcboo7um\"] button",
                BrowserToolProvider.cleanSelector("article[data-ai=\"xcboo7um\"] button, text:"));
        Assertions.assertEquals("button", BrowserToolProvider.cleanSelector("button, text: Add to Cart"));
        Assertions.assertEquals("button", BrowserToolProvider.cleanSelector("button, text=Add to Cart"));
        Assertions.assertEquals("div.card", BrowserToolProvider.cleanSelector("div.card, "));
        Assertions.assertEquals("button", BrowserToolProvider.cleanSelector("button, action: click"));
        Assertions.assertEquals("a.btn", BrowserToolProvider.cleanSelector("a.btn, target: _blank"));
        Assertions.assertEquals("", BrowserToolProvider.cleanSelector(null));
        Assertions.assertEquals("", BrowserToolProvider.cleanSelector("   "));
        Assertions.assertEquals("button.primary, button.secondary",
                BrowserToolProvider.cleanSelector("button.primary, button.secondary"));
    }

    @Test
    public void testHybridClickPrioritizesElementOverOutOfBoundsCoordinates() throws Exception
    {
        final AtomicBoolean clicked = new AtomicBoolean(false);

        final WebElement buttonElement = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("isDisplayed".equals(name) || "isEnabled".equals(name))
                    {
                        return true;
                    }
                    if ("getTagName".equals(name))
                    {
                        return "button";
                    }
                    if ("getText".equals(name))
                    {
                        return "Add to Cart";
                    }
                    if ("click".equals(name))
                    {
                        clicked.set(true);
                        return null;
                    }
                    if ("getSize".equals(name))
                    {
                        return new Dimension(120, 40);
                    }
                    if ("getLocation".equals(name))
                    {
                        return new Point(100, 200);
                    }
                    if ("getRect".equals(name))
                    {
                        return new Rectangle(100, 200, 40, 120);
                    }
                    if ("getAttribute".equals(name))
                    {
                        final String attr = (String) args[0];
                        if ("data-ai".equals(attr))
                        {
                            return "xcboo7um";
                        }
                        return null;
                    }
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getTitle".equals(name))
                    {
                        return "Shop";
                    }
                    if ("getCurrentUrl".equals(name))
                    {
                        return "https://localhost:8543/verla/shop.html";
                    }
                    if ("findElement".equals(name))
                    {
                        return buttonElement;
                    }
                    if ("findElements".equals(name))
                    {
                        return List.of(buttonElement);
                    }
                    if ("executeScript".equals(name))
                    {
                        return null;
                    }
                    if ("perform".equals(name) || "resetInputState".equals(name))
                    {
                        return null;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final AiTool tool = this.registry.getTool("browser_click").orElseThrow();
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "article[data-ai=\"xcboo7um\"] button, text:");
        args.put("x", 158);
        args.put("y", 893);

        final ToolCall call = new ToolCall("call-hybrid-click", "browser_click", args);
        final ToolResult result = tool.execute(call, null);

        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        Assertions.assertTrue(clicked.get(), "Element click should have been executed via Selenide");
    }

    @Test
    public void testPureCoordinateClickAutoScrollsOutOfBoundsY() throws Exception
    {
        final AtomicBoolean scrolled = new AtomicBoolean(false);

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getTitle".equals(name))
                    {
                        return "Shop";
                    }
                    if ("getCurrentUrl".equals(name))
                    {
                        return "https://localhost:8543/verla/shop.html";
                    }
                    if ("executeScript".equals(name))
                    {
                        final String script = (String) args[0];
                        if (script != null && script.contains("window.innerWidth"))
                        {
                            return Map.of("width", 1280, "height", 800);
                        }
                        if (script != null && script.contains("window.scrollBy"))
                        {
                            scrolled.set(true);
                            return null;
                        }
                        if (script != null && script.contains("document.elementFromPoint"))
                        {
                            return true;
                        }
                        return null;
                    }
                    if ("perform".equals(name) || "resetInputState".equals(name))
                    {
                        return null;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final AiTool tool = this.registry.getTool("browser_click").orElseThrow();
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("target", "coord: 500, 1200");

        final ToolCall call = new ToolCall("call-coord-scroll", "browser_click", args);
        final ToolResult result = tool.execute(call, null);

        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        Assertions.assertTrue(scrolled.get(), "window.scrollBy should have been invoked for out-of-bounds Y coordinate");
    }

    @Test
    public void testPureCoordinateClickUsesActualScrollDeltaWhenClampedAtBottom() throws Exception
    {
        final AtomicInteger requestedDeltaX = new AtomicInteger(Integer.MIN_VALUE);
        final AtomicInteger requestedDeltaY = new AtomicInteger(Integer.MIN_VALUE);

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getTitle".equals(name))
                    {
                        return "Visual Markers Sandbox";
                    }
                    if ("getCurrentUrl".equals(name))
                    {
                        return "http://localhost:8542/AuraGlanceTest/shop/sandbox/visual-markers.html";
                    }
                    if ("executeScript".equals(name))
                    {
                        final String script = (String) args[0];
                        if (script != null && script.contains("window.innerWidth"))
                        {
                            return Map.of("width", 1024, "height", 625);
                        }
                        if (script != null && script.contains("window.scrollBy"))
                        {
                            final Object[] scriptArgs = (Object[]) args[1];
                            requestedDeltaX.set(((Number) scriptArgs[0]).intValue());
                            requestedDeltaY.set(((Number) scriptArgs[1]).intValue());
                            // Simulate page bottom clamp: max vertical scroll is 207px despite requesting 318px
                            return Map.of("dx", 0, "dy", 207);
                        }
                        return null;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final AiTool tool = this.registry.getTool("browser_click").orElseThrow();
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("target", "coord: 133, 630");

        final ToolCall call = new ToolCall("call-coord-clamp-bottom", "browser_click", args);
        final ToolResult result = tool.execute(call, null);

        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        Assertions.assertEquals(0, requestedDeltaX.get(), "No horizontal scroll should be requested");
        Assertions.assertEquals(318, requestedDeltaY.get(), "Requested vertical scroll should aim to center target (630 - 312)");

        final JsonNode content = MAPPER.readTree(result.content());
        Assertions.assertEquals(133, content.get("x").asInt());
        Assertions.assertEquals(423, content.get("y").asInt(),
                "Final Y must subtract actual scrolled distance (630 - 207 = 423), not requested delta (312)");
    }

    @Test
    public void testPureCoordinateClickHandlesUnclampedTopEdgeAndUnscrollableClamps() throws Exception
    {
        final AtomicInteger actualDx = new AtomicInteger(0);
        final AtomicInteger actualDy = new AtomicInteger(0);

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getTitle".equals(name))
                    {
                        return "Sandbox";
                    }
                    if ("getCurrentUrl".equals(name))
                    {
                        return "http://localhost:8542/sandbox.html";
                    }
                    if ("executeScript".equals(name))
                    {
                        final String script = (String) args[0];
                        if (script != null && script.contains("window.innerWidth"))
                        {
                            return Map.of("width", 1024, "height", 625);
                        }
                        if (script != null && script.contains("window.scrollBy"))
                        {
                            return Map.of("dx", actualDx.get(), "dy", actualDy.get());
                        }
                        return null;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final AiTool tool = this.registry.getTool("browser_click").orElseThrow();

        // Case 1: Full unclamped vertical scroll (900 - 312 = 588)
        actualDx.set(0);
        actualDy.set(588);
        final ObjectNode unclampedArgs = MAPPER.createObjectNode();
        unclampedArgs.put("target", "coord: 500, 900");
        final JsonNode unclampedRes = MAPPER.readTree(tool.execute(new ToolCall("call-unclamped", "browser_click", unclampedArgs), null).content());
        Assertions.assertEquals(500, unclampedRes.get("x").asInt());
        Assertions.assertEquals(312, unclampedRes.get("y").asInt());

        // Case 2: Clamped at top/left edges (target -100, -80; actual scroll -50, -80)
        actualDx.set(-50);
        actualDy.set(-80);
        final ObjectNode topLeftArgs = MAPPER.createObjectNode();
        topLeftArgs.put("target", "coord: -100, -80");
        final JsonNode topLeftRes = MAPPER.readTree(tool.execute(new ToolCall("call-top-left", "browser_click", topLeftArgs), null).content());
        Assertions.assertEquals(0, topLeftRes.get("x").asInt(), "Still-negative X after partial scroll clamps to 0");
        Assertions.assertEquals(0, topLeftRes.get("y").asInt(), "Exact top-edge scroll lands at Y=0");

        // Case 3: Unscrollable page (actual scroll 0, 0)
        actualDx.set(0);
        actualDy.set(0);
        final ObjectNode unscrollableArgs = MAPPER.createObjectNode();
        unscrollableArgs.put("target", "coord: 1200, 700");
        final JsonNode unscrollableRes = MAPPER.readTree(tool.execute(new ToolCall("call-unscrollable", "browser_click", unscrollableArgs), null).content());
        Assertions.assertEquals(1023, unscrollableRes.get("x").asInt(), "Unscrollable X clamps to vpWidth - 1");
        Assertions.assertEquals(624, unscrollableRes.get("y").asInt(), "Unscrollable Y clamps to vpHeight - 1");
    }

    @Test
    public void testAnchoredCoordinateClickPassesOffsetsToRectScriptAndSkipsExtraScroll() throws Exception
    {
        final AtomicBoolean rectScriptInvoked = new AtomicBoolean(false);
        final AtomicBoolean safeScrollInvoked = new AtomicBoolean(false);
        final AtomicInteger passedRawX = new AtomicInteger(-1);
        final AtomicInteger passedRawY = new AtomicInteger(-1);

        final WebElement mockAnchor = createProxy(WebElement.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("isDisplayed".equals(name))
                    {
                        return true;
                    }
                    if ("getTagName".equals(name))
                    {
                        return "section";
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getTitle".equals(name))
                    {
                        return "Visual Markers Sandbox";
                    }
                    if ("getCurrentUrl".equals(name))
                    {
                        return "http://localhost:8542/AuraGlanceTest/shop/sandbox/visual-markers.html";
                    }
                    if ("findElement".equals(name))
                    {
                        return mockAnchor;
                    }
                    if ("findElements".equals(name))
                    {
                        return Collections.singletonList(mockAnchor);
                    }
                    if ("executeScript".equals(name))
                    {
                        final String script = (String) args[0];
                        if (script != null && script.contains("getBoundingClientRect") && script.contains("window.scrollBy"))
                        {
                            final Object[] scriptArgs = (Object[]) args[1];
                            rectScriptInvoked.set(true);
                            passedRawX.set(((Number) scriptArgs[1]).intValue());
                            passedRawY.set(((Number) scriptArgs[2]).intValue());
                            // Post-scroll anchor top is -28 so -28 + 451 = 423 (inside 625px viewport)
                            return Map.of("x", 0, "y", -28);
                        }
                        if (script != null && script.contains("window.innerWidth"))
                        {
                            return Map.of("width", 1024, "height", 625);
                        }
                        if (script != null && script.contains("window.scrollBy"))
                        {
                            safeScrollInvoked.set(true);
                            return Map.of("dx", 0, "dy", 0);
                        }
                        return null;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final AiTool tool = this.registry.getTool("browser_click").orElseThrow();
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("target", "coord:#sandbox@133,451");

        final ToolCall call = new ToolCall("call-anchored-reread", "browser_click", args);
        final ToolResult result = tool.execute(call, null);

        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        Assertions.assertTrue(rectScriptInvoked.get(), "Anchored rectScript with post-scroll re-read must be invoked");
        Assertions.assertEquals(133, passedRawX.get());
        Assertions.assertEquals(451, passedRawY.get());
        Assertions.assertFalse(safeScrollInvoked.get(), "performSafeCoordinateClick should not scroll again once target is in viewport");

        final JsonNode content = MAPPER.readTree(result.content());
        Assertions.assertEquals(133, content.get("x").asInt());
        Assertions.assertEquals(423, content.get("y").asInt());
    }

    @Test
    public void testMarkerClickScriptScrollsElementIntoViewBeforeReadingRect() throws Exception
    {
        final AtomicReference<String> capturedBadgeScript = new AtomicReference<>();
        final AtomicBoolean safeScrollInvoked = new AtomicBoolean(false);

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getTitle".equals(name))
                    {
                        return "Visual Markers Sandbox";
                    }
                    if ("getCurrentUrl".equals(name))
                    {
                        return "http://localhost:8542/AuraGlanceTest/shop/sandbox/visual-markers.html";
                    }
                    if ("executeScript".equals(name))
                    {
                        final String script = (String) args[0];
                        if (script != null && script.contains("#_neo_som_badges_"))
                        {
                            capturedBadgeScript.set(script);
                            return Map.of(
                                    "x", 133,
                                    "y", 423,
                                    "anchorSelector", "#sandbox",
                                    "relX", 133,
                                    "relY", 451
                            );
                        }
                        if (script != null && script.contains("window.innerWidth"))
                        {
                            return Map.of("width", 1024, "height", 625);
                        }
                        if (script != null && script.contains("window.scrollBy"))
                        {
                            safeScrollInvoked.set(true);
                            return Map.of("dx", 0, "dy", 0);
                        }
                        return null;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final AiTool tool = this.registry.getTool("browser_click").orElseThrow();
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("target", "marker:4");

        final ToolCall call = new ToolCall("call-marker-scroll", "browser_click", args);
        final ToolResult result = tool.execute(call, null);

        Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
        Assertions.assertNotNull(capturedBadgeScript.get());
        Assertions.assertTrue(capturedBadgeScript.get().contains("el.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'nearest' })"),
                "clickBadgeScript must scroll out-of-viewport marked elements into view before reading rect");
        Assertions.assertTrue(capturedBadgeScript.get().contains("isBadgeOverlay"),
                "clickBadgeScript must guard against calling scrollIntoView on badge overlay divs");
        Assertions.assertFalse(safeScrollInvoked.get(),
                "performSafeCoordinateClick should not scroll again when marker element is already scrolled into viewport");
    }

    @Test
    public void testAssertElementStateToolSchema()
    {
        final AiTool tool = this.registry.getTool("browser_assert_element_state").orElseThrow();
        final ToolDefinition def = tool.getDefinition();
        final JsonNode schema = def.parametersSchema();
        final JsonNode required = schema.path("required");

        Assertions.assertTrue(required.isArray(), "Required fields must be an array");
        boolean hasSelector = false;
        boolean hasState = false;
        for (final JsonNode item : required)
        {
            if ("selector".equals(item.asText()))
            {
                hasSelector = true;
            }
            if ("state".equals(item.asText()))
            {
                hasState = true;
            }
        }
        Assertions.assertTrue(hasSelector, "assert_element_state schema must require 'selector'");
        Assertions.assertTrue(hasState, "assert_element_state schema must require 'state'");

        final JsonNode stateEnum = schema.path("properties").path("state").path("enum");
        Assertions.assertTrue(stateEnum.isArray(), "State must define an enum array");
        final List<String> states = new ArrayList<>();
        stateEnum.forEach(s -> states.add(s.asText()));
        Assertions.assertTrue(states.contains("editable"), "Enum should contain 'editable'");
        Assertions.assertTrue(states.contains("readonly"), "Enum should contain 'readonly'");
        Assertions.assertTrue(states.contains("visible"), "Enum should contain 'visible'");
        Assertions.assertTrue(states.contains("hidden"), "Enum should contain 'hidden'");
        Assertions.assertTrue(states.contains("enabled"), "Enum should contain 'enabled'");
        Assertions.assertTrue(states.contains("disabled"), "Enum should contain 'disabled'");
        Assertions.assertTrue(states.contains("checked"), "Enum should contain 'checked'");
        Assertions.assertTrue(states.contains("unchecked"), "Enum should contain 'unchecked'");
        Assertions.assertTrue(states.contains("selected"), "Enum should contain 'selected'");
        Assertions.assertTrue(states.contains("unselected"), "Enum should contain 'unselected'");
        Assertions.assertTrue(states.contains("focused"), "Enum should contain 'focused'");
        Assertions.assertTrue(states.contains("exists"), "Enum should contain 'exists'");
        Assertions.assertTrue(states.contains("absent"), "Enum should contain 'absent'");
        Assertions.assertTrue(states.contains("empty"), "Enum should contain 'empty'");
        Assertions.assertTrue(states.contains("not_empty"), "Enum should contain 'not_empty'");
        Assertions.assertTrue(states.contains("not_editable"), "Enum should contain 'not_editable'");
        Assertions.assertTrue(states.contains("not_readonly"), "Enum should contain 'not_readonly'");
    }

    @Test
    public void testAssertAttributeToolSchema()
    {
        final AiTool tool = this.registry.getTool("browser_assert_attribute").orElseThrow();
        final ToolDefinition def = tool.getDefinition();
        final JsonNode schema = def.parametersSchema();
        final JsonNode required = schema.path("required");

        Assertions.assertTrue(required.isArray(), "Required fields must be an array");
        boolean hasSelector = false;
        boolean hasAttribute = false;
        for (final JsonNode item : required)
        {
            if ("selector".equals(item.asText()))
            {
                hasSelector = true;
            }
            if ("attribute".equals(item.asText()))
            {
                hasAttribute = true;
            }
        }
        Assertions.assertTrue(hasSelector, "assert_attribute schema must require 'selector'");
        Assertions.assertTrue(hasAttribute, "assert_attribute schema must require 'attribute'");
    }

    @Test
    public void testNormalizeElementStateUtility()
    {
        Assertions.assertEquals("readonly", BrowserToolProvider.normalizeElementState("read-only"));
        Assertions.assertEquals("readonly", BrowserToolProvider.normalizeElementState("read_only"));
        Assertions.assertEquals("readonly", BrowserToolProvider.normalizeElementState("[readonly]"));
        Assertions.assertEquals("unchecked", BrowserToolProvider.normalizeElementState("not_checked"));
        Assertions.assertEquals("unchecked", BrowserToolProvider.normalizeElementState("un-checked"));
        Assertions.assertEquals("unselected", BrowserToolProvider.normalizeElementState("not_selected"));
        Assertions.assertEquals("absent", BrowserToolProvider.normalizeElementState("not_exist"));
        Assertions.assertEquals("absent", BrowserToolProvider.normalizeElementState("non-existent"));
        Assertions.assertEquals("exists", BrowserToolProvider.normalizeElementState("present"));
        Assertions.assertEquals("hidden", BrowserToolProvider.normalizeElementState("invisible"));
        Assertions.assertEquals("visible", BrowserToolProvider.normalizeElementState("displayed"));
        Assertions.assertEquals("visible", BrowserToolProvider.normalizeElementState("visible"));
        Assertions.assertEquals("editable", BrowserToolProvider.normalizeElementState("editable"));
        Assertions.assertEquals("empty", BrowserToolProvider.normalizeElementState("empty"));
        Assertions.assertEquals("empty", BrowserToolProvider.normalizeElementState("blank"));
        Assertions.assertEquals("empty", BrowserToolProvider.normalizeElementState("[empty]"));
        Assertions.assertEquals("empty", BrowserToolProvider.normalizeElementState("EMPTY"));
        Assertions.assertEquals("not_empty", BrowserToolProvider.normalizeElementState("not_empty"));
        Assertions.assertEquals("not_empty", BrowserToolProvider.normalizeElementState("non_empty"));
        Assertions.assertEquals("not_empty", BrowserToolProvider.normalizeElementState("not-empty"));
        Assertions.assertEquals("not_empty", BrowserToolProvider.normalizeElementState("non-empty"));
        Assertions.assertEquals("not_empty", BrowserToolProvider.normalizeElementState("NOT_EMPTY"));
        Assertions.assertEquals("not_editable", BrowserToolProvider.normalizeElementState("not_editable"));
        Assertions.assertEquals("not_editable", BrowserToolProvider.normalizeElementState("not-editable"));
        Assertions.assertEquals("not_editable", BrowserToolProvider.normalizeElementState("non-editable"));
        Assertions.assertEquals("not_readonly", BrowserToolProvider.normalizeElementState("not_readonly"));
        Assertions.assertEquals("not_readonly", BrowserToolProvider.normalizeElementState("not-readonly"));
        Assertions.assertEquals("not_readonly", BrowserToolProvider.normalizeElementState("non-readonly"));
    }

    @Test
    public void testMatchesCandidateWithEmptyExpectedText()
    {
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("", "", false, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("   ", "", false, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("   ", "   ", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("", "   ", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("   ", "", false, true));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate(null, "", false, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("Hello World", "", false, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("Hello World", "", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("Hello World", "World", false, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("Hello World", " ", false, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("Hello World", "   ", false, false));

        // Regex empty and whitespace matching
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("", "^$", true, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("Hello World", "^$", true, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("   ", "^\\s*$", true, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("   ", "^\\s+$", true, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("", "^\\s+$", true, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("Hello World", "   ", true, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("", "   ", true, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("   ", "   ", true, false));
    }

    @Test
    public void testAssertElementStateReadonlySuccessAndEditableFailure() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 200;
        try
        {
            final WebElement inputElement = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("isDisplayed".equals(name) || "isEnabled".equals(name))
                        {
                            return true;
                        }
                        if ("getTagName".equals(name))
                        {
                            return "input";
                        }
                        if ("getAttribute".equals(name))
                        {
                            final String attr = (String) args[0];
                            if ("readonly".equals(attr) || "readOnly".equals(attr))
                            {
                                return "true";
                            }
                            if ("id".equals(attr))
                            {
                                return "readonly-input";
                            }
                            return null;
                        }
                        if ("findElements".equals(name))
                        {
                            return Collections.emptyList();
                        }
                        return null;
                    }
            );

            final WebElement disabledElement = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("isDisplayed".equals(name))
                        {
                            return true;
                        }
                        if ("isEnabled".equals(name))
                        {
                            return false;
                        }
                        if ("getTagName".equals(name))
                        {
                            return "input";
                        }
                        if ("getAttribute".equals(name))
                        {
                            final String attr = (String) args[0];
                            if ("disabled".equals(attr))
                            {
                                return "true";
                            }
                            if ("id".equals(attr))
                            {
                                return "disabled-input";
                            }
                            return null;
                        }
                        if ("findElements".equals(name))
                        {
                            return Collections.emptyList();
                        }
                        return null;
                    }
            );

            final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        final Object arg0 = (args != null && args.length > 0) ? args[0] : null;
                        final boolean isTargetingDisabled = arg0 != null && arg0.toString().contains("disabled");
                        final WebElement target = isTargetingDisabled ? disabledElement : inputElement;
                        if ("findElement".equals(name))
                        {
                            return target;
                        }
                        if ("findElements".equals(name))
                        {
                            return List.of(target);
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(mockDriver);

            final AiTool tool = this.registry.getTool("browser_assert_element_state").orElseThrow();

            // 1. Asserting 'readonly' should SUCCEED
            final ObjectNode successArgs = MAPPER.createObjectNode();
            successArgs.put("selector", "#readonly-input");
            successArgs.put("state", "readonly");
            final ToolResult successResult = tool.execute(new ToolCall("call-readonly", "browser_assert_element_state", successArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, successResult.status());
            final JsonNode successJson = MAPPER.readTree(successResult.content());
            Assertions.assertEquals("SUCCESS", successJson.path("status").asText());
            Assertions.assertEquals("readonly", successJson.path("state").asText());

            // 2. Asserting 'editable' on a readonly input must THROW AssertionError
            final ObjectNode failArgs = MAPPER.createObjectNode();
            failArgs.put("selector", "#readonly-input");
            failArgs.put("state", "editable");
            Assertions.assertThrows(AssertionError.class, () ->
            {
                tool.execute(new ToolCall("call-editable", "browser_assert_element_state", failArgs), null);
            });

            // 2b. Asserting 'editable' with negated=true on readonly input should SUCCEED (evaluates not_editable)
            final ObjectNode negatedEditableArgs = MAPPER.createObjectNode();
            negatedEditableArgs.put("selector", "#readonly-input");
            negatedEditableArgs.put("state", "editable");
            negatedEditableArgs.put("negated", true);
            final ToolResult negatedEditableResult = tool.execute(new ToolCall("call-negated-editable", "browser_assert_element_state", negatedEditableArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, negatedEditableResult.status());

            // 2c. Asserting 'readonly' with negated=true on readonly input must THROW AssertionError (evaluates not_readonly)
            final ObjectNode negatedReadonlyArgs = MAPPER.createObjectNode();
            negatedReadonlyArgs.put("selector", "#readonly-input");
            negatedReadonlyArgs.put("state", "readonly");
            negatedReadonlyArgs.put("negated", true);
            Assertions.assertThrows(AssertionError.class, () ->
            {
                tool.execute(new ToolCall("call-negated-readonly", "browser_assert_element_state", negatedReadonlyArgs), null);
            });

            // 2d. Asserting 'editable' with negated=true on disabled input should SUCCEED (disabled is not editable)
            final ObjectNode disabledNegatedEditableArgs = MAPPER.createObjectNode();
            disabledNegatedEditableArgs.put("selector", "#disabled-input");
            disabledNegatedEditableArgs.put("state", "editable");
            disabledNegatedEditableArgs.put("negated", true);
            final ToolResult disabledNegatedEditableResult = tool.execute(new ToolCall("call-dis-neg-editable", "browser_assert_element_state", disabledNegatedEditableArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, disabledNegatedEditableResult.status());

            // 2e. Asserting 'readonly' with negated=true on disabled input should SUCCEED (disabled is not readonly)
            final ObjectNode disabledNegatedReadonlyArgs = MAPPER.createObjectNode();
            disabledNegatedReadonlyArgs.put("selector", "#disabled-input");
            disabledNegatedReadonlyArgs.put("state", "readonly");
            disabledNegatedReadonlyArgs.put("negated", true);
            final ToolResult disabledNegatedReadonlyResult = tool.execute(new ToolCall("call-dis-neg-readonly", "browser_assert_element_state", disabledNegatedReadonlyArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, disabledNegatedReadonlyResult.status());

            // 2f. Direct assertion of 'not_editable' and 'not_readonly' on disabled input should SUCCEED
            final ObjectNode disabledDirectArgs = MAPPER.createObjectNode();
            disabledDirectArgs.put("selector", "#disabled-input");
            disabledDirectArgs.put("state", "not_editable, not_readonly");
            final ToolResult disabledDirectResult = tool.execute(new ToolCall("call-dis-direct", "browser_assert_element_state", disabledDirectArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, disabledDirectResult.status());

            // 3. Asserting compound state 'visible, enabled' should SUCCEED
            final ObjectNode compoundSuccessArgs = MAPPER.createObjectNode();
            compoundSuccessArgs.put("selector", "#readonly-input");
            compoundSuccessArgs.put("state", "visible, enabled");
            final ToolResult compoundResult = tool.execute(new ToolCall("call-compound", "browser_assert_element_state", compoundSuccessArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, compoundResult.status());
            final JsonNode compoundJson = MAPPER.readTree(compoundResult.content());
            Assertions.assertEquals("visible, enabled", compoundJson.path("state").asText());
            Assertions.assertTrue(compoundJson.has("states"));
            Assertions.assertEquals(2, compoundJson.path("states").size());

            // 4. Asserting compound states via 'states' array should SUCCEED
            final ObjectNode arraySuccessArgs = MAPPER.createObjectNode();
            arraySuccessArgs.put("selector", "#readonly-input");
            arraySuccessArgs.put("state", "visible");
            final ArrayNode statesArr = arraySuccessArgs.putArray("states");
            statesArr.add("visible");
            statesArr.add("enabled");
            statesArr.add("readonly");
            final ToolResult arrayResult = tool.execute(new ToolCall("call-array", "browser_assert_element_state", arraySuccessArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, arrayResult.status());

            // 5. Asserting compound state with a failing condition ('visible, disabled') must THROW AssertionError
            final ObjectNode compoundFailArgs = MAPPER.createObjectNode();
            compoundFailArgs.put("selector", "#readonly-input");
            compoundFailArgs.put("state", "visible, disabled");
            Assertions.assertThrows(AssertionError.class, () ->
            {
                tool.execute(new ToolCall("call-compound-fail", "browser_assert_element_state", compoundFailArgs), null);
            });
        }
        finally
        {
            Configuration.timeout = originalTimeout;
        }
    }

    @Test
    public void testAssertElementStateEmptyAndNotEmptyToolExecution() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 200;
        try
        {
            final AtomicReference<String> inputValue = new AtomicReference<>("");
            final WebElement inputElement = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) ->
                    {
                        final String name = method.getName();
                        if ("toString".equals(name))
                        {
                            return "MockWebElement[input#target-input]";
                        }
                        if ("isDisplayed".equals(name) || "isEnabled".equals(name))
                        {
                            return true;
                        }
                        if ("getTagName".equals(name))
                        {
                            return "input";
                        }
                        if ("getText".equals(name))
                        {
                            return "";
                        }
                        if ("getAttribute".equals(name))
                        {
                            final String attr = (String) args[0];
                            if ("value".equals(attr))
                            {
                                return inputValue.get();
                            }
                            if ("id".equals(attr))
                            {
                                return "target-input";
                            }
                            return null;
                        }
                        if ("findElements".equals(name))
                        {
                            return Collections.emptyList();
                        }
                        return null;
                    }
            );

            final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) ->
                    {
                        final String name = method.getName();
                        final By by = (args != null && args.length > 0 && args[0] instanceof By b) ? b : null;
                        if (by != null && by.toString().contains("missing"))
                        {
                            if ("findElement".equals(name))
                            {
                                throw new NoSuchElementException("Element not found: " + by);
                            }
                            if ("findElements".equals(name))
                            {
                                return Collections.emptyList();
                            }
                        }
                        if ("findElement".equals(name))
                        {
                            return inputElement;
                        }
                        if ("findElements".equals(name))
                        {
                            return List.of(inputElement);
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(mockDriver);

            final AiTool stateTool = this.registry.getTool("browser_assert_element_state").orElseThrow();
            final AiTool textTool = this.registry.getTool("browser_assert_text").orElseThrow();

            // 1. Verify schema enum contains 'empty' and 'not_empty'
            final JsonNode stateDefProps = stateTool.getDefinition().parametersSchema().path("properties");
            final JsonNode stateEnum = stateDefProps.path("state").path("enum");
            boolean hasEmptyInEnum = false;
            boolean hasNotEmptyInEnum = false;
            if (stateEnum.isArray())
            {
                for (final JsonNode n : stateEnum)
                {
                    if ("empty".equals(n.asText()))
                    {
                        hasEmptyInEnum = true;
                    }
                    if ("not_empty".equals(n.asText()))
                    {
                        hasNotEmptyInEnum = true;
                    }
                }
            }
            Assertions.assertTrue(hasEmptyInEnum, "assert_element_state schema state enum must include 'empty'");
            Assertions.assertTrue(hasNotEmptyInEnum, "assert_element_state schema state enum must include 'not_empty'");

            // 2. Empty input: 'empty' succeeds, 'not_empty' fails
            final ObjectNode emptyArgs = MAPPER.createObjectNode();
            emptyArgs.put("selector", "#target-input");
            emptyArgs.put("state", "empty");
            final ToolResult emptyRes = stateTool.execute(new ToolCall("call-empty-pass", "browser_assert_element_state", emptyArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, emptyRes.status());

            final ObjectNode notEmptyArgs = MAPPER.createObjectNode();
            notEmptyArgs.put("selector", "#target-input");
            notEmptyArgs.put("state", "not_empty");
            Assertions.assertThrows(AssertionError.class, () ->
            {
                stateTool.execute(new ToolCall("call-not-empty-fail", "browser_assert_element_state", notEmptyArgs), null);
            });

            // 3. Populated input: 'not_empty' succeeds, 'empty' fails
            inputValue.set("JohnDoe");
            final ToolResult notEmptyRes = stateTool.execute(new ToolCall("call-not-empty-pass", "browser_assert_element_state", notEmptyArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, notEmptyRes.status());

            Assertions.assertThrows(AssertionError.class, () ->
            {
                stateTool.execute(new ToolCall("call-empty-fail", "browser_assert_element_state", emptyArgs), null);
            });

            // 4. Negated empty assertion: on populated input succeeds, on empty input fails
            final ObjectNode negatedEmptyArgs = MAPPER.createObjectNode();
            negatedEmptyArgs.put("selector", "#target-input");
            negatedEmptyArgs.put("state", "empty");
            negatedEmptyArgs.put("negated", true);
            final ToolResult negatedEmptyRes = stateTool.execute(new ToolCall("call-neg-empty-pass", "browser_assert_element_state", negatedEmptyArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, negatedEmptyRes.status());

            inputValue.set("");
            Assertions.assertThrows(AssertionError.class, () ->
            {
                stateTool.execute(new ToolCall("call-neg-empty-fail", "browser_assert_element_state", negatedEmptyArgs), null);
            });

            // 5. assert_text with expectedText="" on empty input succeeds, on populated input fails
            final ObjectNode emptyTextArgs = MAPPER.createObjectNode();
            emptyTextArgs.put("selector", "#target-input");
            emptyTextArgs.put("expectedText", "");
            final ToolResult emptyTextRes = textTool.execute(new ToolCall("call-text-empty-pass", "browser_assert_text", emptyTextArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, emptyTextRes.status());

            inputValue.set("JohnDoe");
            Assertions.assertThrows(AssertionError.class, () ->
            {
                textTool.execute(new ToolCall("call-text-empty-fail", "browser_assert_text", emptyTextArgs), null);
            });

            // 6. matchesElementText on input with value "JohnDoe" returns false for "", and true for ""
            Assertions.assertFalse(BrowserToolProvider.matchesElementText(inputElement, "", false, false),
                    "matchesElementText must not return true for empty text on populated input");
            inputValue.set("");
            Assertions.assertTrue(BrowserToolProvider.matchesElementText(inputElement, "", false, false),
                    "matchesElementText must return true for empty text on empty input");

            // 7. assert_text negated on non-existent selector returns ToolResult.error with target not found
            final ObjectNode missingNegatedArgs = MAPPER.createObjectNode();
            missingNegatedArgs.put("selector", "#missing-selector");
            missingNegatedArgs.put("expectedText", "");
            missingNegatedArgs.put("negated", true);
            final ToolResult missingNegatedRes = textTool.execute(new ToolCall("call-missing-neg-fail", "browser_assert_text", missingNegatedArgs), null);
            Assertions.assertEquals(ToolResult.Status.ERROR, missingNegatedRes.status());
            Assertions.assertTrue(missingNegatedRes.content().contains("Target element not found in DOM"),
                    "assert_text negated on non-existent selector must report target element not found");

            // 8. assert_attribute with expectedValue="" on populated input fails, on empty input succeeds
            final AiTool attrTool = this.registry.getTool("browser_assert_attribute").orElseThrow();
            inputValue.set("JohnDoe");
            final ObjectNode emptyAttrArgs = MAPPER.createObjectNode();
            emptyAttrArgs.put("selector", "#target-input");
            emptyAttrArgs.put("attribute", "value");
            emptyAttrArgs.put("expectedValue", "");
            Assertions.assertThrows(AssertionError.class, () ->
            {
                attrTool.execute(new ToolCall("call-attr-empty-fail", "browser_assert_attribute", emptyAttrArgs), null);
            });

            inputValue.set("");
            final ToolResult emptyAttrPassRes = attrTool.execute(new ToolCall("call-attr-empty-pass", "browser_assert_attribute", emptyAttrArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, emptyAttrPassRes.status());
        }
        finally
        {
            Configuration.timeout = originalTimeout;
        }
    }

    @Test
    public void testAssertElementStateMultiCandidateVisibilityFallback() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 200;
        try
        {
            final WebElement hiddenTile = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("isDisplayed".equals(name))
                        {
                            return false;
                        }
                        if ("isEnabled".equals(name))
                        {
                            return true;
                        }
                        if ("getTagName".equals(name))
                        {
                            return "div";
                        }
                        if ("getAttribute".equals(name) && "class".equals(args[0]))
                        {
                            return "product-tile slick-slide";
                        }
                        if ("findElements".equals(name))
                        {
                            return Collections.emptyList();
                        }
                        return null;
                    }
            );

            final WebElement visibleTile = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("isDisplayed".equals(name))
                        {
                            return true;
                        }
                        if ("isEnabled".equals(name))
                        {
                            return true;
                        }
                        if ("getTagName".equals(name))
                        {
                            return "div";
                        }
                        if ("getAttribute".equals(name) && "class".equals(args[0]))
                        {
                            return "product-tile slick-slide slick-active";
                        }
                        if ("findElements".equals(name))
                        {
                            return Collections.emptyList();
                        }
                        return null;
                    }
            );

            final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("findElement".equals(name))
                        {
                            return hiddenTile;
                        }
                        if ("findElements".equals(name))
                        {
                            return List.of(hiddenTile, visibleTile);
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(mockDriver);

            final AiTool tool = this.registry.getTool("browser_assert_element_state").orElseThrow();

            // 1. Asserting 'visible' on selector matching [hiddenTile, visibleTile] should succeed via fallback
            final ObjectNode visibleArgs = MAPPER.createObjectNode();
            visibleArgs.put("selector", ".product-tile");
            visibleArgs.put("state", "visible");
            final ToolResult visibleResult = tool.execute(new ToolCall("call-visible", "browser_assert_element_state", visibleArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, visibleResult.status());

            // 2. Asserting 'displayed' (synonym) should normalize to 'visible' and succeed
            final ObjectNode displayedArgs = MAPPER.createObjectNode();
            displayedArgs.put("selector", ".product-tile");
            displayedArgs.put("state", "displayed");
            final ToolResult displayedResult = tool.execute(new ToolCall("call-displayed", "browser_assert_element_state", displayedArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, displayedResult.status());

            // 3. Asserting 'hidden' when a visible candidate exists must THROW AssertionError
            final ObjectNode hiddenArgs = MAPPER.createObjectNode();
            hiddenArgs.put("selector", ".product-tile");
            hiddenArgs.put("state", "hidden");
            Assertions.assertThrows(AssertionError.class, () ->
            {
                tool.execute(new ToolCall("call-hidden", "browser_assert_element_state", hiddenArgs), null);
            });

            // 4. If driver only returns hidden elements, asserting 'visible' throws and 'hidden' succeeds
            final MockJsDriver allHiddenDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("findElement".equals(name))
                        {
                            return hiddenTile;
                        }
                        if ("findElements".equals(name))
                        {
                            return List.of(hiddenTile, hiddenTile);
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(allHiddenDriver);

            Assertions.assertThrows(AssertionError.class, () ->
            {
                tool.execute(new ToolCall("call-all-hidden-visible", "browser_assert_element_state", visibleArgs), null);
            });

            final ToolResult allHiddenResult = tool.execute(new ToolCall("call-all-hidden-pass", "browser_assert_element_state", hiddenArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, allHiddenResult.status());
        }
        finally
        {
            Configuration.timeout = originalTimeout;
        }
    }

    @Test
    public void testAssertElementStateAutoScrollsOffscreenElement() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 200;
        try
        {
            final AtomicBoolean scrolled = new AtomicBoolean(false);

            final WebElement offscreenButton = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("isDisplayed".equals(name))
                        {
                            return scrolled.get();
                        }
                        if ("isEnabled".equals(name))
                        {
                            return true;
                        }
                        if ("getTagName".equals(name))
                        {
                            return "button";
                        }
                        if ("getAttribute".equals(name) && "id".equals(args[0]))
                        {
                            return "checkout-btn";
                        }
                        if ("findElements".equals(name))
                        {
                            return Collections.emptyList();
                        }
                        return null;
                    }
            );

            final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("executeScript".equals(name))
                        {
                            final String script = args != null && args.length > 0 ? String.valueOf(args[0]) : "";
                            if (script.contains("scrollIntoView"))
                            {
                                scrolled.set(true);
                            }
                            return Collections.emptyMap();
                        }
                        if ("findElement".equals(name))
                        {
                            return offscreenButton;
                        }
                        if ("findElements".equals(name))
                        {
                            return List.of(offscreenButton);
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(mockDriver);

            final AiTool tool = this.registry.getTool("browser_assert_element_state").orElseThrow();

            final ObjectNode assertArgs = MAPPER.createObjectNode();
            assertArgs.put("selector", "#checkout-btn");
            assertArgs.put("state", "visible, enabled");

            final ToolResult result = tool.execute(new ToolCall("call-offscreen-checkout", "browser_assert_element_state", assertArgs), null);

            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
            Assertions.assertTrue(scrolled.get(), "Element must have been scrolled into view when initially off-screen");

            final JsonNode json = MAPPER.readTree(result.content());
            Assertions.assertEquals("SUCCESS", json.path("status").asText());
            Assertions.assertEquals("visible, enabled", json.path("state").asText());
        }
        finally
        {
            Configuration.timeout = originalTimeout;
        }
    }

    @Test
    public void testAssertElementStateDoesNotScrollWhenAlreadyVisible() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 200;
        try
        {
            final AtomicBoolean scrolled = new AtomicBoolean(false);

            final WebElement visibleButton = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("isDisplayed".equals(name) || "isEnabled".equals(name))
                        {
                            return true;
                        }
                        if ("getTagName".equals(name))
                        {
                            return "button";
                        }
                        if ("getAttribute".equals(name) && "id".equals(args[0]))
                        {
                            return "visible-btn";
                        }
                        if ("findElements".equals(name))
                        {
                            return Collections.emptyList();
                        }
                        return null;
                    }
            );

            final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("executeScript".equals(name))
                        {
                            final String script = args != null && args.length > 0 ? String.valueOf(args[0]) : "";
                            if (script.contains("scrollIntoView"))
                            {
                                scrolled.set(true);
                            }
                            return Collections.emptyMap();
                        }
                        if ("findElement".equals(name))
                        {
                            return visibleButton;
                        }
                        if ("findElements".equals(name))
                        {
                            return List.of(visibleButton);
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(mockDriver);

            final AiTool tool = this.registry.getTool("browser_assert_element_state").orElseThrow();

            final ObjectNode assertArgs = MAPPER.createObjectNode();
            assertArgs.put("selector", "#visible-btn");
            assertArgs.put("state", "visible, enabled");

            final ToolResult result = tool.execute(new ToolCall("call-visible-btn", "browser_assert_element_state", assertArgs), null);

            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
            Assertions.assertFalse(scrolled.get(), "Element must not be scrolled into view when already visible");

            final JsonNode json = MAPPER.readTree(result.content());
            Assertions.assertEquals("SUCCESS", json.path("status").asText());
        }
        finally
        {
            Configuration.timeout = originalTimeout;
        }
    }

    @Test
    public void testAssertElementStateDoesNotScrollForHiddenState() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 200;
        try
        {
            final AtomicBoolean scrolled = new AtomicBoolean(false);

            final WebElement hiddenButton = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("isDisplayed".equals(name))
                        {
                            return false;
                        }
                        if ("getTagName".equals(name))
                        {
                            return "button";
                        }
                        if ("getAttribute".equals(name) && "id".equals(args[0]))
                        {
                            return "hidden-btn";
                        }
                        if ("findElements".equals(name))
                        {
                            return Collections.emptyList();
                        }
                        return null;
                    }
            );

            final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("executeScript".equals(name))
                        {
                            final String script = args != null && args.length > 0 ? String.valueOf(args[0]) : "";
                            if (script.contains("scrollIntoView"))
                            {
                                scrolled.set(true);
                            }
                            return Collections.emptyMap();
                        }
                        if ("findElement".equals(name))
                        {
                            return hiddenButton;
                        }
                        if ("findElements".equals(name))
                        {
                            return List.of(hiddenButton);
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(mockDriver);

            final AiTool tool = this.registry.getTool("browser_assert_element_state").orElseThrow();

            final ObjectNode assertArgs = MAPPER.createObjectNode();
            assertArgs.put("selector", "#hidden-btn");
            assertArgs.put("state", "hidden");

            final ToolResult result = tool.execute(new ToolCall("call-hidden-btn", "browser_assert_element_state", assertArgs), null);

            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
            Assertions.assertFalse(scrolled.get(), "Element must not be scrolled into view when asserting hidden state");

            final JsonNode json = MAPPER.readTree(result.content());
            Assertions.assertEquals("SUCCESS", json.path("status").asText());
            Assertions.assertEquals("hidden", json.path("state").asText());
        }
        finally
        {
            Configuration.timeout = originalTimeout;
        }
    }

    @Test
    public void testAssertAttributeSuccessAndFailure() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 200;
        try
        {
            final WebElement inputElement = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("isDisplayed".equals(name))
                        {
                            return true;
                        }
                        if ("getTagName".equals(name))
                        {
                            return "input";
                        }
                        if ("getAttribute".equals(name))
                        {
                            final String attr = (String) args[0];
                            if ("placeholder".equals(attr))
                            {
                                return "Enter your email address";
                            }
                            if ("id".equals(attr))
                            {
                                return "email-field";
                            }
                            return null;
                        }
                        if ("findElements".equals(name))
                        {
                            return Collections.emptyList();
                        }
                        return null;
                    }
            );

            final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("findElement".equals(name))
                        {
                            return inputElement;
                        }
                        if ("findElements".equals(name))
                        {
                            return List.of(inputElement);
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(mockDriver);

            final AiTool tool = this.registry.getTool("browser_assert_attribute").orElseThrow();

            // 1. Asserting substring attribute match should SUCCEED
            final ObjectNode successArgs = MAPPER.createObjectNode();
            successArgs.put("selector", "#email-field");
            successArgs.put("attribute", "placeholder");
            successArgs.put("expectedValue", "email");
            successArgs.put("exact", false);
            final ToolResult successResult = tool.execute(new ToolCall("call-attr", "browser_assert_attribute", successArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, successResult.status());
            final JsonNode successJson = MAPPER.readTree(successResult.content());
            Assertions.assertEquals("SUCCESS", successJson.path("status").asText());
            Assertions.assertEquals("placeholder", successJson.path("attribute").asText());

            // 2. Asserting mismatched attribute value must THROW AssertionError
            final ObjectNode failArgs = MAPPER.createObjectNode();
            failArgs.put("selector", "#email-field");
            failArgs.put("attribute", "placeholder");
            failArgs.put("expectedValue", "First Name");
            failArgs.put("exact", false);
            Assertions.assertThrows(AssertionError.class, () ->
            {
                tool.execute(new ToolCall("call-attr-fail", "browser_assert_attribute", failArgs), null);
            });
        }
        finally
        {
            Configuration.timeout = originalTimeout;
        }
    }

    @Test
    public void testSelectToolAllowsHiddenSelectElementsWithSelect2() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 200;
        try
        {
            final AtomicBoolean optionSelected = new AtomicBoolean(false);
            final WebElement optionElement = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("getTagName".equals(name))
                        {
                            return "option";
                        }
                        if ("isSelected".equals(name))
                        {
                            return optionSelected.get();
                        }
                        if ("setSelected".equals(name) || "click".equals(name))
                        {
                            optionSelected.set(true);
                            return null;
                        }
                        if ("getText".equals(name))
                        {
                            return "15 Miles";
                        }
                        if ("getAttribute".equals(name))
                        {
                            final String attr = (String) args[0];
                            if ("value".equals(attr))
                            {
                                return "15 Miles";
                            }
                            return "";
                        }
                        if ("isEnabled".equals(name))
                        {
                            return true;
                        }
                        return null;
                    }
            );

            final WebElement selectElement = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("isDisplayed".equals(name))
                        {
                            // Visually hidden by Select2
                            return false;
                        }
                        if ("isEnabled".equals(name))
                        {
                            return true;
                        }
                        if ("getTagName".equals(name))
                        {
                            return "select";
                        }
                        if ("getAttribute".equals(name))
                        {
                            final String attr = (String) args[0];
                            if ("id".equals(attr))
                            {
                                return "radius";
                            }
                            if ("class".equals(attr))
                            {
                                return "form-control select2-hidden-accessible";
                            }
                            if ("multiple".equals(attr))
                            {
                                return null;
                            }
                            return null;
                        }
                        if ("findElements".equals(name))
                        {
                            return List.of(optionElement);
                        }
                        return null;
                    }
            );

            final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("executeScript".equals(name))
                        {
                            optionSelected.set(true);
                            return Collections.emptyMap();
                        }
                        if ("findElement".equals(name))
                        {
                            return selectElement;
                        }
                        if ("findElements".equals(name))
                        {
                            return List.of(selectElement);
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(mockDriver);

            final AiTool tool = this.registry.getTool("select").orElseThrow();
            final ObjectNode selectArgs = MAPPER.createObjectNode();
            selectArgs.put("selector", "#radius");
            selectArgs.put("value", "15 Miles");

            final ToolResult result = tool.execute(new ToolCall("call-select-1", "select", selectArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
            Assertions.assertTrue(optionSelected.get(), "Option must be selected on the hidden select element");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
        }
    }

    @Test
    public void testSelectToolFastPathForHiddenSelectElement() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 200;
        try
        {
            final AtomicBoolean scriptExecuted = new AtomicBoolean(false);
            final WebElement selectElement = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("getTagName".equals(name))
                        {
                            return "select";
                        }
                        if ("isDisplayed".equals(name))
                        {
                            return false;
                        }
                        if ("isEnabled".equals(name))
                        {
                            return true;
                        }
                        if ("getAttribute".equals(name))
                        {
                            final String attr = (String) args[0];
                            if ("id".equals(attr))
                            {
                                return "category";
                            }
                            return null;
                        }
                        return null;
                    }
            );

            final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) -> {
                        final String name = method.getName();
                        if ("executeScript".equals(name))
                        {
                            final String script = args[0] != null ? args[0].toString() : "";
                            if (script.contains("domSelected") || script.contains("options"))
                            {
                                scriptExecuted.set(true);
                                return "domSelected";
                            }
                            return "{}";
                        }
                        if ("findElement".equals(name))
                        {
                            return selectElement;
                        }
                        if ("findElements".equals(name))
                        {
                            return List.of(selectElement);
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(mockDriver);

            final AiTool tool = this.registry.getTool("select").orElseThrow();
            final ObjectNode selectArgs = MAPPER.createObjectNode();
            selectArgs.put("selector", "#category");
            selectArgs.put("value", "Skincare");

            final ToolResult result = tool.execute(new ToolCall("call-select-fast", "select", selectArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
            Assertions.assertTrue(scriptExecuted.get(), "executeScript must be executed and handled via domSelected");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
        }
    }

    @Test
    public void testAssertCountBatchVisibilityUsesJavaScriptExecutorWhenAvailable() throws Exception
    {
        final AtomicBoolean batchScriptCalled = new AtomicBoolean(false);
        final WebElement buttonElement = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getTagName".equals(name))
                    {
                        return "button";
                    }
                    if ("isDisplayed".equals(name))
                    {
                        return true;
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("executeScript".equals(name))
                    {
                        final String script = (String) args[0];
                        if (script != null && script.contains("getClientRects"))
                        {
                            batchScriptCalled.set(true);
                            return 25;
                        }
                        return Collections.emptyMap();
                    }
                    if ("findElement".equals(name))
                    {
                        return buttonElement;
                    }
                    if ("findElements".equals(name))
                    {
                        return Collections.nCopies(25, buttonElement);
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        try
        {
            final AiTool tool = this.registry.getTool("assert_count").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", ".results.striped button");
            args.put("count", 25);
            args.put("operator", "EXACT");
            args.put("visibleOnly", true);

            final ToolResult result = tool.execute(new ToolCall("call-cnt-batch", "assert_count", args), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
            Assertions.assertTrue(batchScriptCalled.get(), "Batch visibility script must be invoked via JavascriptExecutor");
        }
        finally
        {
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testInspectToolResolvesFlexibleSelectorAndPassesElementToJavaScript() throws Exception
    {
        final AtomicBoolean inspectScriptCalled = new AtomicBoolean(false);
        final AtomicReference<WebElement> passedElement = new AtomicReference<>();
        final AtomicReference<String> passedSelector = new AtomicReference<>();

        final WebElement articleElement = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getTagName".equals(name))
                    {
                        return "article";
                    }
                    if ("isDisplayed".equals(name))
                    {
                        return true;
                    }
                    if ("getText".equals(name))
                    {
                        return "Modern Sage Sweaters";
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("executeScript".equals(name))
                    {
                        final String script = (String) args[0];
                        if (script != null && script.contains("return (function(el, sel)"))
                        {
                            inspectScriptCalled.set(true);
                            final Object[] scriptArgs = (args.length > 1 && args[1] instanceof Object[]) ? (Object[]) args[1] : new Object[0];
                            if (scriptArgs.length > 0 && scriptArgs[0] instanceof WebElement we)
                            {
                                passedElement.set(we);
                            }
                            if (scriptArgs.length > 1 && scriptArgs[1] instanceof String sel)
                            {
                                passedSelector.set(sel);
                            }
                            return "{\"selector\":\"" + passedSelector.get() + "\",\"tagName\":\"article\",\"outerHTML\":\"<article>Modern Sage Sweaters</article>\",\"text\":\"Modern Sage Sweaters\",\"visible\":true,\"boundingBox\":{\"x\":100,\"y\":200,\"width\":300,\"height\":400}}";
                        }
                        return Collections.emptyMap();
                    }
                    if ("findElement".equals(name))
                    {
                        return articleElement;
                    }
                    if ("findElements".equals(name))
                    {
                        return List.of(articleElement);
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        try
        {
            final AiTool tool = this.registry.getTool("inspect").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            final String selector = "article.product-card:has-text(\"Modern Sage Sweaters\")";
            args.put("selector", selector);

            final ToolResult result = tool.execute(new ToolCall("call-inspect-1", "inspect", args), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
            Assertions.assertTrue(inspectScriptCalled.get(), "Inspect script must be invoked via executeJavaScript");
            Assertions.assertSame(articleElement, passedElement.get(), "Resolved WebElement must be passed as arguments[0] to JavaScript");
            Assertions.assertEquals(selector, passedSelector.get(), "Original selector must be passed as arguments[1] to JavaScript");
            Assertions.assertTrue(result.content().contains("Modern Sage Sweaters"), "Result must contain element details");
        }
        finally
        {
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testInspectToolReturnsErrorWhenElementNotFound() throws Exception
    {
        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    if ("findElement".equals(name))
                    {
                        throw new NoSuchElementException("Element not found");
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 50;
        try
        {
            final AiTool tool = this.registry.getTool("inspect").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", ".non-existent-element");

            final ToolResult result = tool.execute(new ToolCall("call-inspect-2", "inspect", args), null);
            Assertions.assertEquals(ToolResult.Status.ERROR, result.status());
            Assertions.assertTrue(result.content().contains("Element not found for selector"), "Result must indicate element not found");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testInspectVisualToolResolvesFlexibleSelectorAndCapturesBoundingBox() throws Exception
    {
        final AtomicBoolean rectScriptCalled = new AtomicBoolean(false);
        final AtomicReference<WebElement> passedElement = new AtomicReference<>();

        final BufferedImage testImage = new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB);
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(testImage, "png", baos);
        final byte[] testPngBytes = baos.toByteArray();

        final WebElement buttonElement = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getTagName".equals(name))
                    {
                        return "button";
                    }
                    if ("isDisplayed".equals(name))
                    {
                        return true;
                    }
                    return null;
                }
        );

        final MockJsScreenshotDriver mockDriver = createProxy(MockJsScreenshotDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getScreenshotAs".equals(name))
                    {
                        return testPngBytes;
                    }
                    if ("executeScript".equals(name))
                    {
                        final String script = (String) args[0];
                        if (script != null && script.contains("Math.max(0, Math.round(r.left))"))
                        {
                            rectScriptCalled.set(true);
                            final Object[] scriptArgs = (args.length > 1 && args[1] instanceof Object[]) ? (Object[]) args[1] : new Object[0];
                            if (scriptArgs.length > 0 && scriptArgs[0] instanceof WebElement we)
                            {
                                passedElement.set(we);
                            }
                            return Map.of("x", 10, "y", 10, "w", 30, "h", 30);
                        }
                        return Collections.emptyMap();
                    }
                    if ("findElement".equals(name))
                    {
                        return buttonElement;
                    }
                    if ("findElements".equals(name))
                    {
                        return List.of(buttonElement);
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        try
        {
            final AiTool tool = this.registry.getTool("inspect_visual").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            final String selector = "button:has-text(\"Add to Cart\")";
            args.put("selector", selector);

            final ToolResult result = tool.execute(new ToolCall("call-visual-1", "inspect_visual", args), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
            Assertions.assertTrue(rectScriptCalled.get(), "Bounding box script must be called");
            Assertions.assertSame(buttonElement, passedElement.get(), "Resolved WebElement must be passed as arguments[0] to JavaScript");
            Assertions.assertNotNull(result.artifacts().get("crop_" + selector), "Visual crop artifact must be present");
        }
        finally
        {
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testMatchesCandidateProgressiveMatchingLiteralEscapeAndWhitespace()
    {
        // Tier 1: Exact and Substring literal match
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("Simple Text", "Simple Text", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("Prefix Simple Text Suffix", "Simple Text", false, false));
        // Windows path preservation (must not corrupt \n in \new)
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("C:\\new\\test.txt", "C:\\new\\test.txt", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("File located at C:\\new\\test.txt on drive", "C:\\new\\test.txt", false, false));

        // Tier 2: Escape-interpreted match (literal \n in expectedText matches real ASCII 10 newline in candidate)
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("CART\n1", "CART\\n1", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("Header\nCART\n1\nFooter", "CART\\n1", false, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("First\r\nSecond\tThird", "First\\r\\nSecond\\tThird", false, true));

        // Tier 3: Whitespace-collapsed fallback (literal \n in expectedText collapsed to space, matching single-line space)
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("CART 1", "CART\\n1", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("Shopping CART 1 Item", "CART\\n1", false, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("CART\n\n\n1", "CART\\n1", false, true));

        // Regex mode
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("CART\n1", "CART\\s*\\d+", true, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("CART 42", "CART\\s*\\d+", true, false));

        // Mismatches
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("CART 0", "CART\\n1", false, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("Empty", "Different", false, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate(null, "CART\\n1", false, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("CART 1", null, false, false));
    }

    @Test
    public void testMatchesCandidateNormalizesUnicodeSpacesWhilePreservingBoundaries()
    {
        // NBSP (U+00A0) in substring and exact matching
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("Step 2\u00a0/\u00a04", "2 / 4", false, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("Step 2\u00a0/\u00a04", "Step 2 / 4", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("€\u00a0449,00", "€ 449,00", false, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("€\u00a0449,00", "€ 449,00", false, true));

        // Narrow no-break space (U+202F), thin space (U+2009), and figure space (U+2007)
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("6\u202fMonaten", "6 Monaten", false, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("6\u202fMonaten", "6 Monaten", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("100\u2009km", "100 km", false, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("100\u2009km", "100 km", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("1\u2007000", "1 000", false, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("1\u2007000", "1 000", false, true));

        // Mixed ASCII + Unicode whitespace runs, reverse direction, and leading/trailing Unicode spaces
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("Step  \u00a0\t\u202f2\u2009/\u00a0 4", "Step 2 / 4", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("6 Monaten", "6\u202fMonaten", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("\u00a0Step 2\u00a0/\u00a04\u202f", "Step 2 / 4", false, true));

        // Regex mode whitespace-collapsed fallback with literal spaces and \s+
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("Step 2\u00a0/\u00a04", "2\\s+/\\s+4", true, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("€\u00a0449,00", "€\\s+\\d+,\\d{2}", true, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("6\u202fMonaten", "6\\s+Monaten", true, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("100\u2009km", "^100 km$", true, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("\u00a0", "^\\s+$", true, false));

        // Symmetric blank handling for Unicode spaces (U+00A0, U+202F, U+2009, U+2007)
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("\u00a0", "", false, false));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("\u00a0", "   ", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("   ", "\u00a0", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("\u202f", "", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("\u2007", "", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("\u2007", "   ", false, true));
        Assertions.assertTrue(BrowserToolProvider.matchesCandidate("\u00a0", "   ", true, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("Hello World", "\u00a0\u00a0", false, false));

        // Token boundary preservation and negative cases (must not strip spaces or split on zero-width chars)
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("14", "1 4", false, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("1 4", "14", false, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("1\u00a04", "14", false, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("1\u00a04", "14", false, true));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("1\u00a04", "14", true, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("Step 2\u00a0/\u00a04", "2/4", false, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("Step 2\u00a0/\u00a04", "2 / 4", false, true));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("6\u202fMonaten", "6Monaten", false, false));
        Assertions.assertFalse(BrowserToolProvider.matchesCandidate("Kinder\u200bwagen", "Kinder wagen", false, false));
    }

    @Test
    public void testAssertTextFailureMessageIncludesActualElementTextPreview()
    {
        final WebElement cartElement = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getText".equals(name))
                    {
                        return "CART 0";
                    }
                    if ("getAttribute".equals(name))
                    {
                        return "CART 0";
                    }
                    if ("isDisplayed".equals(name))
                    {
                        return true;
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("findElements".equals(name))
                    {
                        return List.of(cartElement);
                    }
                    if ("findElement".equals(name))
                    {
                        return cartElement;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 50;
        try
        {
            final AiTool tool = this.registry.getTool("assert_text").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#cart-btn-anchor");
            args.put("expectedText", "CART 99");

            final AssertionError error = Assertions.assertThrows(
                    AssertionError.class,
                    () -> tool.execute(new ToolCall("call-assert-fail-1", "assert_text", args), null)
            );
            Assertions.assertTrue(error.getMessage().contains("Expected text/pattern \"CART 99\" was not found on selector \"#cart-btn-anchor\""),
                    "Error message must specify expected text and selector");
            Assertions.assertTrue(error.getMessage().contains("(Actual element text: \"CART 0\")"),
                    "Error message must include preview of actual element text");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testQueryDomResolvesComplexChainedSelectorViaPreResolvedElements() throws Exception
    {
        final AtomicBoolean queryScriptCalled = new AtomicBoolean(false);
        final AtomicReference<Object[]> capturedScriptArgs = new AtomicReference<>();

        final WebElement productCardElement = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getTagName".equals(name))
                    {
                        return "div";
                    }
                    if ("isDisplayed".equals(name))
                    {
                        return true;
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("executeScript".equals(name))
                    {
                        final String script = (String) args[0];
                        if (script != null && script.contains("queryScript"))
                        {
                            queryScriptCalled.set(true);
                        }
                        capturedScriptArgs.set(args);
                        return "[{\"tag\":\"div\",\"selector\":\"div.product-card\",\"text\":\"Premium Off-White Shirts\",\"visible\":true,\"inViewport\":true,\"dataAi\":null,\"y\":200,\"outerHtml\":\"<div>...</div>\"}]";
                    }
                    if ("findElements".equals(name))
                    {
                        return List.of(productCardElement);
                    }
                    if ("findElement".equals(name))
                    {
                        return productCardElement;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        try
        {
            final AiTool tool = this.registry.getTool("query_dom").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            final String selector = ".products-grid >> #prod-info >> nth=0";
            args.put("selector", selector);

            final ToolResult result = tool.execute(new ToolCall("call-query-dom-1", "query_dom", args), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
            final Object[] scriptArgs = capturedScriptArgs.get();
            Assertions.assertNotNull(scriptArgs, "Script arguments must be captured");
            // arguments[4] is passedElements
            final Object passedElements = scriptArgs.length > 5 ? scriptArgs[5] : (scriptArgs.length > 1 ? scriptArgs[scriptArgs.length - 1] : null);
            Assertions.assertNotNull(passedElements, "preResolved elements must be passed to executeJavaScript");
            Assertions.assertTrue(result.content().contains("Premium Off-White Shirts"), "Result must contain query_dom matches");
        }
        finally
        {
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testQueryDomResolvesPlaywrightRoleSelectorViaPreResolvedElements() throws Exception
    {
        final AtomicReference<By> capturedBy = new AtomicReference<>();
        final AtomicReference<Object[]> capturedScriptArgs = new AtomicReference<>();

        final WebElement buttonElement = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getTagName".equals(name))
                    {
                        return "button";
                    }
                    if ("isDisplayed".equals(name))
                    {
                        return true;
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("executeScript".equals(name))
                    {
                        capturedScriptArgs.set(args);
                        return "[{\"tag\":\"button\",\"selector\":\"button#checkout-btn\",\"text\":\"Checkout Now\",\"visible\":true,\"inViewport\":true,\"dataAi\":null,\"y\":200,\"outerHtml\":\"<button>Checkout Now</button>\"}]";
                    }
                    if ("findElements".equals(name))
                    {
                        if (args != null && args.length > 0 && args[0] instanceof By)
                        {
                            capturedBy.set((By) args[0]);
                        }
                        return List.of(buttonElement);
                    }
                    if ("findElement".equals(name))
                    {
                        return buttonElement;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        try
        {
            final AiTool tool = this.registry.getTool("query_dom").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            final String selector = "role=button[name='Checkout Now']";
            args.put("selector", selector);

            final ToolResult result = tool.execute(new ToolCall("call-query-dom-role", "query_dom", args), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
            Assertions.assertNotNull(capturedBy.get(), "By locator must be passed to driver.findElements");
            Assertions.assertInstanceOf(PlaywrightBy.class, capturedBy.get(), "Locator must be resolved as PlaywrightBy");

            final Object[] scriptArgs = capturedScriptArgs.get();
            Assertions.assertNotNull(scriptArgs, "Script arguments must be captured");
            final Object passedElements = scriptArgs.length > 5 ? scriptArgs[5] : (scriptArgs.length > 1 ? scriptArgs[scriptArgs.length - 1] : null);
            Assertions.assertNotNull(passedElements, "preResolved elements must be passed to executeJavaScript");
            Assertions.assertTrue(result.content().contains("Checkout Now"), "Result must contain query_dom matches");
        }
        finally
        {
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertTextReturnsErrorWhenElementNotFoundInDom() throws Exception
    {
        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    if ("findElement".equals(name))
                    {
                        throw new NoSuchElementException("Element not found");
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 50;
        try
        {
            final AiTool tool = this.registry.getTool("assert_text").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#cart-btn-anchor .cart-count");
            args.put("expectedText", "1");

            final ToolResult result = tool.execute(new ToolCall("call-assert-not-found", "assert_text", args), null);
            Assertions.assertEquals(ToolResult.Status.ERROR, result.status());
            Assertions.assertTrue(result.content().contains("Target element not found in DOM for selector '#cart-btn-anchor .cart-count'"),
                    "Error result must specify that target element was not found in DOM");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertAttributeReturnsErrorWhenElementNotFoundInDom() throws Exception
    {
        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    if ("findElement".equals(name))
                    {
                        throw new NoSuchElementException("Element not found");
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 50;
        try
        {
            final AiTool tool = this.registry.getTool("assert_attribute").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#missing-btn");
            args.put("attribute", "disabled");
            args.put("expectedValue", "true");

            final ToolResult result = tool.execute(new ToolCall("call-assert-attr-not-found", "assert_attribute", args), null);
            Assertions.assertEquals(ToolResult.Status.ERROR, result.status());
            Assertions.assertTrue(result.content().contains("Target element not found in DOM for selector '#missing-btn'"),
                    "Error result must specify that target element was not found in DOM");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertAttributeThrowsAssertionErrorWhenValueMismatchesOnExistingElement() throws Exception
    {
        final WebElement existingElement = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getAttribute".equals(name))
                    {
                        final String attr = (String) args[0];
                        if ("disabled".equals(attr))
                        {
                            return "false";
                        }
                        return null;
                    }
                    if ("getTagName".equals(name))
                    {
                        return "button";
                    }
                    if ("isDisplayed".equals(name))
                    {
                        return true;
                    }
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("findElements".equals(name))
                    {
                        return List.of(existingElement);
                    }
                    if ("findElement".equals(name))
                    {
                        return existingElement;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 50;
        try
        {
            final AiTool tool = this.registry.getTool("assert_attribute").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#existing-btn");
            args.put("attribute", "disabled");
            args.put("expectedValue", "true");

            final AssertionError error = Assertions.assertThrows(
                    AssertionError.class,
                    () -> tool.execute(new ToolCall("call-assert-attr-mismatch", "assert_attribute", args), null)
            );
            Assertions.assertNotNull(error);
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertElementStateReturnsErrorWhenElementNotFoundInDom() throws Exception
    {
        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    if ("findElement".equals(name))
                    {
                        throw new NoSuchElementException("Element not found");
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 50;
        try
        {
            final AiTool tool = this.registry.getTool("assert_element_state").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#missing-quantity-selector");
            args.put("state", "visible");

            final ToolResult result = tool.execute(new ToolCall("call-assert-state-not-found", "assert_element_state", args), null);
            Assertions.assertEquals(ToolResult.Status.ERROR, result.status());
            Assertions.assertTrue(result.content().contains("Target element not found in DOM for selector '#missing-quantity-selector'"),
                    "Error result must specify that target element was not found in DOM");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertElementStateThrowsAssertionErrorWhenStateMismatchesOnExistingElement() throws Exception
    {
        final WebElement existingElement = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("getTagName".equals(name))
                    {
                        return "button";
                    }
                    if ("isDisplayed".equals(name))
                    {
                        return true;
                    }
                    if ("isEnabled".equals(name))
                    {
                        return false;
                    }
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) -> {
                    final String name = method.getName();
                    if ("findElements".equals(name))
                    {
                        return List.of(existingElement);
                    }
                    if ("findElement".equals(name))
                    {
                        return existingElement;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 50;
        try
        {
            final AiTool tool = this.registry.getTool("assert_element_state").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#existing-btn");
            args.put("state", "enabled");

            final AssertionError error = Assertions.assertThrows(
                    AssertionError.class,
                    () -> tool.execute(new ToolCall("call-assert-state-mismatch", "assert_element_state", args), null)
            );
            Assertions.assertNotNull(error);
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertAttributeRegexSubstringAndAnchoredMatching() throws Exception
    {
        final WebElement photoElement = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("isDisplayed".equals(name))
                    {
                        return true;
                    }
                    if ("getTagName".equals(name))
                    {
                        return "div";
                    }
                    if ("getAttribute".equals(name))
                    {
                        final String attr = (String) args[0];
                        if ("aria-label".equals(attr))
                        {
                            return "Hochgeladenes Foto mit dem Namen ifolor-image-1792586054022-1846296935174937703.jpg";
                        }
                        if ("role".equals(attr))
                        {
                            return "img";
                        }
                        return null;
                    }
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("findElements".equals(name))
                    {
                        return List.of(photoElement);
                    }
                    if ("findElement".equals(name))
                    {
                        return photoElement;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 100;
        try
        {
            final AiTool tool = this.registry.getTool("assert_attribute").orElseThrow();

            // 1. Unanchored regex matching substring prefix should SUCCEED
            final ObjectNode unanchoredArgs = MAPPER.createObjectNode();
            unanchoredArgs.put("selector", "[role=\"img\"]");
            unanchoredArgs.put("attribute", "aria-label");
            unanchoredArgs.put("expectedValue", "Hochgeladenes Foto");
            unanchoredArgs.put("regex", true);

            final ToolResult unanchoredResult = tool.execute(new ToolCall("call-regex-1", "assert_attribute", unanchoredArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, unanchoredResult.status());
            final JsonNode resJson = MAPPER.readTree(unanchoredResult.content());
            Assertions.assertEquals("SUCCESS", resJson.path("status").asText());

            // 2. Anchored full-string regex should FAIL if whole string does not match
            final ObjectNode anchoredMismatchArgs = MAPPER.createObjectNode();
            anchoredMismatchArgs.put("selector", "[role=\"img\"]");
            anchoredMismatchArgs.put("attribute", "aria-label");
            anchoredMismatchArgs.put("expectedValue", "^Hochgeladenes Foto$");
            anchoredMismatchArgs.put("regex", true);

            Assertions.assertThrows(
                    AssertionError.class,
                    () -> tool.execute(new ToolCall("call-regex-2", "assert_attribute", anchoredMismatchArgs), null)
            );

            // 3. Anchored full-string regex that matches full string should SUCCEED
            final ObjectNode anchoredSuccessArgs = MAPPER.createObjectNode();
            anchoredSuccessArgs.put("selector", "[role=\"img\"]");
            anchoredSuccessArgs.put("attribute", "aria-label");
            anchoredSuccessArgs.put("expectedValue", "^Hochgeladenes Foto.*\\.jpg$");
            anchoredSuccessArgs.put("regex", true);

            final ToolResult anchoredSuccessResult = tool.execute(new ToolCall("call-regex-3", "assert_attribute", anchoredSuccessArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, anchoredSuccessResult.status());

            // 4. Negated unanchored regex that is present should FAIL
            final ObjectNode negatedFailArgs = MAPPER.createObjectNode();
            negatedFailArgs.put("selector", "[role=\"img\"]");
            negatedFailArgs.put("attribute", "aria-label");
            negatedFailArgs.put("expectedValue", "Hochgeladenes Foto");
            negatedFailArgs.put("regex", true);
            negatedFailArgs.put("negated", true);

            Assertions.assertThrows(
                    AssertionError.class,
                    () -> tool.execute(new ToolCall("call-regex-4", "assert_attribute", negatedFailArgs), null)
            );

            // 5. Negated unanchored regex that is absent should SUCCEED
            final ObjectNode negatedSuccessArgs = MAPPER.createObjectNode();
            negatedSuccessArgs.put("selector", "[role=\"img\"]");
            negatedSuccessArgs.put("attribute", "aria-label");
            negatedSuccessArgs.put("expectedValue", "Unbekanntes Bild");
            negatedSuccessArgs.put("regex", true);
            negatedSuccessArgs.put("negated", true);

            final ToolResult negatedSuccessResult = tool.execute(new ToolCall("call-regex-5", "assert_attribute", negatedSuccessArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, negatedSuccessResult.status());
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertAttributeDefaultsToSubstringMatch() throws Exception
    {
        final WebElement photoElement = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("isDisplayed".equals(name))
                    {
                        return true;
                    }
                    if ("getTagName".equals(name))
                    {
                        return "div";
                    }
                    if ("getAttribute".equals(name))
                    {
                        final String attr = (String) args[0];
                        if ("aria-label".equals(attr))
                        {
                            return "Hochgeladenes Foto mit dem Namen ifolor-image-1792587957645-7204938647068727335.jpg";
                        }
                        if ("role".equals(attr))
                        {
                            return "img";
                        }
                        return null;
                    }
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("findElements".equals(name))
                    {
                        return List.of(photoElement);
                    }
                    if ("findElement".equals(name))
                    {
                        return photoElement;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 100;
        try
        {
            final AiTool tool = this.registry.getTool("assert_attribute").orElseThrow();

            // 1. Calling assert_attribute WITHOUT exact parameter should default to substring matching and SUCCEED
            final ObjectNode defaultSubstringArgs = MAPPER.createObjectNode();
            defaultSubstringArgs.put("selector", "[role=\"img\"]");
            defaultSubstringArgs.put("attribute", "aria-label");
            defaultSubstringArgs.put("expectedValue", "Hochgeladenes Foto");
            defaultSubstringArgs.put("regex", false);

            final ToolResult defaultResult = tool.execute(new ToolCall("call-default-1", "assert_attribute", defaultSubstringArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, defaultResult.status());
            final JsonNode defaultJson = MAPPER.readTree(defaultResult.content());
            Assertions.assertEquals("SUCCESS", defaultJson.path("status").asText());
            Assertions.assertFalse(defaultJson.path("exact").asBoolean());

            // 2. Explicitly setting exact: true on partial substring should FAIL
            final ObjectNode explicitExactFailArgs = MAPPER.createObjectNode();
            explicitExactFailArgs.put("selector", "[role=\"img\"]");
            explicitExactFailArgs.put("attribute", "aria-label");
            explicitExactFailArgs.put("expectedValue", "Hochgeladenes Foto");
            explicitExactFailArgs.put("exact", true);

            Assertions.assertThrows(
                    AssertionError.class,
                    () -> tool.execute(new ToolCall("call-exact-fail", "assert_attribute", explicitExactFailArgs), null)
            );

            // 3. Explicitly setting exact: true with complete string value should SUCCEED
            final ObjectNode explicitExactSuccessArgs = MAPPER.createObjectNode();
            explicitExactSuccessArgs.put("selector", "[role=\"img\"]");
            explicitExactSuccessArgs.put("attribute", "aria-label");
            explicitExactSuccessArgs.put("expectedValue", "Hochgeladenes Foto mit dem Namen ifolor-image-1792587957645-7204938647068727335.jpg");
            explicitExactSuccessArgs.put("exact", true);

            final ToolResult exactSuccessResult = tool.execute(new ToolCall("call-exact-success", "assert_attribute", explicitExactSuccessArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, exactSuccessResult.status());
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    void testAssertTextEmptyWithoutSelectorReturnsError() throws Exception
    {
        final AiTool tool = this.registry.getTool("browser_assert_text").orElseThrow();

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("expectedText", "");

        final ToolResult result = tool.execute(new ToolCall("call-empty-no-sel", "browser_assert_text", args), null);
        Assertions.assertEquals(ToolResult.Status.ERROR, result.status());
        Assertions.assertTrue(result.content().contains("requires specifying a target 'selector'"));
    }

    @Test
    void testNegatedAssertTextWaitsForDelayedElement() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 2000;
        try
        {
            final AtomicInteger searchCount = new AtomicInteger(0);
            final WebElement mockEl = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[]{WebElement.class},
                    (proxy, method, args) ->
                    {
                        if ("getText".equals(method.getName()))
                        {
                            return "Welcome User";
                        }
                        if ("getAttribute".equals(method.getName()))
                        {
                            return "value".equals(args[0]) ? "" : null;
                        }
                        if ("isDisplayed".equals(method.getName()))
                        {
                            return true;
                        }
                        return null;
                    }
            );

            final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) ->
                    {
                        final String name = method.getName();
                        if ("findElements".equals(name))
                        {
                            // Element does not exist initially; appears on 3rd poll attempt with different text
                            if (searchCount.incrementAndGet() < 3)
                            {
                                return Collections.emptyList();
                            }
                            return List.of(mockEl);
                        }
                        if ("findElement".equals(name))
                        {
                            if (searchCount.get() < 3)
                            {
                                throw new NoSuchElementException("Not found yet");
                            }
                            return mockEl;
                        }
                        if ("executeScript".equals(name))
                        {
                            return "complete";
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(mockDriver);

            final AiTool tool = this.registry.getTool("browser_assert_text").orElseThrow();

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#greeting");
            args.put("expectedText", "Goodbye");
            args.put("negated", true);

            final ToolResult result = tool.execute(new ToolCall("call-delayed-negated", "browser_assert_text", args), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
            Assertions.assertTrue(searchCount.get() >= 3, "Expected findElements to be polled until element appeared");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertTextEmptyExpectedTextWithoutSelectorRejection() throws Exception
    {
        final AiTool tool = this.registry.getTool("browser_assert_text").orElseThrow();

        // Plain empty expected text with no selector
        final ObjectNode args1 = MAPPER.createObjectNode();
        args1.put("expectedText", "");
        final ToolResult result1 = tool.execute(new ToolCall("call-empty-no-sel", "browser_assert_text", args1), null);
        Assertions.assertEquals(ToolResult.Status.ERROR, result1.status());
        Assertions.assertTrue(result1.content().contains("cannot be performed against root document containers ('body', 'html') or without a target selector"),
                "Error result must instruct caller to provide selector for empty text assertion");

        // Blank selector with empty expected text
        final ObjectNode args2 = MAPPER.createObjectNode();
        args2.put("selector", "   ");
        args2.put("expectedText", "");
        final ToolResult result2 = tool.execute(new ToolCall("call-blank-sel", "browser_assert_text", args2), null);
        Assertions.assertEquals(ToolResult.Status.ERROR, result2.status());
        Assertions.assertTrue(result2.content().contains("cannot be performed against root document containers ('body', 'html') or without a target selector"),
                "Error result must instruct caller to provide selector for empty text assertion");

        // 'body' selector with empty expected text
        final ObjectNode args3 = MAPPER.createObjectNode();
        args3.put("selector", "body");
        args3.put("expectedText", "");
        final ToolResult result3 = tool.execute(new ToolCall("call-body-sel", "browser_assert_text", args3), null);
        Assertions.assertEquals(ToolResult.Status.ERROR, result3.status());
        Assertions.assertTrue(result3.content().contains("cannot be performed against root document containers ('body', 'html') or without a target selector"),
                "Error result must instruct caller to provide selector for empty text assertion");

        // 'html' selector with empty expected text
        final ObjectNode args4 = MAPPER.createObjectNode();
        args4.put("selector", "html");
        args4.put("expectedText", "");
        final ToolResult result4 = tool.execute(new ToolCall("call-html-sel", "browser_assert_text", args4), null);
        Assertions.assertEquals(ToolResult.Status.ERROR, result4.status());
        Assertions.assertTrue(result4.content().contains("cannot be performed against root document containers ('body', 'html') or without a target selector"),
                "Error result must instruct caller to provide selector for empty text assertion");

        // '//body' XPath selector with empty expected text
        final ObjectNode args5 = MAPPER.createObjectNode();
        args5.put("selector", "//body");
        args5.put("expectedText", "");
        final ToolResult result5 = tool.execute(new ToolCall("call-xpath-body-sel", "browser_assert_text", args5), null);
        Assertions.assertEquals(ToolResult.Status.ERROR, result5.status());
        Assertions.assertTrue(result5.content().contains("cannot be performed against root document containers ('body', 'html') or without a target selector"),
                "Error result must instruct caller to provide selector for XPath root selector");

        // 'html > body' selector with whitespace expected text
        final ObjectNode args6 = MAPPER.createObjectNode();
        args6.put("selector", "html > body");
        args6.put("expectedText", "   ");
        final ToolResult result6 = tool.execute(new ToolCall("call-nested-root-sel", "browser_assert_text", args6), null);
        Assertions.assertEquals(ToolResult.Status.ERROR, result6.status());
        Assertions.assertTrue(result6.content().contains("cannot be performed against root document containers ('body', 'html') or without a target selector"),
                "Error result must instruct caller to provide selector for whitespace text on root selector");

        // 'css=body' selector with empty expected text
        final ObjectNode args7 = MAPPER.createObjectNode();
        args7.put("selector", "css=body");
        args7.put("expectedText", "");
        final ToolResult result7 = tool.execute(new ToolCall("call-css-body-sel", "browser_assert_text", args7), null);
        Assertions.assertEquals(ToolResult.Status.ERROR, result7.status());
        Assertions.assertTrue(result7.content().contains("cannot be performed against root document containers ('body', 'html') or without a target selector"),
                "Error result must instruct caller to provide selector for css=body");

        // ':root' selector with empty expected text
        final ObjectNode args8 = MAPPER.createObjectNode();
        args8.put("selector", ":root");
        args8.put("expectedText", "");
        final ToolResult result8 = tool.execute(new ToolCall("call-root-pseudo-sel", "browser_assert_text", args8), null);
        Assertions.assertEquals(ToolResult.Status.ERROR, result8.status());
        Assertions.assertTrue(result8.content().contains("cannot be performed against root document containers ('body', 'html') or without a target selector"),
                "Error result must instruct caller to provide selector for :root");

        // 'xpath=/html/body[1]' selector with empty expected text
        final ObjectNode args9 = MAPPER.createObjectNode();
        args9.put("selector", "xpath=/html/body[1]");
        args9.put("expectedText", "");
        final ToolResult result9 = tool.execute(new ToolCall("call-xpath-html-body-sel", "browser_assert_text", args9), null);
        Assertions.assertEquals(ToolResult.Status.ERROR, result9.status());
        Assertions.assertTrue(result9.content().contains("cannot be performed against root document containers ('body', 'html') or without a target selector"),
                "Error result must instruct caller to provide selector for xpath=/html/body[1]");

        // '//html/body' standard XPath selector with empty expected text
        final ObjectNode args10 = MAPPER.createObjectNode();
        args10.put("selector", "//html/body");
        args10.put("expectedText", "");
        final ToolResult result10 = tool.execute(new ToolCall("call-xpath-standard-html-body-sel", "browser_assert_text", args10), null);
        Assertions.assertEquals(ToolResult.Status.ERROR, result10.status());
        Assertions.assertTrue(result10.content().contains("cannot be performed against root document containers ('body', 'html') or without a target selector"),
                "Error result must instruct caller to provide selector for //html/body");

        // 'html >body' with unbalanced spacing and empty expected text
        final ObjectNode args11 = MAPPER.createObjectNode();
        args11.put("selector", "html >body");
        args11.put("expectedText", "");
        final ToolResult result11 = tool.execute(new ToolCall("call-css-unbalanced-body-sel", "browser_assert_text", args11), null);
        Assertions.assertEquals(ToolResult.Status.ERROR, result11.status());
        Assertions.assertTrue(result11.content().contains("cannot be performed against root document containers ('body', 'html') or without a target selector"),
                "Error result must instruct caller to provide selector for html >body");
    }

    @Test
    public void testIsRootElementSelector()
    {
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("body"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("html"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector(":root"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("/html"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("//html"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("//body"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("/html/body"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("//html/body"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("//html//body"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("/html/body[1]"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("//html/body[1]"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("/html[1]/body"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("//html[1]/body"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("/html[1]/body[1]"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("//html[1]/body[1]"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("body[1]"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("//body[1]"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("//body[ 1 ]"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("(//body)[1]"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("(//html/body)[1]"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("html[1]"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("/html[1]"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("//html[1]"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("html>body"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("html > body"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("html >body"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("html> body"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("html body"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("css=body"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("xpath=//html/body"));
        Assertions.assertTrue(BrowserToolProvider.isRootElementSelector("xpath=/html/body[1]"));

        Assertions.assertFalse(BrowserToolProvider.isRootElementSelector(null));
        Assertions.assertFalse(BrowserToolProvider.isRootElementSelector(""));
        Assertions.assertFalse(BrowserToolProvider.isRootElementSelector("   "));
        Assertions.assertFalse(BrowserToolProvider.isRootElementSelector("#main"));
        Assertions.assertFalse(BrowserToolProvider.isRootElementSelector("div"));
        Assertions.assertFalse(BrowserToolProvider.isRootElementSelector("input"));
    }

    @Test
    public void testMatchesElementTextOnPopulatedInputWithEmptyRegex()
    {
        final WebElement populatedInput = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("getTagName".equals(name))
                    {
                        return "input";
                    }
                    if ("getText".equals(name))
                    {
                        // WebDriver WebElement.getText() returns "" on <input> per W3C specification
                        return "";
                    }
                    if ("getAttribute".equals(name) && "value".equals(args[0]))
                    {
                        return "john_doe";
                    }
                    return null;
                }
        );

        // Populated input should NOT match empty regex ^$ or empty string
        Assertions.assertFalse(BrowserToolProvider.matchesElementText(populatedInput, "^$", true, false));
        Assertions.assertFalse(BrowserToolProvider.matchesElementText(populatedInput, "", false, false));
        Assertions.assertTrue(BrowserToolProvider.matchesElementText(populatedInput, "^john_doe$", true, false));
        Assertions.assertTrue(BrowserToolProvider.matchesElementText(populatedInput, "john", false, false));
    }

    @Test
    public void testAssertTextReturnsRecoverableErrorWhenOnlyHiddenElementsMatch() throws Exception
    {
        final WebElement hiddenEl = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("isDisplayed".equals(name))
                    {
                        return false;
                    }
                    if ("getTagName".equals(name))
                    {
                        return "span";
                    }
                    if ("getText".equals(name))
                    {
                        return "";
                    }
                    if ("getAttribute".equals(name))
                    {
                        final String attr = (String) args[0];
                        if ("textContent".equals(attr))
                        {
                            return "Stale Value";
                        }
                        return null;
                    }
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("findElements".equals(name))
                    {
                        return List.of(hiddenEl);
                    }
                    if ("findElement".equals(name))
                    {
                        return hiddenEl;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 50;
        try
        {
            final AiTool tool = this.registry.getTool("assert_text").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#hidden-stale-span");
            args.put("expectedText", "Updated Value");

            final ToolResult result = tool.execute(new ToolCall("call-assert-hidden-only", "assert_text", args), null);
            Assertions.assertEquals(ToolResult.Status.ERROR, result.status());
            Assertions.assertTrue(result.content().contains("displayed=false"),
                    "Error result must indicate that matched element(s) are hidden: " + result.content());
            Assertions.assertTrue(result.content().contains("Stale Value"),
                    "Error result must include hidden textContent preview: " + result.content());
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testStoreRejectsHiddenElementWithEmptyTextAndAllowsVisibleEmptyOrHiddenWithValue() throws Exception
    {
        final AtomicBoolean displayed = new AtomicBoolean(false);
        final AtomicReference<String> textRef = new AtomicReference<>("");
        final AtomicReference<String> valueAttrRef = new AtomicReference<>(null);
        final AtomicReference<String> tagRef = new AtomicReference<>("span");

        final WebElement mockEl = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("isDisplayed".equals(name))
                    {
                        return displayed.get();
                    }
                    if ("getTagName".equals(name))
                    {
                        return tagRef.get();
                    }
                    if ("getText".equals(name))
                    {
                        return textRef.get();
                    }
                    if ("getAttribute".equals(name))
                    {
                        final String attr = (String) args[0];
                        if ("value".equals(attr))
                        {
                            return valueAttrRef.get();
                        }
                        return null;
                    }
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("findElements".equals(name))
                    {
                        return List.of(mockEl);
                    }
                    if ("findElement".equals(name))
                    {
                        return mockEl;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 50;
        final ExecutionContext execCtx = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(execCtx);
        try
        {
            final AiTool storeTool = this.registry.getTool("store").orElseThrow();

            // 1. Hidden element returning empty text must be rejected and NOT poison SessionData
            final ObjectNode hiddenArgs = MAPPER.createObjectNode();
            hiddenArgs.put("variableName", "captured");
            hiddenArgs.put("selector", "#hidden-span");
            final ToolResult hiddenRes = storeTool.execute(new ToolCall("call-store-hidden-empty", "store", hiddenArgs), null);
            Assertions.assertEquals(ToolResult.Status.ERROR, hiddenRes.status());
            Assertions.assertTrue(hiddenRes.content().contains("displayed=false"),
                    "Expected hidden element error details: " + hiddenRes.content());
            Assertions.assertNull(execCtx.getSessionData().getDynamicEntry("captured"),
                    "Rejected hidden capture must not write empty value into SessionData");

            // 2. Visible element with empty value remains allowed
            displayed.set(true);
            tagRef.set("input");
            valueAttrRef.set("");
            final ObjectNode visibleEmptyArgs = MAPPER.createObjectNode();
            visibleEmptyArgs.put("variableName", "emptyField");
            visibleEmptyArgs.put("selector", "#visible-empty-input");
            final ToolResult visibleEmptyRes = storeTool.execute(new ToolCall("call-store-visible-empty", "store", visibleEmptyArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, visibleEmptyRes.status());
            Assertions.assertEquals("", execCtx.getSessionData().get("emptyField"));

            // 3. Hidden input carrying a non-empty value remains allowed
            displayed.set(false);
            tagRef.set("input");
            valueAttrRef.set("secret-token");
            final ObjectNode hiddenValArgs = MAPPER.createObjectNode();
            hiddenValArgs.put("variableName", "hiddenToken");
            hiddenValArgs.put("selector", "#hidden-token-input");
            final ToolResult hiddenValRes = storeTool.execute(new ToolCall("call-store-hidden-val", "store", hiddenValArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, hiddenValRes.status());
            Assertions.assertEquals("secret-token", execCtx.getSessionData().get("hiddenToken"));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertTextFailureMessagePrefersFirstVisibleElementPreview() throws Exception
    {
        final WebElement hiddenEl = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("isDisplayed".equals(name))
                    {
                        return false;
                    }
                    if ("getTagName".equals(name))
                    {
                        return "span";
                    }
                    if ("getText".equals(name))
                    {
                        return "";
                    }
                    if ("getAttribute".equals(name))
                    {
                        final String attr = (String) args[0];
                        if ("textContent".equals(attr))
                        {
                            return "Hidden";
                        }
                        return null;
                    }
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    return null;
                }
        );

        final WebElement visibleEl = (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("isDisplayed".equals(name))
                    {
                        return true;
                    }
                    if ("getTagName".equals(name))
                    {
                        return "span";
                    }
                    if ("getText".equals(name))
                    {
                        return "Visible Actual";
                    }
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    return null;
                }
        );

        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("findElements".equals(name))
                    {
                        return List.of(hiddenEl, visibleEl);
                    }
                    if ("findElement".equals(name))
                    {
                        return hiddenEl;
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);

        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 50;
        try
        {
            final AiTool tool = this.registry.getTool("assert_text").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", ".summary-value");
            args.put("expectedText", "Expected Different");

            final AssertionError error = Assertions.assertThrows(
                    AssertionError.class,
                    () -> tool.execute(new ToolCall("call-assert-mixed-preview", "assert_text", args), null)
            );
            Assertions.assertTrue(error.getMessage().contains("(Actual element text: \"Visible Actual\")"),
                    "Error message must preview first visible element text, but was: " + error.getMessage());
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    private WebElement createMockVisibleWebElement(final String tagName, final boolean staleOnDisplay)
    {
        return (WebElement) Proxy.newProxyInstance(
                BrowserToolProviderStabilityTest.class.getClassLoader(),
                new Class<?>[] { WebElement.class },
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("getTagName".equals(name))
                    {
                        return tagName;
                    }
                    if ("isDisplayed".equals(name))
                    {
                        if (staleOnDisplay)
                        {
                            throw new StaleElementReferenceException("Element is no longer attached to the DOM");
                        }
                        return true;
                    }
                    return null;
                }
        );
    }

    private void registerMockCountDriver(
            final IntSupplier countSupplier,
            final boolean throwStaleOnFirstPoll,
            final AtomicInteger findElementsCalls)
    {
        final WebElement visibleItem = createMockVisibleWebElement("article", false);
        final WebElement staleItem = createMockVisibleWebElement("article", true);
        final AtomicInteger visibilityScriptCalls = new AtomicInteger(0);
        final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("findElements".equals(name))
                    {
                        findElementsCalls.incrementAndGet();
                        final int count = countSupplier.getAsInt();
                        final WebElement item = (throwStaleOnFirstPoll && visibilityScriptCalls.get() == 0) ? staleItem : visibleItem;
                        return count > 0 ? Collections.nCopies(count, item) : Collections.emptyList();
                    }
                    if ("findElement".equals(name))
                    {
                        return visibleItem;
                    }
                    if ("executeScript".equals(name))
                    {
                        final String script = args != null && args.length > 0 && args[0] != null ? args[0].toString() : "";
                        if (script.contains("getClientRects"))
                        {
                            if (throwStaleOnFirstPoll && visibilityScriptCalls.incrementAndGet() == 1)
                            {
                                throw new StaleElementReferenceException("Stale element reference during visibility check");
                            }
                            if (args.length > 1 && args[1] instanceof Object[] varargs && varargs.length > 0 && varargs[0] instanceof List<?> list)
                            {
                                return list.size();
                            }
                            if (args.length > 1 && args[1] instanceof List<?> list)
                            {
                                return list.size();
                            }
                            return 0;
                        }
                        return Collections.emptyMap();
                    }
                    return null;
                }
        );
        WebDriverRunner.setWebDriver(mockDriver);
    }

    private ToolResult executeAssertCount(final String callId, final ObjectNode args) throws Exception
    {
        final AiTool tool = this.registry.getTool("assert_count").orElseThrow();
        return tool.execute(new ToolCall(callId, "assert_count", args), null);
    }

    @Test
    public void testAssertCountPollsUntilDelayedAsyncAppendSatisfiesMin() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 2000;
        try
        {
            final AtomicInteger pollCount = new AtomicInteger(0);
            registerMockCountDriver(
                    () -> pollCount.get() < 3 ? 12 : 24,
                    false,
                    pollCount
            );

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#plp-product-grid .product-card");
            args.put("count", 24);
            args.put("operator", "MIN");

            final ToolResult result = executeAssertCount("call-cnt-async-min", args);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());

            final JsonNode json = MAPPER.readTree(result.content());
            Assertions.assertEquals(24, json.path("actualCount").asInt());
            Assertions.assertEquals(24, json.path("totalInDom").asInt());
            Assertions.assertTrue(pollCount.get() >= 3, "Expected at least 3 polls before count reached 24, got " + pollCount.get());
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertCountPollsAllOperatorsAndLegacyRangeAliases() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 2000;
        try
        {
            // 1. EXACT operator (0 -> 3)
            final AtomicInteger exactPolls = new AtomicInteger(0);
            registerMockCountDriver(() -> exactPolls.get() < 3 ? 0 : 3, false, exactPolls);
            final ObjectNode exactArgs = MAPPER.createObjectNode();
            exactArgs.put("selector", ".item");
            exactArgs.put("count", 3);
            exactArgs.put("operator", "EXACT");
            final JsonNode exactJson = MAPPER.readTree(executeAssertCount("call-cnt-exact", exactArgs).content());
            Assertions.assertEquals(3, exactJson.path("actualCount").asInt());
            Assertions.assertTrue(exactPolls.get() >= 3);

            // 2. MAX operator (10 -> 4, max 5)
            final AtomicInteger maxPolls = new AtomicInteger(0);
            registerMockCountDriver(() -> maxPolls.get() < 3 ? 10 : 4, false, maxPolls);
            final ObjectNode maxArgs = MAPPER.createObjectNode();
            maxArgs.put("selector", ".item");
            maxArgs.put("count", 5);
            maxArgs.put("operator", "MAX");
            final JsonNode maxJson = MAPPER.readTree(executeAssertCount("call-cnt-max", maxArgs).content());
            Assertions.assertEquals(4, maxJson.path("actualCount").asInt());
            Assertions.assertTrue(maxPolls.get() >= 3);

            // 3. NOT_EQUALS operator (12 -> 24)
            final AtomicInteger neqPolls = new AtomicInteger(0);
            registerMockCountDriver(() -> neqPolls.get() < 3 ? 12 : 24, false, neqPolls);
            final ObjectNode neqArgs = MAPPER.createObjectNode();
            neqArgs.put("selector", ".item");
            neqArgs.put("count", 12);
            neqArgs.put("operator", "NOT_EQUALS");
            final JsonNode neqJson = MAPPER.readTree(executeAssertCount("call-cnt-neq", neqArgs).content());
            Assertions.assertEquals(24, neqJson.path("actualCount").asInt());
            Assertions.assertTrue(neqPolls.get() >= 3);

            // 4. negated flag (5 -> 8)
            final AtomicInteger negPolls = new AtomicInteger(0);
            registerMockCountDriver(() -> negPolls.get() < 3 ? 5 : 8, false, negPolls);
            final ObjectNode negArgs = MAPPER.createObjectNode();
            negArgs.put("selector", ".item");
            negArgs.put("count", 5);
            negArgs.put("negated", true);
            final JsonNode negJson = MAPPER.readTree(executeAssertCount("call-cnt-neg", negArgs).content());
            Assertions.assertEquals(8, negJson.path("actualCount").asInt());
            Assertions.assertTrue(negPolls.get() >= 3);

            // 5. Legacy minCount + maxCount range aliases (1 -> 3)
            final AtomicInteger rangePolls = new AtomicInteger(0);
            registerMockCountDriver(() -> rangePolls.get() < 3 ? 1 : 3, false, rangePolls);
            final ObjectNode rangeArgs = MAPPER.createObjectNode();
            rangeArgs.put("selector", ".item");
            rangeArgs.put("minCount", 2);
            rangeArgs.put("maxCount", 4);
            final JsonNode rangeJson = MAPPER.readTree(executeAssertCount("call-cnt-range", rangeArgs).content());
            Assertions.assertEquals(3, rangeJson.path("actualCount").asInt());
            Assertions.assertTrue(rangePolls.get() >= 3);

            // 6. Legacy expectedCount alias (0 -> 2)
            final AtomicInteger expectedPolls = new AtomicInteger(0);
            registerMockCountDriver(() -> expectedPolls.get() < 3 ? 0 : 2, false, expectedPolls);
            final ObjectNode expectedArgs = MAPPER.createObjectNode();
            expectedArgs.put("selector", ".item");
            expectedArgs.put("expectedCount", 2);
            final JsonNode expectedJson = MAPPER.readTree(executeAssertCount("call-cnt-expected", expectedArgs).content());
            Assertions.assertEquals(2, expectedJson.path("actualCount").asInt());
            Assertions.assertTrue(expectedPolls.get() >= 3);
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertCountReturnsImmediatelyOnHappyPathWithZeroPollingOverhead() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 4000;
        try
        {
            final AtomicInteger pollCount = new AtomicInteger(0);
            registerMockCountDriver(() -> 24, false, pollCount);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#plp-product-grid .product-card");
            args.put("count", 24);
            args.put("operator", "MIN");

            final long startNanos = System.nanoTime();
            final ToolResult result = executeAssertCount("call-cnt-happy", args);
            final long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
            Assertions.assertEquals(1, pollCount.get(), "Happy path must evaluate exactly once without polling");
            Assertions.assertTrue(elapsedMs < 500L, "Happy path must return immediately without polling sleep, elapsed=" + elapsedMs + "ms");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertCountRespectsFastTimeoutAndFailsQuickly()
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 150;
        try
        {
            final AtomicInteger pollCount = new AtomicInteger(0);
            registerMockCountDriver(() -> 12, false, pollCount);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#plp-product-grid .product-card");
            args.put("count", 24);
            args.put("operator", "MIN");

            final long startNanos = System.nanoTime();
            final AssertionError err = Assertions.assertThrows(
                    AssertionError.class,
                    () -> executeAssertCount("call-cnt-fast-timeout", args)
            );
            final long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

            Assertions.assertTrue(err.getMessage().contains("expected at least 24"), err.getMessage());
            Assertions.assertTrue(err.getMessage().contains("found 12"), err.getMessage());
            Assertions.assertTrue(err.getMessage().contains("within 150ms"), err.getMessage());
            Assertions.assertTrue(pollCount.get() >= 2, "Expected multiple polls before timeout expired, got " + pollCount.get());
            Assertions.assertTrue(elapsedMs < 600L, "Fast timeout should fail promptly, elapsed=" + elapsedMs + "ms");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertCountRetriesStaleElementWithoutFalselyPassingZeroOrMax() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        try
        {
            // 1. Poll 1 throws StaleElementReferenceException while asserting MAX 5; poll 2+ returns 10 -> MUST fail, not falsely pass as 0
            Configuration.timeout = 150;
            final AtomicInteger failPolls = new AtomicInteger(0);
            registerMockCountDriver(() -> 10, true, failPolls);

            final ObjectNode maxArgs = MAPPER.createObjectNode();
            maxArgs.put("selector", ".product-card");
            maxArgs.put("count", 5);
            maxArgs.put("operator", "MAX");

            final AssertionError err = Assertions.assertThrows(
                    AssertionError.class,
                    () -> executeAssertCount("call-cnt-stale-fail", maxArgs)
            );
            Assertions.assertTrue(err.getMessage().contains("found 10"), "Expected failure reporting actual 10 elements after stale retry: " + err.getMessage());
            Assertions.assertTrue(failPolls.get() >= 2, "Expected retry after stale exception on poll 1");

            // 2. Poll 1 throws StaleElementReferenceException; poll 2 returns 3 elements for MAX 5 -> succeeds with 3
            Configuration.timeout = 1000;
            final AtomicInteger passPolls = new AtomicInteger(0);
            registerMockCountDriver(() -> 3, true, passPolls);

            final ToolResult result = executeAssertCount("call-cnt-stale-pass", maxArgs);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
            final JsonNode json = MAPPER.readTree(result.content());
            Assertions.assertEquals(3, json.path("actualCount").asInt());
            Assertions.assertEquals(2, passPolls.get(), "Expected poll 1 stale retry followed by immediate success on poll 2");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertCountEvaluatesOnceWhenTimeoutIsZero() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 0;
        try
        {
            final AtomicInteger passPolls = new AtomicInteger(0);
            registerMockCountDriver(() -> 3, false, passPolls);

            final ObjectNode exactArgs = MAPPER.createObjectNode();
            exactArgs.put("selector", ".item");
            exactArgs.put("count", 3);
            exactArgs.put("operator", "EXACT");

            final ToolResult result = executeAssertCount("call-cnt-zero-pass", exactArgs);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, result.status());
            Assertions.assertEquals(1, passPolls.get(), "Zero timeout must evaluate once on match");

            final AtomicInteger failPolls = new AtomicInteger(0);
            registerMockCountDriver(() -> 3, false, failPolls);

            final ObjectNode minArgs = MAPPER.createObjectNode();
            minArgs.put("selector", ".item");
            minArgs.put("count", 5);
            minArgs.put("operator", "MIN");

            final AssertionError err = Assertions.assertThrows(
                    AssertionError.class,
                    () -> executeAssertCount("call-cnt-zero-fail", minArgs)
            );
            Assertions.assertTrue(err.getMessage().contains("expected at least 5"), err.getMessage());
            Assertions.assertTrue(err.getMessage().contains("found 3"), err.getMessage());
            Assertions.assertTrue(err.getMessage().contains("within 0ms"), err.getMessage());
            Assertions.assertEquals(1, failPolls.get(), "Zero timeout must evaluate once before failing");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertCountFailsFastOnFatalSessionExceptionDuringVisibilityCheck()
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 4000;
        try
        {
            // 1. JS visibility script throws NoSuchWindowException while asserting MAX 5 -> must fail fast, not falsely pass as 0
            final AtomicInteger jsPolls = new AtomicInteger(0);
            final WebElement visibleItem = createMockVisibleWebElement("article", false);
            final MockJsDriver jsFatalDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) ->
                    {
                        final String name = method.getName();
                        if ("findElements".equals(name))
                        {
                            jsPolls.incrementAndGet();
                            return Collections.nCopies(10, visibleItem);
                        }
                        if ("executeScript".equals(name))
                        {
                            throw new NoSuchWindowException("target window already closed");
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(jsFatalDriver);

            final ObjectNode maxArgs = MAPPER.createObjectNode();
            maxArgs.put("selector", ".product-card");
            maxArgs.put("count", 5);
            maxArgs.put("operator", "MAX");

            final long jsStartNanos = System.nanoTime();
            final AssertionError jsErr = Assertions.assertThrows(
                    AssertionError.class,
                    () -> executeAssertCount("call-cnt-fatal-js", maxArgs)
            );
            final long jsElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - jsStartNanos);
            Assertions.assertInstanceOf(NoSuchWindowException.class, jsErr.getCause());
            Assertions.assertEquals(1, jsPolls.get(), "Fatal NoSuchWindowException must fail fast on first poll");
            Assertions.assertTrue(jsElapsedMs < 1000L, "Fatal NoSuchWindowException must not wait for timeout, elapsed=" + jsElapsedMs + "ms");

            // 2. Non-JS driver sequential isDisplayed() throws NoSuchSessionException while asserting EXACT 0 -> must fail fast, not falsely pass as 0
            final AtomicInteger seqPolls = new AtomicInteger(0);
            final WebElement sessionLostItem = (WebElement) Proxy.newProxyInstance(
                    BrowserToolProviderStabilityTest.class.getClassLoader(),
                    new Class<?>[] { WebElement.class },
                    (proxy, method, args) ->
                    {
                        if ("isDisplayed".equals(method.getName()))
                        {
                            throw new NoSuchSessionException("invalid session id");
                        }
                        return null;
                    }
            );
            final WebDriver nonJsFatalDriver = createProxy(WebDriver.class,
                    (proxy, method, args) ->
                    {
                        if ("findElements".equals(method.getName()))
                        {
                            seqPolls.incrementAndGet();
                            return Collections.nCopies(3, sessionLostItem);
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(nonJsFatalDriver);

            final ObjectNode exactZeroArgs = MAPPER.createObjectNode();
            exactZeroArgs.put("selector", ".product-card");
            exactZeroArgs.put("count", 0);
            exactZeroArgs.put("operator", "EXACT");

            final long seqStartNanos = System.nanoTime();
            final AssertionError seqErr = Assertions.assertThrows(
                    AssertionError.class,
                    () -> executeAssertCount("call-cnt-fatal-seq", exactZeroArgs)
            );
            final long seqElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - seqStartNanos);
            Assertions.assertInstanceOf(NoSuchSessionException.class, seqErr.getCause());
            Assertions.assertEquals(1, seqPolls.get(), "Fatal NoSuchSessionException must fail fast on first poll");
            Assertions.assertTrue(seqElapsedMs < 1000L, "Fatal NoSuchSessionException must not wait for timeout, elapsed=" + seqElapsedMs + "ms");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertCountDoesNotMaskFatalSessionExceptionBehindPriorCountFailure()
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 4000;
        try
        {
            final AtomicInteger pollCount = new AtomicInteger(0);
            final WebElement visibleItem = createMockVisibleWebElement("article", false);
            final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) ->
                    {
                        final String name = method.getName();
                        if ("findElements".equals(name))
                        {
                            final int call = pollCount.incrementAndGet();
                            if (call == 1)
                            {
                                return Collections.nCopies(12, visibleItem);
                            }
                            throw new NoSuchWindowException("target window already closed");
                        }
                        if ("executeScript".equals(name))
                        {
                            if (args != null && args.length > 1 && args[1] instanceof Object[] varargs && varargs.length > 0 && varargs[0] instanceof List<?> list)
                            {
                                return list.size();
                            }
                            if (args != null && args.length > 1 && args[1] instanceof List<?> list)
                            {
                                return list.size();
                            }
                            return 0;
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(mockDriver);

            final ObjectNode minArgs = MAPPER.createObjectNode();
            minArgs.put("selector", "#plp-product-grid .product-card");
            minArgs.put("count", 24);
            minArgs.put("operator", "MIN");

            final long startNanos = System.nanoTime();
            final AssertionError err = Assertions.assertThrows(
                    AssertionError.class,
                    () -> executeAssertCount("call-cnt-fatal-after-mismatch", minArgs)
            );
            final long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

            Assertions.assertInstanceOf(NoSuchWindowException.class, err.getCause(), "Fatal window exception must not be masked by poll 1 mismatch");
            Assertions.assertTrue(err.getMessage().contains("unable to evaluate element count"), err.getMessage());
            Assertions.assertEquals(2, pollCount.get(), "Expected poll 1 mismatch followed by immediate fail-fast on poll 2");
            Assertions.assertTrue(elapsedMs < 1000L, "Fatal window exception on poll 2 must fail fast, elapsed=" + elapsedMs + "ms");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertCountFailsFastOnInvalidSelectorException()
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 4000;
        try
        {
            final AtomicInteger pollCount = new AtomicInteger(0);
            final MockJsDriver mockDriver = createProxy(MockJsDriver.class,
                    (proxy, method, args) ->
                    {
                        if ("findElements".equals(method.getName()))
                        {
                            pollCount.incrementAndGet();
                            throw new InvalidSelectorException("invalid selector: An invalid or illegal selector was specified");
                        }
                        return null;
                    }
            );
            WebDriverRunner.setWebDriver(mockDriver);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "div[invalid=");
            args.put("count", 1);
            args.put("operator", "MIN");

            final long startNanos = System.nanoTime();
            final AssertionError err = Assertions.assertThrows(
                    AssertionError.class,
                    () -> executeAssertCount("call-cnt-invalid-selector", args)
            );
            final long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

            Assertions.assertInstanceOf(InvalidSelectorException.class, err.getCause());
            Assertions.assertEquals(1, pollCount.get(), "InvalidSelectorException must fail fast on first poll");
            Assertions.assertTrue(elapsedMs < 1000L, "InvalidSelectorException must not wait for timeout, elapsed=" + elapsedMs + "ms");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertTextWrapperSelectorListIsDomainNeutral()
    {
        final List<String> tokens = List.of(BrowserToolProvider.ASSERT_TEXT_FIELD_WRAPPER_SELECTORS.split(","))
                .stream()
                .map(String::trim)
                .toList();

        Assertions.assertEquals(
                List.of(".form-group", ".form-floating", ".field", ".input-group"),
                tokens,
                "Container fallback selectors must stay limited to domain-neutral field wrappers");

        final String lower = BrowserToolProvider.ASSERT_TEXT_FIELD_WRAPPER_SELECTORS.toLowerCase();
        for (final String forbidden : List.of("form,", "form-row", "checkout", "order", "summary", "card", "table"))
        {
            Assertions.assertFalse(lower.contains(forbidden),
                    "Container fallback selector list must not contain broad/domain token: " + forbidden);
        }
        Assertions.assertFalse(tokens.contains("form"), "Bare 'form' wrapper must not be included");
        Assertions.assertFalse(tokens.contains(".form-row"), "Multi-field '.form-row' wrapper must not be included");
    }

    @Test
    public void testAssertTextGuardedClosestFallbackUsesJsAndHandlesErrorsWithoutBypassingParent() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 100;
        try
        {
            final AtomicBoolean xpathClosestInvoked = new AtomicBoolean(false);
            final AtomicReference<String> capturedClosestArg = new AtomicReference<>();
            final AtomicBoolean jsShouldThrow = new AtomicBoolean(false);

            final WebElement formGroupContainer = createMockDomElement("div", "Invalid email", null, true, null, null);
            final WebElement priceBoxParent = createMockDomElement("div", "$15.99", null, true, null, null);

            final WebElement emailInput = createProxy(WebElement.class, (proxy, method, args) ->
            {
                final String name = method.getName();
                if ("getTagName".equals(name))
                {
                    return "input";
                }
                if ("isDisplayed".equals(name))
                {
                    return true;
                }
                if ("getAttribute".equals(name))
                {
                    return "value".equals(args[0]) ? "bad" : null;
                }
                if ("getText".equals(name))
                {
                    return "";
                }
                if ("findElement".equals(name) || "findElements".equals(name))
                {
                    final String locatorStr = String.valueOf(args[0]);
                    if (locatorStr.contains("ancestor::") && !locatorStr.contains("ancestor::label"))
                    {
                        xpathClosestInvoked.set(true);
                    }
                    if ("findElements".equals(name))
                    {
                        return Collections.emptyList();
                    }
                    throw new NoSuchElementException("No child/ancestor element for " + locatorStr);
                }
                return null;
            });

            final WebElement emptyWrapper = createMockDomElement("div", "", "", true, null, priceBoxParent);

            final AtomicReference<WebElement> activeTarget = new AtomicReference<>(emailInput);
            final MockJsDriver mockDriver = createProxy(MockJsDriver.class, (proxy, method, args) ->
            {
                final String name = method.getName();
                if ("findElements".equals(name))
                {
                    return List.of(activeTarget.get());
                }
                if ("findElement".equals(name))
                {
                    return activeTarget.get();
                }
                if ("executeScript".equals(name))
                {
                    final String script = args != null && args.length > 0 ? String.valueOf(args[0]) : "";
                    if (script.contains("parentElement.closest"))
                    {
                        if (jsShouldThrow.get())
                        {
                            throw new RuntimeException("Simulated closest JS failure");
                        }
                        if (args.length > 1 && args[1] instanceof Object[] varargs && varargs.length > 1)
                        {
                            capturedClosestArg.set(String.valueOf(varargs[1]));
                        }
                        return formGroupContainer;
                    }
                }
                return null;
            });
            WebDriverRunner.setWebDriver(mockDriver);

            final AiTool assertTextTool = this.registry.getTool("assert_text").orElseThrow();

            // 1. Native JS Element.closest succeeds for visible form input without Selenide closest() XPath
            final ObjectNode closestArgs = MAPPER.createObjectNode();
            closestArgs.put("selector", "#email");
            closestArgs.put("expectedText", "Invalid email");
            final ToolResult closestRes = assertTextTool.execute(
                    new ToolCall("call-closest-ok", "assert_text", closestArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, closestRes.status());
            Assertions.assertEquals(BrowserToolProvider.ASSERT_TEXT_FIELD_WRAPPER_SELECTORS, capturedClosestArg.get());
            Assertions.assertFalse(xpathClosestInvoked.get(), "Selenide closest() XPath must never be invoked");

            // 2. Even if JS closest throws, isolated try/catch falls through to primary.parent()
            jsShouldThrow.set(true);
            activeTarget.set(emptyWrapper);
            final ObjectNode parentArgs = MAPPER.createObjectNode();
            parentArgs.put("selector", "#empty-icon");
            parentArgs.put("expectedText", "$15.99");
            final ToolResult parentRes = assertTextTool.execute(
                    new ToolCall("call-parent-fallback", "assert_text", parentArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, parentRes.status());
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertTextFallbackGuardsBlockMismatchedNonEmptyTextHiddenElementsExactAndRoot() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 80;
        try
        {
            final AtomicBoolean closestScriptCalled = new AtomicBoolean(false);
            final AtomicReference<WebElement> activeTarget = new AtomicReference<>();
            final AtomicReference<WebElement> activeClosestResult = new AtomicReference<>();

            final WebElement matchingContainer = createMockDomElement("div", "$15.99 $25.99 Invalid email Visible Error", null, true, null, null);
            final WebElement bodyContainer = createMockDomElement("body", "Page Level Text", null, true, null, null);

            final WebElement nonEmptySpan = createMockDomElement("span", "$15.99", "$15.99", true, null, matchingContainer);
            final WebElement hiddenInput = createMockDomElement("input", "", "Hidden Input", false, "", matchingContainer);
            final WebElement visibleEmptyInput = createMockDomElement("input", "", "", true, "", matchingContainer);
            final WebElement blankDivWithBodyParent = createMockDomElement("div", "", "", true, null, bodyContainer);

            final MockJsDriver mockDriver = createProxy(MockJsDriver.class, (proxy, method, args) ->
            {
                final String name = method.getName();
                if ("findElements".equals(name))
                {
                    return List.of(activeTarget.get());
                }
                if ("findElement".equals(name))
                {
                    return activeTarget.get();
                }
                if ("executeScript".equals(name))
                {
                    final String script = args != null && args.length > 0 ? String.valueOf(args[0]) : "";
                    if (script.contains("parentElement.closest"))
                    {
                        closestScriptCalled.set(true);
                        return activeClosestResult.get();
                    }
                }
                return null;
            });
            WebDriverRunner.setWebDriver(mockDriver);

            final AiTool assertTextTool = this.registry.getTool("assert_text").orElseThrow();

            // 1. Non-empty mismatched element must NOT widen to parent/closest container
            activeTarget.set(nonEmptySpan);
            activeClosestResult.set(matchingContainer);
            closestScriptCalled.set(false);
            final ObjectNode nonEmptyArgs = MAPPER.createObjectNode();
            nonEmptyArgs.put("selector", "#subtotal");
            nonEmptyArgs.put("expectedText", "$25.99");
            Assertions.assertThrows(AssertionError.class, () ->
                    assertTextTool.execute(new ToolCall("call-nonempty-mismatch", "assert_text", nonEmptyArgs), null));
            Assertions.assertFalse(closestScriptCalled.get(),
                    "Non-empty element mismatch must not invoke container fallback");

            // 2. Hidden element inside visible container must NOT widen (preserves DEF-20261204-1228)
            activeTarget.set(hiddenInput);
            activeClosestResult.set(matchingContainer);
            closestScriptCalled.set(false);
            final ObjectNode hiddenArgs = MAPPER.createObjectNode();
            hiddenArgs.put("selector", "#hidden-email");
            hiddenArgs.put("expectedText", "Visible Error");
            final ToolResult hiddenRes = assertTextTool.execute(
                    new ToolCall("call-hidden-guard", "assert_text", hiddenArgs), null);
            Assertions.assertEquals(ToolResult.Status.ERROR, hiddenRes.status());
            Assertions.assertTrue(hiddenRes.content().contains("displayed=false"), hiddenRes.content());
            Assertions.assertFalse(closestScriptCalled.get(),
                    "Hidden element must not trigger container fallback");

            // 3. exact=true must NOT widen to container/parent
            activeTarget.set(visibleEmptyInput);
            activeClosestResult.set(matchingContainer);
            closestScriptCalled.set(false);
            final ObjectNode exactArgs = MAPPER.createObjectNode();
            exactArgs.put("selector", "#email");
            exactArgs.put("expectedText", "Invalid email");
            exactArgs.put("exact", true);
            Assertions.assertThrows(AssertionError.class, () ->
                    assertTextTool.execute(new ToolCall("call-exact-guard", "assert_text", exactArgs), null));
            Assertions.assertFalse(closestScriptCalled.get(),
                    "exact=true assertion must not invoke container fallback");

            // 4. Root <body>/<html> elements must never be treated as fallback containers
            activeTarget.set(blankDivWithBodyParent);
            activeClosestResult.set(bodyContainer);
            final ObjectNode rootArgs = MAPPER.createObjectNode();
            rootArgs.put("selector", "#empty-leaf");
            rootArgs.put("expectedText", "Page Level Text");
            Assertions.assertThrows(AssertionError.class, () ->
                    assertTextTool.execute(new ToolCall("call-root-guard", "assert_text", rootArgs), null));

            // 5. Visible .form-group with rendered "Email" and hidden textContent "Email Invalid email" must NOT falsely pass
            final WebElement hiddenFeedbackFormGroup = createMockDomElement(
                    "div", "Email", "Email Invalid email", true, null, null);
            final WebElement validEmailInput = createMockDomElement(
                    "input", "", "", true, "ok@example.com", hiddenFeedbackFormGroup);
            activeTarget.set(validEmailInput);
            activeClosestResult.set(hiddenFeedbackFormGroup);
            final ObjectNode hiddenDescendantArgs = MAPPER.createObjectNode();
            hiddenDescendantArgs.put("selector", "#email");
            hiddenDescendantArgs.put("expectedText", "Invalid email");
            Assertions.assertThrows(AssertionError.class, () ->
                    assertTextTool.execute(new ToolCall("call-hidden-descendant-guard", "assert_text", hiddenDescendantArgs), null));
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertTextFallbackRethrowsStaleFromIsDisplayedAndRetries() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 500;
        try
        {
            final AtomicInteger containerDisplayedAttempts = new AtomicInteger(0);
            final AtomicBoolean parentLookupInvoked = new AtomicBoolean(false);

            final WebElement fallbackParent = createMockDomElement("div", "Invalid email", null, true, null, null);
            final WebElement formGroupContainer = createProxy(WebElement.class, (proxy, method, args) ->
            {
                final String name = method.getName();
                if ("getTagName".equals(name))
                {
                    return "div";
                }
                if ("isDisplayed".equals(name))
                {
                    if (containerDisplayedAttempts.incrementAndGet() == 1)
                    {
                        throw new StaleElementReferenceException("Simulated stale container on isDisplayed");
                    }
                    return true;
                }
                if ("getText".equals(name))
                {
                    return "Invalid email";
                }
                if ("getAttribute".equals(name))
                {
                    final String attr = args != null && args.length > 0 ? String.valueOf(args[0]) : "";
                    return ("innerText".equals(attr) || "textContent".equals(attr)) ? "Invalid email" : null;
                }
                return null;
            });

            final WebElement emailInput = createProxy(WebElement.class, (proxy, method, args) ->
            {
                final String name = method.getName();
                if ("getTagName".equals(name))
                {
                    return "input";
                }
                if ("isDisplayed".equals(name))
                {
                    return true;
                }
                if ("getAttribute".equals(name))
                {
                    return "value".equals(args[0]) ? "bad" : null;
                }
                if ("getText".equals(name))
                {
                    return "";
                }
                if ("findElements".equals(name))
                {
                    if (args != null && args.length > 0 && String.valueOf(args[0]).endsWith(": .."))
                    {
                        parentLookupInvoked.set(true);
                        return List.of(fallbackParent);
                    }
                    return Collections.emptyList();
                }
                if ("findElement".equals(name))
                {
                    if (args != null && args.length > 0 && String.valueOf(args[0]).endsWith(": .."))
                    {
                        parentLookupInvoked.set(true);
                        return fallbackParent;
                    }
                    throw new NoSuchElementException("No match");
                }
                return null;
            });

            final MockJsDriver mockDriver = createProxy(MockJsDriver.class, (proxy, method, args) ->
            {
                final String name = method.getName();
                if ("findElements".equals(name))
                {
                    return List.of(emailInput);
                }
                if ("findElement".equals(name))
                {
                    return emailInput;
                }
                if ("executeScript".equals(name))
                {
                    final String script = args != null && args.length > 0 ? String.valueOf(args[0]) : "";
                    if (script.contains("parentElement.closest"))
                    {
                        return formGroupContainer;
                    }
                }
                return null;
            });
            WebDriverRunner.setWebDriver(mockDriver);

            final AiTool assertTextTool = this.registry.getTool("assert_text").orElseThrow();
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#email");
            args.put("expectedText", "Invalid email");
            final ToolResult res = assertTextTool.execute(new ToolCall("call-stale-retry", "assert_text", args), null);

            Assertions.assertEquals(ToolResult.Status.SUCCESS, res.status());
            Assertions.assertTrue(containerDisplayedAttempts.get() >= 2,
                    "StaleElementReferenceException from container isDisplayed() must trigger outer polling retry");
            Assertions.assertFalse(parentLookupInvoked.get(),
                    "Rethrown stale exception in closest() must abort poll iteration instead of falling through to parent()");
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    private static WebElement createMockDomElement(
            final String tagName,
            final String text,
            final String textContentOverride,
            final boolean displayed,
            final String value,
            final WebElement parentTarget)
    {
        return createProxy(WebElement.class, (proxy, method, args) ->
        {
            final String name = method.getName();
            if ("getTagName".equals(name))
            {
                return tagName;
            }
            if ("isDisplayed".equals(name))
            {
                return displayed;
            }
            if ("getText".equals(name))
            {
                return text;
            }
            if ("getAttribute".equals(name))
            {
                final String attr = args != null && args.length > 0 ? String.valueOf(args[0]) : "";
                if ("value".equals(attr))
                {
                    return value;
                }
                if ("innerText".equals(attr))
                {
                    return text;
                }
                if ("textContent".equals(attr))
                {
                    return textContentOverride != null ? textContentOverride : text;
                }
                return null;
            }
            if ("findElement".equals(name))
            {
                if (parentTarget != null && args != null && args.length > 0 && String.valueOf(args[0]).endsWith(": .."))
                {
                    return parentTarget;
                }
                throw new NoSuchElementException("No match for " + String.valueOf(args != null && args.length > 0 ? args[0] : ""));
            }
            if ("findElements".equals(name))
            {
                if (parentTarget != null && args != null && args.length > 0 && String.valueOf(args[0]).endsWith(": .."))
                {
                    return List.of(parentTarget);
                }
                return Collections.emptyList();
            }
            return null;
        });
    }

    @Test
    public void testAssertCountAndStoreSchemaExposeStrictOperatorsAndCountMode()
    {
        final JsonNode assertSchema = this.registry.getTool("assert_count").orElseThrow().getDefinition().parametersSchema();
        final JsonNode assertProps = assertSchema.path("properties");
        final JsonNode operatorEnum = assertProps.path("operator").path("enum");
        final List<String> ops = new ArrayList<>();
        for (final JsonNode op : operatorEnum)
        {
            ops.add(op.asText());
        }
        Assertions.assertTrue(ops.containsAll(List.of("EXACT", "MIN", "MAX", "GT", "LT", "NOT_EQUALS")),
                "Expected EXACT, MIN, MAX, GT, LT, NOT_EQUALS in operator enum, got: " + ops);
        Assertions.assertEquals("string", assertProps.path("compareToVariable").path("type").asText());

        final List<String> required = new ArrayList<>();
        for (final JsonNode req : assertSchema.path("required"))
        {
            required.add(req.asText());
        }
        Assertions.assertTrue(required.contains("selector"));
        Assertions.assertFalse(required.contains("count"), "count must be optional when compareToVariable is supported");

        final JsonNode storeProps = this.registry.getTool("store").orElseThrow().getDefinition().parametersSchema().path("properties");
        final List<String> storeModes = new ArrayList<>();
        for (final JsonNode modeNode : storeProps.path("mode").path("enum"))
        {
            storeModes.add(modeNode.asText());
        }
        Assertions.assertTrue(storeModes.containsAll(List.of("text", "count")), "Expected text and count modes, got: " + storeModes);
        Assertions.assertEquals("boolean", storeProps.path("visibleOnly").path("type").asText());
    }

    @Test
    public void testAssertCountGtAndLtOperatorsAliasesAndStrictBoundaries() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        try
        {
            Configuration.timeout = 2000;

            for (final String gtOp : List.of("GT", ">", "GREATER_THAN", "MORE_THAN"))
            {
                final AtomicInteger gtPolls = new AtomicInteger(0);
                registerMockCountDriver(() -> gtPolls.get() < 3 ? 12 : 13, false, gtPolls);
                final ObjectNode gtArgs = MAPPER.createObjectNode();
                gtArgs.put("selector", ".product-card");
                gtArgs.put("count", 12);
                gtArgs.put("operator", gtOp);
                final ToolResult gtRes = executeAssertCount("call-gt-" + gtOp, gtArgs);
                Assertions.assertEquals(ToolResult.Status.SUCCESS, gtRes.status());
                final JsonNode gtJson = MAPPER.readTree(gtRes.content());
                Assertions.assertEquals(13, gtJson.path("actualCount").asInt());
                Assertions.assertEquals("GT", gtJson.path("operator").asText());
                Assertions.assertEquals(12, gtJson.path("expectedCount").asInt());
                Assertions.assertTrue(gtPolls.get() >= 3);
            }

            for (final String ltOp : List.of("LT", "<", "LESS_THAN", "FEWER_THAN"))
            {
                final AtomicInteger ltPolls = new AtomicInteger(0);
                registerMockCountDriver(() -> ltPolls.get() < 3 ? 5 : 4, false, ltPolls);
                final ObjectNode ltArgs = MAPPER.createObjectNode();
                ltArgs.put("selector", ".product-card");
                ltArgs.put("count", 5);
                ltArgs.put("operator", ltOp);
                final ToolResult ltRes = executeAssertCount("call-lt-" + ltOp, ltArgs);
                Assertions.assertEquals(ToolResult.Status.SUCCESS, ltRes.status());
                final JsonNode ltJson = MAPPER.readTree(ltRes.content());
                Assertions.assertEquals(4, ltJson.path("actualCount").asInt());
                Assertions.assertEquals("LT", ltJson.path("operator").asText());
                Assertions.assertEquals(5, ltJson.path("expectedCount").asInt());
                Assertions.assertTrue(ltPolls.get() >= 3);
            }

            // Strict boundaries: actual == target MUST fail for GT and LT
            Configuration.timeout = 100;
            final AtomicInteger boundaryGtPolls = new AtomicInteger(0);
            registerMockCountDriver(() -> 12, false, boundaryGtPolls);
            final ObjectNode gtBoundaryArgs = MAPPER.createObjectNode();
            gtBoundaryArgs.put("selector", ".product-card");
            gtBoundaryArgs.put("count", 12);
            gtBoundaryArgs.put("operator", "GT");
            final AssertionError gtErr = Assertions.assertThrows(AssertionError.class,
                    () -> executeAssertCount("call-gt-boundary", gtBoundaryArgs));
            Assertions.assertTrue(gtErr.getMessage().contains("expected more than 12 elements"), gtErr.getMessage());

            final AtomicInteger boundaryLtPolls = new AtomicInteger(0);
            registerMockCountDriver(() -> 5, false, boundaryLtPolls);
            final ObjectNode ltBoundaryArgs = MAPPER.createObjectNode();
            ltBoundaryArgs.put("selector", ".product-card");
            ltBoundaryArgs.put("count", 5);
            ltBoundaryArgs.put("operator", "LT");
            final AssertionError ltErr = Assertions.assertThrows(AssertionError.class,
                    () -> executeAssertCount("call-lt-boundary", ltBoundaryArgs));
            Assertions.assertTrue(ltErr.getMessage().contains("expected fewer than 5 elements"), ltErr.getMessage());

            // Unsupported operator returns ToolResult.Status.ERROR without polling
            final AtomicInteger invalidOpPolls = new AtomicInteger(0);
            registerMockCountDriver(() -> 5, false, invalidOpPolls);
            final ObjectNode badOpArgs = MAPPER.createObjectNode();
            badOpArgs.put("selector", ".product-card");
            badOpArgs.put("count", 5);
            badOpArgs.put("operator", "APPROX");
            final ToolResult badOpRes = executeAssertCount("call-bad-op", badOpArgs);
            Assertions.assertEquals(ToolResult.Status.ERROR, badOpRes.status());
            Assertions.assertTrue(badOpRes.content().contains("Unsupported operator"), badOpRes.content());
            Assertions.assertEquals(0, invalidOpPolls.get());
        }
        finally
        {
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testStoreModeCountVisibleTotalAndStaleRetry() throws Exception
    {
        final WebElement visibleEl = createMockVisibleWebElement("article", false);
        final WebElement hiddenEl = createMockDomElement("article", "", "", false, null, null);
        final List<WebElement> mixedElements = List.of(visibleEl, hiddenEl, visibleEl, hiddenEl, visibleEl);
        final MockJsDriver mixedDriver = createProxy(MockJsDriver.class,
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("findElements".equals(name))
                    {
                        return mixedElements;
                    }
                    if ("executeScript".equals(name))
                    {
                        final String script = args != null && args.length > 0 && args[0] != null ? args[0].toString() : "";
                        if (script.contains("getClientRects"))
                        {
                            return 3;
                        }
                    }
                    return null;
                }
        );

        final SessionData sessionData = new SessionData();
        final ExecutionContext execCtx = new ExecutionContext(sessionData);
        ExecutionContext.setActiveContext(execCtx);
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 500;
        try
        {
            final AiTool storeTool = this.registry.getTool("store").orElseThrow();

            // 1. No active WebDriver fails fast in mode='count'
            WebDriverRunner.closeWebDriver();
            final ObjectNode noDriverArgs = MAPPER.createObjectNode();
            noDriverArgs.put("variableName", "noDriverCount");
            noDriverArgs.put("selector", ".product-card");
            noDriverArgs.put("mode", "count");
            final ToolResult noDriverRes = storeTool.execute(new ToolCall("call-store-no-driver", "store", noDriverArgs), null);
            Assertions.assertEquals(ToolResult.Status.ERROR, noDriverRes.status());

            // 2. visibleOnly=true (default) stores 3 visible elements out of 5 in DOM
            WebDriverRunner.setWebDriver(mixedDriver);
            final ObjectNode visibleArgs = MAPPER.createObjectNode();
            visibleArgs.put("variableName", "visibleCount");
            visibleArgs.put("selector", ".product-card");
            visibleArgs.put("mode", "count");
            final ToolResult visibleRes = storeTool.execute(new ToolCall("call-store-vis", "store", visibleArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, visibleRes.status());
            final JsonNode visibleJson = MAPPER.readTree(visibleRes.content());
            Assertions.assertEquals("count", visibleJson.path("mode").asText());
            Assertions.assertEquals("3", visibleJson.path("storedValue").asText());
            Assertions.assertEquals(3, visibleJson.path("actualCount").asInt());
            Assertions.assertEquals(5, visibleJson.path("totalInDom").asInt());
            Assertions.assertTrue(visibleJson.path("visibleOnly").asBoolean());
            Assertions.assertEquals("3", sessionData.get("visibleCount"));

            // 3. visibleOnly=false stores all 5 matched DOM elements
            final ObjectNode totalArgs = MAPPER.createObjectNode();
            totalArgs.put("variableName", "totalCount");
            totalArgs.put("selector", ".product-card");
            totalArgs.put("mode", "count");
            totalArgs.put("visibleOnly", false);
            final ToolResult totalRes = storeTool.execute(new ToolCall("call-store-all", "store", totalArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, totalRes.status());
            final JsonNode totalJson = MAPPER.readTree(totalRes.content());
            Assertions.assertEquals("5", totalJson.path("storedValue").asText());
            Assertions.assertEquals(5, totalJson.path("actualCount").asInt());
            Assertions.assertEquals(5, totalJson.path("totalInDom").asInt());
            Assertions.assertFalse(totalJson.path("visibleOnly").asBoolean());
            Assertions.assertEquals("5", sessionData.get("totalCount"));

            // 4. Stale element retry recovers cleanly in mode='count'
            final AtomicInteger staleAttempts = new AtomicInteger(0);
            registerMockCountDriver(() -> 12, true, staleAttempts);
            final ObjectNode staleArgs = MAPPER.createObjectNode();
            staleArgs.put("variableName", "retriedCount");
            staleArgs.put("selector", ".product-card");
            staleArgs.put("mode", "count");
            final ToolResult staleRes = storeTool.execute(new ToolCall("call-store-stale", "store", staleArgs), null);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, staleRes.status());
            Assertions.assertEquals("12", sessionData.get("retriedCount"));
            Assertions.assertEquals(2, staleAttempts.get());

            // 5. Missing selector and unsupported mode return ERROR
            final ObjectNode missingSelArgs = MAPPER.createObjectNode();
            missingSelArgs.put("variableName", "missingSel");
            missingSelArgs.put("mode", "count");
            Assertions.assertEquals(ToolResult.Status.ERROR,
                    storeTool.execute(new ToolCall("call-store-nosel", "store", missingSelArgs), null).status());

            final ObjectNode badModeArgs = MAPPER.createObjectNode();
            badModeArgs.put("variableName", "badMode");
            badModeArgs.put("selector", ".product-card");
            badModeArgs.put("mode", "attribute");
            final ToolResult badModeRes = storeTool.execute(new ToolCall("call-store-badmode", "store", badModeArgs), null);
            Assertions.assertEquals(ToolResult.Status.ERROR, badModeRes.status());
            Assertions.assertTrue(badModeRes.content().contains("Unsupported store mode"), badModeRes.content());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertCountCompareToVariableFormatsAndPrecedence() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 200;
        ExecutionContext.setActiveContext(null);
        try
        {
            final AtomicInteger polls = new AtomicInteger(0);
            registerMockCountDriver(() -> 24, false, polls);

            final SessionData sessionData = new SessionData();
            sessionData.putDynamic("storedPreviousCount", "12", false);
            final SimpleToolContext toolContext = new SimpleToolContext(this.registry);
            toolContext.setVariable("neodymium.sessionData", sessionData);

            final AiTool assertCountTool = this.registry.getTool("assert_count").orElseThrow();

            for (final String ref : List.of("storedPreviousCount", "${storedPreviousCount}", "$storedPreviousCount"))
            {
                final ObjectNode args = MAPPER.createObjectNode();
                args.put("selector", ".product-card");
                args.put("operator", "GT");
                args.put("compareToVariable", ref);
                // Stale static count (99) must be overridden by compareToVariable (12)
                args.put("count", 99);

                final ToolResult res = assertCountTool.execute(new ToolCall("call-var-" + ref, "assert_count", args), toolContext);
                Assertions.assertEquals(ToolResult.Status.SUCCESS, res.status());
                final JsonNode json = MAPPER.readTree(res.content());
                Assertions.assertEquals("storedPreviousCount", json.path("compareToVariable").asText());
                Assertions.assertEquals(12, json.path("resolvedBaselineCount").asInt());
                Assertions.assertEquals(12, json.path("expectedCount").asInt());
                Assertions.assertEquals(24, json.path("actualCount").asInt());
            }

            // Boundary check when count matches dynamic baseline (12 == 12)
            registerMockCountDriver(() -> 12, false, polls);
            final ObjectNode failArgs = MAPPER.createObjectNode();
            failArgs.put("selector", ".product-card");
            failArgs.put("operator", "GT");
            failArgs.put("compareToVariable", "${storedPreviousCount}");
            failArgs.put("count", 1);

            final AssertionError err = Assertions.assertThrows(AssertionError.class,
                    () -> assertCountTool.execute(new ToolCall("call-var-precedence-fail", "assert_count", failArgs), toolContext));
            Assertions.assertTrue(err.getMessage().contains("expected more than 12 elements (from variable 'storedPreviousCount')"),
                    err.getMessage());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertCountCompareToVariableReplayStrictAdaptsToLayoutChanges() throws Exception
    {
        final long originalTimeout = Configuration.timeout;
        Configuration.timeout = 200;
        ExecutionContext.setActiveContext(null);
        try
        {
            final PlaybookStep recordedStep = new PlaybookStep("Store count and assert growth");
            recordedStep.setSchemaVersion(PlaybookStep.CURRENT_SCHEMA_VERSION);

            final ObjectNode storeArgs = MAPPER.createObjectNode();
            storeArgs.put("variableName", "storedPreviousCount");
            storeArgs.put("selector", ".product-card");
            storeArgs.put("mode", "count");
            recordedStep.addToolCall(new ToolCall("call-store", "store", storeArgs));

            final ObjectNode assertArgs = MAPPER.createObjectNode();
            assertArgs.put("selector", ".product-card");
            assertArgs.put("operator", "GT");
            assertArgs.put("compareToVariable", "${storedPreviousCount}");
            recordedStep.addToolCall(new ToolCall("call-assert", "assert_count", assertArgs));

            // Run 1: page size 12 -> 24 after scroll
            final AtomicInteger run1FindCalls = new AtomicInteger(0);
            registerMockCountDriver(() -> run1FindCalls.get() == 1 ? 12 : 24, false, run1FindCalls);
            final SessionData run1Data = new SessionData();
            final SimpleToolContext run1Ctx = new SimpleToolContext(this.registry);
            run1Ctx.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_STRICT);
            final ToolResult run1Res = PlaybookToolReplayer.replayStep(recordedStep, this.registry, run1Ctx, run1Data);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, run1Res.status());
            Assertions.assertEquals("12", run1Data.get("storedPreviousCount"));

            // Run 2: layout changed to 20 per page -> 35 after scroll (same recorded PlaybookStep)
            final AtomicInteger run2FindCalls = new AtomicInteger(0);
            registerMockCountDriver(() -> run2FindCalls.get() == 1 ? 20 : 35, false, run2FindCalls);
            final SessionData run2Data = new SessionData();
            final SimpleToolContext run2Ctx = new SimpleToolContext(this.registry);
            run2Ctx.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_STRICT);
            final ToolResult run2Res = PlaybookToolReplayer.replayStep(recordedStep, this.registry, run2Ctx, run2Data);
            Assertions.assertEquals(ToolResult.Status.SUCCESS, run2Res.status());
            Assertions.assertEquals("20", run2Data.get("storedPreviousCount"));

            // Failure run: 20 -> 20 (scroll loaded no new items) fails dynamically against 20
            final AtomicInteger failFindCalls = new AtomicInteger(0);
            registerMockCountDriver(() -> 20, false, failFindCalls);
            final SessionData failData = new SessionData();
            final SimpleToolContext failCtx = new SimpleToolContext(this.registry);
            failCtx.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_STRICT);
            final ConclusiveFailureException ex = Assertions.assertThrows(
                    ConclusiveFailureException.class,
                    () -> PlaybookToolReplayer.replayStep(recordedStep, this.registry, failCtx, failData)
            );
            Assertions.assertTrue(ex.getMessage().contains("expected more than 20 elements"), ex.getMessage());
            Assertions.assertTrue(ex.getMessage().contains("storedPreviousCount"), ex.getMessage());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            Configuration.timeout = originalTimeout;
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testAssertCountCompareToVariableErrorCases() throws Exception
    {
        ExecutionContext.setActiveContext(null);
        final AiTool assertCountTool = this.registry.getTool("assert_count").orElseThrow();

        // 1. Missing SessionData
        final ObjectNode missingCtxArgs = MAPPER.createObjectNode();
        missingCtxArgs.put("selector", ".product-card");
        missingCtxArgs.put("operator", "GT");
        missingCtxArgs.put("compareToVariable", "storedPreviousCount");
        final ToolResult missingCtxRes = assertCountTool.execute(new ToolCall("call-err-noctx", "assert_count", missingCtxArgs), null);
        Assertions.assertEquals(ToolResult.Status.ERROR, missingCtxRes.status());
        Assertions.assertTrue(missingCtxRes.content().contains("No active ExecutionContext or SessionData"), missingCtxRes.content());

        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("plainNonNumeric", "abc", false);
        sessionData.putDynamic("secretToken", "super-secret-value", true);
        final SimpleToolContext toolContext = new SimpleToolContext(this.registry);
        toolContext.setVariable("neodymium.sessionData", sessionData);

        // 2. Missing variable
        final ObjectNode missingVarArgs = MAPPER.createObjectNode();
        missingVarArgs.put("selector", ".product-card");
        missingVarArgs.put("operator", "GT");
        missingVarArgs.put("compareToVariable", "${doesNotExist}");
        final ToolResult missingVarRes = assertCountTool.execute(new ToolCall("call-err-missing", "assert_count", missingVarArgs), toolContext);
        Assertions.assertEquals(ToolResult.Status.ERROR, missingVarRes.status());
        Assertions.assertTrue(missingVarRes.content().contains("doesNotExist"), missingVarRes.content());

        // 3. Plain non-integer value
        final ObjectNode plainErrArgs = MAPPER.createObjectNode();
        plainErrArgs.put("selector", ".product-card");
        plainErrArgs.put("operator", "GT");
        plainErrArgs.put("compareToVariable", "plainNonNumeric");
        final ToolResult plainErrRes = assertCountTool.execute(new ToolCall("call-err-plain", "assert_count", plainErrArgs), toolContext);
        Assertions.assertEquals(ToolResult.Status.ERROR, plainErrRes.status());
        Assertions.assertTrue(plainErrRes.content().contains("abc"), plainErrRes.content());

        // 4. Sensitive non-integer value redacted
        final ObjectNode sensErrArgs = MAPPER.createObjectNode();
        sensErrArgs.put("selector", ".product-card");
        sensErrArgs.put("operator", "GT");
        sensErrArgs.put("compareToVariable", "secretToken");
        final ToolResult sensErrRes = assertCountTool.execute(new ToolCall("call-err-sens", "assert_count", sensErrArgs), toolContext);
        Assertions.assertEquals(ToolResult.Status.ERROR, sensErrRes.status());
        Assertions.assertTrue(sensErrRes.content().contains("[REDACTED]"), sensErrRes.content());
        Assertions.assertFalse(sensErrRes.content().contains("super-secret-value"), sensErrRes.content());

        // 5. Empty placeholder ${}
        final ObjectNode emptyPlaceholderArgs = MAPPER.createObjectNode();
        emptyPlaceholderArgs.put("selector", ".product-card");
        emptyPlaceholderArgs.put("operator", "GT");
        emptyPlaceholderArgs.put("compareToVariable", "${}");
        final ToolResult emptyPlaceholderRes = assertCountTool.execute(new ToolCall("call-err-emptyref", "assert_count", emptyPlaceholderArgs), toolContext);
        Assertions.assertEquals(ToolResult.Status.ERROR, emptyPlaceholderRes.status());
    }
}

