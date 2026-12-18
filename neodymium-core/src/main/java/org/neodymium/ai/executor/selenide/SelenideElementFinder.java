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
import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.ElementsCollection;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.SelenideElement;
import com.codeborne.selenide.WebDriverRunner;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.action.LocatorCandidate;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.executor.selenide.frame.FrameContextManager;
import org.neodymium.ai.model.ContextLevel;
import org.neodymium.ai.model.DomFeatureVector;
import org.neodymium.ai.util.SelectorSyntaxChecker;
import org.openqa.selenium.By;
import org.openqa.selenium.InvalidSelectorException;
import org.openqa.selenium.Rectangle;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Shared utility for finding {@link SelenideElement} instances using a multi-tiered sequence of resolution strategies.
 * <p>
 * Evaluates target strings and candidate fallbacks using syntactic pre-classification and the following prioritized strategy order:
 * </p>
 * <ol>
 *   <li><b>Neodymium Automation ID (data-ai / xc_...):</b> Direct lookup, followed by dynamic DOM attribute stamping via {@link PageAnalyzer} if absent (essential for offline replay healing).</li>
 *   <li><b>Playwright Pseudo-Selector Translation:</b> Direct translation of {@code text=...}, {@code :has-text(...)}) into XPath.</li>
 *   <li><b>CSS Selector:</b> Standard CSS resolution via {@link LocatorResolver}.</li>
 *   <li><b>XPath Expression:</b> Direct evaluation for explicitly forced or path-structured locators.</li>
 *   <li><b>Link Text Matching:</b> Exact match via {@link By#linkText(String)}.</li>
 *   <li><b>Text Content &amp; ARIA Searching:</b> XPath text normalization and ARIA attribute substring matching for plain text queries.</li>
 *   <li><b>Shadow DOM Fallback:</b> Automatic deep shadow-root traversal and compound selector piercing across open shadow boundaries when light DOM yields no match.</li>
 * </ol>
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public final class SelenideElementFinder
{
    private static final Logger LOG = LoggerFactory.getLogger(SelenideElementFinder.class);
    private static final long RETRY_INTERVAL_MS = 100L;
    private static final long DOM_STAMP_THROTTLE_MS = 1200L;
    private static final Pattern BARE_AUTOMATION_ID_PATTERN = Pattern.compile("^xc[a-zA-Z0-9_\\-]+$");
    private static final Pattern DATA_AI_AUTOMATION_ID_PATTERN = Pattern.compile("data-ai\\s*=\\s*['\"]?(xc[a-zA-Z0-9_\\-]+)['\"]?");
    private static final Pattern HASH_AUTOMATION_ID_PREFIX_PATTERN = Pattern.compile("#xc([a-zA-Z0-9_\\-]+)");
    private static volatile long lastGlobalDomStampTime = 0L;
    private static volatile String lastStampedUrl = "";

    public static void resetDomStampCacheForTesting()
    {
        lastGlobalDomStampTime = 0L;
        lastStampedUrl = "";
    }

    /**
     * Private constructor to prevent instantiation of this static utility class.
     */
    private SelenideElementFinder()
    {
    }

    /**
     * Resolves and returns a {@link SelenideElement} based on the given target locator or text.
     * Continuously attempts strategies until the configured Selenide timeout expires.
     *
     * @param target the target locator or text content (may be prefixed with {@code xpath=} or {@code css=})
     * @return the resolved {@link SelenideElement}
     * @throws IllegalArgumentException if {@code target} is null or blank
     */
    public static SelenideElement findElement(final String target)
    {
        return findElement(target, List.of());
    }

    /**
     * Resolves and returns a {@link SelenideElement} based on an {@link Action}, trying the primary target
     * and any alternative candidate locators attached to the action in confidence order.
     *
     * @param action the action containing primary target and candidate locators
     * @return the resolved {@link SelenideElement}
     * @throws IllegalArgumentException if {@code action} is null or has an empty target
     */
    public static SelenideElement findElement(final Action action)
    {
        if (action == null)
        {
            throw new IllegalArgumentException("Action cannot be null");
        }

        // A compound target ("#a >>> #btn") is merged with an explicit frame so neither information source is lost
        final FrameContextManager.FrameTarget compound = FrameContextManager.splitFrameTarget(action.getTarget());
        if (compound.frame() != null)
        {
            return findElement(action
                .withFrame(FrameContextManager.combine(action.getFrame(), compound.frame()))
                .withTarget(compound.target()));
        }

        if (action.getFrame() != null && !action.getFrame().isBlank()
            && !FrameContextManager.isDefaultContent(action.getFrame())
            && WebDriverRunner.hasWebDriverStarted())
        {
            // The enclosing FrameScope (executor / tool wrapper) restores the previous context
            FrameContextManager.ensureEntered(WebDriverRunner.getWebDriver(), action.getFrame());
        }

        final String target = action.getTarget();
        final String val = action.getValue();
        final String type = action.getType() != null ? action.getType().toUpperCase() : "";

        // When a target locator and a text value are both provided for element targeting actions (e.g. CLICK, SELECT),
        // query elements matching target filtered by the expected text value first
        if (target != null && !target.isBlank() && val != null && !val.isBlank())
        {
            final boolean isTargetingAction = "CLICK".equals(type) || "SELECT".equals(type) || "HOVER".equals(type)
                || "DOUBLE_CLICK".equals(type) || "CONTEXT_CLICK".equals(type) || "CHECK".equals(type);
            if (isTargetingAction)
            {
                try
                {
                    final ElementsCollection matched = Selenide.$$(LocatorResolver.resolveLocator(target))
                        .filterBy(Condition.text(val));
                    final SelenideElement visible = findFirstVisible(matched, target);
                    if (visible != null)
                    {
                        return visible;
                    }
                }
                catch (final InvalidSelectorException e)
                {
                    throw e;
                }
                catch (final AssertionError | Exception ignored)
                {
                }
            }
        }

        final List<String> fallbacks = new ArrayList<>();
        if (action.getCandidateLocators() != null)
        {
            for (final LocatorCandidate candidate : action.getCandidateLocators())
            {
                if (candidate != null && candidate.getLocator() != null && !candidate.getLocator().isBlank())
                {
                    final FrameContextManager.FrameTarget candSplit = FrameContextManager.splitFrameTarget(candidate.getLocator());
                    fallbacks.add(candSplit.target());
                }
            }
        }
        final DomFeatureVector vector = action.getDomFeatureVector();
        return findElement(action.getTarget(), fallbacks, vector);
    }

    /**
     * Resolves and returns an {@link ElementsCollection} matching the action's target locator.
     *
     * @param action the action containing target locator
     * @return the resolved ElementsCollection
     * @throws IllegalArgumentException if action or target is null or blank
     */
    public static ElementsCollection findElements(final Action action)
    {
        if (action == null || action.getTarget() == null || action.getTarget().isBlank())
        {
            throw new IllegalArgumentException("Action and target cannot be null or blank");
        }

        // A compound target ("#a >>> #item") is merged with an explicit frame
        final FrameContextManager.FrameTarget compound = FrameContextManager.splitFrameTarget(action.getTarget());
        if (compound.frame() != null)
        {
            return findElements(action
                .withFrame(FrameContextManager.combine(action.getFrame(), compound.frame()))
                .withTarget(compound.target()));
        }

        if (action.getFrame() != null && !action.getFrame().isBlank()
            && !FrameContextManager.isDefaultContent(action.getFrame())
            && WebDriverRunner.hasWebDriverStarted())
        {
            FrameContextManager.ensureEntered(WebDriverRunner.getWebDriver(), action.getFrame());
        }

        if (isAutomationIdSelector(action.getTarget()))
        {
            ensureAutomationIdsStampedIfNeeded(action.getTarget());
        }
        final ElementsCollection collection = Selenide.$$(resolveLocator(action.getTarget()));
        if (collection.isEmpty())
        {
            final ElementsCollection shadowCollection = findAllInShadowRoots(action.getTarget());
            if (!shadowCollection.isEmpty())
            {
                return shadowCollection;
            }
        }
        return collection;
    }

    /**
     * Resolves and returns a {@link SelenideElement} based on the given target locator and fallback candidates.
     * Continuously attempts strategies until the configured Selenide timeout expires.
     *
     * @param target             the primary target locator or text content
     * @param fallbackCandidates optional fallback candidate locators attempted in order
     * @return the resolved {@link SelenideElement}
     * @throws IllegalArgumentException if {@code target} is null or blank
     */
    public static SelenideElement findElement(final String target, final List<String> fallbackCandidates)
    {
        return findElement(target, fallbackCandidates, null);
    }

    /**
     * Resolves and returns a {@link SelenideElement} based on target locator, fallback candidates,
     * and optional DOM feature vector proximity scoring.
     *
     * @param target             the primary target locator or text content
     * @param fallbackCandidates optional fallback candidate locators attempted in order
     * @param recordedVector     optional recorded feature vector for proximity fallback
     * @return the resolved {@link SelenideElement}
     * @throws IllegalArgumentException if {@code target} is null or blank
     */
    public static SelenideElement findElement(
        final String target,
        final List<String> fallbackCandidates,
        final DomFeatureVector recordedVector)
    {
        if (target == null || target.isBlank())
        {
            throw new IllegalArgumentException("Target cannot be empty");
        }

        final FrameContextManager.FrameTarget compoundTarget = FrameContextManager.splitFrameTarget(target);
        if (compoundTarget.frame() != null)
        {
            if (WebDriverRunner.hasWebDriverStarted())
            {
                FrameContextManager.ensureEntered(WebDriverRunner.getWebDriver(), compoundTarget.frame());
            }
            final List<String> cleanFallbacks = new ArrayList<>();
            if (fallbackCandidates != null)
            {
                for (final String fb : fallbackCandidates)
                {
                    if (fb != null)
                    {
                        cleanFallbacks.add(FrameContextManager.splitFrameTarget(fb).target());
                    }
                }
            }
            return findElement(compoundTarget.target(), cleanFallbacks, recordedVector);
        }

        final List<String> allCandidates = new ArrayList<>();
        final Set<String> candidateSet = new LinkedHashSet<>();
        candidateSet.add(target);
        if (fallbackCandidates != null)
        {
            candidateSet.addAll(fallbackCandidates);
        }

        allCandidates.addAll(candidateSet);
        final long start = System.currentTimeMillis();
        final long timeoutMs = Configuration.timeout;

        while (true)
        {
            for (final String candidate : allCandidates)
            {
                final SelenideElement found = findDirect(candidate);
                if (found != null)
                {
                    return found;
                }
            }

            // Feature proximity matching fallback when recorded vector is available
            if (recordedVector != null)
            {
                try
                {
                    LOG.trace("   🧬 Attempting DomFeatureVector proximity match for target '{}': {}", target, recordedVector.toSummaryString());
                    final WebElement matchedWebElement = new PageAnalyzer().findLiveElementByFeatureVector(
                        WebDriverRunner.getWebDriver(),
                        recordedVector,
                        0.65);
                    if (matchedWebElement != null)
                    {
                        LOG.trace("   ✅ Proximity match found live element for target '{}'", target);
                        return Selenide.$(matchedWebElement);
                    }
                }
                catch (final AssertionError | Exception ignored)
                {
                }
            }

            // Shadow DOM fallback: When light DOM lookups fail for all candidates, search across all open shadow roots
            for (final String candidate : allCandidates)
            {
                final SelenideElement foundInShadow = findInShadowRoots(candidate);
                if (foundInShadow != null)
                {
                    return foundInShadow;
                }
            }

            if (System.currentTimeMillis() - start >= timeoutMs)
            {
                // Opt-in last resort, only after the full timeout: search child iframes (see AiConfiguration)
                final SelenideElement inChildFrame = findInChildFrames(allCandidates);
                if (inChildFrame != null)
                {
                    return inChildFrame;
                }
                break;
            }

            try
            {
                Thread.sleep(RETRY_INTERVAL_MS);
            }
            catch (final InterruptedException e)
            {
                Thread.currentThread().interrupt();
                break;
            }
        }

        // Final Fallback: Default Selenide behavior to throw appropriate Selenide ElementNotFound exception
        final String firstCandidate = allCandidates.get(0);
        if (firstCandidate.startsWith("/") || firstCandidate.startsWith("("))
        {
            return Selenide.$x(firstCandidate);
        }
        return Selenide.$(resolveLocator(firstCandidate));
    }

    /**
     * Checks whether the given target locator is directly present and visible on the active page
     * without blocking or waiting for timeouts.
     *
     * @param target the target locator (CSS, XPath, Playwright pseudo, etc.)
     * @return true if the element is currently attached and visible in the DOM
     */
    public static boolean isDirectlyPresent(final String target)
    {
        return isDirectlyAvailable(target, true);
    }

    /**
     * Checks whether the given target locator is currently attached in the DOM regardless of visibility,
     * without blocking or waiting for timeouts.
     *
     * @param target the target locator (CSS, XPath, Playwright pseudo, etc.)
     * @return true if at least one matching element is currently attached in the DOM
     */
    public static boolean isDirectlyAttached(final String target)
    {
        return isDirectlyAvailable(target, false);
    }

    private static boolean isDirectlyAvailable(final String target, final boolean requireVisible)
    {
        if (target == null || target.isBlank() || !WebDriverRunner.hasWebDriverStarted())
        {
            return false;
        }
        try
        {
            return findDirect(target, requireVisible) != null;
        }
        catch (final AssertionError | Exception ignored)
        {
            return false;
        }
    }

    private static SelenideElement findDirect(final String rawCandidate)
    {
        return findDirect(rawCandidate, true);
    }

    private static SelenideElement findDirect(final String rawCandidate, final boolean requireVisible)
    {
        if (rawCandidate == null || rawCandidate.isBlank())
        {
            return null;
        }

        final String clean = rawCandidate.trim();
        final String lowerClean = clean.toLowerCase(Locale.ROOT);
        if (lowerClean.startsWith("marker:") || lowerClean.startsWith("badge:"))
        {
            final int colonIdx = clean.indexOf(':');
            final String markerNum = clean.substring(colonIdx + 1).trim();
            if (!markerNum.isBlank())
            {
                try
                {
                    final ElementsCollection markedEls = Selenide.$$(By.cssSelector("[data-m='" + markerNum + "']"));
                    final SelenideElement matchedMarked = selectDirectMatch(markedEls, clean, requireVisible);
                    if (matchedMarked != null)
                    {
                        return matchedMarked;
                    }
                    if (!markedEls.isEmpty())
                    {
                        return markedEls.first();
                    }
                }
                catch (final AssertionError | Exception ignored)
                {
                }
            }
        }

        if (isAutomationIdSelector(clean))
        {
            final SelenideElement el = tryResolveAutomationId(clean, requireVisible);
            if (el != null)
            {
                return el;
            }
        }

        try
        {
            final ElementsCollection els = Selenide.$$(LocatorResolver.resolveLocator(clean));
            final SelenideElement matched = selectDirectMatch(els, clean, requireVisible);
            if (matched != null)
            {
                return matched;
            }
            if (requireVisible)
            {
                for (final SelenideElement el : els)
                {
                    try
                    {
                        if ("select".equalsIgnoreCase(el.getTagName()))
                        {
                            return el;
                        }
                    }
                    catch (final AssertionError | Exception ignored)
                    {
                    }
                }
            }
        }
        catch (final InvalidSelectorException e)
        {
            throw e;
        }
        catch (final AssertionError | Exception ignored)
        {
        }

        if (!SelectorSyntaxChecker.isXpathExpression(clean))
        {
            try
            {
                final ElementsCollection els = Selenide.$$(By.linkText(clean));
                final SelenideElement matched = selectDirectMatch(els, clean, requireVisible);
                if (matched != null)
                {
                    return matched;
                }
            }
            catch (final AssertionError | Exception ignored)
            {
            }
        }

        if (!SelectorSyntaxChecker.isCssSelector(clean) && !SelectorSyntaxChecker.isXpathExpression(clean) && !clean.contains("<") && !clean.contains(">"))
        {
            try
            {
                final String escaped = LocatorResolver.escapeXpath(clean);
                final String xpath = String.format(
                    "//*[not(ancestor-or-self::*[@id='neo-ai-hud']) and (contains(normalize-space(text()), %s) or contains(@value, %s) or contains(@aria-label, %s))]",
                    escaped, escaped, escaped
                );
                final ElementsCollection els = Selenide.$$x(xpath);
                final SelenideElement matched = selectDirectMatch(els, clean, requireVisible);
                if (matched != null)
                {
                    return matched;
                }
            }
            catch (final AssertionError | Exception ignored)
            {
            }
        }

        if (clean.matches("^[a-zA-Z0-9_-]+$"))
        {
            try
            {
                final ElementsCollection els = Selenide.$$(By.tagName(clean));
                final SelenideElement matched = selectDirectMatch(els, clean, requireVisible);
                if (matched != null)
                {
                    return matched;
                }
            }
            catch (final AssertionError | Exception ignored)
            {
            }
        }

        return null;
    }

    private static SelenideElement selectDirectMatch(
        final ElementsCollection els,
        final String originalTarget,
        final boolean requireVisible)
    {
        if (els == null)
        {
            return null;
        }
        if (requireVisible)
        {
            return findFirstVisible(els, originalTarget);
        }
        return !els.isEmpty() ? els.first() : null;
    }

    private static SelenideElement tryResolveAutomationId(final String clean, final boolean requireVisible)
    {
        final StringBuilder rewritten = new StringBuilder(clean.length());
        String neoId = scanHashAutomationIds(clean, rewritten);
        if (neoId == null)
        {
            if (BARE_AUTOMATION_ID_PATTERN.matcher(clean).matches())
            {
                neoId = clean;
            }
            else
            {
                final Matcher dataAiMatcher = DATA_AI_AUTOMATION_ID_PATTERN.matcher(clean);
                if (dataAiMatcher.find())
                {
                    neoId = dataAiMatcher.group(1);
                }
            }
        }
        if (neoId == null)
        {
            return null;
        }
        try
        {
            final String transformedCss = rewritten.toString();
            ElementsCollection els = Selenide.$$(By.cssSelector(transformedCss));
            SelenideElement matched = selectDirectMatch(els, clean, requireVisible);
            if (matched != null)
            {
                return matched;
            }

            ensureAutomationIdsStampedIfNeeded(clean);
            els = Selenide.$$(By.cssSelector(transformedCss));
            matched = selectDirectMatch(els, clean, requireVisible);
            if (matched != null)
            {
                return matched;
            }

            final boolean isSimple = !clean.contains(" ") && !clean.contains(">") && !clean.contains("+") && !clean.contains("~") && !clean.contains(",");
            if (isSimple)
            {
                els = Selenide.$$(By.cssSelector("[data-ai='" + neoId + "']"));
                matched = selectDirectMatch(els, clean, requireVisible);
                if (matched != null)
                {
                    return matched;
                }
            }

            if (!els.isEmpty())
            {
                return els.first();
            }
        }
        catch (final AssertionError | Exception ignored)
        {
        }
        return null;
    }

    /**
     * Scans {@code selector} for unescaped, unquoted, outside-bracket {@code #xc...} automation IDs,
     * skipping escaped CSS identifiers (such as {@code #xc1\:foo}) where the matched prefix is followed
     * immediately by {@code '\'}. Optionally rewrites matched automation IDs to {@code [data-ai='...']}.
     *
     * @param selector raw selector string
     * @param rewrittenOut optional buffer receiving the rewritten selector (may be {@code null})
     * @return the first matched automation ID (without leading {@code '#'}), or {@code null} if none
     */
    private static String scanHashAutomationIds(final String selector, final StringBuilder rewrittenOut)
    {
        if (selector == null || selector.indexOf('#') == -1)
        {
            if (rewrittenOut != null && selector != null)
            {
                rewrittenOut.append(selector);
            }
            return null;
        }

        final int len = selector.length();
        char inQuote = 0;
        int bracketDepth = 0;
        String firstAutomationId = null;

        int i = 0;
        while (i < len)
        {
            final char ch = selector.charAt(i);
            if (ch == '\\' && i + 1 < len)
            {
                if (rewrittenOut != null)
                {
                    rewrittenOut.append(ch).append(selector.charAt(i + 1));
                }
                i += 2;
                continue;
            }
            if (inQuote != 0)
            {
                if (rewrittenOut != null)
                {
                    rewrittenOut.append(ch);
                }
                if (ch == inQuote)
                {
                    inQuote = 0;
                }
                i++;
                continue;
            }
            if (ch == '"' || ch == '\'')
            {
                inQuote = ch;
                if (rewrittenOut != null)
                {
                    rewrittenOut.append(ch);
                }
                i++;
                continue;
            }
            if (ch == '[')
            {
                bracketDepth++;
                if (rewrittenOut != null)
                {
                    rewrittenOut.append(ch);
                }
                i++;
                continue;
            }
            if (ch == ']')
            {
                if (bracketDepth > 0)
                {
                    bracketDepth--;
                }
                if (rewrittenOut != null)
                {
                    rewrittenOut.append(ch);
                }
                i++;
                continue;
            }
            if (bracketDepth == 0 && ch == '#')
            {
                final Matcher m = HASH_AUTOMATION_ID_PREFIX_PATTERN.matcher(selector);
                m.region(i, len);
                if (m.lookingAt())
                {
                    final int matchEnd = m.end();
                    if (matchEnd >= len || selector.charAt(matchEnd) != '\\')
                    {
                        final String autoId = "xc" + m.group(1);
                        if (firstAutomationId == null)
                        {
                            firstAutomationId = autoId;
                        }
                        if (rewrittenOut != null)
                        {
                            rewrittenOut.append("[data-ai='").append(autoId).append("']");
                        }
                        i = matchEnd;
                        continue;
                    }
                }
            }
            if (rewrittenOut != null)
            {
                rewrittenOut.append(ch);
            }
            i++;
        }

        return firstAutomationId;
    }

    /**
     * Determines whether the given selector targets a Neodymium automation ID (data-ai or xc... signature).
     *
     * @param target the target selector string
     * @return true if target contains or references an automation ID
     */
    public static boolean isAutomationIdSelector(final String target)
    {
        if (target == null || target.isBlank())
        {
            return false;
        }
        final String clean = target.trim();
        return clean.contains("data-ai=")
                || BARE_AUTOMATION_ID_PATTERN.matcher(clean).matches()
                || scanHashAutomationIds(clean, null) != null;
    }

    /**
     * Dynamically triggers DOM attribute stamping via {@link PageAnalyzer} if the target selector
     * references an automation ID and the active page has not been stamped yet or the URL changed.
     *
     * @param target the target locator to inspect
     */
    public static void ensureAutomationIdsStampedIfNeeded(final String target)
    {
        if (target == null || target.isBlank() || !WebDriverRunner.hasWebDriverStarted())
        {
            return;
        }

        final String clean = target.trim();
        if (isAutomationIdSelector(clean))
        {
            final WebDriver driver = WebDriverRunner.getWebDriver();
            if (driver != null)
            {
                try
                {
                    final long now = System.currentTimeMillis();
                    final String currentUrl = driver.getCurrentUrl();
                    final boolean urlChanged = currentUrl != null && !currentUrl.equals(lastStampedUrl);
                    final boolean neverStamped = !Selenide.$("[data-ai]").exists();
                    if (urlChanged || neverStamped || (now - lastGlobalDomStampTime >= DOM_STAMP_THROTTLE_MS))
                    {
                        lastGlobalDomStampTime = now;
                        lastStampedUrl = currentUrl != null ? currentUrl : "";
                        new PageAnalyzer(driver).captureSimplifiedDom(ContextLevel.STANDARD);
                    }
                }
                catch (final AssertionError | Exception ignored)
                {
                }
            }
        }
    }

    private static final int VISIBILITY_NORMAL = 0;
    private static final int VISIBILITY_DEGENERATE = 1;
    private static final int VISIBILITY_FOCUS_TRAP_SHIM = 2;

    private static final Pattern TRAILING_CHAIN_FILTER_PATTERN = Pattern.compile(
        "(?i)(?:\\s*>>\\s*(?:nth\\s*=\\s*-?\\d+|visible\\s*=\\s*(?:true|false)))+\\s*$");
    private static final Pattern EXPLICIT_ARIA_HIDDEN_TRUE_PATTERN = Pattern.compile(
        "(?i)aria-hidden\\s*=\\s*['\"]?true['\"]?");
    private static final Pattern EXPLICIT_NEGATIVE_TABINDEX_PATTERN = Pattern.compile(
        "(?i)tabindex\\s*=\\s*['\"]?-\\d+['\"]?");

    private static final String CLASSIFY_ELEMENTS_VISIBILITY_SCRIPT =
        "var els = arguments[0];"
        + "if (!els) return [];"
        + "var collapsedClipRe = /^rect\\(\\s*[01](?:px)?[\\s,]+[01](?:px)?[\\s,]+[01](?:px)?[\\s,]+[01](?:px)?\\s*\\)$/i;"
        + "var out = [];"
        + "for (var i = 0; i < els.length; i++) {"
        + "  var el = els[i];"
        + "  if (!el) { out.push(0); continue; }"
        + "  var ariaHiddenAttr = el.getAttribute ? el.getAttribute('aria-hidden') : null;"
        + "  var ariaHidden = !!(ariaHiddenAttr && ariaHiddenAttr.trim().toLowerCase() === 'true');"
        + "  var tabIndexAttr = el.getAttribute ? el.getAttribute('tabindex') : null;"
        + "  var isNegTabIndex = tabIndexAttr !== null && !isNaN(parseInt(tabIndexAttr, 10)) && parseInt(tabIndexAttr, 10) < 0;"
        + "  var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;"
        + "  var isTiny = !rect || rect.width <= 1 || rect.height <= 1;"
        + "  var style = window.getComputedStyle ? window.getComputedStyle(el) : null;"
        + "  var isOpacityZero = !!(style && style.opacity === '0');"
        + "  var isClipped = !!(style && ((style.clip && collapsedClipRe.test(style.clip.trim()))"
        + "      || (style.clipPath && style.clipPath.indexOf('inset(50%') !== -1)));"
        + "  if (ariaHidden && isNegTabIndex && isTiny) {"
        + "    out.push(2);"
        + "  } else if (ariaHidden || isTiny || isOpacityZero || isClipped) {"
        + "    out.push(1);"
        + "  } else {"
        + "    out.push(0);"
        + "  }"
        + "}"
        + "return out;";

    public static SelenideElement findFirstVisible(final ElementsCollection els, final String originalTarget)
    {
        if (els == null)
        {
            return null;
        }

        try
        {
            final ElementsCollection visibleEls = els.filter(Condition.visible);
            final String cleanTarget = originalTarget != null ? originalTarget.trim() : "";
            final boolean targetIsRoot = "body".equalsIgnoreCase(cleanTarget) || "html".equalsIgnoreCase(cleanTarget);
            final ElementsCollection candidates = targetIsRoot
                    ? visibleEls
                    : visibleEls.filter(Condition.not(Condition.match("root container", el -> {
                        final String tag = el.getTagName();
                        return "html".equalsIgnoreCase(tag) || "body".equalsIgnoreCase(tag) || "head".equalsIgnoreCase(tag);
                    })));

            final ElementsCollection snapshot = candidates.snapshot();
            if (snapshot.isEmpty())
            {
                return null;
            }

            final List<SelenideElement> preferred = filterOutFocusTrapShimsAndDeprioritizeDegenerate(snapshot, cleanTarget);
            if (preferred.isEmpty())
            {
                return null;
            }

            // Preserve Selenide's locator-backed stale-element auto-retry for the common single-match case
            if (snapshot.size() == 1 && preferred.size() == 1)
            {
                final SelenideElement locatorBacked = candidates.first();
                return locatorBacked.is(Condition.visible) ? locatorBacked : null;
            }

            if (preferred.size() == 1)
            {
                final SelenideElement single = preferred.get(0);
                return single.is(Condition.visible) ? single : null;
            }

            if (!cleanTarget.isBlank())
            {
                for (final SelenideElement candidate : preferred)
                {
                    try
                    {
                        if (candidate.is(Condition.or("target match",
                                Condition.exactText(cleanTarget),
                                Condition.value(cleanTarget),
                                Condition.attribute("aria-label", cleanTarget)))
                            && candidate.is(Condition.visible))
                        {
                            return candidate;
                        }
                    }
                    catch (final Exception | AssertionError ignored)
                    {
                    }
                }
            }

            for (final SelenideElement candidate : preferred)
            {
                try
                {
                    if (candidate.is(Condition.focused) && candidate.is(Condition.visible))
                    {
                        return candidate;
                    }
                }
                catch (final Exception | AssertionError ignored)
                {
                }
            }

            for (final SelenideElement candidate : preferred)
            {
                try
                {
                    if (candidate.is(Condition.visible))
                    {
                        return candidate;
                    }
                }
                catch (final Exception | AssertionError ignored)
                {
                }
            }
            return null;
        }
        catch (final AssertionError | Exception ignored)
        {
            return null;
        }
    }

    /**
     * Filters out non-interactive focus-trap shims (such as Adyen's 1x1 px {@code #shiftTabField} with
     * {@code aria-hidden="true"} and {@code tabindex="-1"}) unless explicitly targeted by selector, and
     * deprioritizes visually degenerate elements (tiny, {@code opacity: 0}, collapsed-clip, or
     * {@code aria-hidden="true"}) whenever at least one normal visible candidate matches.
     *
     * @param snapshot    snapshotted visible candidate elements
     * @param cleanTarget trimmed original target selector
     * @return prioritized list of candidate elements (may be empty if only an untargeted focus-trap shim matched)
     */
    private static List<SelenideElement> filterOutFocusTrapShimsAndDeprioritizeDegenerate(
        final ElementsCollection snapshot,
        final String cleanTarget)
    {
        final List<SelenideElement> selenideList = new ArrayList<>();
        final List<WebElement> webElements = new ArrayList<>();
        for (final SelenideElement el : snapshot)
        {
            try
            {
                webElements.add(el.toWebElement());
                selenideList.add(el);
            }
            catch (final AssertionError | Exception ignored)
            {
            }
        }
        if (selenideList.isEmpty())
        {
            return List.of();
        }

        final int[] classifications = classifyElementsVisibility(webElements);
        final List<SelenideElement> normal = new ArrayList<>();
        final List<SelenideElement> degenerate = new ArrayList<>();
        final List<SelenideElement> explicitlyTargetedShims = new ArrayList<>();

        for (int i = 0; i < selenideList.size(); i++)
        {
            final SelenideElement selEl = selenideList.get(i);
            final WebElement webEl = webElements.get(i);
            final int cls = i < classifications.length ? classifications[i] : VISIBILITY_NORMAL;
            if (cls == VISIBILITY_NORMAL)
            {
                normal.add(selEl);
            }
            else if (cls == VISIBILITY_DEGENERATE)
            {
                degenerate.add(selEl);
            }
            else if (isExplicitlyTargeted(cleanTarget, webEl))
            {
                explicitlyTargetedShims.add(selEl);
            }
            else
            {
                LOG.debug("Skipping non-interactive focus-trap shim element for selector '{}'", cleanTarget);
            }
        }

        if (!normal.isEmpty())
        {
            return normal;
        }
        if (!degenerate.isEmpty())
        {
            return degenerate;
        }
        return explicitlyTargetedShims;
    }

    private static int[] classifyElementsVisibility(final List<WebElement> elements)
    {
        final int[] result = new int[elements.size()];
        try
        {
            final Object raw = Selenide.executeJavaScript(CLASSIFY_ELEMENTS_VISIBILITY_SCRIPT, elements);
            if (raw instanceof final List<?> list && list.size() == elements.size())
            {
                for (int i = 0; i < list.size(); i++)
                {
                    if (list.get(i) instanceof final Number n)
                    {
                        result[i] = n.intValue();
                    }
                }
                return result;
            }
        }
        catch (final Exception | AssertionError ignored)
        {
            LOG.trace("JS visibility classification failed; falling back to WebElement attributes: {}", ignored.getMessage());
        }

        // Fallback when JavaScript classification is unavailable (e.g. unit-test mock drivers)
        for (int i = 0; i < elements.size(); i++)
        {
            result[i] = classifyElementFallback(elements.get(i));
        }
        return result;
    }

    private static int classifyElementFallback(final WebElement el)
    {
        try
        {
            final boolean ariaHidden = "true".equalsIgnoreCase(el.getAttribute("aria-hidden"));
            final String tabIndexStr = el.getAttribute("tabindex");
            boolean negTabIndex = false;
            if (tabIndexStr != null && !tabIndexStr.isBlank())
            {
                try
                {
                    negTabIndex = Integer.parseInt(tabIndexStr.trim()) < 0;
                }
                catch (final NumberFormatException ignored)
                {
                }
            }
            boolean isTiny = false;
            try
            {
                final Rectangle rect = el.getRect();
                if (rect != null)
                {
                    isTiny = rect.getWidth() <= 1 || rect.getHeight() <= 1;
                }
            }
            catch (final Exception | AssertionError ignored)
            {
            }
            if (ariaHidden && negTabIndex && isTiny)
            {
                return VISIBILITY_FOCUS_TRAP_SHIM;
            }
            if (ariaHidden || isTiny)
            {
                return VISIBILITY_DEGENERATE;
            }
        }
        catch (final Exception | AssertionError ignored)
        {
        }
        return VISIBILITY_NORMAL;
    }

    /**
     * Checks whether the given element is a non-interactive focus-trap shim (e.g. Adyen's 1x1 px
     * {@code #shiftTabField} with {@code aria-hidden="true"} and {@code tabindex="-1"}) that was not
     * explicitly targeted by {@code selector}. Used by input tools to guard against timeout fallbacks
     * silently typing into a skipped shim.
     *
     * @param el       the resolved Selenide element
     * @param selector the selector string used to locate {@code el} (may be null)
     * @return {@code true} if {@code el} is an untargeted focus-trap shim
     */
    public static boolean isUntargetedFocusTrapShim(final SelenideElement el, final String selector)
    {
        if (el == null)
        {
            return false;
        }
        final WebElement webEl;
        try
        {
            webEl = el.toWebElement();
        }
        catch (final Exception | AssertionError ignored)
        {
            return false;
        }
        if (webEl == null)
        {
            return false;
        }
        final int[] classifications = classifyElementsVisibility(List.of(webEl));
        if (classifications.length == 0 || classifications[0] != VISIBILITY_FOCUS_TRAP_SHIM)
        {
            return false;
        }
        final String cleanTarget = selector != null ? selector.trim() : "";
        return !isExplicitlyTargeted(cleanTarget, webEl);
    }

    private static boolean isExplicitlyTargeted(final String cleanTarget, final WebElement el)
    {
        if (cleanTarget == null || cleanTarget.isBlank() || el == null)
        {
            return false;
        }
        final String terminal = extractTerminalSelectorSegment(cleanTarget);
        if (EXPLICIT_ARIA_HIDDEN_TRUE_PATTERN.matcher(terminal).find()
            || EXPLICIT_NEGATIVE_TABINDEX_PATTERN.matcher(terminal).find())
        {
            return true;
        }
        try
        {
            final String id = el.getAttribute("id");
            if (id != null && !id.isBlank())
            {
                final String quotedId = Pattern.quote(id);
                if (Pattern.compile("#" + quotedId + "(?:$|[^A-Za-z0-9_-])").matcher(terminal).find()
                    || Pattern.compile("(?:^|[\\s>])id=" + quotedId + "(?:$|[\\s>])").matcher(terminal).find()
                    || terminal.contains("[id='" + id + "']")
                    || terminal.contains("[id=\"" + id + "\"]")
                    || terminal.contains("@id='" + id + "'")
                    || terminal.contains("@id=\"" + id + "\""))
                {
                    return true;
                }
            }
        }
        catch (final Exception | AssertionError ignored)
        {
        }
        return false;
    }

    private static String extractTerminalSelectorSegment(final String selector)
    {
        final String stripped = TRAILING_CHAIN_FILTER_PATTERN.matcher(selector.trim()).replaceFirst("").trim();
        boolean inSingle = false;
        boolean inDouble = false;
        int bracketDepth = 0;
        int parenDepth = 0;
        int lastSplit = -1;

        for (int i = 0; i < stripped.length(); i++)
        {
            final char c = stripped.charAt(i);
            if (c == '\'' && !inDouble)
            {
                inSingle = !inSingle;
            }
            else if (c == '"' && !inSingle)
            {
                inDouble = !inDouble;
            }
            else if (!inSingle && !inDouble)
            {
                if (c == '[')
                {
                    bracketDepth++;
                }
                else if (c == ']')
                {
                    bracketDepth = Math.max(0, bracketDepth - 1);
                }
                else if (c == '(')
                {
                    parenDepth++;
                }
                else if (c == ')')
                {
                    parenDepth = Math.max(0, parenDepth - 1);
                }
                else if (bracketDepth == 0 && parenDepth == 0
                    && (Character.isWhitespace(c) || c == '>' || c == '+' || c == '~' || c == '/'))
                {
                    lastSplit = i;
                }
            }
        }
        if (lastSplit >= 0 && lastSplit + 1 < stripped.length())
        {
            final String tail = stripped.substring(lastSplit + 1).trim();
            if (!tail.isEmpty())
            {
                return tail;
            }
        }
        return stripped;
    }

    private static SelenideElement findInShadowRoots(final String rawCandidate)
    {
        if (rawCandidate == null || rawCandidate.isBlank())
        {
            return null;
        }

        final By by = LocatorResolver.resolveLocator(rawCandidate);
        if (!WebDriverRunner.hasWebDriverStarted())
        {
            return null;
        }

        try
        {
            final ElementsCollection els = Selenide.$$(by);
            return findFirstVisible(els, rawCandidate);
        }
        catch (final InvalidSelectorException e)
        {
            throw e;
        }
        catch (final AssertionError | Exception e)
        {
            LOG.trace("Shadow DOM element lookup failed for '{}': {}", rawCandidate, e.getMessage());
            return null;
        }
    }

    public static ElementsCollection findAllInShadowRoots(final String rawCandidate)
    {
        if (rawCandidate == null || rawCandidate.isBlank())
        {
            return Selenide.$$(List.of());
        }

        final By by = LocatorResolver.resolveLocator(rawCandidate);
        if (!WebDriverRunner.hasWebDriverStarted())
        {
            return Selenide.$$(List.of());
        }

        try
        {
            return Selenide.$$(by);
        }
        catch (final InvalidSelectorException e)
        {
            throw e;
        }
        catch (final AssertionError | Exception e)
        {
            LOG.trace("Shadow DOM elements lookup failed for '{}': {}", rawCandidate, e.getMessage());
            return Selenide.$$(List.of());
        }
    }

    public static By resolveLocator(final String target)
    {
        return LocatorResolver.resolveLocator(target);
    }

    /**
     * Scrolls the given element into view using centered block alignment if any part of the element
     * lies outside the current browser viewport boundaries.
     * <p>
     * Uses centered alignment ({@code block: 'center', inline: 'nearest'}) to prevent sticky headers
     * or footers from occluding the target element.
     * </p>
     *
     * @param element the Selenide element to inspect and scroll if needed
     */
    public static void scrollIntoViewIfNeeded(final SelenideElement element)
    {
        if (element == null)
        {
            return;
        }
        try
        {
            Selenide.executeJavaScript(
                "(function(el) {" +
                "  if (!el || typeof el.getBoundingClientRect !== 'function') return;" +
                "  var target = el;" +
                "  var rect = target.getBoundingClientRect();" +
                "  if (rect.width === 0 && rect.height === 0 && target.parentElement) {" +
                "    target = target.parentElement;" +
                "    rect = target.getBoundingClientRect();" +
                "  }" +
                "  var vh = window.innerHeight || document.documentElement.clientHeight;" +
                "  var vw = window.innerWidth || document.documentElement.clientWidth;" +
                "  var outOfView = rect.top < 0 || rect.bottom > vh || rect.left < 0 || rect.right > vw;" +
                "  if (outOfView) {" +
                "    target.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'nearest' });" +
                "  }" +
                "})(arguments[0]);",
                element);
        }
        catch (final Throwable ignored)
        {
        }
    }

    /**
     * Opt-in last-resort lookup: recursively searches child iframes of the current browsing context for any of the
     * given candidates. Only active if {@code neodymium.ai.frames.autoDiscovery.enabled=true}.
     * On a hit the driver is left inside the matching frame and the tracked frame path is updated (the enclosing
     * {@link FrameContextManager.FrameScope} restores the previous context); on a miss the original context is restored.
     *
     * @param candidates the candidate selectors, in priority order
     * @return the resolved {@link SelenideElement} in a child frame, or {@code null} if disabled or not found
     */
    private static SelenideElement findInChildFrames(final List<String> candidates)
    {
        final AiConfiguration config = AiConfiguration.getInstance();
        if (!config.isFrameAutoDiscoveryEnabled() || !WebDriverRunner.hasWebDriverStarted())
        {
            return null;
        }
        final WebDriver driver = WebDriverRunner.getWebDriver();
        final String originalFrame = FrameContextManager.getActiveFramePath();
        try
        {
            final SelenideElement found = searchChildFramesRecursively(driver, candidates, originalFrame, 1,
                config.getFrameAutoDiscoveryMaxDepth());
            if (found != null)
            {
                LOG.warn("   🖼️ Resolved {} via iframe auto-discovery in frame '{}'. Set an explicit 'frame' to make this deterministic.",
                    candidates, FrameContextManager.getActiveFramePath());
                return found;
            }
        }
        catch (final Exception e)
        {
            LOG.debug("Iframe auto-discovery aborted: {}", e.getMessage());
        }
        FrameContextManager.restoreContext(driver, originalFrame);
        return null;
    }

    /**
     * Depth-first search through the child frames of the current context. Every frame is entered once and all
     * candidates are tried inside it before descending further.
     *
     * @param driver      the WebDriver positioned in the frame whose children are searched
     * @param candidates  the candidate selectors
     * @param currentPath the tracked path of the current context (null for default content)
     * @param depth       the current nesting depth (1 = direct children)
     * @param maxDepth    the maximum nesting depth to search
     * @return the element, with the driver left inside its frame, or {@code null}
     */
    private static SelenideElement searchChildFramesRecursively(
        final WebDriver driver,
        final List<String> candidates,
        final String currentPath,
        final int depth,
        final int maxDepth)
    {
        if (depth > maxDepth)
        {
            return null;
        }

        final List<WebElement> iframes = driver.findElements(By.cssSelector("iframe, frame"));
        for (final WebElement frameEl : iframes)
        {
            boolean switched = false;
            try
            {
                final String frameSelector = FrameContextManager.describeFrame(driver, frameEl);
                final String newPath = FrameContextManager.combine(currentPath, frameSelector);

                driver.switchTo().frame(frameEl);
                switched = true;

                for (final String candidate : candidates)
                {
                    final SelenideElement direct = findDirect(candidate);
                    if (direct != null)
                    {
                        FrameContextManager.setActiveFramePath(newPath);
                        return direct;
                    }
                }

                final SelenideElement deeper = searchChildFramesRecursively(driver, candidates, newPath, depth + 1, maxDepth);
                if (deeper != null)
                {
                    return deeper;
                }
            }
            catch (final Exception e)
            {
                LOG.debug("Skipping iframe during auto-discovery: {}", e.getMessage());
            }
            if (switched)
            {
                try
                {
                    driver.switchTo().parentFrame();
                }
                catch (final Exception e)
                {
                    // Cannot navigate back (e.g. frame detached): abort, the caller restores the original context
                    LOG.debug("Could not return to parent frame: {}", e.getMessage());
                    return null;
                }
            }
        }
        return null;
    }
}
