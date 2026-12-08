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
package org.neodymium.ai.util;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.WebDriverRunner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Headless Chrome integration tests for {@link DomFormValidationInspector}, verifying real
 * browser HTML5 {@code :invalid} detection, label resolution, visibility filtering, prioritization,
 * and strict non-leakage of sensitive input values.
 *
 * @author AI-generated: Orchestrator (Neon)
 * @author Xceptance GmbH 2026
 */
public final class DomFormValidationInspectorBrowserTest
{
    private boolean previousHeadless;
    private String previousBrowser;

    @BeforeEach
    public void setUp()
    {
        this.previousHeadless = Configuration.headless;
        this.previousBrowser = Configuration.browser;
        Configuration.headless = true;
        Configuration.browser = "chrome";
    }

    @AfterEach
    public void tearDown()
    {
        try
        {
            Selenide.closeWebDriver();
        }
        finally
        {
            Configuration.headless = this.previousHeadless;
            Configuration.browser = this.previousBrowser;
        }
    }

    private static void openHtml(final String html)
    {
        final String base64 = Base64.getEncoder().encodeToString(html.getBytes(StandardCharsets.UTF_8));
        Selenide.open("data:text/html;charset=utf-8;base64," + base64);
    }

    @Test
    public void testDetectsFocusedRequiredFieldAfterSubmitAttempt()
    {
        openHtml("""
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Checkout</title></head>
            <body>
              <form onsubmit="return false;">
                <label for="shipping-city">Ville</label>
                <input type="text" id="shipping-city" name="city" value="Montréal" required>

                <label for="shipping-state">Province</label>
                <input type="text" id="shipping-state" name="state" required>

                <button id="submit-btn" type="submit">Acheter</button>
              </form>
            </body>
            </html>
            """);

        Selenide.$("#submit-btn").click();

        final String state = DomFormValidationInspector.collectActiveFormValidationState();
        Assertions.assertNotNull(state);
        Assertions.assertTrue(state.contains("label=\"Province\""), "Expected label Province in: " + state);
        Assertions.assertTrue(state.contains("tag=input"));
        Assertions.assertTrue(state.contains("type=text"));
        Assertions.assertTrue(state.contains("name=\"state\""));
        Assertions.assertTrue(state.contains("id=\"shipping-state\""));
        Assertions.assertTrue(state.contains("validationMessage=\""));
        Assertions.assertTrue(state.contains("[focused]"), "Submit validation focuses the invalid control: " + state);
        Assertions.assertFalse(state.contains("shipping-city"), "Filled valid control must not be reported.");
        Assertions.assertFalse(state.contains("Montréal"), "Filled valid value must not appear.");
    }

    @Test
    public void testResolvesWrappingLabelAriaAttributesPlaceholderSelectAndTextarea()
    {
        openHtml("""
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Label Variants</title></head>
            <body>
              <form onsubmit="return false;">
                <label>Postal Code <input type="text" id="zip" name="zip" placeholder="Ignored Placeholder" required></label>

                <span id="lbl-phone">Phone Number</span>
                <input type="tel" id="phone" name="phone" aria-labelledby="lbl-phone" required>

                <input type="email" id="contact" name="contact" aria-label="Contact Email" required>

                <input type="text" id="coupon" name="coupon" placeholder="Promo Code" required>

                <label for="country">Country</label>
                <select id="country" name="country" required>
                  <option value="">--Select--</option>
                  <option value="ca">Canada</option>
                </select>

                <label for="notes">Delivery Notes</label>
                <textarea id="notes" name="notes" required></textarea>
              </form>
            </body>
            </html>
            """);

        final String state = DomFormValidationInspector.collectActiveFormValidationState(WebDriverRunner.getWebDriver(), 10);
        Assertions.assertNotNull(state);
        Assertions.assertTrue(state.contains("label=\"Postal Code\" | tag=input | type=text | name=\"zip\" | id=\"zip\""));
        Assertions.assertFalse(state.contains("Ignored Placeholder"), "Placeholder should not be emitted when label exists.");
        Assertions.assertTrue(state.contains("label=\"Phone Number\" | tag=input | type=tel | name=\"phone\" | id=\"phone\""));
        Assertions.assertTrue(state.contains("label=\"Contact Email\" | tag=input | type=email | name=\"contact\" | id=\"contact\""));
        Assertions.assertTrue(state.contains("placeholder=\"Promo Code\" | tag=input | type=text | name=\"coupon\" | id=\"coupon\""));
        Assertions.assertTrue(state.contains("label=\"Country\" | tag=select | name=\"country\" | id=\"country\""));
        Assertions.assertTrue(state.contains("label=\"Delivery Notes\" | tag=textarea | name=\"notes\" | id=\"notes\""));
    }

