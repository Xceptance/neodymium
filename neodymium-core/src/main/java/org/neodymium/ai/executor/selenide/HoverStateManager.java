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

import com.codeborne.selenide.Condition;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.SelenideElement;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.neodymium.ai.executor.selenide.frame.FrameContextManager;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

/**
 * Tracks active hover triggers per thread, scoped to the current {@link WebDriver},
 * window handle, active iframe path, and page URL, and recovers dropped CSS {@code :hover}
 * states before subsequent click or nested hover interactions.
 * <p>
 * Recovery never issues JavaScript clicks and never bypasses {@link ClickFallbackGuard}:
 * if real browser hovering does not naturally make the target visible, standard visibility
 * validation fails and rejects hidden controls as expected.
 * </p>
 *
 * @author AI-generated: Claude Sonnet 4.5
 * @author Xceptance GmbH 2026
 */
public final class HoverStateManager
{
    private static final int MAX_HOVER_CHAIN_DEPTH = 4;
    private static final int MAX_ANCESTOR_WALK_DEPTH = 4;
    private static final long HOVER_SETTLE_TIMEOUT_MS = 500L;
    private static final long HOVER_SETTLE_POLL_INTERVAL_MS = 50L;

    private static final ThreadLocal<HoverSession> ACTIVE_HOVER = new ThreadLocal<>();

    private static final String FIND_HOVER_ANCESTOR_SCRIPT = """
        var el = arguments[0];
        var maxDepth = arguments[1] || 4;
        if (!el || !el.isConnected) {
            return null;
        }
        function getStyleInfo(node) {
            var style = window.getComputedStyle(node);
            if (!style) {
                return { displayNone: false, visHidden: false, zeroOpacity: false, rendered: false };
            }
            var displayNone = style.display === 'none';
            var visHidden = style.visibility === 'hidden' || style.visibility === 'collapse';
            var opacity = parseFloat(style.opacity);
            var zeroOpacity = !isNaN(opacity) && opacity < 0.01;
            var rect = node.getBoundingClientRect();
            var rendered = !displayNone && !visHidden && !zeroOpacity && rect.width > 0 && rect.height > 0;
            return {
                displayNone: displayNone,
                visHidden: visHidden,
                zeroOpacity: zeroOpacity,
                rendered: rendered
            };
        }
        function hasHoverMenuSemantics(node) {
            if (!node || node.nodeType !== 1) {
                return false;
            }
            if (node.classList) {
                if (node.classList.contains('group')) {
                    return true;
                }
                for (var i = 0; i < node.classList.length; i++) {
                    var cls = node.classList[i];
                    if (cls.indexOf('group/') === 0 || cls.indexOf('group-hover:') === 0 || cls.indexOf('group-focus') === 0) {
                        return true;
                    }
                }
            }
            if (node.hasAttribute('aria-haspopup') || node.hasAttribute('aria-expanded')) {
                return true;
            }
            var role = (node.getAttribute('role') || '').toLowerCase();
            if (role === 'menu' || role === 'menubar' || role === 'menuitem' || role === 'listbox' || role === 'tooltip') {
                return true;
            }
            var widgetRe = /(^|[-_:\\s])(dropdown|submenu|flyout|popover|tooltip|menu|hover)($|[-_:\\s])|(dropdown|submenu|flyout|popover|tooltip)/i;
            var rawClass = node.getAttribute('class') || '';
            var rawId = node.getAttribute('id') || '';
            if (widgetRe.test(rawClass) || widgetRe.test(rawId)) {
                return true;
            }
            if (node.attributes) {
                for (var a = 0; a < node.attributes.length; a++) {
                    var attrName = node.attributes[a].name || '';
                    if (attrName.indexOf('data-') === 0 && widgetRe.test(attrName)) {
                        return true;
                    }
                }
            }
            return false;
        }
        function isPageLandmark(node) {
            if (!node || !node.tagName) {
                return true;
            }
            var tag = node.tagName.toUpperCase();
            return tag === 'BODY' || tag === 'HTML' || tag === 'MAIN' || tag === 'ARTICLE'
                || tag === 'SECTION' || tag === 'FORM' || tag === 'TABLE'
                || tag === 'TBODY' || tag === 'THEAD';
        }
        var selfInfo = getStyleInfo(el);
        var hasDisplayNone = selfInfo.displayNone;
        var hasVisOrOpacity = selfInfo.visHidden || selfInfo.zeroOpacity;
        var sawHoverMarker = hasHoverMenuSemantics(el);
        var skippedHiddenPanels = 0;
        var cur = el.parentElement || (el.getRootNode && el.getRootNode().host) || null;
        for (var depth = 1; depth <= maxDepth && cur && cur.nodeType === 1; depth++) {
            var tag = cur.tagName ? cur.tagName.toUpperCase() : '';
            if (tag === 'BODY' || tag === 'HTML') {
                break;
            }
            var info = getStyleInfo(cur);
            if (info.displayNone) {
                hasDisplayNone = true;
            }
            if (info.visHidden || info.zeroOpacity) {
                hasVisOrOpacity = true;
            }
            if (!info.rendered) {
                skippedHiddenPanels++;
                if (hasHoverMenuSemantics(cur)) {
                    sawHoverMarker = true;
                }
                cur = cur.parentElement || (cur.getRootNode && cur.getRootNode().host) || null;
                continue;
            }
            if (isPageLandmark(cur)) {
                break;
            }
            if (hasHoverMenuSemantics(cur) || sawHoverMarker) {
                return cur;
            }
            if (!hasDisplayNone && hasVisOrOpacity && skippedHiddenPanels >= 1) {
                return cur;
            }
            break;
        }
        return null;
        """;

