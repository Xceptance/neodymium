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
package org.neodymium.ai.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.WebDriverRunner;
import com.codeborne.selenide.ex.UIAssertionError;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.PlaybookStepStatus;
import org.neodymium.ai.pipeline.ConclusiveFailureException;
import org.neodymium.ai.replay.PlaybookToolReplayer.HydrationWaitOutcome;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.SimpleToolContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolContext;
import org.neodymium.ai.tool.ToolDefinition;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;
import org.neodymium.ai.tool.browser.BrowserToolProvider;
import org.neodymium.ai.util.DomQuiescenceWatcher;
import org.neodymium.ai.util.DomQuiescenceWatcher.HydrationState;
import org.openqa.selenium.ElementNotInteractableException;
import org.openqa.selenium.InvalidElementStateException;

/**
 * Unit and headless browser tests for on-demand SPA hydration waiting in
 * {@link PlaybookToolReplayer}.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
final class PlaybookToolReplayerHydrationWaitTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private String previousBrowser;

    private Boolean previousHeadless;

    private Long previousSelenideTimeout;

    private HttpServer testServer;

    private ExecutorService serverExecutor;

    @AfterEach
    void tearDown()
    {
        Thread.interrupted();
        if (testServer != null)
        {
            testServer.stop(0);
            testServer = null;
        }
        if (serverExecutor != null)
        {
            serverExecutor.shutdownNow();
            serverExecutor = null;
        }
        if (WebDriverRunner.hasWebDriverStarted())
        {
            Selenide.closeWebDriver();
        }
        if (previousBrowser != null)
        {
            Configuration.browser = previousBrowser;
        }
        if (previousHeadless != null)
        {
            Configuration.headless = previousHeadless;
        }
        if (previousSelenideTimeout != null)
        {
            Configuration.timeout = previousSelenideTimeout;
        }
    }

    @Test
    void testReturnsAlreadyReadyWithoutSleepingWhenTargetIsReady()
    {
        final AtomicInteger sleeps = new AtomicInteger(0);
        final HydrationWaitOutcome outcome = PlaybookToolReplayer.waitForHydrationAndTarget(
                "#ready-btn",
                true,
                () -> HydrationState.IDLE,
                () -> true,
                () -> true,
                30_000L,
                250L,
                5_000L,
                System::currentTimeMillis,
                ms -> sleeps.incrementAndGet());

        assertEquals(HydrationWaitOutcome.ALREADY_READY, outcome);
        assertEquals(0, sleeps.get());
    }

    @Test
    void testFastExitWhenAlreadyHydratedAndTargetMissing()
    {
        final AtomicLong clock = new AtomicLong(1000L);
        final AtomicInteger sleeps = new AtomicInteger(0);

        final HydrationWaitOutcome outcome = PlaybookToolReplayer.waitForHydrationAndTarget(
                "#missing-btn",
                true,
                () -> HydrationState.IDLE,
                () -> false,
                () -> false,
                30_000L,
                250L,
                5_000L,
                clock::get,
                ms -> {
                    sleeps.incrementAndGet();
                    clock.addAndGet(ms);
                });

        assertEquals(HydrationWaitOutcome.NOT_READY, outcome, "Must return NOT_READY when page is idle and selector is missing");
        assertEquals(0, sleeps.get(), "Must exit immediately with zero sleeps when page is already hydrated");
    }

    @Test
    void testWaitsThroughHydrationAndDisabledToEnabledTransition()
    {
        final AtomicLong clock = new AtomicLong(0L);
        final HydrationState hydrating = new HydrationState(true, 1, false, true, false);

        // 0..2000ms: hydrating & unmounted; 2000..3000ms: mounted but disabled; >=3000ms: enabled
        final HydrationWaitOutcome outcome = PlaybookToolReplayer.waitForHydrationAndTarget(
                "button[aria-label='Add to cart']",
                true,
                () -> clock.get() < 2000L ? hydrating : HydrationState.IDLE,
                () -> clock.get() >= 3000L,
                () -> clock.get() >= 2000L,
                30_000L,
                250L,
                5_000L,
                clock::get,
                clock::addAndGet);

        assertEquals(HydrationWaitOutcome.BECAME_READY, outcome, "Must return BECAME_READY once selector mounts and enables");
        assertEquals(3000L, clock.get(), "Should exit immediately when element becomes enabled");
    }

    @Test
    void testMountedDisabledDuringLongHydrationStillGetsPostHydrationReadinessGrace()
    {
        final AtomicLong clock = new AtomicLong(0L);
        final HydrationState hydrating = new HydrationState(true, 1, false, false, false);

        // Mounts disabled at 1000ms while same-origin API call runs until 7000ms; enables at 9000ms (2s after hydration settles)
        final HydrationWaitOutcome outcome = PlaybookToolReplayer.waitForHydrationAndTarget(
                "#add-to-cart",
                true,
                () -> clock.get() < 7000L ? hydrating : HydrationState.IDLE,
                () -> clock.get() >= 9000L,
                () -> clock.get() >= 1000L,
                30_000L,
                250L,
                5_000L,
                clock::get,
                clock::addAndGet);

        assertEquals(HydrationWaitOutcome.BECAME_READY, outcome,
                "Element mounted disabled during hydration must still receive full readinessTimeoutMs after hydration settles");
        assertEquals(9000L, clock.get());
    }

    @Test
    void testMountedDisabledDuringApiCallWithTrailingSpinnerGetsFullReadinessGrace()
    {
        final AtomicLong clock = new AtomicLong(0L);
        final HydrationState apiInFlight = new HydrationState(true, 1, true, false, false);
        final HydrationState trailingSpinnerOnly = new HydrationState(true, 0, true, false, false);

        // Mounts disabled at 1000ms while API call runs until 7000ms; trailing spinner stays visible until 8000ms when button enables
        final HydrationWaitOutcome outcome = PlaybookToolReplayer.waitForHydrationAndTarget(
                "#add-to-cart",
                true,
                () -> clock.get() < 7000L ? apiInFlight : trailingSpinnerOnly,
                () -> clock.get() >= 8000L,
                () -> clock.get() >= 1000L,
                30_000L,
                250L,
                5_000L,
                clock::get,
                clock::addAndGet);

        assertEquals(HydrationWaitOutcome.BECAME_READY, outcome,
                "Zero-network readiness timer must start only after sameOriginActiveRequests drops to 0");
        assertEquals(8000L, clock.get());
    }

    @Test
    void testEarlyExitAfterHydrationSettlesWithoutSelector()
    {
        final AtomicLong clock = new AtomicLong(0L);
        final HydrationState hydrating = new HydrationState(true, 1, true, false, false);

        // Hydration finishes at 1000ms, but selector never appears -> must exit after ~500ms grace, not 30s
        final HydrationWaitOutcome outcome = PlaybookToolReplayer.waitForHydrationAndTarget(
                "#removed-selector",
                true,
                () -> clock.get() < 1000L ? hydrating : HydrationState.IDLE,
                () -> false,
                () -> false,
                30_000L,
                250L,
                5_000L,
                clock::get,
                clock::addAndGet);

        assertEquals(HydrationWaitOutcome.NOT_READY, outcome, "Must return NOT_READY when hydration finishes without selector mounting");
        assertTrue(clock.get() <= 2000L, "Must exit early after hydration settles instead of burning full 30s timeout, actual=" + clock.get());
    }

    @Test
    void testWaitsForMountedDisabledButtonEvenWhenPageAlreadyIdle()
    {
        final AtomicLong clock = new AtomicLong(0L);

        final HydrationWaitOutcome outcome = PlaybookToolReplayer.waitForHydrationAndTarget(
                "#submit-btn",
                true,
                () -> HydrationState.IDLE,
                () -> clock.get() >= 750L,
                () -> true,
                30_000L,
                250L,
                5_000L,
                clock::get,
                clock::addAndGet);

        assertEquals(HydrationWaitOutcome.BECAME_READY, outcome,
                "Must wait up to readinessTimeoutMs when element is already mounted but temporarily disabled");
        assertEquals(750L, clock.get());
    }

    @Test
    void testInterruptedThreadExitsImmediatelyWithoutBusySpin()
    {
        final AtomicInteger polls = new AtomicInteger(0);
        final HydrationState hydrating = new HydrationState(true, 1, false, true, false);

        final HydrationWaitOutcome outcome = PlaybookToolReplayer.waitForHydrationAndTarget(
                "#slow-btn",
                true,
                () -> {
                    polls.incrementAndGet();
                    return hydrating;
                },
                () -> false,
                () -> false,
                30_000L,
                250L,
                5_000L,
                System::currentTimeMillis,
                ms -> Thread.currentThread().interrupt());

        assertEquals(HydrationWaitOutcome.NOT_READY, outcome);
        assertTrue(Thread.interrupted(), "Interrupt status must remain preserved on exit");
        assertEquals(1, polls.get(), "Must exit immediately on interruption without busy-spinning");
    }

    @Test
    void testDisabledWhenTimeoutZeroOrNegative()
    {
        final AtomicBoolean probeCalled = new AtomicBoolean(false);
        final HydrationWaitOutcome outcome = PlaybookToolReplayer.waitForHydrationAndTarget(
                "#btn",
                true,
                () -> {
                    probeCalled.set(true);
                    return new HydrationState(true, 1, false, true, false);
                },
                () -> false,
                () -> false,
                0L,
                250L,
                5_000L,
                System::currentTimeMillis,
                ms -> { });

        assertEquals(HydrationWaitOutcome.NOT_READY, outcome);
        assertFalse(probeCalled.get(), "Must not probe hydration when hydrationTimeoutMs <= 0");
    }

    @Test
    void testRecoverableElementFailureDoesNotMatchTextMismatchUiAssertionError()
    {
        final UIAssertionError textMismatchWithDisabledWord = createUiAssertionError(
                "Element should have text \"Account is disabled\" {#status}\nActual value: text=\"Active\"");
        assertFalse(PlaybookToolReplayer.isRecoverableElementFailure(textMismatchWithDisabledWord),
                "Text mismatch UIAssertionError containing 'is disabled' in payload must NOT be treated as recoverable");

        final UIAssertionError enabledFailure = createUiAssertionError(
                "Element should be enabled {#add-to-cart}\nActual value: disabled");
        assertTrue(PlaybookToolReplayer.isRecoverableElementFailure(enabledFailure),
                "Element should be enabled UIAssertionError must be treated as recoverable");

        final UIAssertionError clickableFailure = createUiAssertionError(
                "Element should be clickable: interactable and enabled {#add-to-cart}\nActual value: disabled");
        assertTrue(PlaybookToolReplayer.isRecoverableElementFailure(clickableFailure),
                "Selenide 7 Element should be clickable must be treated as recoverable");

        final UIAssertionError editableFailure = createUiAssertionError(
                "Element should be editable {#email}\nActual value: disabled");
        assertTrue(PlaybookToolReplayer.isRecoverableElementFailure(editableFailure),
                "Selenide 7 Element should be editable must be treated as recoverable");

        final UIAssertionError wrappedNotInteractable = new UIAssertionError(
                "Custom wrapper failure",
                new ElementNotInteractableException("element not interactable"))
        {
        };
        assertTrue(PlaybookToolReplayer.isRecoverableElementFailure(wrappedNotInteractable),
                "UIAssertionError wrapping ElementNotInteractableException must be treated as recoverable");

        assertTrue(PlaybookToolReplayer.isRecoverableElementFailure(
                new InvalidElementStateException("invalid element state: Element must be user-editable in order to clear it.")),
                "Selenium InvalidElementStateException must be treated as recoverable");

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "#status");
        final ToolCall assertCall = new ToolCall("c-err", "assert_text", args);
        final ToolResult textMismatchError = ToolResult.error("c-err",
                "{\"error\":\"Element should have text \\\"Account is disabled\\\" {#status}\\nActual value: Active\"}");
        assertFalse(PlaybookToolReplayer.isRecoverableToolErrorResult(assertCall, textMismatchError),
                "ToolResult.ERROR for text mismatch containing 'is disabled' must NOT be treated as recoverable");

        final ToolResult notFoundError = ToolResult.error("c-err",
                "{\"error\":\"Element not found {#status}\"}");
        assertTrue(PlaybookToolReplayer.isRecoverableToolErrorResult(assertCall, notFoundError),
                "ToolResult.ERROR for Element not found must be treated as recoverable");

        final ToolResult disabledCheckError = ToolResult.error("c-err",
                "{\"error\":\"Element is disabled and cannot be checked: #terms\"}");
        assertTrue(PlaybookToolReplayer.isRecoverableToolErrorResult(assertCall, disabledCheckError),
                "ToolResult.ERROR for Element is disabled must be treated as recoverable");
    }

    private static UIAssertionError createUiAssertionError(final String message)
    {
        return new UIAssertionError(message)
        {
        };
    }

    @Test
    void testFailingTextAssertionExecutesExactlyOnceWithoutRetry()
    {
        final AtomicInteger invocations = new AtomicInteger(0);
        final ToolRegistry registry = new ToolRegistry();
        registry.register(new AiTool()
        {
            @Override
            public ToolDefinition getDefinition()
            {
                return new ToolDefinition("assert_text", "Asserts text", MAPPER.createObjectNode());
            }

            @Override
            public ToolResult execute(final ToolCall call, final ToolContext context)
            {
                invocations.incrementAndGet();
                throw createUiAssertionError("Element should have text \"Expected\" {#title}\nActual value: text=\"Actual\"");
            }
        });

        final SimpleToolContext context = new SimpleToolContext(registry);
        context.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_WITH_HEALING);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "#title");
        args.put("expected", "Expected");
        final PlaybookStep step = new PlaybookStep();
        step.setInstruction("Verify title text");
        step.setSchemaVersion(PlaybookStep.CURRENT_SCHEMA_VERSION);
        step.setToolCalls(List.of(new ToolCall("c1", "assert_text", args)));

        assertThrows(ConclusiveFailureException.class, () -> PlaybookToolReplayer.replayStep(step, registry, context));
        assertEquals(1, invocations.get(), "Failing text assertion must fail fast and execute exactly once");
    }

    @Test
    void testReplayWaitsForSlowSpaHydrationAndDisabledButtonWithoutHealing() throws Exception
    {
        serverExecutor = Executors.newCachedThreadPool();
        testServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        testServer.setExecutor(serverExecutor);
        testServer.createContext("/pdp", exchange -> {
            final String html = """
                <!DOCTYPE html>
                <html>
                <head><title>Slow SPA PDP</title></head>
                <body>
                  <main><div class="skeleton" style="height:24px;"></div></main>
                  <script>
                    window.__clicked = false;
                    fetch('/api/pdp-data').then(function(r) { return r.json(); }).then(function() {
                        var main = document.querySelector('main');
                        main.innerHTML = '<button id="add-to-cart" disabled>Add to cart</button>';
                        var btn = document.getElementById('add-to-cart');
                        btn.addEventListener('click', function() { window.__clicked = true; });
                        setTimeout(function() { btn.removeAttribute('disabled'); }, 500);
                    });
                  </script>
                </body>
                </html>
                """;
            final byte[] body = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            try (final OutputStream os = exchange.getResponseBody())
            {
                os.write(body);
            }
        });
        testServer.createContext("/api/pdp-data", exchange -> {
            try
            {
                Thread.sleep(1000L);
            }
            catch (final InterruptedException ignored)
            {
                Thread.currentThread().interrupt();
            }
            final byte[] body = "{\"sku\":\"123\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (final OutputStream os = exchange.getResponseBody())
            {
                os.write(body);
            }
        });
        testServer.start();
        final String baseUrl = "http://127.0.0.1:" + testServer.getAddress().getPort();

        previousBrowser = Configuration.browser;
        previousHeadless = Configuration.headless;
        previousSelenideTimeout = Configuration.timeout;
        Configuration.browser = "chrome";
        Configuration.headless = true;
        // Short Selenide timeout so initial click would fail without on-demand SPA hydration wait
        Configuration.timeout = 400L;

        // Open blank page first and register early CDP tracker, then navigate to slow SPA PDP
        Selenide.open("about:blank");
        DomQuiescenceWatcher.installTracker();
        Selenide.open(baseUrl + "/pdp");

        final ToolRegistry registry = new ToolRegistry();
        BrowserToolProvider.registerBrowserTools(registry);
        final SimpleToolContext context = new SimpleToolContext(registry);
        context.setVariable("neodymium.executionMode", ExecutionMode.REPLAY_WITH_HEALING);

        final ObjectNode clickArgs = MAPPER.createObjectNode();
        clickArgs.put("selector", "#add-to-cart");
        final ToolCall clickCall = new ToolCall("call-1", "click", clickArgs);

        final PlaybookStep step = new PlaybookStep();
        step.setInstruction("Click add to cart button.");
        step.setSchemaVersion(PlaybookStep.CURRENT_SCHEMA_VERSION);
        step.setToolCalls(List.of(clickCall));

        final ToolResult result = PlaybookToolReplayer.replayStep(step, registry, context);
        assertEquals(ToolResult.Status.SUCCESS, result.status());
        assertEquals(PlaybookStepStatus.SUCCESS, step.getStatus(), "Step must succeed on original selector without marking HEALED");
        assertEquals(Boolean.TRUE, Selenide.executeJavaScript("return window.__clicked === true;"),
                "Recorded #add-to-cart button click handler must have fired after hydration + enablement");
    }
}
