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
import java.util.Locale;
import java.util.Map;
import org.openqa.selenium.ElementClickInterceptedException;

/**
 * Shared guard for click JavaScript fallbacks across the AI browser tool and Selenide action plugins.
 * <p>
 * Scopes JavaScript {@code arguments[0].click()} fallbacks to intercepted clicks on visible elements,
 * custom-styled checkbox/radio inputs paired with visually rendered labels or containers, and explicit
 * visually-hidden accessibility classes ({@code sr-only}, {@code screen-reader-text}, {@code visually-hidden})
 * that are not hidden via {@code display: none} or {@code visibility: hidden}/{@code collapse}.
 * Genuine hidden elements fail visibility with an actionable error recommending {@code :visible}.
 * </p>
 *
 * @author AI-generated: Gemini
 * @author Xceptance GmbH 2026
 */
public final class ClickFallbackGuard
{
    private static final int MAX_CAUSE_DEPTH = 8;

    private static final String HIDDEN_CLICK_EVALUATION_SCRIPT = """
        var el = arguments[0];
        if (!el || !el.isConnected) {
            return { allowed: false, reason: 'detached from DOM' };
        }
        function getHiddenCssReason(node) {
            var cur = node;
            while (cur && cur.nodeType === 1) {
                var style = window.getComputedStyle(cur);
                if (style) {
                    if (style.display === 'none') {
                        return cur === node ? 'display: none' : 'ancestor has display: none';
                    }
                    if (cur === node && (style.visibility === 'hidden' || style.visibility === 'collapse')) {
                        return 'visibility: ' + style.visibility;
                    }
                }
                cur = cur.parentElement || (cur.getRootNode && cur.getRootNode().host) || null;
            }
            return null;
        }
        function getZeroOpacityReason(node, includeSelf) {
            var cur = includeSelf ? node : (node.parentElement || (node.getRootNode && node.getRootNode().host) || null);
            while (cur && cur.nodeType === 1) {
                var style = window.getComputedStyle(cur);
                if (style) {
                    var opacity = parseFloat(style.opacity);
                    if (!isNaN(opacity) && opacity < 0.01) {
                        return cur === node ? 'opacity: 0' : 'ancestor has opacity: 0';
                    }
                }
                cur = cur.parentElement || (cur.getRootNode && cur.getRootNode().host) || null;
            }
            return null;
        }
        function isNodeVisuallyRendered(node) {
            if (!node || !node.isConnected || getHiddenCssReason(node) !== null || getZeroOpacityReason(node, true) !== null) {
                return false;
            }
            var rect = node.getBoundingClientRect();
            return rect.width > 0 && rect.height > 0;
        }
        var hiddenCssReason = getHiddenCssReason(el);
        var tag = el.tagName ? el.tagName.toLowerCase() : '';
        var inputType = el.type ? String(el.type).toLowerCase() : '';
        if (tag === 'input' && (inputType === 'checkbox' || inputType === 'radio')) {
            var labels = [];
            if (el.labels && el.labels.length > 0) {
                for (var i = 0; i < el.labels.length; i++) {
                    labels.push(el.labels[i]);
                }
            }
            if (el.closest) {
                var closestLabel = el.closest('label');
                if (closestLabel && labels.indexOf(closestLabel) === -1) {
                    labels.push(closestLabel);
                }
            }
            if (el.id) {
                var root = el.getRootNode ? el.getRootNode() : document;
                if (root && typeof root.querySelectorAll === 'function') {
                    try {
                        var escapedId = el.id.replace(/\\\\/g, '\\\\\\\\').replace(/"/g, '\\\\"');
                        var forLabels = root.querySelectorAll('label[for="' + escapedId + '"]');
                        for (var j = 0; j < forLabels.length; j++) {
                            if (labels.indexOf(forLabels[j]) === -1) {
                                labels.push(forLabels[j]);
                            }
                        }
                    } catch (e) {
                        // Ignore invalid CSS selector characters; el.labels already covers standard label[for] associations
                    }
                }
            }
            for (var k = 0; k < labels.length; k++) {
                if (isNodeVisuallyRendered(labels[k])) {
                    return { allowed: true, reason: 'custom checkable input with visible label' };
                }
            }
            if (hiddenCssReason === null && el.parentElement && isNodeVisuallyRendered(el.parentElement)) {
                return { allowed: true, reason: 'custom checkable input in visible container' };
            }
        }
        var ancestorOpacityReason = getZeroOpacityReason(el, false);
        if (hiddenCssReason === null && ancestorOpacityReason === null && el.classList
                && (el.classList.contains('sr-only')
                    || el.classList.contains('screen-reader-text')
                    || el.classList.contains('visually-hidden'))) {
            return { allowed: true, reason: 'visually-hidden accessibility element' };
        }
        if (hiddenCssReason !== null) {
            return { allowed: false, reason: hiddenCssReason };
        }
        var zeroOpacityReason = getZeroOpacityReason(el, true);
        if (zeroOpacityReason !== null) {
            return { allowed: false, reason: zeroOpacityReason };
        }
        var rect = el.getBoundingClientRect();
        if (rect.width === 0 || rect.height === 0) {
            return { allowed: false, reason: 'zero-size (' + Math.round(rect.width) + 'x' + Math.round(rect.height) + ')' };
        }
        return { allowed: false, reason: 'not visible' };
        """;