    private static final String TRANSITION_SETTLING_SCRIPT = """
        var el = arguments[0];
        if (!el || !el.isConnected) {
            return false;
        }
        var cur = el;
        for (var i = 0; i < 5 && cur && cur.nodeType === 1; i++) {
            var style = window.getComputedStyle(cur);
            if (style) {
                var opacity = parseFloat(style.opacity);
                var durationRaw = style.transitionDuration || '0s';
                var maxDur = 0;
                var parts = durationRaw.split(',');
                for (var j = 0; j < parts.length; j++) {
                    var token = parts[j].trim().toLowerCase();
                    var val = parseFloat(token);
                    if (!isNaN(val)) {
                        var ms = token.endsWith('ms') ? val : (val * 1000);
                        if (ms > maxDur) {
                            maxDur = ms;
                        }
                    }
                }
                var hasRunningTransition = false;
                if (typeof cur.getAnimations === 'function') {
                    var anims = cur.getAnimations();
                    for (var k = 0; k < anims.length; k++) {
                        var anim = anims[k];
                        if (anim && anim.playState === 'running' && anim.transitionProperty) {
                            var prop = String(anim.transitionProperty).toLowerCase();
                            if (prop === 'opacity' || prop === 'visibility' || prop === 'transform') {
                                hasRunningTransition = true;
                                break;
                            }
                        }
                    }
                }
                if (!isNaN(opacity) && opacity < 0.95 && (maxDur > 0 || hasRunningTransition)) {
                    return true;
                }
            }
            cur = cur.parentElement || (cur.getRootNode && cur.getRootNode().host) || null;
        }
        return false;
        """;

    private record HoverTarget(
            WebElement elementSnapshot,
            SelenideElement locatorFallback,
            String targetDescription)
    {
    }

    private record HoverSession(
            WeakReference<WebDriver> driverRef,
            String windowHandle,
            String framePath,
            String url,
            List<HoverTarget> chain)
    {
    }

    private HoverStateManager()
    {
    }

    /**
     * Records a successful hover target for the active browser context on the current thread.
     *
     * @param driver            the active WebDriver
     * @param element           the hovered Selenide element
     * @param targetDescription the selector or text used to locate the hovered trigger
     */
    public static void recordHover(
            final WebDriver driver,
            final SelenideElement element,
            final String targetDescription)
    {
        if (driver == null || element == null)
        {
            return;
        }

        final String windowHandle = safeWindowHandle(driver);
        final String framePath = FrameContextManager.getActiveFramePath();
        final String url = safeCurrentUrl(driver);
        final WebElement snapshot = safeToWebElement(element);
        final HoverTarget newTarget = new HoverTarget(snapshot, element, targetDescription);

        final HoverSession existing = ACTIVE_HOVER.get();
        final List<HoverTarget> updatedChain = new ArrayList<>();
        if (existing != null && matchesContext(existing, driver, windowHandle, framePath, url))
        {
            for (final HoverTarget entry : existing.chain())
            {
                final boolean sameSnapshot = snapshot != null && snapshot.equals(entry.elementSnapshot());
                final boolean sameDescription = targetDescription != null
                        && !targetDescription.isBlank()
                        && targetDescription.equals(entry.targetDescription());
                if (!sameSnapshot && !sameDescription)
                {
                    updatedChain.add(entry);
                }
            }
        }
        updatedChain.add(newTarget);
        while (updatedChain.size() > MAX_HOVER_CHAIN_DEPTH)
        {
            updatedChain.remove(0);
        }

        ACTIVE_HOVER.set(new HoverSession(
                new WeakReference<>(driver),
                windowHandle,
                framePath,
                url,
                List.copyOf(updatedChain)));
    }

