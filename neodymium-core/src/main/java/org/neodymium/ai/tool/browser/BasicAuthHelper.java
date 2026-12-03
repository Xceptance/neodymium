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

import com.codeborne.selenide.AuthenticationType;
import com.codeborne.selenide.BasicAuthCredentials;
import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.WebDriverRunner;
import com.codeborne.selenide.proxy.AuthenticationFilter;
import com.codeborne.selenide.proxy.SelenideProxyServer;
import java.net.URI;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.openqa.selenium.Credentials;
import org.openqa.selenium.HasAuthentication;
import org.openqa.selenium.UsernameAndPassword;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WrapsDriver;
import org.openqa.selenium.bidi.HasBiDi;
import org.openqa.selenium.bidi.Module;
import org.openqa.selenium.bidi.module.Network;
import org.openqa.selenium.bidi.network.AddInterceptParameters;
import org.openqa.selenium.bidi.network.InterceptPhase;
import org.openqa.selenium.remote.Augmenter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Browser-agnostic HTTP Basic Authentication helper for AI navigation tools.
 *
 * <p>Uses a three-layer transport strategy without requiring versioned Chrome DevTools imports
 * and without force-enabling Selenide Proxy:
 * <ol>
 *   <li><b>Selenide Proxy</b> — used only when {@code Configuration.proxyEnabled} is already {@code true}.</li>
 *   <li><b>WebDriver BiDi ({@link Network})</b> — W3C standard protocol; works in Firefox (enabled by default
 *       in Neodymium) and Chromium browsers with {@code webSocketUrl=true}, completely independent of Chrome
 *       CDP versions.</li>
 *   <li><b>Selenium {@link HasAuthentication} (CDP)</b> — fallback for Chrome/Edge when neither proxy nor BiDi
 *       is active.</li>
 * </ol>
 *
 * <p>WebDriver BiDi (Layer 2) and CDP {@link HasAuthentication} (Layer 3) strictly scope credentials to the
 * target origin ({@code scheme}, {@code host}, effective {@code port}), while Selenide Proxy (Layer 1)
 * delegates to Selenide's host-scoped {@link BasicAuthCredentials}. Credentials are rotated in place per
 * {@link WebDriver} without stacking duplicate listeners and protected against infinite 401 retry loops on
 * invalid credentials.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public final class BasicAuthHelper
{
    private static final Logger LOGGER = LoggerFactory.getLogger(BasicAuthHelper.class);

    private static final int MAX_WRAPPER_DEPTH = 10;

    static final int MAX_BIDI_ATTEMPTS_PER_REQUEST = 1;

    static final long CDP_LOOP_WINDOW_MS = 15_000L;

    static final int MAX_CDP_CHALLENGES_PER_ORIGIN_IN_WINDOW = 4;

    static final int MAX_CDP_TOTAL_CHALLENGES_PER_ORIGIN = 12;

    private static final String SELENIDE_AUTH_FILTER_NAME =
            SelenideProxyServer.SELENIDE_PROXY_FILTER_PREFIX + "authentication";

    private static final Pattern URI_SCHEME_PREFIX_PATTERN =
            Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*:.*", Pattern.DOTALL);

    /**
     * Per-WebDriver authentication state keyed by the unwrapped driver instance so entries are automatically
     * reclaimed when a driver session closes.
     */
    private static final Map<WebDriver, DriverAuthState> DRIVER_STATES =
            Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Weak set of unwrapped {@link WebDriver} instances that have performed HTTP Basic Auth so driver reuse
     * can prevent cross-test browser auth-cache leakage even after {@link #clearForDriver(WebDriver)} runs.
     */
    private static final Set<WebDriver> AUTHENTICATED_DRIVERS =
            Collections.newSetFromMap(Collections.synchronizedMap(new WeakHashMap<>()));

    private BasicAuthHelper()
    {
        // Utility class
    }

    /**
     * Transport layer used to fulfill HTTP Basic Auth challenges.
     */
    public enum AuthTransport
    {
        SELENIDE_PROXY,
        BIDI,
        CDP
    }

    /**
     * Result metadata returned after opening a URL with HTTP Basic Auth (never contains credentials).
     *
     * @param cleanUrl   the target URL with any embedded userInfo stripped
     * @param targetHost the normalized host to which credentials were scoped
     * @param transport  the transport mechanism used
     */
    public record BasicAuthResult(String cleanUrl, String targetHost, AuthTransport transport)
    {
    }

    /**
     * Normalized HTTP(S) origin ({@code scheme}, {@code host}, effective {@code port}) for scoping credentials
     * without HTTPS-to-HTTP downgrade or cross-port leakage.
     *
     * @param scheme lowercase URI scheme ({@code http} or {@code https})
     * @param host   lowercase host
     * @param port   effective port ({@code 80} / {@code 443} when omitted)
     */
    record AuthOrigin(String scheme, String host, int port)
    {
        static AuthOrigin fromUri(final URI uri)
        {
            if (uri == null || uri.getScheme() == null || uri.getHost() == null || uri.getHost().isBlank())
            {
                return null;
            }
            return of(uri.getScheme(), uri.getHost(), uri.getPort());
        }

        static AuthOrigin of(final String scheme, final String host, final int rawPort)
        {
            if (scheme == null || scheme.isBlank() || host == null || host.isBlank())
            {
                return null;
            }
            final String normalizedScheme = scheme.trim().toLowerCase(Locale.ROOT);
            final String normalizedHost = host.trim().toLowerCase(Locale.ROOT);
            final int effectivePort = resolveEffectivePort(normalizedScheme, rawPort);
            return new AuthOrigin(normalizedScheme, normalizedHost, effectivePort);
        }

        private static int resolveEffectivePort(final String normalizedScheme, final int rawPort)
        {
            if (rawPort >= 0)
            {
                return rawPort;
            }
            return "https".equals(normalizedScheme) ? 443 : 80;
        }
    }

    /**
     * Validated and sanitized Basic Auth navigation target.
     *
     * @param cleanUrl the target URL with any embedded userInfo stripped
     * @param host     the target host
     * @param origin   the normalized scheme/host/port origin
     */
    record ParsedAuthTarget(String cleanUrl, String host, AuthOrigin origin)
    {
    }

    /**
     * Opens the given HTTP(S) URL with host-scoped HTTP Basic Authentication credentials using the
     * highest-priority available transport (existing Selenide Proxy -> WebDriver BiDi -> CDP HasAuthentication).
     *
     * @param rawUrl   the target HTTP or HTTPS URL
     * @param username the HTTP Basic Auth username (must be non-blank)
     * @param password the HTTP Basic Auth password (must be non-null)
     * @return metadata describing the sanitized URL, scoped host, and transport used
     */
    public static BasicAuthResult openWithBasicAuth(
            final String rawUrl,
            final String username,
            final String password)
    {
        final String effectiveUrl = resolveAgainstBaseUrl(rawUrl, Configuration.baseUrl);
        final ParsedAuthTarget target = validateAndSanitizeTarget(effectiveUrl, username, password);

        // Layer 1: Reuse Selenide Proxy ONLY if the user/test has already enabled it and attached a started proxy
        if (shouldUseSelenideProxy())
        {
            openWithSelenideProxy(
                    () -> Selenide.open(
                            target.cleanUrl(),
                            AuthenticationType.BASIC,
                            new BasicAuthCredentials(target.host(), username, password)),
                    WebDriverRunner::hasWebDriverStarted,
                    WebDriverRunner::getWebDriver);
            return new BasicAuthResult(target.cleanUrl(), target.host(), AuthTransport.SELENIDE_PROXY);
        }

        // Layer 2 (BiDi) & Layer 3 (CDP HasAuthentication): ensure driver is started, then register & open
        final WebDriver driver = WebDriverRunner.getAndCheckWebDriver();
        final AuthTransport transport = registerForDriver(
                driver,
                target.origin(),
                username,
                password,
                BasicAuthHelper::augmentSafely,
                BasicAuthHelper::tryCreateBidiAdapter);

        if (Configuration.proxyEnabled)
        {
            // Avoid Selenide Navigator.prepareAuthentication() throwing IllegalStateException
            // when proxyEnabled=true on a driver started without an attached Selenide proxy
            driver.navigate().to(target.cleanUrl());
        }
        else
        {
            Selenide.open(target.cleanUrl());
        }
        return new BasicAuthResult(target.cleanUrl(), target.host(), transport);
    }

    /**
     * Resolves a relative URL against {@code Configuration.baseUrl} while leaving empty strings,
     * protocol-relative URLs ({@code //...}), malformed {@code ://...} targets, and scheme-prefixed URLs
     * (including {@code http://}, {@code https://}, and {@code javascript:}) untouched. Relative paths
     * containing {@code ://} inside query or fragment parameters are still resolved against {@code baseUrl}.
     *
     * @param rawUrl  the raw navigation target
     * @param baseUrl the configured base URL (may be {@code null} or blank)
     * @return resolved URL string
     */
    static String resolveAgainstBaseUrl(final String rawUrl, final String baseUrl)
    {
        if (rawUrl == null || rawUrl.isBlank() || baseUrl == null || baseUrl.isBlank())
        {
            return rawUrl;
        }
        final String trimmedUrl = rawUrl.trim();
        if (trimmedUrl.startsWith("://")
                || trimmedUrl.startsWith("//")
                || URI_SCHEME_PREFIX_PATTERN.matcher(trimmedUrl).matches())
        {
            return rawUrl;
        }
        final String trimmedBase = baseUrl.trim();
        if (trimmedBase.endsWith("/") && trimmedUrl.startsWith("/"))
        {
            return trimmedBase.substring(0, trimmedBase.length() - 1) + trimmedUrl;
        }
        if (!trimmedBase.endsWith("/") && !trimmedUrl.startsWith("/"))
        {
            return trimmedBase + "/" + trimmedUrl;
        }
        return trimmedBase + trimmedUrl;
    }

    /**
     * Executes Layer 1 Selenide Proxy navigation and always marks any started driver as authenticated
     * so reuse stays disabled even if {@code Selenide.open} fails after attaching proxy credentials.
     *
     * @param opener                action opening the URL with Selenide Proxy credentials
     * @param driverStartedSupplier supplier indicating whether a WebDriver session is active
     * @param activeDriverSupplier  supplier returning the active WebDriver
     */
    static void openWithSelenideProxy(
            final Runnable opener,
            final BooleanSupplier driverStartedSupplier,
            final Supplier<WebDriver> activeDriverSupplier)
    {
        try
        {
            opener.run();
        }
        finally
        {
            try
            {
                if (driverStartedSupplier.getAsBoolean())
                {
                    markAuthenticatedDriver(activeDriverSupplier.get());
                }
            }
            catch (final RuntimeException ignored)
            {
            }
        }
    }

    /**
     * Checks whether Layer 1 (Selenide Proxy) should be used without triggering {@link IllegalStateException}
     * when {@code Configuration.proxyEnabled} is {@code true} on a started non-proxy driver.
     *
     * @return {@code true} if Selenide Proxy is enabled and ready to handle Basic Auth
     */
    static boolean shouldUseSelenideProxy()
    {
        return shouldUseSelenideProxy(
                () -> Configuration.proxyEnabled,
                WebDriverRunner::hasWebDriverStarted,
                WebDriverRunner::getSelenideProxy);
    }

    static boolean shouldUseSelenideProxy(
            final BooleanSupplier proxyEnabledSupplier,
            final BooleanSupplier driverStartedSupplier,
            final Supplier<SelenideProxyServer> proxySupplier)
    {
        if (!proxyEnabledSupplier.getAsBoolean())
        {
            return false;
        }
        if (!driverStartedSupplier.getAsBoolean())
        {
            return true;
        }
        try
        {
            final SelenideProxyServer proxy = proxySupplier.get();
            return proxy != null && proxy.isStarted();
        }
        catch (final IllegalStateException e)
        {
            LOGGER.debug("Selenide proxy is not attached/started on active WebDriver; falling back to BiDi/CDP: {}",
                    e.getMessage());
            return false;
        }
    }

    /**
     * Validates URL and credentials and strips any embedded {@code userInfo} from the URL so credentials
     * are never sent in the URL itself.
     *
     * @param rawUrl   the raw URL string
     * @param username the Basic Auth username
     * @param password the Basic Auth password
     * @return the validated target with sanitized URL and host
     */
    static ParsedAuthTarget validateAndSanitizeTarget(
            final String rawUrl,
            final String username,
            final String password)
    {
        if (rawUrl == null || rawUrl.isBlank())
        {
            throw new IllegalArgumentException("URL must not be blank for HTTP Basic Auth navigation.");
        }
        if (username == null || username.isBlank())
        {
            throw new IllegalArgumentException("Username must not be blank for HTTP Basic Auth navigation.");
        }
        if (password == null)
        {
            throw new IllegalArgumentException("Password must not be null for HTTP Basic Auth navigation.");
        }

        final String trimmed = rawUrl.trim();
        final URI parsedUri;
        try
        {
            parsedUri = URI.create(trimmed);
        }
        catch (final IllegalArgumentException e)
        {
            // Omit raw exception cause because URI.create includes the raw URL (and any embedded credentials)
            throw new IllegalArgumentException("Invalid URL for HTTP Basic Auth navigation.");
        }

        final String scheme = parsedUri.getScheme();
        final String host = parsedUri.getHost();
        if ((!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                || host == null || host.isBlank())
        {
            throw new IllegalArgumentException(
                    "HTTP Basic Auth requires a valid http or https URL with a host.");
        }

        final String cleanUrl = stripUserInfo(parsedUri, trimmed);
        final AuthOrigin origin = AuthOrigin.of(scheme, host, parsedUri.getPort());
        return new ParsedAuthTarget(cleanUrl, host, origin);
    }

    /**
     * Unwraps any {@link WrapsDriver} decorators up to a bounded depth.
     *
     * @param initialDriver the starting WebDriver instance
     * @return the unwrapped WebDriver
     */
    static WebDriver unwrapDriver(final WebDriver initialDriver)
    {
        if (initialDriver == null)
        {
            throw new IllegalStateException("Active WebDriver is null.");
        }
        WebDriver current = initialDriver;
        int depth = 0;
        while (current instanceof WrapsDriver wraps && depth++ < MAX_WRAPPER_DEPTH)
        {
            final WebDriver inner = wraps.getWrappedDriver();
            if (inner == null || inner == current)
            {
                break;
            }
            current = inner;
        }
        return current;
    }

    /**
     * Registers origin-scoped Basic Auth credentials on the given driver using BiDi (preferred) or CDP
     * {@link HasAuthentication} (fallback). Package-private for deterministic unit testing.
     *
     * @param initialDriver      the active WebDriver (possibly wrapped)
     * @param targetOrigin       the origin to scope credentials to
     * @param username           the Basic Auth username
     * @param password           the Basic Auth password
     * @param augmenterFn        function used to augment non-{@link HasAuthentication} remote drivers
     * @param bidiNetworkFactory factory creating a BiDi {@link Network} module for a BiDi-capable driver
     * @return the {@link AuthTransport} activated
     */
    static AuthTransport registerForDriver(
            final WebDriver initialDriver,
            final AuthOrigin targetOrigin,
            final String username,
            final String password,
            final Function<WebDriver, WebDriver> augmenterFn,
            final Function<WebDriver, BidiNetworkAdapter> bidiNetworkFactory)
    {
        return registerForDriver(
                initialDriver,
                targetOrigin,
                username,
                password,
                augmenterFn,
                bidiNetworkFactory,
                System::currentTimeMillis);
    }

    /**
     * Registers origin-scoped Basic Auth credentials on the given driver with an explicit clock source
     * for deterministic sliding-window loop-breaker unit tests.
     *
     * @param initialDriver      the active WebDriver (possibly wrapped)
     * @param targetOrigin       the origin to scope credentials to
     * @param username           the Basic Auth username
     * @param password           the Basic Auth password
     * @param augmenterFn        function used to augment non-{@link HasAuthentication} remote drivers
     * @param bidiNetworkFactory factory creating a BiDi {@link Network} module for a BiDi-capable driver
     * @param clockMillis        epoch millisecond clock supplier
     * @return the {@link AuthTransport} activated
     */
    static AuthTransport registerForDriver(
            final WebDriver initialDriver,
            final AuthOrigin targetOrigin,
            final String username,
            final String password,
            final Function<WebDriver, WebDriver> augmenterFn,
            final Function<WebDriver, BidiNetworkAdapter> bidiNetworkFactory,
            final LongSupplier clockMillis)
    {
        if (targetOrigin == null)
        {
            throw new IllegalArgumentException("Target origin must not be null for HTTP Basic Auth navigation.");
        }
        final WebDriver unwrapped = unwrapDriver(initialDriver);
        final UsernameAndPassword creds = new UsernameAndPassword(username, password);

        // Layer 2: WebDriver BiDi (W3C standard — Firefox default, Chrome/Edge when webSocketUrl=true)
        final DriverAuthState state = getOrCreateState(unwrapped, clockMillis);
        synchronized (state)
        {
            if (state.bidiRegistered)
            {
                state.setCredentials(targetOrigin, creds);
                LOGGER.debug("Updated BiDi HTTP Basic Auth for origin '{}://{}:{}'",
                        targetOrigin.scheme(), targetOrigin.host(), targetOrigin.port());
                return AuthTransport.BIDI;
            }
            if (state.cdpRegistered)
            {
                state.setCredentials(targetOrigin, creds);
                warnIfCdpTabChanged(state, unwrapped);
                LOGGER.debug("Updated CDP HasAuthentication HTTP Basic Auth for origin '{}://{}:{}'",
                        targetOrigin.scheme(), targetOrigin.host(), targetOrigin.port());
                return AuthTransport.CDP;
            }
            final BidiNetworkAdapter network = bidiNetworkFactory.apply(unwrapped);
            if (network != null)
            {
                final UsernameAndPassword previousCreds = state.getCredentials(targetOrigin);
                String interceptId = null;
                try
                {
                    state.setCredentials(targetOrigin, creds);
                    // Subscribe to authRequired before enabling the intercept to avoid stalling in-flight events
                    network.onAuthRequired((requestId, requestUrl) ->
                            handleBidiAuthRequired(network, state, requestId, requestUrl));
                    interceptId = network.addAuthIntercept();
                    state.bidiNetwork = network;
                    state.bidiInterceptId = interceptId;
                    state.bidiRegistered = true;
                    markAuthenticatedDriver(unwrapped);
                    LOGGER.debug("Registered BiDi HTTP Basic Auth for origin '{}://{}:{}'",
                            targetOrigin.scheme(), targetOrigin.host(), targetOrigin.port());
                    return AuthTransport.BIDI;
                }
                catch (final RuntimeException e)
                {
                    state.restoreCredentials(targetOrigin, previousCreds);
                    cleanupBidiAdapterQuietly(network, interceptId);
                    LOGGER.debug("WebDriver BiDi auth intercept setup failed on '{}'; falling back to CDP: {}",
                            unwrapped.getClass().getSimpleName(), e.getMessage());
                }
            }
        }

        // Layer 3: Selenium HasAuthentication (CDP fallback for Chrome/Edge)
        WebDriver authCandidate = unwrapped;
        if (!(authCandidate instanceof HasAuthentication))
        {
            final WebDriver augmented = augmenterFn.apply(authCandidate);
            if (augmented != null)
            {
                authCandidate = augmented;
            }
        }

        if (authCandidate instanceof HasAuthentication hasAuth)
        {
            synchronized (state)
            {
                if (state.bidiRegistered)
                {
                    state.setCredentials(targetOrigin, creds);
                    markAuthenticatedDriver(unwrapped);
                    LOGGER.debug("Updated BiDi HTTP Basic Auth for origin '{}://{}:{}'",
                            targetOrigin.scheme(), targetOrigin.host(), targetOrigin.port());
                    return AuthTransport.BIDI;
                }
                final UsernameAndPassword previousCreds = state.getCredentials(targetOrigin);
                state.setCredentials(targetOrigin, creds);
                if (!state.cdpRegistered)
                {
                    try
                    {
                        hasAuth.register(
                                state::shouldAnswerCdpChallenge,
                                state::currentCdpCredentials);
                    }
                    catch (final RuntimeException e)
                    {
                        state.restoreCredentials(targetOrigin, previousCreds);
                        throw e;
                    }
                    state.cdpRegistered = true;
                    state.cdpWindowHandle = safeGetWindowHandle(unwrapped);
                }
                else
                {
                    warnIfCdpTabChanged(state, unwrapped);
                }
                markAuthenticatedDriver(unwrapped);
            }
            LOGGER.debug("Registered CDP HasAuthentication HTTP Basic Auth for origin '{}://{}:{}'",
                    targetOrigin.scheme(), targetOrigin.host(), targetOrigin.port());
            return AuthTransport.CDP;
        }

        throw new IllegalStateException(
                "Active WebDriver (" + unwrapped.getClass().getSimpleName()
                        + ") does not support HTTP Basic Auth via WebDriver BiDi or CDP HasAuthentication. "
                        + "Enable WebDriver BiDi (webSocketUrl=true) or Selenide Proxy for this browser.");
    }

    /**
     * Checks whether the given {@link WebDriver} (or its unwrapped underlying driver) has executed
     * HTTP Basic Authentication during its lifetime.
     *
     * @param driver the WebDriver instance to check (may be {@code null})
     * @return {@code true} if Basic Auth was used on this driver instance
     */
    public static boolean hasAuthenticatedDriver(final WebDriver driver)
    {
        if (driver == null)
        {
            return false;
        }
        try
        {
            return AUTHENTICATED_DRIVERS.contains(unwrapDriver(driver));
        }
        catch (final RuntimeException e)
        {
            return false;
        }
    }

    /**
     * Clears stored Basic Auth credentials, retry state, BiDi intercept listeners, and active Selenide Proxy
     * authentication filters associated with the given {@link WebDriver} so reused drivers never leak credentials
     * across tests. Safe to call unconditionally during teardown.
     *
     * @param driver the WebDriver instance to clear (ignored if {@code null})
     */
    public static void clearForDriver(final WebDriver driver)
    {
        if (driver == null)
        {
            return;
        }
        final WebDriver unwrapped;
        try
        {
            unwrapped = unwrapDriver(driver);
        }
        catch (final RuntimeException e)
        {
            LOGGER.debug("Failed to unwrap WebDriver during Basic Auth cleanup: {}", e.getMessage());
            return;
        }
        clearSelenideProxyAuthIfMatchingDriver(unwrapped);
        final DriverAuthState state;
        synchronized (DRIVER_STATES)
        {
            state = DRIVER_STATES.get(unwrapped);
        }
        if (state == null)
        {
            return;
        }
        final boolean removeEntry;
        synchronized (state)
        {
            state.clearCredentialsAndAttempts();
            if (state.bidiRegistered)
            {
                cleanupBidiAdapterQuietly(state.bidiNetwork, state.bidiInterceptId);
                state.bidiNetwork = null;
                state.bidiInterceptId = null;
                state.bidiRegistered = false;
            }
            // Keep DRIVER_STATES entry when CDP is registered so reused drivers rotate credentials without stacking handlers
            removeEntry = !state.cdpRegistered;
        }
        if (removeEntry)
        {
            synchronized (DRIVER_STATES)
            {
                DRIVER_STATES.remove(unwrapped, state);
            }
        }
    }

    private static void markAuthenticatedDriver(final WebDriver driver)
    {
        if (driver == null)
        {
            return;
        }
        try
        {
            AUTHENTICATED_DRIVERS.add(unwrapDriver(driver));
        }
        catch (final RuntimeException ignored)
        {
        }
    }

    private static void clearSelenideProxyAuthIfMatchingDriver(final WebDriver unwrappedTarget)
    {
        clearSelenideProxyAuthIfMatchingDriver(
                unwrappedTarget,
                WebDriverRunner::hasWebDriverStarted,
                WebDriverRunner::getWebDriver,
                WebDriverRunner::getSelenideProxy);
    }

    static void clearSelenideProxyAuthIfMatchingDriver(
            final WebDriver unwrappedTarget,
            final BooleanSupplier driverStartedSupplier,
            final Supplier<WebDriver> activeDriverSupplier,
            final Supplier<SelenideProxyServer> proxySupplier)
    {
        if (unwrappedTarget == null)
        {
            return;
        }
        try
        {
            if (!driverStartedSupplier.getAsBoolean())
            {
                return;
            }
            final WebDriver activeDriver = activeDriverSupplier.get();
            if (activeDriver == null || unwrapDriver(activeDriver) != unwrappedTarget)
            {
                return;
            }
            final SelenideProxyServer proxy = proxySupplier.get();
            if (proxy == null || !proxy.isStarted())
            {
                return;
            }
            final AuthenticationFilter authFilter = proxy.requestFilter(SELENIDE_AUTH_FILTER_NAME);
            if (authFilter != null)
            {
                authFilter.removeAuthentication();
            }
        }
        catch (final RuntimeException ignored)
        {
        }
    }

    static void handleBidiAuthRequired(
            final BidiNetworkAdapter network,
            final DriverAuthState state,
            final String requestId,
            final String requestUrl)
    {
        if (requestId == null || requestId.isBlank())
        {
            return;
        }

        final AuthOrigin origin = extractOriginSafe(requestUrl);
        final UsernameAndPassword creds = state.getCredentials(origin);
        try
        {
            if (creds == null)
            {
                network.cancelAuth(requestId);
                return;
            }

            final int attempt = state.recordBidiAttempt(requestId);
            if (attempt > MAX_BIDI_ATTEMPTS_PER_REQUEST)
            {
                LOGGER.warn("Cancelling repeated BiDi HTTP Basic Auth challenge for host '{}' (possible invalid credentials)",
                        origin != null ? origin.host() : "unknown");
                network.cancelAuth(requestId);
                return;
            }

            network.continueWithAuth(requestId, creds);
        }
        catch (final RuntimeException e)
        {
            LOGGER.warn("Failed to respond to BiDi HTTP Basic Auth challenge for host '{}': {}",
                    origin != null ? origin.host() : "unknown", e.getMessage());
        }
    }

    private static void warnIfCdpTabChanged(final DriverAuthState state, final WebDriver unwrapped)
    {
        final String currentHandle = safeGetWindowHandle(unwrapped);
        if (currentHandle != null && state.cdpWindowHandle != null && !currentHandle.equals(state.cdpWindowHandle))
        {
            LOGGER.warn("CDP HasAuthentication is bound to initial browser tab; switching tabs may not intercept "
                    + "Basic Auth challenges. Enable WebDriver BiDi (webSocketUrl=true) for multi-tab Basic Auth on Chromium.");
        }
    }

    private static String safeGetWindowHandle(final WebDriver driver)
    {
        if (driver == null)
        {
            return null;
        }
        try
        {
            return driver.getWindowHandle();
        }
        catch (final RuntimeException e)
        {
            return null;
        }
    }

    private static void cleanupBidiAdapterQuietly(final BidiNetworkAdapter network, final String interceptId)
    {
        if (network == null)
        {
            return;
        }
        if (interceptId != null && !interceptId.isBlank())
        {
            try
            {
                network.removeIntercept(interceptId);
            }
            catch (final RuntimeException e)
            {
                LOGGER.debug("Failed to remove BiDi auth intercept '{}': {}", interceptId, e.getMessage());
            }
        }
        try
        {
            network.close();
        }
        catch (final RuntimeException e)
        {
            LOGGER.debug("Failed to close BiDi network adapter: {}", e.getMessage());
        }
    }

    private static BidiNetworkAdapter tryCreateBidiAdapter(final WebDriver driver)
    {
        if (!(driver instanceof HasBiDi))
        {
            return null;
        }
        try
        {
            return new SeleniumBidiNetworkAdapter(driver);
        }
        catch (final RuntimeException e)
        {
            LOGGER.debug("WebDriver BiDi not active on '{}': {}", driver.getClass().getSimpleName(), e.getMessage());
            return null;
        }
    }

    /**
     * Minimal package-private adapter over Selenium's BiDi {@link Network} module for clean testing.
     */
    interface BidiNetworkAdapter
    {
        String addAuthIntercept();

        void removeIntercept(String interceptId);

        void close();

        void onAuthRequired(BiConsumer<String, String> listener);

        void continueWithAuth(String requestId, UsernameAndPassword credentials);

        void cancelAuth(String requestId);
    }

    private static final class SeleniumBidiNetworkAdapter extends Module implements BidiNetworkAdapter
    {
        private final Network network;

        private volatile String authListenerId;

        private SeleniumBidiNetworkAdapter(final WebDriver driver)
        {
            super(driver);
            this.network = new Network(driver);
        }

        @Override
        public String addAuthIntercept()
        {
            return this.network.addIntercept(new AddInterceptParameters(InterceptPhase.AUTH_REQUIRED));
        }

        @Override
        public void removeIntercept(final String interceptId)
        {
            if (interceptId != null && !interceptId.isBlank())
            {
                this.network.removeIntercept(interceptId);
            }
        }

        @Override
        public void close()
        {
            // Unsubscribe only our authRequired listener instead of Network.close(), which clears all network events globally
            final String listenerId = this.authListenerId;
            this.authListenerId = null;
            if (listenerId != null && !listenerId.isBlank())
            {
                this.unsubscribe(listenerId);
            }
        }

        @Override
        public void onAuthRequired(final BiConsumer<String, String> listener)
        {
            this.authListenerId = this.network.onAuthRequired(details ->
            {
                if (details != null && details.getRequest() != null)
                {
                    listener.accept(details.getRequest().getRequestId(), details.getRequest().getUrl());
                }
            });
        }

        @Override
        public void continueWithAuth(final String requestId, final UsernameAndPassword credentials)
        {
            this.network.continueWithAuth(requestId, credentials);
        }

        @Override
        public void cancelAuth(final String requestId)
        {
            this.network.cancelAuth(requestId);
        }
    }

    private static DriverAuthState getOrCreateState(final WebDriver key, final LongSupplier clockMillis)
    {
        final LongSupplier effectiveClock = clockMillis != null ? clockMillis : System::currentTimeMillis;
        synchronized (DRIVER_STATES)
        {
            return DRIVER_STATES.computeIfAbsent(key, ignored -> new DriverAuthState(effectiveClock));
        }
    }

    private static WebDriver augmentSafely(final WebDriver driver)
    {
        try
        {
            return new Augmenter().augment(driver);
        }
        catch (final Exception e)
        {
            LOGGER.debug("Could not augment WebDriver '{}' for HasAuthentication: {}",
                    driver.getClass().getSimpleName(), e.getMessage());
            return driver;
        }
    }

    private static String stripUserInfo(final URI parsedUri, final String fallbackRaw)
    {
        if (parsedUri.getRawUserInfo() == null)
        {
            return fallbackRaw;
        }
        final StringBuilder sb = new StringBuilder();
        sb.append(parsedUri.getScheme()).append("://").append(parsedUri.getHost());
        if (parsedUri.getPort() >= 0)
        {
            sb.append(':').append(parsedUri.getPort());
        }
        if (parsedUri.getRawPath() != null)
        {
            sb.append(parsedUri.getRawPath());
        }
        if (parsedUri.getRawQuery() != null)
        {
            sb.append('?').append(parsedUri.getRawQuery());
        }
        if (parsedUri.getRawFragment() != null)
        {
            sb.append('#').append(parsedUri.getRawFragment());
        }
        return sb.toString();
    }

    private static AuthOrigin extractOriginSafe(final String rawUrl)
    {
        if (rawUrl == null || rawUrl.isBlank())
        {
            return null;
        }
        try
        {
            return AuthOrigin.fromUri(URI.create(rawUrl.trim()));
        }
        catch (final IllegalArgumentException e)
        {
            return null;
        }
    }

    /**
     * Mutable per-WebDriver Basic Auth state holding origin-scoped credentials and retry counters.
     */
    static final class DriverAuthState
    {
        private final LongSupplier clockMillis;

        private final Map<AuthOrigin, UsernameAndPassword> originCredentials = new ConcurrentHashMap<>();

        private final Map<String, Integer> bidiRequestAttempts = new ConcurrentHashMap<>();

        private final Map<AuthOrigin, Deque<Long>> cdpOriginChallengeTimestamps = new ConcurrentHashMap<>();

        private final Map<AuthOrigin, Integer> cdpOriginTotalChallenges = new ConcurrentHashMap<>();

        private final ThreadLocal<Credentials> lastMatchedCdpCredentials = new ThreadLocal<>();

        private BidiNetworkAdapter bidiNetwork;

        private String bidiInterceptId;

        private boolean bidiRegistered;

        private boolean cdpRegistered;

        private String cdpWindowHandle;

        DriverAuthState(final LongSupplier clockMillis)
        {
            this.clockMillis = clockMillis != null ? clockMillis : System::currentTimeMillis;
        }

        void setCredentials(final AuthOrigin origin, final UsernameAndPassword creds)
        {
            this.originCredentials.put(origin, creds);
            // Reset retry counters whenever credentials are freshly registered or rotated
            synchronized (this.cdpOriginChallengeTimestamps)
            {
                this.cdpOriginChallengeTimestamps.clear();
                this.cdpOriginTotalChallenges.clear();
            }
            this.bidiRequestAttempts.clear();
            this.lastMatchedCdpCredentials.remove();
        }

        void restoreCredentials(final AuthOrigin origin, final UsernameAndPassword previousCreds)
        {
            if (previousCreds == null)
            {
                this.originCredentials.remove(origin);
            }
            else
            {
                this.originCredentials.put(origin, previousCreds);
            }
            synchronized (this.cdpOriginChallengeTimestamps)
            {
                this.cdpOriginChallengeTimestamps.clear();
                this.cdpOriginTotalChallenges.clear();
            }
            this.bidiRequestAttempts.clear();
            this.lastMatchedCdpCredentials.remove();
        }

        void clearCredentialsAndAttempts()
        {
            this.originCredentials.clear();
            synchronized (this.cdpOriginChallengeTimestamps)
            {
                this.cdpOriginChallengeTimestamps.clear();
                this.cdpOriginTotalChallenges.clear();
            }
            this.bidiRequestAttempts.clear();
            this.lastMatchedCdpCredentials.remove();
        }

        UsernameAndPassword getCredentials(final AuthOrigin origin)
        {
            if (origin == null)
            {
                return null;
            }
            return this.originCredentials.get(origin);
        }

        int recordBidiAttempt(final String requestId)
        {
            return this.bidiRequestAttempts.merge(requestId, 1, Integer::sum);
        }

        boolean shouldAnswerCdpChallenge(final URI uri)
        {
            final AuthOrigin origin = AuthOrigin.fromUri(uri);
            if (origin == null)
            {
                this.lastMatchedCdpCredentials.remove();
                return false;
            }
            final UsernameAndPassword creds = getCredentials(origin);
            if (creds == null)
            {
                this.lastMatchedCdpCredentials.remove();
                return false;
            }

            synchronized (this.cdpOriginChallengeTimestamps)
            {
                final int totalForOrigin = this.cdpOriginTotalChallenges.getOrDefault(origin, 0);
                if (totalForOrigin >= MAX_CDP_TOTAL_CHALLENGES_PER_ORIGIN)
                {
                    LOGGER.warn("Stopping repeated CDP HTTP Basic Auth challenge for origin '{}://{}:{}' "
                                    + "(total attempt budget exceeded)",
                            origin.scheme(), origin.host(), origin.port());
                    this.lastMatchedCdpCredentials.remove();
                    return false;
                }

                final Deque<Long> timestamps =
                        this.cdpOriginChallengeTimestamps.computeIfAbsent(origin, ignored -> new ArrayDeque<>());
                final long now = this.clockMillis.getAsLong();
                while (!timestamps.isEmpty() && (now - timestamps.peekFirst()) > CDP_LOOP_WINDOW_MS)
                {
                    timestamps.removeFirst();
                }
                if (timestamps.size() >= MAX_CDP_CHALLENGES_PER_ORIGIN_IN_WINDOW)
                {
                    LOGGER.warn("Stopping repeated CDP HTTP Basic Auth challenge for origin '{}://{}:{}' "
                                    + "(possible invalid credentials)",
                            origin.scheme(), origin.host(), origin.port());
                    this.lastMatchedCdpCredentials.remove();
                    return false;
                }
                timestamps.addLast(now);
                this.cdpOriginTotalChallenges.put(origin, totalForOrigin + 1);
            }

            this.lastMatchedCdpCredentials.set(creds);
            return true;
        }

        Credentials currentCdpCredentials()
        {
            final Credentials matched = this.lastMatchedCdpCredentials.get();
            this.lastMatchedCdpCredentials.remove();
            return matched;
        }
    }
}
