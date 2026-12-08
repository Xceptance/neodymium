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

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.Alert;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.NoAlertPresentException;
import org.openqa.selenium.WebDriver;

/**
 * Unit tests for {@link DomFormValidationInspector} verifying formatting, cap enforcement,
 * WebDriver/alert/exception guards, allowlist filtering, and absence of input value access.
 *
 * @author AI-generated: Orchestrator (Neon)
 * @author Xceptance GmbH 2026
 */
public final class DomFormValidationInspectorTest
{
    private interface MockJsDriver extends WebDriver, JavascriptExecutor
    {
    }

    @Test
    public void testScriptNeverReferencesControlValues()
    {
        final String script = DomFormValidationInspector.INSPECT_INVALID_CONTROLS_SCRIPT;
        Assertions.assertFalse(script.contains(".value"), "Inspection script must never read .value");
        Assertions.assertFalse(script.contains(".defaultValue"), "Inspection script must never read .defaultValue");
        Assertions.assertFalse(script.contains("getAttribute('value')"), "Inspection script must never read value attribute");
        Assertions.assertFalse(script.contains("getAttribute(\"value\")"), "Inspection script must never read value attribute");
    }

    @Test
    public void testFormatInvalidControlsFormatsFullMetadataAndPlaceholderFallback()
    {
        final Map<String, Object> labeled = new LinkedHashMap<>();
        labeled.put("label", "Province");
        labeled.put("placeholder", "Should not appear when label present");
        labeled.put("tag", "input");
        labeled.put("type", "text");
        labeled.put("name", "state");
        labeled.put("id", "shipping-state");
        labeled.put("validationMessage", "Please fill out this field.");
        labeled.put("focused", true);

        final Map<String, Object> placeholderOnly = new LinkedHashMap<>();
        placeholderOnly.put("label", "   ");
        placeholderOnly.put("placeholder", "Zip / Postal Code");
        placeholderOnly.put("tag", "input");
        placeholderOnly.put("type", "text");
        placeholderOnly.put("name", "postcode");
        placeholderOnly.put("id", "");
        placeholderOnly.put("validationMessage", "Veuillez renseigner ce champ.");
        placeholderOnly.put("focused", false);

        final String formatted = DomFormValidationInspector.formatInvalidControls(List.of(labeled, placeholderOnly), 5);
        Assertions.assertNotNull(formatted);

        final String[] lines = formatted.split("\n");
        Assertions.assertEquals(2, lines.length);
        Assertions.assertEquals(
            "- label=\"Province\" | tag=input | type=text | name=\"state\" | id=\"shipping-state\" | validationMessage=\"Please fill out this field.\" [focused]",
            lines[0]
        );
        Assertions.assertEquals(
            "- placeholder=\"Zip / Postal Code\" | tag=input | type=text | name=\"postcode\" | validationMessage=\"Veuillez renseigner ce champ.\"",
            lines[1]
        );
    }

    @Test
    public void testFormatInvalidControlsEnforcesCapNormalizationTruncationAndAllowlist()
    {
        final List<Map<String, Object>> items = new ArrayList<>();
        final String longLabel = "A".repeat(250);

        for (int i = 1; i <= 7; i++)
        {
            final Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("label", i == 1 ? "  First\n\t\"Name\"  " + longLabel : "Field " + i);
            entry.put("tag", "input");
            entry.put("type", "text");
            entry.put("id", "field-" + i);
            entry.put("value", "SECRET_SHOULD_BE_IGNORED_" + i);
            entry.put("focused", i == 1);
            items.add(entry);
        }

        final String formatted = DomFormValidationInspector.formatInvalidControls(items, 5);
        Assertions.assertNotNull(formatted);

        final String[] lines = formatted.split("\n");
        Assertions.assertEquals(5, lines.length);
        Assertions.assertFalse(formatted.contains("Field 6"));
        Assertions.assertFalse(formatted.contains("Field 7"));
        Assertions.assertFalse(formatted.contains("SECRET_SHOULD_BE_IGNORED"));

        // Verify normalized quotes/whitespace and bounded label length (200 chars inside quotes)
        Assertions.assertTrue(lines[0].contains("label=\"First 'Name' "));
        final int labelStart = lines[0].indexOf("label=\"") + "label=\"".length();
        final int labelEnd = lines[0].indexOf('"', labelStart);
        final String extractedLabel = lines[0].substring(labelStart, labelEnd);
        Assertions.assertEquals(200, extractedLabel.length());
        Assertions.assertTrue(extractedLabel.endsWith("..."));
    }

