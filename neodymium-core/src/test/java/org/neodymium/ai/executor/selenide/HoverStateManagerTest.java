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
package org.neodymium.ai.executor.selenide;

import com.codeborne.selenide.SelenideElement;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.executor.selenide.frame.FrameContextManager;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

/**
 * Unit tests for {@link HoverStateManager} session tracking, context invalidation,
 * deduplication, chain bounding, and thread isolation.
 *
 * @author AI-generated: Claude Sonnet 4.5
 * @author Xceptance GmbH 2026
 */
public class HoverStateManagerTest
{
    @AfterEach
    public void tearDown()
    {
        HoverStateManager.clear();
        FrameContextManager.resetActiveFramePath();
    }

    @Test
    public void testRecordHoverAndDriverValidation()
    {
        final AtomicReference<String> handle = new AtomicReference<>("win-1");
        final AtomicReference<String> url = new AtomicReference<>("https://example.test/shop");
        final WebDriver driver1 = createStubDriver(handle, url);
        final WebDriver driver2 = createStubDriver(handle, url);
        final SelenideElement trigger = createStubSelenideElement(createStubWebElement());

        Assertions.assertFalse(HoverStateManager.hasActiveHoverFor(driver1));
        Assertions.assertFalse(HoverStateManager.hasActiveHoverFor(null));

        HoverStateManager.recordHover(driver1, trigger, "#menu-trigger");
        Assertions.assertTrue(HoverStateManager.hasActiveHoverFor(driver1));

        // Checking another driver rejects and invalidates the mismatched session
        Assertions.assertFalse(HoverStateManager.hasActiveHoverFor(driver2));
        Assertions.assertFalse(HoverStateManager.hasActiveHoverFor(driver1));
    }

    @Test
    public void testClearRemovesActiveHoverState()
    {
        final WebDriver driver = createStubDriver(new AtomicReference<>("win-1"), new AtomicReference<>("https://example.test/"));
        final SelenideElement trigger = createStubSelenideElement(createStubWebElement());

        HoverStateManager.recordHover(driver, trigger, "#btn");
        Assertions.assertTrue(HoverStateManager.hasActiveHoverFor(driver));

        HoverStateManager.clear();
        Assertions.assertFalse(HoverStateManager.hasActiveHoverFor(driver));
        Assertions.assertTrue(HoverStateManager.getActiveTargetDescriptions().isEmpty());
    }

    @Test
    public void testUrlWindowAndFrameChangesInvalidateHoverSession()
    {
        final AtomicReference<String> handle = new AtomicReference<>("win-1");
        final AtomicReference<String> url = new AtomicReference<>("https://example.test/products");
        final WebDriver driver = createStubDriver(handle, url);
        final SelenideElement trigger = createStubSelenideElement(createStubWebElement());

        // 1. URL change invalidates
        HoverStateManager.recordHover(driver, trigger, "#nav-item");
        Assertions.assertTrue(HoverStateManager.hasActiveHoverFor(driver));
        url.set("https://example.test/cart");
        Assertions.assertFalse(HoverStateManager.hasActiveHoverFor(driver));

        // 2. Window handle change invalidates
        HoverStateManager.recordHover(driver, trigger, "#nav-item");
        Assertions.assertTrue(HoverStateManager.hasActiveHoverFor(driver));
        handle.set("win-2");
        Assertions.assertFalse(HoverStateManager.hasActiveHoverFor(driver));

        // 3. Active iframe path change invalidates
        FrameContextManager.setActiveFramePath("#outer-frame");
        HoverStateManager.recordHover(driver, trigger, "#iframe-menu");
        Assertions.assertTrue(HoverStateManager.hasActiveHoverFor(driver));
        FrameContextManager.setActiveFramePath("#outer-frame >>> #inner-frame");
        Assertions.assertFalse(HoverStateManager.hasActiveHoverFor(driver));
    }

    @Test
    public void testDeduplicationAndBoundedChainCap()
    {
        final WebDriver driver = createStubDriver(new AtomicReference<>("win-1"), new AtomicReference<>("https://example.test/"));
        final WebElement sharedSnapshot = createStubWebElement();
        final SelenideElement trigger1 = createStubSelenideElement(createStubWebElement());
        final SelenideElement trigger2 = createStubSelenideElement(sharedSnapshot);
        final SelenideElement trigger2Updated = createStubSelenideElement(sharedSnapshot);
        final SelenideElement trigger3 = createStubSelenideElement(createStubWebElement());
        final SelenideElement trigger4 = createStubSelenideElement(createStubWebElement());
        final SelenideElement trigger5 = createStubSelenideElement(createStubWebElement());

        HoverStateManager.recordHover(driver, trigger1, "#m1");
        HoverStateManager.recordHover(driver, trigger2, "#m2");
        HoverStateManager.recordHover(driver, trigger3, "#m3");
        // Duplicate by same WebElement snapshot moves to tail without growing chain
        HoverStateManager.recordHover(driver, trigger2Updated, "#m2-alias");
        // Duplicate by same target description moves to tail without growing chain
        HoverStateManager.recordHover(driver, createStubSelenideElement(createStubWebElement()), "#m1");
        Assertions.assertEquals(List.of("#m3", "#m2-alias", "#m1"), HoverStateManager.getActiveTargetDescriptions());

        // Adding 4th and 5th distinct triggers enforces MAX_HOVER_CHAIN_DEPTH = 4
        HoverStateManager.recordHover(driver, trigger4, "#m4");
        HoverStateManager.recordHover(driver, trigger5, "#m5");
        Assertions.assertEquals(List.of("#m2-alias", "#m1", "#m4", "#m5"), HoverStateManager.getActiveTargetDescriptions());
    }

