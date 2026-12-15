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
package org.neodymium.ai.unit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.action.LocatorCandidate;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.model.SessionData.DataEntry;
import org.neodymium.ai.prompt.DefaultActionSanitizer;
import org.neodymium.ai.prompt.DefaultActionSanitizer.FieldKind;
import org.neodymium.ai.prompt.SanitizationContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.util.Neodymium;

/**
 * Unit tests for {@link DefaultActionSanitizer} verifying environment variable and
 * system property parameterization of action targets/values.
 *
 * @author AI-generated: Gemini 2.5 Pro
 * @author Xceptance GmbH 2026
 */
public class DefaultActionSanitizerTest
{
    @Test
    public void testSanitizeActionWithSystemProperty()
    {
        final String sysKey = "verla.test.url";
        final String sysValue = "http://localhost:8542";
        System.setProperty(sysKey, sysValue);

        try
        {
            final SessionData sessionData = new SessionData();
            final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

            final Action rawAction = new Action(
                "NAVIGATE",
                sysValue + "/verla-perfect/index.html",
                List.of(sysValue + "/verla-perfect/index.html"),
                "Navigate to " + sysValue,
                "Reasoning"
            );

            final Action sanitized = sanitizer.sanitize(rawAction, sessionData);

            Assertions.assertEquals("${verla.test.url}/verla-perfect/index.html", sanitized.getTarget());
            Assertions.assertEquals("${verla.test.url}/verla-perfect/index.html", sanitized.getValues().get(0));
            Assertions.assertEquals("Navigate to ${verla.test.url}", sanitized.getDescription());
        }
        finally
        {
            System.clearProperty(sysKey);
        }
    }

    @Test
    public void testSanitizeActionWithStaticDataset()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("quality", "perfect", false);

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final Action rawAction = new Action(
            "NAVIGATE",
            "http://localhost/verla-perfect/index.html",
            Collections.emptyList(),
            "Open perfect page",
            "Reasoning"
        );

        final Action sanitized = sanitizer.sanitize(rawAction, sessionData);