    @Test
    public void testExcludesHiddenInvalidControlsAndReturnsNullForValidForm()
    {
        openHtml("""
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Visibility Filter</title></head>
            <body>
              <form onsubmit="return false;">
                <label for="ok-field">Valid Field</label>
                <input type="text" id="ok-field" name="ok" value="filled" required>

                <input type="hidden" id="h-type" name="hType" required>
                <input type="text" id="h-attr" name="hAttr" hidden required>
                <input type="text" id="h-display" name="hDisplay" style="display: none;" required>
                <input type="text" id="h-vis" name="hVis" style="visibility: hidden;" required>
                <input type="text" id="h-opacity" name="hOpacity" style="opacity: 0;" required>
              </form>
            </body>
            </html>
            """);

        Assertions.assertNull(DomFormValidationInspector.collectActiveFormValidationState());
    }

    @Test
    public void testCapsAtFiveEntriesAndPrioritizesFocusedControl()
    {
        openHtml("""
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Cap & Priority</title></head>
            <body>
              <form onsubmit="return false;">
                <label for="f1">Field One</label><input id="f1" required>
                <label for="f2">Field Two</label><input id="f2" required>
                <label for="f3">Field Three</label><input id="f3" required>
                <label for="f4">Field Four</label><input id="f4" required>
                <label for="f5">Field Five</label><input id="f5" required>
                <label for="f6">Field Six</label><input id="f6" required>
                <label for="f7">Field Seven</label><input id="f7" required>
              </form>
            </body>
            </html>
            """);

        Selenide.executeJavaScript("document.getElementById('f7').focus();");

        final String state = DomFormValidationInspector.collectActiveFormValidationState();
        Assertions.assertNotNull(state);

        final String[] lines = state.split("\n");
        Assertions.assertEquals(5, lines.length, "Expected exactly 5 capped entries:\n" + state);
        Assertions.assertTrue(lines[0].contains("label=\"Field Seven\""), "Focused control must appear first: " + lines[0]);
        Assertions.assertTrue(lines[0].contains("id=\"f7\""));
        Assertions.assertTrue(lines[0].contains("[focused]"));
    }

    @Test
    public void testSensitiveValuesNeverIncludedInExtractedMetadata()
    {
        openHtml("""
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Sensitive Inputs</title></head>
            <body>
              <form onsubmit="return false;">
                <label for="pwd">Password</label>
                <input type="password" id="pwd" name="password" required minlength="20">

                <label for="tax">Tax ID</label>
                <input type="text" id="tax" name="taxId" required pattern="[0-9]+">

                <label>Private Notes
                  <textarea id="notes" name="notes" required minlength="50">SECRET_TEXTAREA_BODY</textarea>
                </label>

                <label>Tier
                  <select id="tier" name="tier" required>
                    <option value="">Choose</option>
                    <option value="vip">SECRET_OPTION_TEXT</option>
                  </select>
                </label>

                <label for="email">Work Email</label>
                <input type="email" id="email" name="email" required>
              </form>
            </body>
            </html>
            """);

        // Trigger dirty flag / typeMismatch constraints in Chrome
        Selenide.$("#pwd").sendKeys("TopSecretPass123!");
        Selenide.$("#tax").sendKeys("SECRET_TAX_ABC");
        Selenide.$("#notes").sendKeys("!");
        Selenide.$("#email").sendKeys("SecretEmailValueNoAtSign");

        final String state = DomFormValidationInspector.collectActiveFormValidationState(WebDriverRunner.getWebDriver(), 10);
        Assertions.assertNotNull(state);
        Assertions.assertTrue(state.contains("label=\"Password\""), "Expected Password control metadata: " + state);
        Assertions.assertTrue(state.contains("label=\"Tax ID\""), "Expected Tax ID control metadata: " + state);
        Assertions.assertTrue(state.contains("label=\"Private Notes\""), "Expected Private Notes control metadata: " + state);
        Assertions.assertTrue(state.contains("label=\"Tier\""), "Expected Tier select metadata: " + state);
        Assertions.assertTrue(state.contains("label=\"Work Email\""), "Expected Work Email control metadata: " + state);
        Assertions.assertTrue(state.contains("validity=typeMismatch"), "Expected typeMismatch validity flag for invalid email: " + state);

        Assertions.assertFalse(state.contains("TopSecretPass123!"), "Password value must never leak.");
        Assertions.assertFalse(state.contains("SECRET_TAX_ABC"), "Text input value must never leak.");
        Assertions.assertFalse(state.contains("SECRET_TEXTAREA_BODY"), "Textarea body inside wrapping label must never leak.");
        Assertions.assertFalse(state.contains("SECRET_OPTION_TEXT"), "Select option text inside wrapping label must never leak.");
        Assertions.assertFalse(state.contains("Choose"), "Select placeholder option text inside wrapping label must never leak.");
        Assertions.assertFalse(state.contains("SecretEmailValueNoAtSign"), "Invalid email input value must never leak via Chromium validationMessage.");
    }