    @Test
    public void testThreadIsolation() throws Exception
    {
        final WebDriver driver = createStubDriver(new AtomicReference<>("win-1"), new AtomicReference<>("https://example.test/"));
        final SelenideElement trigger = createStubSelenideElement(createStubWebElement());

        final CountDownLatch recorded = new CountDownLatch(1);
        final AtomicBoolean activeOnWorker = new AtomicBoolean(false);
        final Thread worker = new Thread(() ->
        {
            try
            {
                HoverStateManager.recordHover(driver, trigger, "#worker-trigger");
                activeOnWorker.set(HoverStateManager.hasActiveHoverFor(driver));
            }
            finally
            {
                HoverStateManager.clear();
                recorded.countDown();
            }
        });
        worker.start();
        Assertions.assertTrue(recorded.await(5, TimeUnit.SECONDS));
        worker.join(5000);

        Assertions.assertTrue(activeOnWorker.get());
        Assertions.assertFalse(HoverStateManager.hasActiveHoverFor(driver));
    }

    @Test
    public void testNullAndMissingInputsAreSafe()
    {
        final WebDriver driver = createStubDriver(new AtomicReference<>("win-1"), new AtomicReference<>("https://example.test/"));
        final SelenideElement trigger = createStubSelenideElement(createStubWebElement());

        Assertions.assertDoesNotThrow(() -> HoverStateManager.recordHover(null, trigger, "#a"));
        Assertions.assertDoesNotThrow(() -> HoverStateManager.recordHover(driver, null, "#a"));
        Assertions.assertFalse(HoverStateManager.hasActiveHoverFor(driver));
        Assertions.assertFalse(HoverStateManager.ensureVisibleForInteraction(null, null));
        Assertions.assertFalse(HoverStateManager.ensureVisibleForInteraction(driver, null));
    }

    private static WebDriver createStubDriver(final AtomicReference<String> handleRef, final AtomicReference<String> urlRef)
    {
        return (WebDriver) Proxy.newProxyInstance(
                WebDriver.class.getClassLoader(),
                new Class<?>[] { WebDriver.class },
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("getWindowHandle".equals(name))
                    {
                        return handleRef.get();
                    }
                    if ("getCurrentUrl".equals(name))
                    {
                        return urlRef.get();
                    }
                    if ("equals".equals(name) && args != null && args.length == 1)
                    {
                        return proxy == args[0];
                    }
                    if ("hashCode".equals(name))
                    {
                        return System.identityHashCode(proxy);
                    }
                    if ("toString".equals(name))
                    {
                        return "StubWebDriver";
                    }
                    return null;
                });
    }

    private static WebElement createStubWebElement()
    {
        return (WebElement) Proxy.newProxyInstance(
                WebElement.class.getClassLoader(),
                new Class<?>[] { WebElement.class },
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("getTagName".equals(name))
                    {
                        return "div";
                    }
                    if ("equals".equals(name) && args != null && args.length == 1)
                    {
                        return proxy == args[0];
                    }
                    if ("hashCode".equals(name))
                    {
                        return System.identityHashCode(proxy);
                    }
                    if ("toString".equals(name))
                    {
                        return "StubWebElement";
                    }
                    return null;
                });
    }

    private static SelenideElement createStubSelenideElement(final WebElement snapshot)
    {
        return (SelenideElement) Proxy.newProxyInstance(
                SelenideElement.class.getClassLoader(),
                new Class<?>[] { SelenideElement.class },
                (proxy, method, args) ->
                {
                    final String name = method.getName();
                    if ("toWebElement".equals(name) || "getWrappedElement".equals(name))
                    {
                        return snapshot;
                    }
                    if ("exists".equals(name) || "isDisplayed".equals(name))
                    {
                        return Boolean.TRUE;
                    }
                    if ("equals".equals(name) && args != null && args.length == 1)
                    {
                        return proxy == args[0];
                    }
                    if ("hashCode".equals(name))
                    {
                        return System.identityHashCode(proxy);
                    }
                    if ("toString".equals(name))
                    {
                        return "StubSelenideElement";
                    }
                    return null;
                });
    }
}
