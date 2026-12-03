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

import com.browserup.bup.filters.RequestFilter;
import com.codeborne.selenide.SelenideConfig;
import com.codeborne.selenide.proxy.AuthenticationFilter;
import com.codeborne.selenide.proxy.SelenideProxyServer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.SimpleToolContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;
import org.openqa.selenium.Credentials;
import org.openqa.selenium.HasAuthentication;
import org.openqa.selenium.UsernameAndPassword;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WrapsDriver;
import org.openqa.selenium.bidi.HasBiDi;

/**
 * Unit tests for {@link BasicAuthHelper} and HTTP Basic Auth handling in {@link BrowserToolProvider}'s
 * {@code navigate} tool.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public class BasicAuthHelperTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    public void testValidateAndSanitizeTargetStripsUserInfoPreservesEncoding()
    {
        final BasicAuthHelper.ParsedAuthTarget target = BasicAuthHelper.validateAndSanitizeTarget(
                "https://oldUser:oldPass@Example.COM:8443/path%20one/page?q=a%20b#sec",
                "alice",
                "s3cr3t");

        Assertions.assertEquals("https://Example.COM:8443/path%20one/page?q=a%20b#sec", target.cleanUrl());
        Assertions.assertEquals("Example.COM", target.host());
    }

    @Test
    public void testValidateRejectsInvalidInputsWithoutEchoingPassword()
    {
        final String secret = "TOP_SECRET_PASS_999";

        final IllegalArgumentException blankUrl = Assertions.assertThrows(IllegalArgumentException.class,
                () -> BasicAuthHelper.validateAndSanitizeTarget("   ", "user", secret));
        Assertions.assertFalse(blankUrl.getMessage().contains(secret));

        final IllegalArgumentException badScheme = Assertions.assertThrows(IllegalArgumentException.class,
                () -> BasicAuthHelper.validateAndSanitizeTarget("javascript:alert(1)", "user", secret));
        Assertions.assertFalse(badScheme.getMessage().contains(secret));

        final IllegalArgumentException blankUser = Assertions.assertThrows(IllegalArgumentException.class,
                () -> BasicAuthHelper.validateAndSanitizeTarget("https://example.com", " ", secret));
        Assertions.assertFalse(blankUser.getMessage().contains(secret));

        Assertions.assertThrows(IllegalArgumentException.class,
                () -> BasicAuthHelper.validateAndSanitizeTarget("https://example.com", "user", null));

        final IllegalArgumentException invalidSyntax = Assertions.assertThrows(IllegalArgumentException.class,
                () -> BasicAuthHelper.validateAndSanitizeTarget("https://alice:" + secret + "@bad host/path", "alice", secret));
        Assertions.assertNull(invalidSyntax.getCause(),
                "Invalid URL exception must not retain URI syntax cause containing embedded credentials");
        Assertions.assertFalse(invalidSyntax.getMessage().contains(secret));
    }

    @Test
    public void testResolveAgainstBaseUrlHandlesRelativeAndLeavesSchemesUntouched()
    {
        Assertions.assertEquals("https://staging.example.com/protected",
                BasicAuthHelper.resolveAgainstBaseUrl("/protected", "https://staging.example.com"));
        Assertions.assertEquals("https://staging.example.com/protected",
                BasicAuthHelper.resolveAgainstBaseUrl("/protected", "https://staging.example.com/"));
        Assertions.assertEquals("https://staging.example.com/protected",
                BasicAuthHelper.resolveAgainstBaseUrl("protected", "https://staging.example.com"));
        Assertions.assertEquals("https://staging.example.com/protected?next=https://app.example.com/home",
                BasicAuthHelper.resolveAgainstBaseUrl(
                        "/protected?next=https://app.example.com/home",
                        "https://staging.example.com"));
        Assertions.assertEquals("https://staging.example.com/protected?next=https://app.example.com/home",
                BasicAuthHelper.resolveAgainstBaseUrl(
                        "protected?next=https://app.example.com/home",
                        "https://staging.example.com"));
        Assertions.assertEquals("https://staging.example.com/protected#https://app.example.com",
                BasicAuthHelper.resolveAgainstBaseUrl(
                        "/protected#https://app.example.com",
                        "https://staging.example.com/"));
        Assertions.assertEquals("https://other.example.com/login",
                BasicAuthHelper.resolveAgainstBaseUrl("https://other.example.com/login", "https://staging.example.com"));
        Assertions.assertEquals("javascript:alert(1)",
                BasicAuthHelper.resolveAgainstBaseUrl("javascript:alert(1)", "https://staging.example.com"));
        Assertions.assertEquals("//other.example.com/protected",
                BasicAuthHelper.resolveAgainstBaseUrl("//other.example.com/protected", "https://staging.example.com"));
        Assertions.assertEquals("://missing-scheme.example.com/protected",
                BasicAuthHelper.resolveAgainstBaseUrl("://missing-scheme.example.com/protected", "https://staging.example.com"));

        final BasicAuthHelper.ParsedAuthTarget resolvedQueryTarget = BasicAuthHelper.validateAndSanitizeTarget(
                BasicAuthHelper.resolveAgainstBaseUrl(
                        "/protected?next=https://app.example.com/home",
                        "https://staging.example.com"),
                "alice",
                "s3cr3t");
        Assertions.assertEquals("https://staging.example.com/protected?next=https://app.example.com/home",
                resolvedQueryTarget.cleanUrl());
        Assertions.assertEquals("staging.example.com", resolvedQueryTarget.host());
    }

    @Test
    public void testUnwrapDriverHandlesNestedWrapsDriver()
    {
        final WebDriver inner = createPlainDriverProxy();
        final WebDriver middle = createWrapperDriverProxy(inner);
        final WebDriver outer = createWrapperDriverProxy(middle);

        Assertions.assertSame(inner, BasicAuthHelper.unwrapDriver(outer));
    }

    @Test
    public void testRegisterPrefersBiDiWithHostScopingRotationAnd401LoopGuard()
    {
        final AtomicInteger cdpRegisterCalls = new AtomicInteger();
        final WebDriver driver = createBiDiAndAuthDriverProxy(cdpRegisterCalls, null, null);
        final FakeBidiNetworkAdapter network = new FakeBidiNetworkAdapter();

        final BasicAuthHelper.AuthTransport transport = BasicAuthHelper.registerForDriver(
                driver,
                BasicAuthHelper.AuthOrigin.of("https", "protected.example.com", -1),
                "alice",
                "pass1",
                d -> d,
                d -> network);

        Assertions.assertEquals(BasicAuthHelper.AuthTransport.BIDI, transport);
        Assertions.assertEquals(0, cdpRegisterCalls.get(), "CDP register must not be called when BiDi is active");
        Assertions.assertEquals(1, network.interceptCalls);
        Assertions.assertEquals(1, network.listenerRegistrations);
        Assertions.assertEquals(List.of("onAuthRequired", "addAuthIntercept"), network.callOrder,
                "Listener must be subscribed before enabling AUTH_REQUIRED intercept");

        // 1. Matching origin (case-insensitive, default port 443) -> continueWithAuth
        network.fireAuthRequired("req-1", "https://PROTECTED.example.com/dashboard");
        Assertions.assertEquals("alice", network.submittedAuth.get("req-1").username());
        Assertions.assertEquals("pass1", network.submittedAuth.get("req-1").password());

        // 2. Repeated challenge on same requestId (invalid credentials loop) -> cancelAuth
        network.fireAuthRequired("req-1", "https://protected.example.com/dashboard");
        Assertions.assertTrue(network.cancelledRequests.contains("req-1"));

        // 3. Third-party host -> cancelAuth (never leaks credentials and avoids blocking native prompts)
        network.fireAuthRequired("req-2", "https://cdn.thirdparty.org/script.js");
        Assertions.assertTrue(network.cancelledRequests.contains("req-2"));
        Assertions.assertFalse(network.submittedAuth.containsKey("req-2"));

        // 4. Credential rotation updates in place without re-registering listener
        BasicAuthHelper.registerForDriver(
                driver,
                BasicAuthHelper.AuthOrigin.of("https", "protected.example.com", -1),
                "bob",
                "pass2",
                d -> d,
                d -> network);
        Assertions.assertEquals(1, network.listenerRegistrations);

        network.fireAuthRequired("req-3", "https://protected.example.com/admin");
        Assertions.assertEquals("bob", network.submittedAuth.get("req-3").username());
        Assertions.assertEquals("pass2", network.submittedAuth.get("req-3").password());
        // 5. RuntimeException from BiDi network response is caught cleanly (never crashes dispatcher thread)
        network.throwOnContinue = true;
        Assertions.assertDoesNotThrow(() ->
                network.fireAuthRequired("req-4", "https://protected.example.com/aborted"));
    }

    @Test
    public void testRegisterFallsBackToCdpWhenBiDiInactiveWithAugmenterHostScopingRotationAndLoopGuard()
    {
        final AtomicInteger cdpRegisterCalls = new AtomicInteger();
        final AtomicInteger augmenterCalls = new AtomicInteger();
        final AtomicReference<Predicate<URI>> predRef = new AtomicReference<>();
        final AtomicReference<Supplier<Credentials>> suppRef = new AtomicReference<>();
        final WebDriver rawRemote = createPlainDriverProxy();
        final WebDriver augmented = createBiDiAndAuthDriverProxy(cdpRegisterCalls, predRef, suppRef);
        final AtomicLong clock = new AtomicLong(1_000L);

        final BasicAuthHelper.AuthTransport transport = BasicAuthHelper.registerForDriver(
                rawRemote,
                BasicAuthHelper.AuthOrigin.of("https", "staging.example.com", -1),
                "alice",
                "pass1",
                d ->
                {
                    augmenterCalls.incrementAndGet();
                    return augmented;
                },
                d -> null,
                clock::get);

        Assertions.assertEquals(BasicAuthHelper.AuthTransport.CDP, transport);
        Assertions.assertEquals(1, cdpRegisterCalls.get());
        Assertions.assertEquals(1, augmenterCalls.get());

        final Predicate<URI> predicate = predRef.get();
        final Supplier<Credentials> supplier = suppRef.get();

        // Matching origin (case-insensitive)
        Assertions.assertTrue(predicate.test(URI.create("https://STAGING.EXAMPLE.COM/home")));
        final UsernameAndPassword firstCreds = (UsernameAndPassword) supplier.get();
        Assertions.assertEquals("alice", firstCreds.username());
        Assertions.assertEquals("pass1", firstCreds.password());
        // ThreadLocal credential is cleared on read
        Assertions.assertNull(supplier.get());

        // Third-party host and null-host URI are rejected
        Assertions.assertFalse(predicate.test(URI.create("https://other.example.com/home")));
        Assertions.assertFalse(predicate.test(URI.create("about:blank")));
        Assertions.assertFalse(predicate.test(null));

        // Rapid bursts exceeding MAX_CDP_CHALLENGES_PER_ORIGIN_IN_WINDOW within window are stopped
        for (int i = 1; i < BasicAuthHelper.MAX_CDP_CHALLENGES_PER_ORIGIN_IN_WINDOW; i++)
        {
            Assertions.assertTrue(predicate.test(URI.create("https://STAGING.EXAMPLE.COM")));
            Assertions.assertNotNull(supplier.get());
        }
        Assertions.assertFalse(predicate.test(URI.create("https://STAGING.EXAMPLE.COM")));

        // Credential rotation replaces credentials in place, resets counter, and skips re-registering/re-augmenting
        BasicAuthHelper.registerForDriver(
                rawRemote,
                BasicAuthHelper.AuthOrigin.of("https", "staging.example.com", -1),
                "bob",
                "pass2",
                d ->
                {
                    augmenterCalls.incrementAndGet();
                    return augmented;
                },
                d -> null,
                clock::get);
        Assertions.assertEquals(1, cdpRegisterCalls.get());
        Assertions.assertEquals(1, augmenterCalls.get(), "Already-registered CDP driver must not be re-augmented");

        Assertions.assertTrue(predicate.test(URI.create("https://STAGING.EXAMPLE.COM/home")));
        final UsernameAndPassword rotated = (UsernameAndPassword) supplier.get();
        Assertions.assertEquals("bob", rotated.username());
        Assertions.assertEquals("pass2", rotated.password());
    }

    @Test
    public void testShouldUseSelenideProxyFallsBackWhenGetProxyThrowsIllegalStateException()
    {
        Assertions.assertFalse(BasicAuthHelper.shouldUseSelenideProxy(
                () -> false,
                () -> false,
                () -> null));

        Assertions.assertTrue(BasicAuthHelper.shouldUseSelenideProxy(
                () -> true,
                () -> false,
                () -> null));

        Assertions.assertFalse(BasicAuthHelper.shouldUseSelenideProxy(
                () -> true,
                () -> true,
                () ->
                {
                    throw new IllegalStateException("proxy server is not created");
                }));

        final SelenideProxyServer unstartedProxy = new SelenideProxyServer(new SelenideConfig(), null);
        Assertions.assertFalse(BasicAuthHelper.shouldUseSelenideProxy(
                () -> true,
                () -> true,
                () -> unstartedProxy));

        final SelenideProxyServer startedProxy = new SelenideProxyServer(new SelenideConfig(), null)
        {
            @Override
            public boolean isStarted()
            {
                return true;
            }
        };
        Assertions.assertTrue(BasicAuthHelper.shouldUseSelenideProxy(
                () -> true,
                () -> true,
                () -> startedProxy));
    }

    @Test
    public void testBiDiSetupFailureRollsBackAndFallsBackToCdp()
    {
        final AtomicInteger cdpRegisterCalls = new AtomicInteger();
        final AtomicReference<Predicate<URI>> predRef = new AtomicReference<>();
        final AtomicReference<Supplier<Credentials>> suppRef = new AtomicReference<>();
        final WebDriver driver = createBiDiAndAuthDriverProxy(cdpRegisterCalls, predRef, suppRef);
        final FakeBidiNetworkAdapter failingNetwork = new FakeBidiNetworkAdapter();
        failingNetwork.throwOnAddIntercept = true;

        final BasicAuthHelper.AuthTransport transport = BasicAuthHelper.registerForDriver(
                driver,
                BasicAuthHelper.AuthOrigin.of("https", "bidi-fallback.example.com", -1),
                "alice",
                "pass1",
                d -> d,
                d -> failingNetwork);

        Assertions.assertEquals(BasicAuthHelper.AuthTransport.CDP, transport);
        Assertions.assertTrue(failingNetwork.closed, "Failing BiDi adapter must be closed on rollback");
        Assertions.assertEquals(1, cdpRegisterCalls.get());
        Assertions.assertTrue(predRef.get().test(URI.create("https://bidi-fallback.example.com")));
        final UsernameAndPassword creds = (UsernameAndPassword) suppRef.get().get();
        Assertions.assertEquals("alice", creds.username());
        Assertions.assertEquals("pass1", creds.password());
    }

    @Test
    public void testOriginScopingPreventsHttpsToHttpDowngradeAndCrossPortLeakage()
    {
        // BiDi origin scoping
        final WebDriver bidiDriver = createBiDiAndAuthDriverProxy(new AtomicInteger(), null, null);
        final FakeBidiNetworkAdapter network = new FakeBidiNetworkAdapter();
        BasicAuthHelper.registerForDriver(
                bidiDriver,
                BasicAuthHelper.AuthOrigin.of("https", "Example.COM", -1),
                "alice",
                "pass1",
                d -> d,
                d -> network);

        network.fireAuthRequired("bidi-match-port", "https://example.com:443/dashboard");
        Assertions.assertTrue(network.submittedAuth.containsKey("bidi-match-port"));

        network.fireAuthRequired("bidi-downgrade", "http://example.com/dashboard");
        Assertions.assertTrue(network.cancelledRequests.contains("bidi-downgrade"));
        Assertions.assertFalse(network.submittedAuth.containsKey("bidi-downgrade"));

        network.fireAuthRequired("bidi-wrong-port", "https://example.com:8443/dashboard");
        Assertions.assertTrue(network.cancelledRequests.contains("bidi-wrong-port"));
        Assertions.assertFalse(network.submittedAuth.containsKey("bidi-wrong-port"));

        // CDP origin scoping (HTTP localhost:8542 must not match localhost:9000 or https://localhost:8542)
        final AtomicReference<Predicate<URI>> predRef = new AtomicReference<>();
        final AtomicReference<Supplier<Credentials>> suppRef = new AtomicReference<>();
        final WebDriver cdpDriver = createBiDiAndAuthDriverProxy(new AtomicInteger(), predRef, suppRef);
        BasicAuthHelper.registerForDriver(
                cdpDriver,
                BasicAuthHelper.AuthOrigin.of("http", "localhost", 8542),
                "bob",
                "pass2",
                d -> d,
                d -> null);

        final Predicate<URI> predicate = predRef.get();
        Assertions.assertTrue(predicate.test(URI.create("http://LOCALHOST:8542")));
        Assertions.assertNotNull(suppRef.get().get());
        Assertions.assertFalse(predicate.test(URI.create("http://localhost:9000")));
        Assertions.assertFalse(predicate.test(URI.create("https://localhost:8542")));
    }

    @Test
    public void testCdpOriginOnlyLoopGuardAllowsBurstAndResetsAfterQuietWindow()
    {
        final AtomicReference<Predicate<URI>> predRef = new AtomicReference<>();
        final AtomicReference<Supplier<Credentials>> suppRef = new AtomicReference<>();
        final WebDriver driver = createBiDiAndAuthDriverProxy(new AtomicInteger(), predRef, suppRef);
        final AtomicLong clock = new AtomicLong(10_000L);

        BasicAuthHelper.registerForDriver(
                driver,
                BasicAuthHelper.AuthOrigin.of("https", "staging.example.com", -1),
                "alice",
                "pass1",
                d -> d,
                d -> null,
                clock::get);

        final Predicate<URI> predicate = predRef.get();
        final Supplier<Credentials> supplier = suppRef.get();
        final URI originOnlyUri = URI.create("https://staging.example.com");

        // Multi-subresource burst up to MAX_CDP_CHALLENGES_PER_ORIGIN_IN_WINDOW is permitted
        for (int i = 0; i < BasicAuthHelper.MAX_CDP_CHALLENGES_PER_ORIGIN_IN_WINDOW; i++)
        {
            clock.addAndGet(50L);
            Assertions.assertTrue(predicate.test(originOnlyUri), "Challenge " + i + " within burst cap must pass");
            Assertions.assertNotNull(supplier.get());
        }

        // Next rapid challenge inside window trips 401 loop breaker
        clock.addAndGet(10L);
        Assertions.assertFalse(predicate.test(originOnlyUri), "Rapid challenge exceeding window cap must stop");

        // Advancing past CDP_LOOP_WINDOW_MS resets the sliding window
        clock.addAndGet(BasicAuthHelper.CDP_LOOP_WINDOW_MS + 100L);
        Assertions.assertTrue(predicate.test(originOnlyUri), "Challenge after quiet window must succeed again");
        Assertions.assertNotNull(supplier.get());
    }

    @Test
    public void testCdpLoopGuardStopsSlowRttAndExceedsTotalBudgetAcrossQuietWindows()
    {
        final AtomicReference<Predicate<URI>> predRef = new AtomicReference<>();
        final AtomicReference<Supplier<Credentials>> suppRef = new AtomicReference<>();
        final WebDriver driver = createBiDiAndAuthDriverProxy(new AtomicInteger(), predRef, suppRef);
        final AtomicLong clock = new AtomicLong(1_000L);

        BasicAuthHelper.registerForDriver(
                driver,
                BasicAuthHelper.AuthOrigin.of("https", "slow-staging.example.com", -1),
                "alice",
                "wrong",
                d -> d,
                d -> null,
                clock::get);

        final Predicate<URI> predicate = predRef.get();
        final Supplier<Credentials> supplier = suppRef.get();
        final URI originOnlyUri = URI.create("https://slow-staging.example.com");

        // 1. Slow RTT (400 ms per 401 round-trip) must still trip within the sliding window
        for (int i = 0; i < BasicAuthHelper.MAX_CDP_CHALLENGES_PER_ORIGIN_IN_WINDOW; i++)
        {
            clock.addAndGet(400L);
            Assertions.assertTrue(predicate.test(originOnlyUri), "Slow challenge " + i + " within burst cap must pass");
            Assertions.assertNotNull(supplier.get());
        }
        clock.addAndGet(400L);
        Assertions.assertFalse(predicate.test(originOnlyUri), "Slow-RTT 401 retry loop must still trip window cap");

        // 2. Arbitrarily high RTT (5_000 ms) that spans past the sliding window still stops at MAX_CDP_TOTAL_CHALLENGES_PER_ORIGIN
        BasicAuthHelper.registerForDriver(
                driver,
                BasicAuthHelper.AuthOrigin.of("https", "slow-staging.example.com", -1),
                "alice",
                "stillWrong",
                d -> d,
                d -> null,
                clock::get);
        for (int i = 0; i < BasicAuthHelper.MAX_CDP_TOTAL_CHALLENGES_PER_ORIGIN; i++)
        {
            clock.addAndGet(5_000L);
            Assertions.assertTrue(predicate.test(originOnlyUri), "Spaced challenge " + i + " within total cap must pass");
            Assertions.assertNotNull(supplier.get());
        }
        clock.addAndGet(5_000L);
        Assertions.assertFalse(predicate.test(originOnlyUri), "Total budget cap must terminate high-RTT retry loops");

        // 3. Rotating credentials resets both window and total challenge counters
        BasicAuthHelper.registerForDriver(
                driver,
                BasicAuthHelper.AuthOrigin.of("https", "slow-staging.example.com", -1),
                "alice",
                "correctPass",
                d -> d,
                d -> null,
                clock::get);
        Assertions.assertTrue(predicate.test(originOnlyUri));
        Assertions.assertEquals("correctPass", ((UsernameAndPassword) supplier.get()).password());
    }

    @Test
    public void testHasAuthenticatedDriverPersistsAfterClearAndClearHandlesThrowingWrapper()
    {
        Assertions.assertFalse(BasicAuthHelper.hasAuthenticatedDriver(null));

        final WebDriver untouched = createPlainDriverProxy();
        Assertions.assertFalse(BasicAuthHelper.hasAuthenticatedDriver(untouched));

        final WebDriver innerCdp = createBiDiAndAuthDriverProxy(new AtomicInteger(), null, null);
        final WebDriver wrappedCdp = createWrapperDriverProxy(innerCdp);
        BasicAuthHelper.registerForDriver(
                wrappedCdp,
                BasicAuthHelper.AuthOrigin.of("https", "example.com", -1),
                "alice",
                "pass1",
                d -> d,
                d -> null);

        Assertions.assertTrue(BasicAuthHelper.hasAuthenticatedDriver(innerCdp));
        Assertions.assertTrue(BasicAuthHelper.hasAuthenticatedDriver(wrappedCdp));

        BasicAuthHelper.clearForDriver(wrappedCdp);
        Assertions.assertTrue(BasicAuthHelper.hasAuthenticatedDriver(innerCdp),
                "Authenticated driver tracking must persist after clearForDriver so DriverCache reuse stays disabled");

        final WebDriver throwingWrapper = (WebDriver) Proxy.newProxyInstance(
                BasicAuthHelperTest.class.getClassLoader(),
                new Class<?>[] { WebDriver.class, WrapsDriver.class },
                (proxy, method, args) ->
                {
                    if ("getWrappedDriver".equals(method.getName()))
                    {
                        throw new IllegalStateException("Session already closed");
                    }
                    return handleObjectMethod(proxy, method.getName(), args);
                });
        Assertions.assertDoesNotThrow(() -> BasicAuthHelper.clearForDriver(throwingWrapper));
        Assertions.assertFalse(BasicAuthHelper.hasAuthenticatedDriver(throwingWrapper));
    }

    @Test
    public void testClearForDriverClearsBiDiAndCdpCredentialsWithoutStackingCdpHandlers()
    {
        // BiDi cleanup removes intercept, closes adapter, and allows fresh re-registration on next call
        final WebDriver bidiDriver = createBiDiAndAuthDriverProxy(new AtomicInteger(), null, null);
        final FakeBidiNetworkAdapter network1 = new FakeBidiNetworkAdapter();
        final FakeBidiNetworkAdapter network2 = new FakeBidiNetworkAdapter();
        BasicAuthHelper.registerForDriver(
                bidiDriver,
                BasicAuthHelper.AuthOrigin.of("https", "example.com", -1),
                "alice",
                "pass1",
                d -> d,
                d -> network1);

        BasicAuthHelper.clearForDriver(bidiDriver);
        Assertions.assertEquals(List.of("fake-intercept-1"), network1.removedIntercepts);
        Assertions.assertTrue(network1.closed);

        // Old BiDi listener sees cleared credentials if an event arrives late
        network1.fireAuthRequired("late-req", "https://example.com/page");
        Assertions.assertTrue(network1.cancelledRequests.contains("late-req"));

        // Re-registering on the cleared BiDi driver creates a clean new intercept
        BasicAuthHelper.registerForDriver(
                bidiDriver,
                BasicAuthHelper.AuthOrigin.of("https", "example.com", -1),
                "bob",
                "pass2",
                d -> d,
                d -> network2);
        Assertions.assertEquals(1, network2.interceptCalls);

        // CDP cleanup clears credentials without re-registering duplicate HasAuthentication handlers
        final AtomicInteger cdpRegisterCalls = new AtomicInteger();
        final AtomicReference<Predicate<URI>> predRef = new AtomicReference<>();
        final AtomicReference<Supplier<Credentials>> suppRef = new AtomicReference<>();
        final WebDriver cdpDriver = createBiDiAndAuthDriverProxy(cdpRegisterCalls, predRef, suppRef);

        BasicAuthHelper.registerForDriver(
                cdpDriver,
                BasicAuthHelper.AuthOrigin.of("https", "example.com", -1),
                "alice",
                "pass1",
                d -> d,
                d -> null);
        Assertions.assertEquals(1, cdpRegisterCalls.get());
        Assertions.assertTrue(predRef.get().test(URI.create("https://example.com")));
        Assertions.assertNotNull(suppRef.get().get());

        BasicAuthHelper.clearForDriver(cdpDriver);
        Assertions.assertFalse(predRef.get().test(URI.create("https://example.com")),
                "Cleared CDP driver must not supply old credentials to next test");
        Assertions.assertNull(suppRef.get().get());

        BasicAuthHelper.registerForDriver(
                cdpDriver,
                BasicAuthHelper.AuthOrigin.of("https", "example.com", -1),
                "charlie",
                "pass3",
                d -> d,
                d -> null);
        Assertions.assertEquals(1, cdpRegisterCalls.get(), "Reused CDP driver must not stack HasAuthentication listeners");
        Assertions.assertTrue(predRef.get().test(URI.create("https://example.com")));
        final UsernameAndPassword newCreds = (UsernameAndPassword) suppRef.get().get();
        Assertions.assertEquals("charlie", newCreds.username());
        Assertions.assertEquals("pass3", newCreds.password());
    }

    @Test
    public void testRegisterFailsFastOnUnsupportedDriverWithoutEchoingCredentials()
    {
        final WebDriver unsupported = createPlainDriverProxy();
        final String secret = "UNSUPPORTED_DRIVER_SECRET_123";

        final IllegalStateException ex = Assertions.assertThrows(IllegalStateException.class,
                () -> BasicAuthHelper.registerForDriver(
                        unsupported,
                        BasicAuthHelper.AuthOrigin.of("https", "example.com", -1),
                        "alice",
                        secret,
                        d -> d,
                        d -> null));

        Assertions.assertFalse(ex.getMessage().contains(secret));
        Assertions.assertFalse(ex.getMessage().contains("alice"));
    }

    @Test
    public void testNavigateToolSchemaAndPartialCredentialGuard() throws Exception
    {
        final ToolRegistry registry = new ToolRegistry();
        BrowserToolProvider.registerBrowserTools(registry);

        final AiTool navigateTool = registry.getTool("navigate").orElseThrow();
        final JsonNode schema = navigateTool.getDefinition().parametersSchema();
        Assertions.assertTrue(schema.path("properties").has("url"));
        Assertions.assertTrue(schema.path("properties").has("username"));
        Assertions.assertTrue(schema.path("properties").has("password"));
        Assertions.assertEquals(1, schema.path("required").size());
        Assertions.assertEquals("url", schema.path("required").get(0).asText());

        // Partial credentials (username only) -> clean error, never starts WebDriver
        final ObjectNode userOnlyArgs = MAPPER.createObjectNode();
        userOnlyArgs.put("url", "https://example.com");
        userOnlyArgs.put("username", "alice");
        final ToolResult userOnlyResult = navigateTool.execute(
                new ToolCall("c1", "navigate", userOnlyArgs),
                new SimpleToolContext(registry));
        Assertions.assertEquals(ToolResult.Status.ERROR, userOnlyResult.status());
        Assertions.assertFalse(userOnlyResult.content().contains("alice"));

        // Partial credentials (password only) -> clean error, never echoes password
        final ObjectNode passOnlyArgs = MAPPER.createObjectNode();
        passOnlyArgs.put("url", "https://example.com");
        passOnlyArgs.put("password", "MY_SECRET_PW");
        final ToolResult passOnlyResult = navigateTool.execute(
                new ToolCall("c2", "navigate", passOnlyArgs),
                new SimpleToolContext(registry));
        Assertions.assertEquals(ToolResult.Status.ERROR, passOnlyResult.status());
        Assertions.assertFalse(passOnlyResult.content().contains("MY_SECRET_PW"));
    }

    @Test
    public void testSelenideProxyMarksDriverAuthenticatedEvenWhenOpenThrows()
    {
        final WebDriver proxyDriver = createPlainDriverProxy();
        Assertions.assertFalse(BasicAuthHelper.hasAuthenticatedDriver(proxyDriver));

        final IllegalStateException thrown = Assertions.assertThrows(IllegalStateException.class,
                () -> BasicAuthHelper.openWithSelenideProxy(
                        () ->
                        {
                            throw new IllegalStateException("navigation timeout");
                        },
                        () -> true,
                        () -> proxyDriver));

        Assertions.assertEquals("navigation timeout", thrown.getMessage());
        Assertions.assertTrue(BasicAuthHelper.hasAuthenticatedDriver(proxyDriver),
                "Started driver must be marked authenticated in finally block even if Selenide.open throws");
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testCdpRegistrationFailureRollsBackCredentialsAndDoesNotMarkAuthenticated()
    {
        final AtomicInteger attempts = new AtomicInteger();
        final AtomicReference<Predicate<URI>> predRef = new AtomicReference<>();
        final AtomicReference<Supplier<Credentials>> suppRef = new AtomicReference<>();
        final WebDriver driver = (WebDriver) Proxy.newProxyInstance(
                BasicAuthHelperTest.class.getClassLoader(),
                new Class<?>[] { WebDriver.class, HasAuthentication.class },
                (proxy, method, args) ->
                {
                    if ("register".equals(method.getName()) && args != null && args.length == 2)
                    {
                        if (attempts.incrementAndGet() == 1)
                        {
                            throw new IllegalStateException("CDP handshake failed");
                        }
                        predRef.set((Predicate<URI>) args[0]);
                        suppRef.set((Supplier<Credentials>) args[1]);
                        return null;
                    }
                    return handleObjectMethod(proxy, method.getName(), args);
                });

        final BasicAuthHelper.AuthOrigin origin = BasicAuthHelper.AuthOrigin.of("https", "cdp-rollback.example.com", -1);
        Assertions.assertThrows(IllegalStateException.class,
                () -> BasicAuthHelper.registerForDriver(
                        driver,
                        origin,
                        "alice",
                        "wrongFirst",
                        d -> d,
                        d -> null));

        Assertions.assertFalse(BasicAuthHelper.hasAuthenticatedDriver(driver),
                "Failed CDP registration must not mark driver as authenticated");

        final BasicAuthHelper.AuthTransport transport = BasicAuthHelper.registerForDriver(
                driver,
                origin,
                "bob",
                "pass2",
                d -> d,
                d -> null);
        Assertions.assertEquals(BasicAuthHelper.AuthTransport.CDP, transport);
        Assertions.assertTrue(BasicAuthHelper.hasAuthenticatedDriver(driver));
        Assertions.assertTrue(predRef.get().test(URI.create("https://cdp-rollback.example.com")));
        final UsernameAndPassword creds = (UsernameAndPassword) suppRef.get().get();
        Assertions.assertEquals("bob", creds.username());
        Assertions.assertEquals("pass2", creds.password());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testClearSelenideProxyAuthRemovesFilterOnlyForMatchingStartedProxy()
    {
        final WebDriver targetDriver = createPlainDriverProxy();
        final WebDriver wrappedTargetDriver = createWrapperDriverProxy(targetDriver);
        final WebDriver otherDriver = createPlainDriverProxy();
        final AtomicInteger removeCalls = new AtomicInteger();
        final AuthenticationFilter countingFilter = new AuthenticationFilter()
        {
            @Override
            public void removeAuthentication()
            {
                removeCalls.incrementAndGet();
                super.removeAuthentication();
            }
        };

        final SelenideProxyServer unstartedProxy = new SelenideProxyServer(new SelenideConfig(), null)
        {
            @Override
            public <T extends RequestFilter> T requestFilter(final String name)
            {
                return (T) countingFilter;
            }
        };
        final SelenideProxyServer startedProxy = new SelenideProxyServer(new SelenideConfig(), null)
        {
            @Override
            public boolean isStarted()
            {
                return true;
            }

            @Override
            public <T extends RequestFilter> T requestFilter(final String name)
            {
                final String expectedFilterName = SelenideProxyServer.SELENIDE_PROXY_FILTER_PREFIX + "authentication";
                return expectedFilterName.equals(name) ? (T) countingFilter : null;
            }
        };

        // Different active driver -> do not touch proxy auth filter
        BasicAuthHelper.clearSelenideProxyAuthIfMatchingDriver(
                targetDriver,
                () -> true,
                () -> otherDriver,
                () -> startedProxy);
        Assertions.assertEquals(0, removeCalls.get());

        // Unstarted proxy -> do not touch proxy auth filter
        BasicAuthHelper.clearSelenideProxyAuthIfMatchingDriver(
                targetDriver,
                () -> true,
                () -> wrappedTargetDriver,
                () -> unstartedProxy);
        Assertions.assertEquals(0, removeCalls.get());

        // Matching unwrapped driver + started proxy -> clears filter once
        BasicAuthHelper.clearSelenideProxyAuthIfMatchingDriver(
                targetDriver,
                () -> true,
                () -> wrappedTargetDriver,
                () -> startedProxy);
        Assertions.assertEquals(1, removeCalls.get());
    }

    private static WebDriver createPlainDriverProxy()
    {
        return (WebDriver) Proxy.newProxyInstance(
                BasicAuthHelperTest.class.getClassLoader(),
                new Class<?>[] { WebDriver.class },
                (proxy, method, args) -> handleObjectMethod(proxy, method.getName(), args));
    }

    private static WebDriver createWrapperDriverProxy(final WebDriver inner)
    {
        return (WebDriver) Proxy.newProxyInstance(
                BasicAuthHelperTest.class.getClassLoader(),
                new Class<?>[] { WebDriver.class, WrapsDriver.class },
                (proxy, method, args) ->
                {
                    if ("getWrappedDriver".equals(method.getName()))
                    {
                        return inner;
                    }
                    return handleObjectMethod(proxy, method.getName(), args);
                });
    }

    @SuppressWarnings("unchecked")
    private static WebDriver createBiDiAndAuthDriverProxy(
            final AtomicInteger cdpRegisterCalls,
            final AtomicReference<Predicate<URI>> predRef,
            final AtomicReference<Supplier<Credentials>> suppRef)
    {
        return (WebDriver) Proxy.newProxyInstance(
                BasicAuthHelperTest.class.getClassLoader(),
                new Class<?>[] { WebDriver.class, HasBiDi.class, HasAuthentication.class },
                (proxy, method, args) ->
                {
                    if ("register".equals(method.getName()) && args != null && args.length == 2)
                    {
                        cdpRegisterCalls.incrementAndGet();
                        if (predRef != null)
                        {
                            predRef.set((Predicate<URI>) args[0]);
                        }
                        if (suppRef != null)
                        {
                            suppRef.set((Supplier<Credentials>) args[1]);
                        }
                        return null;
                    }
                    return handleObjectMethod(proxy, method.getName(), args);
                });
    }

    private static Object handleObjectMethod(final Object proxy, final String methodName, final Object[] args)
    {
        if ("equals".equals(methodName) && args != null && args.length == 1)
        {
            return proxy == args[0];
        }
        if ("hashCode".equals(methodName))
        {
            return System.identityHashCode(proxy);
        }
        if ("toString".equals(methodName))
        {
            return "FakeWebDriver@" + Integer.toHexString(System.identityHashCode(proxy));
        }
        return null;
    }

    private static final class FakeBidiNetworkAdapter implements BasicAuthHelper.BidiNetworkAdapter
    {
        private int interceptCalls;

        private int listenerRegistrations;

        private boolean throwOnContinue;

        private boolean throwOnAddIntercept;

        private boolean closed;

        private final List<String> callOrder = new ArrayList<>();

        private BiConsumer<String, String> listener;

        private final Map<String, UsernameAndPassword> submittedAuth = new LinkedHashMap<>();

        private final List<String> cancelledRequests = new ArrayList<>();

        private final List<String> removedIntercepts = new ArrayList<>();

        @Override
        public String addAuthIntercept()
        {
            this.interceptCalls++;
            this.callOrder.add("addAuthIntercept");
            if (this.throwOnAddIntercept)
            {
                throw new IllegalStateException("BiDi intercept unsupported");
            }
            return "fake-intercept-" + this.interceptCalls;
        }

        @Override
        public void removeIntercept(final String interceptId)
        {
            this.removedIntercepts.add(interceptId);
        }

        @Override
        public void close()
        {
            this.closed = true;
        }

        @Override
        public void onAuthRequired(final BiConsumer<String, String> listener)
        {
            this.listenerRegistrations++;
            this.callOrder.add("onAuthRequired");
            this.listener = listener;
        }

        @Override
        public void continueWithAuth(final String requestId, final UsernameAndPassword credentials)
        {
            if (this.throwOnContinue)
            {
                throw new IllegalStateException("Request already aborted");
            }
            this.submittedAuth.put(requestId, credentials);
        }

        @Override
        public void cancelAuth(final String requestId)
        {
            this.cancelledRequests.add(requestId);
        }

        private void fireAuthRequired(final String requestId, final String url)
        {
            this.listener.accept(requestId, url);
        }
    }
}
