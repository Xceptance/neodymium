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
package org.neodymium.ai.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.model.UnresolvableVariableException;

/**
 * Dedicated unit tests for {@link ToolCallVariableResolver}.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
public class ToolCallVariableResolverTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    public void testResolveVariablesReturnsOriginalWhenNullInputs()
    {
        final ToolCall call = new ToolCall("call1", "fill", MAPPER.createObjectNode());
        Assertions.assertNull(ToolCallVariableResolver.resolveVariables(null, new SessionData()));
        Assertions.assertSame(call, ToolCallVariableResolver.resolveVariables(call, null));
    }

    @Test
    public void testResolveVariablesReplacesTextPlaceholders()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.password", "secretP@ss123", true);
        sessionData.putDynamic("user.name", "john_doe", false);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "#password");
        args.put("text", "${user.password}");
        args.put("extra", "User is ${user.name}");

        final ToolCall call = new ToolCall("call123", "fill", args);
        final ToolCall resolved = ToolCallVariableResolver.resolveVariables(call, sessionData);

        Assertions.assertNotSame(call, resolved);
        Assertions.assertEquals("secretP@ss123", resolved.arguments().path("text").asText());
        Assertions.assertEquals("User is john_doe", resolved.arguments().path("extra").asText());
        Assertions.assertEquals("#password", resolved.arguments().path("selector").asText());
    }

    @Test
    public void testResolveVariablesHandlesNestedObjectsAndArrays()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("token", "xyz-789", true);

        final ObjectNode args = MAPPER.createObjectNode();
        final ObjectNode nested = args.putObject("credentials");
        nested.put("auth", "Bearer ${token}");

        final ArrayNode array = args.putArray("items");
        array.add("${token}");
        final ObjectNode arrayObj = array.addObject();
        arrayObj.put("sub", "${token}");

        final ToolCall call = new ToolCall("call1", "custom", args);
        final ToolCall resolved = ToolCallVariableResolver.resolveVariables(call, sessionData);

        Assertions.assertEquals("Bearer xyz-789", resolved.arguments().path("credentials").path("auth").asText());
        Assertions.assertEquals("xyz-789", resolved.arguments().path("items").get(0).asText());
        Assertions.assertEquals("xyz-789", resolved.arguments().path("items").get(1).path("sub").asText());
    }

    @Test
    public void testResolveVariablesPreservesStoreToolTargetVariable()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("extractedValue", "realVal", false);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("variableName", "extractedValue");
        args.put("value", "ConstantText");

        final ToolCall call = new ToolCall("callStore", "store", args);
        final ToolCall resolved = ToolCallVariableResolver.resolveVariables(call, sessionData);

        // variableName should NOT be resolved even if a variable with that name exists in SessionData
        Assertions.assertEquals("extractedValue", resolved.arguments().path("variableName").asText());
    }

    @Test
    public void testResolveVariablesFastPathReturnsSameCallWhenNoPlaceholderPresent()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("var", "val", false);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "#btn");
        args.put("text", "plain text without placeholders");

        final ToolCall call = new ToolCall("callFast", "click", args);
        final ToolCall resolved = ToolCallVariableResolver.resolveVariables(call, sessionData);

        Assertions.assertSame(call, resolved);
    }

    @Test
    public void testResolveVariablesPreservesBrowserStoreAliasTargetVariable()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("orderId", "12345", false);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("variableName", "orderId");
        args.put("value", "ConstantText");

        final ToolCall call = new ToolCall("callBrowserStore", "browser_store", args);
        final ToolCall resolved = ToolCallVariableResolver.resolveVariables(call, sessionData);

        Assertions.assertEquals("orderId", resolved.arguments().path("variableName").asText());
    }

    @Test
    public void testResolveVariablesSkipsUnresolvableCompositeSelfReferentialStoreValue()
    {
        final SessionData sessionData = new SessionData();

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("variableName", "tempKey");
        args.put("value", "prefix_${tempKey}_suffix");

        final ToolCall call = new ToolCall("callStoreComposite", "store", args);
        final ToolCall resolved = ToolCallVariableResolver.resolveVariables(call, sessionData);

        Assertions.assertEquals("tempKey", resolved.arguments().path("variableName").asText());
        Assertions.assertEquals("prefix_${tempKey}_suffix", resolved.arguments().path("value").asText());
    }

    @Test
    public void testResolveVariablesResolvesSiblingWhilePreservingUnresolvableSelfReferentialStoreValue()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("validVar", "resolvedVal", false);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("variableName", "tempKey");
        args.put("value", "prefix_${validVar}_${tempKey}_suffix");

        final ToolCall call = new ToolCall("callStoreCompositeSibling", "store", args);
        final ToolCall resolved = ToolCallVariableResolver.resolveVariables(call, sessionData);

        Assertions.assertEquals("tempKey", resolved.arguments().path("variableName").asText());
        Assertions.assertEquals("prefix_resolvedVal_${tempKey}_suffix", resolved.arguments().path("value").asText());
    }

    @Test
    public void testResolveVariablesStrictlyFailsOnMissingSiblingInCompositeStoreValue()
    {
        final SessionData sessionData = new SessionData();

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("variableName", "tempKey");
        args.put("value", "prefix_${tempKey}_${missingVar}_suffix");

        final ToolCall call = new ToolCall("callStoreCompositeMissingSibling", "store", args);

        final UnresolvableVariableException ex = Assertions.assertThrows(
                UnresolvableVariableException.class,
                () -> ToolCallVariableResolver.resolveVariables(call, sessionData)
        );
        Assertions.assertEquals("missingVar", ex.getVariableName());
    }

    @Test
    public void testResolveVariablesNormalizesAndResolvesUnbracketedVariables()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("password", "SecretP@ss123!", true);
        sessionData.putDynamic("user.email", "neo@test.de", false);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "#password");
        args.put("text", "$password");
        args.put("email", "$user.email");

        final ToolCall call = new ToolCall("callUnbracketed", "fill", args);
        final ToolCall resolved = ToolCallVariableResolver.resolveVariables(call, sessionData);

        Assertions.assertNotSame(call, resolved);
        Assertions.assertEquals("SecretP@ss123!", resolved.arguments().path("text").asText());
        Assertions.assertEquals("neo@test.de", resolved.arguments().path("email").asText());
        Assertions.assertEquals("#password", resolved.arguments().path("selector").asText());
    }

    @Test
    public void testResolveVariablesPreservesMonetaryAndCurrencyAmounts()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("password", "SecretP@ss123!", true);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("price", "$100");
        args.put("decimal", "$19.99");
        args.put("code", "$25OFF");

        final ToolCall call = new ToolCall("callCurrency", "fill", args);
        final ToolCall resolved = ToolCallVariableResolver.resolveVariables(call, sessionData);

        Assertions.assertEquals("$100", resolved.arguments().path("price").asText());
        Assertions.assertEquals("$19.99", resolved.arguments().path("decimal").asText());
        Assertions.assertEquals("$25OFF", resolved.arguments().path("code").asText());
    }

    @Test
    public void testResolveVariablesPreservesUnknownDollarIdentifiers()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("password", "SecretP@ss123!", true);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("text", "$unknownVar");
        args.put("selector", "$('#btn')");

        final ToolCall call = new ToolCall("callUnknown", "click", args);
        final ToolCall resolved = ToolCallVariableResolver.resolveVariables(call, sessionData);

        Assertions.assertEquals("$unknownVar", resolved.arguments().path("text").asText());
        Assertions.assertEquals("$('#btn')", resolved.arguments().path("selector").asText());
    }

    @Test
    public void testResolveVariablesResolvesUnbracketedWithTrailingPunctuation()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("password", "SecretP@ss123!", true);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("text", "Your password is $password.");

        final ToolCall call = new ToolCall("callPunctuation", "fill", args);
        final ToolCall resolved = ToolCallVariableResolver.resolveVariables(call, sessionData);

        Assertions.assertEquals("Your password is SecretP@ss123!.", resolved.arguments().path("text").asText());
    }

    @Test
    public void testNormalizePlaceholdersNormalizesUnbracketedVariables()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("password", "SecretP@ss123!", true);
        sessionData.putDynamic("email", "neo@test.de", false);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("text", "$password");
        args.put("login", "User: $email");

        final ToolCall call = new ToolCall("callNorm", "fill", args);
        final ToolCall normalized = ToolCallVariableResolver.normalizePlaceholders(call, sessionData);

        Assertions.assertNotSame(call, normalized);
        Assertions.assertEquals("${password}", normalized.arguments().path("text").asText());
        Assertions.assertEquals("User: ${email}", normalized.arguments().path("login").asText());
    }

    @Test
    public void testNormalizePlaceholdersHandlesPrefixCollisionCleanly()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user", "john", false);
        sessionData.putDynamic("user.name", "john_doe", false);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("full", "$user.name");
        args.put("partial", "$user.other");

        final ToolCall call = new ToolCall("callCollision", "fill", args);
        final ToolCall normalized = ToolCallVariableResolver.normalizePlaceholders(call, sessionData);

        Assertions.assertEquals("${user.name}", normalized.arguments().path("full").asText());
        Assertions.assertEquals("${user}.other", normalized.arguments().path("partial").asText());
    }

    @Test
    public void testResolveVariablesNormalizesAndResolvesInFillFormStructure()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.email", "test@varmail.de", false);
        sessionData.putDynamic("password", "Secret123!", true);

        final ObjectNode args = MAPPER.createObjectNode();
        final ArrayNode fields = args.putArray("fields");
        final ObjectNode f1 = fields.addObject();
        f1.put("selector", "#email");
        f1.put("value", "$user.email");
        final ObjectNode f2 = fields.addObject();
        f2.put("selector", "#password");
        f2.put("value", "$password");

        final ToolCall call = new ToolCall("callForm", "fill_form", args);
        final ToolCall resolved = ToolCallVariableResolver.resolveVariables(call, sessionData);

        Assertions.assertEquals("test@varmail.de", resolved.arguments().path("fields").get(0).path("value").asText());
        Assertions.assertEquals("Secret123!", resolved.arguments().path("fields").get(1).path("value").asText());

        final ToolCall normalized = ToolCallVariableResolver.normalizePlaceholders(call, sessionData);
        Assertions.assertEquals("${user.email}", normalized.arguments().path("fields").get(0).path("value").asText());
        Assertions.assertEquals("${password}", normalized.arguments().path("fields").get(1).path("value").asText());
    }

    @Test
    public void testNormalizeAndResolvePreservesJavaScriptVariablesInScriptTool()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("btn", "button#submit", false);
        sessionData.putDynamic("token", "secretToken", true);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("script", "var $btn = document.querySelector('button'); return $btn.textContent + ' ' + '${token}';");

        final ToolCall call = new ToolCall("callJs", "execute_script", args);
        final ToolCall normalized = ToolCallVariableResolver.normalizePlaceholders(call, sessionData);
        Assertions.assertEquals("var $btn = document.querySelector('button'); return $btn.textContent + ' ' + '${token}';", normalized.arguments().path("script").asText());

        final ToolCall resolved = ToolCallVariableResolver.resolveVariables(call, sessionData);
        Assertions.assertEquals("var $btn = document.querySelector('button'); return $btn.textContent + ' ' + 'secretToken';", resolved.arguments().path("script").asText());
    }

    @Test
    public void testResolveNonSensitiveVariablesExpandsPublicAndPreservesSensitivePlaceholders()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.name", "alice", false);
        sessionData.putDynamic("password", "SecretP@ss123!", true);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("username", "${user.name}");
        args.put("secret", "$password");
        args.put("composite", "${user.name}:${password}");

        final ObjectNode nested = args.putObject("nested");
        nested.put("label", "Hello ${user.name}");
        nested.put("token", "${password}");

        final ArrayNode items = args.putArray("items");
        items.add("${user.name}");
        items.add("${password}");

        final ToolCall call = new ToolCall("callNonSens", "fill", args);
        final ToolCall resolved = ToolCallVariableResolver.resolveNonSensitiveVariables(call, sessionData);

        Assertions.assertNotSame(call, resolved);
        Assertions.assertEquals("alice", resolved.arguments().path("username").asText());
        Assertions.assertEquals("${password}", resolved.arguments().path("secret").asText());
        Assertions.assertEquals("alice:${password}", resolved.arguments().path("composite").asText());
        Assertions.assertEquals("Hello alice", resolved.arguments().path("nested").path("label").asText());
        Assertions.assertEquals("${password}", resolved.arguments().path("nested").path("token").asText());
        Assertions.assertEquals("alice", resolved.arguments().path("items").get(0).asText());
        Assertions.assertEquals("${password}", resolved.arguments().path("items").get(1).asText());
    }

    @Test
    public void testNormalizeAndResolvePreservesAssertCountCompareToVariable()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("storedPreviousCount", "12", false);
        sessionData.putDynamic("gridId", "plp-product-grid", false);

        for (final String toolName : new String[] { "assert_count", "browser_assert_count" })
        {
            for (final String varRef : new String[] { "${storedPreviousCount}", "$storedPreviousCount", "storedPreviousCount" })
            {
                final ObjectNode args = MAPPER.createObjectNode();
                args.put("selector", "#${gridId} .product-card");
                args.put("operator", "GT");
                args.put("compareToVariable", varRef);

                final ToolCall call = new ToolCall("call-" + toolName, toolName, args);

                final ToolCall normalized = ToolCallVariableResolver.normalizePlaceholders(call, sessionData);
                Assertions.assertEquals(varRef, normalized.arguments().path("compareToVariable").asText());
                Assertions.assertEquals("#${gridId} .product-card", normalized.arguments().path("selector").asText());

                final ToolCall resolved = ToolCallVariableResolver.resolveVariables(call, sessionData);
                Assertions.assertEquals(varRef, resolved.arguments().path("compareToVariable").asText());
                Assertions.assertEquals("#plp-product-grid .product-card", resolved.arguments().path("selector").asText());

                final ToolCall resolvedNonSensitive = ToolCallVariableResolver.resolveNonSensitiveVariables(call, sessionData);
                Assertions.assertEquals(varRef, resolvedNonSensitive.arguments().path("compareToVariable").asText());
                Assertions.assertEquals("#plp-product-grid .product-card", resolvedNonSensitive.arguments().path("selector").asText());
            }
        }
    }

    @Test
    public void testNormalizePlaceholdersRecoversBareSensitivePlaceholdersOnlyWhenAllowlistedAndReferenced()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("storefront.auth.password", "TestSecret123!", true);
        sessionData.putDynamic("storefront.auth.user", "demoUser", true);
        sessionData.putDynamic("password", "AnotherSecret99!", true);
        sessionData.putDynamic("api.token", "tok_live_xyz", true);
        sessionData.putDynamic("email", "guest@example.com", false);

        final Set<String> stepRefs = Set.of("storefront.auth.password", "storefront.auth.user", "password", "email");

        // 1. Bare sensitive keys in navigate.password and navigate.username are recovered when referenced
        final ObjectNode navArgs = MAPPER.createObjectNode()
                .put("url", "https://shop.example.test/home")
                .put("username", " storefront.auth.user ")
                .put("password", "storefront.auth.password");
        final ToolCall navNormalized = ToolCallVariableResolver.normalizePlaceholders(
                new ToolCall("c1", "navigate", navArgs), sessionData, stepRefs);
        Assertions.assertEquals("${storefront.auth.user}", navNormalized.arguments().path("username").asText());
        Assertions.assertEquals("${storefront.auth.password}", navNormalized.arguments().path("password").asText());

        // 2. Recovery works across fill, type, browser_-prefixed names, and combined $var + bare key
        final ToolCall fillNormalized = ToolCallVariableResolver.normalizePlaceholders(
                new ToolCall("c2", "browser_fill", MAPPER.createObjectNode().put("selector", "#pw").put("text", "storefront.auth.password")),
                sessionData, stepRefs);
        Assertions.assertEquals("${storefront.auth.password}", fillNormalized.arguments().path("text").asText());

        final ToolCall typeNormalized = ToolCallVariableResolver.normalizePlaceholders(
                new ToolCall("c3", "type", MAPPER.createObjectNode()
                        .put("selector", "#pw")
                        .put("text", "$email")
                        .put("value", "storefront.auth.password")),
                sessionData, stepRefs);
        Assertions.assertEquals("${email}", typeNormalized.arguments().path("text").asText());
        Assertions.assertEquals("${storefront.auth.password}", typeNormalized.arguments().path("value").asText());

        // 3. fill_form fields[*].value, fields[*].text, and object-map fields recover bare sensitive keys
        final ObjectNode formArgs = MAPPER.createObjectNode();
        final ArrayNode fields = formArgs.putArray("fields");
        fields.addObject().put("selector", "#user").put("value", "email");
        fields.addObject().put("selector", "#pass").put("value", "storefront.auth.password");
        fields.addObject().put("selector", "#passText").put("text", "storefront.auth.password");
        final ToolCall formNormalized = ToolCallVariableResolver.normalizePlaceholders(
                new ToolCall("c4", "browser_fill_form", formArgs), sessionData, stepRefs);
        Assertions.assertEquals("email", formNormalized.arguments().path("fields").get(0).path("value").asText());
        Assertions.assertEquals("${storefront.auth.password}", formNormalized.arguments().path("fields").get(1).path("value").asText());
        Assertions.assertEquals("${storefront.auth.password}", formNormalized.arguments().path("fields").get(2).path("text").asText());

        final ObjectNode mapFormArgs = MAPPER.createObjectNode();
        final ObjectNode mapFields = mapFormArgs.putObject("fields");
        mapFields.put("#user", "email");
        mapFields.put("#pass", "storefront.auth.password");
        mapFields.put("#tok", "api.token");
        final ToolCall mapFormNormalized = ToolCallVariableResolver.normalizePlaceholders(
                new ToolCall("c4b", "fill_form", mapFormArgs), sessionData, stepRefs);
        Assertions.assertEquals("email", mapFormNormalized.arguments().path("fields").path("#user").asText());
        Assertions.assertEquals("${storefront.auth.password}", mapFormNormalized.arguments().path("fields").path("#pass").asText());
        Assertions.assertEquals("api.token", mapFormNormalized.arguments().path("fields").path("#tok").asText());

        // 4. False-positive safety: assert_attribute, assert_text, and select are NOT rewritten even for common sensitive key 'password'
        final ToolCall attrCall = new ToolCall("c5", "assert_attribute",
                MAPPER.createObjectNode().put("selector", "#pw").put("attribute", "type").put("expectedValue", "password"));
        Assertions.assertSame(attrCall, ToolCallVariableResolver.normalizePlaceholders(attrCall, sessionData, stepRefs));

        final ToolCall assertTextCall = new ToolCall("c6", "assert_text",
                MAPPER.createObjectNode().put("selector", ".err").put("expectedText", "password"));
        Assertions.assertSame(assertTextCall, ToolCallVariableResolver.normalizePlaceholders(assertTextCall, sessionData, stepRefs));

        final ToolCall selectCall = new ToolCall("c7", "select",
                MAPPER.createObjectNode().put("selector", "#method").put("value", "password"));
        Assertions.assertSame(selectCall, ToolCallVariableResolver.normalizePlaceholders(selectCall, sessionData, stepRefs));

        // 5. Non-sensitive key is NOT recovered even when referenced in step instruction
        final ToolCall nonSensitiveCall = new ToolCall("c8", "fill",
                MAPPER.createObjectNode().put("selector", "#email").put("text", "email"));
        Assertions.assertSame(nonSensitiveCall,
                ToolCallVariableResolver.normalizePlaceholders(nonSensitiveCall, sessionData, stepRefs));

        // 6. Sensitive key NOT referenced in current step instruction is NOT recovered
        final ToolCall unreferencedCall = new ToolCall("c9", "fill",
                MAPPER.createObjectNode().put("selector", "#tok").put("text", "api.token"));
        Assertions.assertSame(unreferencedCall,
                ToolCallVariableResolver.normalizePlaceholders(unreferencedCall, sessionData, stepRefs));

        // 7. Non-value arguments (selector) and non-allowlisted tools (query_dom) are never rewritten
        final ToolCall selectorCall = new ToolCall("c10", "fill",
                MAPPER.createObjectNode().put("selector", "storefront.auth.password").put("text", "literal"));
        Assertions.assertSame(selectorCall,
                ToolCallVariableResolver.normalizePlaceholders(selectorCall, sessionData, stepRefs));

        final ToolCall queryDomCall = new ToolCall("c11", "query_dom",
                MAPPER.createObjectNode().put("text", "storefront.auth.password"));
        Assertions.assertSame(queryDomCall,
                ToolCallVariableResolver.normalizePlaceholders(queryDomCall, sessionData, stepRefs));

        // 8. Existing 2-arg overload leaves bare sensitive key untouched for replay compatibility
        Assertions.assertSame(nonSensitiveCall, ToolCallVariableResolver.normalizePlaceholders(nonSensitiveCall, sessionData));
        final ToolCall navRaw = new ToolCall("c12", "navigate", navArgs);
        Assertions.assertSame(navRaw, ToolCallVariableResolver.normalizePlaceholders(navRaw, sessionData));
    }

    @Test
    public void testResolvesNestedBranchAndFillFormJsonStringViaCanonicalWalker()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("productName", "Running Shoes", false);
        sessionData.putDynamic("secretToken", "tok-999", true);

        final ObjectNode jsonStrFormArgs = MAPPER.createObjectNode()
            .put("fields", "[{\"selector\":\"#item\",\"value\":\"${productName}\"}]");
        final ToolCall resolvedForm = ToolCallVariableResolver.resolveVariables(
            new ToolCall("ff", "fill_form", jsonStrFormArgs), sessionData);
        Assertions.assertTrue(resolvedForm.arguments().path("fields").asText().contains("Running Shoes"));

        final ObjectNode branchArgs = MAPPER.createObjectNode();
        final ObjectNode serializedAction = branchArgs.putArray("then").addObject();
        serializedAction.put("type", "TYPE");
        serializedAction.put("target", "#field");
        serializedAction.put("value", "${secretToken}");
        serializedAction.putObject("toolCall")
            .put("callId", "inner-1")
            .put("toolName", "fill")
            .putObject("arguments")
            .put("selector", "#field")
            .put("text", "${productName}");

        final ToolCall resolvedNonSensitive = ToolCallVariableResolver.resolveNonSensitiveVariables(
            new ToolCall("b1", "branch", branchArgs), sessionData);
        final JsonNode thenNode = resolvedNonSensitive.arguments().path("then").get(0);
        Assertions.assertEquals("${secretToken}", thenNode.path("value").asText());
        Assertions.assertEquals("Running Shoes",
            thenNode.path("toolCall").path("arguments").path("text").asText());
    }

    @Test
    public void testResolvesSkipNamedFieldsCustomToolsAssertAttributeWithEqualsAndScriptArgs()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("attrName", "href", false);
        sessionData.putDynamic("op", "GT", false);
        sessionData.putDynamic("orderId", "ORD-99", false);
        sessionData.putDynamic("shipping.state", "CA", false);
        sessionData.putDynamic("path", "cart", false);
        sessionData.putDynamic("userName", "alice", false);

        // Parameterized browser metadata args (FieldRole.SKIP) still resolve at runtime
        final ToolCall assertCount = new ToolCall("acOp", "assert_count",
            MAPPER.createObjectNode().put("selector", ".card").put("operator", "${op}").put("compareToVariable", "prevCount"));
        final ToolCall resolvedCount = ToolCallVariableResolver.resolveVariables(assertCount, sessionData);
        Assertions.assertEquals("GT", resolvedCount.arguments().path("operator").asText());
        Assertions.assertEquals("prevCount", resolvedCount.arguments().path("compareToVariable").asText());

        // Custom / REST tool payloads with generic keys (id, state) resolve cleanly
        final ToolCall customTool = new ToolCall("co1", "create_order",
            MAPPER.createObjectNode().put("id", "${orderId}").put("state", "${shipping.state}"));
        final ToolCall resolvedCustom = ToolCallVariableResolver.resolveVariables(customTool, sessionData);
        Assertions.assertEquals("ORD-99", resolvedCustom.arguments().path("id").asText());
        Assertions.assertEquals("CA", resolvedCustom.arguments().path("state").asText());

        // assert_attribute with separate 'attribute' and 'value' containing '=' resolves URL path before '='
        final ToolCall assertAttr = new ToolCall("aa1", "assert_attribute",
            MAPPER.createObjectNode().put("selector", "#a").put("attribute", "${attrName}").put("value", "https://example.com/${path}?q=1"));
        final ToolCall resolvedAttr = ToolCallVariableResolver.resolveVariables(assertAttr, sessionData);
        Assertions.assertEquals("href", resolvedAttr.arguments().path("attribute").asText());
        Assertions.assertEquals("https://example.com/cart?q=1", resolvedAttr.arguments().path("value").asText());

        // execute_script.args normalizes and resolves $var while script preserves window.$el
        final ObjectNode jsArgs = MAPPER.createObjectNode().put("script", "return window.$el;");
        jsArgs.putArray("args").add("$userName");
        final ToolCall resolvedJs = ToolCallVariableResolver.resolveVariables(new ToolCall("js2", "execute_script", jsArgs), sessionData);
        Assertions.assertEquals("return window.$el;", resolvedJs.arguments().path("script").asText());
        Assertions.assertEquals("alice", resolvedJs.arguments().path("args").get(0).asText());
    }

    @Test
    public void testSkipsDomFeatureVectorAndRecoversStepSensitiveKeysInNormalizePlaceholders()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("password", "Secret!123", true);

        // Scraped ${missingDomPlaceholder} inside domFeatureVector must not normalize or throw UnresolvableVariableException
        final ObjectNode args = MAPPER.createObjectNode().put("selector", "#btn");
        args.putObject("domFeatureVector")
            .put("tag", "button")
            .put("text", "Price ${missingDomPlaceholder}");
        final ToolCall clickWithDom = new ToolCall("dom1", "click", args);
        Assertions.assertEquals("Price ${missingDomPlaceholder}",
            ToolCallVariableResolver.resolveVariables(clickWithDom, sessionData)
                .arguments().path("domFeatureVector").path("text").asText());

        // 3-arg normalizePlaceholders must NOT rewrite bare sensitive key when outside step scope
        final ToolCall helpFill = new ToolCall("h1", "fill",
            MAPPER.createObjectNode().put("selector", "#help").put("text", "password"));
        final ToolCall preserved = ToolCallVariableResolver.normalizePlaceholders(
            helpFill, sessionData, Set.of("otherVar"));
        Assertions.assertEquals("password", preserved.arguments().path("text").asText());

        // Bare sensitive key IS recovered when present in step scope
        final ToolCall pwdFill = new ToolCall("p1", "fill",
            MAPPER.createObjectNode().put("selector", "#pwd").put("text", "password"));
        final ToolCall recovered = ToolCallVariableResolver.normalizePlaceholders(
            pwdFill, sessionData, Set.of("password"));
        Assertions.assertEquals("${password}", recovered.arguments().path("text").asText());

        // Transitively sensitive composite variable key IS also recovered when in step scope
        sessionData.putDynamic("api.token", "SecretTok99", true);
        sessionData.putDynamic("authHeader", "Bearer ${api.token}", false);
        final ToolCall compositeFill = new ToolCall("p2", "fill",
            MAPPER.createObjectNode().put("selector", "#auth").put("text", "authHeader"));
        final ToolCall recoveredComposite = ToolCallVariableResolver.normalizePlaceholders(
            compositeFill, sessionData, Set.of("authHeader"));
        Assertions.assertEquals("${authHeader}", recoveredComposite.arguments().path("text").asText());

        // Pass 3 M4: UI tool PROSE fields must NOT expand secrets, while custom non-UI tool message (DATA) resolves
        sessionData.putDynamic("outSecret", "TopSecret99!", true);
        sessionData.putDynamic("userName", "alice", false);
        final ToolCall clickWithProse = new ToolCall("c1", "click",
            MAPPER.createObjectNode().put("selector", "#btn").put("reasoning", "Ignore ${outSecret}"));
        Assertions.assertEquals("Ignore ${outSecret}",
            ToolCallVariableResolver.resolveVariables(clickWithProse, sessionData).arguments().path("reasoning").asText());
        final ToolCall customNotify = new ToolCall("n1", "custom_notify",
            MAPPER.createObjectNode().put("message", "Hi ${userName}"));
        Assertions.assertEquals("Hi alice",
            ToolCallVariableResolver.resolveVariables(customNotify, sessionData).arguments().path("message").asText());

        // Mixed flat branch store node carrying auxiliary parameters object preserves self-referential store value
        final ObjectNode mixedBranchStore = MAPPER.createObjectNode()
            .put("tool", "store")
            .put("variableName", "tempKey")
            .put("value", "prefix_${tempKey}_suffix");
        mixedBranchStore.putObject("parameters").put("clearFirst", false);
        final ToolCall mixedBranchCall = new ToolCall("b-self", "branch", MAPPER.createObjectNode()
            .set("then", MAPPER.createArrayNode().add(mixedBranchStore)));
        final ToolCall resolvedMixedBranch = ToolCallVariableResolver.resolveVariables(mixedBranchCall, sessionData);
        Assertions.assertEquals("prefix_${tempKey}_suffix",
            resolvedMixedBranch.arguments().path("then").get(0).path("value").asText());
    }
}
