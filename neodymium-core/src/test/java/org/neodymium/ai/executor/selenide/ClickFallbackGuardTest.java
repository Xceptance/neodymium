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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.executor.selenide.ClickFallbackGuard.HiddenClickFallbackEvaluation;
import org.openqa.selenium.ElementClickInterceptedException;
import org.openqa.selenium.ElementNotInteractableException;

/**
 * Unit tests verifying interception classification, hidden-element error formatting,
 * and fail-closed defaults in {@link ClickFallbackGuard}.
 *
 * @author AI-generated: Gemini
 * @author Xceptance GmbH 2026
 */
public class ClickFallbackGuardTest
{
    @Test
    public void testIsClickInterceptedRecognizesDirectWrappedAndMessageMatches()
    {
        Assertions.assertFalse(ClickFallbackGuard.isClickIntercepted(null));

        final ElementClickInterceptedException direct = new ElementClickInterceptedException("intercepted");
        Assertions.assertTrue(ClickFallbackGuard.isClickIntercepted(direct));

        final AssertionError wrapped = new AssertionError("Selenide failure", direct);
        Assertions.assertTrue(ClickFallbackGuard.isClickIntercepted(wrapped));

        final RuntimeException msgClickIntercepted = new RuntimeException("Element click intercepted at (10, 20)");
        Assertions.assertTrue(ClickFallbackGuard.isClickIntercepted(msgClickIntercepted));

        final RuntimeException msgNotClickable = new RuntimeException("Other element would receive the click: is not clickable at point (120, 40)");
        Assertions.assertTrue(ClickFallbackGuard.isClickIntercepted(msgNotClickable));

        final AssertionError visibilityError = new AssertionError("Element should be visible");
        Assertions.assertFalse(ClickFallbackGuard.isClickIntercepted(visibilityError));

        final ElementNotInteractableException nonIntercepted = new ElementNotInteractableException("element not interactable");
        Assertions.assertFalse(ClickFallbackGuard.isClickIntercepted(nonIntercepted));
    }

    @Test
    public void testBuildHiddenElementClickErrorIncludesTargetReasonVisibleHintAndCause()
    {
        final AssertionError cause = new AssertionError("Element should be visible {By.cssSelector: #filtered-orders >> li >> nth=1}");
        final AssertionError built = ClickFallbackGuard.buildHiddenElementClickError(
                "#filtered-orders >> li >> nth=1",
                "display: none",
                cause);

        Assertions.assertSame(cause, built.getCause());
        Assertions.assertTrue(built.getMessage().contains("#filtered-orders >> li >> nth=1"));
        Assertions.assertTrue(built.getMessage().contains("display: none"));
        Assertions.assertTrue(built.getMessage().contains(":visible"));
        Assertions.assertTrue(built.getMessage().contains("Element should be visible"));

        final AssertionError fallbackDefaults = ClickFallbackGuard.buildHiddenElementClickError("   ", null, null);
        Assertions.assertNull(fallbackDefaults.getCause());
        Assertions.assertTrue(fallbackDefaults.getMessage().contains("<unknown>"));
        Assertions.assertTrue(fallbackDefaults.getMessage().contains("not visible"));
        Assertions.assertTrue(fallbackDefaults.getMessage().contains(":visible"));
    }

    @Test
    public void testNullElementGuardsFailClosed()
    {
        final HiddenClickFallbackEvaluation evaluation = ClickFallbackGuard.evaluateHiddenClickFallback(null);
        Assertions.assertFalse(evaluation.allowed());
        Assertions.assertEquals("not visible", evaluation.reason());
        Assertions.assertFalse(ClickFallbackGuard.isVisuallyHiddenAccessibilityAnchor(null));
    }
}