    /**
     * Outcome of evaluating whether a non-visible element qualifies for a JavaScript click fallback.
     *
     * @param allowed {@code true} if the fallback is permitted for this element
     * @param reason  human-readable CSS/DOM diagnostic explanation
     */
    public record HiddenClickFallbackEvaluation(boolean allowed, String reason)
    {
    }

    private ClickFallbackGuard()
    {
    }

    /**
     * Determines whether the given click failure represents a click interception on a visible element
     * (for example, an overlay, sticky header, or animation absorbing pointer events).
     *
     * @param error the exception or assertion error raised by a native click attempt
     * @return {@code true} if the throwable or its cause chain indicates click interception
     */
    public static boolean isClickIntercepted(final Throwable error)
    {
        Throwable current = error;
        int depth = 0;
        while (current != null && depth < MAX_CAUSE_DEPTH)
        {
            if (current instanceof ElementClickInterceptedException)
            {
                return true;
            }
            final String message = current.getMessage();
            if (message != null)
            {
                final String lower = message.toLowerCase(Locale.ROOT);
                if (lower.contains("click intercepted")
                        || lower.contains("is not clickable at point"))
                {
                    return true;
                }
            }
            current = current.getCause();
            depth++;
        }
        return false;
    }

    /**
     * Inspects the DOM and computed CSS state of a non-visible element to determine whether a JavaScript
     * click fallback is permitted (custom checkable controls or non-hidden accessibility patterns) or must
     * be rejected. Fails closed on any evaluation error.
     *
     * @param element the target element to inspect
     * @return the fallback evaluation result and diagnostic reason
     */
    public static HiddenClickFallbackEvaluation evaluateHiddenClickFallback(final SelenideElement element)
    {
        if (element == null)
        {
            return new HiddenClickFallbackEvaluation(false, "not visible");
        }
        try
        {
            final Object result = Selenide.executeJavaScript(HIDDEN_CLICK_EVALUATION_SCRIPT, element);
            if (result instanceof Map<?, ?> map)
            {
                final boolean allowed = Boolean.TRUE.equals(map.get("allowed"));
                final Object rawReason = map.get("reason");
                final String reason = rawReason instanceof String str && !str.isBlank() ? str : "not visible";
                return new HiddenClickFallbackEvaluation(allowed, reason);
            }
        }
        catch (final Throwable ignored)
        {
            // Fail closed: never force-click via JS if computed-style inspection cannot run cleanly
        }
        return new HiddenClickFallbackEvaluation(false, "not visible");
    }

