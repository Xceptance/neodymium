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
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.action.LocatorCandidate;
import org.neodymium.ai.model.DomFeatureVector;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.prompt.DefaultActionSanitizer;
import org.neodymium.ai.prompt.SanitizationContext;
import org.neodymium.ai.tool.ToolCall;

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
        action.setFrame("iframe[name='Neodymium'] >>> #secretPassword123");

        final Action scrubbed = sanitizer.sanitizeSensitiveOnly(action, sessionData);

        Assertions.assertEquals("Neodymium and ${user.password}", scrubbed.getValues().get(0));
        Assertions.assertEquals("Type Neodymium and ${user.password}", scrubbed.getDescription());
        Assertions.assertEquals("Reasoning with ${user.password}", scrubbed.getReasoning());
        Assertions.assertEquals("Enter Neodymium and ${user.password}", scrubbed.getSubStepInstruction());
        Assertions.assertEquals("iframe[name='Neodymium'] >>> #${user.password}", scrubbed.getFrame());
        Assertions.assertTrue(scrubbed.isRegex(), "Regex flag must be preserved");
        Assertions.assertTrue(scrubbed.isNegated(), "Negated flag must be preserved");
        Assertions.assertTrue(scrubbed.isHealed(), "Healed flag must be preserved");
        Assertions.assertEquals("#old-pwd", scrubbed.getExpectedTarget(), "ExpectedTarget must be preserved");
        Assertions.assertEquals(2, scrubbed.getSubStepIndex(), "SubStepIndex must be preserved");
    }

    @Test
    public void testStepScopedIssue487ProtectsCssTagsSubstringsNumericIdsAndRedactsSecretsSafely()
    {
        final String prevTimeout = System.getProperty("neodymium.selenide.timeout");
        System.setProperty("neodymium.selenide.timeout", "3000");
        try
        {
            final SessionData sessionData = new SessionData();
            sessionData.putDynamic("searchTerm", "table", false);
            sessionData.putDynamic("secret.pin", "9017", true);
            sessionData.putDynamic("random", "3000", false);

            final PlaybookStep step5 = new PlaybookStep("Assert that .products table shows \"Editable\"");
            final SanitizationContext ctx5 = SanitizationContext.forStep(step5, sessionData);
            final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

            final Action editableAction = new Action(
                "ASSERT_TEXT",
                ".products table #state-cell",
                List.of("Editable"),
                "Verify table shows Editable",
                "Reasoning");
            final Action sanitized5 = sanitizer.sanitize(editableAction, sessionData, ctx5);
            Assertions.assertEquals(".products table #state-cell", sanitized5.getTarget());
            Assertions.assertEquals("Editable", sanitized5.getValues().get(0));
            Assertions.assertEquals("Verify table shows Editable", sanitized5.getDescription());

            final PlaybookStep step6 = new PlaybookStep("Assert that order \"82901749\" and code \"82743000\" stay literal");
            final SanitizationContext ctx6 = SanitizationContext.forStep(step6, sessionData);
            final Action numAction = new Action("ASSERT_TEXT", ".products table #order-id", List.of("82901749"), "Order 82901749 vs PIN 9017", "");
            final Action codeAction = new Action("ASSERT_TEXT", ".products table #code-id", List.of("82743000"), "Code 82743000", "");

            final Action sanitizedNum = sanitizer.sanitize(numAction, sessionData, ctx6);
            final Action sanitizedCode = sanitizer.sanitize(codeAction, sessionData, ctx6);
            Assertions.assertEquals("82901749", sanitizedNum.getValues().get(0));
            Assertions.assertEquals("Order 82901749 vs PIN [REDACTED]", sanitizedNum.getDescription(),
                "Standalone unreferenced secret must be one-way redacted to [REDACTED], never parameterized");
            Assertions.assertEquals("82743000", sanitizedCode.getValues().get(0));
            Assertions.assertFalse(sanitizedCode.getDescription().contains("${random}"));
            Assertions.assertFalse(sanitizedCode.getDescription().contains("${neodymium."));

            // Step WITH ${searchTerm} parameterizes literal "table" in DATA while keeping .products table & Editable intact
            final PlaybookStep searchStep = new PlaybookStep("Enter \"${searchTerm}\" and check \".products table\"");
            searchStep.setRawInstruction(searchStep.getInstruction());
            final SanitizationContext searchCtx = SanitizationContext.forStep(searchStep, sessionData);
            final Action searchAction = new Action(
                "ASSERT_TEXT",
                ".products table #search-echo",
                List.of("table"),
                "Verify table Editable vs table",
                "Reasoning");
            final Action sanitizedSearch = sanitizer.sanitize(searchAction, sessionData, searchCtx);
            Assertions.assertEquals(".products table #search-echo", sanitizedSearch.getTarget());
            Assertions.assertEquals("${searchTerm}", sanitizedSearch.getValues().get(0));
        }
        finally
        {
            if (prevTimeout == null)
            {
                System.clearProperty("neodymium.selenide.timeout");
            }
            else
            {
                System.setProperty("neodymium.selenide.timeout", prevTimeout);
            }
        }
    }

    @Test
    public void testStepScopedFillFormBranchAndQuotedSpanSelectorSymmetry()
    {
        final ObjectMapper mapper = new ObjectMapper();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("productName", "Running Shoes", false);
        sessionData.putDynamic("searchTerm", "table", false);

        final PlaybookStep step = new PlaybookStep("Verify \"${productName}\" is in cart");
        step.setRawInstruction(step.getInstruction());
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();

        // Exact quoted span inside selector parameterized while partial attribute substring is untouched
        final ObjectNode assertArgs = mapper.createObjectNode()
            .put("selector", ".cart-item:has-text('Running Shoes')")
            .put("expectedText", "Running Shoes");
        final ToolCall assertCall = new ToolCall("a1", "assert_text", assertArgs);
        final Action mappedAssert = Action.fromToolCall(assertCall);

        final ToolCall sanitizedCall = sanitizer.sanitizeToolCall(assertCall, sessionData, ctx);
        final Action sanitizedAction = sanitizer.sanitize(mappedAssert, sessionData, ctx);
        Assertions.assertEquals(".cart-item:has-text('${productName}')", sanitizedCall.arguments().path("selector").asText());
        Assertions.assertEquals("${productName}", sanitizedCall.arguments().path("expectedText").asText());
        Assertions.assertEquals(".cart-item:has-text('${productName}')", sanitizedAction.getTarget());
        Assertions.assertEquals("${productName}", sanitizedAction.getValue());
        Assertions.assertEquals(".cart-item:has-text('${productName}')",
            sanitizedAction.getToolCall().arguments().path("selector").asText());

        // Partial substring inside quoted attribute must NOT be corrupted (only whole span matches)
        final Action partialAttrAction = new Action("CLICK", "[data-table='products-table']", "");
        final PlaybookStep termStep = new PlaybookStep("Use \"${searchTerm}\"");
        termStep.setRawInstruction(termStep.getInstruction());
        Assertions.assertEquals("[data-table='products-table']",
            sanitizer.sanitize(partialAttrAction, sessionData, SanitizationContext.forStep(termStep, sessionData)).getTarget());

        // FILL_FORM Action parameters.fields, value, and toolCall all stay synchronized
        final ObjectNode formArgs = mapper.createObjectNode();
        final ArrayNode fields = formArgs.putArray("fields");
        fields.addObject().put("selector", "#product").put("value", "Running Shoes");
        final Action formAction = Action.fromToolCall(new ToolCall("ff1", "fill_form", formArgs));
        final Action sanitizedForm = sanitizer.sanitize(formAction, sessionData, ctx);
        Assertions.assertTrue(sanitizedForm.getValue().contains("${productName}"));
        Assertions.assertTrue(String.valueOf(sanitizedForm.getParameters().get("fields")).contains("${productName}"));
        Assertions.assertEquals("${productName}",
            sanitizedForm.getToolCall().arguments().path("fields").get(0).path("value").asText());

        // Branch with serialized Action carrying embedded toolCall
        final Action nestedAction = Action.fromToolCall(new ToolCall("n1", "click",
            mapper.createObjectNode().put("selector", ".cart-item:has-text('Running Shoes')")));
        final ObjectNode branchArgs = mapper.createObjectNode();
        branchArgs.putArray("then").add(mapper.valueToTree(nestedAction));
        final ToolCall sanitizedBranch = sanitizer.sanitizeToolCall(new ToolCall("b1", "branch", branchArgs), sessionData, ctx);
        final JsonNode thenNode = sanitizedBranch.arguments().path("then").get(0);
        Assertions.assertEquals(".cart-item:has-text('${productName}')", thenNode.path("target").asText());
        Assertions.assertEquals(".cart-item:has-text('${productName}')",
            thenNode.path("toolCall").path("arguments").path("selector").asText());
    }

    @Test
    public void testShortProseAndSelectorFloorWithRedactOnlySecrets()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "table", false);
        sessionData.putDynamic("qty", "1", false);
        sessionData.putDynamic("boxQty", "2", false);
        sessionData.putDynamic("pin", "9017", true);
        sessionData.putDynamic("shortPin", "1", true);
        sessionData.putDynamic("flagSecret", "true", true);
        final PlaybookStep step = new PlaybookStep("The \"${searchTerm}\" fits the desk");
        step.setRawInstruction(step.getInstruction());

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
        final String sanitized = sanitizer.sanitizeText(
            "The ${searchTerm} fits the desk",
            sessionData,
            SanitizationContext.forStep(step, sessionData));
        Assertions.assertEquals("The ${searchTerm} fits the desk", sanitized);

        // Prose floor enforces len >= 4 for non-sensitive vars while still redacting unreferenced real secrets (and sparing '1'/'true')
        final PlaybookStep qtyStep = new PlaybookStep("Verify ${qty} item");
        qtyStep.setRawInstruction(qtyStep.getInstruction());
        final String sanitizedProse = sanitizer.sanitizeText(
            "Step 1 verified true with leaked pin 9017",
            sessionData,
            SanitizationContext.forStep(qtyStep, sessionData));
        Assertions.assertEquals("Step 1 verified true with leaked pin [REDACTED]", sanitizedProse);

        // Quoted selector value span and DATA field parameterize explicit short var, while unquoted selector keeps structural token literal
        final PlaybookStep boxStep = new PlaybookStep("Enter ${boxQty} in the box");
        boxStep.setRawInstruction(boxStep.getInstruction());
        final SanitizationContext boxCtx = SanitizationContext.forStep(boxStep, sessionData);
        final ObjectMapper mapper = new ObjectMapper();
        final ToolCall unquotedSelectorCall = new ToolCall("c0", "click", mapper.createObjectNode()
            .put("selector", "div > span.item2"));
        final ToolCall clickCall = new ToolCall("c1", "click", mapper.createObjectNode()
            .put("selector", "label:has-text('2')"));
        final ToolCall fillCall = new ToolCall("f1", "fill", mapper.createObjectNode()
            .put("selector", "#qty")
            .put("text", "2"));
        Assertions.assertEquals("div > span.item2",
            sanitizer.sanitizeToolCall(unquotedSelectorCall, sessionData, boxCtx).arguments().path("selector").asText());
        Assertions.assertEquals("label:has-text('${boxQty}')",
            sanitizer.sanitizeToolCall(clickCall, sessionData, boxCtx).arguments().path("selector").asText());
        Assertions.assertEquals("${boxQty}",
            sanitizer.sanitizeToolCall(fillCall, sessionData, boxCtx).arguments().path("text").asText());
    }

    @Test
    public void testSkipSecretScrubbingDelimitedCompoundStoreRedactionNavigateSubStepAndTieBreak()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("prefix", "USR", false);
        sessionData.putDynamic("secretPin", "9017", true);
        sessionData.putDynamic("aaa_label", "SharedSecret99", false);
        sessionData.putDynamic("user.password", "SharedSecret99", true);
        sessionData.putStored("apiSecret", "TopSecret999", true);

        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
        final ObjectMapper mapper = new ObjectMapper();

        // SKIP field scrubs secret without corrupting normal state enums; percent-encoded %3DSecret scrubs cleanly
        final PlaybookStep adjStep = new PlaybookStep("Enter \"${prefix}-${secretPin}\" and check sub");
        adjStep.setRawInstruction("Enter \"${prefix}-${secretPin}\" and check sub");
        final SanitizationContext adjCtx = SanitizationContext.forStep(adjStep, sessionData);
        final ToolCall attrWithSecret = new ToolCall("s1", "assert_attribute", mapper.createObjectNode()
            .put("selector", "#x")
            .put("attribute", "TopSecret999")
            .put("value", "https://cb.example/?token%3DSharedSecret99"));
        final ToolCall scrubbedAttr = sanitizer.sanitizeToolCall(attrWithSecret, sessionData, adjCtx);
        Assertions.assertEquals("${apiSecret}", scrubbedAttr.arguments().path("attribute").asText());
        Assertions.assertEquals("https://cb.example/?token%3D[REDACTED]", scrubbedAttr.arguments().path("value").asText());

        // Delimited compound placeholders ${prefix}-${secretPin} sanitize cleanly
        final ToolCall adjCall = new ToolCall("a1", "fill", mapper.createObjectNode().put("selector", "#code").put("text", "USR-9017"));
        Assertions.assertEquals("${prefix}-${secretPin}", sanitizer.sanitizeToolCall(adjCall, sessionData, adjCtx).arguments().path("text").asText());

        // Unreferenced compound token respects alnum boundaries (adjacent USR9017 stays literal, while delimited USR-9017 redacts -> USR-[REDACTED])
        final SanitizationContext unrefCtx = SanitizationContext.fromInstruction("Click Continue", sessionData);
        final ToolCall unrefAdjacentCall = new ToolCall("a2", "fill", mapper.createObjectNode().put("selector", "#code").put("text", "USR9017"));
        Assertions.assertEquals("USR9017", sanitizer.sanitizeToolCall(unrefAdjacentCall, sessionData, unrefCtx).arguments().path("text").asText());
        final ToolCall unrefDelimitedCall = new ToolCall("a3", "fill", mapper.createObjectNode().put("selector", "#code").put("text", "USR-9017"));
        Assertions.assertEquals("USR-[REDACTED]", sanitizer.sanitizeToolCall(unrefDelimitedCall, sessionData, unrefCtx).arguments().path("text").asText());

        // H4: Sensitive STORE action/toolCall redacts secret value instead of keeping plaintext
        final Action storeAct = new Action("STORE", "", List.of("apiSecret", "TopSecret999"), "Store TopSecret999 as apiSecret", "");
        final Action sanitizedStore = sanitizer.sanitize(storeAct, sessionData, adjCtx);
        Assertions.assertEquals("[REDACTED]", sanitizedStore.getValues().get(1));
        Assertions.assertFalse(sanitizedStore.getDescription().contains("TopSecret999"));

        // H5: propagateNavigateTargetIfMissing preserves subStepIndex and subStepInstruction
        final Action navAct = new Action("NAVIGATE", "", List.of("https://example.com/${prefix}"), "Open", "");
        navAct.setSubStepIndex(2);
        navAct.setSubStepInstruction("Open sub");
        final Action sanitizedNav = sanitizer.sanitize(navAct, sessionData, adjCtx);
        Assertions.assertEquals(2, sanitizedNav.getSubStepIndex());
        Assertions.assertEquals("Open sub", sanitizedNav.getSubStepInstruction());

        // H7: Sensitive variable wins tie-break over non-sensitive alphabetical key
        final Action tieAct = new Action("TYPE", "#pwd", List.of("SharedSecret99"), "Type pwd", "");
        Assertions.assertEquals("${user.password}", sanitizer.sanitize(tieAct, sessionData).getValue());

        // H7: 2-arg sanitize honors subStepInstruction template
        final Action subTemplateAct = new Action("TYPE", "#code", List.of("USR-9017"), "Type code", "");
        subTemplateAct.setStepInstruction("Substeps begining with USR-9017 ${prefix}");
        subTemplateAct.setSubStepInstruction("Enter \"${prefix}-${secretPin}\"");
        Assertions.assertEquals("${prefix}-${secretPin}", sanitizer.sanitize(subTemplateAct, sessionData).getValue());

        // H1: compound allowed var embedding secret protects SKIP/SELECTOR and keeps standalone secret in redactOnlySecrets
        sessionData.putDynamic("apiPass", "EmbedSecret!", true);
        sessionData.putDynamic("loginUrl", "https://user:${apiPass}@host/app", false);
        final PlaybookStep urlStep = new PlaybookStep("Open ${loginUrl}");
        urlStep.setRawInstruction("Open ${loginUrl}");
        final SanitizationContext urlCtx = SanitizationContext.forStep(urlStep, sessionData);
        final ToolCall navWithEmbedded = new ToolCall("n1", "navigate", mapper.createObjectNode()
            .put("url", "https://user:EmbedSecret!@host/app")
            .put("note", "Redirect lost EmbedSecret!"));
        final ToolCall scrubbedNav = sanitizer.sanitizeToolCall(navWithEmbedded, sessionData, urlCtx);
        Assertions.assertEquals("${loginUrl}", scrubbedNav.arguments().path("url").asText());
        Assertions.assertEquals("Redirect lost [REDACTED]", scrubbedNav.arguments().path("note").asText());
        final ToolCall skipAttrWithLogin = new ToolCall("sa1", "assert_attribute", mapper.createObjectNode()
            .put("selector", "#https://user:EmbedSecret!@host/app")
            .put("attribute", "https://user:EmbedSecret!@host/app"));
        final ToolCall scrubbedSkip = sanitizer.sanitizeToolCall(skipAttrWithLogin, sessionData, urlCtx);
        Assertions.assertEquals("#${loginUrl}", scrubbedSkip.arguments().path("selector").asText());
        Assertions.assertEquals("${loginUrl}", scrubbedSkip.arguments().path("attribute").asText());

        // H7: sanitizeSensitiveOnly honors alnum boundaries, short/boolean guards, and redacts sensitive STORE values
        sessionData.putDynamic("shortPin", "1", true);
        sessionData.putDynamic("flagSecret", "true", true);
        final Action sensOnlyAct = new Action("ASSERT_TEXT", "#order-901749", List.of("82901749"), "Step #item1-input true 82901749", "");
        sensOnlyAct.setFrame("#item1-input");
        final Action sensOnlyResult = sanitizer.sanitizeSensitiveOnly(sensOnlyAct, sessionData);
        Assertions.assertEquals("#order-901749", sensOnlyResult.getTarget());
        Assertions.assertEquals("82901749", sensOnlyResult.getValue());
        Assertions.assertEquals("Step #item1-input true 82901749", sensOnlyResult.getDescription());
        Assertions.assertEquals("#item1-input", sensOnlyResult.getFrame());
        final Action storeSensOnly = sanitizer.sanitizeSensitiveOnly(
            new Action("STORE", "", List.of("apiSecret", "TopSecret999"), "Store TopSecret999", ""), sessionData);
        Assertions.assertEquals("[REDACTED]", storeSensOnly.getValues().get(1));

        // L4: Pre-execution STORE with sensitive key not yet in SessionData redacts value
        final Action preStoreAct = new Action("STORE", "", List.of("fresh.password", "FreshSecret99"), "Store", "");
        Assertions.assertEquals("[REDACTED]", sanitizer.sanitize(preStoreAct, sessionData, adjCtx).getValues().get(1));

        // L5: Double-encoded %253D delimiter allowed on left, trailing %41 encoded alnum blocked on right
        Assertions.assertEquals("https://cb.example/?q%253D${user.password}",
            sanitizer.sanitizeText("https://cb.example/?q%253DSharedSecret99", sessionData));
        Assertions.assertEquals("tokenSharedSecret99%41",
            sanitizer.sanitizeText("tokenSharedSecret99%41", sessionData));
        sessionData.putDynamic("searchTerm", "table", false);
        Assertions.assertEquals("table%41",
            sanitizer.sanitizeText("table%41", sessionData, SanitizationContext.fromInstruction("Search ${searchTerm}", sessionData)));

        // L5: 2-arg sanitize ignores synthetic 'Substeps begining with ...' stepInstruction
        final Action synthOnlyAct = new Action("ASSERT_TEXT", "#order", List.of("82743000"), "Order", "");
        sessionData.putDynamic("random", "3000", false);
        synthOnlyAct.setStepInstruction("Substeps begining with ${random}");
        Assertions.assertEquals("82743000", sanitizer.sanitize(synthOnlyAct, sessionData).getValue());

        // Pass 3 H1: Stored short/boolean non-sensitive variables must NOT corrupt unrelated steps
        final SessionData h1Data = new SessionData();
        h1Data.putStored("itemCount", "1", false);
        h1Data.putStored("flag", "true", false);
        final PlaybookStep unrelatedStep = new PlaybookStep("Navigate to https://shop.test/page/1 and type \"1\" into #qty");
        unrelatedStep.setRawInstruction(unrelatedStep.getInstruction());
        final SanitizationContext unrelatedCtx = SanitizationContext.forStep(unrelatedStep, h1Data);
        final Action navUnrelated = sanitizer.sanitize(
            new Action("NAVIGATE", "https://shop.test/page/1", List.of("https://shop.test/page/1"), "Open true", ""),
            h1Data, unrelatedCtx);
        Assertions.assertEquals("https://shop.test/page/1", navUnrelated.getTarget());
        Assertions.assertEquals("https://shop.test/page/1", navUnrelated.getValue());
        Assertions.assertEquals("Open true", navUnrelated.getDescription());
        final Action typeUnrelated = sanitizer.sanitize(
            new Action("TYPE", "#qty", List.of("1"), "Type 1", ""), h1Data, unrelatedCtx);
        Assertions.assertEquals("1", typeUnrelated.getValue());
        final Action clickUnrelated = sanitizer.sanitize(
            new Action("CLICK", "a:has-text('1')", List.of(), "Click true", ""), h1Data, unrelatedCtx);
        Assertions.assertEquals("a:has-text('1')", clickUnrelated.getTarget());
        final PlaybookStep explicitCountStep = new PlaybookStep("Verify count is ${itemCount}");
        explicitCountStep.setRawInstruction(explicitCountStep.getInstruction());
        Assertions.assertEquals("${itemCount}",
            sanitizer.sanitize(new Action("TYPE", "#qty", List.of("1"), "Count", ""),
                h1Data, SanitizationContext.forStep(explicitCountStep, h1Data)).getValue());

        // Pass 3 H2: All 4 sensitive STORE leak paths closed
        // H2.1: sanitizeSensitiveOnly with empty rawSensitiveData still redacts pre-execution STORE
        final SessionData emptySensData = new SessionData();
        final Action freshStoreAct = new Action("STORE", "", List.of("fresh.password", "FreshSecret99"), "Store", "");
        Assertions.assertEquals("[REDACTED]", sanitizer.sanitizeSensitiveOnly(freshStoreAct, emptySensData).getValues().get(1));
        final ToolCall freshStoreCall = new ToolCall("fs1", "store",
            mapper.createObjectNode().put("variableName", "fresh.password").put("value", "FreshSecret99"));
        Assertions.assertEquals("[REDACTED]",
            sanitizer.sanitizeSensitiveOnly(freshStoreCall, emptySensData).arguments().path("value").asText());
        // H2.2: Composite or ${-containing STORE literal redacts instead of leaking RawSecret99 / MyP@ss${123}
        final SessionData storeCompData = new SessionData();
        storeCompData.putDynamic("suffix", "2026", false);
        final PlaybookStep emptyStep = new PlaybookStep("Store credential");
        final SanitizationContext storeCompCtx = SanitizationContext.forStep(emptyStep, storeCompData);
        Assertions.assertEquals("[REDACTED]",
            sanitizer.sanitize(new Action("STORE", "", List.of("fresh.password", "RawSecret99-${suffix}"), "Store", ""),
                storeCompData, storeCompCtx).getValues().get(1));
        Assertions.assertEquals("[REDACTED]",
            sanitizer.sanitize(new Action("STORE", "", List.of("fresh.password", "MyP@ss${123}"), "Store", ""),
                storeCompData, storeCompCtx).getValues().get(1));
        // Pure existing placeholder in STORE is preserved
        Assertions.assertEquals("${suffix}",
            sanitizer.sanitize(new Action("STORE", "", List.of("fresh.password", "${suffix}"), "Store", ""),
                storeCompData, storeCompCtx).getValues().get(1));
        // H2.3: Overwrite of existing sensitive key still redacts new plaintext value
        storeCompData.putStored("apiSecret", "OldSecret111", true);
        Assertions.assertEquals("[REDACTED]",
            sanitizer.sanitize(new Action("STORE", "", List.of("apiSecret", "BrandNewSecret222"), "Store", ""),
                storeCompData, SanitizationContext.forStep(emptyStep, storeCompData)).getValues().get(1));
        // H2.4: Non-sensitive STORE capturing value equal to an unreferenced session secret still redacts secret
        final SessionData shadowData = new SessionData();
        shadowData.putDynamic("apiPass", "EmbedSecret!", true);
        shadowData.putStored("capturedText", "EmbedSecret!", false);
        final SanitizationContext shadowCtx = SanitizationContext.forStep(emptyStep, shadowData);
        final Action shadowStoreAct = sanitizer.sanitize(
            new Action("STORE", "", List.of("capturedText", "EmbedSecret!"), "Store EmbedSecret!", ""), shadowData, shadowCtx);
        Assertions.assertEquals("[REDACTED]", shadowStoreAct.getValues().get(1));
        Assertions.assertEquals("Store [REDACTED]", shadowStoreAct.getDescription());
        Assertions.assertEquals("[REDACTED]",
            sanitizer.sanitizeSecretsOnly(
                new Action("STORE", "", List.of("capturedText", "EmbedSecret!"), "Store EmbedSecret!", ""),
                shadowData, shadowCtx).getValues().get(1));

        // Pass 3 M7 & L5 & L8: Unscoped short/boolean secrets, non-ASCII hex, isolated %41/%2541 on secret, direct sanitizeSecretsOnly*
        final SessionData shortSensData = new SessionData();
        shortSensData.putDynamic("shortPin", "1", true);
        shortSensData.putDynamic("flagSecret", "true", true);
        shortSensData.putDynamic("user.password", "SharedSecret99", true);
        shortSensData.putDynamic("searchTerm", "table", false);
        Assertions.assertEquals("Step 1 is true", sanitizer.sanitizeText("Step 1 is true", shortSensData));
        Assertions.assertEquals("SharedSecret99%41", sanitizer.sanitizeText("SharedSecret99%41", shortSensData));
        Assertions.assertEquals("SharedSecret99%2541", sanitizer.sanitizeText("SharedSecret99%2541", shortSensData));
        Assertions.assertEquals("https://cb.example/?q%\u0663DSharedSecret99",
            sanitizer.sanitizeText("https://cb.example/?q%\u0663DSharedSecret99", shortSensData));

        final PlaybookStep passStep = new PlaybookStep("Enter ${user.password} and search ${searchTerm}");
        passStep.setRawInstruction(passStep.getInstruction());
        final SanitizationContext passCtx = SanitizationContext.forStep(passStep, sessionData);
        Assertions.assertEquals("pw=${user.password} pin=[REDACTED] lit=table",
            sanitizer.sanitizeSecretsOnlyText("pw=SharedSecret99 pin=9017 lit=table", sessionData, passCtx));
        final ToolCall secOnlyTc = sanitizer.sanitizeSecretsOnly(
            new ToolCall("so1", "fill", mapper.createObjectNode().put("selector", "#p").put("text", "SharedSecret99 9017 table")),
            sessionData, passCtx);
        Assertions.assertEquals("${user.password} [REDACTED] table", secOnlyTc.arguments().path("text").asText());
        final DomFeatureVector vec = new DomFeatureVector(
            "table", "SharedSecret99 9017 table", Set.of("table"),
            Map.of("role", "9017", "data-ok", "table"), "table", "9017", "table", 0, 0, 0, 10, 10);
        final DomFeatureVector scrubbedVec = sanitizer.sanitizeDomFeatureVector(vec, sessionData, passCtx);
        Assertions.assertEquals("${user.password} [REDACTED] table", scrubbedVec.getText());
        Assertions.assertEquals("[REDACTED]", scrubbedVec.getAttributes().get("role"));
        Assertions.assertEquals("table", scrubbedVec.getAttributes().get("data-ok"));
        Assertions.assertEquals("[REDACTED]", scrubbedVec.getAccessibleName());
        Assertions.assertEquals("table", scrubbedVec.getTag());
        Assertions.assertEquals("table", scrubbedVec.getRole());
    }

    @Test
    public void testFromTemplatesStoreGatingSiblingLiteralBoundaryAndPercentEncoding()
    {
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
        final ObjectMapper mapper = new ObjectMapper();

        // Pass 4 H2: Non-sensitive stored value collision does NOT suppress redaction of colliding unreferenced secret in fromTemplates
        final SessionData h2Data = new SessionData();
        h2Data.putDynamic("unreferencedSecret", "9017", true);
        h2Data.putStored("storedOrderCode", "9017", false);
        final SanitizationContext fromTpl = SanitizationContext.fromTemplates(List.of("Verify header"), h2Data, true);
        Assertions.assertEquals("Token [REDACTED]", sanitizer.sanitizeText("Token 9017", h2Data, fromTpl));
        Assertions.assertEquals("Token [REDACTED]", sanitizer.sanitizeSecretsOnlyText("Token 9017", h2Data, fromTpl));

        // Pass 4 M2: Short/boolean sensitive STORE target must not corrupt matching structural attributes while non-short pin is redacted
        final SessionData m2Data = new SessionData();
        m2Data.putStored("flagPin", "true", true);
        m2Data.putStored("okPin", "ok", true);
        m2Data.putStored("pin", "9017", true);
        final SanitizationContext m2Ctx = SanitizationContext.fromInstruction("Store values", m2Data);
        final ToolCall flagStore = new ToolCall("m2-1", "store", mapper.createObjectNode()
            .put("variableName", "flagPin").put("selector", "div[data-enabled='true']"));
        final ToolCall okStore = new ToolCall("m2-2", "store", mapper.createObjectNode()
            .put("variableName", "okPin").put("selector", "div[data-status='ok']"));
        final ToolCall pinStore = new ToolCall("m2-3", "store", mapper.createObjectNode()
            .put("variableName", "pin").put("selector", "div[data-pin='x-9017']"));
        Assertions.assertEquals("div[data-enabled='true']",
            sanitizer.sanitizeToolCall(flagStore, m2Data, m2Ctx).arguments().path("selector").asText());
        Assertions.assertEquals("div[data-status='ok']",
            sanitizer.sanitizeToolCall(okStore, m2Data, m2Ctx).arguments().path("selector").asText());
        Assertions.assertEquals("div[data-pin='x-[REDACTED]']",
            sanitizer.sanitizeToolCall(pinStore, m2Data, m2Ctx).arguments().path("selector").asText());

        // Pass 4 M3: Pre-exec / post-overwrite store sibling fields redact storeLiteralValue even after overwrite
        final SessionData m3Data = new SessionData();
        m3Data.putStored("pin", "4321", true);
        final SanitizationContext m3Ctx = SanitizationContext.fromInstruction("Store ${pin}", m3Data);
        final ToolCall preExecStore = new ToolCall("st-1", "store", mapper.createObjectNode()
            .put("variableName", "pin")
            .put("value", "9017")
            .put("selector", "#pin-9017-field"));
        final ToolCall preExecSanitized = sanitizer.sanitizeToolCall(preExecStore, m3Data, m3Ctx);
        Assertions.assertEquals("#pin-[REDACTED]-field", preExecSanitized.arguments().path("selector").asText());
        Assertions.assertFalse(preExecSanitized.arguments().toString().contains("9017"));

        final ToolCall wrappedStore = new ToolCall("wrap-1", "branch", mapper.createObjectNode()
            .set("then", mapper.createArrayNode().add(mapper.createObjectNode()
                .put("tool", "store")
                .set("arguments", mapper.createObjectNode()
                    .put("variableName", "pin")
                    .put("value", "9017")
                    .put("selector", "#wrap-9017")))));
        final ToolCall wrappedSanitized = sanitizer.sanitizeToolCall(wrappedStore, m3Data, m3Ctx);
        Assertions.assertEquals("#wrap-[REDACTED]",
            wrappedSanitized.arguments().path("then").get(0).path("arguments").path("selector").asText());

        // Pass 4 M4: Bogus ${foo + '9017'} must not skip sanitization of 9017 inside invalid placeholder syntax
        final SessionData m4Data = new SessionData();
        m4Data.putDynamic("secret.pin", "9017", true);
        final SanitizationContext m4Ctx = SanitizationContext.fromInstruction("Click Submit", m4Data);
        Assertions.assertEquals("${foo + '[REDACTED]'} ${secret.pin}",
            sanitizer.sanitizeText("${foo + '9017'} ${secret.pin}", m4Data, m4Ctx));

        // Whitespace-only secret must not corrupt spaces in normal text or tool calls
        final SessionData blankData = new SessionData();
        blankData.putDynamic("blankSec", "    ", true);
        final SanitizationContext blankCtx = SanitizationContext.fromInstruction("Click Continue", blankData);
        Assertions.assertEquals("Order    end", sanitizer.sanitizeText("Order    end", blankData, blankCtx));

        // Percent-encoded %2F and double-encoded %252F are not replaced in URL or prose, while literal &v=... is parameterized
        final SessionData l1Data = new SessionData();
        l1Data.putDynamic("hexPart", "2F", false);
        l1Data.putDynamic("hexLong", "2F_ok", false);
        l1Data.putDynamic("secretNum", "252F", true);
        final SanitizationContext l1Ctx = SanitizationContext.fromInstruction("Open /q=${hexPart} and ${hexLong}", l1Data);
        final ToolCall navL1 = new ToolCall("nav-l1", "navigate", mapper.createObjectNode()
            .put("url", "/search?p=%2F&d=%252F&v=2F"));
        Assertions.assertEquals("/search?p=%2F&d=%252F&v=${hexPart}",
            sanitizer.sanitizeToolCall(navL1, l1Data, l1Ctx).arguments().path("url").asText());
        Assertions.assertEquals("/search?p=%2F_ok&v=${hexLong}",
            sanitizer.sanitizeText("/search?p=%2F_ok&v=2F_ok", l1Data, l1Ctx));
    }

    @Test
    public void testWrappedStoreOuterSiblingAndNonSensitiveStoredCollision()
    {
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
        final ObjectMapper mapper = new ObjectMapper();

        // Regression H2: wrapped store extracts innerStoreLiteralVal before mutating argsObj in place,
        // so outer-wrapper sibling fields (e.g. reasoning) redact overwritten/pre-exec literal secrets too.
        final SessionData h2Data = new SessionData();
        h2Data.putStored("pin", "4321", true);
        final SanitizationContext h2Ctx = SanitizationContext.fromInstruction("Store ${pin}", h2Data);
        final ToolCall wrappedWithOuterReasoning = new ToolCall("wrap-h2", "branch", mapper.createObjectNode()
            .set("then", mapper.createArrayNode().add(mapper.createObjectNode()
                .put("tool", "store")
                .put("reasoning", "Store 9017 into pin")
                .set("arguments", mapper.createObjectNode()
                    .put("variableName", "pin")
                    .put("value", "9017")
                    .put("selector", "#wrap-9017")))));
        final ToolCall sanitizedWrapped = sanitizer.sanitizeToolCall(wrappedWithOuterReasoning, h2Data, h2Ctx);
        final var wrappedNode = sanitizedWrapped.arguments().path("then").get(0);
        Assertions.assertEquals("[REDACTED]", wrappedNode.path("arguments").path("value").asText());
        Assertions.assertEquals("#wrap-[REDACTED]", wrappedNode.path("arguments").path("selector").asText());
        Assertions.assertEquals("Store [REDACTED] into pin", wrappedNode.path("reasoning").asText());

        // Regression H4: colliding non-sensitive stored value must not suppress sensitive storeLiteralValue or rawSensitive redaction
        final SessionData h4Data = new SessionData();
        h4Data.putStored("orderCode", "9017", false);
        final SanitizationContext h4Ctx = SanitizationContext.fromInstruction("Store credential", h4Data);
        final ToolCall storeSecret = new ToolCall("st-h4", "store", mapper.createObjectNode()
            .put("variableName", "fresh.password")
            .put("value", "9017")
            .put("selector", "#pin-9017")
            .put("reasoning", "Store 9017"));
        final ToolCall sanitizedStore = sanitizer.sanitizeToolCall(storeSecret, h4Data, h4Ctx);
        Assertions.assertEquals("#pin-[REDACTED]", sanitizedStore.arguments().path("selector").asText());
        Assertions.assertEquals("Store [REDACTED]", sanitizedStore.arguments().path("reasoning").asText());

        final SessionData secOnlyData = new SessionData();
        secOnlyData.putStored("orderCode", "9017", false);
        secOnlyData.putDynamic("lateSecret", "9017", true);
        final Action otherStoreAct = new Action("STORE", "#box-9017", List.of("otherVar", "otherVar"), "Capture 9017", "");
        final Action scrubbed = sanitizer.sanitizeSecretsOnly(otherStoreAct, secOnlyData,
            SanitizationContext.fromInstruction("Capture other", secOnlyData));
        Assertions.assertEquals("#box-[REDACTED]", scrubbed.getTarget());
        Assertions.assertEquals("Capture [REDACTED]", scrubbed.getDescription());
    }

    @Test
    public void testStoreMetadataRedactionMixedBranchStoreAndUtf8PercentBoundaries()
    {
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
        final ObjectMapper mapper = new ObjectMapper();

        // 1. Overwritten sensitive STORE redacts across domFeatureVector, candidateLocators, and parameters
        final SessionData overwriteData = new SessionData();
        overwriteData.putStored("pin", "4321", true);
        final SanitizationContext overwriteCtx = SanitizationContext.fromInstruction("Store ${pin}", overwriteData);

        final Action storeAct = new Action("STORE", "#pin-9017", List.of("pin", "9017"), "Store 9017", "");
        storeAct.setCandidateLocators(List.of(new LocatorCandidate("#cand-9017", "CSS", 0.9, "Found 9017")));
        storeAct.getParameters().put("note", "9017");
        storeAct.setDomFeatureVector(new DomFeatureVector(
            "input", "9017", Set.of("cls-9017"), Map.of("data-pin", "9017"), "textbox", "9017", "div", 0, 0, 0, 10, 10));

        final Action sanitizedAct = sanitizer.sanitize(storeAct, overwriteData, overwriteCtx);
        Assertions.assertEquals("#pin-[REDACTED]", sanitizedAct.getTarget());
        Assertions.assertEquals("[REDACTED]", sanitizedAct.getValues().get(1));
        Assertions.assertEquals("#cand-[REDACTED]", sanitizedAct.getCandidateLocators().get(0).getLocator());
        Assertions.assertEquals("Found [REDACTED]", sanitizedAct.getCandidateLocators().get(0).getReasoning());
        Assertions.assertEquals("[REDACTED]", sanitizedAct.getParameters().get("note"));
        Assertions.assertEquals("[REDACTED]", sanitizedAct.getDomFeatureVector().getText());
        Assertions.assertEquals("[REDACTED]", sanitizedAct.getDomFeatureVector().getAccessibleName());
        Assertions.assertTrue(sanitizedAct.getDomFeatureVector().getClasses().contains("cls-[REDACTED]"));
        Assertions.assertEquals("[REDACTED]", sanitizedAct.getDomFeatureVector().getAttributes().get("data-pin"));

        // Post-exec STORE must redact own domFeatureVector / candidateLocators to [REDACTED], not circular ${pin}
        overwriteData.putStored("pin", "9017", true);
        final Action postExecSanitized = sanitizer.sanitize(storeAct, overwriteData, overwriteCtx);
        Assertions.assertEquals("[REDACTED]", postExecSanitized.getDomFeatureVector().getText());
        Assertions.assertEquals("#cand-[REDACTED]", postExecSanitized.getCandidateLocators().get(0).getLocator());

        // 2. Mixed flat branch store node with auxiliary parameters object redacts value, selector, parameters, and domFeatureVector
        final ObjectNode mixedStore = mapper.createObjectNode()
            .put("tool", "store")
            .put("variableName", "fresh.password")
            .put("value", "FreshSecret99")
            .put("selector", "#pin-FreshSecret99");
        mixedStore.putObject("parameters").put("note", "FreshSecret99");
        mixedStore.putObject("domFeatureVector").put("text", "FreshSecret99");
        final ToolCall branchCall = new ToolCall("b-mix", "branch", mapper.createObjectNode()
            .set("then", mapper.createArrayNode().add(mixedStore)));

        final ToolCall sanitizedBranch = sanitizer.sanitizeToolCall(branchCall, overwriteData, overwriteCtx);
        final JsonNode branchNode = sanitizedBranch.arguments().path("then").get(0);
        Assertions.assertEquals("[REDACTED]", branchNode.path("value").asText());
        Assertions.assertEquals("#pin-[REDACTED]", branchNode.path("selector").asText());
        Assertions.assertEquals("[REDACTED]", branchNode.path("parameters").path("note").asText());
        Assertions.assertEquals("[REDACTED]", branchNode.path("domFeatureVector").path("text").asText());

        // 3. UTF-8 high percent-encoded bytes (%C3%A9 and %25C3%25A9) must not be corrupted by variable value "C3"
        final SessionData utfData = new SessionData();
        utfData.putDynamic("code", "C3", false);
        final SanitizationContext utfCtx = SanitizationContext.fromInstruction("Open ${code}", utfData);
        final ToolCall utfNav = new ToolCall("u-1", "navigate", mapper.createObjectNode()
            .put("url", "/caf%C3%A9?d=%25C3%25A9&v=C3"));
        Assertions.assertEquals("/caf%C3%A9?d=%25C3%25A9&v=${code}",
            sanitizer.sanitizeToolCall(utfNav, utfData, utfCtx).arguments().path("url").asText());
    }

    @Test
    public void testLiveSpliceUnwindingShortExplicitUrlAndStructuralSelectorEnumGuards()
    {
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
        final ObjectMapper mapper = new ObjectMapper();

        // 1. Mid-alnum unreferenced secret splice from LlmSanitizerHelper unwinds back to literal SKU, while standalone/delimited secrets stay masked
        final SessionData spliceData = new SessionData();
        spliceData.putDynamic("secret.pin", "9017", true);
        spliceData.putDynamic("short.pin", "901", true);
        final SanitizationContext unrefCtx = SanitizationContext.fromInstruction("Verify SKU and click button", spliceData);

        final ToolCall splicedFill = new ToolCall("sp-1", "fill", mapper.createObjectNode()
            .put("selector", "#sku-82${secret.pin}49")
            .put("text", "82${secret.pin}49"));
        final ToolCall unwoundFill = sanitizer.sanitizeToolCall(splicedFill, spliceData, unrefCtx);
        Assertions.assertEquals("#sku-82901749", unwoundFill.arguments().path("selector").asText());
        Assertions.assertEquals("82901749", unwoundFill.arguments().path("text").asText());

        // Short (<4) unreferenced secret splice still unwinds even when candidate list is empty
        final ToolCall shortSpliced = new ToolCall("sp-short", "fill", mapper.createObjectNode()
            .put("selector", "#sku")
            .put("text", "82${short.pin}49"));
        Assertions.assertEquals("8290149",
            sanitizer.sanitizeToolCall(shortSpliced, spliceData, unrefCtx).arguments().path("text").asText());

        // Standalone or delimited unreferenced secret placeholders must NOT be unwound to plaintext
        final ToolCall standaloneUnref = new ToolCall("sp-2", "fill", mapper.createObjectNode()
            .put("selector", "#pin")
            .put("text", "${secret.pin}"));
        Assertions.assertEquals("${secret.pin}",
            sanitizer.sanitizeToolCall(standaloneUnref, spliceData, unrefCtx).arguments().path("text").asText());
        final ToolCall delimitedUnref = new ToolCall("sp-3", "navigate", mapper.createObjectNode()
            .put("url", "https://example.com/?pin=${secret.pin}"));
        Assertions.assertEquals("https://example.com/?pin=${secret.pin}",
            sanitizer.sanitizeToolCall(delimitedUnref, spliceData, unrefCtx).arguments().path("url").asText());

        // Allowed step-scoped secret placeholder inside text remains untouched
        final SanitizationContext allowedPinCtx = SanitizationContext.fromInstruction("Enter ${secret.pin}", spliceData);
        final ToolCall allowedSplice = new ToolCall("sp-4", "fill", mapper.createObjectNode()
            .put("selector", "#sku")
            .put("text", "82${secret.pin}49"));
        Assertions.assertEquals("82${secret.pin}49",
            sanitizer.sanitizeToolCall(allowedSplice, spliceData, allowedPinCtx).arguments().path("text").asText());

        // 2. Short & boolean explicit step variables must not corrupt loopback IPs, authority segments, or multi-number text
        final SessionData shortData = new SessionData();
        shortData.putDynamic("page", "1", false);
        shortData.putDynamic("debug", "true", false);
        shortData.putDynamic("host", "127.0.0.1", false);
        shortData.putDynamic("port", "8080", false);

        final SanitizationContext pageCtx = SanitizationContext.fromInstruction(
            "Open http://127.0.0.1:8080/shop?page=${page} and check Showing ${page}", shortData);
        final ToolCall navExistingPlaceholder = new ToolCall("u-1", "navigate", mapper.createObjectNode()
            .put("url", "http://127.0.0.1:8080/shop?page=${page}"));
        Assertions.assertEquals("http://127.0.0.1:8080/shop?page=${page}",
            sanitizer.sanitizeToolCall(navExistingPlaceholder, shortData, pageCtx).arguments().path("url").asText());

        final ToolCall navResolvedPage = new ToolCall("u-2", "navigate", mapper.createObjectNode()
            .put("url", "http://127.0.0.1:8080/shop?page=1"));
        Assertions.assertEquals("http://127.0.0.1:8080/shop?page=${page}",
            sanitizer.sanitizeToolCall(navResolvedPage, shortData, pageCtx).arguments().path("url").asText());

        final SanitizationContext hostPortCtx = SanitizationContext.fromInstruction(
            "Open http://${host}:${port}/shop", shortData);
        final ToolCall navHostPort = new ToolCall("u-3", "navigate", mapper.createObjectNode()
            .put("url", "http://127.0.0.1:8080/shop"));
        Assertions.assertEquals("http://${host}:${port}/shop",
            sanitizer.sanitizeToolCall(navHostPort, shortData, hostPortCtx).arguments().path("url").asText());

        final ToolCall multiNumAssert = new ToolCall("d-1", "assert_text", mapper.createObjectNode()
            .put("selector", "#summary")
            .put("expectedText", "Showing 1 - 10 of 1 items"));
        Assertions.assertEquals("Showing 1 - 10 of 1 items",
            sanitizer.sanitizeToolCall(multiNumAssert, shortData, pageCtx).arguments().path("expectedText").asText());
        final ToolCall exactPageFill = new ToolCall("d-2", "fill", mapper.createObjectNode()
            .put("selector", "#page")
            .put("text", "1"));
        Assertions.assertEquals("${page}",
            sanitizer.sanitizeToolCall(exactPageFill, shortData, pageCtx).arguments().path("text").asText());

        final SanitizationContext debugCtx = SanitizationContext.fromInstruction("Verify debug=${debug}", shortData);
        final ToolCall debugNav = new ToolCall("b-1", "navigate", mapper.createObjectNode()
            .put("url", "http://localhost:8080/app?active=true&debug=${debug}"));
        Assertions.assertEquals("http://localhost:8080/app?active=true&debug=${debug}",
            sanitizer.sanitizeToolCall(debugNav, shortData, debugCtx).arguments().path("url").asText());
        final ToolCall statusAssert = new ToolCall("b-2", "assert_text", mapper.createObjectNode()
            .put("selector", "#status")
            .put("expectedText", "Status true"));
        Assertions.assertEquals("Status true",
            sanitizer.sanitizeToolCall(statusAssert, shortData, debugCtx).arguments().path("expectedText").asText());
        final ToolCall debugFill = new ToolCall("b-3", "fill", mapper.createObjectNode()
            .put("selector", "#debug")
            .put("text", "true"));
        Assertions.assertEquals("${debug}",
            sanitizer.sanitizeToolCall(debugFill, shortData, debugCtx).arguments().path("text").asText());
        Assertions.assertEquals("Verified true result",
            sanitizer.sanitizeText("Verified true result", shortData, debugCtx));

        // 3. Structural HTML enum attributes remain literal while user-text attributes parameterize cleanly
        final SessionData enumData = new SessionData();
        enumData.putDynamic("submitTerm", "submit", false);
        enumData.putDynamic("searchTerm", "search", false);
        enumData.putDynamic("tableTerm", "table", false);
        enumData.putDynamic("user.password", "password", true);

        final SanitizationContext enumCtx = SanitizationContext.fromInstruction(
            "Use ${submitTerm}, ${searchTerm}, and ${tableTerm}", enumData);
        Assertions.assertEquals("button[type='submit']",
            sanitizer.sanitizeToolCall(
                new ToolCall("e-1", "click", mapper.createObjectNode().put("selector", "button[type='submit']")),
                enumData, enumCtx).arguments().path("selector").asText());
        Assertions.assertEquals("input[type='search']",
            sanitizer.sanitizeToolCall(
                new ToolCall("e-2", "click", mapper.createObjectNode().put("selector", "input[type='search']")),
                enumData, enumCtx).arguments().path("selector").asText());
        Assertions.assertEquals("div[role='table']",
            sanitizer.sanitizeToolCall(
                new ToolCall("e-3", "click", mapper.createObjectNode().put("selector", "div[role='table']")),
                enumData, enumCtx).arguments().path("selector").asText());
        Assertions.assertEquals("input[aria-label='${submitTerm}']",
            sanitizer.sanitizeToolCall(
                new ToolCall("e-4", "click", mapper.createObjectNode().put("selector", "input[aria-label='submit']")),
                enumData, enumCtx).arguments().path("selector").asText());
        Assertions.assertEquals("text=${submitTerm}",
            sanitizer.sanitizeToolCall(
                new ToolCall("e-5", "click", mapper.createObjectNode().put("selector", "text=submit")),
                enumData, enumCtx).arguments().path("selector").asText());

        final SanitizationContext loginCtx = SanitizationContext.fromInstruction("Enter ${user.password}", enumData);
        final SanitizationContext otherCtx = SanitizationContext.fromInstruction("Click login", enumData);
        final ToolCall pwdCss = new ToolCall("e-6", "fill", mapper.createObjectNode()
            .put("selector", "input[type='password']")
            .put("text", "password"));
        final ToolCall sanitizedPwdCss = sanitizer.sanitizeToolCall(pwdCss, enumData, loginCtx);
        Assertions.assertEquals("input[type='password']", sanitizedPwdCss.arguments().path("selector").asText());
        Assertions.assertEquals("${user.password}", sanitizedPwdCss.arguments().path("text").asText());
        Assertions.assertEquals("//input[@type='password']",
            sanitizer.sanitizeToolCall(
                new ToolCall("e-7", "click", mapper.createObjectNode().put("selector", "//input[@type='password']")),
                enumData, otherCtx).arguments().path("selector").asText());

        // 4. Triple-encoded percent-encoded percent (%25253D) symmetry guard
        Assertions.assertFalse(DefaultActionSanitizer.isPercentEncodedDelimiterBefore("%25253D", 5));
    }

    @Test
    public void testWireSpliceUnwindingNeverLeaksSecretsAcrossScrubbersStoredVarsAndEscapes()
    {
        final DefaultActionSanitizer sanitizer = new DefaultActionSanitizer();
        final ObjectMapper mapper = new ObjectMapper();

        final SessionData data = new SessionData();
        data.putDynamic("secret.pin", "9017", true);
        data.putDynamic("longPin", "1234567", true);
        data.putDynamic("user.password", "MySecretPass123", true);
        data.putDynamic("secretWord", "tab", true);
        data.putStored("secretToken", "TopSecret99", true);
        data.putStored("storedPin", "9017", true);

        final PlaybookStep unrefStep = new PlaybookStep("Click button");
        unrefStep.setRawInstruction("Click button");
        final SanitizationContext unrefCtx = SanitizationContext.forStep(unrefStep, data);
        final SanitizationContext noStoredCtx = SanitizationContext.forStepWithoutStoredVariables(unrefStep, data);

        // 1. Secret-scrubbing APIs must NEVER unwind ${secret} back into raw plaintext
        final ToolCall splicedTool = new ToolCall("s-1", "fill", mapper.createObjectNode()
            .put("selector", "#sku")
            .put("text", "82${secret.pin}49 old${user.password}"));
        Assertions.assertEquals("82${secret.pin}49 old${user.password}",
            sanitizer.sanitizeSecretsOnly(splicedTool, data, unrefCtx).arguments().path("text").asText());

        final Action splicedAction = new Action("TYPE", "#sku", List.of("82${secret.pin}49 old${user.password}"), "Type", "");
        Assertions.assertEquals("82${secret.pin}49 old${user.password}",
            sanitizer.sanitizeSecretsOnly(splicedAction, data, unrefCtx).getValue());

        Assertions.assertEquals("Err: 82${secret.pin}49 old${user.password}",
            sanitizer.sanitizeSecretsOnlyText("Err: 82${secret.pin}49 old${user.password}", data, unrefCtx));

        final DomFeatureVector vec = new DomFeatureVector(
            "input", "82${secret.pin}49 old${user.password}", Set.of("cls"), Map.of(), "textbox", "", "div", 0, 0, 0, 10, 10);
        Assertions.assertEquals("82${secret.pin}49 old${user.password}",
            sanitizer.sanitizeDomFeatureVector(vec, data, unrefCtx).getText());

        // 2. Stored sensitive variables are NEVER unwound even under forStepWithoutStoredVariables
        final ToolCall storedTokCall = new ToolCall("st-1", "fill", mapper.createObjectNode()
            .put("selector", "#tok")
            .put("text", "tok${secretToken}"));
        Assertions.assertEquals("tok${secretToken}",
            sanitizer.sanitizeToolCall(storedTokCall, data, noStoredCtx).arguments().path("text").asText());
        final ToolCall storedPinCall = new ToolCall("st-2", "fill", mapper.createObjectNode()
            .put("selector", "#pin")
            .put("text", "82${storedPin}49"));
        Assertions.assertEquals("82${storedPin}49",
            sanitizer.sanitizeToolCall(storedPinCall, data, noStoredCtx).arguments().path("text").asText());

        // 3. One-sided, long-password, non-digit, percent-delimited, and escape-delimited splices NEVER unwind without step provenance
        for (final String blockedSplice : List.of(
            "old${user.password}",
            "x${user.password}y",
            "old${secret.pin}",
            "x${secret.pin}y",
            "8${longPin}9",
            "\\n${user.password}",
            "\\u003d${user.password}",
            "%20${secret.pin}49",
            "\\u0020${secret.pin}49"))
        {
            final ToolCall tc = new ToolCall("blk", "fill", mapper.createObjectNode()
                .put("selector", "#f")
                .put("text", blockedSplice));
            Assertions.assertEquals(blockedSplice,
                sanitizer.sanitizeToolCall(tc, data, unrefCtx).arguments().path("text").asText(),
                "Sensitive placeholder must NOT unwind for: " + blockedSplice);
        }

        // 4. Step-instruction provenance unwinds exact step tokens (e.g. one-sided 82${secret.pin} or Edi${secretWord}e)
        final SanitizationContext stepPinCtx = SanitizationContext.fromInstruction("Enter \"829017\" into #search", data);
        Assertions.assertEquals("829017",
            sanitizer.sanitizeToolCall(
                new ToolCall("prov-1", "fill", mapper.createObjectNode().put("selector", "#search").put("text", "82${secret.pin}")),
                data, stepPinCtx).arguments().path("text").asText());

        final SanitizationContext stepWordCtx = SanitizationContext.fromInstruction("Verify \"Editable\"", data);
        Assertions.assertEquals("Editable",
            sanitizer.sanitizeToolCall(
                new ToolCall("prov-2", "assert_text", mapper.createObjectNode().put("selector", "#c").put("expectedText", "Edi${secretWord}le")),
                data, stepWordCtx).arguments().path("expectedText").asText());

        // 5. Backslash escape delimiter awareness in passesAlnumBoundaries
        Assertions.assertEquals("\\n[REDACTED]",
            sanitizer.sanitizeText("\\nMySecretPass123", data, unrefCtx));
        Assertions.assertEquals("\\u003d[REDACTED]",
            sanitizer.sanitizeText("\\u003dMySecretPass123", data, unrefCtx));
        Assertions.assertEquals("\\\\nMySecretPass123",
            sanitizer.sanitizeText("\\\\nMySecretPass123", data, unrefCtx));
        Assertions.assertEquals("\\u0041MySecretPass123",
            sanitizer.sanitizeText("\\u0041MySecretPass123", data, unrefCtx));

        // 6. Enclosing explicit step variable re-parameterizes on follow-up pass after wire-splice unwind, and >>> frame delimiter works end-to-end
        data.putDynamic("orderId", "82901749", false);
        final SanitizationContext enclosingCtx = SanitizationContext.fromInstruction("Verify \"${orderId}\"", data);
        final ToolCall enclosedOrderCall = new ToolCall("enc-1", "assert_text", mapper.createObjectNode()
            .put("selector", "td:has-text('82${secret.pin}49')")
            .put("expectedText", "82${secret.pin}49"));
        final ToolCall sanitizedEnclosed = sanitizer.sanitizeToolCall(enclosedOrderCall, data, enclosingCtx);
        Assertions.assertEquals("td:has-text('${orderId}')", sanitizedEnclosed.arguments().path("selector").asText());
        Assertions.assertEquals("${orderId}", sanitizedEnclosed.arguments().path("expectedText").asText());

        final SessionData framePwdData = new SessionData();
        framePwdData.putDynamic("user.password", "password", true);
        final SanitizationContext frameCtx = SanitizationContext.fromInstruction("Click password field", framePwdData);
        final ToolCall frameXpathCall = new ToolCall("fr-1", "click", mapper.createObjectNode()
            .put("selector", "#frame >>> //input[@type='password']"));
        Assertions.assertEquals("#frame >>> //input[@type='password']",
            sanitizer.sanitizeToolCall(frameXpathCall, framePwdData, frameCtx).arguments().path("selector").asText());
    }
}
