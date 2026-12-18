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

import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.WebDriverRunner;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.neodymium.ai.tool.browser.BrowserToolProvider;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WrapsDriver;
import org.openqa.selenium.bidi.HasBiDi;
import org.openqa.selenium.bidi.module.Script;
import org.openqa.selenium.chromium.HasCdp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Universal, framework-agnostic DOM quiescence and SPA hydration watcher.
 * <p>
 * Monitors in-browser DOM mutations via {@code MutationObserver}, active {@code fetch} and
 * {@code XMLHttpRequest} network calls (tracking same-origin, non-beacon, non-SSE requests
 * from document creation via CDP/BiDi preload scripts when supported), semantic loading indicators
 * ({@code [aria-busy="true"]}, indeterminate {@code [role="progressbar"]}), and unpopulated main
 * landmarks ({@code <main>}, {@code [role="main"]}), and flushes rendering queues via double
 * {@code requestAnimationFrame}. Never relies on SUT-specific framework hooks (such as HTMX,
 * React, Angular, or Vue).
 * </p>
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public final class DomQuiescenceWatcher
{
    private static final Logger LOGGER = LoggerFactory.getLogger(DomQuiescenceWatcher.class);

    private static final Duration DEFAULT_MAX_TIMEOUT = Duration.ofMillis(1500);

    private static final Duration DEFAULT_QUIET_PERIOD = Duration.ofMillis(150);

    private static final int MAX_WRAPPER_DEPTH = 10;

    private static final int MAX_EARLY_REGISTRATION_FAILURES = 2;

    private static final int REGISTERED_SENTINEL = -1;

    private static final String BIDI_REGISTRATION_KEY = "__bidi__";

    /**
     * Per-driver preload registration state keyed by unwrapped {@link WebDriver}.
     * Inner map keys are {@code "cdp:<windowHandle>"} (target-scoped) or {@code "__bidi__"}
     * (session-scoped); values are {@link #REGISTERED_SENTINEL} when registered or the count
     * of failed attempts (capped at {@link #MAX_EARLY_REGISTRATION_FAILURES}).
     */
    private static final Map<WebDriver, Map<String, Integer>> EARLY_TRACKER_STATE =
            Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Snapshot of framework-agnostic SPA hydration signals on the active document.
     *
     * @param hydrating               {@code true} if any hydration signal indicates the page is still loading
     * @param sameOriginActiveRequests number of in-flight same-origin non-beacon {@code fetch}/{@code XHR} calls
     * @param loadingIndicatorVisible {@code true} if a visible {@code [aria-busy="true"]} or indeterminate
     *                                {@code [role="progressbar"]} element is present
     * @param mainLandmarkUnpopulated {@code true} if visible {@code <main>}/{@code [role="main"]} landmarks
     *                                (or {@code document.body} when none exist) have no text, no interactive/media
     *                                descendants, and no shadow-root hosts
     * @param documentLoading         {@code true} if {@code document.readyState !== 'complete'}
     */
    public record HydrationState(
        boolean hydrating,
        int sameOriginActiveRequests,
        boolean loadingIndicatorVisible,
        boolean mainLandmarkUnpopulated,
        boolean documentLoading
    )
    {
        /** Idle snapshot indicating no active hydration signals. */
        public static final HydrationState IDLE = new HydrationState(false, 0, false, false, false);
    }

    static final String INSTALL_TRACKER_SCRIPT = """
        (function() {
        if (!window.__neo_network_tracker) {
            window.__neo_network_tracker = {
                active: 0,
                sameOriginActive: 0,
                lastActivity: performance.now(),
                lastSameOriginActivity: performance.now()
            };
            try {
                var hasEventStreamAccept = function(headers) {
                    if (!headers) return false;
                    try {
                        if (typeof headers.get === 'function') {
                            var accept = headers.get('accept');
                            return !!(accept && String(accept).toLowerCase().indexOf('text/event-stream') !== -1);
                        }
                        if (Array.isArray(headers)) {
                            for (var i = 0; i < headers.length; i++) {
                                var pair = headers[i];
                                if (pair && pair.length >= 2 && String(pair[0]).toLowerCase() === 'accept'
                                    && String(pair[1]).toLowerCase().indexOf('text/event-stream') !== -1) {
                                    return true;
                                }
                            }
                            return false;
                        }
                        if (typeof headers === 'object') {
                            var keys = Object.keys(headers);
                            for (var k = 0; k < keys.length; k++) {
                                if (keys[k].toLowerCase() === 'accept'
                                    && String(headers[keys[k]]).toLowerCase().indexOf('text/event-stream') !== -1) {
                                    return true;
                                }
                            }
                        }
                    } catch (e) {}
                    return false;
                };
                var isSameOriginUrl = function(rawUrl) {
                    try {
                        var locOrigin = window.location && window.location.origin;
                        if (!locOrigin || locOrigin === 'null') {
                            return typeof rawUrl === 'string' && rawUrl.length > 0 && !/^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(rawUrl);
                        }
                        var resolved = new URL(String(rawUrl), window.location.href);
                        return resolved.origin === locOrigin;
                    } catch (e) {
                        return false;
                    }
                };
                var ensureXhrMeta = function(xhr) {
                    if (!xhr.__neo_xhr) {
                        Object.defineProperty(xhr, '__neo_xhr', {
                            value: { url: '', sse: false, dec: null },
                            writable: true,
                            configurable: true,
                            enumerable: false
                        });
                    }
                    return xhr.__neo_xhr;
                };
                if (typeof window.fetch === 'function') {
                    var origFetch = window.fetch;
                    window.fetch = function(input, init) {
                        var tracker = window.__neo_network_tracker;
                        var urlStr = '';
                        var keepalive = false;
                        var isSse = false;
                        try {
                            if (typeof input === 'string') {
                                urlStr = input;
                            } else if (input && typeof input.url === 'string') {
                                urlStr = input.url;
                                if (input.keepalive === true) keepalive = true;
                                if (hasEventStreamAccept(input.headers)) isSse = true;
                            } else if (input) {
                                urlStr = String(input);
                            }
                            if (init) {
                                if (init.keepalive === true) keepalive = true;
                                if (hasEventStreamAccept(init.headers)) isSse = true;
                            }
                        } catch (e) {}
                        var trackSameOrigin = !keepalive && !isSse && isSameOriginUrl(urlStr);
                        tracker.active++;
                        tracker.lastActivity = performance.now();
                        if (trackSameOrigin) {
                            tracker.sameOriginActive++;
                            tracker.lastSameOriginActivity = tracker.lastActivity;
                        }
                        var decremented = false;
                        var dec = function() {
                            if (decremented) return;
                            decremented = true;
                            var now = performance.now();
                            tracker.active = Math.max(0, tracker.active - 1);
                            tracker.lastActivity = now;
                            if (trackSameOrigin) {
                                tracker.sameOriginActive = Math.max(0, tracker.sameOriginActive - 1);
                                tracker.lastSameOriginActivity = now;
                            }
                        };
                        try {
                            var promise = origFetch.apply(window, arguments);
                            if (promise && typeof promise.finally === 'function') {
                                return promise.finally(dec);
                            }
                            if (promise && typeof promise.then === 'function') {
                                return promise.then(function(r) { dec(); return r; }, function(err) { dec(); throw err; });
                            }
                            dec();
                            return promise;
                        } catch (err) {
                            dec();
                            throw err;
                        }
                    };
                }
                if (window.XMLHttpRequest) {
                    var origOpen = XMLHttpRequest.prototype.open;
                    var origSetHeader = XMLHttpRequest.prototype.setRequestHeader;
                    var origSend = XMLHttpRequest.prototype.send;
                    XMLHttpRequest.prototype.open = function(method, url) {
                        try {
                            var meta = ensureXhrMeta(this);
                            if (typeof meta.dec === 'function') {
                                meta.dec();
                                meta.dec = null;
                            }
                            meta.url = url != null ? String(url) : '';
                            meta.sse = false;
                        } catch (e) {}
                        return origOpen.apply(this, arguments);
                    };
                    XMLHttpRequest.prototype.setRequestHeader = function(name, value) {
                        try {
                            if (name && String(name).toLowerCase() === 'accept'
                                && value && String(value).toLowerCase().indexOf('text/event-stream') !== -1) {
                                ensureXhrMeta(this).sse = true;
                            }
                        } catch (e) {}
                        return origSetHeader.apply(this, arguments);
                    };
                    XMLHttpRequest.prototype.send = function() {
                        var tracker = window.__neo_network_tracker;
                        var meta = ensureXhrMeta(this);
                        var trackSameOrigin = !meta.sse && isSameOriginUrl(meta.url || '');
                        tracker.active++;
                        tracker.lastActivity = performance.now();
                        if (trackSameOrigin) {
                            tracker.sameOriginActive++;
                            tracker.lastSameOriginActivity = tracker.lastActivity;
                        }
                        var decremented = false;
                        var dec = function() {
                            if (decremented) return;
                            decremented = true;
                            if (meta.dec === dec) {
                                meta.dec = null;
                            }
                            var now = performance.now();
                            tracker.active = Math.max(0, tracker.active - 1);
                            tracker.lastActivity = now;
                            if (trackSameOrigin) {
                                tracker.sameOriginActive = Math.max(0, tracker.sameOriginActive - 1);
                                tracker.lastSameOriginActivity = now;
                            }
                        };
                        meta.dec = dec;
                        this.addEventListener('loadend', dec, { once: true });
                        try {
                            return origSend.apply(this, arguments);
                        } catch (err) {
                            dec();
                            throw err;
                        }
                    };
                }
            } catch (e) {}
        }
        })();
        """;

    private static final String WAIT_FOR_QUIET_SCRIPT = """
        var quietMs = arguments[0];
        var maxTimeoutMs = arguments[1];
        var done = arguments[arguments.length - 1];

        // Ensure network tracker is present
        """ + INSTALL_TRACKER_SCRIPT + """

        // If the document is hidden/backgrounded, requestAnimationFrame is paused and DOM rendering is frozen.
        // Complete immediately to avoid async script timeouts.
        if (document.hidden) {
            done(true);
            return;
        }

        var lastChange = performance.now();
        var observer = null;
        var checkInterval = null;
        var maxTimer = null;
        var finished = false;

        function cleanup() {
            if (observer) {
                try { observer.disconnect(); } catch (e) {}
            }
            if (checkInterval) clearInterval(checkInterval);
            if (maxTimer) clearTimeout(maxTimer);
        }

        function finish() {
            if (finished) return;
            finished = true;
            cleanup();
            if (document.hidden) {
                done(true);
                return;
            }
            if (window.requestAnimationFrame) {
                var rafFired = false;
                var fallbackTimer = setTimeout(function() {
                    if (!rafFired) {
                        rafFired = true;
                        done(true);
                    }
                }, 100);
                window.requestAnimationFrame(function() {
                    window.requestAnimationFrame(function() {
                        if (!rafFired) {
                            rafFired = true;
                            clearTimeout(fallbackTimer);
                            done(true);
                        }
                    });
                });
            } else {
                done(true);
            }
        }

        try {
            if (window.MutationObserver) {
                observer = new MutationObserver(function() {
                    lastChange = performance.now();
                });
                observer.observe(document.documentElement || document.body, {
                    childList: true,
                    subtree: true,
                    attributes: true,
                    characterData: true
                });
            }

            maxTimer = setTimeout(finish, maxTimeoutMs);

            checkInterval = setInterval(function() {
                if (document.hidden) {
                    finish();
                    return;
                }
                var now = performance.now();
                var tracker = window.__neo_network_tracker;
                var activeRequests = (tracker && typeof tracker.active === 'number') ? tracker.active : 0;

                if (activeRequests === 0 && (now - lastChange) >= quietMs) {
                    finish();
                }
            }, 25);
        } catch (e) {
            finish();
        }
        """;

    private static final String PROBE_HYDRATION_SCRIPT = INSTALL_TRACKER_SCRIPT + """
        var isVisible = function(el) {
            if (!el || !el.isConnected) return false;
            try {
                var rect = el.getBoundingClientRect();
                if (rect.width <= 0 || rect.height <= 0) {
                    return false;
                }
                var cur = el;
                while (cur && cur.nodeType === 1) {
                    var style = window.getComputedStyle(cur);
                    if (!style || style.display === 'none' || style.visibility === 'hidden' || parseFloat(style.opacity) === 0) {
                        return false;
                    }
                    cur = cur.parentElement;
                }
                return true;
            } catch (e) {
                return false;
            }
        };
        var isNotHiddenByCss = function(el) {
            if (!el || !el.isConnected) return false;
            try {
                var cur = el;
                while (cur && cur.nodeType === 1) {
                    var style = window.getComputedStyle(cur);
                    if (!style || style.display === 'none' || style.visibility === 'hidden') {
                        return false;
                    }
                    cur = cur.parentElement;
                }
                return true;
            } catch (e) {
                return false;
            }
        };
        var hasPopulatedContent = function(container) {
            if (container.shadowRoot) return true;
            var text = (container.innerText || '').trim();
            if (text.length > 0) return true;
            var interactiveOrMedia = container.querySelectorAll('a, button, input:not([type="hidden"]), select, textarea, img, svg, canvas, video, iframe');
            for (var im = 0; im < interactiveOrMedia.length; im++) {
                if (isNotHiddenByCss(interactiveOrMedia[im])) {
                    return true;
                }
            }
            var descendants = container.querySelectorAll('*');
            var limit = Math.min(descendants.length, 100);
            for (var d = 0; d < limit; d++) {
                if (descendants[d].shadowRoot) {
                    return true;
                }
            }
            return false;
        };
        var docLoading = document.readyState !== 'complete';
        var tracker = window.__neo_network_tracker;
        var sameOriginActive = (tracker && typeof tracker.sameOriginActive === 'number') ? tracker.sameOriginActive : 0;

        var loadingVisible = false;
        var busyElements = document.querySelectorAll('[aria-busy="true"]');
        for (var i = 0; i < busyElements.length; i++) {
            if (isVisible(busyElements[i])) {
                loadingVisible = true;
                break;
            }
        }
        if (!loadingVisible) {
            var progressBars = document.querySelectorAll('[role="progressbar"]');
            for (var p = 0; p < progressBars.length; p++) {
                var bar = progressBars[p];
                var valueNow = bar.getAttribute('aria-valuenow');
                var isIndeterminate = !bar.hasAttribute('aria-valuenow') || !valueNow || valueNow.trim().length === 0;
                if (isIndeterminate && isVisible(bar)) {
                    loadingVisible = true;
                    break;
                }
            }
        }

        var mainUnpopulated = false;
        var mains = document.querySelectorAll('main, [role="main"]');
        if (mains.length > 0) {
            var anyRenderedMain = false;
            var allRenderedMainsEmpty = true;
            for (var m = 0; m < mains.length; m++) {
                var mainEl = mains[m];
                if (!isNotHiddenByCss(mainEl)) continue;
                anyRenderedMain = true;
                if (hasPopulatedContent(mainEl)) {
                    allRenderedMainsEmpty = false;
                    break;
                }
            }
            mainUnpopulated = anyRenderedMain && allRenderedMainsEmpty;
        } else if (document.body && (!window.location || window.location.href !== 'about:blank')) {
            mainUnpopulated = !hasPopulatedContent(document.body);
        }

        return [docLoading, sameOriginActive, loadingVisible, mainUnpopulated];
        """;

    private DomQuiescenceWatcher()
    {
    }

    /**
     * Installs the lightweight in-browser network activity tracker if not already present,
     * and registers it for automatic early injection at document creation on subsequent
     * navigations via CDP or WebDriver BiDi when supported by the active driver.
     */
    public static void installTracker()
    {
        if (!WebDriverRunner.hasWebDriverStarted() || BrowserToolProvider.isAlertPresent(WebDriverRunner.getWebDriver()))
        {
            return;
        }
        try
        {
            final WebDriver driver = WebDriverRunner.getWebDriver();
            BrowserToolProvider.ensureValidWindowFocus(driver);
            ensureEarlyTrackerRegistered(driver);
            Selenide.executeJavaScript(INSTALL_TRACKER_SCRIPT);
        }
        catch (final Exception e)
        {
            LOGGER.debug("Could not install DOM network tracker: {}", e.getMessage());
        }
    }

    /**
     * Probes the active document for framework-agnostic SPA hydration signals:
     * {@code document.readyState !== 'complete'}, in-flight same-origin non-beacon
     * {@code fetch}/{@code XHR} requests, visible {@code [aria-busy="true"]} or indeterminate
     * {@code [role="progressbar"]} indicators, or an unpopulated {@code <main>}/{@code [role="main"]}
     * landmark. Also ensures the idempotent network tracker is installed on the current document
     * without invoking CDP/BiDi preload registration during polling.
     *
     * @return current {@link HydrationState}, or {@link HydrationState#IDLE} if no driver is active or probing fails
     */
    public static HydrationState probeHydrationState()
    {
        if (!WebDriverRunner.hasWebDriverStarted() || BrowserToolProvider.isAlertPresent(WebDriverRunner.getWebDriver()))
        {
            return HydrationState.IDLE;
        }
        try
        {
            final WebDriver driver = WebDriverRunner.getWebDriver();
            BrowserToolProvider.ensureValidWindowFocus(driver);
            final Object raw = Selenide.executeJavaScript(PROBE_HYDRATION_SCRIPT);
            if (raw instanceof final List<?> values && values.size() >= 4)
            {
                final boolean docLoading = Boolean.TRUE.equals(values.get(0));
                final int sameOriginActive = values.get(1) instanceof final Number n ? Math.max(0, n.intValue()) : 0;
                final boolean loadingVisible = Boolean.TRUE.equals(values.get(2));
                final boolean mainUnpopulated = Boolean.TRUE.equals(values.get(3));
                final boolean hydrating = docLoading || sameOriginActive > 0 || loadingVisible || mainUnpopulated;
                return new HydrationState(hydrating, sameOriginActive, loadingVisible, mainUnpopulated, docLoading);
            }
        }
        catch (final Exception e)
        {
            LOGGER.debug("Hydration state probe bypassed: {}", e.getMessage());
        }
        return HydrationState.IDLE;
    }

    /**
     * Registers the network tracker preload script via CDP or WebDriver BiDi before navigation
     * starts so bootstrap {@code fetch} and {@code XMLHttpRequest} calls are captured from
     * document creation even on the very first page load.
     *
     * @param startDriverIfNeeded {@code true} to ensure a WebDriver session is started before
     *                            registering (omit for flows configuring proxy/auth at startup)
     */
    public static void prepareEarlyTrackerBeforeNavigation(final boolean startDriverIfNeeded)
    {
        try
        {
            if (!WebDriverRunner.hasWebDriverStarted() && !startDriverIfNeeded)
            {
                return;
            }
            final WebDriver driver = startDriverIfNeeded
                    ? WebDriverRunner.getAndCheckWebDriver()
                    : WebDriverRunner.getWebDriver();
            if (driver == null || BrowserToolProvider.isAlertPresent(driver))
            {
                return;
            }
            BrowserToolProvider.ensureValidWindowFocus(driver);
            ensureEarlyTrackerRegistered(driver);
        }
        catch (final Exception | AssertionError e)
        {
            LOGGER.debug("Pre-navigation early tracker registration skipped: {}", e.getMessage());
        }
    }

    /**
     * Registers the network tracker script to execute automatically at document creation on
     * future navigations for the given driver (per window handle for CDP, per session for BiDi),
     * if not already registered and not past the failure cap.
     *
     * @param driver the active WebDriver instance
     * @return {@code true} if a preload script was registered via CDP or BiDi on this call
     */
    static boolean ensureEarlyTrackerRegistered(final WebDriver driver)
    {
        return ensureEarlyTrackerRegistered(driver, DomQuiescenceWatcher::registerBidiPreloadScript);
    }

    /**
     * Testable overload allowing injection of the WebDriver BiDi preload registration action.
     *
     * @param driver        the active WebDriver instance
     * @param bidiRegistrar callback executing BiDi preload registration against the unwrapped driver
     * @return {@code true} if a preload script was registered via CDP or BiDi on this call
     */
    static boolean ensureEarlyTrackerRegistered(final WebDriver driver, final Consumer<WebDriver> bidiRegistrar)
    {
        if (driver == null)
        {
            return false;
        }
        final WebDriver unwrapped = unwrapDriver(driver);
        final Map<String, Integer> stateMap = getOrCreateStateMap(unwrapped);

        boolean cdpAttemptedOrRegistered = false;
        if (unwrapped instanceof final HasCdp cdpDriver)
        {
            final String handle = resolveWindowHandleSafe(driver);
            final String cdpKey = "cdp:" + handle;
            final int currentState = stateMap.getOrDefault(cdpKey, 0);
            if (currentState == REGISTERED_SENTINEL)
            {
                return false;
            }
            if (currentState < MAX_EARLY_REGISTRATION_FAILURES)
            {
                cdpAttemptedOrRegistered = true;
                try
                {
                    cdpDriver.executeCdpCommand("Page.addScriptToEvaluateOnNewDocument", Map.of("source", INSTALL_TRACKER_SCRIPT));
                    stateMap.put(cdpKey, REGISTERED_SENTINEL);
                    LOGGER.debug("Registered early DOM network tracker via CDP Page.addScriptToEvaluateOnNewDocument (handle={}).", handle);
                    return true;
                }
                catch (final Exception | AssertionError e)
                {
                    stateMap.put(cdpKey, currentState + 1);
                    LOGGER.debug("CDP early tracker registration unavailable (attempt {}): {}", currentState + 1, e.getMessage());
                }
            }
        }

        if (!cdpAttemptedOrRegistered && unwrapped instanceof HasBiDi)
        {
            final int currentState = stateMap.getOrDefault(BIDI_REGISTRATION_KEY, 0);
            if (currentState == REGISTERED_SENTINEL)
            {
                return false;
            }
            if (currentState < MAX_EARLY_REGISTRATION_FAILURES)
            {
                try
                {
                    bidiRegistrar.accept(unwrapped);
                    stateMap.put(BIDI_REGISTRATION_KEY, REGISTERED_SENTINEL);
                    LOGGER.debug("Registered early DOM network tracker via WebDriver BiDi preload script.");
                    return true;
                }
                catch (final Exception | AssertionError e)
                {
                    stateMap.put(BIDI_REGISTRATION_KEY, currentState + 1);
                    LOGGER.debug("BiDi early tracker registration unavailable (attempt {}): {}", currentState + 1, e.getMessage());
                }
            }
        }

        return false;
    }

    private static void registerBidiPreloadScript(final WebDriver unwrapped)
    {
        final Script script = new Script(unwrapped);
        script.addPreloadScript("() => { " + INSTALL_TRACKER_SCRIPT + " }");
    }

    private static Map<String, Integer> getOrCreateStateMap(final WebDriver unwrapped)
    {
        synchronized (EARLY_TRACKER_STATE)
        {
            return EARLY_TRACKER_STATE.computeIfAbsent(unwrapped, k -> new ConcurrentHashMap<>());
        }
    }

    private static String resolveWindowHandleSafe(final WebDriver driver)
    {
        try
        {
            final String handle = driver.getWindowHandle();
            if (handle != null && !handle.isBlank())
            {
                return handle;
            }
        }
        catch (final Exception | AssertionError ignored)
        {
        }
        return "__default__";
    }

    private static WebDriver unwrapDriver(final WebDriver driver)
    {
        WebDriver current = driver;
        int depth = 0;
        while (current instanceof final WrapsDriver wrapper && depth < MAX_WRAPPER_DEPTH)
        {
            final WebDriver wrapped = wrapper.getWrappedDriver();
            if (wrapped == null || wrapped == current)
            {
                break;
            }
            current = wrapped;
            depth++;
        }
        return current;
    }

    /**
     * Waits for the DOM to settle using default timeouts.
     */
    public static void waitForDomQuiet()
    {
        waitForDomQuiet(DEFAULT_MAX_TIMEOUT, DEFAULT_QUIET_PERIOD);
    }

    /**
     * Waits for DOM mutations and active network requests to cease for the given quiet period,
     * up to the specified maximum timeout.
     *
     * @param maxTimeout the maximum total duration to wait
     * @param quietPeriod the required uninterrupted period of quiet (no mutations, no active requests)
     */
    public static void waitForDomQuiet(final Duration maxTimeout, final Duration quietPeriod)
    {
        if (!WebDriverRunner.hasWebDriverStarted() || BrowserToolProvider.isAlertPresent(WebDriverRunner.getWebDriver()))
        {
            return;
        }

        final long quietMs = quietPeriod != null ? quietPeriod.toMillis() : DEFAULT_QUIET_PERIOD.toMillis();
        final long maxTimeoutMs = maxTimeout != null ? maxTimeout.toMillis() : DEFAULT_MAX_TIMEOUT.toMillis();

        Duration prevTimeout = null;
        WebDriver driver = null;
        try
        {
            driver = WebDriverRunner.getWebDriver();
            BrowserToolProvider.ensureValidWindowFocus(driver);
            ensureEarlyTrackerRegistered(driver);
            prevTimeout = driver.manage().timeouts().getScriptTimeout();
            driver.manage().timeouts().scriptTimeout(Duration.ofMillis(maxTimeoutMs + 1000));
        }
        catch (final Exception ignored)
        {
        }

        try
        {
            Selenide.executeAsyncJavaScript(WAIT_FOR_QUIET_SCRIPT, quietMs, maxTimeoutMs);
        }
        catch (final Exception e)
        {
            LOGGER.debug("DOM quiescence wait completed or bypassed: {}", e.getMessage());
        }
        finally
        {
            if (driver != null && prevTimeout != null)
            {
                try
                {
                    driver.manage().timeouts().scriptTimeout(prevTimeout);
                }
                catch (final Exception ignored)
                {
                }
            }
        }
    }
}
