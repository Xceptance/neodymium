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

import com.codeborne.selenide.CheckResult;
import com.codeborne.selenide.Condition;
import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.Driver;
import com.codeborne.selenide.ElementsCollection;
import com.codeborne.selenide.ex.ElementNotFound;
import com.codeborne.selenide.Selectors;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.SelenideElement;
import com.codeborne.selenide.WebDriverRunner;
import com.codeborne.selenide.WebElementCondition;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.executor.selenide.ClickFallbackGuard;
import org.neodymium.ai.executor.selenide.HoverStateManager;
import org.neodymium.ai.executor.selenide.LocatorResolver;
import org.neodymium.ai.executor.selenide.PageAnalyzer;
import org.neodymium.ai.executor.selenide.SelenideElementFinder;
import org.neodymium.ai.executor.selenide.frame.FrameContextManager;
import org.neodymium.ai.executor.selenide.plugins.AssertAction;
import org.neodymium.ai.executor.selenide.plugins.ClickAction;
import org.neodymium.ai.executor.selenide.plugins.FillFormAction;
import org.neodymium.ai.executor.selenide.plugins.FillFormAction.FormFieldEntry;
import org.neodymium.ai.executor.selenide.plugins.IncludeAction;
import org.neodymium.ai.model.DomFeatureVector;
import org.neodymium.ai.model.ContextLevel;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.monitor.ConsoleLogEntry;
import org.neodymium.ai.monitor.ConsoleLogMonitor;
import org.neodymium.ai.monitor.NetworkFailure;
import org.neodymium.ai.monitor.NetworkTrafficMonitor;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.util.AiAssertions;
import org.neodymium.ai.util.DomQuiescenceWatcher;
import org.neodymium.ai.util.ScreenshotHasher;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolContext;
import org.neodymium.ai.tool.ToolDefinition;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;
import org.openqa.selenium.Alert;
import org.openqa.selenium.By;
import org.openqa.selenium.Dimension;
import org.openqa.selenium.InvalidSelectorException;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.Keys;
import org.openqa.selenium.NoAlertPresentException;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.NoSuchSessionException;
import org.openqa.selenium.NoSuchWindowException;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.interactions.Actions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import static com.codeborne.selenide.Selenide.$;

