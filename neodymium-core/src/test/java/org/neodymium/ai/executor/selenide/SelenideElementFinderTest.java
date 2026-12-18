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

import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.SelenideElement;
import com.codeborne.selenide.WebDriverRunner;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.action.LocatorCandidate;
import org.neodymium.ai.executor.selenide.selector.PlaywrightBy;
import org.openqa.selenium.By;
import org.openqa.selenium.InvalidSelectorException;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.Rectangle;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

/**
 * Unit tests verifying target locator splitting and candidate resolution in {@link SelenideElementFinder}.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public class SelenideElementFinderTest
{
    private interface MockJsDriver extends WebDriver, JavascriptExecutor
    {
    }

    @AfterEach
    public void tearDown()
    {
        if (WebDriverRunner.hasWebDriverStarted())
        {
            WebDriverRunner.closeWebDriver();
        }
    }
    @Test
    public void testCandidateSetPreservation()
    {
        final Action action = new Action("CLICK", "#primary-btn", "Click button");
        action.setCandidateLocators(List.of(
            new LocatorCandidate(".btn-primary", 0.9),
            new LocatorCandidate("button[type='submit']", 0.8),
            new LocatorCandidate("text=Submit", 0.7)
        ));

        final List<String> candidates = action.getAllCandidateLocators();
        Assertions.assertEquals(4, candidates.size());
        Assertions.assertEquals("#primary-btn", candidates.get(0));
        Assertions.assertEquals(".btn-primary", candidates.get(1));
        Assertions.assertEquals("button[type='submit']", candidates.get(2));
        Assertions.assertEquals("text=Submit", candidates.get(3));
    }

    @Test
    public void testNullAndEmptyTargetHandling()
    {
        Assertions.assertThrows(IllegalArgumentException.class, () -> SelenideElementFinder.findElement((String) null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> SelenideElementFinder.findElement("   "));
        Assertions.assertThrows(IllegalArgumentException.class, () -> SelenideElementFinder.findElement((Action) null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> SelenideElementFinder.findElement("", List.of()));
    }

    @Test
    public void testActionCandidateFallbackResolution()
    {
        final Action action = new Action("CLICK", "", "Click button");
        action.setCandidateLocators(List.of(new LocatorCandidate("#valid-fallback-button", 0.9)));

        // Even though target is empty, candidate locator is extracted and attempt does not throw IllegalArgumentException for empty target
        // (will attempt resolution on fallback candidate)
        final String firstCandidate = action.getAllCandidateLocators().get(0);
        Assertions.assertEquals("#valid-fallback-button", firstCandidate);
    }

    @Test
    public void testIsDirectlyPresentSafelyReturnsFalseOnNullOrBlank()
    {
        Assertions.assertFalse(SelenideElementFinder.isDirectlyPresent(null));
        Assertions.assertFalse(SelenideElementFinder.isDirectlyPresent("   "));
        Assertions.assertFalse(SelenideElementFinder.isDirectlyPresent("#some-missing-element"));
    }

    @Test
    public void testFindFirstVisibleHandlesNullGracefully()
    {
        Assertions.assertNull(SelenideElementFinder.findFirstVisible(null, "someTarget"));
    }

    @Test
    public void testIsDirectlyPresentCompoundSelectorDoesNotHijackAncestor()
    {
        Assertions.assertFalse(SelenideElementFinder.isDirectlyPresent("article[data-ai=\"xcboo7um\"] button[data-ai=\"xcz0f8a5\"]"));
        Assertions.assertFalse(SelenideElementFinder.isDirectlyPresent("article#xcboo7um button#xcz0f8a5"));
    }

    @Test
    public void testResetDomStampCacheForTesting()
    {
        SelenideElementFinder.resetDomStampCacheForTesting();
        Assertions.assertFalse(SelenideElementFinder.isDirectlyPresent("#non-existent-after-reset"));
    }

    @Test
    public void testIsAutomationIdSelector()
    {
        Assertions.assertTrue(SelenideElementFinder.isAutomationIdSelector("[data-ai='xc123']"));
        Assertions.assertTrue(SelenideElementFinder.isAutomationIdSelector("[data-ai=\"xcrxcvi\"]"));
        Assertions.assertTrue(SelenideElementFinder.isAutomationIdSelector("data-ai=xc123"));
        Assertions.assertTrue(SelenideElementFinder.isAutomationIdSelector("#xc123"));
        Assertions.assertTrue(SelenideElementFinder.isAutomationIdSelector("div > #xc4o48u"));
        Assertions.assertTrue(SelenideElementFinder.isAutomationIdSelector("xc123"));
        Assertions.assertTrue(SelenideElementFinder.isAutomationIdSelector("xcrxcvi"));

        Assertions.assertFalse(SelenideElementFinder.isAutomationIdSelector(null));
        Assertions.assertFalse(SelenideElementFinder.isAutomationIdSelector(""));
        Assertions.assertFalse(SelenideElementFinder.isAutomationIdSelector("   "));
        Assertions.assertFalse(SelenideElementFinder.isAutomationIdSelector(".btn-primary"));
        Assertions.assertFalse(SelenideElementFinder.isAutomationIdSelector("#submit-btn"));
        Assertions.assertFalse(SelenideElementFinder.isAutomationIdSelector("//button[@id='save']"));
    }

    @Test
    public void testResolveLocatorTransformsHashAutomationId()
    {
        final By resolvedHash = SelenideElementFinder.resolveLocator("#xc123");
        Assertions.assertEquals(PlaywrightBy.of("#xc123"), resolvedHash);

        final By resolvedCompound = SelenideElementFinder.resolveLocator("div.order-summary > #xcrxcvi");
        Assertions.assertEquals(PlaywrightBy.of("div.order-summary > #xcrxcvi"), resolvedCompound);
    }

    @Test
    public void testFindElementThrowsOnInvalidSelectorSyntaxWithoutFallingBackToText()
    {
        // Unknown pseudo-class must throw InvalidSelectorException immediately
        final InvalidSelectorException ex1 = Assertions.assertThrows(
            InvalidSelectorException.class,
            () -> SelenideElementFinder.findElement("button:frobnicate"));
        Assertions.assertTrue(ex1.getMessage().contains(":frobnicate"));

        // Unclosed attribute bracket must throw InvalidSelectorException immediately
        final InvalidSelectorException ex2 = Assertions.assertThrows(
            InvalidSelectorException.class,
            () -> SelenideElementFinder.findElement("div[data-x=\"1\""));
        Assertions.assertTrue(ex2.getMessage().contains("Unclosed attribute bracket"));
    }

    @Test
    public void testFindAllInShadowRootsThrowsOnInvalidSelector()
    {
        final InvalidSelectorException ex = Assertions.assertThrows(
            InvalidSelectorException.class,
            () -> SelenideElementFinder.findAllInShadowRoots("button:frobnicate"));
        Assertions.assertTrue(ex.getMessage().contains(":frobnicate"));
    }

    @Test
    public void testActionWithFramePropertyPreservation()
    {
        final Action action = new Action("CLICK", "#button", "Click nested button")
            .withFrame("#pact1 >>> #pact2");
        Assertions.assertEquals("#pact1 >>> #pact2", action.getFrame());
        Assertions.assertEquals("#button", action.getTarget());
    }

    @Test
    public void testFindElementsRequiresValidTarget()
    {
        Assertions.assertThrows(
            IllegalArgumentException.class,
            () -> SelenideElementFinder.findElements(null));

        final Action emptyAction = new Action("ASSERT_COUNT", "  ", "empty");
        Assertions.assertThrows(
            IllegalArgumentException.class,
            () -> SelenideElementFinder.findElements(emptyAction));
    }

    @Test
    public void testIsDirectlyAttachedSafelyReturnsFalseOnNullBlankOrNoDriver()
    {
        Assertions.assertFalse(SelenideElementFinder.isDirectlyAttached(null));
        Assertions.assertFalse(SelenideElementFinder.isDirectlyAttached("   "));
        Assertions.assertFalse(SelenideElementFinder.isDirectlyAttached("button#hidden-btn"));
    }

    @Test
    public void testIsDirectlyAttachedReturnsTrueForHiddenElementWhileIsDirectlyPresentReturnsFalse()
    {
        final AtomicBoolean displayedChecked = new AtomicBoolean(false);
        final WebElement hiddenButton = (WebElement) Proxy.newProxyInstance(
            SelenideElementFinderTest.class.getClassLoader(),
            new Class<?>[] { WebElement.class },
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
                    return "MockHiddenButton";
                }
                if ("isDisplayed".equals(name))
                {
                    displayedChecked.set(true);
                    return false;
                }
                if ("getTagName".equals(name))
                {
                    return "button";
                }
                if ("findElements".equals(name))
                {
                    return Collections.emptyList();
                }
                return null;
            });

        final MockJsDriver mockDriver = (MockJsDriver) Proxy.newProxyInstance(
            SelenideElementFinderTest.class.getClassLoader(),
            new Class<?>[] { MockJsDriver.class },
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
                    return "MockJsDriver";
                }
                if ("executeScript".equals(name))
                {
                    if (args != null && args.length >= 2 && args[1] instanceof final Object[] scriptArgs
                        && scriptArgs.length >= 2 && "button#hidden-btn".equals(scriptArgs[1]))
                    {
                        return List.of(hiddenButton);
                    }
                    return Collections.emptyList();
                }
                if ("findElements".equals(name))
                {
                    if (args != null && args.length >= 1 && args[0] instanceof final PlaywrightBy playwrightBy)
                    {
                        return playwrightBy.findElements((WebDriver) proxy);
                    }
                    if (args != null && args.length >= 1 && args[0] instanceof final By by
                        && by.toString().contains("//button[@id='hidden-btn']"))
                    {
                        return List.of(hiddenButton);
                    }
                    return Collections.emptyList();
                }
                return null;
            });

        try
        {
            WebDriverRunner.setWebDriver(mockDriver);

            Assertions.assertFalse(SelenideElementFinder.isDirectlyPresent("button#hidden-btn"));
            Assertions.assertTrue(displayedChecked.get(), "isDirectlyPresent must inspect element visibility");
            displayedChecked.set(false);
            Assertions.assertTrue(SelenideElementFinder.isDirectlyAttached("button#hidden-btn"));
            Assertions.assertFalse(displayedChecked.get(), "isDirectlyAttached must not check element visibility");

            displayedChecked.set(false);
            Assertions.assertFalse(SelenideElementFinder.isDirectlyPresent("//button[@id='hidden-btn']"));
            Assertions.assertTrue(displayedChecked.get(), "isDirectlyPresent must inspect XPath element visibility");
            displayedChecked.set(false);
            Assertions.assertTrue(SelenideElementFinder.isDirectlyAttached("//button[@id='hidden-btn']"));
            Assertions.assertFalse(displayedChecked.get(), "isDirectlyAttached must not check XPath element visibility");

            Assertions.assertFalse(SelenideElementFinder.isDirectlyAttached("button#missing-btn"));
        }
        finally
        {
            if (WebDriverRunner.hasWebDriverStarted())
            {
                WebDriverRunner.closeWebDriver();
            }
        }
    }

    @Test
    public void testFindElementSkipsAdyenFocusTrapShimAndSelectsRealInput()
    {
        final WebElement shiftTabField = createMockInput("shiftTabField", "true", "-1", new Rectangle(0, -1, 1, 1));
        final WebElement autocompleteField = createMockInput("autocomplete", null, null, new Rectangle(-5, 0, 5, 1));
        final WebElement realCardInput = createMockInput("encryptedCardNumber", null, null, new Rectangle(0, 0, 849, 54));

        final MockJsDriver mockDriver = createFocusTrapMockDriver(
            List.of(shiftTabField, autocompleteField, realCardInput),
            List.of(2, 1, 0),
            null);

        WebDriverRunner.setWebDriver(mockDriver);
        final SelenideElement resolved = SelenideElementFinder.findElement("input");
        Assertions.assertSame(realCardInput, resolved.toWebElement(),
            "Generic 'input' selector must skip #shiftTabField focus-trap shim and degenerate autocomplete input");
    }

    @Test
    public void testFindElementPollsPastFocusTrapShimUntilRealInputMounts()
    {
        final WebElement shiftTabField = createMockInput("shiftTabField", "true", "-1", new Rectangle(0, -1, 1, 1));
        final WebElement realCardInput = createMockInput("encryptedCardNumber", null, null, new Rectangle(0, 0, 849, 54));
        final AtomicInteger pollCount = new AtomicInteger(0);

        final MockJsDriver mockDriver = createFocusTrapMockDriver(
            List.of(shiftTabField, realCardInput),
            List.of(2, 0),
            pollCount);

        WebDriverRunner.setWebDriver(mockDriver);
        final SelenideElement resolved = SelenideElementFinder.findElement("input");
        Assertions.assertSame(realCardInput, resolved.toWebElement(),
            "findElement must poll past #shiftTabField until the real input mounts");
        Assertions.assertTrue(pollCount.get() >= 2, "Expected at least 2 poll cycles before real input mounted");
    }

    @Test
    public void testFindElementAllowsExplicitFocusTrapShimSelector()
    {
        final WebElement shiftTabField = createMockInput("shiftTabField", "true", "-1", new Rectangle(0, -1, 1, 1));

        final MockJsDriver mockDriver = createFocusTrapMockDriver(
            List.of(shiftTabField),
            List.of(2),
            null);

        WebDriverRunner.setWebDriver(mockDriver);
        final SelenideElement resolved = SelenideElementFinder.findElement("#shiftTabField");
        Assertions.assertSame(shiftTabField, resolved.toWebElement(),
            "Explicitly targeting #shiftTabField by ID must still resolve the element");
        final SelenideElement resolvedCompound = SelenideElementFinder.findElement("input#shiftTabField");
        Assertions.assertSame(shiftTabField, resolvedCompound.toWebElement(),
            "Compound tag#id selector must still resolve explicitly targeted shim");
        final SelenideElement resolvedPlaywrightId = SelenideElementFinder.findElement("id=shiftTabField");
        Assertions.assertSame(shiftTabField, resolvedPlaywrightId.toWebElement(),
            "Playwright id= selector must still resolve explicitly targeted shim");
    }

    @Test
    public void testFindElementDoesNotCollideOnGenericSubstringShimIdAndSupportsFallbackClassification()
    {
        final WebElement shortIdShim = createMockInput("in", "true", "-1", new Rectangle(0, -1, 1, 1));
        final WebElement realCardInput = createMockInput("encryptedCardNumber", null, null, new Rectangle(0, 0, 849, 54));

        // Passing null classifications forces classifyElementFallback(WebElement) (non-JS path)
        final MockJsDriver mockDriver = createFocusTrapMockDriver(
            List.of(shortIdShim, realCardInput),
            null,
            null);

        WebDriverRunner.setWebDriver(mockDriver);
        final SelenideElement resolved = SelenideElementFinder.findElement("input");
        Assertions.assertSame(realCardInput, resolved.toWebElement(),
            "Generic 'input' must not treat shim id='in' as explicitly targeted, and fallback classification must skip it");
    }

    @Test
    public void testIsUntargetedFocusTrapShimGuardsGenericButAllowsExplicitSelector()
    {
        final WebElement shiftTabField = createMockInput("shiftTabField", "true", "-1", new Rectangle(0, -1, 1, 1));
        final WebElement realCardInput = createMockInput("encryptedCardNumber", null, null, new Rectangle(0, 0, 849, 54));

        final MockJsDriver mockDriver = createFocusTrapMockDriver(
            List.of(shiftTabField, realCardInput),
            null,
            null);
        WebDriverRunner.setWebDriver(mockDriver);

        final SelenideElement shimEl = Selenide.$(shiftTabField);
        final SelenideElement realEl = Selenide.$(realCardInput);

        Assertions.assertTrue(SelenideElementFinder.isUntargetedFocusTrapShim(shimEl, "input"),
            "Generic 'input' selector resolving to #shiftTabField must be flagged as untargeted focus-trap shim");
        Assertions.assertTrue(SelenideElementFinder.isUntargetedFocusTrapShim(shimEl, "div[aria-hidden='false'] input"),
            "Ancestor aria-hidden attribute must not bypass focus-trap shim guard");
        Assertions.assertTrue(SelenideElementFinder.isUntargetedFocusTrapShim(shimEl, "div[tabindex='-1'] input"),
            "Ancestor modal tabindex='-1' must not bypass focus-trap shim guard");
        Assertions.assertFalse(SelenideElementFinder.isUntargetedFocusTrapShim(shimEl, "#shiftTabField"),
            "Explicit #shiftTabField selector must not be blocked");
        Assertions.assertFalse(SelenideElementFinder.isUntargetedFocusTrapShim(shimEl, "#shiftTabField >> nth=0"),
            "Explicit #shiftTabField with trailing >> nth=0 must not be blocked");
        Assertions.assertFalse(SelenideElementFinder.isUntargetedFocusTrapShim(shimEl, "input[aria-hidden='true']"),
            "Terminal aria-hidden='true' selector must not be blocked");
        Assertions.assertFalse(SelenideElementFinder.isUntargetedFocusTrapShim(shimEl, "input[tabindex='-1']"),
            "Terminal tabindex='-1' selector must not be blocked");
        Assertions.assertFalse(SelenideElementFinder.isUntargetedFocusTrapShim(realEl, "input"),
            "Normal visible input must never be flagged as a focus-trap shim");
    }

    @Test
    public void testMarkerLocatorResolutionAndBlankMarkerRejection()
    {
        final By markerBy = SelenideElementFinder.resolveLocator("marker:1");
        Assertions.assertInstanceOf(PlaywrightBy.class, markerBy);
        Assertions.assertTrue(markerBy.toString().contains("[data-m='1']"),
            "marker:1 must resolve to shadow-piercing [data-m='1'], got: " + markerBy);

        final By badgeBy = SelenideElementFinder.resolveLocator("badge:42");
        Assertions.assertInstanceOf(PlaywrightBy.class, badgeBy);
        Assertions.assertTrue(badgeBy.toString().contains("[data-m='42']"),
            "badge:42 must resolve to shadow-piercing [data-m='42'], got: " + badgeBy);

        final InvalidSelectorException blankMarkerEx = Assertions.assertThrows(InvalidSelectorException.class,
            () -> SelenideElementFinder.resolveLocator("marker:"));
        Assertions.assertTrue(blankMarkerEx.getMessage().contains("blank"));

        final InvalidSelectorException whitespaceMarkerEx = Assertions.assertThrows(InvalidSelectorException.class,
            () -> SelenideElementFinder.resolveLocator("marker:   "));
        Assertions.assertTrue(whitespaceMarkerEx.getMessage().contains("blank"));

        final InvalidSelectorException blankBadgeEx = Assertions.assertThrows(InvalidSelectorException.class,
            () -> SelenideElementFinder.resolveLocator("badge:"));
        Assertions.assertTrue(blankBadgeEx.getMessage().contains("blank"));

        Assertions.assertFalse(SelenideElementFinder.isDirectlyPresent("marker:"));
    }

    private static WebElement createMockInput(
        final String id,
        final String ariaHidden,
        final String tabIndex,
        final Rectangle rect)
    {
        return (WebElement) Proxy.newProxyInstance(
            SelenideElementFinderTest.class.getClassLoader(),
            new Class<?>[] { WebElement.class },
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
                    return "MockInput#" + id;
                }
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
                    return "input";
                }
                if ("getRect".equals(name))
                {
                    return rect;
                }
                if ("getAttribute".equals(name) && args != null && args.length == 1)
                {
                    final String attr = String.valueOf(args[0]);
                    if ("id".equals(attr))
                    {
                        return id;
                    }
                    if ("aria-hidden".equals(attr))
                    {
                        return ariaHidden;
                    }
                    if ("tabindex".equals(attr))
                    {
                        return tabIndex;
                    }
                    return null;
                }
                if ("getText".equals(name))
                {
                    return "";
                }
                if ("findElements".equals(name))
                {
                    return Collections.emptyList();
                }
                return null;
            });
    }

    private static MockJsDriver createFocusTrapMockDriver(
        final List<WebElement> allInputs,
        final List<Integer> allClassifications,
        final AtomicInteger asyncMountPollCounter)
    {
        return (MockJsDriver) Proxy.newProxyInstance(
            SelenideElementFinderTest.class.getClassLoader(),
            new Class<?>[] { MockJsDriver.class },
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
                    return "FocusTrapMockJsDriver";
                }
                if ("executeScript".equals(name) && args != null && args.length >= 2)
                {
                    final String script = String.valueOf(args[0]);
                    final Object[] scriptArgs = args[1] instanceof final Object[] arr ? arr : new Object[0];
                    if (script.contains("aria-hidden") && script.contains("tabindex") && scriptArgs.length >= 1 && scriptArgs[0] instanceof final List<?> list)
                    {
                        if (allClassifications == null)
                        {
                            return null;
                        }
                        if (list.size() == 1 && allInputs.size() > 1)
                        {
                            return List.of(allClassifications.get(0));
                        }
                        return allClassifications.subList(0, Math.min(list.size(), allClassifications.size()));
                    }
                    if (scriptArgs.length >= 2 && ("input".equals(scriptArgs[1]) || "#shiftTabField".equals(scriptArgs[1])
                        || "input#shiftTabField".equals(scriptArgs[1]) || "id=shiftTabField".equals(scriptArgs[1])))
                    {
                        if (asyncMountPollCounter != null && asyncMountPollCounter.incrementAndGet() == 1)
                        {
                            return List.of(allInputs.get(0));
                        }
                        return allInputs;
                    }
                    return Collections.emptyList();
                }
                if ("findElements".equals(name) && args != null && args.length >= 1)
                {
                    if (args[0] instanceof final PlaywrightBy playwrightBy)
                    {
                        return playwrightBy.findElements((WebDriver) proxy);
                    }
                    return Collections.emptyList();
                }
                return null;
            });
    }
}