    /**
     * Checks whether the given element is a visually hidden accessibility anchor ({@code <a>} carrying
     * {@code screen-reader-text}, {@code sr-only}, or {@code visually-hidden}) that is not hidden via
     * {@code display: none}, effective {@code visibility: hidden}/{@code collapse}, or an {@code opacity: 0} ancestor.
     *
     * @param element the candidate element
     * @return {@code true} if parent-delegated accessibility clicking is safe and permitted
     */
    public static boolean isVisuallyHiddenAccessibilityAnchor(final SelenideElement element)
    {
        if (element == null)
        {
            return false;
        }
        try
        {
            if (!element.exists())
            {
                return false;
            }
            final String tagName = element.getTagName();
            if (!"a".equalsIgnoreCase(tagName))
            {
                return false;
            }
            final boolean hasA11yClass = element.has(Condition.cssClass("screen-reader-text"))
                    || element.has(Condition.cssClass("sr-only"))
                    || element.has(Condition.cssClass("visually-hidden"));
            return hasA11yClass && evaluateHiddenClickFallback(element).allowed();
        }
        catch (final Throwable ignored)
        {
            return false;
        }
    }

    /**
     * Builds an actionable {@link AssertionError} explaining why clicking a hidden element was rejected
     * and advising {@code :visible} selector refinement when filtered-out siblings are matched.
     *
     * @param targetDesc   the target selector or description used for the click attempt
     * @param hiddenReason the CSS/DOM reason why the matched element is hidden
     * @param cause        the original failure from the native click attempt
     * @return an {@link AssertionError} preserving {@code cause}
     */
    public static AssertionError buildHiddenElementClickError(
            final String targetDesc,
            final String hiddenReason,
            final Throwable cause)
    {
        final String safeTarget = (targetDesc != null && !targetDesc.isBlank()) ? targetDesc : "<unknown>";
        final String safeReason = (hiddenReason != null && !hiddenReason.isBlank()) ? hiddenReason : "not visible";
        final String originalMsg = (cause != null && cause.getMessage() != null && !cause.getMessage().isBlank())
                ? cause.getMessage()
                : "element not visible";
        final String message = "Element matched by '" + safeTarget + "' is hidden (" + safeReason + ") and cannot be clicked. "
                + "If the selector matches hidden elements or filtered-out siblings, refine it with ':visible' "
                + "(e.g. 'selector:visible >> nth=N') or target a visible interactive element. Original error: "
                + originalMsg;
        return new AssertionError(message, cause);
    }

    /**
     * Executes a guarded JavaScript click fallback after a native click attempt fails.
     * <p>
     * Immediately rejects missing or disabled elements by rethrowing {@code originalError}, and rejects
     * non-visible elements unless {@link #evaluateHiddenClickFallback(SelenideElement)} permits the
     * accessibility or custom-checkable pattern.
     * </p>
     *
     * @param element       the target element
     * @param targetDesc    the target selector or description for diagnostics
     * @param originalError the failure caught from the native click attempt
     */
    public static void executeGuardedJsClickFallback(
            final SelenideElement element,
            final String targetDesc,
            final Throwable originalError)
    {
        if (element == null || !element.exists() || element.is(Condition.disabled) || !element.is(Condition.enabled))
        {
            throw rethrowUnchecked(originalError);
        }

        if (!element.is(Condition.visible))
        {
            final HiddenClickFallbackEvaluation evaluation = evaluateHiddenClickFallback(element);
            if (!evaluation.allowed())
            {
                throw buildHiddenElementClickError(targetDesc, evaluation.reason(), originalError);
            }
        }

        try
        {
            SelenideElementFinder.scrollIntoViewIfNeeded(element);
            Selenide.executeJavaScript("arguments[0].click();", element);
        }
        catch (final Throwable ignored)
        {
            throw rethrowUnchecked(originalError);
        }
    }

    private static RuntimeException rethrowUnchecked(final Throwable throwable)
    {
        if (throwable instanceof Error error)
        {
            throw error;
        }
        if (throwable instanceof RuntimeException runtimeException)
        {
            return runtimeException;
        }
        if (throwable == null)
        {
            throw new AssertionError("Click failed on element");
        }
        return new RuntimeException(throwable.getMessage(), throwable);
    }
}