    @Test
    public void testRadioGroupDeduplicationPreventsSlotStarvation()
    {
        openHtml("""
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Radio Group</title></head>
            <body>
              <form onsubmit="return false;">
                <label><input type="radio" id="ship-1" name="shippingMethod" value="std" required> Standard</label>
                <label><input type="radio" id="ship-2" name="shippingMethod" value="exp" required> Express</label>
                <label><input type="radio" id="ship-3" name="shippingMethod" value="ond" required> Overnight</label>
                <label><input type="radio" id="ship-4" name="shippingMethod" value="pck" required> Pickup</label>
                <label><input type="radio" id="ship-5" name="shippingMethod" value="cur" required> Courier</label>
                <label><input type="radio" id="ship-6" name="shippingMethod" value="int" required> International</label>

                <label for="shipping-state">Province</label>
                <input type="text" id="shipping-state" name="state" required>
              </form>
            </body>
            </html>
            """);

        final String state = DomFormValidationInspector.collectActiveFormValidationState();
        Assertions.assertNotNull(state);

        final String[] lines = state.split("\n");
        Assertions.assertEquals(2, lines.length, "6-option radio group should deduplicate to 1 entry plus Province:\n" + state);
        Assertions.assertTrue(state.contains("name=\"shippingMethod\""), "Expected radio group representative: " + state);
        Assertions.assertTrue(state.contains("label=\"Province\""), "Radio group must not starve Province: " + state);
    }

    @Test
    public void testInlineMarkupInLabelDoesNotSplitWordsAndNormalizesType()
    {
        openHtml("""
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Inline Markup</title></head>
            <body>
              <form onsubmit="return false;">
                <label for="prov"><u>P</u>rovince</label>
                <input id="prov" type="foo bar" required>

                <label for="full"><div>First</div><div>Name</div></label>
                <input id="full" required>
              </form>
            </body>
            </html>
            """);

        final String state = DomFormValidationInspector.collectActiveFormValidationState();
        Assertions.assertNotNull(state);
        Assertions.assertTrue(state.contains("label=\"Province\" | tag=input | type=text | id=\"prov\""), state);
        Assertions.assertTrue(state.contains("label=\"First Name\" | tag=input | type=text | id=\"full\""), state);
    }

    @Test
    public void testPrioritizesInViewportAndMarksOffScreenControls()
    {
        openHtml("""
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Viewport Priority</title></head>
            <body>
              <form onsubmit="return false;">
                <div style="margin-top: 3000px;">
                  <label for="footer-email">Footer Newsletter</label>
                  <input type="email" id="footer-email" name="footerEmail" required>
                </div>
                <div style="position: fixed; top: 10px; left: 10px;">
                  <label for="visible-prov">Province</label>
                  <input type="text" id="visible-prov" name="state" required>
                </div>
              </form>
            </body>
            </html>
            """);

        final String state = DomFormValidationInspector.collectActiveFormValidationState();
        Assertions.assertNotNull(state);

        final String[] lines = state.split("\n");
        Assertions.assertEquals(2, lines.length, state);
        Assertions.assertTrue(lines[0].contains("label=\"Province\""), "In-viewport field must sort first:\n" + state);
        Assertions.assertFalse(lines[0].contains("[off-screen]"), "In-viewport field must not be marked off-screen:\n" + state);
        Assertions.assertTrue(lines[1].contains("label=\"Footer Newsletter\""), "Off-screen field should appear second:\n" + state);
        Assertions.assertTrue(lines[1].contains("[off-screen]"), "Off-screen field must be marked [off-screen]:\n" + state);
    }

    @Test
    public void testUserInvalidControlBeyondMaxScanIsStillCaptured()
    {
        final StringBuilder html = new StringBuilder("""
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>Large Form</title></head>
            <body>
              <form onsubmit="return false;">
            """);
        for (int i = 1; i <= 210; i++)
        {
            html.append("<input type=\"text\" id=\"u").append(i).append("\" required>\n");
        }
        html.append("""
                <label for="late-field">Late Province</label>
                <input type="text" id="late-field" name="lateState" required pattern="[A-Z]{2}">
                <button id="blur-btn" type="button">Other</button>
              </form>
            </body>
            </html>
            """);

        openHtml(html.toString());

        Selenide.$("#late-field").sendKeys("invalid");
        Selenide.$("#blur-btn").click();

        final String state = DomFormValidationInspector.collectActiveFormValidationState();
        Assertions.assertNotNull(state);

        final String[] lines = state.split("\n");
        Assertions.assertTrue(lines[0].contains("label=\"Late Province\""), "Expected late :user-invalid control first:\n" + state);
        Assertions.assertTrue(lines[0].contains("id=\"late-field\""), state);
        Assertions.assertTrue(lines[0].contains("[user-invalid]"), state);
        Assertions.assertFalse(lines[0].contains("[focused]"), "Blurred control must not be marked [focused]:\n" + state);
    }
}