        Assertions.assertEquals("http://localhost/verla-${quality}/index.html", sanitized.getTarget());
    }

    @Test
    public void testSanitizeActionWithStoreActionVariable()
    {
        final SessionData sessionData = new SessionData();
        // Simulate STORE action capturing dynamic order number
        sessionData.putDynamic("orderId", "ORD-12345", false);

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final Action rawAction = new Action(
            "ASSERT_TEXT",
            "#confirmation-msg",
            List.of("Thank you for your order ORD-12345!"),
            "Verify order ORD-12345",
            "Reasoning"
        );

        final Action sanitized = sanitizer.sanitize(rawAction, sessionData);

        Assertions.assertEquals("Thank you for your order ${orderId}!", sanitized.getValues().get(0));
        Assertions.assertEquals("Verify order ${orderId}", sanitized.getDescription());
    }

    @Test
    public void testSanitizeActionDoesNotCorruptShortSelectorWithGeneralVariable()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("qty", "1", false);
        sessionData.putDynamic("password", "MySecretPassword123!", true);

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final Action rawAction = new Action(
            "TYPE",
            "#item1-input",
            List.of("MySecretPassword123!"),
            "Type password into #item1-input",
            "Reasoning"
        );

        final Action sanitized = sanitizer.sanitize(rawAction, sessionData);

        Assertions.assertEquals("#item1-input", sanitized.getTarget(), "Target selector #item1-input should NOT be corrupted into #item${qty}-input.");
        Assertions.assertEquals("${password}", sanitized.getValues().get(0), "Sensitive value should be parameterized into ${password}.");
    }

    @Test
    public void testSanitizeTextWithCompoundVariablesAndDynamicSeed()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("random", "95089506", false);
        sessionData.putDynamic("email", "john.doe.us.${random}@example.com", false);
        sessionData.putDynamic("password", "Password123!", true);

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final String rawInstruction = "Type \"john.doe.us.95089506@example.com\" into the email address field";
        final String sanitized = sanitizer.sanitizeText(rawInstruction, sessionData);

        Assertions.assertEquals("Type \"${email}\" into the email address field", sanitized);

        final String rawCompound = "Type \"john.doe.us.95089506@example.com\" into the email address field, \"Password123!\" into the password field and \"Password123!\" into the confirm password field.";
        final String sanitizedCompound = sanitizer.sanitizeText(rawCompound, sessionData);

        Assertions.assertEquals("Type \"${email}\" into the email address field, \"${password}\" into the password field and \"${password}\" into the confirm password field.", sanitizedCompound);
    }

    @Test
    public void testSanitizeActionStepInstruction()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("random", "95089506", false);
        sessionData.putDynamic("email", "john.doe.us.${random}@example.com", false);

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final Action rawAction = new Action(
            "TYPE",
            "#email",
            List.of("john.doe.us.95089506@example.com"),
            "Type email into email input",
            "Reasoning"
        );
        rawAction.setStepInstruction("Type \"john.doe.us.95089506@example.com\" into the email address field");

        final Action sanitized = sanitizer.sanitize(rawAction, sessionData);

        Assertions.assertEquals("${email}", sanitized.getValues().get(0));
        Assertions.assertEquals("Type \"${email}\" into the email address field", sanitized.getStepInstruction());
    }

    @Test
    public void testSanitizeTextIgnoresInternalFrameworkProperties()
    {
        final String sysPropKey = "neodymium.junit.viewmode";
        final String sysPropVal = "headless";
        System.setProperty(sysPropKey, sysPropVal);

        try
        {
            final SessionData sessionData = new SessionData();
            final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

            final String text = "Running browser in headless mode";
            final String sanitized = sanitizer.sanitizeText(text, sessionData);

            Assertions.assertEquals("Running browser in headless mode", sanitized);
        }
        finally
        {
            System.clearProperty(sysPropKey);
        }
    }

    @Test
    public void testSanitizeTargetWithStepInstructionPlaceholders()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("verla.url", "https://localhost:8543", false);
        sessionData.putDynamic("quality", "perfect", false);

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final Action rawAction = new Action(
            "NAVIGATE",
            "https://localhost:8543/verla-perfect/index.html",
            List.of("https://localhost:8543/verla-perfect/index.html"),
            "Open https://localhost:8543/verla-perfect/index.html",
            "Reasoning"
        );
        rawAction.setStepInstruction("Open ${verla.url}/verla-${quality}/index.html");

        final Action sanitized = sanitizer.sanitize(rawAction, sessionData);

        Assertions.assertEquals("${verla.url}/verla-${quality}/index.html", sanitized.getTarget());
        Assertions.assertEquals("${verla.url}/verla-${quality}/index.html", sanitized.getValues().get(0));
        Assertions.assertEquals("Open ${verla.url}/verla-${quality}/index.html", sanitized.getDescription());
    }

    @Test
    public void testSanitizeTargetDoesNotCorruptWithUnreferencedSystemOrEnvVariables()
    {
        final String sysPropKey = "user.name";
        final String origProp = System.getProperty(sysPropKey);

        try
        {
            System.setProperty(sysPropKey, "verla");

            final SessionData sessionData = new SessionData();
            final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

            final Action rawAction = new Action(
                "NAVIGATE",
                "https://localhost:8543/verla-perfect/index.html",
                List.of("https://localhost:8543/verla-perfect/index.html"),
                "Navigate to index",
                "Reasoning"
            );
            rawAction.setStepInstruction("Open https://localhost:8543/verla-perfect/index.html");

            final Action sanitized = sanitizer.sanitize(rawAction, sessionData);

            Assertions.assertEquals("https://localhost:8543/verla-perfect/index.html", sanitized.getTarget(),
                "Target URL should NOT be corrupted with unreferenced system property 'user.name'.");
        }
        finally
        {
            if (origProp != null)
            {
                System.setProperty(sysPropKey, origProp);
            }
        }
    }

    @Test
    public void testSanitizeActionWithExplicitStepVariablesAndSensitivePassword()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("email", "test.user@example.com", false);
        sessionData.putDynamic("password", "SecretPass123!", true);

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final Action emailAction = new Action(
            "TYPE",
            "#email",
            List.of("test.user@example.com"),
            "Type test.user@example.com into email",
            "Reasoning"
        );
        emailAction.setStepInstruction("Type \"${email}\" into email and \"${password}\" into password");

        final Action passwordAction = new Action(
            "TYPE",
            "#password",
            List.of("SecretPass123!"),
            "Type password into password input",
            "Reasoning"
        );
        passwordAction.setStepInstruction("Type \"${email}\" into email and \"${password}\" into password");

        final Action sanitizedEmail = sanitizer.sanitize(emailAction, sessionData);
        final Action sanitizedPassword = sanitizer.sanitize(passwordAction, sessionData);

        Assertions.assertEquals("${email}", sanitizedEmail.getValues().get(0));
        Assertions.assertEquals("${password}", sanitizedPassword.getValues().get(0));
    }

    @Test
    public void testSanitizeStoreActionDoesNotSelfReferenceTargetVariable()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("customOrder", "ORD-987654", false);

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final Action storeAction = new Action(
            "STORE",
            "",
            List.of("customOrder", "ORD-987654"),
            "Store ORD-987654 into variable customOrder",
            "Reasoning"
        );

        final Action sanitized = sanitizer.sanitize(storeAction, sessionData);

        Assertions.assertEquals("customOrder", sanitized.getValues().get(0));
        Assertions.assertEquals("ORD-987654", sanitized.getValues().get(1),
            "STORE literal value must not be replaced with self-referential placeholder ${customOrder}");
    }

    @Test
    public void testSanitizeFramePropertyPreservedAndParameterized()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("tenantId", "tenant-12345", false);

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final Action action = new Action("TYPE", "#inp_val", List.of("Tea"), "Type Tea", "Reasoning");
        action.setFrame("iframe[name='tenant-12345'] >>> #pact2");

        final Action sanitized = sanitizer.sanitize(action, sessionData);

        Assertions.assertNotNull(sanitized);
        Assertions.assertEquals("iframe[name='${tenantId}'] >>> #pact2", sanitized.getFrame(),
            "Frame path should be preserved and parameterized with dynamic session variables");
    }

    @Test
    public void testSanitizeSensitiveOnlyMasksSecretsWhileKeepingResolvedNonSensitiveValuesAndMetadata()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchPhrase", "Neodymium", false);
        sessionData.putDynamic("user.password", "secretPassword123", true);

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final Action action = new Action(
            "TYPE",
            "#pwd",
            List.of("Neodymium and secretPassword123"),
            "Type Neodymium and secretPassword123",
            "Reasoning with secretPassword123",
            true,
            true
        );
        action.setHealed(true);
        action.setExpectedTarget("#old-pwd");
        action.setSubStepIndex(2);
        action.setSubStepInstruction("Enter Neodymium and secretPassword123");
        action.setFrame("iframe[name='Neodymium'] >>> iframe[name='secretPassword123']");

        final Action scrubbed = sanitizer.sanitizeSensitiveOnly(action, sessionData);

        Assertions.assertEquals("Neodymium and ${user.password}", scrubbed.getValues().get(0));
        Assertions.assertEquals("Type Neodymium and ${user.password}", scrubbed.getDescription());
        Assertions.assertEquals("Reasoning with ${user.password}", scrubbed.getReasoning());
        Assertions.assertEquals("Enter Neodymium and ${user.password}", scrubbed.getSubStepInstruction());
        Assertions.assertEquals("iframe[name='Neodymium'] >>> iframe[name='${user.password}']", scrubbed.getFrame());
        Assertions.assertTrue(scrubbed.isRegex(), "Regex flag must be preserved");
        Assertions.assertTrue(scrubbed.isNegated(), "Negated flag must be preserved");
        Assertions.assertTrue(scrubbed.isHealed(), "Healed flag must be preserved");
        Assertions.assertEquals("#old-pwd", scrubbed.getExpectedTarget(), "ExpectedTarget must be preserved");
        Assertions.assertEquals(2, scrubbed.getSubStepIndex(), "SubStepIndex must be preserved");
    }

    @Test
    public void testStepScopedSanitizationFixesIssue487OverEagerReplacements()
    {
        final Map<String, DataEntry> staticData = new HashMap<>();
        staticData.put("searchTerm", new DataEntry("table", false));
        staticData.put("shortCode", new DataEntry("1", false));
        staticData.put("secret.pin", new DataEntry("9017", true));
        staticData.put("unreferencedSecret", new DataEntry("HiddenPass!88", true));
        staticData.put("random", new DataEntry("3000", false));
        staticData.put("verla.url", new DataEntry("https://shop.example", false));
        staticData.put("quality", new DataEntry("hq", false));
        staticData.put("stepVerbatimSecret", new DataEntry("9017", true));

        final SessionData sessionData = new SessionData(staticData);
        sessionData.putStored("storedOrderId", "ORD-55", false);

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        // 1. Referenced template variable parameterizes primary value, NOT bare CSS tags or mid-word substrings
        final PlaybookStep searchStep = new PlaybookStep("Search \"${searchTerm}\" and verify \"Editable\" count ${shortCode}");
        final SanitizationContext searchCtx = SanitizationContext.forStep(searchStep, sessionData);

        final Action fillSearch = new Action("TYPE", ".products table", List.of("table"), "Type Editable or table", "Typed Editable");
        final Action sanitizedSearch = sanitizer.sanitize(fillSearch, searchCtx);
        Assertions.assertEquals(".products table", sanitizedSearch.getTarget(), "Bare CSS tag 'table' must remain untouched");
        Assertions.assertEquals("${searchTerm}", sanitizedSearch.getValue(), "Primary data value must be parameterized");
        Assertions.assertEquals("Type Editable or ${searchTerm}", sanitizedSearch.getDescription());
        Assertions.assertEquals("Typed Editable", sanitizedSearch.getReasoning());

        // Short 1-char Tier 1 template variable must still be parameterized without length >= 4 restriction
        final Action shortCount = new Action("ASSERT_COUNT", ".cart-row", List.of("1"), "Verify count 1", "");
        Assertions.assertEquals("${shortCode}", sanitizer.sanitize(shortCount, searchCtx).getValue());

        // Pre-existing ${searchTerm} in DATA_VALUE debits budget so coincident 'table' in :has-text is NOT replaced
        final Action preTokenized = new Action("TYPE", "button:has-text('table')", List.of("${searchTerm}"), "", "");
        final Action preTokenizedOut = sanitizer.sanitize(preTokenized, searchCtx);
        Assertions.assertEquals("button:has-text('table')", preTokenizedOut.getTarget());
        Assertions.assertEquals("${searchTerm}", preTokenizedOut.getValue());

        // 2. Numeric secrets & config/random values must NOT match mid-number inside unrelated IDs
        final PlaybookStep verifyIdsStep = new PlaybookStep("Verify order \"82901749\" and code \"82743000\"");
        final SanitizationContext idsCtx = SanitizationContext.forStep(verifyIdsStep, sessionData);
        final Action verifyIds = new Action("ASSERT_TEXT", "#summary", List.of("Order 82901749 code 82743000"), "", "");
        Assertions.assertEquals("Order 82901749 code 82743000", sanitizer.sanitize(verifyIds, idsCtx).getValue());

        // 3. Tier 0 composite URL template + Tier 2 named STORE var + Tier 3 unreferenced secret handling
        final PlaybookStep navStep = new PlaybookStep("Open ${verla.url}/verla-${quality}/index.html with storedOrderId and code \"9017\"");
        final SanitizationContext navCtx = SanitizationContext.forStep(navStep, sessionData);

        final Action navAction = new Action("NAVIGATE", "", List.of("https://shop.example/verla-hq/index.html"), "", "");
        final Action sanitizedNav = sanitizer.sanitize(navAction, navCtx);
        Assertions.assertEquals("${verla.url}/verla-${quality}/index.html", sanitizedNav.getValue());

        final Action orderAction = new Action("TYPE", "#order", List.of("ORD-55"), "", "");
        Assertions.assertEquals("${storedOrderId}", sanitizer.sanitize(orderAction, navCtx).getValue());

        // Unreferenced secret whole-value scrub on DATA_VALUE, [REDACTED] in PROSE, untouched on SELECTOR, skipped if verbatim in template
        final Action unrefData = new Action("TYPE", "#HiddenPass!88", List.of("HiddenPass!88"), "Entered HiddenPass!88", "");
        final Action sanitizedUnref = sanitizer.sanitize(unrefData, navCtx);
        Assertions.assertEquals("${unreferencedSecret}", sanitizedUnref.getValue());
        Assertions.assertEquals("#HiddenPass!88", sanitizedUnref.getTarget());
        Assertions.assertEquals("Entered [REDACTED]", sanitizedUnref.getDescription());

        final Action verbatimSecretData = new Action("TYPE", "#pin", List.of("9017"), "", "");
        Assertions.assertEquals("9017", sanitizer.sanitize(verbatimSecretData, navCtx).getValue());
        Assertions.assertEquals("Secret [REDACTED] appeared", sanitizer.sanitizeText("Secret HiddenPass!88 appeared", navCtx, FieldKind.PROSE));
    }

    @Test
    public void testUnscopedSanitizationExcludesNeodymiumConfigAndPropertyPrefixes()
    {
        final String propKey = "neodymium.test.actionSanitizerPrefixCheck";
        final String prev = System.getProperty(propKey);
        Neodymium.clearThreadContext();
        try
        {
            System.setProperty(propKey, "3000");
            Neodymium.configuration().setProperty("neodymium.selenide.timeout", "3000");

            final SessionData sessionData = new SessionData();
            final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
            final Action action = new Action("TYPE", "#code", List.of("82743000"), "Timeout 3000", "");

            final Action sanitized = sanitizer.sanitize(action, sessionData);
            Assertions.assertEquals("82743000", sanitized.getValue());
            Assertions.assertEquals("Timeout 3000", sanitized.getDescription());
        }
        finally
        {
            Neodymium.clearThreadContext();
            if (prev == null)
            {
                System.clearProperty(propKey);
            }
            else
            {
                System.setProperty(propKey, prev);
            }
        }
    }

    @Test
    public void testSanitizeToolCallTreatsNavigateAndAssertUrlLocatorAndSelectorSynonymsAsUrl()
    {
        final SessionData sessionData = new SessionData();
        final String testUrl = "http://localhost:8542/BranchActionTest/testBranchHappyPath.html";
        sessionData.putDynamic("branch.test.url", testUrl, false);

        final PlaybookStep step = new PlaybookStep("Open ${branch.test.url} in the browser");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final ObjectMapper mapper = new ObjectMapper();
        for (final String toolName : List.of("navigate", "assert_url"))
        {
            final ObjectNode args = mapper.createObjectNode()
                .put("locator", testUrl)
                .put("selector", testUrl)
                .put("target", testUrl)
                .put("url", testUrl)
                .put("value", testUrl)
                .put("text", testUrl)
                .put("expectedText", testUrl)
                .put("filePath", testUrl);
            final ToolCall sanitized = sanitizer.sanitizeToolCall(new ToolCall("c-url-" + toolName, toolName, args), ctx);

            Assertions.assertEquals("${branch.test.url}", sanitized.arguments().path("locator").asText());
            Assertions.assertEquals("${branch.test.url}", sanitized.arguments().path("selector").asText());
            Assertions.assertEquals("${branch.test.url}", sanitized.arguments().path("target").asText());
            Assertions.assertEquals("${branch.test.url}", sanitized.arguments().path("url").asText());
            Assertions.assertEquals("${branch.test.url}", sanitized.arguments().path("value").asText());
            Assertions.assertEquals("${branch.test.url}", sanitized.arguments().path("filePath").asText());
            Assertions.assertFalse(sanitized.arguments().toString().contains("http://localhost:"),
                "URL synonym fields on " + toolName + " must all parameterize to ${branch.test.url}");
        }
    }

    @Test
    public void testFillFormSanitizesActionParametersFieldsInSanitizeAndSensitiveOnly() throws Exception
    {
        final ObjectMapper mapper = new ObjectMapper();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.email", "alice@example.com", false);
        sessionData.putDynamic("user.password", "SecretPass123", true);

        final PlaybookStep step = new PlaybookStep("Fill form with ${user.email} and ${user.password}");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);

        final ArrayNode fields = mapper.createArrayNode();
        fields.add(mapper.createObjectNode().put("selector", "#email").put("value", "alice@example.com"));
        fields.add(mapper.createObjectNode().put("selector", "#password").put("value", "SecretPass123"));
        fields.add(mapper.createObjectNode().put("selector", "#appended").put("value", "oldSecretPass123"));
        final ToolCall ffCall = new ToolCall("c-ff", "fill_form", mapper.createObjectNode().set("fields", fields));
        final Action rawAction = Action.fromToolCall(ffCall);

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        // 1. Step-scoped sanitize() must sanitize values[0], parameters.fields, JSON serialization, and toToolCall()
        final Action sanitized = sanitizer.sanitize(rawAction, ctx);
        final String sanitizedJson = mapper.writeValueAsString(sanitized);
        Assertions.assertFalse(sanitizedJson.contains("SecretPass123"), "Serialized Action must not leak plaintext password");
        final JsonNode paramFields = (JsonNode) sanitized.getParameters().get("fields");
        Assertions.assertNotNull(paramFields);
        Assertions.assertEquals("${user.email}", paramFields.get(0).path("value").asText());
        Assertions.assertEquals("${user.password}", paramFields.get(1).path("value").asText());
        Assertions.assertEquals("old[REDACTED]", paramFields.get(2).path("value").asText());
        Assertions.assertEquals("${user.password}", sanitized.toToolCall().arguments().path("fields").get(1).path("value").asText());
        Assertions.assertEquals("old[REDACTED]", sanitized.toToolCall().arguments().path("fields").get(2).path("value").asText());
        Assertions.assertTrue(rawAction.getParameters().get("fields").toString().contains("SecretPass123"),
            "Original raw Action.parameters must remain unmutated");

        // 2. sanitizeSensitiveOnly() (used on replay telemetry) must also scrub Action.parameters.fields
        final Action replayScrubbed = sanitizer.sanitizeSensitiveOnly(rawAction, sessionData);
        final String replayJson = mapper.writeValueAsString(replayScrubbed);
        Assertions.assertFalse(replayJson.contains("SecretPass123"), "Replay-scrubbed Action must not leak plaintext password");
        Assertions.assertEquals("${user.password}", replayScrubbed.toToolCall().arguments().path("fields").get(1).path("value").asText());
        Assertions.assertEquals("old[REDACTED]", replayScrubbed.toToolCall().arguments().path("fields").get(2).path("value").asText());
        Assertions.assertEquals("alice@example.com", replayScrubbed.toToolCall().arguments().path("fields").get(0).path("value").asText());
    }

    @Test
    public void testSanitizeToolCallHandlesBranchNestedCallsAndArrayValues()
    {
        final ObjectMapper mapper = new ObjectMapper();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("bannerTerm", "Accept Cookies", false);
        sessionData.putDynamic("expectedState", "visible", false);
        sessionData.putDynamic("multiVal", "Jacket", false);

        final PlaybookStep step = new PlaybookStep(
            "If ${bannerTerm} with state ${expectedState} is shown, select ${multiVal}");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final ObjectNode condNode = mapper.createObjectNode();
        condNode.put("tool", "assert_element_state");
        condNode.set("arguments", mapper.createObjectNode()
            .put("selector", "button:has-text('Accept Cookies')")
            .put("state", "visible"));

        final ObjectNode thenNode = mapper.createObjectNode();
        thenNode.put("tool", "fill");
        final ObjectNode thenArgs = mapper.createObjectNode().put("selector", "#note");
        thenArgs.set("values", mapper.createArrayNode().add("Accept Cookies").add("Jacket"));
        thenNode.set("arguments", thenArgs);

        final ObjectNode branchArgs = mapper.createObjectNode();
        branchArgs.set("condition", mapper.createArrayNode().add(condNode));
        branchArgs.set("then", mapper.createArrayNode().add(thenNode));
        branchArgs.set("else", mapper.createArrayNode());

        final ToolCall sanitized = sanitizer.sanitizeToolCall(new ToolCall("c-branch", "branch", branchArgs), ctx);
        final JsonNode outCondArgs = sanitized.arguments().path("condition").get(0).path("arguments");
        Assertions.assertEquals("button:has-text('${bannerTerm}')", outCondArgs.path("selector").asText());
        Assertions.assertEquals("visible", outCondArgs.path("state").asText(),
            "Nested structural enum field must remain SKIP");

        final JsonNode outThenArgs = sanitized.arguments().path("then").get(0).path("arguments");
        Assertions.assertEquals("${multiVal}", outThenArgs.path("values").get(1).asText());
    }

    @Test
    public void testShortTier1VariableDoesNotCorruptIpAddressesUrlsOrMultiNumberText()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("page", "1", false);
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final PlaybookStep navCompositeStep = new PlaybookStep("Open http://127.0.0.1:8080/shop?page=${page}");
        final SanitizationContext navCompositeCtx = SanitizationContext.forStep(navCompositeStep, sessionData);
        final Action navWithPlaceholder = new Action("NAVIGATE", "", List.of("http://127.0.0.1:8080/shop?page=${page}"), "", "");
        Assertions.assertEquals("http://127.0.0.1:8080/shop?page=${page}",
            sanitizer.sanitize(navWithPlaceholder, navCompositeCtx).getValue(),
            "Loopback octets must never become 127.0.0.${page}");

        final Action navLiteral = new Action("NAVIGATE", "", List.of("http://127.0.0.1:8080/shop?page=1"), "", "");
        Assertions.assertEquals("http://127.0.0.1:8080/shop?page=${page}",
            sanitizer.sanitize(navLiteral, navCompositeCtx).getValue(),
            "Tier 0 composite template must parameterize only the anchored query param");

        final PlaybookStep multiNumStep = new PlaybookStep("Open page ${page}");
        final SanitizationContext multiNumCtx = SanitizationContext.forStep(multiNumStep, sessionData);
        final Action showingAction = new Action("ASSERT_TEXT", "#pager", List.of("Showing 1 - 10 of 1 items"), "Showing 1 - 10 of 1 items", "");
        final Action sanitizedShowing = sanitizer.sanitize(showingAction, multiNumCtx);
        Assertions.assertEquals("Showing 1 - 10 of 1 items", sanitizedShowing.getValue());
        Assertions.assertEquals("Showing 1 - 10 of 1 items", sanitizedShowing.getDescription());

        final Action exactPageAction = new Action("ASSERT_TEXT", "span:text-is('1')", List.of("1"), "", "");
        final Action sanitizedExact = sanitizer.sanitize(exactPageAction, multiNumCtx);
        Assertions.assertEquals("${page}", sanitizedExact.getValue());
        Assertions.assertEquals("span:text-is('1')", sanitizedExact.getTarget(),
            "Whole-value primary data field must consume the 1 occurrence budget");
    }

    @Test
    public void testSelectorBudgetEnforcedPerMatchInsideSingleSelector()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "table", false);
        final PlaybookStep step = new PlaybookStep("Click item matching \"${searchTerm}\"");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final String doubleMatcher = "div:has-text('table') button:has-text('table')";
        final String sanitized = sanitizer.sanitizeText(doubleMatcher, ctx, FieldKind.SELECTOR, Set.of());
        Assertions.assertEquals("div:has-text('${searchTerm}') button:has-text('table')", sanitized,
            "With occurrenceBudget=1, at most one matcher inside a single selector may be parameterized");
    }

    @Test
    public void testSensitiveSecretsInSelectorFieldsNeverLeakPlaintextEvenAfterBudgetExhaustion() throws Exception
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.password", "SecretPass123", true);
        sessionData.putDynamic("unreferencedSecret", "UnrefSecretPass!99", true);
        sessionData.putDynamic("secret.pin", "9017", true);

        final PlaybookStep step = new PlaybookStep("Type \"${user.password}\" into the password field");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final Action raw = new Action(
            "TYPE",
            "input:has-text('SecretPass123')",
            List.of("SecretPass123"),
            "Entered SecretPass123",
            ""
        );
        raw.setCandidateLocators(List.of(
            new LocatorCandidate("input[value='SecretPass123']", "CSS", 0.9, ""),
            new LocatorCandidate("input[value='UnrefSecretPass!99']", "CSS", 0.8, ""),
            new LocatorCandidate("#order-82901749", "CSS", 0.7, "")
        ));

        final Action sanitized = sanitizer.sanitize(raw, ctx);
        Assertions.assertEquals("${user.password}", sanitized.getValue());
        Assertions.assertEquals("input:has-text('${user.password}')", sanitized.getTarget(),
            "Safe TEXT_MATCHER selector must parameterize Tier 1 secret even after DATA_VALUE consumed budget");
        Assertions.assertEquals("input[value='[REDACTED]']", sanitized.getCandidateLocators().get(0).getLocator(),
            "Non-parameterizable GENERAL_ATTR_VALUE selector containing Tier 1 secret must redact");
        Assertions.assertEquals("input[value='[REDACTED]']", sanitized.getCandidateLocators().get(1).getLocator(),
            "Non-trivial Tier 3 unreferenced secret inside selector attribute must redact");
        Assertions.assertEquals("#order-82901749", sanitized.getCandidateLocators().get(2).getLocator(),
            "Short numeric PIN must not corrupt unrelated order IDs in selectors");

        final String json = new ObjectMapper().writeValueAsString(sanitized);
        Assertions.assertFalse(json.contains("SecretPass123"), "Serialized action must never leak Tier 1 secret");
        Assertions.assertFalse(json.contains("UnrefSecretPass!99"), "Serialized action must never leak Tier 3 secret");
    }

    @Test
    public void testSanitizeToolCallHandlesFlatBranchStoreAssertAttributeAndToolNameMetadata()
    {
        final ObjectMapper mapper = new ObjectMapper();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "click", false);
        sessionData.putDynamic("savedPrice", "click", false);

        final PlaybookStep step = new PlaybookStep("Run branch for ${searchTerm}");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final ObjectNode flatStore = mapper.createObjectNode()
            .put("tool", "store")
            .put("name", "savedPrice")
            .put("selector", ".price");
        final ObjectNode flatAssertAttr = mapper.createObjectNode()
            .put("action", "assert_attribute")
            .put("selector", "#btn")
            .put("name", "data-role")
            .put("value", "click");
        final ObjectNode flatClickByTool = mapper.createObjectNode()
            .put("tool", "click")
            .put("selector", "#ok");
        final ObjectNode flatClickByName = mapper.createObjectNode()
            .put("name", "click")
            .put("selector", "#ok2");
        final ObjectNode multiKeyObj = mapper.createObjectNode();
        multiKeyObj.set("meta", mapper.createObjectNode().put("note", "x"));
        multiKeyObj.set("click", mapper.createObjectNode().put("selector", "button:has-text('click')"));

        final ObjectNode branchArgs = mapper.createObjectNode();
        branchArgs.set("condition", mapper.createArrayNode().add(flatAssertAttr));
        branchArgs.set("then", mapper.createArrayNode().add(flatStore).add(flatClickByTool).add(flatClickByName));
        branchArgs.set("else", mapper.createArrayNode().add(multiKeyObj));

        final ToolCall sanitized = sanitizer.sanitizeToolCall(new ToolCall("c-flat-br", "branch", branchArgs), ctx);
        final JsonNode outCond = sanitized.arguments().path("condition").get(0);
        Assertions.assertEquals("assert_attribute", outCond.path("action").asText());
        Assertions.assertEquals("data-role", outCond.path("name").asText(),
            "assert_attribute 'name' argument must remain preserved");
        Assertions.assertEquals("${searchTerm}", outCond.path("value").asText(),
            "assert_attribute 'value' must be parameterized");

        final JsonNode outThen = sanitized.arguments().path("then");
        Assertions.assertEquals("store", outThen.get(0).path("tool").asText());
        Assertions.assertEquals("savedPrice", outThen.get(0).path("name").asText(),
            "store 'name' target variable must not hijack tool name or get sanitized");
        Assertions.assertEquals("click", outThen.get(1).path("tool").asText(),
            "Flat 'tool' metadata must never become ${searchTerm}");
        Assertions.assertEquals("click", outThen.get(2).path("name").asText(),
            "Flat 'name' tool-name metadata must never become ${searchTerm}");

        final JsonNode outElse = sanitized.arguments().path("else").get(0);
        Assertions.assertEquals("button:has-text('${searchTerm}')", outElse.path("click").path("selector").asText(),
            "Multi-key fallback must inspect all ObjectNode children rather than exiting after the first key");
    }

    @Test
    public void testSyntheticSubstepsParentTitleDoesNotLeakPlaceholdersOrDoubleBudget()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "table", false);
        sessionData.putDynamic("productName", "Running Shoes", false);

        final PlaybookStep parent = new PlaybookStep("Substeps begining with Type \"${searchTerm}\" into search");
        final PlaybookStep sub0 = new PlaybookStep("Type \"${searchTerm}\" into search");
        final PlaybookStep sub1 = new PlaybookStep("Verify table cell shows \"table\"");
        sub0.setParent(parent);
        sub1.setParent(parent);
        parent.getSubSteps().add(sub0);
        parent.getSubSteps().add(sub1);

        final SanitizationContext parentCtx = SanitizationContext.forStep(parent, sessionData);
        final SanitizationContext sub0Ctx = SanitizationContext.forStep(sub0, sessionData);
        final SanitizationContext sub1Ctx = SanitizationContext.forStep(sub1, sessionData);

        Assertions.assertEquals(1, parentCtx.getOccurrenceBudget().get("searchTerm"),
            "Synthetic parent title must not double searchTerm occurrence budget");
        Assertions.assertEquals(1, sub0Ctx.getOccurrenceBudget().get("searchTerm"),
            "Synthetic parent title must not inflate sub-step 0 occurrence budget");
        Assertions.assertFalse(sub1Ctx.getAllowlistedVariables().contains("searchTerm"),
            "Synthetic parent title must not leak sub-step 0 placeholder into sibling sub-step 1");

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
        final Action sub1Assert = new Action("ASSERT_TEXT", ".products table", List.of("table"), "", "");
        final Action sanitizedSub1 = sanitizer.sanitize(sub1Assert, sub1Ctx);
        Assertions.assertEquals("table", sanitizedSub1.getValue(),
            "Sub-step 1 without ${searchTerm} must keep literal 'table' untouched");

        // Real authored scoping parent must continue propagating its placeholder to child sub-steps
        final PlaybookStep realParent = new PlaybookStep("In the \"${productName}\" row:");
        final PlaybookStep realChild = new PlaybookStep("Click Delete button");
        realChild.setParent(realParent);
        realParent.getSubSteps().add(realChild);
        final SanitizationContext realChildCtx = SanitizationContext.forStep(realChild, sessionData);
        Assertions.assertTrue(realChildCtx.getAllowlistedVariables().contains("productName"),
            "Real scoping parent instruction must propagate placeholders to child sub-steps");
    }

    @Test
    public void testTrivialUnreferencedTier3PinRedactsInsteadOfExposingVariablePlaceholder()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("secret.pin", "9017", true);

        final PlaybookStep step = new PlaybookStep("Verify summary section");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final Action pinAction = new Action("TYPE", "#code", List.of("9017"), "Entered 9017", "");
        final Action sanitizedPin = sanitizer.sanitize(pinAction, ctx);
        Assertions.assertEquals("[REDACTED]", sanitizedPin.getValue(),
            "Short/trivial unreferenced Tier 3 PIN must redact to [REDACTED] rather than exposing ${secret.pin}");

        final Action orderAction = new Action("ASSERT_TEXT", "#order", List.of("82901749"), "Order 82901749", "");
        Assertions.assertEquals("82901749", sanitizer.sanitize(orderAction, ctx).getValue());
    }

    @Test
    public void testUnscopedSanitizationExcludesAuraAndWebdriverSystemProperties()
    {
        final String auraKey = "aura.test.actionSanitizerPrefixCheck";
        final String driverKey = "webdriver.test.actionSanitizerPrefixCheck";
        final String prevAura = System.getProperty(auraKey);
        final String prevDriver = System.getProperty(driverKey);
        try
        {
            System.setProperty(auraKey, "customAuraVal");
            System.setProperty(driverKey, "customDriverVal");

            final SessionData sessionData = new SessionData();
            final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
            final Action action = new Action(
                "TYPE",
                "#meta",
                List.of("customAuraVal"),
                "Using customDriverVal",
                ""
            );

            final Action sanitized = sanitizer.sanitize(action, sessionData);
            Assertions.assertEquals("customAuraVal", sanitized.getValue(),
                "Unscoped mode must exclude aura.* system properties");
            Assertions.assertEquals("Using customDriverVal", sanitized.getDescription(),
                "Unscoped mode must exclude webdriver.* system properties");
        }
        finally
        {
            if (prevAura == null)
            {
                System.clearProperty(auraKey);
            }
            else
            {
                System.setProperty(auraKey, prevAura);
            }
            if (prevDriver == null)
            {
                System.clearProperty(driverKey);
            }
            else
            {
                System.setProperty(driverKey, prevDriver);
            }
        }
    }

    @Test
    public void testSanitizeToolCallRecursivelySanitizesNestedObjectArguments()
    {
        final ObjectMapper mapper = new ObjectMapper();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("api.token", "SecretPass123", true);

        final PlaybookStep step = new PlaybookStep("Call webhook endpoint");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final ObjectNode headers = mapper.createObjectNode()
            .put("Authorization", "Bearer SecretPass123")
            .put("mode", "SecretPass123");
        final ArrayNode items = mapper.createArrayNode()
            .add(mapper.createObjectNode().put("token", "SecretPass123"));
        final ObjectNode callArgs = mapper.createObjectNode();
        callArgs.set("headers", headers);
        callArgs.set("items", items);

        final ToolCall sanitized = sanitizer.sanitizeToolCall(new ToolCall("c-http", "http_request", callArgs), ctx);
        Assertions.assertEquals("Bearer [REDACTED]", sanitized.arguments().path("headers").path("Authorization").asText(),
            "Nested ObjectNode arguments must scrub unreferenced secrets");
        Assertions.assertEquals("SecretPass123", sanitized.arguments().path("headers").path("mode").asText(),
            "Skipped structural field names inside nested ObjectNode must remain preserved");
        Assertions.assertEquals("[REDACTED]", sanitized.arguments().path("items").get(0).path("token").asText(),
            "Nested ObjectNode elements inside ArrayNode arguments must scrub secrets");
        Assertions.assertEquals("Bearer SecretPass123", callArgs.path("headers").path("Authorization").asText(),
            "Original call arguments must remain unmutated");
    }

    @Test
    public void testTier1AndTier2SecretsPreserveStructuralAndEnumCssSelectors()
    {
        final ObjectMapper mapper = new ObjectMapper();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.email", "user@example.com", false);
        sessionData.putDynamic("user.password", "password", true);

        final PlaybookStep step = new PlaybookStep("Log in with \"${user.email}\" and \"${user.password}\"");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final Action action = new Action("TYPE", "input[type='password']", List.of("password"), "Entered password", "");
        action.setCandidateLocators(List.of(
            new LocatorCandidate("#password", "CSS", 0.9, ""),
            new LocatorCandidate("input[value='password']", "CSS", 0.7, "")
        ));
        final Action sanitized = sanitizer.sanitize(action, ctx);

        Assertions.assertEquals("input[type='password']", sanitized.getTarget(),
            "Enum attribute [type='password'] must never be redacted to [REDACTED]");
        Assertions.assertEquals("#password", sanitized.getCandidateLocators().get(0).getLocator(),
            "Bare structural ID #password must never be redacted to #[REDACTED]");
        Assertions.assertEquals("input[value='[REDACTED]']", sanitized.getCandidateLocators().get(1).getLocator(),
            "General attribute [value='password'] containing secret must still redact");
        Assertions.assertEquals("${user.password}", sanitized.getValue());

        final ToolCall sanitizedCall = sanitizer.sanitizeToolCall(
            new ToolCall("c-pwd", "fill", mapper.createObjectNode().put("selector", "#password").put("text", "password")),
            ctx
        );
        Assertions.assertEquals("#password", sanitizedCall.arguments().path("selector").asText());
        Assertions.assertEquals("${user.password}", sanitizedCall.arguments().path("text").asText());

        // Tier 2 stored secret matching "password" must also preserve [type='password']
        sessionData.putStored("storedPass", "password", true);
        final PlaybookStep tier2Step = new PlaybookStep("Fill storedPass");
        final SanitizationContext tier2Ctx = SanitizationContext.forStep(tier2Step, sessionData);
        final Action tier2Action = new Action("TYPE", "input[type='password']", List.of("password"), "", "");
        final Action tier2Sanitized = sanitizer.sanitize(tier2Action, tier2Ctx);
        Assertions.assertEquals("input[type='password']", tier2Sanitized.getTarget());
        Assertions.assertEquals("${storedPass}", tier2Sanitized.getValue());
    }

    @Test
    public void testUnknownAndUnclosedPlaceholdersScrubPlaintextSecretsWithoutCorruptingKnownKeys()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.password", "password", true);
        sessionData.putDynamic("api.secret", "SecretPass123", true);
        sessionData.putDynamic("login.passwordHint", "Use hint", false);

        final PlaybookStep step = new PlaybookStep("Submit ${user.password} with ${login.passwordHint}");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final Action raw = new Action(
            "TYPE",
            "#pwd",
            List.of("password"),
            "Unclosed ${ then SecretPass123 before }",
            "Tried ${SecretPass123} and ${prefix_SecretPass123} alongside ${user.password} and ${login.passwordHint}"
        );

        final Action sanitized = sanitizer.sanitize(raw, ctx);
        Assertions.assertEquals("${user.password}", sanitized.getValue());
        Assertions.assertEquals("Unclosed ${ then [REDACTED] before }", sanitized.getDescription(),
            "Unclosed ${ must not allow trailing plaintext secrets to skip redaction");
        Assertions.assertEquals(
            "Tried ${[REDACTED]} and ${prefix_[REDACTED]} alongside ${user.password} and ${login.passwordHint}",
            sanitized.getReasoning(),
            "Unknown ${...} secret spans must redact without nested ${${...}} or corrupting known placeholders"
        );

        final Action replaySanitized = sanitizer.sanitizeSensitiveOnly(raw, sessionData);
        Assertions.assertEquals("Unclosed ${ then ${api.secret} before }", replaySanitized.getDescription());
        Assertions.assertEquals(
            "Tried ${[REDACTED]} and ${prefix_[REDACTED]} alongside ${user.password} and ${login.passwordHint}",
            replaySanitized.getReasoning()
        );

        final Action concatenatedUnclosed = new Action(
            "TYPE",
            "#pwd",
            List.of("password"),
            "Unclosed ${ then oldSecretPass123 before }",
            ""
        );
        Assertions.assertEquals(
            "Unclosed ${ then old[REDACTED] before }",
            sanitizer.sanitize(concatenatedUnclosed, ctx).getDescription()
        );
        Assertions.assertEquals(
            "Unclosed ${ then old[REDACTED] before }",
            sanitizer.sanitizeSensitiveOnly(concatenatedUnclosed, sessionData).getDescription()
        );
    }

    @Test
    public void testFrameIdFieldKindAndEmptySyntheticSubstepsParentTitle()
    {
        final ObjectMapper mapper = new ObjectMapper();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "checkout", false);

        final PlaybookStep step = new PlaybookStep("Click button inside ${searchTerm}");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        final ToolCall bareFrameCall = sanitizer.sanitizeToolCall(
            new ToolCall("c-fid-1", "click", mapper.createObjectNode().put("frameId", "iframe.checkout").put("selector", "#ok")),
            ctx
        );
        Assertions.assertEquals("iframe.checkout", bareFrameCall.arguments().path("frameId").asText(),
            "frameId must follow FieldKind.SELECTOR rules and preserve bare structural classes");

        final ToolCall namedFrameCall = sanitizer.sanitizeToolCall(
            new ToolCall("c-fid-2", "click", mapper.createObjectNode().put("frameId", "iframe[name='checkout']").put("selector", "#ok")),
            ctx
        );
        Assertions.assertEquals("iframe[name='${searchTerm}']", namedFrameCall.arguments().path("frameId").asText(),
            "frameId must parameterize safe iframe[name=...] selector attributes");

        final PlaybookStep emptySynthParent = new PlaybookStep("Substeps begining with ");
        emptySynthParent.getSubSteps().add(new PlaybookStep("Click #ok"));
        Assertions.assertTrue(SanitizationContext.isSyntheticSubstepsParentTitle(emptySynthParent),
            "Synthetic parent title with empty suffix must still be recognized after trimming");
    }

    @Test
    public void testSanitizeSensitiveOnlyPreservesStructuralAndEnumCssSelectorsIncludingFillForm() throws Exception
    {
        final ObjectMapper mapper = new ObjectMapper();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.password", "password", true);

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        // 1. TYPE action with structural/enum selectors matching secret value "password"
        final Action typeAction = new Action(
            "TYPE",
            "input[type='password']",
            List.of("password"),
            "Entered password",
            ""
        );
        typeAction.setFrame("iframe[name='auth'] >>> #password-reset");
        typeAction.setExpectedTarget("#password");
        typeAction.setCandidateLocators(List.of(
            new LocatorCandidate("#password", "CSS", 0.95, ""),
            new LocatorCandidate("#mypasswordinput", "CSS", 0.85, ""),
            new LocatorCandidate("input[value='password']", "CSS", 0.70, ""),
            new LocatorCandidate("button:has-text('password')", "CSS", 0.60, "")
        ));

        final Action scrubbedType = sanitizer.sanitizeSensitiveOnly(typeAction, sessionData);
        Assertions.assertEquals("input[type='password']", scrubbedType.getTarget(),
            "sanitizeSensitiveOnly must preserve enum attribute [type='password']");
        Assertions.assertEquals("${user.password}", scrubbedType.getValue());
        Assertions.assertEquals("iframe[name='auth'] >>> #password-reset", scrubbedType.getFrame(),
            "sanitizeSensitiveOnly must preserve structural ID inside frame");
        Assertions.assertEquals("#password", scrubbedType.getExpectedTarget(),
            "sanitizeSensitiveOnly must preserve structural ID in expectedTarget");
        Assertions.assertEquals("#password", scrubbedType.getCandidateLocators().get(0).getLocator());
        Assertions.assertEquals("#mypasswordinput", scrubbedType.getCandidateLocators().get(1).getLocator(),
            "sanitizeSensitiveOnly must not redact structural CSS IDs containing secret substring");
        Assertions.assertEquals("input[value='${user.password}']", scrubbedType.getCandidateLocators().get(2).getLocator());
        Assertions.assertEquals("button:has-text('${user.password}')", scrubbedType.getCandidateLocators().get(3).getLocator());

        // 2. FILL_FORM action with selector and value in both values[0] and Action.parameters.fields
        final ArrayNode rawFields = mapper.createArrayNode();
        rawFields.add(mapper.createObjectNode().put("selector", "input[type='password']").put("value", "password"));
        rawFields.add(mapper.createObjectNode().put("selector", "#password").put("value", "oldpassword"));
        final Action fillFormAction = new Action(
            "FILL_FORM",
            "",
            List.of(mapper.writeValueAsString(rawFields)),
            "Fill credentials",
            ""
        );
        fillFormAction.getParameters().put("fields", rawFields.deepCopy());

        final Action scrubbedForm = sanitizer.sanitizeSensitiveOnly(fillFormAction, sessionData);
        final JsonNode outValuesFields = mapper.readTree(scrubbedForm.getValue());
        Assertions.assertEquals("input[type='password']", outValuesFields.get(0).path("selector").asText());
        Assertions.assertEquals("${user.password}", outValuesFields.get(0).path("value").asText());
        Assertions.assertEquals("#password", outValuesFields.get(1).path("selector").asText());
        Assertions.assertEquals("old[REDACTED]", outValuesFields.get(1).path("value").asText());

        final JsonNode outParamFields = (JsonNode) scrubbedForm.getParameters().get("fields");
        Assertions.assertEquals("input[type='password']", outParamFields.get(0).path("selector").asText());
        Assertions.assertEquals("${user.password}", outParamFields.get(0).path("value").asText());
        Assertions.assertEquals("#password", outParamFields.get(1).path("selector").asText());
        Assertions.assertEquals("old[REDACTED]", outParamFields.get(1).path("value").asText());

        // 3. NAVIGATE target remains non-selector so URL credentials still scrub
        final Action navAction = new Action(
            "NAVIGATE",
            "https://alice:password@example.com/login",
            List.of("https://alice:password@example.com/login"),
            "",
            ""
        );
        final Action scrubbedNav = sanitizer.sanitizeSensitiveOnly(navAction, sessionData);
        Assertions.assertEquals("https://alice:${user.password}@example.com/login", scrubbedNav.getTarget());
        Assertions.assertEquals("https://alice:${user.password}@example.com/login", scrubbedNav.getValue());
    }

    @Test
    public void testLiteralFallbackParameterizesWholeRegionTextMatcherAfterDataValueConsumesBudget()
    {
        final ObjectMapper mapper = new ObjectMapper();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("productName", "Running Shoes", false);
        sessionData.putDynamic("searchTerm", "table", false);

        final PlaybookStep cartStep = new PlaybookStep("Verify \"${productName}\" is listed in the cart");
        final SanitizationContext cartCtx = SanitizationContext.forStep(cartStep, sessionData);
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        // 1. Both Action and ToolCall with literal TEXT_MATCHER + expectedText under budget=1
        final Action literalCartAction = new Action(
            "ASSERT_TEXT",
            ".cart-item:has-text('Running Shoes')",
            List.of("Running Shoes"),
            "Verified Running Shoes",
            ""
        );
        final Action sanitizedCartAction = sanitizer.sanitize(literalCartAction, cartCtx);
        Assertions.assertEquals(".cart-item:has-text('${productName}')", sanitizedCartAction.getTarget(),
            "Whole-region TEXT_MATCHER selector must stay parameterized for replay when DATA_VALUE consumed budget=1");
        Assertions.assertEquals("${productName}", sanitizedCartAction.getValue());

        final ToolCall literalCartCall = new ToolCall(
            "c-cart-lit",
            "assert_text",
            mapper.createObjectNode()
                .put("selector", ".cart-item:has-text('Running Shoes')")
                .put("expectedText", "Running Shoes")
        );
        final ToolCall sanitizedCartCall = sanitizer.sanitizeToolCall(literalCartCall, cartCtx);
        Assertions.assertEquals(".cart-item:has-text('${productName}')", sanitizedCartCall.arguments().path("selector").asText());
        Assertions.assertEquals("${productName}", sanitizedCartCall.arguments().path("expectedText").asText());

        // 2. Mixed: expectedText already parameterized, selector literal
        final ToolCall mixedCall = new ToolCall(
            "c-cart-mix",
            "assert_text",
            mapper.createObjectNode()
                .put("selector", ".cart-item:has-text('Running Shoes')")
                .put("expectedText", "${productName}")
        );
        final ToolCall sanitizedMixed = sanitizer.sanitizeToolCall(mixedCall, cartCtx);
        Assertions.assertEquals(".cart-item:has-text('${productName}')", sanitizedMixed.arguments().path("selector").asText());

        // 3. Double matcher inside single selector still allows at most 1 replacement
        final ToolCall doubleMatcherCall = new ToolCall(
            "c-cart-dup",
            "assert_text",
            mapper.createObjectNode()
                .put("selector", "div:has-text('Running Shoes') span:has-text('Running Shoes')")
                .put("expectedText", "Running Shoes")
        );
        final ToolCall sanitizedDouble = sanitizer.sanitizeToolCall(doubleMatcherCall, cartCtx);
        Assertions.assertEquals(
            "div:has-text('${productName}') span:has-text('Running Shoes')",
            sanitizedDouble.arguments().path("selector").asText(),
            "Whole-region allowance must permit at most 1 match per budget unit inside a selector"
        );

        // 4. Selector already containing ${productName} must not parameterize an additional literal matcher
        final ToolCall alreadyParamSelector = new ToolCall(
            "c-cart-already",
            "assert_text",
            mapper.createObjectNode()
                .put("selector", "div:has-text('${productName}') span:has-text('Running Shoes')")
                .put("expectedText", "${productName}")
        );
        Assertions.assertEquals(
            "div:has-text('${productName}') span:has-text('Running Shoes')",
            sanitizer.sanitizeToolCall(alreadyParamSelector, cartCtx).arguments().path("selector").asText()
        );

        // 5. Partial label inside TEXT_MATCHER must stay literal after budget is consumed
        final PlaybookStep fillStep = new PlaybookStep("Enter \"${searchTerm}\"");
        final SanitizationContext fillCtx = SanitizationContext.forStep(fillStep, sessionData);
        final ToolCall partialLabelCall = new ToolCall(
            "c-partial",
            "fill",
            mapper.createObjectNode()
                .put("selector", ".card:has-text('Data table') input")
                .put("text", "table")
        );
        final ToolCall sanitizedPartial = sanitizer.sanitizeToolCall(partialLabelCall, fillCtx);
        Assertions.assertEquals(".card:has-text('Data table') input", sanitizedPartial.arguments().path("selector").asText());
        Assertions.assertEquals("${searchTerm}", sanitizedPartial.arguments().path("text").asText());

        // 6. Non-text-assertion tool calls (e.g., fill) must NOT use whole-region selector fallback after data budget is consumed
        final ToolCall exactFillCall = new ToolCall(
            "c-fill-exact",
            "fill",
            mapper.createObjectNode()
                .put("selector", "button:has-text('table')")
                .put("text", "table")
        );
        final ToolCall sanitizedExactFill = sanitizer.sanitizeToolCall(exactFillCall, fillCtx);
        Assertions.assertEquals("button:has-text('table')", sanitizedExactFill.arguments().path("selector").asText());
        Assertions.assertEquals("${searchTerm}", sanitizedExactFill.arguments().path("text").asText());
    }
}
