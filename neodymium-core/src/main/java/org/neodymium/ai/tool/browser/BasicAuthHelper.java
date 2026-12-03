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
import java.net.URI;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import org.openqa.selenium.Credentials;
import org.openqa.selenium.HasAuthentication;
import org.openqa.selenium.UsernameAndPassword;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WrapsDriver;
import org.openqa.selenium.bidi.HasBiDi;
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
 * <p>Credentials are strictly scoped to the target host, rotated in place per {@link WebDriver} without
 * stacking duplicate listeners, and protected against infinite 401 retry loops on invalid credentials.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public final class BasicAuthHelper
{
    private static final Logger LOGGER = LoggerFactory.getLogger(BasicAuthHelper.class);

    private static final int MAX_WRAPPER_DEPTH = 10;

    static final int MAX_BIDI_ATTEMPTS_PER_REQUEST = 1;

    static final int MAX_CDP_ATTEMPTS_PER_URI = 2;

    /**
     * Per-WebDriver authentication state keyed by the unwrapped driver instance so entries are automatically
     * reclaimed when a driver session closes.
     */
    private static final Map<WebDriver, DriverAuthState> DRIVER_STATES =
            Collections.synchronizedMap(new WeakHashMap<>());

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
     * Validated and sanitized Basic Auth navigation target.
     *
     * @param cleanUrl the target URL with any embedded userInfo stripped
     * @param host     the target host
     */
    record ParsedAuthTarget(String cleanUrl, String host)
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
        final ParsedAuthTarget target = validateAndSanitizeTarget(rawUrl, username, password);

        // Layer 1: Reuse Selenide Proxy ONLY if the user/test has already enabled it and attached it
        if (Configuration.proxyEnabled
                && (!WebDriverRunner.hasWebDriverStarted() || WebDriverRunner.getSelenideProxy() != null))
        {
            Selenide.open(
                    target.cleanUrl(),
                    AuthenticationType.BASIC,
                    new BasicAuthCredentials(target.host(), username, password));
            return new BasicAuthResult(target.cleanUrl(), target.host(), AuthTransport.SELENIDE_PROXY);
        }

        // Layer 2 (BiDi) & Layer 3 (CDP HasAuthentication): ensure driver is started, then register & open
        final WebDriver driver = WebDriverRunner.getAndCheckWebDriver();
        final AuthTransport transport = registerForDriver(
                driver,
                target.host(),
                username,
                password,
                BasicAuthHelper::augmentSafely,
                BasicAuthHelper::tryCreateBidiAdapter);

        Selenide.open(target.cleanUrl());
        return new BasicAuthResult(target.cleanUrl(), target.host(), transport);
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
            throw new IllegalArgumentException("Invalid URL for HTTP Basic Auth navigation.", e);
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
        return new ParsedAuthTarget(cleanUrl, host);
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
     * Registers host-scoped Basic Auth credentials on the given driver using BiDi (preferred) or CDP
     * {@link HasAuthentication} (fallback). Package-private for deterministic unit testing.
     *
     * @param initialDriver      the active WebDriver (possibly wrapped)
     * @param targetHost         the host to scope credentials to
     * @param username           the Basic Auth username
     * @param password           the Basic Auth password
     * @param augmenterFn        function used to augment non-{@link HasAuthentication} remote drivers
     * @param bidiNetworkFactory factory creating a BiDi {@link Network} module for a BiDi-capable driver
     * @return the {@link AuthTransport} activated
     */
    static AuthTransport registerForDriver(
            final WebDriver initialDriver,
            final String targetHost,
            final String username,
            final String password,
            final Function<WebDriver, WebDriver> augmenterFn,
            final Function<WebDriver, BidiNetworkAdapter> bidiNetworkFactory)
    {
        final WebDriver unwrapped = unwrapDriver(initialDriver);
        final String normalizedHost = targetHost.toLowerCase(Locale.ROOT);
        final UsernameAndPassword creds = new UsernameAndPassword(username, password);

        // Layer 2: WebDriver BiDi (W3C standard — Firefox default, Chrome/Edge when webSocketUrl=true)
        final DriverAuthState state = getOrCreateState(unwrapped);
        synchronized (state)
        {
            if (state.bidiRegistered)
            {
                state.setCredentials(normalizedHost, creds);
                LOGGER.debug("Updated BiDi HTTP Basic Auth for host '{}'", normalizedHost);
                return AuthTransport.BIDI;
            }
            if (state.cdpRegistered)
            {
                state.setCredentials(normalizedHost, creds);
                LOGGER.debug("Updated CDP HasAuthentication HTTP Basic Auth for host '{}'", normalizedHost);
                return AuthTransport.CDP;
            }
            final BidiNetworkAdapter network = bidiNetworkFactory.apply(unwrapped);
            if (network != null)
            {
                state.setCredentials(normalizedHost, creds);
                // Subscribe to authRequired before enabling the intercept to avoid stalling in-flight events
                network.onAuthRequired((requestId, requestUrl) ->
                        handleBidiAuthRequired(network, state, requestId, requestUrl));
                network.addAuthIntercept();
                state.bidiRegistered = true;
                LOGGER.debug("Registered BiDi HTTP Basic Auth for host '{}'", normalizedHost);
                return AuthTransport.BIDI;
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
                state.setCredentials(normalizedHost, creds);
                if (!state.cdpRegistered)
                {
                    hasAuth.register(
                            state::shouldAnswerCdpChallenge,
                            state::currentCdpCredentials);
                    state.cdpRegistered = true;
                }
            }
            LOGGER.debug("Registered CDP HasAuthentication HTTP Basic Auth for host '{}'", normalizedHost);
            return AuthTransport.CDP;
        }

        throw new IllegalStateException(
                "Active WebDriver (" + unwrapped.getClass().getSimpleName()
                        + ") does not support HTTP Basic Auth via WebDriver BiDi or CDP HasAuthentication. "
                        + "Enable WebDriver BiDi (webSocketUrl=true) or Selenide Proxy for this browser.");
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

        final String host = extractHostSafe(requestUrl);
        final UsernameAndPassword creds = state.getCredentials(host);
        try
        {
            if (creds == null)
            {
                network.continueWithAuthNoCredentials(requestId);
                return;
            }

            final int attempt = state.recordBidiAttempt(requestId);
            if (attempt > MAX_BIDI_ATTEMPTS_PER_REQUEST)
            {
                LOGGER.warn("Cancelling repeated BiDi HTTP Basic Auth challenge for host '{}' (possible invalid credentials)", host);
                network.cancelAuth(requestId);
                return;
            }

            network.continueWithAuth(requestId, creds);
        }
        catch (final RuntimeException e)
        {
            LOGGER.warn("Failed to respond to BiDi HTTP Basic Auth challenge for host '{}': {}", host, e.getMessage());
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
        void addAuthIntercept();

        void onAuthRequired(BiConsumer<String, String> listener);

        void continueWithAuth(String requestId, UsernameAndPassword credentials);

        void continueWithAuthNoCredentials(String requestId);

        void cancelAuth(String requestId);
    }

    private static final class SeleniumBidiNetworkAdapter implements BidiNetworkAdapter
    {
        private final Network network;

        private SeleniumBidiNetworkAdapter(final WebDriver driver)
        {
            this.network = new Network(driver);
        }

        @Override
        public void addAuthIntercept()
        {
            this.network.addIntercept(new AddInterceptParameters(InterceptPhase.AUTH_REQUIRED));
        }

        @Override
        public void onAuthRequired(final BiConsumer<String, String> listener)
        {
            this.network.onAuthRequired(details ->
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
        public void continueWithAuthNoCredentials(final String requestId)
        {
            this.network.continueWithAuthNoCredentials(requestId);
        }

        @Override
        public void cancelAuth(final String requestId)
        {
            this.network.cancelAuth(requestId);
        }
    }

    private static DriverAuthState getOrCreateState(final WebDriver key)
    {
        synchronized (DRIVER_STATES)
        {
            return DRIVER_STATES.computeIfAbsent(key, ignored -> new DriverAuthState());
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

    private static String extractHostSafe(final String rawUrl)
    {
        if (rawUrl == null || rawUrl.isBlank())
        {
            return null;
        }
        try
        {
            return URI.create(rawUrl.trim()).getHost();
        }
        catch (final IllegalArgumentException e)
        {
            return null;
        }
    }

    /**
     * Mutable per-WebDriver Basic Auth state holding host-scoped credentials and retry counters.
     */
    static final class DriverAuthState
    {
        private final Map<String, UsernameAndPassword> hostCredentials = new ConcurrentHashMap<>();

        private final Map<String, Integer> bidiRequestAttempts = new ConcurrentHashMap<>();

        private final Map<String, Integer> cdpUriAttempts = new ConcurrentHashMap<>();

        private final ThreadLocal<Credentials> lastMatchedCdpCredentials = new ThreadLocal<>();

        private boolean bidiRegistered;

        private boolean cdpRegistered;

        void setCredentials(final String normalizedHost, final UsernameAndPassword creds)
        {
            this.hostCredentials.put(normalizedHost, creds);
            // Reset retry counters whenever credentials are freshly registered or rotated
            this.cdpUriAttempts.clear();
            this.bidiRequestAttempts.clear();
        }

        UsernameAndPassword getCredentials(final String host)
        {
            if (host == null || host.isBlank())
            {
                return null;
            }
            return this.hostCredentials.get(host.toLowerCase(Locale.ROOT));
        }

        int recordBidiAttempt(final String requestId)
        {
            return this.bidiRequestAttempts.merge(requestId, 1, Integer::sum);
        }

        boolean shouldAnswerCdpChallenge(final URI uri)
        {
            if (uri == null)
            {
                this.lastMatchedCdpCredentials.remove();
                return false;
            }
            final String host = uri.getHost();
            final UsernameAndPassword creds = getCredentials(host);
            if (creds == null)
            {
                this.lastMatchedCdpCredentials.remove();
                return false;
            }
            final int attempts = this.cdpUriAttempts.merge(uri.toString(), 1, Integer::sum);
            if (attempts > MAX_CDP_ATTEMPTS_PER_URI)
            {
                LOGGER.warn("Stopping repeated CDP HTTP Basic Auth challenge for host '{}' (possible invalid credentials)",
                        host.toLowerCase(Locale.ROOT));
                this.lastMatchedCdpCredentials.remove();
                return false;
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