/**
 * Provider that instantiates and registers standard browser automation tools
 * and active discovery tools into a {@link ToolRegistry}.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public final class BrowserToolProvider
{
    private static final Logger LOGGER = LoggerFactory.getLogger(BrowserToolProvider.class);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final long ASSERT_COUNT_POLL_INTERVAL_MS = 100L;

    private static final long ASSERT_COUNT_STALE_RETRY_MS = 25L;

    /**
     * Hard character cap applied to sanitized {@code outerHTML} returned by {@code inspect}.
     */
    static final int MAX_INSPECT_OUTER_HTML_CHARS = 16_000;

    /**
     * Hard character cap applied to extracted {@code text} returned by {@code inspect}.
     */
    static final int MAX_INSPECT_TEXT_CHARS = 4_000;

    private static final int MAX_INSPECT_STYLE_ATTR_CHARS = 200;

    private static final int MAX_INSPECT_SRCSET_ATTR_CHARS = 160;

    private static final int MAX_INSPECT_GENERIC_ATTR_CHARS = 1_000;

    private static final int INSPECT_TRUNCATED_GENERIC_ATTR_PREVIEW_CHARS = 300;

    private static final Pattern BASE64_DATA_URI_PATTERN = Pattern.compile(
            "(?i)(data:[^,\"'\\s)>]*?;base64,)([A-Za-z0-9+/=%_-]+(?:[\\r\\n]+[ \\t]*[A-Za-z0-9+/=%_-]+)*)");

    /**
     * Domain-neutral CSS selector list matching single-field form wrappers for guarded
     * {@code assert_text} container fallback via browser-native {@code Element.closest(...)}.
     */
    static final String ASSERT_TEXT_FIELD_WRAPPER_SELECTORS =
            ".form-group, .form-floating, .field, .input-group";

    private static final String COUNT_VISIBLE_ELEMENTS_SCRIPT = """
            var els = arguments[0];
            if (!els) return 0;
            var count = 0;
            for (var i = 0; i < els.length; i++) {
                var el = els[i];
                if (!el || !el.isConnected) continue;
                var style = window.getComputedStyle(el);
                if (style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') continue;
                var rects = el.getClientRects();
                if (rects && rects.length > 0) {
                    count++;
                }
            }
            return count;
            """;

    /**
     * Snapshot of counted elements from a single DOM poll in {@code assert_count}.
     *
     * @param actualCount   effective matched count (visible elements when {@code visibleOnly} is true, otherwise total in DOM)
     * @param totalElements total matched elements in the DOM regardless of visibility
     */
    private record CountSnapshot(int actualCount, int totalElements)
    {
    }

    private BrowserToolProvider()
    {
        // Static provider
    }

    private static ObjectNode successNode(final String action)
    {
        final ObjectNode node = MAPPER.createObjectNode();
        node.put("status", "SUCCESS");
        node.put("action", action);
        final String activeFrame = FrameContextManager.getActiveFramePath();
        if (activeFrame != null && !activeFrame.isBlank())
        {
            node.put("frame", activeFrame);
        }
        return node;
    }

    private static ObjectNode errorNode(final String message)
    {
        final ObjectNode node = MAPPER.createObjectNode();
        final String effectiveMessage = message != null ? message : "Unknown error";
        node.put("status", "ERROR");
        node.put("message", effectiveMessage);
        node.put("error", effectiveMessage);
        return node;
    }

    private static final ThreadLocal<NetworkTrafficMonitor> NETWORK_MONITOR = ThreadLocal.withInitial(NetworkTrafficMonitor::new);
    private static final ThreadLocal<ConsoleLogMonitor> CONSOLE_MONITOR = ThreadLocal.withInitial(ConsoleLogMonitor::new);

    /**
     * Gets the thread-local {@link NetworkTrafficMonitor} for the active test session.
     *
     * @return the active network traffic monitor
     */
    public static NetworkTrafficMonitor getNetworkTrafficMonitor()
    {
        return NETWORK_MONITOR.get();
    }

    /**
     * Sets or resets the thread-local {@link NetworkTrafficMonitor}.
     *
     * @param monitor the monitor to set, or null to clear
     */
    public static void setNetworkTrafficMonitor(final NetworkTrafficMonitor monitor)
    {
        if (monitor != null)
        {
            NETWORK_MONITOR.set(monitor);
        }
        else
        {
            NETWORK_MONITOR.remove();
        }
    }

    /**
     * Gets the thread-local {@link ConsoleLogMonitor} for the active test session.
     *
     * @return the active console log monitor
     */
    public static ConsoleLogMonitor getConsoleLogMonitor()
    {
        return CONSOLE_MONITOR.get();
    }

    /**
     * Sets or resets the thread-local {@link ConsoleLogMonitor}.
     *
     * @param monitor the monitor to set, or null to clear
     */
    public static void setConsoleLogMonitor(final ConsoleLogMonitor monitor)
    {
        if (monitor != null)
        {
            CONSOLE_MONITOR.set(monitor);
        }
        else
        {
            CONSOLE_MONITOR.remove();
        }
    }

    /**
     * Adds the active frame path as {@code "frame"} to a JSON object result so the agent loop can record and
     * replay it. Non-JSON results and results that already carry a {@code frame} are returned unchanged.
     *
     * @param result    the tool result
     * @param framePath the frame path to attach
     * @return the (possibly enriched) result
     */
    private static ToolResult attachFrameToResult(final ToolResult result, final String framePath)
    {
        if (result == null || framePath == null || framePath.isBlank() || result.content() == null || result.content().isBlank())
        {
            return result;
        }
        try
        {
            final JsonNode node = MAPPER.readTree(result.content());
            if (node instanceof ObjectNode on && !on.hasNonNull("frame"))
            {
                on.put("frame", framePath);
                return new ToolResult(result.callId(), result.status(), on.toString(), result.variables(), result.artifacts());
            }
        }
        catch (final Exception e)
        {
            // Plain-text result: nothing to enrich
            LOGGER.debug("Tool result is not a JSON object, frame '{}' not attached: {}", framePath, e.getMessage());
        }
        return result;
    }

    /**
     * Rewrites a tool-call argument holding a (possibly frame-prefixed) selector so that it contains only the
     * element selector.
     *
     * @param args  the (mutable) tool arguments
     * @param field the argument name ({@code "selector"} or {@code "target"})
     * @return the extracted frame prefix, or {@code null} if the argument had none
     */
    private static String stripFramePrefix(final ObjectNode args, final String field)
    {
        if (!args.hasNonNull(field))
        {
            return null;
        }
        final FrameContextManager.FrameTarget split = FrameContextManager.splitFrameTarget(args.path(field).asText());
        if (split.frame() == null)
        {
            return null;
        }
        args.put(field, split.target());
        return split.frame();
    }

    /**
     * Decorates a browser tool so that it (a) advertises an optional {@code frame} parameter, (b) executes inside
     * the requested (nested) iframe, merging an explicit {@code frame} with any {@code >>>} selector prefix,
     * (c) restores the previous browsing context afterwards and (d) reports the effective frame in its result.
     *
     * @param delegate the tool to decorate
     * @return the frame-aware tool
     */
    static AiTool wrapWithFrameSupport(final AiTool delegate)
    {
        final ToolDefinition origDef = delegate.getDefinition();
        final JsonNode schemaNode = origDef.parametersSchema();
        ToolDefinition enhancedDef = origDef;

        if (schemaNode instanceof ObjectNode schemaObj)
        {
            final JsonNode propsNode = schemaObj.path("properties");
            if (propsNode instanceof ObjectNode propsObj && !propsObj.has("frame"))
            {
                final ObjectNode newSchema = schemaObj.deepCopy();
                ((ObjectNode) newSchema.path("properties")).putObject("frame")
                        .put("type", "string")
                        .put("description", "Optional CSS selector or path of iframe(s) containing the element (e.g. '#pact1 >>> #pact2')");
                enhancedDef = new ToolDefinition(origDef.name(), origDef.description(), newSchema);
            }
        }

        final ToolDefinition finalDef = enhancedDef;
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return finalDef;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context) throws Exception
            {
                final JsonNode args = call.arguments();
                String frame = null;
                if (args != null)
                {
                    if (args.hasNonNull("frame") && !args.path("frame").asText().isBlank())
                    {
                        frame = args.path("frame").asText().trim();
                    }
                    else if (args.hasNonNull("frameId") && !args.path("frameId").asText().isBlank())
                    {
                        frame = args.path("frameId").asText().trim();
                    }
                }

                ToolCall effectiveCall = call;
                if (args instanceof ObjectNode objArgs)
                {
                    final ObjectNode newArgs = objArgs.deepCopy();
                    final String selectorPrefix = stripFramePrefix(newArgs, "selector");
                    final String targetPrefix = stripFramePrefix(newArgs, "target");
                    final String sourcePrefix = stripFramePrefix(newArgs, "source");

                    for (final String prefix : new String[] {selectorPrefix, targetPrefix, sourcePrefix})
                    {
                        if (prefix != null)
                        {
                            frame = FrameContextManager.combine(frame, prefix);
                        }
                    }

                    if (selectorPrefix != null || targetPrefix != null || sourcePrefix != null)
                    {
                        effectiveCall = new ToolCall(call.callId(), call.toolName(), newArgs);
                    }
                }

                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                try (final FrameContextManager.FrameScope frameScope = FrameContextManager.enter(driver, frame))
                {
                    final ToolResult result = delegate.execute(effectiveCall, context);
                    final String activeFrame = FrameContextManager.getActiveFramePath();
                    return attachFrameToResult(result, activeFrame != null ? activeFrame : frame);
                }
            }
        };
    }

    /**
     * Decorates a tool that changes the top-level browsing context (navigation, history, tab switch/close): after
     * it ran the driver is at the top-level document of the target window, so the tracked frame path is cleared.
     *
     * @param delegate the tool to decorate
     * @return the decorated tool
     */
    static AiTool wrapWithFrameReset(final AiTool delegate)
    {
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return delegate.getDefinition();
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context) throws Exception
            {
                try
                {
                    return delegate.execute(call, context);
                }
                finally
                {
                    FrameContextManager.resetActiveFramePath();
                }
            }
        };
    }

    /**
     * Registers all standard browser tools, introspection tools, and active discovery tools into the given registry.
     *
     * @param registry tool registry to populate
     */
    public static void registerBrowserTools(final ToolRegistry registry)
    {
        if (registry == null)
        {
            throw new IllegalArgumentException("Registry must not be null.");
        }

        registry.register(wrapWithFrameSupport(createClickTool()));
        registry.register(wrapWithFrameSupport(createFillTool()));
        registry.register(wrapWithFrameSupport(createFillFormTool()));
        registry.register(wrapWithFrameSupport(createTypeTool()));
        registry.register(wrapWithFrameReset(createNavigateTool()));
        registry.register(wrapWithFrameSupport(createSelectTool()));
        registry.register(wrapWithFrameSupport(createCheckTool()));
        registry.register(wrapWithFrameSupport(createHoverTool()));
        registry.register(wrapWithFrameSupport(createClearTool()));
        registry.register(createClearCookiesTool());
        registry.register(wrapWithFrameReset(createBackTool()));
        registry.register(wrapWithFrameReset(createForwardTool()));
        registry.register(wrapWithFrameReset(createRefreshTool()));
        registry.register(createWaitTool());
        registry.register(wrapWithFrameSupport(createAssertTextTool()));
        registry.register(wrapWithFrameSupport(createAssertCountTool()));
        registry.register(createAssertUrlTool());
        registry.register(createAssertTitleTool());
        registry.register(wrapWithFrameSupport(createAssertElementStateTool()));
        registry.register(wrapWithFrameSupport(createAssertAttributeTool()));
        registry.register(wrapWithFrameSupport(createScrollTool()));
        registry.register(wrapWithFrameSupport(createExecuteScriptTool()));
        registry.register(wrapWithFrameSupport(createQueryDomTool()));
        registry.register(wrapWithFrameSupport(createInspectTool()));
        registry.register(createTakeScreenshotTool());
        registry.register(createMarkElementsTool());
        registry.register(createInspectVisualTool());
        registry.register(wrapWithFrameSupport(createPressKeyTool()));
        registry.register(createRequestContextTool());
        registry.register(wrapWithFrameSupport(createStoreTool()));
        registry.register(createListTabsTool());
        registry.register(wrapWithFrameReset(createSwitchTabTool()));
        registry.register(wrapWithFrameReset(createCloseTabTool()));
        registry.register(wrapWithFrameSupport(createUploadFileTool()));
        registry.register(createHandleAlertTool());
        registry.register(wrapWithFrameSupport(createDragTool()));
        registry.register(wrapWithFrameSupport(createDragToTool()));
        registry.register(createIncludeTool());
        registry.register(createGetNetworkFailuresTool());
        registry.register(createGetConsoleErrorsTool());

        // Register custom tools configured in neodymium.ai.agent.methods.classes
        ToolRegistry.registerConfiguredCustomTools(registry);
    }

    /**
     * Alias for {@link #registerBrowserTools(ToolRegistry)} conforming to standard tool provider nomenclature.
     *
     * @param registry tool registry to populate
     */
    public static void registerStandardTools(final ToolRegistry registry)
    {
        registerBrowserTools(registry);
    }

    private static int[] performSafeCoordinateClick(final WebDriver driver, final int targetX, final int targetY)
    {
        int x = targetX;
        int y = targetY;

        int vpWidth = 1280;
        int vpHeight = 800;

        try
        {
            final String vpScript = """
                return {
                    width: window.innerWidth || document.documentElement.clientWidth || 0,
                    height: window.innerHeight || document.documentElement.clientHeight || 0
                };
                """;
            final Object vpObj = ((JavascriptExecutor) driver).executeScript(vpScript);
            if (vpObj instanceof Map<?, ?> vpMap)
            {
                final int w = ((Number) vpMap.get("width")).intValue();
                final int h = ((Number) vpMap.get("height")).intValue();
                if (w > 0)
                {
                    vpWidth = w;
                }
                if (h > 0)
                {
                    vpHeight = h;
                }
            }
        }
        catch (final Exception ignored)
        {
            try
            {
                final Dimension winSize = driver.manage().window().getSize();
                vpWidth = winSize.getWidth();
                vpHeight = winSize.getHeight();
            }
            catch (final Exception ignoredWin)
            {
            }
        }

        int deltaX = 0;
        if (x < 0 || x >= vpWidth)
        {
            deltaX = x - (vpWidth / 2);
        }
        int deltaY = 0;
        if (y < 0 || y >= vpHeight)
        {
            deltaY = y - (vpHeight / 2);
        }

        if (deltaX != 0 || deltaY != 0)
        {
            try
            {
                final String scrollScript = """
                    var beforeX = window.scrollX || window.pageXOffset || document.documentElement.scrollLeft || 0;
                    var beforeY = window.scrollY || window.pageYOffset || document.documentElement.scrollTop || 0;
                    try {
                        window.scrollBy({ left: arguments[0], top: arguments[1], behavior: 'instant' });
                    } catch (e) {
                        window.scrollBy(arguments[0], arguments[1]);
                    }
                    var afterX = window.scrollX || window.pageXOffset || document.documentElement.scrollLeft || 0;
                    var afterY = window.scrollY || window.pageYOffset || document.documentElement.scrollTop || 0;
                    return { dx: Math.round(afterX - beforeX), dy: Math.round(afterY - beforeY) };
                    """;
                final Object scrollObj = ((JavascriptExecutor) driver).executeScript(scrollScript, deltaX, deltaY);
                if (scrollObj instanceof Map<?, ?> scrollMap)
                {
                    final int actualDeltaX = scrollMap.get("dx") instanceof Number n ? n.intValue() : deltaX;
                    final int actualDeltaY = scrollMap.get("dy") instanceof Number n ? n.intValue() : deltaY;
                    x -= actualDeltaX;
                    y -= actualDeltaY;
                }
                else
                {
                    x -= deltaX;
                    y -= deltaY;
                }
            }
            catch (final Exception ignored)
            {
            }
        }

        x = Math.max(0, Math.min(x, Math.max(0, vpWidth - 1)));
        y = Math.max(0, Math.min(y, Math.max(0, vpHeight - 1)));

        try
        {
            new Actions(driver).moveToLocation(x, y).click().perform();
        }
        catch (final Exception e)
        {
            LOGGER.warn("Actions.moveToLocation({}, {}) failed: {}. Falling back to elementFromPoint JS click.", x, y, e.getMessage());
            final String jsClickScript = """
                var el = document.elementFromPoint(arguments[0], arguments[1]);
                if (el) {
                    el.click();
                    return true;
                }
                return false;
                """;
            try
            {
                ((JavascriptExecutor) driver).executeScript(jsClickScript, x, y);
            }
            catch (final Exception jsEx)
            {
                LOGGER.error("Fallback document.elementFromPoint click failed at ({}, {})", x, y, jsEx);
                throw e;
            }
        }

        return new int[]{x, y};
    }

    private static ToolResult executeElementClick(final ToolCall call, final WebDriver driver, final String selector,
            final String text, final int parsedX, final int parsedY)
    {
        final String targetDesc = !selector.isBlank() ? selector : text;
        final SelenideElement el = resolveElementBySelectorAndText(selector, text);

        HoverStateManager.ensureVisibleForInteraction(driver, el);

        DomFeatureVector featureVector = null;
        if (driver != null)
        {
            try
            {
                featureVector = new PageAnalyzer(driver).extractFeatureVector(el);
            }
            catch (final Throwable ignored)
            {
            }
        }

        SelenideElement clickedEl = el;
        String actualTarget = targetDesc;

        boolean clickedViaOffset = false;
        if (driver != null && parsedX != Integer.MIN_VALUE && parsedY != Integer.MIN_VALUE && parsedX >= 0 && parsedY >= 0)
        {
            try
            {
                if (el.is(Condition.visible))
                {
                    final int elWidth = el.getSize().getWidth();
                    final int elHeight = el.getSize().getHeight();
                    if (parsedX <= elWidth && parsedY <= elHeight)
                    {
                        final int xOffset = parsedX - (elWidth / 2);
                        final int yOffset = parsedY - (elHeight / 2);
                        new Actions(driver).moveToElement(el.toWebElement(), xOffset, yOffset).click().perform();
                        clickedViaOffset = true;
                    }
                }
            }
            catch (final Exception ignored)
            {
            }
        }

        if (!clickedViaOffset)
        {
            try
            {
                el.shouldBe(Condition.visible);
                el.click();
            }
            catch (final Exception | AssertionError e)
            {
                // Check if element click was intercepted by an overlay, animation, or sticky element
                final boolean isIntercepted = ClickFallbackGuard.isClickIntercepted(e);

                SelenideElement fallbackTargetEl = null;
                if (isIntercepted)
                {
                    // Fast-path: When native click is intercepted by an animation or overlay, directly execute JS click
                    // rather than wasting multi-second retry timeouts and dumping failure attachments
                    ClickFallbackGuard.executeGuardedJsClickFallback(el, targetDesc, e);
                }
                else
                {
                    if (!text.isBlank() && !selector.isBlank())
                    {
                        try
                        {
                            final SelenideElement textEl = $(Selectors.byText(text)).is(Condition.visible)
                                    ? $(Selectors.byText(text))
                                    : $(Selectors.withText(text));
                            SelenideElementFinder.scrollIntoViewIfNeeded(textEl);
                            textEl.shouldBe(Condition.visible).click();
                            fallbackTargetEl = textEl;
                        }
                        catch (final Exception | AssertionError ignored)
                        {
                        }
                    }

                    if (fallbackTargetEl == null)
                    {
                        ClickFallbackGuard.executeGuardedJsClickFallback(el, targetDesc, e);
                    }
                }
                clickedEl = (fallbackTargetEl != null) ? fallbackTargetEl : el;
                actualTarget = (fallbackTargetEl != null) ? text : targetDesc;
                if (fallbackTargetEl != null && driver != null)
                {
                    try
                    {
                        featureVector = new PageAnalyzer(driver).extractFeatureVector(fallbackTargetEl);
                    }
                    catch (final Throwable ignored)
                    {
                    }
                }
            }
        }

        if (!isAlertPresent(driver))
        {
            try
            {
                final String tagName = clickedEl.getTagName();
                if ("input".equalsIgnoreCase(tagName) || "textarea".equalsIgnoreCase(tagName) || "select".equalsIgnoreCase(tagName))
                {
                    Selenide.executeJavaScript("arguments[0].focus();", clickedEl);
                }
            }
            catch (final Throwable ignored)
            {
            }
        }

        final ObjectNode res = successNode("click");
        res.put("target", actualTarget);
        if (featureVector != null)
        {
            res.set("domFeatureVector", MAPPER.valueToTree(featureVector));
        }
        if (driver != null)
        {
            VisualBadgeInjector.removeMarkers(driver);
            res.put("url", getSafeUrl(driver));
            res.put("title", getSafeTitle(driver));
        }
        HoverStateManager.clear();
        return ToolResult.success(call.callId(), res.toString());
    }

    private static boolean isMarkerLocator(final String raw)
    {
        if (raw == null || raw.isBlank())
        {
            return false;
        }
        final String lower = raw.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("marker:") || lower.startsWith("badge:");
    }

    private static ReanchoringBridge.ReanchoredElement resolveMarkerBeforeAction(final WebDriver driver, final String selector)
    {
        if (driver != null && isMarkerLocator(selector))
        {
            final int idx = selector.indexOf(':');
            final String markerId = idx >= 0 ? selector.substring(idx + 1).trim() : selector.trim();
            return ReanchoringBridge.resolveMarkedElement(driver, markerId);
        }
        return null;
    }

    private static void applyMarkerReanchoringIfPresent(
            final WebDriver driver,
            final String originalTarget,
            final ReanchoringBridge.ReanchoredElement reanchoredMarker,
            final DomFeatureVector extractedVector,
            final ObjectNode res)
    {
        if (reanchoredMarker != null)
        {
            if (driver != null)
            {
                VisualBadgeInjector.removeMarkers(driver);
            }
            final String resolvedSel = (reanchoredMarker.selector() != null && !reanchoredMarker.selector().isBlank())
                ? reanchoredMarker.selector()
                : originalTarget;
            res.put("target", resolvedSel);
            res.put("selector", resolvedSel);
            if (reanchoredMarker.domFeatureVector() != null)
            {
                res.set("domFeatureVector", MAPPER.valueToTree(reanchoredMarker.domFeatureVector()));
            }
            else if (extractedVector != null)
            {
                res.set("domFeatureVector", MAPPER.valueToTree(extractedVector));
            }
        }
        else
        {
            if (originalTarget != null && !originalTarget.isBlank())
            {
                res.put("target", originalTarget);
            }
            if (extractedVector != null)
            {
                res.set("domFeatureVector", MAPPER.valueToTree(extractedVector));
            }
        }
    }

    private static ReanchoringBridge.ReanchoredElement enrichWithCleanPreClickVisualSignature(
            final WebDriver driver,
            final int viewportX,
            final int viewportY,
            final ReanchoringBridge.ReanchoredElement reanchored)
    {
        if (!(driver instanceof TakesScreenshot ts))
        {
            return reanchored;
        }
        try
        {
            final String base64Png = ts.getScreenshotAs(OutputType.BASE64);
            if (base64Png == null || base64Png.isBlank())
            {
                return reanchored;
            }
            final String tileMatrix = ScreenshotHasher.computeTileSsimMatrix(base64Png, viewportX, viewportY, 32);
            final ExecutionContext execCtx = ExecutionContext.getActiveContext();
            if (execCtx != null && tileMatrix != null && !tileMatrix.isBlank())
            {
                execCtx.getTransientData().put(ExecutionContext.KEY_PRE_CLICK_COORD_TILE_MATRIX, tileMatrix);
            }
            if (reanchored == null || reanchored.domFeatureVector() == null)
            {
                return reanchored;
            }

            final Map<String, Object> fv = new LinkedHashMap<>(reanchored.domFeatureVector());
            if (tileMatrix != null && !tileMatrix.isBlank())
            {
                fv.put("tileSsim", tileMatrix);
            }

            final int elX = fv.get("x") instanceof final Number nX ? nX.intValue() : (viewportX - 32);
            final int elY = fv.get("y") instanceof final Number nY ? nY.intValue() : (viewportY - 32);
            final int elW = fv.get("width") instanceof final Number nW && nW.intValue() > 0 ? nW.intValue() : 64;
            final int elH = fv.get("height") instanceof final Number nH && nH.intValue() > 0 ? nH.intValue() : 64;
            final String dHash = ScreenshotHasher.computeElementDHash(base64Png, elX, elY, elW, elH);
            if (dHash != null && !dHash.isBlank())
            {
                fv.put("visualHash", dHash);
            }

            return new ReanchoringBridge.ReanchoredElement(
                reanchored.selector(),
                reanchored.tagName(),
                reanchored.text(),
                reanchored.relativeX(),
                reanchored.relativeY(),
                Collections.unmodifiableMap(fv)
            );
        }
        catch (final Exception ignored)
        {
            return reanchored;
        }
    }

    private static ToolResult executeCoordinateClick(final ToolCall call, final WebDriver driver, final String selector,
            final int parsedX, final int parsedY)
    {
        final int rawX = parsedX;
        final int rawY = parsedY;

        int x = rawX;
        int y = rawY;

        if (!selector.isBlank())
        {
            try
            {
                final SelenideElement el = findElement(selector);
                if (el != null && el.exists())
                {
                    final String rectScript = """
                        var el = arguments[0];
                        if (!el) return null;
                        var rawX = arguments[1];
                        var rawY = arguments[2];
                        var vh = window.innerHeight || document.documentElement.clientHeight || 0;
                        var vw = window.innerWidth || document.documentElement.clientWidth || 0;
                        try {
                            var r0 = el.getBoundingClientRect();
                            if (vw > 0 && vh > 0 && (r0.top < 0 || r0.bottom > vh || r0.left < 0 || r0.right > vw)) {
                                el.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'nearest' });
                            }
                        } catch (e) {}
                        var r = el.getBoundingClientRect();
                        if (vw > 0 && vh > 0 && typeof rawX === 'number' && typeof rawY === 'number') {
                            var targetX = Math.round(r.left) + rawX;
                            var targetY = Math.round(r.top) + rawY;
                            if (targetX < 0 || targetX >= vw || targetY < 0 || targetY >= vh) {
                                var dx = (targetX < 0 || targetX >= vw) ? (targetX - Math.floor(vw / 2)) : 0;
                                var dy = (targetY < 0 || targetY >= vh) ? (targetY - Math.floor(vh / 2)) : 0;
                                try {
                                    window.scrollBy({ left: dx, top: dy, behavior: 'instant' });
                                } catch (e) {
                                    window.scrollBy(dx, dy);
                                }
                                r = el.getBoundingClientRect();
                            }
                        }
                        return { x: Math.round(r.left), y: Math.round(r.top) };
                        """;
                    final Object rectObj = ((JavascriptExecutor) driver).executeScript(rectScript, el.getWrappedElement(), rawX, rawY);
                    if (rectObj instanceof Map<?, ?> map)
                    {
                        x = ((Number) map.get("x")).intValue() + rawX;
                        y = ((Number) map.get("y")).intValue() + rawY;
                    }
                }
            }
            catch (final Exception ignored)
            {
            }
        }

        ReanchoringBridge.ReanchoredElement reanchored = ReanchoringBridge.resolveElementAtPoint(driver, x, y);
        if (driver != null)
        {
            VisualBadgeInjector.removeMarkers(driver);
            reanchored = enrichWithCleanPreClickVisualSignature(driver, x, y, reanchored);
        }

        final int[] clicked = performSafeCoordinateClick(driver, x, y);
        final int finalX = clicked[0];
        final int finalY = clicked[1];

        if (reanchored == null)
        {
            reanchored = ReanchoringBridge.resolveElementAtPoint(driver, finalX, finalY);
        }
        final ToolResult.Builder builder = ToolResult.builder(call.callId(), ToolResult.Status.SUCCESS);
        final ObjectNode res = successNode("click");
        res.put("x", finalX);
        res.put("y", finalY);
        if (!selector.isBlank())
        {
            res.put("elementSelector", selector);
            res.put("offsetX", rawX);
            res.put("offsetY", rawY);
        }

        if (reanchored != null)
        {
            res.put("selector", reanchored.selector());
            if (reanchored.domFeatureVector() != null)
            {
                res.set("domFeatureVector", MAPPER.valueToTree(reanchored.domFeatureVector()));
            }
            builder.withVariable("reanchoredSelector", reanchored.selector());
            builder.withVariable("reanchoredFeatureVector", reanchored.domFeatureVector());
        }
        if (driver != null)
        {
            VisualBadgeInjector.removeMarkers(driver);
            res.put("url", getSafeUrl(driver));
            res.put("title", getSafeTitle(driver));
        }
        HoverStateManager.clear();
        builder.withContent(res.toString());
        return builder.build();
    }

    private static AiTool createClickTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string").put("description", "CSS or XPath selector of the element to click");
        props.putObject("text").put("type", "string").put("description", "Visible text of the element to click (used if selector is omitted)");
        props.putObject("target").put("type", "string").put("description", "Target expression, such as 'badge:N' or 'coord: x,y'");
        props.putObject("x").put("type", "integer").put("description", "X coordinate for pixel/visual click (relative to selector if selector is provided, or viewport X if omitted)");
        props.putObject("y").put("type", "integer").put("description", "Y coordinate for pixel/visual click (relative to selector if selector is provided, or viewport Y if omitted)");

        final ToolDefinition def = new ToolDefinition("click", "Clicks an interactive element or viewport coordinate in the browser", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context) throws Exception
            {
                final JsonNode args = call.arguments();
                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;

                DomQuiescenceWatcher.installTracker();

                final String target = args.hasNonNull("target") ? args.path("target").asText().trim() : "";
                int parsedX = args.hasNonNull("x") ? args.path("x").asInt() : Integer.MIN_VALUE;
                int parsedY = args.hasNonNull("y") ? args.path("y").asInt() : Integer.MIN_VALUE;
                String sel = args.hasNonNull("selector") ? cleanSelector(args.path("selector").asText().trim()) : "";
                final String text = args.hasNonNull("text") ? args.path("text").asText().trim() : "";

                if (sel.isBlank() && args.hasNonNull("anchorSelector"))
                {
                    sel = cleanSelector(args.path("anchorSelector").asText().trim());
                }

                if (target.startsWith("coord:") || target.contains("@"))
                {
                    final ClickAction.CoordinateTarget coord = ClickAction.parseCoordinateTarget(target);
                    if (coord != null)
                    {
                        if (parsedX == Integer.MIN_VALUE || parsedY == Integer.MIN_VALUE)
                        {
                            parsedX = coord.x();
                            parsedY = coord.y();
                        }
                        if (sel.isBlank() && coord.anchorSelector() != null && !coord.anchorSelector().isBlank())
                        {
                            sel = cleanSelector(coord.anchorSelector());
                        }
                    }
                    else if (target.startsWith("coord:") && (parsedX == Integer.MIN_VALUE || parsedY == Integer.MIN_VALUE))
                    {
                        final String[] parts = target.substring("coord:".length()).split(",");
                        if (parts.length == 2)
                        {
                            try
                            {
                                parsedX = Integer.parseInt(parts[0].trim());
                                parsedY = Integer.parseInt(parts[1].trim());
                            }
                            catch (final NumberFormatException ignored)
                            {
                            }
                        }
                    }
                }

                if (sel.isBlank() && !target.isBlank() && !target.startsWith("coord:"))
                {
                    sel = cleanSelector(target);
                }

                // Case 1: Target or selector is badge:N or marker:N -> pure visual coordinate click
                final String markerTarget = target.toLowerCase(Locale.ROOT).startsWith("marker:") || target.toLowerCase(Locale.ROOT).startsWith("badge:")
                        ? target
                        : (sel.toLowerCase(Locale.ROOT).startsWith("marker:") || sel.toLowerCase(Locale.ROOT).startsWith("badge:") ? sel : "");
                if (!markerTarget.isBlank() && driver != null)
                {
                    final String markerNum = markerTarget.toLowerCase(Locale.ROOT).startsWith("marker:")
                            ? markerTarget.substring("marker:".length()).trim()
                            : markerTarget.substring("badge:".length()).trim();
                    if (markerNum.isBlank())
                    {
                        throw new InvalidSelectorException("Invalid marker locator '" + markerTarget + "': marker ID cannot be blank");
                    }
                    final String clickBadgeScript = """
                        function collectAllRoots(start) {
                            var roots = [];
                            if (!start) return roots;
                            var seen = new Set();
                            function walk(r) {
                                if (!r || seen.has(r)) return;
                                seen.add(r);
                                roots.push(r);
                                if (r.shadowRoot) {
                                    walk(r.shadowRoot);
                                }
                                if (typeof r.querySelectorAll === 'function') {
                                    var all = r.querySelectorAll('*');
                                    for (var k = 0; k < all.length; k++) {
                                        if (all[k].shadowRoot) {
                                            walk(all[k].shadowRoot);
                                        }
                                    }
                                }
                            }
                            walk(start);
                            return roots;
                        }
                        var allDocRoots = collectAllRoots(document);
                        function querySelectorDeep(sel) {
                            for (var r = 0; r < allDocRoots.length; r++) {
                                try {
                                    var hit = allDocRoots[r].querySelector(sel);
                                    if (hit) return hit;
                                } catch (e) {}
                            }
                            return null;
                        }
                        function querySelectorAllDeep(sel) {
                            var out = [];
                            var seen = new Set();
                            for (var r = 0; r < allDocRoots.length; r++) {
                                try {
                                    var list = allDocRoots[r].querySelectorAll(sel);
                                    for (var n = 0; n < list.length; n++) {
                                        if (!seen.has(list[n])) {
                                            seen.add(list[n]);
                                            out.push(list[n]);
                                        }
                                    }
                                } catch (e) {}
                            }
                            return out;
                        }
                        function getComposedParent(node) {
                            if (!node) return null;
                            if (node.parentElement) return node.parentElement;
                            if (typeof node.getRootNode === 'function') {
                                var root = node.getRootNode();
                                if (root && root.host && root.host !== node) {
                                    return root.host;
                                }
                            }
                            return null;
                        }
                        function composedContains(ancestor, descendant) {
                            if (!ancestor || !descendant) return false;
                            if (ancestor === descendant) return true;
                            var cur = getComposedParent(descendant);
                            while (cur) {
                                if (cur === ancestor) return true;
                                cur = getComposedParent(cur);
                            }
                            return false;
                        }

                        var badges = document.querySelectorAll('#_neo_som_badges_ > div, #__neo_som_badges__ > div');
                        var container = document.getElementById('__neo_som_badges__') || document.getElementById('_neo_som_badges_');
                        var activeScope = container ? container.getAttribute('data-scope') : (arguments[1] || null);

                        var el = null;
                        for (var i = 0; i < badges.length; i++) {
                            if (badges[i].getAttribute('data-badge-id') === arguments[0] || badges[i].innerText.trim() === arguments[0]) {
                                el = badges[i];
                                break;
                            }
                        }
                        if (!el || el.id === '__neo_som_badges__' || (el.parentElement && el.parentElement.id === '__neo_som_badges__')) {
                            var escapedMarker = String(arguments[0]).replace(/\\\\/g, '\\\\\\\\').replace(/"/g, '\\\\"');
                            el = querySelectorDeep('[data-m="' + escapedMarker + '"]');
                        }
                        if (el) {
                            var rect = el.getBoundingClientRect();
                            var vh = window.innerHeight || document.documentElement.clientHeight || 0;
                            var vw = window.innerWidth || document.documentElement.clientWidth || 0;
                            var centerX = Math.round(rect.left + rect.width / 2);
                            var centerY = Math.round(rect.top + rect.height / 2);
                            var isBadgeOverlay = el.parentElement && (el.parentElement.id === '_neo_som_badges_' || el.parentElement.id === '__neo_som_badges__');
                            if (!isBadgeOverlay && vw > 0 && vh > 0 && (centerX < 0 || centerX >= vw || centerY < 0 || centerY >= vh)) {
                                try {
                                    el.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'nearest' });
                                    rect = el.getBoundingClientRect();
                                    centerX = Math.round(rect.left + rect.width / 2);
                                    centerY = Math.round(rect.top + rect.height / 2);
                                } catch (e) {}
                            }
                            var anchor = null;
                            var anchorSelector = null;
                            if (activeScope) {
                                try {
                                    var sc = querySelectorDeep(activeScope);
                                    if (sc && (sc === el || composedContains(sc, el))) {
                                        anchor = sc;
                                        anchorSelector = activeScope;
                                    }
                                } catch (e) {}
                            }
                            if (!anchor) {
                                var curr = getComposedParent(el);
                                while (curr && curr !== document.body && curr !== document.documentElement) {
                                    if (curr.id && !/[0-9]{4,}/.test(curr.id)) {
                                        try {
                                            var sel = /^[a-zA-Z][a-zA-Z0-9_-]*$/.test(curr.id) ? ('#' + curr.id) : ('[id="' + curr.id.replace(/"/g, '\\\\"') + '"]');
                                            if (querySelectorAllDeep(sel).length === 1) {
                                                anchor = curr;
                                                anchorSelector = sel;
                                                break;
                                            }
                                        } catch (e) {}
                                    }
                                    var testId = curr.getAttribute && (curr.getAttribute('data-testid') || curr.getAttribute('data-test-id') || curr.getAttribute('data-test') || curr.getAttribute('data-qa') || curr.getAttribute('data-cy'));
                                    if (testId) {
                                        try {
                                            var attrName = curr.getAttribute('data-testid') ? 'data-testid' : (curr.getAttribute('data-test-id') ? 'data-test-id' : (curr.getAttribute('data-test') ? 'data-test' : (curr.getAttribute('data-qa') ? 'data-qa' : 'data-cy')));
                                            var tSel = '[' + attrName + '="' + testId.replace(/"/g, '\\\\"') + '"]';
                                            if (querySelectorAllDeep(tSel).length === 1) {
                                                anchor = curr;
                                                anchorSelector = tSel;
                                                break;
                                            }
                                        } catch (e) {}
                                    }
                                    var tag = curr.tagName ? curr.tagName.toLowerCase() : '';
                                    if (['article', 'tr', 'li', 'div', 'section', 'form', 'fieldset'].indexOf(tag) !== -1) {
                                        var heading = curr.querySelector && curr.querySelector('h1, h2, h3, h4, h5, h6, [role="heading"], legend, th');
                                        if (heading && heading !== el && !composedContains(el, heading)) {
                                            var hText = (heading.innerText || heading.textContent || '').trim().replace(/\\s+/g, ' ');
                                            if (hText && hText.length >= 2 && hText.length <= 60 && /[a-zA-Z]{2,}/.test(hText)) {
                                                var sameContainers = querySelectorAllDeep(tag);
                                                var matchCount = 0;
                                                for (var k = 0; k < sameContainers.length; k++) {
                                                    var ct = (sameContainers[k].innerText || sameContainers[k].textContent || '');
                                                    if (ct.indexOf(hText) !== -1) matchCount++;
                                                }
                                                if (matchCount === 1) {
                                                    anchor = curr;
                                                    anchorSelector = tag + ':has-text("' + hText.replace(/"/g, '\\\\"') + '")';
                                                    break;
                                                }
                                            }
                                        }
                                    }
                                    if (['form', 'main', 'nav', 'header', 'footer', 'section', 'article', 'table'].indexOf(tag) !== -1) {
                                        try {
                                            if (querySelectorAllDeep(tag).length === 1) {
                                                anchor = curr;
                                                anchorSelector = tag;
                                                break;
                                            }
                                        } catch (e) {}
                                    }
                                    curr = getComposedParent(curr);
                                }
                            }
                            if (anchor) {
                                var ar = anchor.getBoundingClientRect();
                                return {
                                    x: centerX,
                                    y: centerY,
                                    anchorSelector: anchorSelector,
                                    relX: Math.round(centerX - ar.left),
                                    relY: Math.round(centerY - ar.top)
                                };
                            }
                            return { x: centerX, y: centerY };
                        }
                        return null;
                        """;
                    final String activeScope = VisualBadgeInjector.getActiveScope();
                    final Object coordsObj = ((JavascriptExecutor) driver).executeScript(clickBadgeScript, markerNum, activeScope);
                    if (coordsObj instanceof Map<?, ?> coordsMap)
                    {
                        final int bx = ((Number) coordsMap.get("x")).intValue();
                        final int by = ((Number) coordsMap.get("y")).intValue();
                        final String anchorSelector = coordsMap.get("anchorSelector") instanceof String s && !s.isBlank() ? s : null;
                        final Integer relX = coordsMap.get("relX") instanceof Number n ? n.intValue() : null;
                        final Integer relY = coordsMap.get("relY") instanceof Number n ? n.intValue() : null;

                        ReanchoringBridge.ReanchoredElement reanchored = ReanchoringBridge.resolveMarkedElement(driver, markerNum);
                        if (reanchored == null)
                        {
                            reanchored = ReanchoringBridge.resolveElementAtPoint(driver, bx, by);
                        }
                        VisualBadgeInjector.removeMarkers(driver);
                        reanchored = enrichWithCleanPreClickVisualSignature(driver, bx, by, reanchored);

                        final int[] clicked = performSafeCoordinateClick(driver, bx, by);
                        final int finalX = clicked[0];
                        final int finalY = clicked[1];

                        final ToolResult.Builder b = ToolResult.builder(call.callId(), ToolResult.Status.SUCCESS);
                        final ObjectNode res = successNode("click");
                        if (anchorSelector != null && relX != null && relY != null)
                        {
                            final String anchoredTarget = "coord:" + anchorSelector + "@" + relX + "," + relY;
                            res.put("target", anchoredTarget);
                            res.put("x", relX);
                            res.put("y", relY);
                            res.put("selector", anchorSelector);
                            res.put("anchorSelector", anchorSelector);
                        }
                        else
                        {
                            res.put("target", "coord: " + finalX + "," + finalY);
                            res.put("x", finalX);
                            res.put("y", finalY);
                        }
                        if (reanchored != null && reanchored.domFeatureVector() != null)
                        {
                            res.set("domFeatureVector", MAPPER.valueToTree(reanchored.domFeatureVector()));
                            b.withVariable("reanchoredSelector", reanchored.selector());
                            b.withVariable("reanchoredFeatureVector", reanchored.domFeatureVector());
                        }
                        res.put("url", getSafeUrl(driver));
                        res.put("title", getSafeTitle(driver));
                        HoverStateManager.clear();
                        b.withContent(res.toString());
                        return b.build();
                    }
                    throw new IllegalArgumentException("Visual marker '" + markerTarget + "' not found on the active page");
                }

                // Case 2: Element resolution via selector and text fallback (prioritized over raw coordinates unless explicit coord: target)
                final boolean hasElementTarget = (!sel.isBlank() || !text.isBlank()) && !target.startsWith("coord:");
                if (hasElementTarget)
                {
                    try
                    {
                        return executeElementClick(call, driver, sel, text, parsedX, parsedY);
                    }
                    catch (final Exception | AssertionError e)
                    {
                        if (parsedX == Integer.MIN_VALUE || parsedY == Integer.MIN_VALUE || driver == null)
                        {
                            throw e;
                        }
                        LOGGER.warn("Element click failed for '{}', falling back to coordinate click ({}, {}): {}",
                                !sel.isBlank() ? sel : text, parsedX, parsedY, e.getMessage());
                    }
                }

                // Case 3: Coordinate click (pure coordinates or explicit coord: target)
                if (parsedX != Integer.MIN_VALUE && parsedY != Integer.MIN_VALUE && driver != null)
                {
                    return executeCoordinateClick(call, driver, sel, parsedX, parsedY);
                }

                return ToolResult.error(call.callId(), errorNode("click requires either 'selector', 'text', 'coordinates' (x, y), or 'target'").toString());
            }
        };
    }

    private static AiTool createFillTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string").put("description", "Selector of the input element");
        props.putObject("text").put("type", "string").put("description", "Text to enter into the element");
        props.putObject("pressEnter").put("type", "boolean").put("description", "Whether to press Enter key after typing (default: false). MUST remain false unless the test instruction explicitly asks to press Enter, hit Enter, or submit the form.");

        final ArrayNode req = schema.putArray("required");
        req.add("selector");
        req.add("text");

        final ToolDefinition def = new ToolDefinition("fill", "Clears existing text and enters new text into an input or textarea element. Default tool for entering, typing, or setting form field values.", schema);
        return createBaseInputTool(def, true);
    }

    private static AiTool createFillFormTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");

        final ObjectNode fieldsProp = props.putObject("fields");
        fieldsProp.put("type", "array");
        fieldsProp.put("description", "List of form fields to fill sequentially");
        final ObjectNode itemSchema = fieldsProp.putObject("items");
        itemSchema.put("type", "object");
        final ObjectNode itemProps = itemSchema.putObject("properties");
        itemProps.putObject("selector").put("type", "string").put("description", "Selector of the input or select element (e.g. CSS, role=textbox[name='...'], id=...)");
        itemProps.putObject("value").put("type", "string").put("description", "Value or text to enter into the element");
        itemProps.putObject("clearFirst").put("type", "boolean").put("description", "Whether to clear existing text before typing (default: true)");
        final ArrayNode itemReq = itemSchema.putArray("required");
        itemReq.add("selector");
        itemReq.add("value");

        final ArrayNode req = schema.putArray("required");
        req.add("fields");

        final ToolDefinition def = new ToolDefinition("fill_form", "Fills multiple form fields (inputs, textareas, selects) in a single operation. Use to fill entire forms (e.g. checkout, registration, address) efficiently without multiple sequential turns.", schema);

        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                DomQuiescenceWatcher.installTracker();
                final JsonNode args = call.arguments();
                if (args == null || !args.hasNonNull("fields"))
                {
                    return ToolResult.error(call.callId(), errorNode("Argument 'fields' is required.").toString());
                }

                final List<FormFieldEntry> fieldEntries = new ArrayList<>();
                FillFormAction.parseFieldsJsonNode(args.get("fields"), fieldEntries);

                if (fieldEntries.isEmpty())
                {
                    return ToolResult.error(call.callId(), errorNode("Argument 'fields' must contain at least one field entry.").toString());
                }

                final ArrayNode filledList = MAPPER.createArrayNode();
                for (final FormFieldEntry field : fieldEntries)
                {
                    final SelenideElement el = findElement(field.selector());
                    SelenideElementFinder.scrollIntoViewIfNeeded(el);
                    FillFormAction.fillElement(el, field.value(), field.clearFirst(), field.selector());

                    final ObjectNode entryNode = filledList.addObject();
                    entryNode.put("selector", field.selector());
                    entryNode.put("value", field.value());
                }

                final ObjectNode res = successNode(def.name());
                res.set("fields", filledList);
                res.put("count", filledList.size());
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    private static AiTool createTypeTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string").put("description", "Selector of the input element");
        props.putObject("text").put("type", "string").put("description", "Text to type into the element without clearing existing text (appends text)");
        props.putObject("pressEnter").put("type", "boolean").put("description", "Whether to press Enter key after typing (default: false). MUST remain false unless the test instruction explicitly asks to press Enter, hit Enter, or submit the form.");

        final ArrayNode req = schema.putArray("required");
        req.add("selector");
        req.add("text");

        final ToolDefinition def = new ToolDefinition("type", "Types text into an input or textarea element without clearing existing text (appends text). Use only when intentionally appending to existing content.", schema);
        return createBaseInputTool(def, false);
    }

    private static AiTool createBaseInputTool(final ToolDefinition def, final boolean defaultClearFirst)
    {
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                DomQuiescenceWatcher.installTracker();
                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                final String selector = resolveSelector(call.arguments());
                final String text = call.arguments().path("text").asText();
                final boolean clearFirst = call.arguments().has("clearFirst")
                        ? call.arguments().path("clearFirst").asBoolean(defaultClearFirst)
                        : defaultClearFirst;
                final boolean pressEnter = call.arguments().path("pressEnter").asBoolean(false);

                final ReanchoringBridge.ReanchoredElement reanchoredMarker = resolveMarkerBeforeAction(driver, selector);
                final SelenideElement el = findElement(selector);
                SelenideElementFinder.scrollIntoViewIfNeeded(el);
                DomFeatureVector featureVector = null;
                if (driver != null)
                {
                    try
                    {
                        featureVector = new PageAnalyzer(driver).extractFeatureVector(el);
                    }
                    catch (final Throwable ignored)
                    {
                    }
                }
                final boolean isContentEditable = Boolean.TRUE.equals(Selenide.executeJavaScript(
                    "return !!(arguments[0] && (arguments[0].isContentEditable === true || arguments[0].getAttribute('contenteditable') === 'true' || arguments[0].hasAttribute('contenteditable')));",
                    el));

                if (isContentEditable)
                {
                    el.shouldBe(Condition.visible);
                    Selenide.executeJavaScript(
                        "var el = arguments[0];"
                        + "var clear = arguments[1];"
                        + "el.focus();"
                        + "if (clear) { el.innerHTML = ''; }"
                        + "var range = document.createRange();"
                        + "range.selectNodeContents(el);"
                        + "range.collapse(false);"
                        + "var sel = window.getSelection();"
                        + "sel.removeAllRanges();"
                        + "sel.addRange(range);",
                        el, clearFirst);
                    if (text != null && !text.isEmpty())
                    {
                        el.sendKeys(text);
                    }
                    Selenide.executeJavaScript(
                        "arguments[0].dispatchEvent(new Event('input', { bubbles: true }));",
                        el);
                    if (pressEnter)
                    {
                        el.sendKeys(Keys.ENTER);
                    }
                }
                else
                {
                    el.shouldBe(Condition.visible).shouldBe(Condition.editable);
                    if (SelenideElementFinder.isUntargetedFocusTrapShim(el, selector))
                    {
                        return ToolResult.error(call.callId(), errorNode(
                            "Selector '" + selector + "' only matched a hidden focus-trap shim element "
                            + "(aria-hidden='true', tabindex='-1', <=1px). Inspect the frame DOM and target the real interactive input.").toString());
                    }
                    if (clearFirst)
                    {
                        try
                        {
                            el.val(text);
                        }
                        catch (final Exception e)
                        {
                            el.clear();
                            el.sendKeys(text);
                        }
                    }
                    else
                    {
                        el.sendKeys(text);
                    }
                    if (text != null && !text.isEmpty() && !FillFormAction.verifyAndFallbackInputValue(el, text))
                    {
                        return ToolResult.error(call.callId(), errorNode(
                            "Input element matching '" + selector + "' remained empty after typing. "
                            + "Verify the selector targets the real interactive input rather than a hidden or focus-trap shim.").toString());
                    }
                    if (pressEnter)
                    {
                        el.pressEnter();
                    }
                }

                final ObjectNode res = successNode(def.name());
                res.put("value", text);
                res.put("pressedEnter", pressEnter);
                applyMarkerReanchoringIfPresent(driver, selector, reanchoredMarker, featureVector, res);
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    /**
     * Resolves a key name or string to a Selenium {@link Keys} enum value or literal character sequence,
     * supporting standard W3C DOM key names (e.g. "ArrowDown", "Backspace", "Escape").
     *
     * @param rawKey the raw key string passed by the caller
     * @return the resolved {@link CharSequence}
     */
    public static CharSequence resolveKey(final String rawKey)
    {
        if (rawKey == null || rawKey.isBlank())
        {
            return Keys.ENTER;
        }
        final String trimmed = rawKey.trim();
        final String normalized = trimmed.toUpperCase().replace("-", "_");
        return switch (normalized)
        {
            case "ARROWDOWN", "ARROW_DOWN", "DOWN" -> Keys.ARROW_DOWN;
            case "ARROWUP", "ARROW_UP", "UP" -> Keys.ARROW_UP;
            case "ARROWLEFT", "ARROW_LEFT", "LEFT" -> Keys.ARROW_LEFT;
            case "ARROWRIGHT", "ARROW_RIGHT", "RIGHT" -> Keys.ARROW_RIGHT;
            case "BACKSPACE", "BACK_SPACE" -> Keys.BACK_SPACE;
            case "PAGEUP", "PAGE_UP" -> Keys.PAGE_UP;
            case "PAGEDOWN", "PAGE_DOWN" -> Keys.PAGE_DOWN;
            case "ESC", "ESCAPE" -> Keys.ESCAPE;
            case "ENTER", "RETURN" -> Keys.ENTER;
            case "TAB" -> Keys.TAB;
            case "SPACE", "SPACEBAR" -> Keys.SPACE;
            case "DELETE", "DEL" -> Keys.DELETE;
            case "HOME" -> Keys.HOME;
            case "END" -> Keys.END;
            case "INSERT", "INS" -> Keys.INSERT;
            default -> {
                try
                {
                    yield Keys.valueOf(normalized);
                }
                catch (final IllegalArgumentException e)
                {
                    yield trimmed;
                }
            }
        };
    }

    private static AiTool createPressKeyTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("key").put("type", "string").put("description", "Key to press, e.g. 'Enter', 'Escape', 'Tab', 'Backspace', 'ArrowDown', 'ArrowUp'");
        props.putObject("selector").put("type", "string").put("description", "Optional selector of the element to send the key to");
        schema.putArray("required").add("key");

        final ToolDefinition def = new ToolDefinition("press_key", "Presses a keyboard key on the active element or specified element", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                DomQuiescenceWatcher.installTracker();
                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                final String rawKey = call.arguments().path("key").asText("Enter");
                final String selector = resolveSelector(call.arguments());
                final CharSequence key = resolveKey(rawKey);
                final ReanchoringBridge.ReanchoredElement reanchoredMarker = resolveMarkerBeforeAction(driver, selector);

                if (!selector.isBlank())
                {
                    findElement(selector).sendKeys(key);
                }
                else
                {
                    try
                    {
                        if (driver != null)
                        {
                            driver.switchTo().activeElement().sendKeys(key);
                        }
                        else
                        {
                            Selenide.actions().sendKeys(key).perform();
                        }
                    }
                    catch (final Exception e)
                    {
                        Selenide.actions().sendKeys(key).perform();
                    }
                }
                DomQuiescenceWatcher.waitForDomQuiet();
                final ObjectNode res = successNode("press_key");
                res.put("key", rawKey);
                if (!selector.isBlank())
                {
                    applyMarkerReanchoringIfPresent(driver, selector, reanchoredMarker, null, res);
                }
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    private static AiTool createNavigateTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("url")
                .put("type", "string")
                .put("description", "Target URL to navigate to");
        props.putObject("username")
                .put("type", "string")
                .put("description", "Optional HTTP Basic Auth username ONLY (for browser 401/WWW-Authenticate prompts, NOT for HTML web login forms). Omit unless credentials are explicitly provided.");
        props.putObject("password")
                .put("type", "string")
                .put("description", "Optional HTTP Basic Auth password ONLY (for browser 401/WWW-Authenticate prompts, NOT for HTML web login forms). Omit unless credentials are explicitly provided.");
        schema.putArray("required").add("url");

        final ToolDefinition def = new ToolDefinition(
                "navigate",
                "Navigates the browser to the specified URL. Only when HTTP Basic Auth credentials are explicitly provided for a browser 401 prompt, pass 'username' and 'password' instead of embedding credentials in the URL; omit them for normal navigation and HTML login forms.",
                schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final JsonNode args = call.arguments();
                final String url = resolveUrl(args);
                final String username = args != null && args.hasNonNull("username") ? args.path("username").asText() : null;
                final String password = args != null && args.hasNonNull("password") ? args.path("password").asText() : null;
                final boolean hasUsername = username != null && !username.isBlank();
                final boolean hasPasswordText = password != null && !password.isBlank();

                // Never touch HTTP Basic Auth unless credentials are actually provided
                if (!hasUsername && !hasPasswordText)
                {
                    Selenide.open(url);
                    HoverStateManager.clear();
                    DomQuiescenceWatcher.installTracker();
                    DomQuiescenceWatcher.waitForDomQuiet();
                    final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                    final ObjectNode res = successNode("navigate");
                    res.put("url", driver != null ? getSafeUrl(driver) : url);
                    res.put("title", driver != null ? getSafeTitle(driver) : "");
                    return ToolResult.success(call.callId(), res.toString());
                }

                if (!hasUsername || password == null)
                {
                    return ToolResult.error(
                            call.callId(),
                            errorNode("Both 'username' and 'password' must be provided for HTTP Basic Auth navigation.").toString());
                }

                final BasicAuthHelper.BasicAuthResult authResult;
                try
                {
                    authResult = BasicAuthHelper.openWithBasicAuth(url, username, password);
                }
                catch (final IllegalArgumentException | IllegalStateException e)
                {
                    return ToolResult.error(call.callId(), errorNode(e.getMessage()).toString());
                }

                HoverStateManager.clear();
                DomQuiescenceWatcher.installTracker();
                DomQuiescenceWatcher.waitForDomQuiet();
                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                final ObjectNode res = successNode("navigate");
                res.put("url", driver != null ? getSafeUrl(driver) : authResult.cleanUrl());
                res.put("title", driver != null ? getSafeTitle(driver) : "");
                res.put("basicAuthHost", authResult.targetHost());
                res.put("basicAuthTransport", authResult.transport().name());
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    private static AiTool createSelectTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string").put("description", "Selector of the select dropdown");
        props.putObject("value").put("type", "string").put("description", "Option value attribute to select");
        props.putObject("text").put("type", "string").put("description", "Option visible text to select");
        schema.putArray("required").add("selector");

        final ToolDefinition def = new ToolDefinition("select", "Selects an option from a dropdown element by value or text. (Do not use for checkboxes or radio buttons; use 'check' instead)", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                DomQuiescenceWatcher.installTracker();
                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                final String selector = resolveSelector(call.arguments());
                final ReanchoringBridge.ReanchoredElement reanchoredMarker = resolveMarkerBeforeAction(driver, selector);
                final SelenideElement found = findElement(selector);
                final SelenideElement el;
                if (found.is(Condition.visible))
                {
                    el = found.shouldBe(Condition.enabled);
                }
                else
                {
                    el = found.shouldBe(Condition.exist).shouldBe(Condition.enabled);
                }
                DomFeatureVector featureVector = null;
                if (driver != null)
                {
                    try
                    {
                        featureVector = new PageAnalyzer(driver).extractFeatureVector(el);
                    }
                    catch (final Throwable ignored)
                    {
                    }
                }

                final String inputType = el.getAttribute("type");
                if ("radio".equalsIgnoreCase(inputType) || "checkbox".equalsIgnoreCase(inputType))
                {
                    if (!el.isSelected())
                    {
                        el.click();
                    }
                    final ObjectNode res = successNode("select");
                    res.put("delegatedToCheck", true);
                    applyMarkerReanchoringIfPresent(driver, selector, reanchoredMarker, featureVector, res);
                    return ToolResult.success(call.callId(), res.toString());
                }

                final ObjectNode res = successNode("select");
                if (call.arguments().hasNonNull("value"))
                {
                    final String val = call.arguments().path("value").asText();
                    selectDropdownOption(el, val, true);
                    res.put("value", val);
                }
                else if (call.arguments().hasNonNull("text"))
                {
                    final String txt = call.arguments().path("text").asText();
                    selectDropdownOption(el, txt, false);
                    res.put("text", txt);
                }
                applyMarkerReanchoringIfPresent(driver, selector, reanchoredMarker, featureVector, res);
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    private static void selectDropdownOption(final SelenideElement el, final String target, final boolean preferValue)
    {
        if (target == null)
        {
            return;
        }

        final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
        if (driver instanceof JavascriptExecutor js)
        {
            try
            {
                final String script = """
                    var sel = arguments[0];
                    var target = arguments[1];
                    var preferVal = arguments[2];
                    if (!sel || !sel.options || sel.options.length === 0) return null;
                    var exactValIdx = -1;
                    var exactTextIdx = -1;
                    var containsTextIdx = -1;
                    for (var i = 0; i < sel.options.length; i++) {
                        var opt = sel.options[i];
                        if (opt.value === target && exactValIdx === -1) exactValIdx = i;
                        var txt = (opt.text || opt.innerText || '').trim();
                        if (txt === target && exactTextIdx === -1) exactTextIdx = i;
                        if (txt && txt.indexOf(target) !== -1 && containsTextIdx === -1) containsTextIdx = i;
                    }

                    var chosenIdx = -1;
                    var strategy = null;
                    if (preferVal && exactValIdx !== -1) { chosenIdx = exactValIdx; strategy = 'value'; }
                    else if (exactTextIdx !== -1) { chosenIdx = exactTextIdx; strategy = 'text'; }
                    else if (exactValIdx !== -1) { chosenIdx = exactValIdx; strategy = 'value'; }
                    else if (containsTextIdx !== -1) { chosenIdx = containsTextIdx; strategy = 'containsText'; }

                    if (chosenIdx === -1) return null;

                    var isVisible = false;
                    try {
                        var style = window.getComputedStyle ? window.getComputedStyle(sel) : null;
                        var notHiddenStyle = !style || (style.display !== 'none' && style.visibility !== 'hidden' && style.opacity !== '0');
                        var rect = sel.getBoundingClientRect ? sel.getBoundingClientRect() : null;
                        var isClippedOrTiny = !rect || rect.width <= 1 || rect.height <= 1;
                        var isAriaHidden = sel.getAttribute('aria-hidden') === 'true';
                        var isClipped = style && style.clip && style.clip.indexOf('rect(0') !== -1;
                        isVisible = notHiddenStyle && !isClippedOrTiny && !isAriaHidden && !isClipped;
                    } catch (e) {
                        isVisible = false;
                    }

                    if (!isVisible) {
                        sel.selectedIndex = chosenIdx;
                        sel.options[chosenIdx].selected = true;
                        sel.value = sel.options[chosenIdx].value;
                        try {
                            sel.dispatchEvent(new Event('input', { bubbles: true }));
                            sel.dispatchEvent(new Event('change', { bubbles: true }));
                        } catch (e) {
                            var ev = document.createEvent('HTMLEvents');
                            ev.initEvent('change', true, true);
                            sel.dispatchEvent(ev);
                        }
                        if (window.jQuery) {
                            try { window.jQuery(sel).trigger('change'); } catch(e) {}
                        }
                        return 'domSelected';
                    }

                    return strategy;
                    """;
                final Object matchStrategy = js.executeScript(script, el, target, preferValue);
                if ("domSelected".equals(matchStrategy))
                {
                    return;
                }
                else if ("value".equals(matchStrategy))
                {
                    try
                    {
                        el.selectOptionByValue(target);
                        return;
                    }
                    catch (final Exception e)
                    {
                        applyDomSelectFallback(js, el, target, preferValue);
                        return;
                    }
                }
                else if ("text".equals(matchStrategy))
                {
                    try
                    {
                        el.selectOption(target);
                        return;
                    }
                    catch (final Exception e)
                    {
                        applyDomSelectFallback(js, el, target, preferValue);
                        return;
                    }
                }
                else if ("containsText".equals(matchStrategy))
                {
                    try
                    {
                        el.selectOptionContainingText(target);
                        return;
                    }
                    catch (final Exception e)
                    {
                        applyDomSelectFallback(js, el, target, preferValue);
                        return;
                    }
                }
            }
            catch (final Exception ignored)
            {
            }
        }

        if (preferValue)
        {
            try
            {
                el.selectOptionByValue(target);
            }
            catch (final Exception e)
            {
                if (driver instanceof JavascriptExecutor js)
                {
                    applyDomSelectFallback(js, el, target, true);
                }
                else
                {
                    try
                    {
                        el.selectOptionContainingText(target);
                    }
                    catch (final Exception ex)
                    {
                        el.selectOption(target);
                    }
                }
            }
        }
        else
        {
            try
            {
                el.selectOption(target);
            }
            catch (final Exception e)
            {
                if (driver instanceof JavascriptExecutor js)
                {
                    applyDomSelectFallback(js, el, target, false);
                }
                else
                {
                    try
                    {
                        el.selectOptionContainingText(target);
                    }
                    catch (final Exception ex)
                    {
                        el.selectOptionByValue(target);
                    }
                }
            }
        }
    }

    private static void applyDomSelectFallback(final JavascriptExecutor js, final SelenideElement el, final String target, final boolean preferValue)
    {
        try
        {
            final String fallbackScript = """
                var sel = arguments[0];
                var target = arguments[1];
                var preferVal = arguments[2];
                if (!sel || !sel.options) return;
                var chosenIdx = -1;
                for (var i = 0; i < sel.options.length; i++) {
                    var opt = sel.options[i];
                    if (preferVal && opt.value === target) { chosenIdx = i; break; }
                    var txt = (opt.text || opt.innerText || '').trim();
                    if (txt === target) { chosenIdx = i; break; }
                    if (opt.value === target && chosenIdx === -1) chosenIdx = i;
                    if (txt && txt.indexOf(target) !== -1 && chosenIdx === -1) chosenIdx = i;
                }
                if (chosenIdx !== -1) {
                    sel.selectedIndex = chosenIdx;
                    sel.options[chosenIdx].selected = true;
                    sel.value = sel.options[chosenIdx].value;
                    try {
                        sel.dispatchEvent(new Event('input', { bubbles: true }));
                        sel.dispatchEvent(new Event('change', { bubbles: true }));
                    } catch (e) {
                        var ev = document.createEvent('HTMLEvents');
                        ev.initEvent('change', true, true);
                        sel.dispatchEvent(ev);
                    }
                    if (window.jQuery) {
                        try { window.jQuery(sel).trigger('change'); } catch(e) {}
                    }
                }
                """;
            js.executeScript(fallbackScript, el, target, preferValue);
        }
        catch (final Exception ignored)
        {
        }
    }

    private static AiTool createCheckTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string")
                .put("description", "Selector of the checkbox or radio button element (standard CSS, XPath, or text matching)");
        props.putObject("checked").put("type", "boolean")
                .put("description", "Desired checked state (true to check, false to uncheck). Default: true");
        schema.putArray("required").add("selector");

        final ToolDefinition def = new ToolDefinition(
                "check",
                "Checks or unchecks a checkbox or radio button element, ensuring it reaches the desired state. Idempotent: does nothing if the element is already in the target state.",
                schema);

        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                DomQuiescenceWatcher.installTracker();
                final JsonNode args = call.arguments();
                final String selector = resolveSelector(args);
                final boolean targetChecked = !args.hasNonNull("checked") || args.path("checked").asBoolean(true);

                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                final ReanchoringBridge.ReanchoredElement reanchoredMarker = resolveMarkerBeforeAction(driver, selector);

                final SelenideElement el = findElement(selector).shouldBe(Condition.exist);
                SelenideElementFinder.scrollIntoViewIfNeeded(el);

                if (el.is(Condition.disabled) || !el.is(Condition.enabled))
                {
                    return ToolResult.error(call.callId(),
                            errorNode("Element is disabled and cannot be checked: " + selector).toString());
                }

                DomFeatureVector featureVector = null;
                if (driver != null)
                {
                    try
                    {
                        featureVector = new PageAnalyzer(driver).extractFeatureVector(el);
                    }
                    catch (final Throwable ignored)
                    {
                    }
                }

                final String inputType = el.getAttribute("type");
                if ("radio".equalsIgnoreCase(inputType) && !targetChecked)
                {
                    return ToolResult.error(call.callId(),
                            errorNode("Cannot uncheck an individual radio button in HTML. Select another radio button in the group to change selection.").toString());
                }

                final boolean currentlySelected = el.isSelected();
                if (currentlySelected != targetChecked)
                {
                    try
                    {
                        el.shouldBe(Condition.visible).shouldBe(Condition.interactable).click();
                    }
                    catch (final Exception | AssertionError e)
                    {
                        if (el.is(Condition.disabled) || !el.is(Condition.enabled))
                        {
                            return ToolResult.error(call.callId(),
                                    errorNode("Element is disabled and cannot be checked: " + selector).toString());
                        }

                        try
                        {
                            final SelenideElement parentLabel = el.closest("label");
                            if (parentLabel.exists() && parentLabel.is(Condition.visible) && parentLabel.is(Condition.enabled))
                            {
                                parentLabel.click();
                            }
                            else
                            {
                                Selenide.executeJavaScript("arguments[0].click();", el);
                            }
                        }
                        catch (final Throwable ex)
                        {
                            Selenide.executeJavaScript("arguments[0].click();", el);
                        }
                    }
                }

                if (el.isSelected() != targetChecked)
                {
                    return ToolResult.error(call.callId(),
                            errorNode("Failed to reach desired checked state (" + targetChecked + ") for selector: " + selector).toString());
                }

                final ObjectNode res = successNode("check");
                res.put("target", selector);
                res.put("checked", targetChecked);
                res.put("actionPerformed", currentlySelected != targetChecked);
                if (featureVector != null)
                {
                    res.set("domFeatureVector", MAPPER.valueToTree(featureVector));
                }
                applyMarkerReanchoringIfPresent(driver, selector, reanchoredMarker, featureVector, res);
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    private static AiTool createHoverTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string").put("description", "Selector of the element to hover over");
        props.putObject("text").put("type", "string").put("description", "Visible text of the element to hover over (alternative to selector)");

        final ToolDefinition def = new ToolDefinition("hover", "Hovers the mouse cursor over an element", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final JsonNode args = call.arguments();
                final String selector = resolveSelector(args);
                final String text = args != null && args.hasNonNull("text") ? args.path("text").asText().trim() : "";

                if (selector.isBlank() && text.isBlank())
                {
                    return ToolResult.error(call.callId(), errorNode("Target selector or text must be specified for hover action").toString());
                }

                final String targetDesc = !selector.isBlank() ? selector : text;
                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                final ReanchoringBridge.ReanchoredElement reanchoredMarker = resolveMarkerBeforeAction(driver, selector);

                final SelenideElement el = resolveElementBySelectorAndText(selector, text);

                HoverStateManager.ensureVisibleForInteraction(driver, el);
                el.shouldBe(Condition.visible).hover();
                HoverStateManager.recordHover(driver, el, targetDesc);
                DomFeatureVector featureVector = null;
                if (driver != null)
                {
                    try
                    {
                        featureVector = new PageAnalyzer(driver).extractFeatureVector(el);
                    }
                    catch (final Throwable ignored)
                    {
                    }
                }
                final ObjectNode res = successNode("hover");
                res.put("target", targetDesc);
                if (featureVector != null)
                {
                    res.set("domFeatureVector", MAPPER.valueToTree(featureVector));
                }
                applyMarkerReanchoringIfPresent(driver, selector, reanchoredMarker, featureVector, res);
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    private static AiTool createClearTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string").put("description", "Selector of the input element to clear");
        schema.putArray("required").add("selector");

        final ToolDefinition def = new ToolDefinition("clear", "Clears text in an input or textarea element, or unchecks a checkbox element", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final String selector = resolveSelector(call.arguments());
                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                final ReanchoringBridge.ReanchoredElement reanchoredMarker = resolveMarkerBeforeAction(driver, selector);

                final SelenideElement el = findElement(selector).shouldBe(Condition.visible);
                DomFeatureVector featureVector = null;
                if (driver != null)
                {
                    try
                    {
                        featureVector = new PageAnalyzer(driver).extractFeatureVector(el);
                    }
                    catch (final Throwable ignored)
                    {
                    }
                }
                final String type = el.getAttribute("type");
                final String role = el.getAttribute("role");
                final boolean isCheckbox = "checkbox".equalsIgnoreCase(type) || "checkbox".equalsIgnoreCase(role);

                if (isCheckbox)
                {
                    el.shouldBe(Condition.editable);
                    if (el.isSelected())
                    {
                        el.click();
                    }
                }
                else
                {
                    final boolean isContentEditable = Boolean.TRUE.equals(Selenide.executeJavaScript(
                        "return !!(arguments[0] && (arguments[0].isContentEditable === true || arguments[0].getAttribute('contenteditable') === 'true' || arguments[0].hasAttribute('contenteditable')));",
                        el));
                    if (isContentEditable)
                    {
                        Selenide.executeJavaScript(
                            "var el = arguments[0];"
                            + "el.focus();"
                            + "el.innerHTML = '';"
                            + "var range = document.createRange();"
                            + "range.selectNodeContents(el);"
                            + "range.collapse(false);"
                            + "var sel = window.getSelection();"
                            + "sel.removeAllRanges();"
                            + "sel.addRange(range);"
                            + "el.dispatchEvent(new Event('input', { bubbles: true }));",
                            el);
                    }
                    else
                    {
                        el.clear();
                    }
                }
                final ObjectNode res = successNode("clear");
                res.put("target", selector);
                if (featureVector != null)
                {
                    res.set("domFeatureVector", MAPPER.valueToTree(featureVector));
                }
                applyMarkerReanchoringIfPresent(driver, selector, reanchoredMarker, featureVector, res);
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    private static AiTool createClearCookiesTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ToolDefinition def = new ToolDefinition("clear_cookies", "Clears all browser cookies", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                if (WebDriverRunner.hasWebDriverStarted())
                {
                    WebDriverRunner.getWebDriver().manage().deleteAllCookies();
                }
                return ToolResult.success(call.callId(), successNode("clear_cookies").toString());
            }
        };
    }

    private static AiTool createBackTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ToolDefinition def = new ToolDefinition("back", "Navigates back in browser history", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                Selenide.back();
                HoverStateManager.clear();
                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                final ObjectNode res = successNode("back");
                if (driver != null)
                {
                    res.put("url", getSafeUrl(driver));
                    res.put("title", getSafeTitle(driver));
                }
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    private static AiTool createForwardTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ToolDefinition def = new ToolDefinition("forward", "Navigates forward in browser history", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                Selenide.forward();
                HoverStateManager.clear();
                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                final ObjectNode res = successNode("forward");
                if (driver != null)
                {
                    res.put("url", getSafeUrl(driver));
                    res.put("title", getSafeTitle(driver));
                }
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    private static AiTool createRefreshTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ToolDefinition def = new ToolDefinition("refresh", "Refreshes the current browser page", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                Selenide.refresh();
                HoverStateManager.clear();
                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                final ObjectNode res = successNode("refresh");
                if (driver != null)
                {
                    res.put("url", getSafeUrl(driver));
                    res.put("title", getSafeTitle(driver));
                }
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    private static AiTool createWaitTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("durationMs").put("type", "integer").put("description", "Duration to wait in milliseconds");

        final ToolDefinition def = new ToolDefinition("wait", "Pauses execution for a specified duration", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                long waitMs = 1000;
                final JsonNode args = call.arguments();
                if (args.hasNonNull("durationMs"))
                {
                    waitMs = args.path("durationMs").asLong(1000);
                }
                else if (args.hasNonNull("time"))
                {
                    final String timeStr = args.path("time").asText().trim().toLowerCase();
                    try
                    {
                        if (timeStr.endsWith("ms"))
                        {
                            waitMs = Long.parseLong(timeStr.substring(0, timeStr.length() - 2).trim());
                        }
                        else if (timeStr.endsWith("s"))
                        {
                            waitMs = (long) (Double.parseDouble(timeStr.substring(0, timeStr.length() - 1).trim()) * 1000);
                        }
                        else
                        {
                            waitMs = Long.parseLong(timeStr);
                        }
                    }
                    catch (final Exception ignored)
                    {
                    }
                }
                else if (args.hasNonNull("value"))
                {
                    final String valStr = args.path("value").asText().trim().toLowerCase();
                    try
                    {
                        if (valStr.endsWith("ms"))
                        {
                            waitMs = Long.parseLong(valStr.substring(0, valStr.length() - 2).trim());
                        }
                        else if (valStr.endsWith("s"))
                        {
                            waitMs = (long) (Double.parseDouble(valStr.substring(0, valStr.length() - 1).trim()) * 1000);
                        }
                        else
                        {
                            waitMs = Long.parseLong(valStr);
                        }
                    }
                    catch (final Exception ignored)
                    {
                    }
                }
                Selenide.sleep(waitMs);
                final ObjectNode res = successNode("wait");
                res.put("durationMs", waitMs);
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    /**
     * Unescapes escaped literal characters (such as "\$", "\(", etc.) that LLMs often emit
     * in literal strings.
     *
     * @param text the text to unescape
     * @return unescaped literal string
     */
    public static String unescapeLiteralText(final String text)
    {
        if (text == null || !text.contains("\\"))
        {
            return text;
        }
        return text.replaceAll("\\\\([$()\\[\\]{}.*+?^|\\\\])", "$1");
    }

    /**
     * Cleans up regular expression patterns emitted by LLMs (e.g. leading/trailing slashes,
     * over-escaped characters, etc.).
     *
     * @param regex the raw regex string
     * @return cleaned regex pattern string
     */
    public static String cleanRegexPattern(final String regex)
    {
        if (regex == null)
        {
            return "";
        }
        String pattern = regex.trim();
        if (pattern.startsWith("/") && pattern.endsWith("/") && pattern.length() >= 2)
        {
            pattern = pattern.substring(1, pattern.length() - 1);
        }
        if (pattern.contains("\\\\"))
        {
            pattern = pattern.replace("\\\\", "\\");
        }
        return pattern;
    }

    static boolean isStaleException(final Throwable t)
    {
        if (t == null)
        {
            return false;
        }
        if (t instanceof StaleElementReferenceException)
        {
            return true;
        }
        if (t instanceof ElementNotFound)
        {
            return true;
        }
        if (t.getCause() != null && isStaleException(t.getCause()))
        {
            return true;
        }
        final String msg = t.getMessage();
        if (msg == null)
        {
            return false;
        }
        final String lower = msg.toLowerCase(Locale.ROOT);
        return lower.contains("stale element reference")
                || lower.contains("element not found");
    }

    public static boolean matchesCandidate(final String candidate, final String expectedText, final boolean regex, final boolean exact)
    {
        if (candidate == null)
        {
            return false;
        }
        if (expectedText == null)
        {
            return false;
        }
        if (expectedText.isEmpty())
        {
            return candidate.isBlank();
        }

        if (regex)
        {
            final String cleanPattern = cleanRegexPattern(expectedText);
            if (cleanPattern.isEmpty())
            {
                return candidate.isBlank();
            }

            Pattern pattern;
            try
            {
                pattern = Pattern.compile(cleanPattern, Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            }
            catch (final PatternSyntaxException e)
            {
                pattern = Pattern.compile(Pattern.quote(cleanPattern), Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            }
            return pattern.matcher(candidate).find()
                    || pattern.matcher(candidate.replaceAll("\\s+", " ")).find();
        }

        if (candidate.isBlank())
        {
            return expectedText.isBlank();
        }

        final String unescaped = unescapeLiteralText(expectedText);

        // Tier 1: Direct literal match (preserves raw paths, literals, and unescaped strings)
        if (exact)
        {
            if (candidate.trim().equalsIgnoreCase(unescaped.trim()))
            {
                return true;
            }
        }
        else
        {
            if (unescaped.isEmpty() ? candidate.isBlank() : candidate.toLowerCase(Locale.ROOT).contains(unescaped.toLowerCase(Locale.ROOT)))
            {
                return true;
            }
        }

        // Tier 2: Escape-interpreted match (converts literal \n, \r, \t into actual whitespace characters)
        if (unescaped.contains("\\n") || unescaped.contains("\\r") || unescaped.contains("\\t"))
        {
            final String escapeInterpreted = unescaped.replace("\\n", "\n").replace("\\r", "\r").replace("\\t", "\t");
            if (exact)
            {
                if (candidate.trim().equalsIgnoreCase(escapeInterpreted.trim()))
                {
                    return true;
                }
            }
            else
            {
                if (candidate.toLowerCase(Locale.ROOT).contains(escapeInterpreted.toLowerCase(Locale.ROOT)))
                {
                    return true;
                }
            }
        }

        // Tier 3: Whitespace-collapsed fallback (normalizes multiple whitespace and literal escapes to single space)
        final String collapsedExpected = unescaped.replace("\\n", " ").replace("\\r", " ").replace("\\t", " ").replaceAll("\\s+", " ").trim();
        final String collapsedCandidate = candidate.replaceAll("\\s+", " ").trim();
        if (collapsedExpected.isEmpty())
        {
            return collapsedCandidate.isEmpty();
        }
        if (exact)
        {
            return collapsedCandidate.equalsIgnoreCase(collapsedExpected);
        }
        return collapsedCandidate.toLowerCase(Locale.ROOT).contains(collapsedExpected.toLowerCase(Locale.ROOT));
    }

    static boolean matchesElementText(final SelenideElement el, final String expectedText, final boolean regex, final boolean exact)
    {
        return matchesElementText((WebElement) el, expectedText, regex, exact);
    }

    static boolean matchesElementText(final WebElement el, final String expectedText, final boolean regex, final boolean exact)
    {
        if (el == null)
        {
            return false;
        }

        try
        {
            if (el instanceof SelenideElement se && !se.exists())
            {
                return false;
            }
        }
        catch (final Throwable t)
        {
            if (isStaleException(t))
            {
                throw (t instanceof StaleElementReferenceException sere ? sere : new StaleElementReferenceException(t.getMessage(), t));
            }
            return false;
        }

        if (expectedText == null || expectedText.isEmpty())
        {
            try
            {
                final SelenideElement se = el instanceof SelenideElement s ? s : Selenide.$(el);
                return se.is(Condition.empty);
            }
            catch (final Throwable t)
            {
                if (isStaleException(t))
                {
                    throw (t instanceof StaleElementReferenceException sere ? sere : new StaleElementReferenceException(t.getMessage(), t));
                }
                return false;
            }
        }

        try
        {
            final String tag = el.getTagName();
            final boolean isInputOrTextarea = tag != null && ("input".equalsIgnoreCase(tag) || "textarea".equalsIgnoreCase(tag));

            if (isInputOrTextarea)
            {
                final String val = el instanceof SelenideElement se ? se.getValue() : el.getAttribute("value");
                if (matchesCandidate(val, expectedText, regex, exact))
                {
                    return true;
                }
            }
            else
            {
                final String text = el.getText();
                if (matchesCandidate(text, expectedText, regex, exact))
                {
                    return true;
                }

                final String val = el instanceof SelenideElement se ? se.getValue() : el.getAttribute("value");
                if (matchesCandidate(val, expectedText, regex, exact))
                {
                    return true;
                }
            }

            final String placeholder = el.getAttribute("placeholder");
            if (matchesCandidate(placeholder, expectedText, regex, exact))
            {
                return true;
            }

            final String ariaLabel = el.getAttribute("aria-label");
            if (matchesCandidate(ariaLabel, expectedText, regex, exact))
            {
                return true;
            }

            final String parentText = el.getAttribute("data-parent-text");
            if (matchesCandidate(parentText, expectedText, regex, exact))
            {
                return true;
            }

            final String innerText = el.getAttribute("innerText");
            if (matchesCandidate(innerText, expectedText, regex, exact))
            {
                return true;
            }

            final boolean isRoot = tag == null || "body".equalsIgnoreCase(tag) || "html".equalsIgnoreCase(tag);
            if (!isRoot)
            {
                final String textContent = el.getAttribute("textContent");
                if (matchesCandidate(textContent, expectedText, regex, exact))
                {
                    return true;
                }
            }
        }
        catch (final Throwable t)
        {
            if (isStaleException(t))
            {
                throw (t instanceof StaleElementReferenceException sere ? sere : new StaleElementReferenceException(t.getMessage(), t));
            }
        }

        return false;
    }

    /**
     * Checks whether a matched DOM element is displayed, treating unstubbed mock proxies that throw
     * {@link NullPointerException} on boolean unboxing as visible while treating other failures as hidden.
     *
     * @param el the DOM element to inspect
     * @return {@code true} if the element is displayed or its display state cannot be mocked
     */
    private static boolean isElementDisplayedOrUnknown(final WebElement el)
    {
        return isElementDisplayedOrUnknown(el, false);
    }

    /**
     * Checks whether a matched DOM element is displayed, optionally rethrowing stale-element exceptions
     * so polling loops can trigger fast stale retries instead of sleeping a full poll interval.
     *
     * @param el the DOM element to inspect
     * @param rethrowStale whether stale-element failures should be rethrown
     * @return {@code true} if the element is displayed or its display state cannot be mocked
     */
    private static boolean isElementDisplayedOrUnknown(final WebElement el, final boolean rethrowStale)
    {
        if (el == null)
        {
            return false;
        }
        try
        {
            return el.isDisplayed();
        }
        catch (final NullPointerException ignored)
        {
            // Mock WebElement proxies in unit tests that do not stub isDisplayed() return null for boolean unboxing.
            return true;
        }
        catch (final Exception | AssertionError t)
        {
            if (rethrowStale)
            {
                rethrowIfStale(t);
            }
            return false;
        }
    }

    /**
     * Extracts a whitespace-collapsed, length-bounded preview of an element's {@code textContent} for
     * diagnostics when hidden elements produce blank rendered text.
     *
     * @param el the DOM element to inspect
     * @return trimmed preview string (up to 120 characters), or empty string if unavailable
     */
    private static String extractTrimmedTextContentPreview(final WebElement el)
    {
        if (el == null)
        {
            return "";
        }
        try
        {
            final String textContent = el.getAttribute("textContent");
            if (textContent == null)
            {
                return "";
            }
            final String collapsed = textContent.replaceAll("\\s+", " ").trim();
            return collapsed.length() > 120 ? collapsed.substring(0, 120) + "…" : collapsed;
        }
        catch (final Exception | AssertionError ignored)
        {
            return "";
        }
    }

    private static boolean isNullOrBlank(final String value)
    {
        return value == null || value.isBlank();
    }

    private static void rethrowIfStale(final Throwable t)
    {
        if (isStaleException(t))
        {
            throw (t instanceof StaleElementReferenceException sere ? sere : new StaleElementReferenceException(t.getMessage(), t));
        }
    }

    /**
     * Checks whether an element represents the root document ({@code html}, {@code body}, or unknown tag)
     * so container-widening fallbacks never escalate to page-wide root elements.
     *
     * @param el the DOM element to inspect
     * @return {@code true} if {@code el} is {@code null}, lacks a tag name, or is {@code body}/{@code html}
     */
    private static boolean isDocumentRootTag(final WebElement el)
    {
        if (el == null)
        {
            return true;
        }
        try
        {
            final String tag = el.getTagName();
            return tag == null || "body".equalsIgnoreCase(tag) || "html".equalsIgnoreCase(tag);
        }
        catch (final Throwable t)
        {
            rethrowIfStale(t);
            return true;
        }
    }

    /**
     * Determines whether a matched element that failed direct text matching is eligible for guarded
     * wrapper/parent container text fallback. Hidden elements and non-control elements that carry
     * their own non-blank text or value are excluded to prevent false positives on mismatched values
     * or hidden DOM duplicates.
     *
     * @param el the primary matched element
     * @return {@code true} if guarded container/parent fallback may be evaluated
     */
    private static boolean isEligibleForContainerTextFallback(final WebElement el)
    {
        if (el == null || !isElementDisplayedOrUnknown(el, true))
        {
            return false;
        }
        try
        {
            final String tag = el.getTagName();
            if ("input".equalsIgnoreCase(tag) || "select".equalsIgnoreCase(tag) || "textarea".equalsIgnoreCase(tag))
            {
                return true;
            }
            final String value = el instanceof SelenideElement se ? se.getValue() : el.getAttribute("value");
            return isNullOrBlank(el.getText())
                    && isNullOrBlank(el.getAttribute("innerText"))
                    && isNullOrBlank(el.getAttribute("textContent"))
                    && isNullOrBlank(value);
        }
        catch (final Throwable t)
        {
            rethrowIfStale(t);
            return false;
        }
    }

    /**
     * Finds the nearest ancestor matching any selector in a comma-separated CSS selector list
     * using browser-native {@code Element.closest(...)} starting from {@code el.parentElement}.
     *
     * @param driver active WebDriver instance
     * @param rawPrimary matched element whose ancestors should be searched
     * @param cssSelectorList comma-separated CSS selector list
     * @return matching ancestor {@link WebElement}, or {@code null} if unavailable or unmatched
     */
    private static WebElement findClosestContainerElement(
            final WebDriver driver,
            final WebElement rawPrimary,
            final String cssSelectorList)
    {
        if (!(driver instanceof JavascriptExecutor js) || rawPrimary == null || isNullOrBlank(cssSelectorList))
        {
            return null;
        }
        final WebElement unwrapped = rawPrimary instanceof SelenideElement se ? se.toWebElement() : rawPrimary;
        final Object result = js.executeScript(
                "var el = arguments[0], sel = arguments[1];"
                        + " if (!el || !el.parentElement || typeof el.parentElement.closest !== 'function') { return null; }"
                        + " return el.parentElement.closest(sel);",
                unwrapped,
                cssSelectorList);
        return result instanceof WebElement matchedEl ? matchedEl : null;
    }

    /**
     * Checks whether a candidate ancestor container is visible, non-root, and matches the expected text
     * using rendered text only ({@code getText()} / {@code innerText}). Deliberately avoids {@code textContent}
     * so hidden descendants (e.g. {@code display: none} validation feedback) never cause false positives.
     *
     * @param container ancestor container element
     * @param expectedText expected substring or regex pattern
     * @param regex whether to evaluate {@code expectedText} as a regex
     * @param exact whether to require an exact match
     * @return {@code true} if the visible non-root container's rendered text matches
     */
    private static boolean matchesVisibleNonRootContainerText(
            final WebElement container,
            final String expectedText,
            final boolean regex,
            final boolean exact)
    {
        if (container == null || expectedText == null || expectedText.isEmpty())
        {
            return false;
        }
        if (!isElementDisplayedOrUnknown(container, true) || isDocumentRootTag(container))
        {
            return false;
        }
        try
        {
            if (matchesCandidate(container.getText(), expectedText, regex, exact))
            {
                return true;
            }
            return matchesCandidate(container.getAttribute("innerText"), expectedText, regex, exact);
        }
        catch (final Throwable t)
        {
            rethrowIfStale(t);
            return false;
        }
    }

    static boolean matchesElementOrAssociatedLabel(final SelenideElement el, final String expectedText, final boolean regex, final boolean exact)
    {
        return matchesElementOrAssociatedLabel((WebElement) el, expectedText, regex, exact);
    }

    static boolean matchesElementOrAssociatedLabel(final WebElement el, final String expectedText, final boolean regex, final boolean exact)
    {
        if (el == null)
        {
            return false;
        }

        try
        {
            if (matchesElementText(el, expectedText, regex, exact))
            {
                return true;
            }
            if (expectedText == null || expectedText.isEmpty())
            {
                return false;
            }
            final String id = el.getAttribute("id");
            if (id != null && !id.isBlank())
            {
                final ElementsCollection forLabels = Selenide.$$("label[for='" + id + "']");
                for (final SelenideElement label : forLabels)
                {
                    if (matchesElementText(label, expectedText, regex, exact))
                    {
                        return true;
                    }
                }
            }
            final SelenideElement selenideEl = el instanceof SelenideElement se ? se : Selenide.$(el);
            final SelenideElement parentLabel = selenideEl.closest("label");
            if (parentLabel.exists() && matchesElementText(parentLabel, expectedText, regex, exact))
            {
                return true;
            }
        }
        catch (final Throwable t)
        {
            if (isStaleException(t))
            {
                throw (t instanceof StaleElementReferenceException sere ? sere : new StaleElementReferenceException(t.getMessage(), t));
            }
        }
        return false;
    }

    static boolean isTextPresentOnPage(final String expectedText, final boolean regex, final boolean exact)
    {
        if (expectedText == null || expectedText.isEmpty())
        {
            return false;
        }

        try
        {
            if (matchesElementText($("body"), expectedText, regex, exact))
            {
                return true;
            }
        }
        catch (final Exception | AssertionError ignored)
        {
        }

        try
        {
            final ElementsCollection inputs = Selenide.$$("input, textarea, select").filter(Condition.visible);
            for (final SelenideElement input : inputs)
            {
                if (matchesElementText(input, expectedText, regex, exact))
                {
                    return true;
                }
            }
        }
        catch (final Exception ignored)
        {
        }

        try
        {
            final String title = Selenide.title();
            if (title != null && !title.isBlank())
            {
                if (regex)
                {
                    final String cleanPattern = cleanRegexPattern(expectedText);
                    Pattern pattern;
                    try
                    {
                        pattern = Pattern.compile(cleanPattern, Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
                    }
                    catch (final PatternSyntaxException e)
                    {
                        pattern = Pattern.compile(Pattern.quote(cleanPattern), Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
                    }
                    if (pattern.matcher(title).find())
                    {
                        return true;
                    }
                }
                else
                {
                    final String unescaped = unescapeLiteralText(expectedText);
                    if (exact)
                    {
                        if (title.trim().equalsIgnoreCase(unescaped.trim()))
                        {
                            return true;
                        }
                    }
                    else
                    {
                        if (title.toLowerCase(Locale.ROOT).contains(unescaped.toLowerCase(Locale.ROOT)))
                        {
                            return true;
                        }
                    }
                }
            }
        }
        catch (final Exception ignored)
        {
        }

        return false;
    }

    private static AiTool createAssertTextTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string").put("description", "Optional selector of the element to assert text on. If omitted, verifies presence anywhere on page.");
        props.putObject("expectedText").put("type", "string").put("description", "Expected text content (plain substring) or regex pattern if regex is true");
        props.putObject("exact").put("type", "boolean").put("description", "Whether text match must be exact (default: false)");
        props.putObject("regex").put("type", "boolean").put("description", "Whether expectedText is a regular expression pattern (default: false)");
        props.putObject("negated").put("type", "boolean").put("description", "Whether to assert absence/non-matching of the text (default: false)");

        final ArrayNode req = schema.putArray("required");
        req.add("expectedText");

        final ToolDefinition def = new ToolDefinition("assert_text", "Asserts that an element contains or matches the expected text or pattern", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final String selector = resolveSelector(call.arguments());
                final String rawExpectedText = call.arguments().hasNonNull("expectedText")
                        ? call.arguments().path("expectedText").asText()
                        : call.arguments().path("text").asText();
                final boolean exact = call.arguments().path("exact").asBoolean(false);
                final boolean regex = call.arguments().path("regex").asBoolean(false);
                final boolean negated = call.arguments().path("negated").asBoolean(false)
                        || call.arguments().path("not").asBoolean(false)
                        || call.arguments().path("invert").asBoolean(false);
                final String expectedText = regex ? cleanRegexPattern(rawExpectedText) : unescapeLiteralText(rawExpectedText);

                final boolean isTitle = selector != null && ("title".equalsIgnoreCase(selector.trim())
                        || "head > title".equalsIgnoreCase(selector.trim())
                        || "head title".equalsIgnoreCase(selector.trim()));

                SelenideElement matchedElement = null;

                if (isTitle)
                {
                    if (!WebDriverRunner.hasWebDriverStarted())
                    {
                        throw new AssertionError("No active browser window found to assert page title");
                    }
                    final String pageTitle = WebDriverRunner.getWebDriver().getTitle();
                    final String actualTitle = pageTitle != null ? pageTitle : "";
                    if (regex)
                    {
                        Pattern pattern;
                        try
                        {
                            pattern = Pattern.compile(expectedText, Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
                        }
                        catch (final PatternSyntaxException e)
                        {
                            pattern = Pattern.compile(Pattern.quote(expectedText), Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
                        }
                        final boolean matches = pattern.matcher(actualTitle).find();
                        if (negated ? matches : !matches)
                        {
                            throw new AssertionError("Page title \"" + actualTitle + "\" " + (negated ? "matches" : "does not match") + " regex pattern \"" + expectedText + "\"");
                        }
                    }
                    else if (exact)
                    {
                        final boolean matches = actualTitle.trim().equalsIgnoreCase(expectedText.trim());
                        if (negated ? matches : !matches)
                        {
                            throw new AssertionError("Page title \"" + actualTitle + "\" " + (negated ? "matches" : "does not exactly match") + " \"" + expectedText + "\"");
                        }
                    }
                    else
                    {
                        final boolean matches = actualTitle.toLowerCase(Locale.ROOT).contains(expectedText.toLowerCase(Locale.ROOT));
                        if (negated ? matches : !matches)
                        {
                            throw new AssertionError("Page title \"" + actualTitle + "\" " + (negated ? "contains" : "does not contain") + " expected text \"" + expectedText + "\"");
                        }
                    }
                }
                else if (selector == null || selector.isBlank() || isRootElementSelector(selector))
                {
                    if (expectedText.isBlank())
                    {
                        final ObjectNode err = errorNode("Asserting empty or blank text requires specifying a target 'selector' and cannot be performed against root document containers ('body', 'html') or without a target selector. To verify that a specific field or element is empty, specify its target selector (e.g. selector: '#field' or selector: 'input') or use 'browser_assert_element_state' with state 'empty'.");
                        return ToolResult.error(call.callId(), err.toString());
                    }

                    if (negated)
                    {
                        boolean present = true;
                        final long start = System.currentTimeMillis();
                        final long timeout = Configuration.timeout;
                        while (present && (System.currentTimeMillis() - start) < timeout)
                        {
                            present = isTextPresentOnPage(expectedText, regex, exact);
                            if (present)
                            {
                                Selenide.sleep(100);
                            }
                        }
                        if (present)
                        {
                            throw new AssertionError("Expected text/pattern \"" + expectedText + "\" was still present anywhere on the page within " + timeout + "ms.");
                        }
                    }
                    else
                    {
                        boolean found = false;
                        final long start = System.currentTimeMillis();
                        final long timeout = Configuration.timeout;
                        while (!found && (System.currentTimeMillis() - start) < timeout)
                        {
                            found = isTextPresentOnPage(expectedText, regex, exact);
                            if (!found)
                            {
                                Selenide.sleep(100);
                            }
                        }
                        if (!found)
                        {
                            throw new AssertionError("Expected text/pattern \"" + expectedText + "\" was not found anywhere on the page within " + timeout + "ms.");
                        }
                    }
                }
                else
                {
                    final boolean isEmptyCheck = expectedText.isEmpty() && !regex;
                    boolean matched = false;
                    boolean elementExists = false;
                    boolean keepPolling = true;
                    final long start = System.currentTimeMillis();
                    final long timeout = Configuration.timeout;

                    while (keepPolling && (System.currentTimeMillis() - start) < timeout)
                    {
                        matched = false;
                        elementExists = false;
                        try
                        {
                            final WebDriver driver = WebDriverRunner.getWebDriver();
                            final By by = safeResolveLocator(selector);
                            final List<WebElement> elements = driver.findElements(by);
                            final SelenideElement singleEl = resolveLazyElement(selector);
                            elementExists = !elements.isEmpty() || (singleEl != null && singleEl.exists());

                            if (elementExists)
                            {
                                if (isEmptyCheck)
                                {
                                    if (!elements.isEmpty())
                                    {
                                        for (final WebElement el : elements)
                                        {
                                            final SelenideElement se = Selenide.$(el);
                                            if (se.is(Condition.empty))
                                            {
                                                matched = true;
                                                matchedElement = se;
                                                break;
                                            }
                                        }
                                    }
                                    else if (singleEl != null && singleEl.exists() && singleEl.is(Condition.empty))
                                    {
                                        matched = true;
                                        matchedElement = singleEl;
                                    }
                                }
                                else
                                {
                                    if (!elements.isEmpty())
                                    {
                                        for (final WebElement el : elements)
                                        {
                                            if (matchesElementOrAssociatedLabel(el, expectedText, regex, exact))
                                            {
                                                matched = true;
                                                matchedElement = Selenide.$(el);
                                                break;
                                            }
                                        }
                                    }
                                    else if (singleEl != null && singleEl.exists() && matchesElementOrAssociatedLabel(singleEl, expectedText, regex, exact))
                                    {
                                        matched = true;
                                        matchedElement = singleEl;
                                    }

                                    if (!matched && !negated && !exact)
                                    {
                                        final WebElement rawPrimary = !elements.isEmpty()
                                                ? elements.get(0)
                                                : (singleEl != null && singleEl.exists() ? singleEl : null);
                                        if (rawPrimary != null && isEligibleForContainerTextFallback(rawPrimary))
                                        {
                                            try
                                            {
                                                final WebElement containerEl = findClosestContainerElement(
                                                        driver, rawPrimary, ASSERT_TEXT_FIELD_WRAPPER_SELECTORS);
                                                if (matchesVisibleNonRootContainerText(containerEl, expectedText, regex, exact))
                                                {
                                                    matched = true;
                                                    matchedElement = Selenide.$(containerEl);
                                                }
                                            }
                                            catch (final Exception | AssertionError closestError)
                                            {
                                                rethrowIfStale(closestError);
                                            }

                                            if (!matched)
                                            {
                                                try
                                                {
                                                    final SelenideElement primarySelenide = rawPrimary instanceof SelenideElement se
                                                            ? se
                                                            : Selenide.$(rawPrimary);
                                                    final SelenideElement parentEl = primarySelenide.parent();
                                                    if (parentEl.exists() && matchesVisibleNonRootContainerText(parentEl, expectedText, regex, exact))
                                                    {
                                                        matched = true;
                                                        matchedElement = parentEl;
                                                    }
                                                }
                                                catch (final Exception | AssertionError parentError)
                                                {
                                                    rethrowIfStale(parentError);
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        catch (final Exception | AssertionError t)
                        {
                            if (isStaleException(t))
                            {
                                Selenide.sleep(25);
                                continue;
                            }
                        }

                        keepPolling = negated ? (!elementExists || matched) : !matched;
                        if (keepPolling)
                        {
                            Selenide.sleep(100);
                        }
                    }

                    if (negated)
                    {
                        if (!elementExists)
                        {
                            final ObjectNode err = errorNode("Target element not found in DOM for selector '" + selector + "' within " + timeout + "ms. No element exists matching this selector. Use 'query_dom' to inspect the page structure or verify the selector.");
                            return ToolResult.error(call.callId(), err.toString());
                        }

                        if (matched)
                        {
                            throw new AssertionError("Expected text/pattern \"" + expectedText + "\" was found on selector \"" + selector + "\" within " + timeout + "ms, but expected not to match.");
                        }
                    }
                    else if (!matched)
                    {
                        final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                        if (driver == null)
                        {
                            throw new AssertionError("No active browser window found to assert text on selector \"" + selector + "\"");
                        }

                        if (!elementExists)
                        {
                            final ObjectNode err = errorNode("Target element not found in DOM for selector '" + selector + "' within " + timeout + "ms. No element exists matching this selector. Use 'query_dom' to inspect the page structure or verify the selector.");
                            return ToolResult.error(call.callId(), err.toString());
                        }

                        int matchedCount = 0;
                        boolean anyVisible = false;
                        WebElement firstMatchedEl = null;
                        String actualPreview = "";
                        try
                        {
                            List<WebElement> elements = Collections.emptyList();
                            try
                            {
                                final By by = safeResolveLocator(selector);
                                elements = driver.findElements(by);
                            }
                            catch (final Exception ignored)
                            {
                            }

                            final SelenideElement singleEl = resolveLazyElement(selector);
                            if (!elements.isEmpty())
                            {
                                matchedCount = elements.size();
                                firstMatchedEl = elements.get(0);
                                WebElement previewEl = firstMatchedEl;
                                for (final WebElement el : elements)
                                {
                                    if (isElementDisplayedOrUnknown(el))
                                    {
                                        anyVisible = true;
                                        previewEl = el;
                                        break;
                                    }
                                }
                                final String text = previewEl.getText();
                                final String val = (text != null && !text.isBlank()) ? text : previewEl.getAttribute("value");
                                if (val != null)
                                {
                                    final String trimmed = val.length() > 120 ? val.substring(0, 120) + "…" : val;
                                    actualPreview = " (Actual element text: \"" + trimmed + "\")";
                                }
                            }
                            else if (singleEl != null && singleEl.exists())
                            {
                                matchedCount = 1;
                                firstMatchedEl = singleEl;
                                anyVisible = isElementDisplayedOrUnknown(singleEl);
                                final String text = singleEl.getText();
                                final String val = (text != null && !text.isBlank()) ? text : singleEl.getValue();
                                if (val != null)
                                {
                                    final String trimmed = val.length() > 120 ? val.substring(0, 120) + "…" : val;
                                    actualPreview = " (Actual element text: \"" + trimmed + "\")";
                                }
                            }
                        }
                        catch (final Exception ignored)
                        {
                        }
                        if (!isEmptyCheck && matchedCount > 0 && !anyVisible)
                        {
                            final String hiddenTextPreview = extractTrimmedTextContentPreview(firstMatchedEl);
                            final String hiddenDetail = hiddenTextPreview.isEmpty()
                                    ? ""
                                    : " (hidden textContent: \"" + hiddenTextPreview + "\")";
                            final ObjectNode err = errorNode("Selector '" + selector + "' matched " + matchedCount
                                    + " element(s), but all matched element(s) are currently hidden (displayed=false)" + hiddenDetail
                                    + " within " + timeout + "ms. If a hidden duplicate (e.g., closed dropdown, drawer, or modal) precedes the visible target in DOM order, "
                                    + "scope the selector with ':visible' or a visible parent container before chaining '>> nth=N'. "
                                    + "If the expected content is genuinely missing or hidden on the page, verify with 'query_dom' or fail the step.");
                            return ToolResult.error(call.callId(), err.toString());
                        }
                        throw new AssertionError("Expected text/pattern \"" + expectedText + "\" was not found on selector \"" + selector + "\" within " + timeout + "ms." + actualPreview);
                    }
                }

                final String targetDesc = (selector == null || selector.isBlank()) ? "page" : selector;
                final ObjectNode res = successNode("assert_text");
                res.put("target", targetDesc);
                res.put("expected", expectedText);
                res.put("regex", regex);
                res.put("negated", negated);
                res.put("matched", true);
                if (matchedElement != null && WebDriverRunner.hasWebDriverStarted())
                {
                    try
                    {
                        final DomFeatureVector featureVector = new PageAnalyzer(WebDriverRunner.getWebDriver()).extractFeatureVector(matchedElement);
                        if (featureVector != null)
                        {
                            res.set("domFeatureVector", MAPPER.valueToTree(featureVector));
                        }
                    }
                    catch (final Exception ignored)
                    {
                    }
                }
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    private static AiTool createAssertCountTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string").put("description", "CSS or XPath selector targeting the elements to count");
        props.putObject("count").put("type", "integer").put("description", "Expected count of matching elements (required unless 'compareToVariable' is provided)");
        props.putObject("compareToVariable").put("type", "string").put(
                "description",
                "Name of a session variable holding an integer count to compare against (e.g. 'storedPreviousCount' or '${storedPreviousCount}'). "
                        + "Resolved dynamically at runtime; takes precedence over 'count' when provided.");
        final ArrayNode operatorEnum = props.putObject("operator")
                .put("type", "string")
                .put("description", "Comparison operator ('EXACT', 'MIN' (>=), 'MAX' (<=), 'GT' (>), 'LT' (<), 'NOT_EQUALS' (!=), default: 'EXACT')")
                .putArray("enum");
        operatorEnum.add("EXACT");
        operatorEnum.add("MIN");
        operatorEnum.add("MAX");
        operatorEnum.add("GT");
        operatorEnum.add("LT");
        operatorEnum.add("NOT_EQUALS");
        props.putObject("visibleOnly").put("type", "boolean").put("description", "Whether to count only visible elements (default: true)");
        props.putObject("negated").put("type", "boolean").put("description", "Whether to assert that count does not equal the expected value (default: false)");

        final ArrayNode req = schema.putArray("required");
        req.add("selector");

        final ToolDefinition def = new ToolDefinition(
                "assert_count",
                "Asserts that the count of elements matching a selector satisfies expected criteria "
                        + "(EXACT, MIN (>=), MAX (<=), GT (>), LT (<), or NOT_EQUALS (!=)), "
                        + "against either a static 'count' or a dynamic session variable via 'compareToVariable'",
                schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final String selector = resolveSelector(call.arguments());
                if (selector == null || selector.isBlank())
                {
                    return ToolResult.error(call.callId(), errorNode("A valid 'selector' is required for assert_count").toString());
                }

                final JsonNode args = call.arguments();
                final boolean hasCompareToVariable = args.hasNonNull("compareToVariable")
                        && !args.path("compareToVariable").asText().isBlank();
                final boolean hasCount = args.hasNonNull("count");
                final boolean hasExpected = hasCount || args.hasNonNull("expectedCount");
                final boolean hasMin = args.hasNonNull("minCount");
                final boolean hasMax = args.hasNonNull("maxCount");

                if (!hasCompareToVariable && !hasExpected && !hasMin && !hasMax)
                {
                    return ToolResult.error(
                            call.callId(),
                            errorNode("A count constraint ('count', 'compareToVariable', 'expectedCount', 'minCount', or 'maxCount') must be specified for assert_count.").toString());
                }

                final String rawOperator = args.hasNonNull("operator") ? args.path("operator").asText("") : "";
                final String operator = normalizeCountOperator(rawOperator);
                if (operator == null)
                {
                    return ToolResult.error(
                            call.callId(),
                            errorNode("Unsupported operator '" + rawOperator + "' for assert_count. Supported operators: EXACT, MIN, MAX, GT, LT, NOT_EQUALS.").toString());
                }

                final Integer primaryTargetCount;
                final String compareVarName;
                if (hasCompareToVariable)
                {
                    compareVarName = extractVariableName(args.path("compareToVariable").asText());
                    if (compareVarName.isEmpty())
                    {
                        return ToolResult.error(
                                call.callId(),
                                errorNode("'compareToVariable' must specify a non-empty variable name for assert_count.").toString());
                    }
                    final SessionData sessionData = resolveSessionData(context);
                    if (sessionData == null)
                    {
                        return ToolResult.error(
                                call.callId(),
                                errorNode("No active ExecutionContext or SessionData found to resolve compareToVariable '" + compareVarName + "'.").toString());
                    }
                    final SessionData.DataEntry entry = sessionData.getEntry(compareVarName);
                    final Object resolvedVal = sessionData.get(compareVarName);
                    if (resolvedVal == null)
                    {
                        return ToolResult.error(
                                call.callId(),
                                errorNode("Session variable '" + compareVarName + "' referenced by 'compareToVariable' was not found in SessionData.").toString());
                    }
                    primaryTargetCount = parseSessionCountValue(resolvedVal);
                    if (primaryTargetCount == null)
                    {
                        final boolean isSensitive = entry != null && entry.sensitive();
                        final String safeVal = isSensitive ? "[REDACTED]" : String.valueOf(resolvedVal);
                        return ToolResult.error(
                                call.callId(),
                                errorNode("Session variable '" + compareVarName + "' has non-integer value '" + safeVal
                                        + "' and cannot be used with 'compareToVariable' in assert_count.").toString());
                    }
                }
                else if (hasCount)
                {
                    compareVarName = null;
                    primaryTargetCount = parseStrictIntegerNode(args.path("count"));
                    if (primaryTargetCount == null)
                    {
                        return ToolResult.error(
                                call.callId(),
                                errorNode("Invalid integer value for 'count' in assert_count: '" + args.path("count").asText() + "'.").toString());
                    }
                }
                else if (hasExpected)
                {
                    compareVarName = null;
                    primaryTargetCount = parseStrictIntegerNode(args.path("expectedCount"));
                    if (primaryTargetCount == null)
                    {
                        return ToolResult.error(
                                call.callId(),
                                errorNode("Invalid integer value for 'expectedCount' in assert_count: '" + args.path("expectedCount").asText() + "'.").toString());
                    }
                }
                else
                {
                    compareVarName = null;
                    primaryTargetCount = null;
                }

                final Integer parsedMin = hasMin ? parseStrictIntegerNode(args.path("minCount")) : null;
                if (!hasCompareToVariable && !hasCount && hasMin && parsedMin == null)
                {
                    return ToolResult.error(
                            call.callId(),
                            errorNode("Invalid integer value for 'minCount' in assert_count: '" + args.path("minCount").asText() + "'.").toString());
                }
                final Integer parsedMax = hasMax ? parseStrictIntegerNode(args.path("maxCount")) : null;
                if (!hasCompareToVariable && !hasCount && hasMax && parsedMax == null)
                {
                    return ToolResult.error(
                            call.callId(),
                            errorNode("Invalid integer value for 'maxCount' in assert_count: '" + args.path("maxCount").asText() + "'.").toString());
                }
                final Integer minCountVal = (!hasCompareToVariable && !hasCount) ? parsedMin : null;
                final Integer maxCountVal = (!hasCompareToVariable && !hasCount) ? parsedMax : null;

                if (!WebDriverRunner.hasWebDriverStarted())
                {
                    throw new AssertionError("No active browser window found to assert element count for '" + selector + "'");
                }

                final boolean visibleOnly = !args.has("visibleOnly") || args.path("visibleOnly").asBoolean(true);
                final boolean negated = args.path("negated").asBoolean(false)
                        || args.path("not").asBoolean(false);
                final boolean isNotEquals = "NOT_EQUALS".equals(operator) || negated;

                final long timeoutMs = Math.max(0L, Configuration.timeout);
                final long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);

                CountSnapshot lastSnapshot = null;
                String lastFailureMessage = null;
                Exception lastEvaluationException = null;

                while (true)
                {
                    long sleepIntervalMs = ASSERT_COUNT_POLL_INTERVAL_MS;
                    try
                    {
                        final CountSnapshot snapshot = evaluateElementCount(selector, visibleOnly);
                        lastSnapshot = snapshot;
                        lastEvaluationException = null;

                        final String failureMessage = evaluateCountFailure(
                                selector,
                                primaryTargetCount,
                                compareVarName,
                                minCountVal,
                                maxCountVal,
                                operator,
                                isNotEquals,
                                snapshot.actualCount(),
                                snapshot.totalElements(),
                                timeoutMs);
                        if (failureMessage == null)
                        {
                            lastFailureMessage = null;
                            break;
                        }
                        lastFailureMessage = failureMessage;
                    }
                    catch (final Exception e)
                    {
                        lastEvaluationException = e;
                        if (isFatalSessionException(e) || isInvalidSelectorException(e))
                        {
                            lastFailureMessage = null;
                            break;
                        }
                        if (isStaleException(e))
                        {
                            LOGGER.debug("Transient stale element while counting '{}': {}. Retrying.", selector, e.getMessage());
                            sleepIntervalMs = ASSERT_COUNT_STALE_RETRY_MS;
                        }
                        else
                        {
                            LOGGER.debug("Transient failure retrieving element count for '{}': {}", selector, e.getMessage());
                        }
                    }

                    final long remainingNanos = deadlineNanos - System.nanoTime();
                    if (remainingNanos <= 0L)
                    {
                        break;
                    }
                    final long remainingMs = Math.max(1L, TimeUnit.NANOSECONDS.toMillis(remainingNanos));
                    Selenide.sleep(Math.min(sleepIntervalMs, remainingMs));
                }

                if (lastFailureMessage != null)
                {
                    if (lastEvaluationException != null)
                    {
                        LOGGER.warn("Failed retrieving element collection for selector '{}': {}", selector, lastEvaluationException.getMessage());
                    }
                    throw new AssertionError(lastFailureMessage);
                }
                if (lastSnapshot == null || lastEvaluationException != null)
                {
                    if (lastEvaluationException != null)
                    {
                        LOGGER.warn("Failed retrieving element collection for selector '{}': {}", selector, lastEvaluationException.getMessage());
                    }
                    throw new AssertionError(
                            String.format(
                                    "Element count assertion failed for '%s': unable to evaluate element count within %dms (%s)",
                                    selector,
                                    timeoutMs,
                                    lastEvaluationException != null ? lastEvaluationException.getMessage() : "unknown error"),
                            lastEvaluationException);
                }

                final ObjectNode res = successNode("assert_count");
                res.put("target", selector);
                res.put("actualCount", lastSnapshot.actualCount());
                res.put("totalInDom", lastSnapshot.totalElements());
                res.put("visibleOnly", visibleOnly);
                res.put("operator", operator);
                res.put("negated", negated);
                if (compareVarName != null)
                {
                    res.put("compareToVariable", compareVarName);
                    res.put("resolvedBaselineCount", primaryTargetCount);
                }
                if (primaryTargetCount != null)
                {
                    res.put("expectedCount", primaryTargetCount);
                }
                if (parsedMin != null)
                {
                    res.put("minCount", parsedMin);
                }
                if (parsedMax != null)
                {
                    res.put("maxCount", parsedMax);
                }
                res.put("matched", true);
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    /**
     * Evaluates matching element counts for {@code assert_count} using a single {@code findElements} snapshot
     * and batch JavaScript visibility check when available, re-throwing stale-element errors so callers retry
     * rather than treating transient DOM mutations as zero elements.
     *
     * @param selector    the resolved selector string
     * @param visibleOnly whether to count only visible elements
     * @return the element count snapshot
     */
    private static CountSnapshot evaluateElementCount(final String selector, final boolean visibleOnly)
    {
        if (!WebDriverRunner.hasWebDriverStarted())
        {
            throw new AssertionError("No active browser window found to assert element count for '" + selector + "'");
        }

        final WebDriver driver = WebDriverRunner.getWebDriver();
        final By by = safeResolveLocator(selector);
        final List<WebElement> foundElements = driver.findElements(by);
        final List<WebElement> elements = foundElements != null ? foundElements : Collections.emptyList();
        final int totalElements = elements.size();
        if (!visibleOnly || totalElements == 0)
        {
            return new CountSnapshot(totalElements, totalElements);
        }

        if (driver instanceof JavascriptExecutor js)
        {
            try
            {
                final List<WebElement> webElements = new ArrayList<>(elements);
                final Object result = js.executeScript(COUNT_VISIBLE_ELEMENTS_SCRIPT, webElements);
                if (result instanceof Number num)
                {
                    return new CountSnapshot(num.intValue(), totalElements);
                }
            }
            catch (final Exception e)
            {
                if (isStaleException(e) || isFatalSessionException(e))
                {
                    throw e;
                }
                LOGGER.debug("Batch visibility count script failed: {}. Falling back to sequential check.", e.getMessage());
            }
        }

        int visibleCount = 0;
        for (final WebElement el : elements)
        {
            try
            {
                if (el.isDisplayed())
                {
                    visibleCount++;
                }
            }
            catch (final Exception e)
            {
                if (isStaleException(e) || isFatalSessionException(e))
                {
                    throw e;
                }
            }
        }
        return new CountSnapshot(visibleCount, totalElements);
    }

    /**
     * Checks whether the given throwable (or any cause in its chain) represents a closed browser window or terminated
     * WebDriver session that cannot recover via polling.
     *
     * @param t throwable to inspect
     * @return {@code true} if the throwable indicates a closed window or dead session
     */
    private static boolean isFatalSessionException(final Throwable t)
    {
        Throwable current = t;
        int depth = 0;
        while (current != null && depth++ < 16)
        {
            if (current instanceof NoSuchWindowException || current instanceof NoSuchSessionException)
            {
                return true;
            }
            final Throwable cause = current.getCause();
            if (cause == current)
            {
                break;
            }
            current = cause;
        }
        return false;
    }

    /**
     * Checks whether the given throwable (or any cause in its chain) represents a malformed selector syntax error
     * that will never succeed on retry.
     *
     * @param t throwable to inspect
     * @return {@code true} if the throwable indicates an invalid selector
     */
    private static boolean isInvalidSelectorException(final Throwable t)
    {
        Throwable current = t;
        int depth = 0;
        while (current != null && depth++ < 16)
        {
            if (current instanceof InvalidSelectorException)
            {
                return true;
            }
            final Throwable cause = current.getCause();
            if (cause == current)
            {
                break;
            }
            current = cause;
        }
        return false;
    }

    /**
     * Resolves {@link SessionData} from the active {@link ExecutionContext} or fallback variables on {@link ToolContext}.
     *
     * @param context optional tool context carrying execution context, session data, or session references
     * @return the resolved {@link SessionData}, or {@code null} if unavailable
     */
    private static SessionData resolveSessionData(final ToolContext context)
    {
        final ExecutionContext activeCtx = ExecutionContext.getActiveContext();
        if (activeCtx != null && activeCtx.getSessionData() != null)
        {
            return activeCtx.getSessionData();
        }
        if (context != null)
        {
            final ExecutionContext ctxFromTool = context.getVariable("neodymium.executionContext", ExecutionContext.class).orElse(null);
            if (ctxFromTool != null && ctxFromTool.getSessionData() != null)
            {
                return ctxFromTool.getSessionData();
            }
            final SessionData directSessionData = context.getVariable("neodymium.sessionData", SessionData.class).orElse(null);
            if (directSessionData != null)
            {
                return directSessionData;
            }
            final AiSession session = context.getVariable("neodymium.session", AiSession.class).orElse(null);
            if (session != null && session.getSessionData() != null)
            {
                return session.getSessionData();
            }
        }
        return null;
    }

    /**
     * Normalizes raw {@code assert_count} operator strings and common symbolic or textual aliases
     * into canonical operator tokens ({@code EXACT}, {@code MIN}, {@code MAX}, {@code GT}, {@code LT}, {@code NOT_EQUALS}).
     *
     * @param rawOperator raw operator value from tool arguments (may be null or blank)
     * @return canonical operator string, or {@code null} if the operator is unrecognized
     */
    private static String normalizeCountOperator(final String rawOperator)
    {
        if (rawOperator == null || rawOperator.isBlank())
        {
            return "EXACT";
        }
        final String normalized = rawOperator.trim().toUpperCase(Locale.ROOT);
        return switch (normalized)
        {
            case "EXACT", "EQUALS", "EQUAL", "EQ", "==", "=" -> "EXACT";
            case "MIN", ">=", "GTE", "AT_LEAST", "GREATER_THAN_OR_EQUAL" -> "MIN";
            case "MAX", "<=", "LTE", "AT_MOST", "LESS_THAN_OR_EQUAL" -> "MAX";
            case "GT", ">", "GREATER_THAN", "MORE_THAN" -> "GT";
            case "LT", "<", "LESS_THAN", "FEWER_THAN" -> "LT";
            case "NOT_EQUALS", "NOT_EQUAL", "NEQ", "!=", "NOT" -> "NOT_EQUALS";
            default -> null;
        };
    }

    /**
     * Extracts a bare variable name from either raw names ({@code storedPreviousCount}) or
     * placeholder syntax ({@code ${storedPreviousCount}} / {@code $storedPreviousCount}).
     *
     * @param rawRef raw variable reference string
     * @return trimmed variable name, or empty string if null
     */
    private static String extractVariableName(final String rawRef)
    {
        if (rawRef == null)
        {
            return "";
        }
        final String trimmed = rawRef.trim();
        if (trimmed.startsWith("${") && trimmed.endsWith("}") && trimmed.length() >= 3)
        {
            return trimmed.substring(2, trimmed.length() - 1).trim();
        }
        if (trimmed.startsWith("$") && !trimmed.startsWith("${") && trimmed.length() > 1)
        {
            return trimmed.substring(1).trim();
        }
        return trimmed;
    }

    /**
     * Strictly parses an integer from a JSON argument node without coercing invalid values to zero.
     *
     * @param node JSON argument node
     * @return parsed {@link Integer}, or {@code null} if missing, non-integral, or unparseable
     */
    private static Integer parseStrictIntegerNode(final JsonNode node)
    {
        if (node == null || node.isNull() || node.isMissingNode())
        {
            return null;
        }
        if (node.isIntegralNumber() && node.canConvertToInt())
        {
            return node.intValue();
        }
        if (node.isTextual())
        {
            final String text = node.asText().trim();
            if (text.isEmpty())
            {
                return null;
            }
            try
            {
                return Integer.parseInt(text);
            }
            catch (final NumberFormatException e)
            {
                return null;
            }
        }
        return null;
    }

    /**
     * Parses a session variable value into an integer baseline count.
     *
     * @param rawVal raw object retrieved from {@link SessionData}
     * @return parsed {@link Integer}, or {@code null} if null or non-integer
     */
    private static Integer parseSessionCountValue(final Object rawVal)
    {
        if (rawVal == null)
        {
            return null;
        }
        if (rawVal instanceof final Integer i)
        {
            return i;
        }
        if (rawVal instanceof final Long l)
        {
            return (l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE) ? l.intValue() : null;
        }
        if (rawVal instanceof final Short s)
        {
            return s.intValue();
        }
        if (rawVal instanceof final Byte b)
        {
            return b.intValue();
        }
        final String text = String.valueOf(rawVal).trim();
        if (text.isEmpty())
        {
            return null;
        }
        try
        {
            return Integer.parseInt(text);
        }
        catch (final NumberFormatException e)
        {
            return null;
        }
    }

    /**
     * Evaluates {@code assert_count} constraints against a counted snapshot and returns a diagnostic failure
     * message if any constraint fails, or {@code null} when satisfied.
     *
     * @param selector           target selector
     * @param primaryTargetCount resolved integer count target (from {@code compareToVariable}, {@code count}, or {@code expectedCount}), or {@code null}
     * @param compareVarName     variable name if {@code compareToVariable} was used, or {@code null}
     * @param minCountVal        legacy {@code minCount} constraint when no primary count/variable applies, or {@code null}
     * @param maxCountVal        legacy {@code maxCount} constraint when no primary count/variable applies, or {@code null}
     * @param operator           normalized comparison operator
     * @param isNotEquals        whether negated / not-equals comparison applies
     * @param actualCount        effective observed element count
     * @param totalElements      total matched elements in DOM
     * @param timeoutMs          configured polling timeout in milliseconds
     * @return failure message string, or {@code null} if the assertion holds
     */
    private static String evaluateCountFailure(
            final String selector,
            final Integer primaryTargetCount,
            final String compareVarName,
            final Integer minCountVal,
            final Integer maxCountVal,
            final String operator,
            final boolean isNotEquals,
            final int actualCount,
            final int totalElements,
            final long timeoutMs)
    {
        final String varSuffix = compareVarName != null ? " (from variable '" + compareVarName + "')" : "";
        if (isNotEquals)
        {
            final int targetCount = primaryTargetCount != null ? primaryTargetCount : 0;
            if (actualCount == targetCount)
            {
                return formatCountFailure(selector, "count to not equal " + targetCount + varSuffix, actualCount, totalElements, timeoutMs);
            }
        }
        else if (primaryTargetCount != null)
        {
            switch (operator)
            {
                case "GT" ->
                {
                    if (actualCount <= primaryTargetCount)
                    {
                        return formatCountFailure(selector, "more than " + primaryTargetCount + " elements" + varSuffix, actualCount, totalElements, timeoutMs);
                    }
                }
                case "LT" ->
                {
                    if (actualCount >= primaryTargetCount)
                    {
                        return formatCountFailure(selector, "fewer than " + primaryTargetCount + " elements" + varSuffix, actualCount, totalElements, timeoutMs);
                    }
                }
                case "MIN" ->
                {
                    if (actualCount < primaryTargetCount)
                    {
                        return formatCountFailure(selector, "at least " + primaryTargetCount + " elements" + varSuffix, actualCount, totalElements, timeoutMs);
                    }
                }
                case "MAX" ->
                {
                    if (actualCount > primaryTargetCount)
                    {
                        return formatCountFailure(selector, "at most " + primaryTargetCount + " elements" + varSuffix, actualCount, totalElements, timeoutMs);
                    }
                }
                default ->
                {
                    if (actualCount != primaryTargetCount)
                    {
                        return formatCountFailure(selector, "exactly " + primaryTargetCount + " elements" + varSuffix, actualCount, totalElements, timeoutMs);
                    }
                }
            }
        }

        if (minCountVal != null && actualCount < minCountVal)
        {
            return formatCountFailure(selector, "at least " + minCountVal + " elements", actualCount, totalElements, timeoutMs);
        }
        if (maxCountVal != null && actualCount > maxCountVal)
        {
            return formatCountFailure(selector, "at most " + maxCountVal + " elements", actualCount, totalElements, timeoutMs);
        }
        return null;
    }

    private static String formatCountFailure(
            final String selector,
            final String expectedClause,
            final int actualCount,
            final int totalElements,
            final long timeoutMs)
    {
        return String.format(
                "Element count assertion failed for '%s': expected %s, but found %d (visible: %d, total in DOM: %d) within %dms",
                selector, expectedClause, actualCount, actualCount, totalElements, timeoutMs);
    }

    /**
     * Sanitizes selector strings that may contain trailing hallucinated parameter keys or labels
     * from LLMs (e.g. "button, text:", "div.card, text=...", or trailing commas).
     *
     * @param selector the raw selector string
     * @return the cleaned selector string
     */
    static String cleanSelector(final String selector)
    {
        if (selector == null || selector.isBlank())
        {
            return "";
        }
        String cleaned = selector.trim();
        // Strip trailing parameter labels hallucinated by LLMs like ", text:", ", text=", ", text"
        cleaned = cleaned.replaceAll("(?i),\\s*(?:text|action|target|locator)\\s*[:=]?.*$", "").trim();
        // Strip dangling commas
        cleaned = cleaned.replaceAll(",\\s*$", "").trim();
        return cleaned;
    }

    private static String resolveSelector(final JsonNode args)
    {
        if (args != null)
        {
            if (args.hasNonNull("selector") && !args.path("selector").asText().isBlank())
            {
                return cleanSelector(args.path("selector").asText());
            }
            if (args.hasNonNull("target") && !args.path("target").asText().isBlank())
            {
                return cleanSelector(args.path("target").asText());
            }
            if (args.hasNonNull("locator") && !args.path("locator").asText().isBlank())
            {
                return cleanSelector(args.path("locator").asText());
            }
        }
        return "";
    }

    /**
     * Determines whether the given selector targets a root document container (e.g. body or html)
     * either via CSS tag or standard XPath expressions.
     *
     * @param selector selector to inspect
     * @return true if the selector targets html or body root containers
     */
    public static boolean isRootElementSelector(final String selector)
    {
        if (selector == null || selector.isBlank())
        {
            return false;
        }
        String s = selector.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("css="))
        {
            s = s.substring(4).trim();
        }
        else if (s.startsWith("xpath="))
        {
            s = s.substring(6).trim();
        }
        if (s.startsWith("(") && s.endsWith(")[1]"))
        {
            s = s.substring(1, s.length() - 4).trim();
        }
        s = s.replaceAll("\\[\\s*1\\s*\\]", "");
        s = s.replaceAll("\\s*>\\s*", ">");
        s = s.replaceAll("\\s+", " ");
        return ":root".equals(s)
                || "body".equals(s)
                || "html".equals(s)
                || "/html".equals(s)
                || "/html/body".equals(s)
                || "/html//body".equals(s)
                || "//body".equals(s)
                || "//html".equals(s)
                || "//html/body".equals(s)
                || "//html//body".equals(s)
                || "html>body".equals(s)
                || "html body".equals(s);
    }

    private static String resolveUrl(final JsonNode args)
    {
        if (args != null)
        {
            if (args.hasNonNull("url") && !args.path("url").asText().isBlank())
            {
                return args.path("url").asText();
            }
            if (args.hasNonNull("target") && !args.path("target").asText().isBlank())
            {
                return args.path("target").asText();
            }
            if (args.hasNonNull("locator") && !args.path("locator").asText().isBlank())
            {
                return args.path("locator").asText();
            }
            if (args.hasNonNull("value") && !args.path("value").asText().isBlank())
            {
                return args.path("value").asText();
            }
        }
        return "";
    }

    private static String safeGetText(final SelenideElement el)
    {
        try
        {
            return el.getText();
        }
        catch (final Exception | AssertionError ignored)
        {
            return null;
        }
    }

    private static SelenideElement resolveElementBySelectorAndText(final String selector, final String text)
    {
        final boolean hasSelector = selector != null && !selector.isBlank();
        final boolean hasText = text != null && !text.isBlank();

        if (hasSelector && !hasText)
        {
            if (selector.startsWith("text="))
            {
                final String rawText = selector.substring("text=".length()).trim();
                return $(Selectors.byText(rawText)).is(Condition.visible)
                        ? $(Selectors.byText(rawText))
                        : $(Selectors.withText(rawText));
            }
            return findElement(selector);
        }

        if (!hasSelector && hasText)
        {
            return $(Selectors.byText(text)).is(Condition.visible)
                    ? $(Selectors.byText(text))
                    : $(Selectors.withText(text));
        }

        if (hasSelector && hasText)
        {
            if (selector.startsWith("text="))
            {
                final String rawText = selector.substring("text=".length()).trim();
                return $(Selectors.byText(rawText)).is(Condition.visible)
                        ? $(Selectors.byText(rawText))
                        : $(Selectors.withText(rawText));
            }

            try
            {
                final ElementsCollection candidates = findElements(selector);
                final ElementsCollection visibleCandidates = candidates.filter(Condition.visible);

                for (final SelenideElement candidate : visibleCandidates)
                {
                    final String candidateText = safeGetText(candidate);
                    if (candidateText != null && candidateText.trim().equalsIgnoreCase(text.trim()))
                    {
                        return candidate;
                    }
                }

                for (final SelenideElement candidate : visibleCandidates)
                {
                    final String candidateText = safeGetText(candidate);
                    if (candidateText != null && candidateText.toLowerCase().contains(text.toLowerCase()))
                    {
                        return candidate;
                    }
                }
            }
            catch (final Exception | AssertionError ignored)
            {
            }

            try
            {
                final SelenideElement container = findElement(selector);
                if (container.exists())
                {
                    final SelenideElement childExact = container.$(Selectors.byText(text));
                    if (childExact.exists() && childExact.is(Condition.visible))
                    {
                        return childExact;
                    }
                    final SelenideElement childPartial = container.$(Selectors.withText(text));
                    if (childPartial.exists() && childPartial.is(Condition.visible))
                    {
                        return childPartial;
                    }
                    if (childExact.exists())
                    {
                        return childExact;
                    }
                }
            }
            catch (final Exception | AssertionError ignored)
            {
            }

            try
            {
                final ElementsCollection candidates = findElements(selector);
                for (final SelenideElement candidate : candidates)
                {
                    final String candidateText = safeGetText(candidate);
                    if (candidateText != null && candidateText.trim().equalsIgnoreCase(text.trim()))
                    {
                        return candidate;
                    }
                }
            }
            catch (final Exception | AssertionError ignored)
            {
            }

            try
            {
                final SelenideElement globalText = $(Selectors.byText(text));
                if (globalText.exists() && globalText.is(Condition.visible))
                {
                    return globalText;
                }
            }
            catch (final Exception | AssertionError ignored)
            {
            }

            return findElement(selector);
        }

        return $("body");
    }

    private static By safeResolveLocator(final String selector)
    {
        if (selector == null || selector.isBlank())
        {
            return By.tagName("body");
        }
        if (isMarkerLocator(selector))
        {
            final int colonIdx = selector.indexOf(':');
            final String markerNum = colonIdx >= 0 ? selector.substring(colonIdx + 1).trim() : selector.trim();
            if (markerNum.isBlank())
            {
                return By.cssSelector(":not(*)");
            }
            final String escapedMarker = markerNum.replace("\\", "\\\\").replace("'", "\\'");
            final String markerCss = "[data-m='" + escapedMarker + "']";
            try
            {
                return LocatorResolver.resolveLocator(markerCss);
            }
            catch (final Exception ignored)
            {
                return By.cssSelector(markerCss);
            }
        }
        try
        {
            if (SelenideElementFinder.isAutomationIdSelector(selector))
            {
                SelenideElementFinder.ensureAutomationIdsStampedIfNeeded(selector);
            }
            return LocatorResolver.resolveLocator(selector);
        }
        catch (final Exception ignored)
        {
            try
            {
                return By.cssSelector(selector);
            }
            catch (final Exception ex)
            {
                return By.tagName("body");
            }
        }
    }

    private static SelenideElement resolveLazyElement(final String selector)
    {
        return $(safeResolveLocator(selector));
    }

    private static SelenideElement findElement(final String selector)
    {
        if (selector == null || selector.isBlank())
        {
            return $("body");
        }
        final SelenideElement found = SelenideElementFinder.findElement(selector);
        return found != null ? found : $(safeResolveLocator(selector));
    }

    private static ElementsCollection findElements(final String selector)
    {
        return Selenide.$$(safeResolveLocator(selector));
    }

    private static int windowInnerHeight()
    {
        try
        {
            final Object val = Selenide.executeJavaScript("return window.innerHeight;");
            if (val instanceof final Number n)
            {
                return n.intValue();
            }
        }
        catch (final Exception ignored)
        {
        }
        return 600;
    }

    private static AiTool createAssertUrlTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("expectedUrl").put("type", "string").put("description", "Expected URL substring, full URL, or regex pattern");
        props.putObject("exact").put("type", "boolean").put("description", "Whether URL match must be exact (default: false)");
        props.putObject("regex").put("type", "boolean").put("description", "Whether expectedUrl is a regular expression pattern (default: false)");
        props.putObject("negated").put("type", "boolean").put("description", "Whether to assert that current URL does not match or contain expectedUrl (default: false)");

        final ArrayNode req = schema.putArray("required");
        req.add("expectedUrl");

        final ToolDefinition def = new ToolDefinition("assert_url", "Asserts that the current browser page URL contains or matches the expected URL or pattern", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final boolean exact = call.arguments().path("exact").asBoolean(false);
                final boolean regex = call.arguments().path("regex").asBoolean(false);
                final boolean negated = call.arguments().path("negated").asBoolean(false)
                        || call.arguments().path("not").asBoolean(false)
                        || call.arguments().path("invert").asBoolean(false);
                final boolean empty = call.arguments().path("empty").asBoolean(false);

                final String rawExpectedUrl = call.arguments().hasNonNull("expectedUrl")
                        ? call.arguments().path("expectedUrl").asText()
                        : (call.arguments().hasNonNull("url")
                                ? call.arguments().path("url").asText()
                                : (call.arguments().hasNonNull("value")
                                        ? call.arguments().path("value").asText()
                                        : (call.arguments().hasNonNull("target")
                                                ? call.arguments().path("target").asText()
                                                : null)));

                // 'empty: false' only means 'not empty' when no expected URL was given. Next to an expected URL it must not
                // cancel the comparison, otherwise a recorded call would replay as a check that always passes.
                final boolean notEmpty = call.arguments().path("notEmpty").asBoolean(false)
                        || (call.arguments().hasNonNull("empty") && !call.arguments().path("empty").asBoolean()
                                && (rawExpectedUrl == null || rawExpectedUrl.isBlank()));
                final boolean isAssertNotEmpty = notEmpty || (negated && (rawExpectedUrl == null || rawExpectedUrl.isBlank()));
                final boolean isAssertEmpty = empty || (!negated && exact && rawExpectedUrl != null && rawExpectedUrl.isBlank());

                if (!isAssertNotEmpty && !isAssertEmpty && (rawExpectedUrl == null || rawExpectedUrl.isBlank()))
                {
                    throw new AssertionError("assert_url requires an 'expectedUrl' argument");
                }

                if (!WebDriverRunner.hasWebDriverStarted())
                {
                    throw new AssertionError("No active browser window found to assert page URL");
                }

                try
                {
                    if (isAssertNotEmpty)
                    {
                        Selenide.Wait().until(d -> d.getCurrentUrl() != null && !d.getCurrentUrl().trim().isEmpty());
                    }
                    else if (isAssertEmpty)
                    {
                        Selenide.Wait().until(d -> d.getCurrentUrl() == null || d.getCurrentUrl().trim().isEmpty());
                    }
                    else
                    {
                        final String expectedUrl = regex ? cleanRegexPattern(rawExpectedUrl) : unescapeLiteralText(rawExpectedUrl);
                        if (regex)
                        {
                            Pattern compiledPattern;
                            try
                            {
                                compiledPattern = Pattern.compile(expectedUrl, Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
                            }
                            catch (final PatternSyntaxException e)
                            {
                                compiledPattern = Pattern.compile(Pattern.quote(expectedUrl), Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
                            }
                            final Pattern finalPattern = compiledPattern;
                            if (negated)
                            {
                                Selenide.Wait().until(d -> d.getCurrentUrl() == null || !finalPattern.matcher(d.getCurrentUrl()).find());
                            }
                            else
                            {
                                Selenide.Wait().until(d -> d.getCurrentUrl() != null && finalPattern.matcher(d.getCurrentUrl()).find());
                            }
                        }
                        else if (exact)
                        {
                            if (negated)
                            {
                                Selenide.Wait().until(d -> d.getCurrentUrl() == null || !d.getCurrentUrl().trim().equalsIgnoreCase(expectedUrl.trim()));
                            }
                            else
                            {
                                Selenide.Wait().until(d -> d.getCurrentUrl() != null && d.getCurrentUrl().trim().equalsIgnoreCase(expectedUrl.trim()));
                            }
                        }
                        else
                        {
                            if (negated)
                            {
                                Selenide.Wait().until(d -> d.getCurrentUrl() == null || !d.getCurrentUrl().toLowerCase(Locale.ROOT).contains(expectedUrl.toLowerCase(Locale.ROOT)));
                            }
                            else
                            {
                                Selenide.Wait().until(d -> d.getCurrentUrl() != null && d.getCurrentUrl().toLowerCase(Locale.ROOT).contains(expectedUrl.toLowerCase(Locale.ROOT)));
                            }
                        }
                    }
                }
                catch (final TimeoutException e)
                {
                    final String actualUrl = WebDriverRunner.url();
                    if (isAssertNotEmpty)
                    {
                        throw new AssertionError("Assertion failed: Expected URL to not be empty within " + Configuration.timeout + "ms, but was \"" + actualUrl + "\"");
                    }
                    if (isAssertEmpty)
                    {
                        throw new AssertionError("Assertion failed: Expected URL to be empty within " + Configuration.timeout + "ms, but was \"" + actualUrl + "\"");
                    }
                    final String expectedUrl = regex ? cleanRegexPattern(rawExpectedUrl) : unescapeLiteralText(rawExpectedUrl);
                    if (regex)
                    {
                        throw new AssertionError("Assertion failed: Expected URL to " + (negated ? "not match" : "match") + " regex \"" + expectedUrl + "\" within " + Configuration.timeout + "ms, but was \"" + actualUrl + "\"");
                    }
                    else if (exact)
                    {
                        throw new AssertionError("Assertion failed: Expected URL to " + (negated ? "not exactly match" : "exactly match") + " \"" + expectedUrl + "\" within " + Configuration.timeout + "ms, but was \"" + actualUrl + "\"");
                    }
                    else
                    {
                        throw new AssertionError("Assertion failed: Expected URL to " + (negated ? "not contain" : "contain") + " \"" + expectedUrl + "\" within " + Configuration.timeout + "ms, but was \"" + actualUrl + "\"");
                    }
                }

                final String currentUrl = WebDriverRunner.url();
                return ToolResult.success(call.callId(), (negated ? "Browser URL does not match: " : "Browser URL matched: ") + currentUrl);
            }
        };
    }

    private static AiTool createAssertTitleTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("expectedTitle").put("type", "string").put("description", "Expected page title substring, full title, or regex pattern");
        props.putObject("exact").put("type", "boolean").put("description", "Whether title match must be exact (default: false)");
        props.putObject("regex").put("type", "boolean").put("description", "Whether expectedTitle is a regular expression pattern (default: false)");
        props.putObject("negated").put("type", "boolean").put("description", "Whether to assert that current title does not match or contain expectedTitle (default: false)");

        final ArrayNode req = schema.putArray("required");
        req.add("expectedTitle");

        final ToolDefinition def = new ToolDefinition("assert_title", "Asserts that the current browser page title contains or matches the expected title or pattern", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final boolean exact = call.arguments().path("exact").asBoolean(false);
                final boolean regex = call.arguments().path("regex").asBoolean(false);
                final boolean negated = call.arguments().path("negated").asBoolean(false)
                        || call.arguments().path("not").asBoolean(false)
                        || call.arguments().path("invert").asBoolean(false);
                final boolean empty = call.arguments().path("empty").asBoolean(false);

                final String rawExpectedTitle = call.arguments().hasNonNull("expectedTitle")
                        ? call.arguments().path("expectedTitle").asText()
                        : (call.arguments().hasNonNull("title")
                                ? call.arguments().path("title").asText()
                                : (call.arguments().hasNonNull("value")
                                        ? call.arguments().path("value").asText()
                                        : (call.arguments().hasNonNull("target")
                                                ? call.arguments().path("target").asText()
                                                : null)));

                // 'empty: false' only means 'not empty' when no expected title was given. Next to an expected title it must not
                // cancel the comparison, otherwise a recorded call would replay as a check that always passes.
                final boolean notEmpty = call.arguments().path("notEmpty").asBoolean(false)
                        || (call.arguments().hasNonNull("empty") && !call.arguments().path("empty").asBoolean()
                                && (rawExpectedTitle == null || rawExpectedTitle.isBlank()));
                final boolean isAssertNotEmpty = notEmpty || (negated && (rawExpectedTitle == null || rawExpectedTitle.isBlank()));
                final boolean isAssertEmpty = empty || (!negated && exact && rawExpectedTitle != null && rawExpectedTitle.isBlank());

                if (!isAssertNotEmpty && !isAssertEmpty && (rawExpectedTitle == null || rawExpectedTitle.isBlank()))
                {
                    throw new AssertionError("assert_title requires an 'expectedTitle' argument");
                }

                if (!WebDriverRunner.hasWebDriverStarted())
                {
                    throw new AssertionError("No active browser window found to assert page title");
                }

                try
                {
                    if (isAssertNotEmpty)
                    {
                        Selenide.Wait().until(d -> d.getTitle() != null && !d.getTitle().trim().isEmpty());
                    }
                    else if (isAssertEmpty)
                    {
                        Selenide.Wait().until(d -> d.getTitle() == null || d.getTitle().trim().isEmpty());
                    }
                    else
                    {
                        final String expectedTitle = regex ? cleanRegexPattern(rawExpectedTitle) : unescapeLiteralText(rawExpectedTitle);
                        if (regex)
                        {
                            Pattern compiledPattern;
                            try
                            {
                                compiledPattern = Pattern.compile(expectedTitle, Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
                            }
                            catch (final PatternSyntaxException e)
                            {
                                compiledPattern = Pattern.compile(Pattern.quote(expectedTitle), Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
                            }
                            final Pattern finalPattern = compiledPattern;
                            if (negated)
                            {
                                Selenide.Wait().until(d -> d.getTitle() == null || !finalPattern.matcher(d.getTitle()).find());
                            }
                            else
                            {
                                Selenide.Wait().until(d -> d.getTitle() != null && finalPattern.matcher(d.getTitle()).find());
                            }
                        }
                        else if (exact)
                        {
                            if (negated)
                            {
                                Selenide.Wait().until(d -> d.getTitle() == null || !d.getTitle().trim().equalsIgnoreCase(expectedTitle.trim()));
                            }
                            else
                            {
                                Selenide.Wait().until(d -> d.getTitle() != null && d.getTitle().trim().equalsIgnoreCase(expectedTitle.trim()));
                            }
                        }
                        else
                        {
                            if (negated)
                            {
                                Selenide.Wait().until(d -> d.getTitle() == null || !d.getTitle().toLowerCase(Locale.ROOT).contains(expectedTitle.toLowerCase(Locale.ROOT)));
                            }
                            else
                            {
                                Selenide.Wait().until(d -> d.getTitle() != null && d.getTitle().toLowerCase(Locale.ROOT).contains(expectedTitle.toLowerCase(Locale.ROOT)));
                            }
                        }
                    }
                }
                catch (final TimeoutException e)
                {
                    final String actualTitle = Selenide.title();
                    if (isAssertNotEmpty)
                    {
                        throw new AssertionError("Assertion failed: Expected page title to not be empty within " + Configuration.timeout + "ms, but was \"" + actualTitle + "\"");
                    }
                    if (isAssertEmpty)
                    {
                        throw new AssertionError("Assertion failed: Expected page title to be empty within " + Configuration.timeout + "ms, but was \"" + actualTitle + "\"");
                    }
                    final String expectedTitle = regex ? cleanRegexPattern(rawExpectedTitle) : unescapeLiteralText(rawExpectedTitle);
                    if (regex)
                    {
                        throw new AssertionError("Assertion failed: Expected page title to " + (negated ? "not match" : "match") + " regex \"" + expectedTitle + "\" within " + Configuration.timeout + "ms, but was \"" + actualTitle + "\"");
                    }
                    else if (exact)
                    {
                        throw new AssertionError("Assertion failed: Expected page title to " + (negated ? "not exactly match" : "exactly match") + " \"" + expectedTitle + "\" within " + Configuration.timeout + "ms, but was \"" + actualTitle + "\"");
                    }
                    else
                    {
                        throw new AssertionError("Assertion failed: Expected page title to " + (negated ? "not contain" : "contain") + " \"" + expectedTitle + "\" within " + Configuration.timeout + "ms, but was \"" + actualTitle + "\"");
                    }
                }

                final String currentTitle = Selenide.title();
                return ToolResult.success(call.callId(), (negated ? "Browser page title does not match: " : "Browser page title matched: ") + currentTitle);
            }
        };
    }

    private static AiTool createAssertElementStateTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string").put("description", "CSS or XPath selector targeting the element to assert state on");
        final ArrayNode stateEnum = props.putObject("state")
                .put("type", "string")
                .put("description", "Expected state or comma-separated states of the element ('visible', 'hidden', 'enabled', 'disabled', 'editable', 'readonly', 'checked', 'unchecked', 'selected', 'unselected', 'focused', 'unfocused', 'exists', 'absent', 'empty', 'not_empty', or compound e.g. 'visible, enabled')")
                .putArray("enum");
        stateEnum.add("visible");
        stateEnum.add("hidden");
        stateEnum.add("enabled");
        stateEnum.add("disabled");
        stateEnum.add("editable");
        stateEnum.add("not_editable");
        stateEnum.add("readonly");
        stateEnum.add("not_readonly");
        stateEnum.add("checked");
        stateEnum.add("unchecked");
        stateEnum.add("selected");
        stateEnum.add("unselected");
        stateEnum.add("focused");
        stateEnum.add("unfocused");
        stateEnum.add("not_focused");
        stateEnum.add("exists");
        stateEnum.add("absent");
        stateEnum.add("empty");
        stateEnum.add("not_empty");
        stateEnum.add("visible, enabled");
        stateEnum.add("visible, disabled");
        stateEnum.add("visible, editable");
        stateEnum.add("visible, readonly");
        stateEnum.add("checked, enabled");
        stateEnum.add("checked, disabled");
        final ArrayNode statesEnum = props.putObject("states")
                .put("type", "array")
                .put("description", "Optional array of multiple states to assert simultaneously on the element (e.g. ['visible', 'enabled'])")
                .putObject("items")
                .put("type", "string")
                .putArray("enum");
        statesEnum.add("visible");
        statesEnum.add("hidden");
        statesEnum.add("enabled");
        statesEnum.add("disabled");
        statesEnum.add("editable");
        statesEnum.add("not_editable");
        statesEnum.add("readonly");
        statesEnum.add("not_readonly");
        statesEnum.add("checked");
        statesEnum.add("unchecked");
        statesEnum.add("selected");
        statesEnum.add("unselected");
        statesEnum.add("focused");
        statesEnum.add("unfocused");
        statesEnum.add("not_focused");
        statesEnum.add("exists");
        statesEnum.add("absent");
        statesEnum.add("empty");
        statesEnum.add("not_empty");
        props.putObject("negated").put("type", "boolean").put("description", "Whether to invert the state assertion (default: false)");

        final ArrayNode req = schema.putArray("required");
        req.add("selector");
        req.add("state");

        final ToolDefinition def = new ToolDefinition("assert_element_state", "Asserts that an element satisfies one or more states (e.g. editable, not_editable, readonly, not_readonly, enabled, disabled, visible, hidden, checked, unchecked, selected, unselected, focused, unfocused, exists, absent, empty, not_empty, or compound e.g. 'visible, enabled'). For 'hidden'/'absent' (or negated 'visible') checks, prefer a previously observed selector for that component or inspect with 'query_dom' rather than guessing broad wildcard selectors.", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final String selector = resolveSelector(call.arguments());
                if (selector == null || selector.isBlank())
                {
                    throw new AssertionError("assert_element_state requires a 'selector' argument");
                }

                final List<String> states = new ArrayList<>();
                if (call.arguments().has("states") && call.arguments().path("states").isArray())
                {
                    for (final JsonNode s : call.arguments().path("states"))
                    {
                        if (s.isTextual() && !s.asText().isBlank())
                        {
                            states.add(s.asText().trim());
                        }
                    }
                }

                if (states.isEmpty())
                {
                    final String rawState;
                    if (call.arguments().hasNonNull("state") && !call.arguments().path("state").asText().isBlank())
                    {
                        rawState = call.arguments().path("state").asText();
                    }
                    else if (call.arguments().hasNonNull("expectedState") && !call.arguments().path("expectedState").asText().isBlank())
                    {
                        rawState = call.arguments().path("expectedState").asText();
                    }
                    else if (call.arguments().hasNonNull("value") && !call.arguments().path("value").asText().isBlank())
                    {
                        rawState = call.arguments().path("value").asText();
                    }
                    else
                    {
                        throw new AssertionError("assert_element_state requires a 'state' argument");
                    }

                    final String[] parts = rawState.split("[,&]|\\band\\b");
                    for (final String part : parts)
                    {
                        final String trimmed = part.trim();
                        if (!trimmed.isBlank())
                        {
                            states.add(trimmed);
                        }
                    }
                }

                if (states.isEmpty())
                {
                    throw new AssertionError("assert_element_state requires a 'state' argument");
                }

                final boolean negated = call.arguments().path("negated").asBoolean(false)
                        || call.arguments().path("not").asBoolean(false);

                final List<String> resolvedStates = new ArrayList<>(states.size());
                for (final String rawState : states)
                {
                    final String normalized = normalizeElementState(rawState);
                    final String targetState = negated ? switch (normalized)
                    {
                        case "visible" -> "hidden";
                        case "hidden" -> "visible";
                        case "enabled" -> "disabled";
                        case "disabled" -> "enabled";
                        case "checked" -> "unchecked";
                        case "unchecked" -> "checked";
                        case "selected" -> "unselected";
                        case "unselected" -> "selected";
                        case "focused" -> "unfocused";
                        case "unfocused" -> "focused";
                        case "exists" -> "absent";
                        case "absent" -> "exists";
                        case "editable" -> "not_editable";
                        case "not_editable" -> "editable";
                        case "readonly" -> "not_readonly";
                        case "not_readonly" -> "readonly";
                        case "empty" -> "not_empty";
                        case "not_empty" -> "empty";
                        default -> normalized;
                    } : normalized;
                    resolvedStates.add(targetState);
                }

                final boolean shouldAutoScroll = resolvedStates.stream().anyMatch(s ->
                        "visible".equals(s) || "enabled".equals(s) || "editable".equals(s) || "focused".equals(s) || "selected".equals(s));

                try
                {
                    SelenideElement el = resolveLazyElement(selector);
                    if (shouldAutoScroll && el.exists() && !el.is(Condition.visible))
                    {
                        SelenideElementFinder.scrollIntoViewIfNeeded(el);
                    }
                    if (!el.is(Condition.visible))
                    {
                        final ElementsCollection visibleCandidates = findElements(selector).filter(Condition.visible);
                        if (!visibleCandidates.isEmpty())
                        {
                            el = visibleCandidates.first();
                        }
                        else if (shouldAutoScroll)
                        {
                            final ElementsCollection candidates = findElements(selector);
                            for (final SelenideElement cand : candidates)
                            {
                                if (cand.exists())
                                {
                                    if (!cand.is(Condition.visible))
                                    {
                                        SelenideElementFinder.scrollIntoViewIfNeeded(cand);
                                    }
                                    if (cand.is(Condition.visible))
                                    {
                                        el = cand;
                                        break;
                                    }
                                }
                            }
                        }
                    }

                    final List<String> evaluatedStates = new ArrayList<>();
                    for (final String state : resolvedStates)
                    {
                        switch (state)
                        {
                            case "visible" ->
                            {
                                if (el.is(Condition.visible))
                                {
                                    el.shouldBe(Condition.visible);
                                }
                                else
                                {
                                    el = findElements(selector).findBy(Condition.visible);
                                    el.shouldBe(Condition.visible);
                                }
                            }
                            case "hidden" ->
                            {
                                final ElementsCollection visibleCandidates = findElements(selector).filter(Condition.visible);
                                if (!visibleCandidates.isEmpty())
                                {
                                    el = visibleCandidates.first();
                                }
                                el.shouldBe(Condition.hidden);
                            }
                            case "enabled" -> el.shouldBe(Condition.enabled);
                            case "disabled" -> el.shouldBe(Condition.disabled);
                            case "editable" -> el.shouldBe(Condition.editable);
                            case "not_editable" -> el.shouldNotBe(Condition.editable);
                            case "readonly" -> el.shouldBe(Condition.readonly);
                            case "not_readonly" -> el.shouldNotBe(Condition.readonly);
                            case "checked" -> el.shouldBe(Condition.checked);
                            case "unchecked" -> el.shouldNotBe(Condition.checked);
                            case "selected" ->
                            {
                                if ("SELECT".equalsIgnoreCase(el.getTagName()))
                                {
                                    el.getSelectedOption().shouldBe(Condition.exist);
                                }
                                else
                                {
                                    el.shouldBe(Condition.selected);
                                }
                            }
                            case "unselected" ->
                            {
                                if ("SELECT".equalsIgnoreCase(el.getTagName()))
                                {
                                    el.getSelectedOption().shouldNotBe(Condition.exist);
                                }
                                else
                                {
                                    el.shouldNotBe(Condition.selected);
                                }
                            }
                            case "focused" -> el.should(AssertAction.FOCUSED);
                            case "unfocused" -> el.should(AssertAction.UNFOCUSED);
                            case "exists" -> el.should(Condition.exist);
                            case "absent" -> el.should(Condition.or("Element is hidden or non-existent", Condition.hidden, Condition.not(Condition.exist)));
                            case "empty" -> el.shouldBe(Condition.empty);
                            case "not_empty" -> el.shouldNotBe(Condition.empty);
                            default -> throw new AssertionError("Unsupported element state assertion: '" + state + "'. Allowed states: visible, hidden, enabled, disabled, editable, not_editable, readonly, not_readonly, checked, unchecked, selected, unselected, focused, unfocused, exists, absent, empty, not_empty.");
                        }
                        evaluatedStates.add(state);
                    }

                    final ObjectNode res = successNode("assert_element_state");
                    res.put("target", selector);
                    res.put("state", String.join(", ", evaluatedStates));
                    if (evaluatedStates.size() > 1)
                    {
                        final ArrayNode arr = res.putArray("states");
                        for (final String s : evaluatedStates)
                        {
                            arr.add(s);
                        }
                    }
                    res.put("negated", negated);
                    res.put("matched", true);
                    if (el != null && el.exists() && WebDriverRunner.hasWebDriverStarted())
                    {
                        try
                        {
                            final DomFeatureVector featureVector = new PageAnalyzer(WebDriverRunner.getWebDriver()).extractFeatureVector(el);
                            if (featureVector != null)
                            {
                                res.set("domFeatureVector", MAPPER.valueToTree(featureVector));
                            }
                        }
                        catch (final Exception ignored)
                        {
                        }
                    }
                    return ToolResult.success(call.callId(), res.toString());
                }
                catch (final ElementNotFound | NoSuchElementException e)
                {
                    boolean anyElementExists = false;
                    try
                    {
                        final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                        if (driver != null)
                        {
                            final By by = safeResolveLocator(selector);
                            final List<WebElement> found = driver.findElements(by);
                            anyElementExists = found != null && !found.isEmpty();
                        }
                    }
                    catch (final Exception ignored)
                    {
                    }

                    if (anyElementExists)
                    {
                        throw e;
                    }

                    final ObjectNode err = errorNode("Target element not found in DOM for selector '" + selector + "'. Element does not exist or has not rendered. Use 'query_dom' to inspect the page structure or verify the selector.");
                    return ToolResult.error(call.callId(), err.toString());
                }
            }
        };
    }

    public static String normalizeElementState(final String rawState)
    {
        if (rawState == null || rawState.isBlank())
        {
            return "";
        }
        String s = rawState.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("[") && s.endsWith("]"))
        {
            s = s.substring(1, s.length() - 1).trim();
        }
        return switch (s)
        {
            case "read-only", "read_only" -> "readonly";
            case "not_readonly", "non_readonly", "not-readonly", "non-readonly", "not readonly", "non readonly", "not_read_only", "not-read-only" -> "not_readonly";
            case "not_editable", "non_editable", "not-editable", "non-editable", "not editable", "non editable", "uneditable" -> "not_editable";
            case "not_checked", "un-checked", "unchecked" -> "unchecked";
            case "not_selected", "un-selected", "unselected" -> "unselected";
            case "not_exist", "not_exists", "non-existent", "absent" -> "absent";
            case "unfocused", "not_focused" -> "unfocused";
            case "present", "exist", "exists" -> "exists";
            case "invisible", "hidden" -> "hidden";
            case "displayed", "visible" -> "visible";
            case "blank", "empty" -> "empty";
            case "not_empty", "non_empty", "not-empty", "non-empty", "not empty", "non empty", "not_blank", "non_blank", "not-blank", "non-blank", "not blank", "non blank" -> "not_empty";
            default -> s;
        };
    }

    private static AiTool createAssertAttributeTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string").put("description", "CSS or XPath selector targeting the element to assert attribute on");
        props.putObject("attribute").put("type", "string").put("description", "Name of the HTML attribute (e.g. placeholder, value, href, disabled, readonly, type, data-*)");
        props.putObject("expectedValue").put("type", "string").put("description", "Expected attribute value. If omitted, asserts that the attribute exists.");
        props.putObject("exact").put("type", "boolean").put("description", "Whether attribute value match must be exact (default: false)");
        props.putObject("regex").put("type", "boolean").put("description", "Whether expectedValue is a regular expression pattern (default: false)");
        props.putObject("negated").put("type", "boolean").put("description", "Whether to assert attribute is absent or does not match expected value (default: false)");

        final ArrayNode req = schema.putArray("required");
        req.add("selector");
        req.add("attribute");

        final ToolDefinition def = new ToolDefinition("assert_attribute", "Asserts that an element has a specified attribute and optionally verifies its value (exact, substring, or regex)", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final String selector = resolveSelector(call.arguments());
                if (selector == null || selector.isBlank())
                {
                    throw new AssertionError("assert_attribute requires a 'selector' argument");
                }

                final String attrName;
                if (call.arguments().hasNonNull("attribute") && !call.arguments().path("attribute").asText().isBlank())
                {
                    attrName = call.arguments().path("attribute").asText().trim();
                }
                else if (call.arguments().hasNonNull("attr") && !call.arguments().path("attr").asText().isBlank())
                {
                    attrName = call.arguments().path("attr").asText().trim();
                }
                else if (call.arguments().hasNonNull("name") && !call.arguments().path("name").asText().isBlank())
                {
                    attrName = call.arguments().path("name").asText().trim();
                }
                else
                {
                    throw new AssertionError("assert_attribute requires an 'attribute' argument");
                }

                final String rawExpectedValue;
                if (call.arguments().hasNonNull("expectedValue"))
                {
                    rawExpectedValue = call.arguments().path("expectedValue").asText();
                }
                else if (call.arguments().hasNonNull("value"))
                {
                    rawExpectedValue = call.arguments().path("value").asText();
                }
                else if (call.arguments().hasNonNull("expected"))
                {
                    rawExpectedValue = call.arguments().path("expected").asText();
                }
                else
                {
                    rawExpectedValue = null;
                }

                final boolean exact = call.arguments().path("exact").asBoolean(false);
                final boolean regex = call.arguments().path("regex").asBoolean(false);
                final boolean negated = call.arguments().path("negated").asBoolean(false)
                        || call.arguments().path("not").asBoolean(false)
                        || call.arguments().path("invert").asBoolean(false);

                final SelenideElement el = resolveLazyElement(selector);

                try
                {
                    if (rawExpectedValue != null)
                    {
                        final String expectedValue = regex ? cleanRegexPattern(rawExpectedValue) : unescapeLiteralText(rawExpectedValue);
                        if (negated)
                        {
                            if (regex)
                            {
                                el.shouldNotHave(attributeMatchingPattern(attrName, expectedValue));
                            }
                            else if (exact || expectedValue.isEmpty())
                            {
                                el.shouldNotHave(Condition.attribute(attrName, expectedValue));
                            }
                            else
                            {
                                el.shouldNotHave(attributeMatchingPattern(attrName, Pattern.quote(expectedValue)));
                            }
                        }
                        else
                        {
                            if (regex)
                            {
                                el.shouldHave(attributeMatchingPattern(attrName, expectedValue));
                            }
                            else if (exact || expectedValue.isEmpty())
                            {
                                el.shouldHave(Condition.attribute(attrName, expectedValue));
                            }
                            else
                            {
                                el.shouldHave(attributeMatchingPattern(attrName, Pattern.quote(expectedValue)));
                            }
                        }
                    }
                    else
                    {
                        if (negated)
                        {
                            el.shouldNotHave(Condition.attribute(attrName));
                        }
                        else
                        {
                            el.shouldHave(Condition.attribute(attrName));
                        }
                    }
                }
                catch (final ElementNotFound e)
                {
                    final ObjectNode err = errorNode("Target element not found in DOM for selector '" + selector + "'. Element does not exist or has not rendered. Use 'query_dom' to inspect the page structure or verify the selector.");
                    return ToolResult.error(call.callId(), err.toString());
                }

                final ObjectNode res = successNode("assert_attribute");
                res.put("target", selector);
                res.put("attribute", attrName);
                if (rawExpectedValue != null)
                {
                    res.put("expectedValue", rawExpectedValue);
                    res.put("exact", exact);
                    res.put("regex", regex);
                }
                res.put("negated", negated);
                res.put("matched", true);
                if (el != null && el.exists() && WebDriverRunner.hasWebDriverStarted())
                {
                    try
                    {
                        final DomFeatureVector featureVector = new PageAnalyzer(WebDriverRunner.getWebDriver()).extractFeatureVector(el);
                        if (featureVector != null)
                        {
                            res.set("domFeatureVector", MAPPER.valueToTree(featureVector));
                        }
                    }
                    catch (final Exception ignored)
                    {
                    }
                }
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    private static WebElementCondition attributeMatchingPattern(final String attributeName, final String patternStr)
    {
        return new AttributePatternCondition(attributeName, patternStr);
    }

    private static final class AttributePatternCondition extends WebElementCondition
    {
        private final String attributeName;
        private final Pattern pattern;

        AttributePatternCondition(final String attributeName, final String rawPattern)
        {
            super("match attribute");
            this.attributeName = attributeName;
            Pattern compiled;
            try
            {
                compiled = Pattern.compile(rawPattern, Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            }
            catch (final PatternSyntaxException e)
            {
                compiled = Pattern.compile(Pattern.quote(rawPattern), Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            }
            this.pattern = compiled;
        }

        @Override
        public CheckResult check(final Driver driver, final WebElement element)
        {
            final String val = element.getAttribute(this.attributeName);
            if (val == null)
            {
                return new CheckResult(false, String.format("%s is null / absent", this.attributeName));
            }
            final boolean matches = this.pattern.matcher(val).find();
            return new CheckResult(matches, String.format("%s~/%s/", this.attributeName, val));
        }

        @Override
        public String toString()
        {
            return String.format("%s %s~/%s/", getName(), this.attributeName, this.pattern);
        }
    }

    private static AiTool createScrollTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("direction").put("type", "string").put("description", "Direction to scroll ('down', 'up', 'top', 'bottom', 'left', 'right')");
        props.putObject("selector").put("type", "string").put("description", "Element selector to scroll into view");
        props.putObject("container").put("type", "string").put("description", "Optional selector for the scrollable container element (defaults to window/document)");
        props.putObject("yOffset").put("type", "integer").put("description", "Optional pixel distance to scroll vertically");
        props.putObject("xOffset").put("type", "integer").put("description", "Optional pixel distance to scroll horizontally");

        final ToolDefinition def = new ToolDefinition("scroll", "Scrolls the viewport, an element, or inside a container. Note: browser actions automatically scroll elements into view; use scroll only for lazy loading or visual repositioning.", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final JsonNode args = call.arguments();
                final String direction = args.path("direction").asText("down").toLowerCase();
                final int yOffset;
                if (args.hasNonNull("yOffset"))
                {
                    yOffset = args.path("yOffset").asInt();
                }
                else if (args.hasNonNull("value") && args.path("value").asText().trim().matches("^-?\\d+$"))
                {
                    yOffset = Integer.parseInt(args.path("value").asText().trim());
                }
                else
                {
                    yOffset = 0;
                }
                final int xOffset = args.hasNonNull("xOffset") ? args.path("xOffset").asInt() : 0;
                final String containerSelector = args.hasNonNull("container") ? args.path("container").asText().trim() : null;

                // 1. Explicit or detected container scroll
                final String targetContainer = (containerSelector != null && !containerSelector.isBlank())
                        ? containerSelector
                        : ((args.hasNonNull("selector") && (args.hasNonNull("direction") || yOffset != 0 || xOffset != 0))
                                ? args.path("selector").asText().trim()
                                : null);

                if (targetContainer != null && !targetContainer.isBlank()
                        && !"body".equalsIgnoreCase(targetContainer)
                        && !"html".equalsIgnoreCase(targetContainer)
                        && !"window".equalsIgnoreCase(targetContainer)
                        && !"document".equalsIgnoreCase(targetContainer))
                {
                    SelenideElement containerEl = null;
                    try
                    {
                        final SelenideElement found = findElement(targetContainer);
                        if (found != null && found.exists())
                        {
                            containerEl = found;
                        }
                    }
                    catch (final Exception ignored)
                    {
                    }

                    if (containerEl != null)
                    {
                        final Object result = Selenide.executeJavaScript(
                                "const el = arguments[0];"
                                + "const dir = arguments[1];"
                                + "const yOff = arguments[2];"
                                + "const xOff = arguments[3];"
                                + "if (!el) { return false; }"
                                + "const distY = (yOff !== 0) ? yOff : Math.round(el.clientHeight ? el.clientHeight * 0.8 : 400);"
                                + "const distX = (xOff !== 0) ? xOff : Math.round(el.clientWidth ? el.clientWidth * 0.8 : 400);"
                                + "if (dir === 'top') { el.scrollTop = 0; }"
                                + "else if (dir === 'bottom') { el.scrollTop = el.scrollHeight; }"
                                + "else if (dir === 'up') { el.scrollTop -= distY; }"
                                + "else if (dir === 'left') { el.scrollLeft -= distX; }"
                                + "else if (dir === 'right') { el.scrollLeft += distX; }"
                                + "else { el.scrollTop += distY; }"
                                + "el.dispatchEvent(new Event('scroll', { bubbles: true }));"
                                + "return true;",
                                containerEl.getWrappedElement(), direction, yOffset, xOffset);

                        if (Boolean.TRUE.equals(result))
                        {
                            final ObjectNode res = successNode("scroll");
                            res.put("container", targetContainer);
                            res.put("direction", direction);
                            if (yOffset != 0)
                            {
                                res.put("yOffset", yOffset);
                            }
                            return ToolResult.success(call.callId(), res.toString());
                        }
                    }
                }

                // 2. Element scroll into view
                if (args.hasNonNull("selector") && !args.path("selector").asText().isBlank())
                {
                    final String sel = args.path("selector").asText().trim();
                    final SelenideElement el = findElement(sel);
                    if (el.exists())
                    {
                        Selenide.executeJavaScript(
                            "if (arguments[0] && typeof arguments[0].scrollIntoView === 'function') {"
                            + "  arguments[0].scrollIntoView({ behavior: 'instant', block: 'center', inline: 'nearest' });"
                            + "}", el);
                        final ObjectNode res = successNode("scroll");
                        res.put("target", sel);
                        return ToolResult.success(call.callId(), res.toString());
                    }

                    // Element not in DOM yet (e.g. unmounted in a virtual list) -> scroll nearest scrollable container or window
                    Selenide.executeJavaScript(
                        "const scrollable = document.querySelector('.virtual-scroll-viewport, [data-virtual-scroll], [role=\"feed\"], [overflow=\"auto\"]') || "
                        + "  Array.from(document.querySelectorAll('div, main, section')).find(e => { const s = window.getComputedStyle(e); return (s.overflowY === 'auto' || s.overflowY === 'scroll') && e.scrollHeight > e.clientHeight; }); "
                        + "if (scrollable) { scrollable.scrollTop += Math.round(scrollable.clientHeight * 0.8); scrollable.dispatchEvent(new Event('scroll', { bubbles: true })); } "
                        + "else { window.scrollBy(0, Math.round(window.innerHeight * 0.8)); }"
                    );
                    final ObjectNode res = successNode("scroll");
                    res.put("target", sel);
                    res.put("note", "Element '" + sel + "' was not found in the current DOM (possibly unmounted in a virtual list). Scrolled container downward to reveal more items.");
                    return ToolResult.success(call.callId(), res.toString());
                }

                // 3. Window scroll
                if ("top".equals(direction))
                {
                    Selenide.executeJavaScript("window.scrollTo(0, 0);");
                }
                else if ("bottom".equals(direction))
                {
                    Selenide.executeJavaScript("window.scrollTo(0, document.body.scrollHeight);");
                }
                else if ("up".equals(direction))
                {
                    final int dist = (yOffset != 0) ? -Math.abs(yOffset) : -Math.round((float) (windowInnerHeight() * 0.8));
                    Selenide.executeJavaScript("window.scrollBy(0, arguments[0]);", dist);
                }
                else if ("left".equals(direction))
                {
                    final int dist = (xOffset != 0) ? -Math.abs(xOffset) : -500;
                    Selenide.executeJavaScript("window.scrollBy(arguments[0], 0);", dist);
                }
                else if ("right".equals(direction))
                {
                    final int dist = (xOffset != 0) ? Math.abs(xOffset) : 500;
                    Selenide.executeJavaScript("window.scrollBy(arguments[0], 0);", dist);
                }
                else
                {
                    final int dist = (yOffset != 0) ? yOffset : Math.round((float) (windowInnerHeight() * 0.8));
                    Selenide.executeJavaScript("window.scrollBy(0, arguments[0]);", dist);
                }

                final ObjectNode res = successNode("scroll");
                res.put("direction", direction);
                if (yOffset != 0)
                {
                    res.put("yOffset", yOffset);
                }
                if (xOffset != 0)
                {
                    res.put("xOffset", xOffset);
                }
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    private static AiTool createExecuteScriptTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("script").put("type", "string").put("description", "JavaScript code to execute in browser context");
        props.putObject("args").put("type", "array").put("description", "Optional arguments passed to the script").putObject("items").put("type", "string");
        schema.putArray("required").add("script");

        final ToolDefinition def = new ToolDefinition("execute_script", "Executes JavaScript in the browser context and returns result", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final String script = call.arguments().path("script").asText();
                try
                {
                    final Object result = Selenide.executeJavaScript(script);
                    final ObjectNode res = successNode("execute_script");
                    if (result != null)
                    {
                        res.put("result", result.toString());
                    }
                    else
                    {
                        res.putNull("result");
                    }
                    return ToolResult.success(call.callId(), res.toString());
                }
                catch (final Exception e)
                {
                    final ObjectNode res = errorNode("JavaScript execution failed: " + e.getMessage());
                    res.put("action", "execute_script");
                    return ToolResult.error(call.callId(), res.toString());
                }
            }
        };
    }

    private static AiTool createQueryDomTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string").put("description", "CSS selector to search for");
        props.putObject("text").put("type", "string").put("description", "Case-insensitive text substring to search for");
        props.putObject("includeAncestors").put("type", "integer").put("description", "Number of ancestor levels to include in returned subtree (default: 0)");
        props.putObject("limit").put("type", "integer").put("description", "Maximum number of elements to return (default: 20)");

        final ToolDefinition def = new ToolDefinition("query_dom", "Searches the live DOM for elements matching a selector or text, returning clean subtrees with attributes and visibility", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final JsonNode args = call.arguments();
                final String selector = args.hasNonNull("selector") ? args.path("selector").asText() : "";
                final String text = args.hasNonNull("text") ? args.path("text").asText() : "";
                final int limit = args.hasNonNull("limit") ? args.path("limit").asInt(20) : 20;
                final int includeAncestors = args.hasNonNull("includeAncestors") ? Math.max(0, args.path("includeAncestors").asInt(0)) : 0;

                final String queryScript = """
                    return (function(sel, searchText, maxCount, ancestorLevels, passedElements) {
                        function getComposedParent(node) {
                            if (!node) return null;
                            if (node.parentElement) return node.parentElement;
                            if (typeof node.getRootNode === 'function') {
                                var root = node.getRootNode();
                                if (root && root.host && root.host !== node) {
                                    return root.host;
                                }
                            }
                            return null;
                        }
                        function closestComposed(node, cssSel) {
                            if (!node || !cssSel) return null;
                            var cur = node;
                            while (cur) {
                                if (cur.nodeType === 1 && typeof cur.matches === 'function') {
                                    try {
                                        if (cur.matches(cssSel)) return cur;
                                    } catch (e) {}
                                }
                                cur = getComposedParent(cur);
                            }
                            return null;
                        }
                        function isStrictComposedAncestor(ancestor, descendant) {
                            if (!ancestor || !descendant || ancestor === descendant) return false;
                            var cur = getComposedParent(descendant);
                            while (cur) {
                                if (cur === ancestor) return true;
                                cur = getComposedParent(cur);
                            }
                            return false;
                        }
                        function collectAllRoots(startRoot) {
                            var roots = [];
                            if (!startRoot) return roots;
                            var visited = new Set();
                            function walk(r) {
                                if (!r || visited.has(r)) return;
                                visited.add(r);
                                roots.push(r);
                                if (r.shadowRoot) {
                                    walk(r.shadowRoot);
                                }
                                if (typeof r.querySelectorAll === 'function') {
                                    var all = r.querySelectorAll('*');
                                    for (var k = 0; k < all.length; k++) {
                                        if (all[k].shadowRoot) {
                                            walk(all[k].shadowRoot);
                                        }
                                    }
                                }
                            }
                            walk(startRoot);
                            return roots;
                        }
                        var cachedDocRoots = null;
                        function getDocRoots() {
                            if (!cachedDocRoots) {
                                cachedDocRoots = collectAllRoots(document);
                            }
                            return cachedDocRoots;
                        }
                        function queryAllDeep(cssSel) {
                            var roots = getDocRoots();
                            var out = [];
                            var seenNodes = new Set();
                            for (var r = 0; r < roots.length; r++) {
                                var list = roots[r].querySelectorAll(cssSel);
                                for (var n = 0; n < list.length; n++) {
                                    if (!seenNodes.has(list[n])) {
                                        seenNodes.add(list[n]);
                                        out.push(list[n]);
                                    }
                                }
                            }
                            return out;
                        }
                        function getComposedAncestorChain(node) {
                            var chain = [];
                            var cur = node;
                            while (cur) {
                                chain.push(cur);
                                cur = getComposedParent(cur);
                            }
                            chain.reverse();
                            return chain;
                        }
                        function compareComposedDocumentOrder(a, b) {
                            if (a === b) return 0;
                            var rootA = typeof a.getRootNode === 'function' ? a.getRootNode() : document;
                            var rootB = typeof b.getRootNode === 'function' ? b.getRootNode() : document;
                            if (rootA === rootB && typeof a.compareDocumentPosition === 'function') {
                                var posSame = a.compareDocumentPosition(b);
                                if (posSame & 4) return -1;
                                if (posSame & 2) return 1;
                            }
                            var chainA = getComposedAncestorChain(a);
                            var chainB = getComposedAncestorChain(b);
                            var minLen = Math.min(chainA.length, chainB.length);
                            var idx = 0;
                            while (idx < minLen && chainA[idx] === chainB[idx]) {
                                idx++;
                            }
                            if (idx === chainA.length) return -1;
                            if (idx === chainB.length) return 1;
                            var nextA = chainA[idx];
                            var nextB = chainB[idx];
                            var nextRootA = typeof nextA.getRootNode === 'function' ? nextA.getRootNode() : document;
                            var nextRootB = typeof nextB.getRootNode === 'function' ? nextB.getRootNode() : document;
                            if (nextRootA === nextRootB && typeof nextA.compareDocumentPosition === 'function') {
                                var pos = nextA.compareDocumentPosition(nextB);
                                if (pos & 4) return -1;
                                if (pos & 2) return 1;
                            }
                            var commonAncestor = idx > 0 ? chainA[idx - 1] : null;
                            var inShadowA = !!(commonAncestor && nextRootA && nextRootA.host === commonAncestor);
                            var inShadowB = !!(commonAncestor && nextRootB && nextRootB.host === commonAncestor);
                            if (inShadowA !== inShadowB) {
                                return inShadowA ? -1 : 1;
                            }
                            return 0;
                        }

                        ancestorLevels = (typeof ancestorLevels === 'number' && ancestorLevels > 0) ? ancestorLevels : 0;
                        var candidates = [];
                        if (passedElements && Array.isArray(passedElements)) {
                            candidates = Array.from(passedElements);
                        } else if (sel && sel.trim()) {
                            try {
                                candidates = queryAllDeep(sel);
                            } catch(e) {}
                            if (candidates.length === 0) {
                                try {
                                    var caseInsensitiveSel = sel.replace(/\\[([a-zA-Z0-9_:-]+[~|^$*]?=(?:"[^"]*"|'[^']*'|[^\\]\\s]+))\\]/g, '[$1 i]');
                                    if (caseInsensitiveSel !== sel) {
                                        candidates = queryAllDeep(caseInsensitiveSel);
                                    }
                                } catch(e) {}
                            }
                        } else {
                            candidates = queryAllDeep('button, a, input, select, textarea, [role="button"], [role="link"], [role="checkbox"], [role="radio"], [role="tab"], [role="option"], label, h1, h2, h3, h4, p, span, div, tr, td, th, li, [role="row"], [role="cell"]');
                        }

                        var lowerText = (searchText || '').toLowerCase().trim();
                        var exactMatches = [];
                        var wordMatches = [];
                        var partialMatches = [];

                        for (var i = 0; i < candidates.length; i++) {
                            var el = candidates[i];
                            var elText = (el.innerText || el.textContent || '').trim();
                            if (lowerText) {
                                var elLower = elText.toLowerCase();
                                if (elLower === lowerText) {
                                    exactMatches.push(el);
                                } else if (new RegExp('(?:^|\\\\s)' + lowerText.replace(/[.*+?^${}()|[\\]\\\\]/g, '\\\\$&') + '(?:$|\\\\s)').test(elLower)) {
                                    wordMatches.push(el);
                                } else if (elLower.indexOf(lowerText) !== -1) {
                                    if (el.children.length <= 2) {
                                        partialMatches.push(el);
                                    }
                                }
                            } else {
                                partialMatches.push(el);
                            }
                        }

                        var filtered = exactMatches.concat(wordMatches).concat(partialMatches);
                        var uniqueFiltered = [];
                        var seenElements = new Set();
                        for (var k = 0; k < filtered.length; k++) {
                            var fEl = filtered[k];
                            if (!seenElements.has(fEl)) {
                                seenElements.add(fEl);
                                uniqueFiltered.push(fEl);
                            }
                        }

                        var leafMatches = [];
                        if (lowerText) {
                            for (var a = 0; a < uniqueFiltered.length; a++) {
                                var cand = uniqueFiltered[a];
                                var isAncestorOfMatch = false;
                                for (var b = 0; b < uniqueFiltered.length; b++) {
                                    if (a !== b && isStrictComposedAncestor(cand, uniqueFiltered[b])) {
                                        isAncestorOfMatch = true;
                                        break;
                                    }
                                }
                                if (!isAncestorOfMatch) {
                                    leafMatches.push(cand);
                                }
                            }
                        }
                        function isVisible(node) {
                            if (!node || !node.isConnected) return false;
                            if (closestComposed(node, '.neodymium-ai-hud')) return false;

                            if (typeof node.checkVisibility === 'function') {
                                try {
                                    if (!node.checkVisibility({ checkOpacity: true, checkVisibilityCSS: true })) {
                                        return false;
                                    }
                                } catch(e) {}
                            }

                            var cur = node;
                            while (cur && cur !== document.documentElement) {
                                var style = window.getComputedStyle(cur);
                                if (!style) return false;
                                if (style.display === 'none' || style.visibility === 'hidden' || style.visibility === 'collapse') {
                                    return false;
                                }
                                var op = parseFloat(style.opacity);
                                if (!isNaN(op) && op < 0.01) {
                                    return false;
                                }
                                cur = getComposedParent(cur);
                            }

                            var rect = node.getBoundingClientRect();
                            var tagName = node.tagName ? node.tagName.toLowerCase() : '';
                            if (rect.width === 0 || rect.height === 0) {
                                var isCheckable = tagName === 'input' && (node.type === 'radio' || node.type === 'checkbox');
                                if (isCheckable) {
                                    var label = (node.labels && node.labels.length > 0) ? node.labels[0] : closestComposed(node, 'label');
                                    if (label && isVisible(label)) return true;
                                }
                                return false;
                            }
                            return true;
                        }

                        var toProcess = leafMatches.length > 0 ? leafMatches : uniqueFiltered;
                        var domOrdered = toProcess.slice().sort(compareComposedDocumentOrder);
                        var domIndexMap = new Map();
                        for (var di = 0; di < domOrdered.length; di++) {
                            domIndexMap.set(domOrdered[di], di);
                        }
                        toProcess.sort(function(a, b) {
                            var visA = isVisible(a) ? 1 : 0;
                            var visB = isVisible(b) ? 1 : 0;
                            if (visA !== visB) {
                                return visB - visA;
                            }
                            if (lowerText) {
                                var lenA = (a.innerText || a.textContent || '').trim().length;
                                var lenB = (b.innerText || b.textContent || '').trim().length;
                                return lenA - lenB;
                            }
                            return 0;
                        });

                        function redactBase64(str) {
                            if (!str || str.toLowerCase().indexOf(';base64,') === -1) return str;
                            return str.replace(/(data:[^,"'\\s)>]*?;base64,)([A-Za-z0-9+/=%_-]+(?:[\\r\\n]+[ \\t]*[A-Za-z0-9+/=%_-]+)*)/gi, function(_, prefix, payload) {
                                return prefix + '[omitted ' + payload.length + ' chars]';
                            });
                        }

                        var results = [];
                        var seen = new Set();

                        for (var j = 0; j < toProcess.length; j++) {
                            var rawEl = toProcess[j];
                            var el = rawEl;
                            if (ancestorLevels > 0) {
                                for (var lvl = 0; lvl < ancestorLevels; lvl++) {
                                    var parentEl = getComposedParent(el);
                                    if (parentEl && parentEl !== document.body && parentEl !== document.documentElement) {
                                        el = parentEl;
                                    } else {
                                        break;
                                    }
                                }
                            }
                            if (seen.has(el)) continue;
                            seen.add(el);

                            var rect = el.getBoundingClientRect();
                            var vis = isVisible(el);
                            var inRect = rect.top < window.innerHeight && rect.bottom > 0 && rect.left < window.innerWidth && rect.right > 0;
                            var inViewport = vis && inRect;
                            var domIdx = domIndexMap.has(rawEl) ? domIndexMap.get(rawEl) : j;

                            var tag = el.tagName.toLowerCase();
                            var autoId = el.getAttribute('data-ai');
                            var idStr = (el.id && typeof el.id === 'string' && /^[a-zA-Z0-9_-]+$/.test(el.id)) ? '#' + el.id : '';

                            var safeClasses = [];
                            if (el.className && typeof el.className === 'string') {
                                var parts = el.className.trim().split(/\\s+/);
                                for (var p = 0; p < parts.length; p++) {
                                    var cls = parts[p];
                                    if (cls && /^[a-zA-Z0-9_-]+$/.test(cls)) {
                                        safeClasses.push(cls);
                                        if (safeClasses.length >= 2) break;
                                    }
                                }
                            }
                            var clsStr = safeClasses.length > 0 ? '.' + safeClasses.join('.') : '';

                            var selectorStr = '';
                            if (idStr) {
                                selectorStr = tag + idStr + clsStr;
                            } else if (autoId) {
                                selectorStr = tag + '[data-ai="' + autoId + '"]';
                            } else {
                                selectorStr = tag + clsStr;
                            }

                            var elText = (el.innerText || el.textContent || '').trim();
                            var maxTextLen = ancestorLevels > 0 ? 150 : 80;
                            var maxHtmlLen = ancestorLevels > 0 ? 500 : 200;
                            var cleanOuterHtml = redactBase64(el.outerHTML || '');

                            results.push({
                                tag: tag,
                                selector: selectorStr,
                                text: elText.length > maxTextLen ? elText.substring(0, maxTextLen) + '…' : elText,
                                visible: vis,
                                inViewport: inViewport,
                                domIndex: domIdx,
                                dataAi: autoId || null,
                                y: Math.round(rect.top + window.scrollY),
                                outerHtml: cleanOuterHtml.length > maxHtmlLen ? cleanOuterHtml.substring(0, maxHtmlLen) + '…' : cleanOuterHtml
                            });
                            if (results.length >= maxCount) break;
                        }
                        return JSON.stringify(results);
                    })(arguments[0], arguments[1], arguments[2], arguments[3], arguments[4]);
                    """;

                final boolean hasSelector = selector != null && !selector.isBlank();

                List<WebElement> preResolved = null;
                if (hasSelector && WebDriverRunner.hasWebDriverStarted())
                {
                    try
                    {
                        if (SelenideElementFinder.isAutomationIdSelector(selector))
                        {
                            SelenideElementFinder.ensureAutomationIdsStampedIfNeeded(selector);
                        }
                        preResolved = WebDriverRunner.getWebDriver().findElements(SelenideElementFinder.resolveLocator(selector));
                        if (preResolved != null && preResolved.isEmpty())
                        {
                            final String caseInsensitiveSelector = toCaseInsensitiveAttributeSelector(selector);
                            if (!caseInsensitiveSelector.equals(selector))
                            {
                                try
                                {
                                    preResolved = WebDriverRunner.getWebDriver().findElements(SelenideElementFinder.resolveLocator(caseInsensitiveSelector));
                                }
                                catch (final Exception ignored)
                                {
                                    preResolved = null;
                                }
                            }
                        }
                    }
                    catch (final Exception ignored)
                    {
                        preResolved = null;
                    }
                }

                final Object res = Selenide.executeJavaScript(queryScript, selector, text, limit, includeAncestors, preResolved);
                final String resStr = res != null ? res.toString() : "[]";
                final ObjectNode rootNode = successNode("query_dom");
                JsonNode matchesNode;
                try
                {
                    matchesNode = MAPPER.readTree(resStr);
                }
                catch (final Exception e)
                {
                    matchesNode = MAPPER.createArrayNode();
                }

                if (matchesNode.isEmpty() && !selector.isBlank() && preResolved == null && WebDriverRunner.hasWebDriverStarted())
                {
                    try
                    {
                        final List<WebElement> fallbackEls = WebDriverRunner.getWebDriver().findElements(safeResolveLocator(selector));
                        if (fallbackEls != null && !fallbackEls.isEmpty())
                        {
                            final Object fallbackRes = Selenide.executeJavaScript(queryScript, selector, text, limit, includeAncestors, fallbackEls);
                            if (fallbackRes != null)
                            {
                                final JsonNode fallbackNode = MAPPER.readTree(fallbackRes.toString());
                                if (fallbackNode != null && !fallbackNode.isEmpty())
                                {
                                    matchesNode = fallbackNode;
                                }
                            }
                        }
                    }
                    catch (final Exception ignored)
                    {
                    }
                }

                if (matchesNode != null && matchesNode.isArray())
                {
                    for (final JsonNode match : matchesNode)
                    {
                        if (match instanceof final ObjectNode matchObj && matchObj.hasNonNull("outerHtml"))
                        {
                            matchObj.put("outerHtml", redactBase64DataUris(matchObj.path("outerHtml").asText()));
                        }
                    }
                }

                rootNode.set("matches", matchesNode);
                final int matchCount = matchesNode.size();
                rootNode.put("matchCount", matchCount);
                if (matchCount == 0 && !text.isBlank())
                {
                    rootNode.put("note", "No elements found matching text: '" + text + "'. Verify if the element is inside a closed menu, dropdown, modal, or iframe");
                }
                else if (matchCount > 0)
                {
                    boolean hasVisible = false;
                    int firstVisibleDomIndex = Integer.MAX_VALUE;
                    for (int i = 0; i < matchCount; i++)
                    {
                        final JsonNode m = matchesNode.get(i);
                        if (m.path("visible").asBoolean(false))
                        {
                            hasVisible = true;
                            final int domIndex = m.path("domIndex").asInt(i);
                            if (domIndex < firstVisibleDomIndex)
                            {
                                firstVisibleDomIndex = domIndex;
                            }
                        }
                    }
                    if (!hasVisible)
                    {
                        rootNode.put("note", "All " + matchCount + " matching element(s) are currently hidden (visible=false). Verify if a parent dropdown, menu, or modal needs to be opened first");
                    }
                    else
                    {
                        int hiddenBeforeVisibleCount = 0;
                        for (int i = 0; i < matchCount; i++)
                        {
                            final JsonNode m = matchesNode.get(i);
                            if (!m.path("visible").asBoolean(false) && m.path("domIndex").asInt(i) < firstVisibleDomIndex)
                            {
                                hiddenBeforeVisibleCount++;
                            }
                        }
                        if (hiddenBeforeVisibleCount > 0)
                        {
                            rootNode.put("note", "Matches are sorted visible-first, but " + hiddenBeforeVisibleCount
                                    + " hidden match(es) precede the first visible match in DOM order (see 'domIndex'). "
                                    + "Unscoped selectors or '>> nth=N' will match hidden element(s) first; add ':visible' or scope to a unique visible ancestor.");
                        }
                    }
                }
                return ToolResult.success(call.callId(), rootNode.toString());
            }
        };
    }

    /**
     * Converts CSS attribute selectors (e.g. {@code [name*="exp"]}) into case-insensitive
     * selectors (e.g. {@code [name*="exp" i]}) per CSS Selectors Level 4.
     *
     * @param selector the input CSS selector
     * @return the case-insensitive selector if attribute selectors are present, or original selector
     */
    public static String toCaseInsensitiveAttributeSelector(final String selector)
    {
        if (selector == null || selector.isBlank())
        {
            return selector;
        }
        return selector.replaceAll("\\[([a-zA-Z0-9_:-]+[~|^$*]?=(?:\"[^\"]*\"|'[^']*'|[^\\]\\s]+))\\]", "[$1 i]");
    }

    /**
     * Redacts inline {@code data:...;base64,...} URI payloads while preserving the MIME prefix
     * and reporting the omitted character count.
     *
     * @param input raw HTML, attribute value, or text string
     * @return sanitized string with inline base64 payloads replaced, or original string when none are present
     */
    static String redactBase64DataUris(final String input)
    {
        if (input == null || input.isEmpty() || !input.toLowerCase(Locale.ROOT).contains(";base64,"))
        {
            return input;
        }
        final Matcher matcher = BASE64_DATA_URI_PATTERN.matcher(input);
        final StringBuilder sb = new StringBuilder(input.length());
        boolean found = false;
        while (matcher.find())
        {
            found = true;
            final String replacement = matcher.group(1) + "[omitted " + matcher.group(2).length() + " chars]";
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        if (!found)
        {
            return input;
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /**
     * Truncates a string to {@code maxChars} and appends an explicit length indicator.
     *
     * @param input    text to cap
     * @param maxChars maximum characters to retain before the indicator
     * @return original string if within limit, otherwise capped string with total length notice
     */
    static String capWithTruncationNotice(final String input, final int maxChars)
    {
        if (input == null || input.length() <= maxChars)
        {
            return input;
        }
        return input.substring(0, maxChars) + "... [truncated, total " + input.length() + " chars]";
    }

    /**
     * Applies defensive Java-side base64 redaction and hard length caps to the JSON payload
     * produced by the {@code inspect} browser script.
     *
     * @param node parsed JSON object returned from the {@code inspect} script
     */
    static void sanitizeAndCapInspectNode(final ObjectNode node)
    {
        if (node == null)
        {
            return;
        }
        final String rawOuterHtml = node.path("outerHTML").asText("");
        final int originalOuterHtmlLength = node.hasNonNull("originalOuterHtmlLength")
                ? node.path("originalOuterHtmlLength").asInt(rawOuterHtml.length())
                : rawOuterHtml.length();
        final boolean jsTruncated = node.path("truncated").asBoolean(false);
        boolean htmlTruncated = node.path("outerHtmlTruncated").asBoolean(false);
        boolean textTruncated = node.path("textTruncated").asBoolean(false);
        node.remove("outerHtmlTruncated");
        node.remove("textTruncated");

        String sanitizedHtml = redactBase64DataUris(rawOuterHtml);
        if (!htmlTruncated && sanitizedHtml.length() > MAX_INSPECT_OUTER_HTML_CHARS)
        {
            sanitizedHtml = capWithTruncationNotice(sanitizedHtml, MAX_INSPECT_OUTER_HTML_CHARS);
            htmlTruncated = true;
        }

        String sanitizedText = redactBase64DataUris(node.path("text").asText(""));
        if (!textTruncated && sanitizedText.length() > MAX_INSPECT_TEXT_CHARS)
        {
            sanitizedText = capWithTruncationNotice(sanitizedText, MAX_INSPECT_TEXT_CHARS);
            textTruncated = true;
        }

        node.put("outerHTML", sanitizedHtml);
        node.put("text", sanitizedText);
        node.put("originalOuterHtmlLength", originalOuterHtmlLength);
        node.put("truncated", jsTruncated || htmlTruncated || textTruncated);
        if (htmlTruncated && !node.hasNonNull("note"))
        {
            node.put("note", "outerHTML exceeded " + MAX_INSPECT_OUTER_HTML_CHARS
                    + " chars and was truncated. Inspect a narrower child selector or use query_dom to locate specific descendant elements.");
        }
    }

    private static AiTool createInspectTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        schema.putObject("properties").putObject("selector").put("type", "string").put("description", "Selector of the element to inspect");
        schema.putArray("required").add("selector");

        final ToolDefinition def = new ToolDefinition(
                "inspect",
                "Inspects a specific DOM element, returning its sanitized outerHTML (capped, with scripts, SVG vector bodies, and base64 data URIs omitted), text, attributes, bounding box, and visibility",
                schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final String selector = call.arguments().path("selector").asText();
                if (selector == null || selector.isBlank())
                {
                    return ToolResult.error(call.callId(), errorNode("Selector is required for inspect").toString());
                }

                final SelenideElement el;
                try
                {
                    el = findElement(selector);
                    if (el == null || !el.exists())
                    {
                        return ToolResult.error(call.callId(), errorNode("Element not found for selector: " + selector).toString());
                    }
                }
                catch (final Exception e)
                {
                    return ToolResult.error(call.callId(), errorNode("Element not found for selector: " + selector + " (" + e.getMessage() + ")").toString());
                }

                final String inspectScript = """
                    var outerArgs = arguments;
                    return (function(el, sel) {
                        if (!el) return null;
                        var maxHtmlLen = typeof outerArgs[2] === 'number' ? outerArgs[2] : 16000;
                        var maxTextLen = typeof outerArgs[3] === 'number' ? outerArgs[3] : 4000;
                        var maxStyleLen = typeof outerArgs[4] === 'number' ? outerArgs[4] : 200;
                        var maxSrcsetLen = typeof outerArgs[5] === 'number' ? outerArgs[5] : 160;
                        var maxGenericAttrLen = typeof outerArgs[6] === 'number' ? outerArgs[6] : 1000;
                        var genericAttrPreviewLen = typeof outerArgs[7] === 'number' ? outerArgs[7] : 300;

                        function redactBase64(str) {
                            if (!str || str.toLowerCase().indexOf(';base64,') === -1) return str;
                            return str.replace(/(data:[^,"'\\s)>]*?;base64,)([A-Za-z0-9+/=%_-]+(?:[\\r\\n]+[ \\t]*[A-Za-z0-9+/=%_-]+)*)/gi, function(_, prefix, payload) {
                                return prefix + '[omitted ' + payload.length + ' chars]';
                            });
                        }

                        var rect = el.getBoundingClientRect();
                        var computedStyle = window.getComputedStyle(el);
                        var rawOuterHtml = el.outerHTML || '';

                        function cloneWithShadowDom(srcNode) {
                            var cloned = srcNode.cloneNode(false);
                            if (srcNode.nodeType === 1) {
                                if (srcNode.shadowRoot) {
                                    var tpl = document.createElement('template');
                                    tpl.setAttribute('shadowrootmode', 'open');
                                    for (var s = 0; s < srcNode.shadowRoot.childNodes.length; s++) {
                                        tpl.content.appendChild(cloneWithShadowDom(srcNode.shadowRoot.childNodes[s]));
                                    }
                                    cloned.appendChild(tpl);
                                }
                                if (srcNode.tagName && srcNode.tagName.toLowerCase() === 'template' && srcNode.content && cloned.content) {
                                    for (var tc = 0; tc < srcNode.content.childNodes.length; tc++) {
                                        cloned.content.appendChild(cloneWithShadowDom(srcNode.content.childNodes[tc]));
                                    }
                                }
                                for (var c = 0; c < srcNode.childNodes.length; c++) {
                                    cloned.appendChild(cloneWithShadowDom(srcNode.childNodes[c]));
                                }
                            }
                            return cloned;
                        }

                        var clone = cloneWithShadowDom(el);
                        var originalOuterHtmlLength = Math.max(rawOuterHtml.length, (clone.outerHTML || '').length);

                        var vectorSelector = 'path, defs, clipPath, clippath, mask, linearGradient, lineargradient, radialGradient, radialgradient, stop, polygon, polyline, circle, rect, ellipse, line, use, symbol, filter, pattern, image, metadata';
                        function sanitizeSubtree(root) {
                            // 1. Strip script, style, and noscript blocks inside the subtree
                            var noiseEls = root.querySelectorAll('script, style, noscript');
                            for (var ni = 0; ni < noiseEls.length; ni++) {
                                if (noiseEls[ni].parentNode) {
                                    noiseEls[ni].parentNode.removeChild(noiseEls[ni]);
                                }
                            }

                            // 2. Strip HTML comment nodes
                            if (typeof document.createTreeWalker === 'function' && typeof NodeFilter !== 'undefined') {
                                var commentWalker = document.createTreeWalker(root, NodeFilter.SHOW_COMMENT, null);
                                var comments = [];
                                var cNode;
                                while ((cNode = commentWalker.nextNode())) {
                                    comments.push(cNode);
                                }
                                for (var ci = 0; ci < comments.length; ci++) {
                                    if (comments[ci].parentNode) {
                                        comments[ci].parentNode.removeChild(comments[ci]);
                                    }
                                }
                            }

                            // 3. Strip redundant <source> elements inside <picture> when an <img> is present
                            var pictures = [];
                            if (root.nodeType === 1 && root.tagName && root.tagName.toLowerCase() === 'picture') {
                                pictures.push(root);
                            }
                            var descPictures = root.querySelectorAll('picture');
                            for (var pi = 0; pi < descPictures.length; pi++) {
                                pictures.push(descPictures[pi]);
                            }
                            for (var pj = 0; pj < pictures.length; pj++) {
                                var pic = pictures[pj];
                                if (pic.querySelector('img')) {
                                    var sources = pic.querySelectorAll('source');
                                    for (var si = 0; si < sources.length; si++) {
                                        if (sources[si] !== clone && sources[si].parentNode) {
                                            sources[si].parentNode.removeChild(sources[si]);
                                        }
                                    }
                                }
                            }

                            // 4. Collapse SVG vector bodies while preserving <svg> attributes and accessible titles
                            var svgs = [];
                            if (root.nodeType === 1 && root.tagName && root.tagName.toLowerCase() === 'svg') {
                                svgs.push(root);
                            }
                            var descSvgs = root.querySelectorAll('svg');
                            for (var vi = 0; vi < descSvgs.length; vi++) {
                                svgs.push(descSvgs[vi]);
                            }
                            for (var vj = 0; vj < svgs.length; vj++) {
                                var svg = svgs[vj];
                                var vectorNodes = svg.querySelectorAll(vectorSelector);
                                var removedVectorCount = 0;
                                for (var vk = 0; vk < vectorNodes.length; vk++) {
                                    if (vectorNodes[vk].parentNode) {
                                        vectorNodes[vk].parentNode.removeChild(vectorNodes[vk]);
                                        removedVectorCount++;
                                    }
                                }
                                var groups = svg.querySelectorAll('g');
                                for (var gi = groups.length - 1; gi >= 0; gi--) {
                                    var grp = groups[gi];
                                    if (grp.children.length === 0 && !grp.querySelector('title, desc, text, tspan, foreignObject') && (grp.textContent || '').trim() === '' && grp.parentNode) {
                                        grp.parentNode.removeChild(grp);
                                        removedVectorCount++;
                                    }
                                }
                                for (var sc = svg.childNodes.length - 1; sc >= 0; sc--) {
                                    var ch = svg.childNodes[sc];
                                    if (ch.nodeType === 3 && !ch.nodeValue.trim()) {
                                        svg.removeChild(ch);
                                    }
                                }
                                if (removedVectorCount > 0) {
                                    svg.appendChild(document.createComment(' svg vector content omitted '));
                                }
                            }

                            // 5. Sanitize attributes (base64 data URIs, srcset, oversized style, and mega-attributes)
                            var allNodes = root.nodeType === 1 ? [root] : [];
                            var descNodes = root.querySelectorAll('*');
                            for (var di = 0; di < descNodes.length; di++) {
                                allNodes.push(descNodes[di]);
                            }
                            for (var ai = 0; ai < allNodes.length; ai++) {
                                var node = allNodes[ai];
                                if (!node.attributes) continue;
                                for (var aj = 0; aj < node.attributes.length; aj++) {
                                    var attr = node.attributes[aj];
                                    var aName = (attr.name || '').toLowerCase();
                                    var aVal = attr.value || '';
                                    var updated = redactBase64(aVal);
                                    if ((aName === 'srcset' || aName === 'data-srcset') && updated.length > maxSrcsetLen) {
                                        if (node !== clone) {
                                            var omittedSrcset = '[omitted ' + updated.length + ' chars]';
                                            if (omittedSrcset.length < updated.length) {
                                                updated = omittedSrcset;
                                            }
                                        } else {
                                            var cappedSrcset = updated.substring(0, maxSrcsetLen) + '... [omitted ' + (updated.length - maxSrcsetLen) + ' chars]';
                                            if (cappedSrcset.length < updated.length) {
                                                updated = cappedSrcset;
                                            }
                                        }
                                    } else if (aName === 'style' && updated.length > maxStyleLen) {
                                        var cappedStyle = updated.substring(0, maxStyleLen) + '... [omitted ' + (updated.length - maxStyleLen) + ' chars]';
                                        if (cappedStyle.length < updated.length) {
                                            updated = cappedStyle;
                                        }
                                    } else if (updated.length > maxGenericAttrLen) {
                                        var cappedAttr = updated.substring(0, genericAttrPreviewLen) + '... [omitted ' + (updated.length - genericAttrPreviewLen) + ' chars]';
                                        if (cappedAttr.length < updated.length) {
                                            updated = cappedAttr;
                                        }
                                    }
                                    if (updated !== aVal) {
                                        attr.value = updated;
                                    }
                                }
                            }
                        }

                        var sanitizeRoots = [clone];
                        var seenSanitizeRoots = new Set([clone]);
                        var shadowContentRoots = [];
                        for (var ri = 0; ri < sanitizeRoots.length; ri++) {
                            var sRoot = sanitizeRoots[ri];
                            var templates = [];
                            if (sRoot.nodeType === 1 && sRoot.tagName && sRoot.tagName.toLowerCase() === 'template') {
                                templates.push(sRoot);
                            }
                            var descTemplates = sRoot.querySelectorAll('template');
                            for (var ti = 0; ti < descTemplates.length; ti++) {
                                templates.push(descTemplates[ti]);
                            }
                            for (var tj = 0; tj < templates.length; tj++) {
                                var tEl = templates[tj];
                                if (tEl.content && !seenSanitizeRoots.has(tEl.content)) {
                                    seenSanitizeRoots.add(tEl.content);
                                    sanitizeRoots.push(tEl.content);
                                    if (tEl.getAttribute && tEl.getAttribute('shadowrootmode') === 'open') {
                                        shadowContentRoots.push(tEl.content);
                                    }
                                }
                            }
                            sanitizeSubtree(sRoot);
                        }

                        var sanitizedHtml = redactBase64(clone.outerHTML || '');
                        var outerHtmlTruncated = false;
                        if (sanitizedHtml.length > maxHtmlLen) {
                            sanitizedHtml = sanitizedHtml.substring(0, maxHtmlLen) + '... [truncated, total ' + sanitizedHtml.length + ' chars]';
                            outerHtmlTruncated = true;
                        }

                        var rawTextStr = (typeof el.innerText === 'string' ? el.innerText : '').trim();
                        if (!rawTextStr) {
                            var textParts = [];
                            var lightText = (clone.textContent || '').trim();
                            if (lightText) textParts.push(lightText);
                            for (var si = 0; si < shadowContentRoots.length; si++) {
                                var st = (shadowContentRoots[si].textContent || '').trim();
                                if (st) textParts.push(st);
                            }
                            rawTextStr = textParts.join(' ').trim();
                        }
                        var rawText = redactBase64(rawTextStr);
                        var textTruncated = false;
                        if (rawText.length > maxTextLen) {
                            rawText = rawText.substring(0, maxTextLen) + '... [truncated, total ' + rawText.length + ' chars]';
                            textTruncated = true;
                        }

                        var payload = {
                            selector: sel,
                            tagName: (el.tagName || '').toLowerCase(),
                            outerHTML: sanitizedHtml,
                            originalOuterHtmlLength: originalOuterHtmlLength,
                            truncated: outerHtmlTruncated || textTruncated,
                            outerHtmlTruncated: outerHtmlTruncated,
                            textTruncated: textTruncated,
                            text: rawText,
                            visible: computedStyle.display !== 'none' && computedStyle.visibility !== 'hidden' && rect.width > 0 && rect.height > 0,
                            boundingBox: { x: Math.round(rect.left), y: Math.round(rect.top), width: Math.round(rect.width), height: Math.round(rect.height) }
                        };
                        if (outerHtmlTruncated) {
                            payload.note = 'outerHTML exceeded ' + maxHtmlLen + ' chars and was truncated. Inspect a narrower child selector or use query_dom to locate specific descendant elements.';
                        }
                        return JSON.stringify(payload);
                    })(arguments[0], arguments[1]);
                    """;

                final Object result;
                try
                {
                    result = Selenide.executeJavaScript(
                            inspectScript,
                            el.getWrappedElement(),
                            selector,
                            MAX_INSPECT_OUTER_HTML_CHARS,
                            MAX_INSPECT_TEXT_CHARS,
                            MAX_INSPECT_STYLE_ATTR_CHARS,
                            MAX_INSPECT_SRCSET_ATTR_CHARS,
                            MAX_INSPECT_GENERIC_ATTR_CHARS,
                            INSPECT_TRUNCATED_GENERIC_ATTR_PREVIEW_CHARS);
                }
                catch (final Exception e)
                {
                    return ToolResult.error(call.callId(), errorNode("Failed to inspect element: " + e.getMessage()).toString());
                }

                if (result == null)
                {
                    return ToolResult.error(call.callId(), errorNode("Element not found for selector: " + selector).toString());
                }
                try
                {
                    final ObjectNode node = (ObjectNode) MAPPER.readTree(result.toString());
                    sanitizeAndCapInspectNode(node);
                    node.put("status", "SUCCESS");
                    node.put("action", "inspect");
                    return ToolResult.success(call.callId(), node.toString());
                }
                catch (final Exception e)
                {
                    return ToolResult.success(call.callId(), redactBase64DataUris(result.toString()));
                }
            }
        };
    }

    private static AiTool createTakeScreenshotTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("fullPage").put("type", "boolean").put("description", "Whether to capture full scrollable page or viewport only (default: false)");
        props.putObject("markInteractive").put("type", "boolean").put("description", "Whether to inject temporary Set-of-Marks numeric visual badges (default: false)");

        final ToolDefinition def = new ToolDefinition("screenshot", "Captures a screenshot of the browser viewport with optional Set-of-Marks visual badges", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final boolean markInteractive = call.arguments().path("markInteractive").asBoolean(false);
                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;

                if (driver == null)
                {
                    return ToolResult.error(call.callId(), errorNode("WebDriver is not running; cannot capture screenshot").toString());
                }

                List<Map<String, Object>> badges = null;
                if (markInteractive)
                {
                    badges = VisualBadgeInjector.injectMarkers(driver);
                }

                final byte[] screenshotBytes;
                try
                {
                    screenshotBytes = ((TakesScreenshot) driver).getScreenshotAs(OutputType.BYTES);
                }
                catch (final Exception e)
                {
                    return ToolResult.error(call.callId(), errorNode("Failed to capture screenshot: " + e.getMessage()).toString());
                }

                final String base64 = Base64.getEncoder().encodeToString(screenshotBytes);
                final ObjectNode res = successNode("screenshot");
                res.put("bytes", screenshotBytes.length);
                if (badges != null && !badges.isEmpty())
                {
                    res.put("badgeCount", badges.size());
                }

                final ToolResult.Builder builder = ToolResult.builder(call.callId(), ToolResult.Status.SUCCESS)
                        .withContent(res.toString())
                        .withArtifact("screenshot", "image/png", screenshotBytes)
                        .withVariable("screenshotBase64", "data:image/png;base64," + base64);

                if (badges != null && !badges.isEmpty())
                {
                    builder.withVariable("visualBadges", badges);
                }

                return builder.build();
            }
        };
    }

    private static AiTool createMarkElementsTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("action").put("type", "string").put("description", "Action to perform: 'on' to inject visual markers, 'off' to purge them (default: 'on')");
        props.putObject("scope").put("type", "string").put("description", "Optional CSS selector to restrict marker injection to a container");
        props.putObject("maxCount").put("type", "integer").put("description", "Maximum number of elements to mark (default: 50)");

        final ToolDefinition def = new ToolDefinition("mark_elements", "Activates or deactivates high-contrast visual marker overlays on screen and stamps compact [data-m=\"N\"] attributes into the DOM for visual multimodal grounding", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final String action = call.arguments().path("action").asText("on").trim().toLowerCase(Locale.ROOT);
                final String scope = call.arguments().hasNonNull("scope") ? call.arguments().path("scope").asText().trim() : null;
                final int maxCount = call.arguments().path("maxCount").asInt(50);

                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                if (driver == null)
                {
                    return ToolResult.error(call.callId(), errorNode("WebDriver is not running; cannot manage visual markers").toString());
                }

                if ("off".equals(action))
                {
                    VisualBadgeInjector.removeMarkers(driver);
                    final ObjectNode res = successNode("mark_elements");
                    res.put("action", "off");
                    res.put("status", "Markers removed");
                    return ToolResult.success(call.callId(), res.toString());
                }

                final List<Map<String, Object>> markers = VisualBadgeInjector.injectMarkers(driver, scope, maxCount);
                final byte[] screenshotBytes;
                try
                {
                    screenshotBytes = ((TakesScreenshot) driver).getScreenshotAs(OutputType.BYTES);
                }
                catch (final Exception e)
                {
                    return ToolResult.error(call.callId(), errorNode("Failed to capture marked screenshot: " + e.getMessage()).toString());
                }

                final String base64 = Base64.getEncoder().encodeToString(screenshotBytes);
                final ObjectNode res = successNode("mark_elements");
                res.put("action", "on");
                res.put("markedCount", markers.size());

                final ToolResult.Builder builder = ToolResult.builder(call.callId(), ToolResult.Status.SUCCESS)
                        .withContent(res.toString())
                        .withArtifact("screenshot", "image/png", screenshotBytes)
                        .withVariable("screenshotBase64", "data:image/png;base64," + base64)
                        .withVariable("markedCount", markers.size())
                        .withVariable("markers", markers);

                return builder.build();
            }
        };
    }

    private static AiTool createInspectVisualTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string").put("description", "Selector of the element or container to visually inspect");
        props.putObject("prompt").put("type", "string").put("description", "Visual prompt or question about the element");
        schema.putArray("required").add("selector");

        final ToolDefinition def = new ToolDefinition("inspect_visual", "Captures a targeted visual crop of a specific element or container for multimodal inspection", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context) throws Exception
            {
                final String selector = call.arguments().path("selector").asText();
                if (selector == null || selector.isBlank())
                {
                    return ToolResult.error(call.callId(), errorNode("Selector is required for inspect_visual").toString());
                }

                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;

                if (driver == null)
                {
                    return ToolResult.error(call.callId(), errorNode("WebDriver not started").toString());
                }

                final SelenideElement el;
                try
                {
                    el = findElement(selector);
                    if (el == null || !el.exists())
                    {
                        return ToolResult.error(call.callId(), errorNode("Element not found for selector: " + selector).toString());
                    }
                }
                catch (final Exception e)
                {
                    return ToolResult.error(call.callId(), errorNode("Element not found for selector: " + selector + " (" + e.getMessage() + ")").toString());
                }

                final byte[] fullScreenshot = ((TakesScreenshot) driver).getScreenshotAs(OutputType.BYTES);
                final BufferedImage fullImg = ImageIO.read(new ByteArrayInputStream(fullScreenshot));

                final String rectScript = """
                    var el = arguments[0];
                    if (!el) return null;
                    var r = el.getBoundingClientRect();
                    return { x: Math.max(0, Math.round(r.left)), y: Math.max(0, Math.round(r.top)), w: Math.round(r.width), h: Math.round(r.height) };
                    """;
                final Object rectObj;
                try
                {
                    rectObj = ((JavascriptExecutor) driver).executeScript(rectScript, el.getWrappedElement());
                }
                catch (final Exception e)
                {
                    return ToolResult.error(call.callId(), errorNode("Failed to resolve bounding box for selector: " + selector + " (" + e.getMessage() + ")").toString());
                }

                if (rectObj instanceof Map<?, ?> map && fullImg != null)
                {
                    final int x = Math.min(fullImg.getWidth() - 1, ((Number) map.get("x")).intValue());
                    final int y = Math.min(fullImg.getHeight() - 1, ((Number) map.get("y")).intValue());
                    final int w = Math.min(fullImg.getWidth() - x, Math.max(1, ((Number) map.get("w")).intValue()));
                    final int h = Math.min(fullImg.getHeight() - y, Math.max(1, ((Number) map.get("h")).intValue()));

                    final BufferedImage crop = fullImg.getSubimage(x, y, w, h);
                    final ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    ImageIO.write(crop, "png", baos);
                    final byte[] cropBytes = baos.toByteArray();
                    final String base64 = Base64.getEncoder().encodeToString(cropBytes);

                    final ObjectNode res = successNode("inspect_visual");
                    res.put("target", selector);
                    res.put("width", w);
                    res.put("height", h);

                    final String prompt = call.arguments().path("prompt").asText("");
                    if (!prompt.isBlank())
                    {
                        res.put("prompt", prompt);
                    }

                    return ToolResult.builder(call.callId(), ToolResult.Status.SUCCESS)
                            .withContent(res.toString())
                            .withArtifact("crop_" + selector, "image/png", cropBytes)
                            .withVariable("cropBase64", "data:image/png;base64," + base64)
                            .withVariable("cropSelector", selector)
                            .withVariable("cropWidth", w)
                            .withVariable("cropHeight", h)
                            .build();
                }

                return ToolResult.error(call.callId(), errorNode("Could not resolve bounding box for selector: " + selector).toString());
            }
        };
    }

    private static AiTool createRequestContextTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        final ArrayNode levelEnum = props.putObject("level")
                .put("type", "string")
                .put("description", "Depth and scope of the context to capture ('LEAN', 'STANDARD', 'RICH', 'VISUAL', 'VISUAL_LEAN', 'VISUAL_RICH')")
                .putArray("enum");
        levelEnum.add("LEAN");
        levelEnum.add("STANDARD");
        levelEnum.add("RICH");
        levelEnum.add("VISUAL");
        levelEnum.add("VISUAL_LEAN");
        levelEnum.add("VISUAL_RICH");
        props.putObject("fullPage")
                .put("type", "boolean")
                .put("description", "Whether screenshot capture should be full scrollable page (default: false)");

        final ToolDefinition def = new ToolDefinition(
                "request_context",
                "Requests a fresh page DOM snapshot at a specified depth and scope (e.g. 'STANDARD' to include static text leaves, 'RICH' for all attributes and deep hierarchy, or 'VISUAL' for screenshots).",
                schema);

        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final JsonNode args = call.arguments();
                final String levelStr = args.hasNonNull("level") ? args.path("level").asText() : "STANDARD";
                final boolean fullPage = args.path("fullPage").asBoolean(false);
                final ContextLevel targetLevel = ContextLevel.fromString(levelStr, ContextLevel.STANDARD);

                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                if (driver == null)
                {
                    final ObjectNode res = successNode("request_context");
                    res.put("level", targetLevel.name());
                    res.put("message", "Requested context level updated to " + targetLevel.name());

                    if (context != null)
                    {
                        context.setVariable("KEY_REQUESTED_CONTEXT_LEVEL", targetLevel);
                    }

                    return ToolResult.builder(call.callId(), ToolResult.Status.SUCCESS)
                            .withContent(res.toString())
                            .withVariable("requestedContextLevel", targetLevel.name())
                            .build();
                }

                final PageAnalyzer analyzer = new PageAnalyzer(driver);
                final String dom = analyzer.captureSimplifiedDom(targetLevel);

                final ObjectNode res = successNode("request_context");
                res.put("level", targetLevel.name());
                res.put("dom", dom);

                final ToolResult.Builder builder = ToolResult.builder(call.callId(), ToolResult.Status.SUCCESS)
                        .withContent(res.toString())
                        .withVariable("requestedContextLevel", targetLevel.name());

                if (targetLevel.includesScreenshot())
                {
                    try
                    {
                        final String base64 = analyzer.captureScreenshot("context_" + System.currentTimeMillis(), targetLevel, fullPage, null);
                        if (base64 != null)
                        {
                            builder.withVariable("screenshotBase64", "data:image/png;base64," + base64);
                            builder.withArtifact("screenshot", "image/png", Base64.getDecoder().decode(base64));
                        }
                    }
                    catch (final Exception ignored)
                    {
                    }
                }

                if (context != null)
                {
                    context.setVariable("KEY_REQUESTED_CONTEXT_LEVEL", targetLevel);
                }

                return builder.build();
            }
        };
    }

    private static AiTool createStoreTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("variableName").put("type", "string").put("description", "Name of the variable to store the value in session data");
        props.putObject("selector").put("type", "string").put("description", "CSS, XPath, or text locator of the element(s) to capture text or element count from");
        props.putObject("value").put("type", "string").put("description", "Literal value to store directly instead of reading element text");
        final ArrayNode modeEnum = props.putObject("mode")
                .put("type", "string")
                .put("description", "Capture mode: 'text' (default, captures text/value of a single element) or 'count' (captures the number of elements matching 'selector')")
                .putArray("enum");
        modeEnum.add("text");
        modeEnum.add("count");
        props.putObject("visibleOnly").put("type", "boolean").put("description", "When mode is 'count', whether to count only visible elements (default: true)");
        props.putObject("adjust").put("type", "boolean").put("description", "Whether to normalize price/currency/numeric formatting (default: false)");
        final ArrayNode req = schema.putArray("required");
        req.add("variableName");

        final ToolDefinition def = new ToolDefinition(
                "store",
                "Captures text or matched element count from DOM elements, or stores a literal value into an execution session variable for later use",
                schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final JsonNode args = call.arguments();
                final String variableName;
                final boolean valueUsedAsVarName;
                if (args.hasNonNull("variableName") && !args.path("variableName").asText().isBlank())
                {
                    variableName = args.path("variableName").asText().trim();
                    valueUsedAsVarName = false;
                }
                else if (args.hasNonNull("variable") && !args.path("variable").asText().isBlank())
                {
                    variableName = args.path("variable").asText().trim();
                    valueUsedAsVarName = false;
                }
                else if (args.hasNonNull("name") && !args.path("name").asText().isBlank())
                {
                    variableName = args.path("name").asText().trim();
                    valueUsedAsVarName = false;
                }
                else if (args.hasNonNull("key") && !args.path("key").asText().isBlank())
                {
                    variableName = args.path("key").asText().trim();
                    valueUsedAsVarName = false;
                }
                else if (args.hasNonNull("value") && !args.path("value").asText().isBlank()
                        && resolveSelector(args) != null && !resolveSelector(args).isBlank())
                {
                    variableName = args.path("value").asText().trim();
                    valueUsedAsVarName = true;
                }
                else
                {
                    variableName = "";
                    valueUsedAsVarName = false;
                }

                if (variableName.isEmpty())
                {
                    return ToolResult.error(call.callId(), errorNode("store requires a non-empty 'variableName'").toString());
                }

                final String rawMode = args.hasNonNull("mode") ? args.path("mode").asText("").trim().toLowerCase(Locale.ROOT) : "text";
                final String mode = rawMode.isEmpty() ? "text" : rawMode;
                if (!"text".equals(mode) && !"count".equals(mode))
                {
                    return ToolResult.error(
                            call.callId(),
                            errorNode("Unsupported store mode '" + rawMode + "'. Supported modes: 'text', 'count'.").toString());
                }

                final boolean adjust = args.path("adjust").asBoolean(false);
                final String valueToStore;
                CountSnapshot countSnapshot = null;
                boolean visibleOnly = true;
                String countSelector = null;

                if ("count".equals(mode))
                {
                    countSelector = resolveSelector(args);
                    if (countSelector == null || countSelector.isBlank())
                    {
                        return ToolResult.error(call.callId(), errorNode("store with mode='count' requires a non-empty 'selector'").toString());
                    }
                    if (!WebDriverRunner.hasWebDriverStarted())
                    {
                        return ToolResult.error(
                                call.callId(),
                                errorNode("No active browser window found to count elements for '" + countSelector + "'").toString());
                    }

                    visibleOnly = !args.has("visibleOnly") || args.path("visibleOnly").asBoolean(true);
                    final int maxAttempts = 3;
                    for (int attempt = 1; attempt <= maxAttempts; attempt++)
                    {
                        try
                        {
                            countSnapshot = evaluateElementCount(countSelector, visibleOnly);
                            break;
                        }
                        catch (final Exception e)
                        {
                            if (isFatalSessionException(e) || isInvalidSelectorException(e) || !isStaleException(e) || attempt == maxAttempts)
                            {
                                return ToolResult.error(
                                        call.callId(),
                                        errorNode("Failed to count elements for '" + countSelector + "': " + e.getMessage()).toString());
                            }
                            LOGGER.debug("Transient stale element while counting '{}' in store (attempt {}/{}): {}. Retrying.",
                                    countSelector, attempt, maxAttempts, e.getMessage());
                            Selenide.sleep(ASSERT_COUNT_STALE_RETRY_MS);
                        }
                    }
                    if (countSnapshot == null)
                    {
                        return ToolResult.error(
                                call.callId(),
                                errorNode("Failed to count elements for '" + countSelector + "': unable to obtain count snapshot").toString());
                    }
                    valueToStore = String.valueOf(countSnapshot.actualCount());
                }
                else if (args.hasNonNull("value") && !args.path("value").asText().isBlank() && !valueUsedAsVarName)
                {
                    final String literalVal = args.path("value").asText();
                    valueToStore = adjust ? AiAssertions.normalizeNumericOrPrice(literalVal) : literalVal;
                }
                else
                {
                    final String selector = resolveSelector(args);
                    if (selector == null || selector.isBlank())
                    {
                        return ToolResult.error(call.callId(), errorNode("store requires either a 'selector' to capture text from or a literal 'value'").toString());
                    }

                    try
                    {
                        final SelenideElement el = findElement(selector);
                        final String text = el.getText();
                        final String actualText = (text != null && !text.isBlank()) ? text : el.getValue();
                        final String trimmed = actualText != null ? actualText.trim() : "";
                        if (trimmed.isEmpty() && !isElementDisplayedOrUnknown(el))
                        {
                            return ToolResult.error(call.callId(), errorNode(
                                    "Element matched by selector '" + selector + "' is hidden (displayed=false) and returned empty text. "
                                            + "A hidden duplicate (e.g., closed dropdown, drawer, or modal) may precede the visible target in DOM order. "
                                            + "Scope the selector with ':visible' or a visible parent container before chaining '>> nth=N'.")
                                    .toString());
                        }
                        valueToStore = adjust ? AiAssertions.normalizeNumericOrPrice(trimmed) : trimmed;
                    }
                    catch (final Exception e)
                    {
                        return ToolResult.error(call.callId(), errorNode("Failed to capture text from element '" + selector + "': " + e.getMessage()).toString());
                    }
                }

                final SessionData sessionData = resolveSessionData(context);
                if (sessionData != null)
                {
                    final boolean isSensitive = variableName.toLowerCase(Locale.ROOT).contains("password")
                            || variableName.toLowerCase(Locale.ROOT).contains("secret");
                    sessionData.putDynamic(variableName, valueToStore, isSensitive);
                }
                else
                {
                    return ToolResult.error(call.callId(), errorNode("No active ExecutionContext or SessionData found to store variable '" + variableName + "'").toString());
                }

                final ObjectNode resultNode = MAPPER.createObjectNode();
                resultNode.put("status", "success");
                resultNode.put("variableName", variableName);
                resultNode.put("storedValue", valueToStore);
                if ("count".equals(mode) && countSnapshot != null)
                {
                    resultNode.put("mode", "count");
                    resultNode.put("actualCount", countSnapshot.actualCount());
                    resultNode.put("totalInDom", countSnapshot.totalElements());
                    resultNode.put("visibleOnly", visibleOnly);
                    resultNode.put("message", "Stored element count for '" + countSelector + "' in variable '" + variableName + "' = \"" + valueToStore + "\"");
                }
                else
                {
                    resultNode.put("message", "Stored variable '" + variableName + "' = \"" + valueToStore + "\"");
                }
                return ToolResult.success(call.callId(), resultNode.toString());
            }
        };
    }

    /**
     * Switches the active WebDriver window/tab focus to a target handle, index, or title/URL match.
     *
     * @param driver active WebDriver instance
     * @param param target handle, index, or title/URL pattern (null/blank switches to newest window)
     * @return the handle of the switched window
     * @throws IllegalArgumentException if no matching window is found or index is out of bounds
     */
    public static String switchWindow(final WebDriver driver, final String param)
    {
        if (driver == null)
        {
            throw new IllegalArgumentException("WebDriver must not be null.");
        }
        final Set<String> handles = driver.getWindowHandles();
        final List<String> handleList = new ArrayList<>(handles);
        if (handleList.isEmpty())
        {
            throw new IllegalStateException("No open browser windows found.");
        }

        String currentHandle = null;
        try
        {
            currentHandle = driver.getWindowHandle();
        }
        catch (final Exception ignored)
        {
        }

        final String cleanParam = (param != null) ? param.trim() : "";

        if (cleanParam.isEmpty())
        {
            // Switch to the newest window that is not the current active window
            for (int i = handleList.size() - 1; i >= 0; i--)
            {
                final String handle = handleList.get(i);
                if (!handle.equals(currentHandle))
                {
                    driver.switchTo().window(handle);
                    return handle;
                }
            }
            // If only one window exists, ensure driver is focused on it
            driver.switchTo().window(handleList.get(0));
            return handleList.get(0);
        }

        // Direct handle match
        if (handles.contains(cleanParam))
        {
            driver.switchTo().window(cleanParam);
            return cleanParam;
        }

        // Window index match (win_1, 1, win_0, 0)
        Integer index = null;
        if (cleanParam.startsWith("win_"))
        {
            try
            {
                index = Integer.parseInt(cleanParam.substring(4));
            }
            catch (final NumberFormatException ignored)
            {
            }
        }
        if (index == null)
        {
            try
            {
                index = Integer.parseInt(cleanParam);
            }
            catch (final NumberFormatException ignored)
            {
            }
        }

        if (index != null)
        {
            if (index >= 0 && index < handleList.size())
            {
                final String targetHandle = handleList.get(index);
                driver.switchTo().window(targetHandle);
                return targetHandle;
            }
            else
            {
                throw new IllegalArgumentException("Window index out of bounds: " + index);
            }
        }

        // Treat parameter as window title or URL substring/regex
        final String regexParam = cleanRegexPattern(cleanParam);
        Pattern pattern = null;
        try
        {
            pattern = Pattern.compile(regexParam, Pattern.DOTALL | Pattern.MULTILINE | Pattern.CASE_INSENSITIVE);
        }
        catch (final PatternSyntaxException e)
        {
            pattern = Pattern.compile(Pattern.quote(regexParam), Pattern.DOTALL | Pattern.MULTILINE | Pattern.CASE_INSENSITIVE);
        }

        for (final String handle : handleList)
        {
            driver.switchTo().window(handle);
            final String title = driver.getTitle();
            final String url = driver.getCurrentUrl();
            if ((title != null && (pattern.matcher(title).find() || title.contains(cleanParam) || title.contains(regexParam))) ||
                (url != null && (pattern.matcher(url).find() || url.contains(cleanParam) || url.contains(regexParam))))
            {
                return handle;
            }
        }

        // Fallback back to original window handle if still valid
        if (currentHandle != null && handles.contains(currentHandle))
        {
            driver.switchTo().window(currentHandle);
        }
        throw new IllegalArgumentException("No window found with title or URL matching: " + cleanParam);
    }

    private static AiTool createListTabsTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        schema.putObject("properties");

        final ToolDefinition def = new ToolDefinition("list_tabs", "Lists all open browser tabs/windows with their handle ID, index, title, URL, and whether it is currently active.", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                if (!WebDriverRunner.hasWebDriverStarted())
                {
                    return ToolResult.error(call.callId(), errorNode("Browser/WebDriver is not started yet.").toString());
                }
                final WebDriver driver = WebDriverRunner.getWebDriver();
                final Set<String> handles = driver.getWindowHandles();
                String currentHandle = null;
                try
                {
                    currentHandle = driver.getWindowHandle();
                }
                catch (final Exception e)
                {
                    if (!handles.isEmpty())
                    {
                        currentHandle = handles.iterator().next();
                        driver.switchTo().window(currentHandle);
                    }
                }

                final ArrayNode tabsArray = MAPPER.createArrayNode();
                int index = 0;
                for (final String handle : handles)
                {
                    final ObjectNode tabNode = MAPPER.createObjectNode();
                    tabNode.put("index", index);
                    tabNode.put("handle", handle);
                    tabNode.put("active", handle.equals(currentHandle));
                    try
                    {
                        driver.switchTo().window(handle);
                        tabNode.put("title", driver.getTitle() != null ? driver.getTitle() : "");
                        tabNode.put("url", driver.getCurrentUrl() != null ? driver.getCurrentUrl() : "");
                    }
                    catch (final Exception e)
                    {
                        tabNode.put("title", "");
                        tabNode.put("url", "");
                    }
                    tabsArray.add(tabNode);
                    index++;
                }

                if (currentHandle != null && handles.contains(currentHandle))
                {
                    try
                    {
                        driver.switchTo().window(currentHandle);
                    }
                    catch (final Exception ignored)
                    {
                    }
                }

                final ObjectNode res = successNode("list_tabs");
                res.set("tabs", tabsArray);
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    private static AiTool createSwitchTabTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("target").put("type", "string").put("description", "Target window handle, index (e.g. '0', '1', 'win_1'), or title/URL substring. If omitted or empty, switches to the newest window.");

        final ToolDefinition def = new ToolDefinition("switch_tab", "Switches the active browser focus to another tab or window by handle, index, or title/URL substring. If target is omitted, switches to the newest window.", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                if (!WebDriverRunner.hasWebDriverStarted())
                {
                    return ToolResult.error(call.callId(), errorNode("Browser/WebDriver is not started yet.").toString());
                }
                final WebDriver driver = WebDriverRunner.getWebDriver();
                final String target = call.arguments().hasNonNull("target") ? call.arguments().path("target").asText().trim() : null;
                try
                {
                    final String switchedHandle = switchWindow(driver, target);
                    HoverStateManager.clear();
                    final ObjectNode res = successNode("switch_tab");
                    res.put("target", target != null ? target : "");
                    res.put("activeHandle", switchedHandle);
                    res.put("title", getSafeTitle(driver));
                    res.put("url", getSafeUrl(driver));
                    return ToolResult.success(call.callId(), res.toString());
                }
                catch (final Exception e)
                {
                    return ToolResult.error(call.callId(), errorNode("Failed to switch tab: " + e.getMessage()).toString());
                }
            }
        };
    }

    private static AiTool createCloseTabTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        schema.putObject("properties");

        final ToolDefinition def = new ToolDefinition("close_tab", "Closes the current active browser tab or window, and automatically switches focus back to the parent/primary tab.", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                if (!WebDriverRunner.hasWebDriverStarted())
                {
                    return ToolResult.error(call.callId(), errorNode("Browser/WebDriver is not started yet.").toString());
                }
                final WebDriver driver = WebDriverRunner.getWebDriver();
                final Set<String> handles = driver.getWindowHandles();
                final List<String> handleList = new ArrayList<>(handles);
                if (handleList.isEmpty())
                {
                    return ToolResult.error(call.callId(), errorNode("No open browser windows found.").toString());
                }

                String currentHandle = null;
                try
                {
                    currentHandle = driver.getWindowHandle();
                }
                catch (final Exception ignored)
                {
                }

                if (handleList.size() == 1)
                {
                    driver.close();
                    HoverStateManager.clear();
                    final ObjectNode res = successNode("close_tab");
                    res.put("message", "Closed the only open window; browser session ended.");
                    return ToolResult.success(call.callId(), res.toString());
                }

                String targetHandle = null;
                for (final String h : handleList)
                {
                    if (!h.equals(currentHandle))
                    {
                        targetHandle = h;
                        break;
                    }
                }

                driver.close();
                HoverStateManager.clear();
                if (targetHandle != null)
                {
                    driver.switchTo().window(targetHandle);
                }

                final ObjectNode res = successNode("close_tab");
                res.put("activeHandle", targetHandle != null ? targetHandle : "");
                res.put("title", getSafeTitle(driver));
                res.put("url", getSafeUrl(driver));
                return ToolResult.success(call.callId(), res.toString());
            }
        };
    }

    /**
     * Checks if a native modal alert or dialog is currently present, and returns its message text.
     *
     * @param driver the active WebDriver instance
     * @return the alert message text, or null if no alert is open
     */
    public static String getActiveAlertText(final WebDriver driver)
    {
        if (driver == null)
        {
            return null;
        }
        try
        {
            return driver.switchTo().alert().getText();
        }
        catch (final Exception ignored)
        {
            return null;
        }
    }

    /**
     * Returns true if a native modal browser alert/confirm/prompt is currently open.
     *
     * @param driver the active WebDriver instance
     * @return true if an alert is active, false otherwise
     */
    public static boolean isAlertPresent(final WebDriver driver)
    {
        return getActiveAlertText(driver) != null;
    }

    /**
     * Verifies that the WebDriver instance is currently focused on an active, open window.
     * If the active window was closed (e.g. via {@code window.close()} or a button click),
     * automatically refocuses to the first available window.
     *
     * @param driver the active WebDriver instance
     */
    public static void ensureValidWindowFocus(final WebDriver driver)
    {
        if (driver == null || isAlertPresent(driver))
        {
            return;
        }
        try
        {
            driver.getWindowHandle();
        }
        catch (final Exception e)
        {
            try
            {
                final Set<String> handles = driver.getWindowHandles();
                if (handles != null && !handles.isEmpty())
                {
                    final String targetHandle = handles.iterator().next();
                    driver.switchTo().window(targetHandle);
                    LOGGER.debug("Active window was closed. Refocused WebDriver to window: {}", targetHandle);
                }
            }
            catch (final Exception ignored)
            {
            }
        }
    }

    /**
     * Safely retrieves the current URL from WebDriver, automatically refocusing if the active window was closed.
     *
     * @param driver the active WebDriver instance
     * @return the current URL or empty string on failure
     */
    public static String getSafeUrl(final WebDriver driver)
    {
        if (driver == null || isAlertPresent(driver))
        {
            return "";
        }
        ensureValidWindowFocus(driver);
        try
        {
            final String url = driver.getCurrentUrl();
            return url != null ? url : "";
        }
        catch (final Exception e)
        {
            return "";
        }
    }

    /**
     * Safely retrieves the current page title from WebDriver, automatically refocusing if the active window was closed.
     *
     * @param driver the active WebDriver instance
     * @return the current title or empty string on failure
     */
    public static String getSafeTitle(final WebDriver driver)
    {
        if (driver == null || isAlertPresent(driver))
        {
            return "";
        }
        ensureValidWindowFocus(driver);
        try
        {
            final String title = driver.getTitle();
            return title != null ? title : "";
        }
        catch (final Exception e)
        {
            return "";
        }
    }

    private static AiTool createUploadFileTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string").put("description", "CSS selector, XPath, or container selector (such as a dropzone div). If omitted, targets the first file input on the page.");
        props.putObject("filePath").put("type", "string").put("description", "Absolute file path, relative file path, classpath resource path, or filename of the file to upload.");
        final ArrayNode required = schema.putArray("required");
        required.add("filePath");

        final ToolDefinition def = new ToolDefinition("upload_file", "Uploads a local file to the targeted file input element or styled dropzone container without opening native OS dialogs. Automatically discovers nested or associated <input type='file'> elements.", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                if (!WebDriverRunner.hasWebDriverStarted())
                {
                    return ToolResult.error(call.callId(), errorNode("Browser/WebDriver is not started yet.").toString());
                }

                final String selector = call.arguments().hasNonNull("selector") ? call.arguments().path("selector").asText().trim() : null;
                final String rawFilePath = call.arguments().hasNonNull("filePath") ? call.arguments().path("filePath").asText().trim()
                        : call.arguments().hasNonNull("file") ? call.arguments().path("file").asText().trim()
                        : call.arguments().hasNonNull("path") ? call.arguments().path("path").asText().trim()
                        : call.arguments().hasNonNull("value") ? call.arguments().path("value").asText().trim() : null;

                if (rawFilePath == null || rawFilePath.isBlank())
                {
                    return ToolResult.error(call.callId(), errorNode("Missing required parameter 'filePath'.").toString());
                }

                try
                {
                    final File resolvedFile = resolveUploadFile(rawFilePath);
                    final SelenideElement targetInput = resolveFileInput(selector);

                    if (targetInput == null || !targetInput.exists())
                    {
                        return ToolResult.error(call.callId(), errorNode("No <input type='file'> element found matching or within selector: " + selector).toString());
                    }

                    targetInput.uploadFile(resolvedFile);

                    // Ensure change and input events fire even if browser upload didn't trigger them automatically
                    try
                    {
                        Selenide.executeJavaScript("arguments[0].dispatchEvent(new Event('input', { bubbles: true }));"
                                + "arguments[0].dispatchEvent(new Event('change', { bubbles: true }));", targetInput);
                    }
                    catch (final Exception ignored)
                    {
                    }

                    final WebDriver driver = WebDriverRunner.getWebDriver();
                    final ObjectNode res = successNode("upload_file");
                    res.put("selector", selector != null ? selector : "input[type='file']");
                    res.put("fileName", resolvedFile.getName());
                    res.put("fileSize", resolvedFile.length());
                    res.put("url", getSafeUrl(driver));
                    res.put("title", getSafeTitle(driver));
                    return ToolResult.success(call.callId(), res.toString());
                }
                catch (final Exception e)
                {
                    LOGGER.warn("Failed executing browser_upload_file: {}", e.getMessage());
                    return ToolResult.error(call.callId(), errorNode("Failed uploading file: " + e.getMessage()).toString());
                }
            }
        };
    }

    private static AiTool createHandleAlertTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("action").put("type", "string").put("description", "Action to perform on the dialog: 'accept' (OK/Confirm) or 'dismiss' (Cancel). Defaults to 'accept'.");
        props.putObject("promptText").put("type", "string").put("description", "Optional text string to enter into a prompt() dialog before accepting.");

        final ToolDefinition def = new ToolDefinition("handle_alert", "Interacts with and resolves native browser modal dialogs (window.alert, window.confirm, window.prompt)", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                if (!WebDriverRunner.hasWebDriverStarted())
                {
                    return ToolResult.error(call.callId(), errorNode("Browser/WebDriver is not started yet.").toString());
                }

                final WebDriver driver = WebDriverRunner.getWebDriver();
                final Alert alert;
                try
                {
                    alert = driver.switchTo().alert();
                }
                catch (final NoAlertPresentException e)
                {
                    return ToolResult.error(call.callId(), errorNode("No active browser alert or dialog found.").toString());
                }
                catch (final Exception e)
                {
                    return ToolResult.error(call.callId(), errorNode("Failed to inspect alert: " + e.getMessage()).toString());
                }

                try
                {
                    final String alertText = alert.getText();
                    final JsonNode args = call.arguments();
                    final String rawAction = args.hasNonNull("action") ? args.path("action").asText().trim()
                            : (args.hasNonNull("value") && args.path("value").asText().trim().matches("(?i)^(accept|dismiss|ok|cancel)$"))
                                    ? args.path("value").asText().trim()
                                    : (args.hasNonNull("text") && args.path("text").asText().trim().matches("(?i)^(accept|dismiss|ok|cancel)$"))
                                            ? args.path("text").asText().trim()
                                            : "accept";
                    final String action = ("dismiss".equalsIgnoreCase(rawAction) || "cancel".equalsIgnoreCase(rawAction)) ? "dismiss" : "accept";

                    final String candidatePrompt = args.hasNonNull("promptText") ? args.path("promptText").asText()
                            : (args.hasNonNull("prompt") ? args.path("prompt").asText()
                                    : (args.hasNonNull("target") && !args.path("target").asText().trim().matches("(?i)^(accept|dismiss|ok|cancel|alert|confirm|prompt)$"))
                                            ? args.path("target").asText()
                                            : (args.hasNonNull("locator") && !args.path("locator").asText().trim().matches("(?i)^(accept|dismiss|ok|cancel|alert|confirm|prompt)$"))
                                                    ? args.path("locator").asText()
                                                    : (args.hasNonNull("text") && !args.path("text").asText().trim().matches("(?i)^(accept|dismiss|ok|cancel)$"))
                                                            ? args.path("text").asText()
                                                            : (args.hasNonNull("value") && !args.path("value").asText().trim().matches("(?i)^(accept|dismiss|ok|cancel)$"))
                                                                    ? args.path("value").asText()
                                                                    : null);
                    final String promptText = (candidatePrompt != null && !candidatePrompt.isBlank()) ? candidatePrompt : null;

                    if (promptText != null)
                    {
                        alert.sendKeys(promptText);
                    }

                    if ("dismiss".equals(action))
                    {
                        alert.dismiss();
                    }
                    else
                    {
                        alert.accept();
                    }

                    final ObjectNode res = successNode("handle_alert");
                    res.put("alertText", alertText);
                    res.put("action", action);
                    if (promptText != null)
                    {
                        res.put("promptText", promptText);
                    }
                    return ToolResult.success(call.callId(), res.toString());
                }
                catch (final Exception e)
                {
                    LOGGER.warn("Failed resolving native browser alert: {}", e.getMessage());
                    return ToolResult.error(call.callId(), errorNode("Failed resolving browser dialog: " + e.getMessage()).toString());
                }
            }
        };
    }

    /**
     * Resolves the target {@code <input type="file">} element given a selector which may point directly to
     * a file input, a styled dropzone container, a form, or an associated label.
     *
     * @param selector the CSS selector, XPath, or null/empty to target the first file input
     * @return the resolved SelenideElement representing the file input
     */
    public static SelenideElement resolveFileInput(final String selector)
    {
        if (selector == null || selector.isBlank())
        {
            return $("input[type='file']");
        }

        final SelenideElement element = $(selector);
        if (!element.exists())
        {
            // Try SelenideElementFinder for badge or fuzzy selector
            try
            {
                final SelenideElement found = SelenideElementFinder.findElement(selector);
                if (found != null && found.exists())
                {
                    return resolveFromCandidate(found);
                }
            }
            catch (final Exception ignored)
            {
            }
            return $("input[type='file']");
        }

        return resolveFromCandidate(element);
    }

    private static SelenideElement resolveFromCandidate(final SelenideElement element)
    {
        final String tagName = element.getTagName();
        if ("input".equalsIgnoreCase(tagName) && "file".equalsIgnoreCase(element.getAttribute("type")))
        {
            return element;
        }

        // Check if element contains an input[type='file'] descendant
        final SelenideElement descendant = element.find("input[type='file']");
        if (descendant.exists())
        {
            return descendant;
        }

        // Check label 'for' attribute
        final String forAttr = element.getAttribute("for");
        if (forAttr != null && !forAttr.isBlank())
        {
            final SelenideElement forElement = $("#" + forAttr);
            if (forElement.exists() && "input".equalsIgnoreCase(forElement.getTagName()) && "file".equalsIgnoreCase(forElement.getAttribute("type")))
            {
                return forElement;
            }
        }

        // Check closest container / parent for a file input
        try
        {
            final SelenideElement parentInput = element.closest("form, div, section, fieldset").find("input[type='file']");
            if (parentInput.exists())
            {
                return parentInput;
            }
        }
        catch (final Exception ignored)
        {
        }

        // Fallback to first file input on the page
        final SelenideElement pageInput = $("input[type='file']");
        return pageInput.exists() ? pageInput : element;
    }

    /**
     * Resolves a file path string to an existing File on disk.
     * Supports absolute paths, workspace-relative paths, classpath resources,
     * and synthetic temporary test files if the file does not already exist.
     *
     * @param rawFilePath the input file path or filename
     * @return the resolved File instance guaranteed to exist
     * @throws IOException if temporary file creation fails
     */
    public static File resolveUploadFile(final String rawFilePath) throws IOException
    {
        if (rawFilePath == null || rawFilePath.isBlank())
        {
            throw new IllegalArgumentException("File path must not be null or empty.");
        }

        final String cleanPath = rawFilePath.trim();

        // 1. Direct absolute or relative file on disk
        final File directFile = new File(cleanPath);
        if (directFile.exists() && directFile.isFile())
        {
            return directFile;
        }

        // 2. Relative to user working directory
        final File userDirFile = new File(System.getProperty("user.dir"), cleanPath);
        if (userDirFile.exists() && userDirFile.isFile())
        {
            return userDirFile;
        }

        // 3. Classpath resource
        final URL resource = BrowserToolProvider.class.getClassLoader().getResource(cleanPath);
        if (resource != null)
        {
            try
            {
                final File resFile = new File(resource.toURI());
                if (resFile.exists() && resFile.isFile())
                {
                    return resFile;
                }
            }
            catch (final Exception ignored)
            {
            }
        }

        // 4. Synthetic temporary mock file fallback (isolated directory preserving exact filename)
        final String baseName = Paths.get(cleanPath).getFileName().toString();
        final Path tempDir = Files.createTempDirectory("neo_upload_");
        final Path targetPath = tempDir.resolve(baseName);
        final File tempFile = targetPath.toFile();
        tempFile.deleteOnExit();
        tempDir.toFile().deleteOnExit();
        Files.writeString(targetPath, "Synthetic upload payload for " + baseName + "\nGenerated by Neodymium Aura AI Test Engine.");
        LOGGER.info("Created synthetic upload file for '{}' at {}", baseName, tempFile.getAbsolutePath());
        return tempFile;
    }

    private static AiTool createDragTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("selector").put("type", "string").put("description", "CSS or XPath selector of the element to drag");
        props.putObject("xOffset").put("type", "integer").put("description", "Horizontal pixel offset to drag (positive for right, negative for left)");
        props.putObject("yOffset").put("type", "integer").put("description", "Vertical pixel offset to drag (positive for down, negative for up)");
        schema.putArray("required").add("selector");

        final ToolDefinition def = new ToolDefinition("drag", "Drags an interactive element by horizontal and vertical pixel offsets", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final JsonNode args = call.arguments();
                final String selector = resolveSelector(args);
                if (selector.isBlank())
                {
                    return ToolResult.error(call.callId(), errorNode("Element selector is required for browser_drag.").toString());
                }

                final int xOffset = args.hasNonNull("xOffset") ? args.path("xOffset").asInt(0)
                        : args.hasNonNull("offsetX") ? args.path("offsetX").asInt(0)
                        : args.hasNonNull("deltaX") ? args.path("deltaX").asInt(0)
                        : args.hasNonNull("x") ? args.path("x").asInt(0) : 0;
                final int yOffset = args.hasNonNull("yOffset") ? args.path("yOffset").asInt(0)
                        : args.hasNonNull("offsetY") ? args.path("offsetY").asInt(0)
                        : args.hasNonNull("deltaY") ? args.path("deltaY").asInt(0)
                        : args.hasNonNull("y") ? args.path("y").asInt(0) : 0;

                try
                {
                    final SelenideElement el = findElement(selector).shouldBe(Condition.visible);
                    SelenideElementFinder.scrollIntoViewIfNeeded(el);

                    final WebDriver driver = WebDriverRunner.getWebDriver();
                    new Actions(driver)
                            .moveToElement(el.getWrappedElement())
                            .clickAndHold()
                            .moveByOffset(xOffset, yOffset)
                            .pause(Duration.ofMillis(50))
                            .release()
                            .perform();

                    final ObjectNode res = successNode("drag");
                    res.put("selector", selector);
                    res.put("xOffset", xOffset);
                    res.put("yOffset", yOffset);
                    return ToolResult.success(call.callId(), res.toString());
                }
                catch (final Exception e)
                {
                    LOGGER.warn("Failed executing browser_drag on '{}': {}", selector, e.getMessage());
                    return ToolResult.error(call.callId(), errorNode("Failed dragging element: " + e.getMessage()).toString());
                }
            }
        };
    }

    private static AiTool createDragToTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("source").put("type", "string").put("description", "CSS or XPath selector of the source element to drag");
        props.putObject("target").put("type", "string").put("description", "CSS or XPath selector of the target element to drop onto");
        schema.putArray("required").add("source").add("target");

        final ToolDefinition def = new ToolDefinition("drag_to", "Drags a source element and drops it onto a target element", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final JsonNode args = call.arguments();
                final String source = args.hasNonNull("source") ? args.path("source").asText().trim()
                        : args.hasNonNull("sourceSelector") ? args.path("sourceSelector").asText().trim()
                        : args.hasNonNull("from") ? args.path("from").asText().trim()
                        : resolveSelector(args);

                final String target = args.hasNonNull("target") ? args.path("target").asText().trim()
                        : args.hasNonNull("targetSelector") ? args.path("targetSelector").asText().trim()
                        : args.hasNonNull("to") ? args.path("to").asText().trim()
                        : args.hasNonNull("destination") ? args.path("destination").asText().trim()
                        : "";

                if (source.isBlank() || target.isBlank())
                {
                    return ToolResult.error(call.callId(), errorNode("Both 'source' and 'target' selectors are required for browser_drag_to.").toString());
                }

                try
                {
                    final SelenideElement sourceEl = findElement(source).shouldBe(Condition.visible);
                    final SelenideElement targetEl = findElement(target).shouldBe(Condition.visible);

                    SelenideElementFinder.scrollIntoViewIfNeeded(sourceEl);

                    final WebDriver driver = WebDriverRunner.getWebDriver();
                    new Actions(driver)
                            .moveToElement(sourceEl.getWrappedElement())
                            .clickAndHold()
                            .moveToElement(targetEl.getWrappedElement())
                            .pause(Duration.ofMillis(50))
                            .release()
                            .perform();

                    final String isDraggable = sourceEl.getAttribute("draggable");
                    if ("true".equalsIgnoreCase(isDraggable))
                    {
                        simulateHtml5DragAndDrop(driver, sourceEl.getWrappedElement(), targetEl.getWrappedElement());
                    }

                    final ObjectNode res = successNode("drag_to");
                    res.put("source", source);
                    res.put("target", target);
                    return ToolResult.success(call.callId(), res.toString());
                }
                catch (final Exception e)
                {
                    LOGGER.warn("Failed executing browser_drag_to from '{}' to '{}': {}", source, target, e.getMessage());
                    return ToolResult.error(call.callId(), errorNode("Failed dragging element to target: " + e.getMessage()).toString());
                }
            }
        };
    }

    private static AiTool createIncludeTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("path")
                .put("type", "string")
                .put("description", "Classpath or relative path to the YAML playbook file to include (e.g. 'playbooks/integration/includes/my_include.yaml')");
        final ArrayNode req = schema.putArray("required");
        req.add("path");

        final ToolDefinition def = new ToolDefinition("include", "Includes and executes steps from an external playbook file into the current execution flow", schema);
        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final JsonNode args = call.arguments();
                String path = null;
                if (args != null)
                {
                    if (args.hasNonNull("path") && !args.path("path").asText().isBlank())
                    {
                        path = args.path("path").asText().trim();
                    }
                    else if (args.hasNonNull("file") && !args.path("file").asText().isBlank())
                    {
                        path = args.path("file").asText().trim();
                    }
                    else if (args.hasNonNull("target") && !args.path("target").asText().isBlank())
                    {
                        path = args.path("target").asText().trim();
                    }
                }

                if (path == null || path.isEmpty())
                {
                    return ToolResult.error(call.callId(), errorNode("include requires a non-empty 'path' to the playbook file").toString());
                }

                ExecutionContext execCtx = ExecutionContext.getActiveContext();
                if (execCtx == null && context != null)
                {
                    execCtx = context.getVariable("neodymium.executionContext", ExecutionContext.class).orElse(null);
                }

                if (execCtx == null)
                {
                    return ToolResult.error(call.callId(), errorNode("No active ExecutionContext found to execute include for: " + path).toString());
                }

                try
                {
                    final IncludeAction includeAction = new IncludeAction(execCtx);
                    includeAction.execute(new Action("INCLUDE", path, "Include playbook " + path));
                    final ObjectNode resultNode = successNode("include");
                    resultNode.put("includedPath", path);
                    resultNode.put("message", "Successfully included playbook: " + path);
                    return ToolResult.success(call.callId(), resultNode.toString());
                }
                catch (final Exception e)
                {
                    LOGGER.error("Failed to include playbook '{}': {}", path, e.getMessage(), e);
                    return ToolResult.error(call.callId(), errorNode("Failed to include playbook '" + path + "': " + e.getMessage()).toString());
                }
            }
        };
    }

    /**
     * Simulates HTML5 Drag and Drop events (dragstart, dragover, drop, dragend) using a synthetic DataTransfer object.
     *
     * @param driver active WebDriver instance
     * @param source source draggable WebElement
     * @param target target dropzone WebElement
     */
    public static void simulateHtml5DragAndDrop(final WebDriver driver, final WebElement source, final WebElement target)
    {
        if (driver instanceof JavascriptExecutor js)
        {
            final String script = """
                const source = arguments[0];
                const target = arguments[1];
                if (!source || !target) return;
                
                let dataTransfer;
                try {
                    dataTransfer = new DataTransfer();
                } catch (e) {
                    dataTransfer = {
                        data: {},
                        setData: function(k, v) { this.data[k] = v; },
                        getData: function(k) { return this.data[k] || ''; },
                        clearData: function() { this.data = {}; },
                        types: ['text/plain'],
                        files: [],
                        items: [],
                        effectAllowed: 'all',
                        dropEffect: 'none'
                    };
                }
                
                function createEvent(type) {
                    let ev;
                    try {
                        ev = new DragEvent(type, {
                            bubbles: true,
                            cancelable: true,
                            dataTransfer: dataTransfer
                        });
                    } catch (e) {
                        ev = document.createEvent('CustomEvent');
                        ev.initCustomEvent(type, true, true, null);
                        ev.dataTransfer = dataTransfer;
                    }
                    return ev;
                }

                source.dispatchEvent(createEvent('dragstart'));
                target.dispatchEvent(createEvent('dragenter'));
                target.dispatchEvent(createEvent('dragover'));
                target.dispatchEvent(createEvent('drop'));
                source.dispatchEvent(createEvent('dragend'));

                function createMouseEvent(type, targetEl) {
                    const rect = targetEl.getBoundingClientRect();
                    const clientX = rect.left + rect.width / 2;
                    const clientY = rect.top + rect.height / 2;
                    const ev = new MouseEvent(type, {
                        bubbles: true,
                        cancelable: true,
                        view: window,
                        clientX: clientX,
                        clientY: clientY
                    });
                    targetEl.dispatchEvent(ev);
                }
                createMouseEvent('mousedown', source);
                createMouseEvent('mousemove', target);
                createMouseEvent('mouseup', target);
            """;
            try
            {
                js.executeScript(script, source, target);
            }
            catch (final Exception ignored)
            {
            }
        }
    }

    /**
     * Creates the {@code browser_get_network_failures} tool allowing agents to query captured
     * failed HTTP network requests (status &gt;= 400, aborts, CORS blocks).
     *
     * @return the network introspection tool
     */
    public static AiTool createGetNetworkFailuresTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("status_filter")
             .put("type", "string")
             .put("description", "Filter failures by status category: 'all_failures', '4xx', '5xx', or 'blocked' (default: 'all_failures')");
        props.putObject("limit")
             .put("type", "integer")
             .put("description", "Maximum number of failure entries to return (default: 20)");
        props.putObject("clear_buffer")
             .put("type", "boolean")
             .put("description", "Whether to drain the returned entries from the internal buffer (default: true)");

        final ToolDefinition def = new ToolDefinition(
            "browser_get_network_failures",
            "Queries captured network failures (HTTP 4xx, 5xx, or network aborts/CORS errors) since the last check",
            schema
        );

        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final JsonNode args = call.arguments();
                final String statusFilter = args.hasNonNull("status_filter") ? args.path("status_filter").asText() : "all_failures";
                final int limit = args.hasNonNull("limit") ? args.path("limit").asInt(20) : 20;
                final boolean clearBuffer = !args.hasNonNull("clear_buffer") || args.path("clear_buffer").asBoolean(true);

                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                final NetworkTrafficMonitor monitor = getNetworkTrafficMonitor();
                if (driver != null)
                {
                    monitor.attach(driver);
                    monitor.syncFromPerformanceApi(driver);
                }

                final List<NetworkFailure> failures = monitor.getFailures(statusFilter, limit, clearBuffer);

                final ObjectNode resultNode = successNode("browser_get_network_failures");
                resultNode.put("count", failures.size());
                final ArrayNode failuresArr = resultNode.putArray("failures");
                for (final NetworkFailure failure : failures)
                {
                    final ObjectNode entry = failuresArr.addObject();
                    entry.put("url", failure.url());
                    entry.put("statusCode", failure.statusCode());
                    entry.put("method", failure.method());
                    entry.put("error", failure.errorDescription());
                    entry.put("timestamp", failure.timestamp());
                }

                return ToolResult.success(call.callId(), resultNode.toString());
            }
        };
    }

    /**
     * Creates the {@code browser_get_console_errors} tool allowing agents to inspect captured
     * JavaScript console errors, warnings, and unhandled runtime exceptions.
     *
     * @return the console introspection tool
     */
    public static AiTool createGetConsoleErrorsTool()
    {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode props = schema.putObject("properties");
        props.putObject("min_level")
             .put("type", "string")
             .put("description", "Minimum severity level: 'SEVERE', 'WARNING', or 'INFO' (default: 'SEVERE')");
        props.putObject("limit")
             .put("type", "integer")
             .put("description", "Maximum number of log entries to return (default: 20)");
        props.putObject("clear_buffer")
             .put("type", "boolean")
             .put("description", "Whether to drain the returned entries from the internal buffer (default: true)");

        final ToolDefinition def = new ToolDefinition(
            "browser_get_console_errors",
            "Queries captured JavaScript console errors, warnings, and unhandled runtime exceptions",
            schema
        );

        return new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return def;
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                final JsonNode args = call.arguments();
                final String minLevel = args.hasNonNull("min_level") ? args.path("min_level").asText() : "SEVERE";
                final int limit = args.hasNonNull("limit") ? args.path("limit").asInt(20) : 20;
                final boolean clearBuffer = !args.hasNonNull("clear_buffer") || args.path("clear_buffer").asBoolean(true);

                final WebDriver driver = WebDriverRunner.hasWebDriverStarted() ? WebDriverRunner.getWebDriver() : null;
                final ConsoleLogMonitor monitor = getConsoleLogMonitor();
                if (driver != null)
                {
                    monitor.attach(driver);
                    monitor.syncFromW3cLogs(driver);
                }

                final List<ConsoleLogEntry> logs = monitor.getLogs(minLevel, limit, clearBuffer);

                final ObjectNode resultNode = successNode("browser_get_console_errors");
                resultNode.put("count", logs.size());
                final ArrayNode logsArr = resultNode.putArray("logs");
                for (final ConsoleLogEntry log : logs)
                {
                    final ObjectNode entry = logsArr.addObject();
                    entry.put("level", log.level());
                    entry.put("message", log.message());
                    entry.put("source", log.source());
                    entry.put("lineNumber", log.lineNumber());
                    if (log.stackTrace() != null)
                    {
                        entry.put("stackTrace", log.stackTrace());
                    }
                    entry.put("timestamp", log.timestamp());
                }

                return ToolResult.success(call.callId(), resultNode.toString());
            }
        };
    }
}

