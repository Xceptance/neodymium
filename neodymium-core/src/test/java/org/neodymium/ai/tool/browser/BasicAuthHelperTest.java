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
                "protected.example.com",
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

        // 1. Matching host (case-insensitive) -> continueWithAuth
        network.fireAuthRequired("req-1", "https://PROTECTED.example.com/dashboard");
        Assertions.assertEquals("alice", network.submittedAuth.get("req-1").username());
        Assertions.assertEquals("pass1", network.submittedAuth.get("req-1").password());

        // 2. Repeated challenge on same requestId (invalid credentials loop) -> cancelAuth
        network.fireAuthRequired("req-1", "https://protected.example.com/dashboard");
        Assertions.assertTrue(network.cancelledRequests.contains("req-1"));

        // 3. Third-party host -> continueWithAuthNoCredentials (never leaks credentials)
        network.fireAuthRequired("req-2", "https://cdn.thirdparty.org/script.js");
        Assertions.assertTrue(network.noCredentialRequests.contains("req-2"));
        Assertions.assertFalse(network.submittedAuth.containsKey("req-2"));

        // 4. Credential rotation updates in place without re-registering listener
        BasicAuthHelper.registerForDriver(
                driver,
                "protected.example.com",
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

        final BasicAuthHelper.AuthTransport transport = BasicAuthHelper.registerForDriver(
                rawRemote,
                "staging.example.com",
                "alice",
                "pass1",
                d ->
                {
                    augmenterCalls.incrementAndGet();
                    return augmented;
                },
                d -> null);

        Assertions.assertEquals(BasicAuthHelper.AuthTransport.CDP, transport);
        Assertions.assertEquals(1, cdpRegisterCalls.get());
        Assertions.assertEquals(1, augmenterCalls.get());

        final Predicate<URI> predicate = predRef.get();
        final Supplier<Credentials> supplier = suppRef.get();

        // Matching host (case-insensitive)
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

        // Repeated challenges on exact same URI stop after MAX_CDP_ATTEMPTS_PER_URI
        Assertions.assertTrue(predicate.test(URI.create("https://STAGING.EXAMPLE.COM/home")));
        Assertions.assertFalse(predicate.test(URI.create("https://STAGING.EXAMPLE.COM/home")));

        // Credential rotation replaces credentials in place, resets counter, and skips re-registering/re-augmenting
        BasicAuthHelper.registerForDriver(
                rawRemote,
                "staging.example.com",
                "bob",
                "pass2",
                d ->
                {
                    augmenterCalls.incrementAndGet();
                    return augmented;
                },
                d -> null);
        Assertions.assertEquals(1, cdpRegisterCalls.get());
        Assertions.assertEquals(1, augmenterCalls.get(), "Already-registered CDP driver must not be re-augmented");

        Assertions.assertTrue(predicate.test(URI.create("https://STAGING.EXAMPLE.COM/home")));
        final UsernameAndPassword rotated = (UsernameAndPassword) supplier.get();
        Assertions.assertEquals("bob", rotated.username());
        Assertions.assertEquals("pass2", rotated.password());
    }

    @Test
    public void testRegisterFailsFastOnUnsupportedDriverWithoutEchoingCredentials()
    {
        final WebDriver unsupported = createPlainDriverProxy();
        final String secret = "UNSUPPORTED_DRIVER_SECRET_123";

        final IllegalStateException ex = Assertions.assertThrows(IllegalStateException.class,
                () -> BasicAuthHelper.registerForDriver(
                        unsupported,
                        "example.com",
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

        private final List<String> callOrder = new ArrayList<>();

        private BiConsumer<String, String> listener;

        private final Map<String, UsernameAndPassword> submittedAuth = new LinkedHashMap<>();

        private final List<String> noCredentialRequests = new ArrayList<>();

        private final List<String> cancelledRequests = new ArrayList<>();

        @Override
        public void addAuthIntercept()
        {
            this.interceptCalls++;
            this.callOrder.add("addAuthIntercept");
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
        public void continueWithAuthNoCredentials(final String requestId)
        {
            this.noCredentialRequests.add(requestId);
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