    @Test
    public void testFormatInvalidControlsHandlesNullEmptyAndBlankMaps()
    {
        Assertions.assertNull(DomFormValidationInspector.formatInvalidControls(null, 5));
        Assertions.assertNull(DomFormValidationInspector.formatInvalidControls("not-a-list", 5));
        Assertions.assertNull(DomFormValidationInspector.formatInvalidControls(List.of(), 5));
        Assertions.assertNull(DomFormValidationInspector.formatInvalidControls(List.of(Map.of("label", "X")), 0));
        Assertions.assertNull(DomFormValidationInspector.formatInvalidControls(List.of(Map.of("label", "X")), -1));

        final Map<String, Object> blankEntry = new LinkedHashMap<>();
        blankEntry.put("label", "  ");
        blankEntry.put("placeholder", "");
        blankEntry.put("tag", "");
        blankEntry.put("focused", true);
        Assertions.assertNull(DomFormValidationInspector.formatInvalidControls(List.of(blankEntry), 5));
    }

    @Test
    public void testFormatInvalidControlsEmitsValidityAndUserInvalidAndOffScreenFlags()
    {
        final Map<String, Object> typeMismatchEntry = new LinkedHashMap<>();
        typeMismatchEntry.put("label", "Work Email");
        typeMismatchEntry.put("tag", "input");
        typeMismatchEntry.put("type", "email");
        typeMismatchEntry.put("name", "email");
        typeMismatchEntry.put("id", "work-email");
        typeMismatchEntry.put("validationMessage", "");
        typeMismatchEntry.put("validity", "typeMismatch");
        typeMismatchEntry.put("focused", true);
        typeMismatchEntry.put("userInvalid", true);
        typeMismatchEntry.put("inViewport", true);

        final Map<String, Object> offScreenEntry = new LinkedHashMap<>();
        offScreenEntry.put("label", "Newsletter");
        offScreenEntry.put("tag", "input");
        offScreenEntry.put("type", "email");
        offScreenEntry.put("id", "footer-email");
        offScreenEntry.put("validationMessage", "Please fill out this field.");
        offScreenEntry.put("focused", false);
        offScreenEntry.put("userInvalid", false);
        offScreenEntry.put("inViewport", false);

        final String formatted = DomFormValidationInspector.formatInvalidControls(List.of(typeMismatchEntry, offScreenEntry), 5);
        Assertions.assertNotNull(formatted);

        final String[] lines = formatted.split("\n");
        Assertions.assertEquals(2, lines.length);
        Assertions.assertEquals(
            "- label=\"Work Email\" | tag=input | type=email | name=\"email\" | id=\"work-email\" | validity=typeMismatch [focused] [user-invalid]",
            lines[0]
        );
        Assertions.assertEquals(
            "- label=\"Newsletter\" | tag=input | type=email | id=\"footer-email\" | validationMessage=\"Please fill out this field.\" [off-screen]",
            lines[1]
        );
    }

    @Test
    public void testDriverGuardsNullNonJsAlertAndJsException()
    {
        Assertions.assertNull(DomFormValidationInspector.collectActiveFormValidationState(null));

        final WebDriver plainDriver = (WebDriver) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { WebDriver.class },
            (proxy, method, args) -> null
        );
        Assertions.assertNull(DomFormValidationInspector.collectActiveFormValidationState(plainDriver));

        final AtomicBoolean jsExecuted = new AtomicBoolean(false);
        final Alert alert = (Alert) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { Alert.class },
            (proxy, method, args) -> "getText".equals(method.getName()) ? "Active alert dialog" : null
        );
        final WebDriver.TargetLocator locatorWithAlert = (WebDriver.TargetLocator) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { WebDriver.TargetLocator.class },
            (proxy, method, args) -> "alert".equals(method.getName()) ? alert : null
        );
        final MockJsDriver alertDriver = (MockJsDriver) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { MockJsDriver.class },
            (proxy, method, args) -> {
                if ("switchTo".equals(method.getName()))
                {
                    return locatorWithAlert;
                }
                if ("executeScript".equals(method.getName()))
                {
                    jsExecuted.set(true);
                }
                return null;
            }
        );
        Assertions.assertNull(DomFormValidationInspector.collectActiveFormValidationState(alertDriver));
        Assertions.assertFalse(jsExecuted.get(), "Script must not execute while a native alert dialog is open.");

        final WebDriver.TargetLocator noAlertLocator = (WebDriver.TargetLocator) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { WebDriver.TargetLocator.class },
            (proxy, method, args) -> {
                if ("alert".equals(method.getName()))
                {
                    throw new NoAlertPresentException("No alert");
                }
                return null;
            }
        );
        final MockJsDriver throwingJsDriver = (MockJsDriver) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { MockJsDriver.class },
            (proxy, method, args) -> {
                if ("switchTo".equals(method.getName()))
                {
                    return noAlertLocator;
                }
                if ("executeScript".equals(method.getName()))
                {
                    throw new RuntimeException("Simulated JS failure");
                }
                return null;
            }
        );
        Assertions.assertNull(DomFormValidationInspector.collectActiveFormValidationState(throwingJsDriver));
    }
}