    /**
     * Clears any tracked hover state on the current thread.
     */
    public static void clear()
    {
        ACTIVE_HOVER.remove();
    }

    /**
     * Returns whether a valid, non-stale hover session is currently tracked for {@code driver}
     * matching its active window handle, frame path, and URL.
     *
     * @param driver the WebDriver to validate against
     * @return {@code true} if an active tracked hover session exists for the current browser context
     */
    public static boolean hasActiveHoverFor(final WebDriver driver)
    {
        return getValidSession(driver) != null;
    }

    static List<String> getActiveTargetDescriptions()
    {
        final HoverSession session = ACTIVE_HOVER.get();
        if (session == null || session.chain().isEmpty())
        {
            return List.of();
        }
        final List<String> descriptions = new ArrayList<>(session.chain().size());
        for (final HoverTarget target : session.chain())
        {
            descriptions.add(target.targetDescription());
        }
        return List.copyOf(descriptions);
    }

    /**
     * Prepares {@code target} for interaction by scrolling it into view when already visible, or
     * re-establishing a CSS hover state (via tracked triggers or a bounded generic upward ancestor
     * walk) and waiting briefly for CSS reveal transitions to settle.
     *
     * @param driver the active WebDriver
     * @param target the target element about to be clicked or hovered
     * @return {@code true} if the target is visible after preparation/recovery, {@code false} otherwise
     */
    public static boolean ensureVisibleForInteraction(final WebDriver driver, final SelenideElement target)
    {
        if (target == null || !safeExists(target))
        {
            return false;
        }

        if (safeIsVisible(target))
        {
            SelenideElementFinder.scrollIntoViewIfNeeded(target);
            if (safeIsVisible(target))
            {
                return true;
            }
        }

        if (ClickFallbackGuard.evaluateHiddenClickFallback(target).allowed())
        {
            return false;
        }

        if (recoverViaTrackedHover(driver, target))
        {
            return true;
        }

        if (recoverViaHoverAncestorWalk(driver, target))
        {
            return true;
        }

        return safeIsVisible(target);
    }

    private static boolean recoverViaTrackedHover(final WebDriver driver, final SelenideElement target)
    {
        final HoverSession session = getValidSession(driver);
        if (session == null)
        {
            return false;
        }

        final List<HoverTarget> chain = session.chain();
        final HoverTarget latest = chain.get(chain.size() - 1);
        final SelenideElement latestTrigger = resolveLiveTrigger(driver, latest);
        if (latestTrigger != null && safeIsVisible(latestTrigger))
        {
            SelenideElementFinder.scrollIntoViewIfNeeded(latestTrigger);
            if (safeHover(latestTrigger) && awaitHoverVisibilitySettle(driver, target, HOVER_SETTLE_TIMEOUT_MS))
            {
                return true;
            }
        }

        if (chain.size() > 1)
        {
            for (int i = 0; i < chain.size(); i++)
            {
                final SelenideElement trigger = resolveLiveTrigger(driver, chain.get(i));
                if (trigger == null || !safeIsVisible(trigger))
                {
                    break;
                }
                SelenideElementFinder.scrollIntoViewIfNeeded(trigger);
                if (!safeHover(trigger))
                {
                    break;
                }
                final SelenideElement nextTarget = (i + 1 < chain.size())
                        ? resolveLiveTrigger(driver, chain.get(i + 1))
                        : target;
                if (nextTarget != null)
                {
                    awaitHoverVisibilitySettle(driver, nextTarget, HOVER_SETTLE_TIMEOUT_MS);
                }
            }
            if (safeIsVisible(target))
            {
                return true;
            }
        }

        return false;
    }

    private static boolean recoverViaHoverAncestorWalk(final WebDriver driver, final SelenideElement target)
    {
        if (!(driver instanceof final JavascriptExecutor js))
        {
            return false;
        }

        final WebElement targetWebElement = safeToWebElement(target);
        if (targetWebElement == null)
        {
            return false;
        }

        try
        {
            final Object result = js.executeScript(FIND_HOVER_ANCESTOR_SCRIPT, targetWebElement, MAX_ANCESTOR_WALK_DEPTH);
            if (result instanceof final WebElement ancestorEl)
            {
                final SelenideElement ancestor = Selenide.$(ancestorEl);
                if (safeIsVisible(ancestor))
                {
                    SelenideElementFinder.scrollIntoViewIfNeeded(ancestor);
                    if (safeHover(ancestor) && awaitHoverVisibilitySettle(driver, target, HOVER_SETTLE_TIMEOUT_MS))
                    {
                        return true;
                    }
                }
            }
        }
        catch (final Exception | AssertionError ignored)
        {
        }

        return false;
    }

