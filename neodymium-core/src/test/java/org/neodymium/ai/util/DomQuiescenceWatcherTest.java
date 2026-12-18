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
package org.neodymium.ai.util;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.WebDriverRunner;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.util.DomQuiescenceWatcher.HydrationState;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WrapsDriver;
import org.openqa.selenium.bidi.BiDi;
import org.openqa.selenium.bidi.HasBiDi;
import org.openqa.selenium.chromium.HasCdp;

/**
 * Unit and browser tests verifying {@link DomQuiescenceWatcher} utility contract, safety guards,
 * early CDP preload registration, same-origin network filtering, and framework-agnostic hydration
 * state probing.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
final class DomQuiescenceWatcherTest
{
    private String previousBrowser;

    private Boolean previousHeadless;

    private HttpServer testServer;

    private HttpServer crossOriginServer;

    private ExecutorService serverExecutor;

    @AfterEach
    void tearDown()
    {
        if (testServer != null)
        {
            testServer.stop(0);
            testServer = null;
        }
        if (crossOriginServer != null)
        {
            crossOriginServer.stop(0);
            crossOriginServer = null;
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
    }

    @Test
    void testUtilityClassProperties() throws Exception
    {
        final Constructor<DomQuiescenceWatcher> constructor = DomQuiescenceWatcher.class.getDeclaredConstructor();
        assertTrue(Modifier.isPrivate(constructor.getModifiers()), "Constructor must be private");

        constructor.setAccessible(true);
        final DomQuiescenceWatcher instance = constructor.newInstance();
        assertTrue(instance instanceof DomQuiescenceWatcher);
    }

    @Test
    void testInstallTrackerWithoutBrowser()
    {
        assertDoesNotThrow(() -> DomQuiescenceWatcher.installTracker());
    }

    @Test
    void testProbeHydrationStateWithoutBrowser()
    {
        final HydrationState state = DomQuiescenceWatcher.probeHydrationState();
        assertEquals(HydrationState.IDLE, state);
        assertFalse(state.hydrating());
    }

    @Test
    void testWaitForDomQuietWithoutBrowser()
    {
        assertDoesNotThrow(() -> DomQuiescenceWatcher.waitForDomQuiet());
        assertDoesNotThrow(() -> DomQuiescenceWatcher.waitForDomQuiet(Duration.ofMillis(200), Duration.ofMillis(50)));
        assertDoesNotThrow(() -> DomQuiescenceWatcher.waitForDomQuiet(null, null));
    }

    @Test
    void testEnsureEarlyTrackerRegisteredCdpIsIdempotentPerTabAndRecoversFromTransientFailure()
    {
        final AtomicInteger cdpCalls = new AtomicInteger(0);
        final AtomicBoolean failNext = new AtomicBoolean(true);
        final AtomicReference<String> activeHandle = new AtomicReference<>("tab-1");

        final WebDriver cdpDriver = (WebDriver) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { WebDriver.class, HasCdp.class },
                (proxy, method, args) -> {
                    if ("getWindowHandle".equals(method.getName()))
                    {
                        return activeHandle.get();
                    }
                    if ("executeCdpCommand".equals(method.getName())
                            && args != null && args.length >= 2
                            && "Page.addScriptToEvaluateOnNewDocument".equals(args[0]))
                    {
                        cdpCalls.incrementAndGet();
                        if (failNext.getAndSet(false))
                        {
                            throw new RuntimeException("Transient CDP target not ready");
                        }
                        return Map.of("identifier", "1");
                    }
                    if ("hashCode".equals(method.getName()))
                    {
                        return System.identityHashCode(proxy);
                    }
                    if ("equals".equals(method.getName()))
                    {
                        return proxy == args[0];
                    }
                    return null;
                });

        final WebDriver wrapped = (WebDriver) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { WebDriver.class, WrapsDriver.class },
                (proxy, method, args) -> {
                    if ("getWindowHandle".equals(method.getName()))
                    {
                        return activeHandle.get();
                    }
                    if ("getWrappedDriver".equals(method.getName()))
                    {
                        return cdpDriver;
                    }
                    if ("hashCode".equals(method.getName()))
                    {
                        return System.identityHashCode(proxy);
                    }
                    if ("equals".equals(method.getName()))
                    {
                        return proxy == args[0];
                    }
                    return null;
                });

        // First attempt fails transiently -> must not poison future attempts
        assertFalse(DomQuiescenceWatcher.ensureEarlyTrackerRegistered(wrapped), "Transient failure must return false");
        // Second attempt on tab-1 succeeds
        assertTrue(DomQuiescenceWatcher.ensureEarlyTrackerRegistered(wrapped), "Retry after transient failure must succeed");
        // Repeated call on tab-1 via unwrapped driver is a no-op
        assertFalse(DomQuiescenceWatcher.ensureEarlyTrackerRegistered(cdpDriver), "Repeated registration on same tab must be a no-op");
        assertEquals(2, cdpCalls.get());

        // Switching to a new tab (tab-2) must register CDP preload script on the new target
        activeHandle.set("tab-2");
        assertTrue(DomQuiescenceWatcher.ensureEarlyTrackerRegistered(wrapped), "New window handle must register CDP preload script");
        assertFalse(DomQuiescenceWatcher.ensureEarlyTrackerRegistered(wrapped), "Second call on tab-2 must be a no-op");
        assertEquals(3, cdpCalls.get());
    }

    @Test
    void testEnsureEarlyTrackerRegisteredBidiIdempotentAndFallbackAfterCdpFailures()
    {
        final AtomicInteger bidiOnlyCalls = new AtomicInteger(0);
        final AtomicBoolean failBidiOnce = new AtomicBoolean(true);
        final WebDriver bidiDriver = (WebDriver) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { WebDriver.class, HasBiDi.class },
                (proxy, method, args) -> {
                    if ("getBiDi".equals(method.getName()))
                    {
                        return (BiDi) null;
                    }
                    if ("hashCode".equals(method.getName()))
                    {
                        return System.identityHashCode(proxy);
                    }
                    if ("equals".equals(method.getName()))
                    {
                        return proxy == args[0];
                    }
                    return null;
                });

        final Consumer<WebDriver> transientBidiRegistrar = driver -> {
            bidiOnlyCalls.incrementAndGet();
            if (failBidiOnce.getAndSet(false))
            {
                throw new RuntimeException("Transient BiDi failure");
            }
        };

        assertFalse(DomQuiescenceWatcher.ensureEarlyTrackerRegistered(bidiDriver, transientBidiRegistrar),
                "Transient BiDi failure must return false");
        assertTrue(DomQuiescenceWatcher.ensureEarlyTrackerRegistered(bidiDriver, transientBidiRegistrar),
                "BiDi retry after transient failure must succeed");
        assertFalse(DomQuiescenceWatcher.ensureEarlyTrackerRegistered(bidiDriver, transientBidiRegistrar),
                "Repeated BiDi registration must be an idempotent no-op");
        assertEquals(2, bidiOnlyCalls.get());

        // Driver supporting both CDP and BiDi: once CDP reaches MAX_EARLY_REGISTRATION_FAILURES (2),
        // subsequent attempts must fall back cleanly to BiDi preload registration.
        final AtomicInteger cdpFailures = new AtomicInteger(0);
        final AtomicInteger fallbackBidiCalls = new AtomicInteger(0);
        final WebDriver dualDriver = (WebDriver) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { WebDriver.class, HasCdp.class, HasBiDi.class },
                (proxy, method, args) -> {
                    if ("getWindowHandle".equals(method.getName()))
                    {
                        return "tab-dual";
                    }
                    if ("executeCdpCommand".equals(method.getName()))
                    {
                        cdpFailures.incrementAndGet();
                        throw new RuntimeException("CDP command unsupported on target");
                    }
                    if ("hashCode".equals(method.getName()))
                    {
                        return System.identityHashCode(proxy);
                    }
                    if ("equals".equals(method.getName()))
                    {
                        return proxy == args[0];
                    }
                    return null;
                });

        final Consumer<WebDriver> fallbackBidiRegistrar = driver -> fallbackBidiCalls.incrementAndGet();
        assertFalse(DomQuiescenceWatcher.ensureEarlyTrackerRegistered(dualDriver, fallbackBidiRegistrar),
                "1st CDP failure must return false before exhausting failure cap");
        assertFalse(DomQuiescenceWatcher.ensureEarlyTrackerRegistered(dualDriver, fallbackBidiRegistrar),
                "2nd CDP failure must return false while reaching failure cap");
        assertEquals(2, cdpFailures.get());
        assertEquals(0, fallbackBidiCalls.get());

        assertTrue(DomQuiescenceWatcher.ensureEarlyTrackerRegistered(dualDriver, fallbackBidiRegistrar),
                "3rd attempt after exhausting CDP failure cap must fall back to BiDi");
        assertFalse(DomQuiescenceWatcher.ensureEarlyTrackerRegistered(dualDriver, fallbackBidiRegistrar),
                "Subsequent attempt after BiDi fallback succeeded must be a no-op");
        assertEquals(2, cdpFailures.get());
        assertEquals(1, fallbackBidiCalls.get());
    }

    @Test
    void testBareFetchCallAfterInstallingTracker()
    {
        assertBareFetchSucceeds(DomQuiescenceWatcher::installTracker);
    }

    @Test
    void testBareFetchCallAfterWaitForDomQuiet()
    {
        assertBareFetchSucceeds(() -> DomQuiescenceWatcher.waitForDomQuiet(Duration.ofMillis(50), Duration.ofMillis(10)));
    }

    @Test
    void testProbeHydrationStateSemanticSignals()
    {
        openHeadlessChrome("data:text/html;charset=utf-8,"
                + "<html><body><main><div class='skeleton'></div></main></body></html>");

        final HydrationState emptyMainState = DomQuiescenceWatcher.probeHydrationState();
        assertTrue(emptyMainState.hydrating(), "Empty <main> skeleton must report hydrating=true");
        assertTrue(emptyMainState.mainLandmarkUnpopulated(), "Empty <main> must report mainLandmarkUnpopulated=true");
        assertFalse(emptyMainState.loadingIndicatorVisible());

        // Hidden CSRF input and display:none placeholder image inside skeleton <main> must still count as unpopulated
        Selenide.executeJavaScript("""
            var main = document.querySelector('main');
            main.innerHTML = '<input type="hidden" name="csrf" value="abc">'
                + '<div style="display:none"><img src="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw=="></div>';
            """);
        final HydrationState hiddenNodesOnlyMainState = DomQuiescenceWatcher.probeHydrationState();
        assertTrue(hiddenNodesOnlyMainState.hydrating(),
                "<main> with only hidden input and display:none media must report hydrating=true");
        assertTrue(hiddenNodesOnlyMainState.mainLandmarkUnpopulated(),
                "<main> with only hidden input and display:none media must report mainLandmarkUnpopulated=true");

        // Populate <main> with <svg> only (media/chart page) + determinate progressbar (aria-valuenow="60")
        // + opacity:0 ancestor spinner + display:none ancestor empty <main> -> must all be IDLE
        Selenide.executeJavaScript("""
            var main = document.querySelector('main');
            main.innerHTML = '<svg width="50" height="50"></svg>'
                + '<div role="progressbar" aria-valuenow="60" style="width:100px;height:10px;"></div>'
                + '<div role="progressbar" style="display:none"></div>'
                + '<div style="opacity:0"><div role="progressbar" style="width:40px;height:10px;"></div></div>'
                + '<div style="display:none"><main></main></div>';
            """);
        final HydrationState populatedWithDeterminateBar = DomQuiescenceWatcher.probeHydrationState();
        assertFalse(populatedWithDeterminateBar.hydrating(),
                "Populated <main> with <svg>, determinate progressbar, opacity:0 ancestor spinner, and display:none empty <main> must be idle");
        assertFalse(populatedWithDeterminateBar.loadingIndicatorVisible());
        assertFalse(populatedWithDeterminateBar.mainLandmarkUnpopulated());

        // Verify IIFE isolation: INSTALL_TRACKER_SCRIPT evaluated globally via indirect eval must not leak vars onto window
        final Boolean leakedGlobal = Selenide.executeJavaScript(
                "(0, eval)(arguments[0]); return (typeof window.origFetch !== 'undefined' || typeof window.origOpen !== 'undefined');",
                DomQuiescenceWatcher.INSTALL_TRACKER_SCRIPT);
        assertEquals(Boolean.FALSE, leakedGlobal, "INSTALL_TRACKER_SCRIPT must not leak var bindings onto global window");

        // Indeterminate visible progressbar (no aria-valuenow) -> must report hydrating
        Selenide.executeJavaScript("""
            var bar = document.createElement('div');
            bar.setAttribute('role', 'progressbar');
            bar.style.width = '40px';
            bar.style.height = '10px';
            document.body.appendChild(bar);
            """);
        final HydrationState indeterminateBarState = DomQuiescenceWatcher.probeHydrationState();
        assertTrue(indeterminateBarState.hydrating(), "Visible indeterminate [role='progressbar'] must report hydrating=true");
        assertTrue(indeterminateBarState.loadingIndicatorVisible());

        // Remove indeterminate bar and add visible [aria-busy="true"] -> must report hydrating
        Selenide.executeJavaScript("""
            document.querySelectorAll('[role="progressbar"]').forEach(function(el) { el.remove(); });
            var busy = document.createElement('div');
            busy.setAttribute('aria-busy', 'true');
            busy.style.width = '40px';
            busy.style.height = '40px';
            document.body.appendChild(busy);
            """);
        final HydrationState visibleBusyState = DomQuiescenceWatcher.probeHydrationState();
        assertTrue(visibleBusyState.hydrating(), "Visible [aria-busy='true'] must report hydrating=true");
        assertTrue(visibleBusyState.loadingIndicatorVisible());
    }

    @Test
    void testSameOriginNonBeaconFetchAndXhrTracking() throws Exception
    {
        final CountDownLatch fetchStarted = new CountDownLatch(1);
        final CountDownLatch releaseFetch = new CountDownLatch(1);
        final CountDownLatch xhrStarted = new CountDownLatch(1);
        final CountDownLatch releaseXhr = new CountDownLatch(1);
        final CountDownLatch crossOriginStarted = new CountDownLatch(1);
        final CountDownLatch releaseCrossOrigin = new CountDownLatch(1);

        serverExecutor = Executors.newCachedThreadPool();

        testServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        testServer.setExecutor(serverExecutor);
        testServer.createContext("/page", exchange -> {
            final byte[] body = "<html><body><main><button id='ok'>OK</button></main></body></html>".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            try (final OutputStream os = exchange.getResponseBody())
            {
                os.write(body);
            }
        });
        testServer.createContext("/api/ignored", exchange -> {
            final byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (final OutputStream os = exchange.getResponseBody())
            {
                os.write(body);
            }
        });
        testServer.createContext("/api/slow-fetch", exchange -> {
            fetchStarted.countDown();
            awaitQuietly(releaseFetch);
            final byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (final OutputStream os = exchange.getResponseBody())
            {
                os.write(body);
            }
        });
        testServer.createContext("/api/slow-xhr", exchange -> {
            xhrStarted.countDown();
            awaitQuietly(releaseXhr);
            final byte[] body = "{\"xhr\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (final OutputStream os = exchange.getResponseBody())
            {
                os.write(body);
            }
        });
        testServer.start();

        crossOriginServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        crossOriginServer.setExecutor(serverExecutor);
        crossOriginServer.createContext("/analytics", exchange -> {
            crossOriginStarted.countDown();
            awaitQuietly(releaseCrossOrigin);
            final byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, body.length);
            try (final OutputStream os = exchange.getResponseBody())
            {
                os.write(body);
            }
        });
        crossOriginServer.start();

        final String baseUrl = "http://127.0.0.1:" + testServer.getAddress().getPort();
        final String crossOriginUrl = "http://127.0.0.1:" + crossOriginServer.getAddress().getPort() + "/analytics";

        openHeadlessChrome(baseUrl + "/page");
        DomQuiescenceWatcher.installTracker();

        // 1. Keepalive beacon, SSE fetch, and cross-origin fetch must NOT increment sameOriginActive
        Selenide.executeJavaScript("""
            fetch('/api/ignored', { keepalive: true }).catch(function() {});
            fetch('/api/ignored', { headers: { Accept: 'text/event-stream' } }).catch(function() {});
            window.__crossFetch = fetch(arguments[0]).catch(function() {});
            """, crossOriginUrl);
        assertTrue(crossOriginStarted.await(5, TimeUnit.SECONDS), "Cross-origin fetch should reach analytics server");

        final HydrationState duringCrossOrigin = DomQuiescenceWatcher.probeHydrationState();
        assertEquals(0, duringCrossOrigin.sameOriginActiveRequests(),
                "Keepalive beacons, SSE, and cross-origin fetches must not increment sameOriginActive");
        assertFalse(duringCrossOrigin.hydrating(), "Cross-origin analytics request must not trigger hydrating=true");
        releaseCrossOrigin.countDown();

        // 2. Same-origin fetch MUST increment sameOriginActive while in flight
        Selenide.executeJavaScript("window.__testFetch = fetch('/api/slow-fetch');");
        assertTrue(fetchStarted.await(5, TimeUnit.SECONDS), "Slow same-origin fetch should reach server");

        final HydrationState duringFetch = DomQuiescenceWatcher.probeHydrationState();
        assertTrue(duringFetch.hydrating(), "In-flight same-origin fetch must report hydrating=true");
        assertEquals(1, duringFetch.sameOriginActiveRequests(), "sameOriginActiveRequests should be 1 while fetch is in flight");

        releaseFetch.countDown();
        Selenide.executeAsyncJavaScript("var done = arguments[arguments.length - 1]; window.__testFetch.finally(function() { done(true); });");

        // 3. Same-origin XHR MUST increment sameOriginActive, and calling open() mid-flight must not leak counters
        Selenide.executeJavaScript("""
            window.__testXhr = new XMLHttpRequest();
            window.__testXhr.open('GET', '/api/slow-xhr', true);
            window.__testXhr.send();
            """);
        assertTrue(xhrStarted.await(5, TimeUnit.SECONDS), "Slow same-origin XHR should reach server");

        final HydrationState duringXhr = DomQuiescenceWatcher.probeHydrationState();
        assertTrue(duringXhr.hydrating(), "In-flight same-origin XHR must report hydrating=true");
        assertEquals(1, duringXhr.sameOriginActiveRequests());

        // Re-open the in-flight XHR (aborts previous request) -> counter must drop cleanly back to 0 without leaking
        Selenide.executeJavaScript("window.__testXhr.open('GET', '/api/ignored', true);");
        releaseXhr.countDown();

        final HydrationState afterXhrReopen = DomQuiescenceWatcher.probeHydrationState();
        assertEquals(0, afterXhrReopen.sameOriginActiveRequests(),
                "Re-opening an in-flight XHR must decrement sameOriginActive cleanly without leaking");
        assertFalse(afterXhrReopen.hydrating());
    }

    private static void awaitQuietly(final CountDownLatch latch)
    {
        try
        {
            latch.await(5, TimeUnit.SECONDS);
        }
        catch (final InterruptedException ignored)
        {
            Thread.currentThread().interrupt();
        }
    }

    private void openHeadlessChrome(final String url)
    {
        previousBrowser = Configuration.browser;
        previousHeadless = Configuration.headless;
        Configuration.browser = "chrome";
        Configuration.headless = true;
        Selenide.open(url);
    }

    private void assertBareFetchSucceeds(final Runnable trackerPreparationAction)
    {
        previousBrowser = Configuration.browser;
        previousHeadless = Configuration.headless;
        Configuration.browser = "firefox";
        Configuration.headless = true;
        Selenide.open("data:text/html;charset=utf-8,<html><head><title>Test</title></head><body></body></html>");

        trackerPreparationAction.run();

        final String result = Selenide.executeAsyncJavaScript("""
            var done = arguments[arguments.length - 1];
            (async function() {
                try {
                    await fetch('data:text/plain,ok');
                    done('SUCCESS');
                } catch (err) {
                    done('ERROR [' + navigator.userAgent + ']: ' + err.name + ' - ' + err.message);
                }
            })();
            """);

        assertEquals("SUCCESS", result,
                     "Bare fetch() call must succeed after tracker preparation");
    }
}