    private static boolean awaitHoverVisibilitySettle(
            final WebDriver driver,
            final SelenideElement target,
            final long timeoutMs)
    {
        final long deadlineNanos = System.nanoTime() + (Math.max(0L, timeoutMs) * 1_000_000L);
        while (true)
        {
            if (safeIsVisible(target) && !isTransitionSettling(driver, target))
            {
                return true;
            }

            final long remainingMs = (deadlineNanos - System.nanoTime()) / 1_000_000L;
            if (remainingMs <= 0L)
            {
                break;
            }

            try
            {
                Thread.sleep(Math.min(HOVER_SETTLE_POLL_INTERVAL_MS, remainingMs));
            }
            catch (final InterruptedException e)
            {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return safeIsVisible(target);
    }

    private static boolean isTransitionSettling(final WebDriver driver, final SelenideElement target)
    {
        if (!(driver instanceof final JavascriptExecutor js))
        {
            return false;
        }
        final WebElement targetWebElement = safeToWebElement(target);
        if (targetWebElement == null)
        {
            return false;
        }
        try
        {
            return Boolean.TRUE.equals(js.executeScript(TRANSITION_SETTLING_SCRIPT, targetWebElement));
        }
        catch (final Exception | AssertionError ignored)
        {
            return false;
        }
    }

    private static SelenideElement resolveLiveTrigger(final WebDriver driver, final HoverTarget entry)
    {
        if (entry == null)
        {
            return null;
        }
        final WebElement snapshot = entry.elementSnapshot();
        if (snapshot != null && isConnectedElement(driver, snapshot))
        {
            return Selenide.$(snapshot);
        }
        final SelenideElement fallback = entry.locatorFallback();
        if (fallback != null && safeExists(fallback))
        {
            return fallback;
        }
        return null;
    }

    private static HoverSession getValidSession(final WebDriver driver)
    {
        final HoverSession session = ACTIVE_HOVER.get();
        if (session == null)
        {
            return null;
        }
        if (driver == null || session.chain().isEmpty())
        {
            ACTIVE_HOVER.remove();
            return null;
        }
        final String windowHandle = safeWindowHandle(driver);
        final String framePath = FrameContextManager.getActiveFramePath();
        final String url = safeCurrentUrl(driver);
        if (!matchesContext(session, driver, windowHandle, framePath, url))
        {
            ACTIVE_HOVER.remove();
            return null;
        }
        return session;
    }

    private static boolean matchesContext(
            final HoverSession session,
            final WebDriver driver,
            final String windowHandle,
            final String framePath,
            final String url)
    {
        return session.driverRef().get() == driver
                && Objects.equals(session.windowHandle(), windowHandle)
                && Objects.equals(session.framePath(), framePath)
                && Objects.equals(session.url(), url);
    }

    private static boolean isConnectedElement(final WebDriver driver, final WebElement element)
    {
        if (element == null)
        {
            return false;
        }
        try
        {
            if (driver instanceof final JavascriptExecutor js)
            {
                return Boolean.TRUE.equals(js.executeScript("return !!(arguments[0] && arguments[0].isConnected);", element));
            }
            element.getTagName();
            return true;
        }
        catch (final Exception | AssertionError ignored)
        {
            return false;
        }
    }

    private static boolean safeExists(final SelenideElement element)
    {
        if (element == null)
        {
            return false;
        }
        try
        {
            return element.exists();
        }
        catch (final Exception | AssertionError ignored)
        {
            return false;
        }
    }

    private static boolean safeIsVisible(final SelenideElement element)
    {
        if (element == null)
        {
            return false;
        }
        try
        {
            return element.is(Condition.visible);
        }
        catch (final Exception | AssertionError ignored)
        {
            return false;
        }
    }

    private static boolean safeHover(final SelenideElement element)
    {
        if (element == null)
        {
            return false;
        }
        try
        {
            element.hover();
            return true;
        }
        catch (final Exception | AssertionError ignored)
        {
            return false;
        }
    }

    private static WebElement safeToWebElement(final SelenideElement element)
    {
        if (element == null)
        {
            return null;
        }
        try
        {
            return element.toWebElement();
        }
        catch (final Exception | AssertionError ignored)
        {
            return null;
        }
    }

    private static String safeWindowHandle(final WebDriver driver)
    {
        if (driver == null)
        {
            return null;
        }
        try
        {
            return driver.getWindowHandle();
        }
        catch (final Exception ignored)
        {
            return null;
        }
    }

    private static String safeCurrentUrl(final WebDriver driver)
    {
        if (driver == null)
        {
            return null;
        }
        try
        {
            return driver.getCurrentUrl();
        }
        catch (final Exception ignored)
        {
            return null;
        }
    }
}
