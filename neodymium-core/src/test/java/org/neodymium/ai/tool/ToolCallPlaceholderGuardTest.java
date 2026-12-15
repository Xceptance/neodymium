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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.prompt.SanitizationContext;
import org.neodymium.ai.prompt.SelectorSyntaxHelper;
import org.neodymium.ai.prompt.SelectorSyntaxHelper.RegionKind;
import org.neodymium.ai.tool.ToolCallPlaceholderGuard.GuardResult;

/**
 * Unit tests covering {@link ToolCallPlaceholderGuard} and {@link SelectorSyntaxHelper}.
 *
 * @author AI-generated: Claude Opus 4.6
 * @author Xceptance GmbH 2026
 */
public final class ToolCallPlaceholderGuardTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    public void testUnknownPlaceholderBlockedWhenStepDefinesNoVariables()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "table", false);

        final PlaybookStep step = new PlaybookStep("Click submit button");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);

        final ObjectNode args = MAPPER.createObjectNode()
            .put("selector", "#search")
            .put("text", "${searchTerm}");
        final ToolCall call = new ToolCall("c-1", "fill", args);

        final GuardResult result = ToolCallPlaceholderGuard.validateAndSanitize(call, ctx, sessionData, Set.of());
        assertFalse(result.allowed());
        assertNotNull(result.rejectionResult());
        assertTrue(result.feedbackMessage().contains("defines no session variables"));
    }

    @Test
    public void testUnknownPlaceholderBlockedListingValidStepVariables()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "table", false);
        sessionData.putDynamic("otherVar", "chair", false);

        final PlaybookStep step = new PlaybookStep("Enter \"${searchTerm}\" into search box");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);

        final ObjectNode args = MAPPER.createObjectNode()
            .put("selector", "#search")
            .put("text", "${otherVar}");
        final ToolCall call = new ToolCall("c-2", "fill", args);

        final GuardResult result = ToolCallPlaceholderGuard.validateAndSanitize(call, ctx, sessionData, Set.of());
        assertFalse(result.allowed());
        assertTrue(result.feedbackMessage().contains("${searchTerm}"));
        assertFalse(result.feedbackMessage().contains("defines no session variables"));
    }

    @Test
    public void testAssertCountCompareToVariableValidation()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putStored("cartCount", "3", false);
        sessionData.putDynamic("unreferencedVar", "9", false);

        final PlaybookStep step = new PlaybookStep("Assert item count matches stored cartCount");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);

        final ToolCall validCall = new ToolCall(
            "c-cnt-ok",
            "assert_count",
            MAPPER.createObjectNode().put("selector", ".cart-row").put("compareToVariable", "cartCount")
        );
        assertTrue(ToolCallPlaceholderGuard.validateAndSanitize(validCall, ctx, sessionData, Set.of()).allowed());

        final ToolCall unknownCall = new ToolCall(
            "c-cnt-bad",
            "assert_count",
            MAPPER.createObjectNode().put("selector", ".cart-row").put("compareToVariable", "unreferencedVar")
        );
        final GuardResult blocked = ToolCallPlaceholderGuard.validateAndSanitize(unknownCall, ctx, sessionData, Set.of());
        assertFalse(blocked.allowed());
        assertTrue(blocked.feedbackMessage().contains("${cartCount}"));

        final ToolCall emptyVarCall = new ToolCall(
            "c-cnt-empty",
            "assert_count",
            MAPPER.createObjectNode().put("selector", ".cart-row").put("compareToVariable", "${}")
        );
        final GuardResult blockedEmpty = ToolCallPlaceholderGuard.validateAndSanitize(emptyVarCall, ctx, sessionData, Set.of());
        assertFalse(blockedEmpty.allowed());
    }

    @Test
    public void testMisplacedNonSensitivePlaceholdersDeterministicallyUnwound()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "table", false);
        sessionData.putDynamic("kind", "text", false);
        sessionData.putDynamic("roleVar", "button", false);
        sessionData.putDynamic("elemState", "visible", false);

        final PlaybookStep step = new PlaybookStep(
            "Search \"${searchTerm}\", check ${kind}, ${roleVar}, state ${elemState}, and verify \"Editable\" or \"non-table\"");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);

        // 1. Bare CSS tag/ID, structural enum arg
        final ToolCall cssTagCall = new ToolCall(
            "c-tag",
            "assert_element_state",
            MAPPER.createObjectNode().put("selector", ".products ${searchTerm} #${searchTerm}").put("state", "${elemState}")
        );
        final GuardResult tagRes = ToolCallPlaceholderGuard.validateAndSanitize(cssTagCall, ctx, sessionData, Set.of());
        assertTrue(tagRes.allowed());
        assertEquals(".products table #table", tagRes.effectiveCall().arguments().path("selector").asText());
        assertEquals("visible", tagRes.effectiveCall().arguments().path("state").asText());

        // 2. Fixed HTML & ARIA enums in CSS and XPath
        final ToolCall enumAttrCall = new ToolCall(
            "c-enum",
            "click",
            MAPPER.createObjectNode().put("selector", "input[type='${kind}'][role='${roleVar}']")
        );
        final GuardResult enumRes = ToolCallPlaceholderGuard.validateAndSanitize(enumAttrCall, ctx, sessionData, Set.of());
        assertTrue(enumRes.allowed());
        assertEquals("input[type='text'][role='button']", enumRes.effectiveCall().arguments().path("selector").asText());

        final ToolCall xpathEnumCall = new ToolCall(
            "c-xenum",
            "click",
            MAPPER.createObjectNode().put("selector", "//input[@type='${kind}']")
        );
        final GuardResult xpathEnumRes = ToolCallPlaceholderGuard.validateAndSanitize(xpathEnumCall, ctx, sessionData, Set.of());
        assertTrue(xpathEnumRes.allowed());
        assertEquals("//input[@type='text']", xpathEnumRes.effectiveCall().arguments().path("selector").asText());

        // 3. Mid-word splice
        final ToolCall midWordCall = new ToolCall(
            "c-mid",
            "assert_text",
            MAPPER.createObjectNode().put("selector", "#status").put("expectedText", "Edi${searchTerm}")
        );
        final GuardResult midRes = ToolCallPlaceholderGuard.validateAndSanitize(midWordCall, ctx, sessionData, Set.of());
        assertTrue(midRes.allowed());
        assertEquals("Editable", midRes.effectiveCall().arguments().path("expectedText").asText());

        // 4. Verbatim quoted-literal splice ("non-table" appears in quotes in the raw template)
        final ToolCall verbatimCall = new ToolCall(
            "c-verb",
            "assert_text",
            MAPPER.createObjectNode().put("selector", "#status").put("expectedText", "non-${searchTerm}")
        );
        final GuardResult verbRes = ToolCallPlaceholderGuard.validateAndSanitize(verbatimCall, ctx, sessionData, Set.of());
        assertTrue(verbRes.allowed());
        assertEquals("non-table", verbRes.effectiveCall().arguments().path("expectedText").asText());

        // 5. Over-budget selector duplicate on general (non-text-matcher) attribute when data field consumed the 1 occurrence
        final ToolCall overBudgetCall = new ToolCall(
            "c-budget",
            "fill",
            MAPPER.createObjectNode().put("selector", "input[data-kind='${searchTerm}']").put("text", "${searchTerm}")
        );
        final GuardResult budgetRes = ToolCallPlaceholderGuard.validateAndSanitize(overBudgetCall, ctx, sessionData, Set.of());
        assertTrue(budgetRes.allowed());
        assertEquals("input[data-kind='table']", budgetRes.effectiveCall().arguments().path("selector").asText());
        assertEquals("${searchTerm}", budgetRes.effectiveCall().arguments().path("text").asText());
    }

    @Test
    public void testMisplacedSensitivePlaceholderRejectedWithoutLeakingSecret()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("secretPin", "9017", true);

        final PlaybookStep step = new PlaybookStep("Enter ${secretPin} into input and verify \"non-9017\"");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);

        final ToolCall selectorSecretCall = new ToolCall(
            "c-sec-sel",
            "click",
            MAPPER.createObjectNode().put("selector", "#pin-${secretPin}")
        );
        final GuardResult resSel = ToolCallPlaceholderGuard.validateAndSanitize(selectorSecretCall, ctx, sessionData, Set.of());
        assertFalse(resSel.allowed());
        assertFalse(resSel.feedbackMessage().contains("9017"), "Secret value must never appear in guard feedback");

        final ToolCall midWordSecretCall = new ToolCall(
            "c-sec-mid",
            "fill",
            MAPPER.createObjectNode().put("selector", "#pin").put("text", "82${secretPin}49")
        );
        final GuardResult resMid = ToolCallPlaceholderGuard.validateAndSanitize(midWordSecretCall, ctx, sessionData, Set.of());
        assertFalse(resMid.allowed());
        assertFalse(resMid.feedbackMessage().contains("9017"));

        final ToolCall verbatimSecretCall = new ToolCall(
            "c-sec-verb",
            "assert_text",
            MAPPER.createObjectNode().put("selector", "#status").put("expectedText", "non-${secretPin}")
        );
        final GuardResult resVerb = ToolCallPlaceholderGuard.validateAndSanitize(verbatimSecretCall, ctx, sessionData, Set.of());
        assertFalse(resVerb.allowed());
        assertFalse(resVerb.feedbackMessage().contains("9017"));
    }

    @Test
    public void testLegitimatePlacementsAllowedIncludingHintsAuthoredMidWordFillFormAndStoreSelfRef()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "table", false);
        sessionData.putDynamic("frameName", "checkout-frame", false);
        sessionData.putDynamic("cookie.btn.selector", "button.accept-all", false);
        sessionData.putDynamic("id", "42", false);
        sessionData.putDynamic("password", "Secret!Pass1", true);

        final PlaybookStep textSelectorStep = new PlaybookStep("Click item matching ${searchTerm}");
        final ToolCall textSelCall = new ToolCall(
            "c-text-sel",
            "click",
            MAPPER.createObjectNode().put("selector", "button:has-text('${searchTerm}')")
        );
        final GuardResult textSelRes = ToolCallPlaceholderGuard.validateAndSanitize(
            textSelCall, SanitizationContext.forStep(textSelectorStep, sessionData), sessionData, Set.of());
        assertTrue(textSelRes.allowed());
        assertEquals("button:has-text('${searchTerm}')", textSelRes.effectiveCall().arguments().path("selector").asText());

        final PlaybookStep frameStep = new PlaybookStep("Confirm inside frame ${frameName}");
        final ToolCall frameCall = new ToolCall(
            "c-frame",
            "click",
            MAPPER.createObjectNode().put("frame", "iframe[name='${frameName}']").put("selector", "#confirm")
        );
        final GuardResult frameRes = ToolCallPlaceholderGuard.validateAndSanitize(
            frameCall, SanitizationContext.forStep(frameStep, sessionData), sessionData, Set.of());
        assertTrue(frameRes.allowed());
        assertEquals("iframe[name='${frameName}']", frameRes.effectiveCall().arguments().path("frame").asText());

        final PlaybookStep hintStep = new PlaybookStep("Accept cookies if visible (hint: ${cookie.btn.selector})");
        final ToolCall hintCall = new ToolCall(
            "c-hint",
            "click",
            MAPPER.createObjectNode().put("selector", "${cookie.btn.selector}")
        );
        final GuardResult hintRes = ToolCallPlaceholderGuard.validateAndSanitize(
            hintCall, SanitizationContext.forStep(hintStep, sessionData), sessionData, Set.of());
        assertTrue(hintRes.allowed());
        assertEquals("${cookie.btn.selector}", hintRes.effectiveCall().arguments().path("selector").asText());

        final PlaybookStep midWordTemplateStep = new PlaybookStep("Enter code item${id}x");
        final ToolCall midWordCall = new ToolCall(
            "c-authored-mid",
            "fill",
            MAPPER.createObjectNode().put("selector", "#code").put("text", "item${id}x")
        );
        final GuardResult midRes = ToolCallPlaceholderGuard.validateAndSanitize(
            midWordCall, SanitizationContext.forStep(midWordTemplateStep, sessionData), sessionData, Set.of());
        assertTrue(midRes.allowed());
        assertEquals("item${id}x", midRes.effectiveCall().arguments().path("text").asText());

        final PlaybookStep fillFormStep = new PlaybookStep("Register with ${password}");
        final ArrayNode fields = MAPPER.createArrayNode();
        fields.add(MAPPER.createObjectNode().put("selector", "#pw").put("value", "${password}"));
        fields.add(MAPPER.createObjectNode().put("selector", "#confirm-pw").put("value", "${password}"));
        final ObjectNode ffArgs = MAPPER.createObjectNode();
        ffArgs.set("fields", fields);
        final GuardResult ffRes = ToolCallPlaceholderGuard.validateAndSanitize(
            new ToolCall("c-ff", "fill_form", ffArgs),
            SanitizationContext.forStep(fillFormStep, sessionData),
            sessionData,
            Set.of()
        );
        assertTrue(ffRes.allowed());
        assertEquals("${password}", ffRes.effectiveCall().arguments().path("fields").get(0).path("value").asText());
        assertEquals("${password}", ffRes.effectiveCall().arguments().path("fields").get(1).path("value").asText());

        final PlaybookStep storeStep = new PlaybookStep("Store total");
        final ToolCall storeSelfRefCall = new ToolCall(
            "c-store",
            "store",
            MAPPER.createObjectNode().put("variableName", "cartTotal").put("value", "prefix_${cartTotal}_suffix")
        );
        final GuardResult storeRes = ToolCallPlaceholderGuard.validateAndSanitize(
            storeSelfRefCall, SanitizationContext.forStep(storeStep, sessionData), sessionData, Set.of());
        assertTrue(storeRes.allowed());

        // URL tools (navigate / assert_url) allow placeholders in locator/selector/target synonyms
        sessionData.putDynamic("branch.test.url", "http://localhost:8542/BranchActionTest/testBranchHappyPath.html", false);
        final PlaybookStep navStep = new PlaybookStep("Open ${branch.test.url} in the browser");
        final SanitizationContext navCtx = SanitizationContext.forStep(navStep, sessionData);
        for (final String urlTool : Set.of("navigate", "assert_url"))
        {
            final ToolCall navCall = new ToolCall(
                "c-" + urlTool,
                urlTool,
                MAPPER.createObjectNode()
                    .put("locator", "${branch.test.url}")
                    .put("selector", "${branch.test.url}")
                    .put("target", "${branch.test.url}")
                    .put("url", "${branch.test.url}")
            );
            final GuardResult navRes = ToolCallPlaceholderGuard.validateAndSanitize(navCall, navCtx, sessionData, Set.of());
            assertTrue(navRes.allowed());
            assertEquals("${branch.test.url}", navRes.effectiveCall().arguments().path("locator").asText());
            assertEquals("${branch.test.url}", navRes.effectiveCall().arguments().path("selector").asText());
            assertEquals("${branch.test.url}", navRes.effectiveCall().arguments().path("target").asText());
        }
    }

    @Test
    public void testSelectorSyntaxHelperClassifiesCssPlaywrightXpathAndFrameChains()
    {
        // Bare structural CSS tokens must never be auto-parameterizable and are illegal for placeholders
        final String bareCss = ".products table #table";
        assertFalse(SelectorSyntaxHelper.isAutoParameterizableRegion(bareCss, 10, 15));
        assertTrue(SelectorSyntaxHelper.isIllegalPlaceholderPosition(bareCss, 10, 15));
        assertTrue(SelectorSyntaxHelper.isIllegalPlaceholderPosition(bareCss, 17, 22));

        // Enum attributes are illegal for placeholders and not auto-parameterizable
        final String cssEnum = "input[type='text'][role='button']";
        assertFalse(SelectorSyntaxHelper.isAutoParameterizableRegion(cssEnum, 12, 16));
        assertTrue(SelectorSyntaxHelper.isIllegalPlaceholderPosition(cssEnum, 12, 16));
        assertTrue(SelectorSyntaxHelper.isIllegalPlaceholderPosition(cssEnum, 25, 31));

        // General attribute value (non-enum): allowed for explicit author placeholders, NOT auto-parameterizable
        final String generalAttr = "div[data-sku='table']";
        assertFalse(SelectorSyntaxHelper.isAutoParameterizableRegion(generalAttr, 14, 19));
        assertFalse(SelectorSyntaxHelper.isIllegalPlaceholderPosition(generalAttr, 14, 19));

        // Explicit text matchers across CSS, Playwright, XPath
        final String hasText = "button:has-text('table')";
        assertTrue(SelectorSyntaxHelper.isAutoParameterizableRegion(hasText, 17, 22));
        assertFalse(SelectorSyntaxHelper.isIllegalPlaceholderPosition(hasText, 17, 22));

        final String textIs = "span:text-is('table')";
        assertTrue(SelectorSyntaxHelper.isAutoParameterizableRegion(textIs, 14, 19));

        final String containsPseudo = "div:contains('table')";
        assertTrue(SelectorSyntaxHelper.isAutoParameterizableRegion(containsPseudo, 14, 19));

        final String nestedHas = "div:has(span:has-text('table'))";
        assertTrue(SelectorSyntaxHelper.isAutoParameterizableRegion(nestedHas, 23, 28));

        final String pwText = "text=table";
        assertTrue(SelectorSyntaxHelper.isAutoParameterizableRegion(pwText, 5, 10));

        final String pwHasText = "has-text=table";
        assertTrue(SelectorSyntaxHelper.isAutoParameterizableRegion(pwHasText, 9, 14));

        final String pwRole = "role=button[name='Save']";
        assertTrue(SelectorSyntaxHelper.isIllegalPlaceholderPosition(pwRole, 5, 11));
        assertFalse(SelectorSyntaxHelper.isIllegalPlaceholderPosition(pwRole, 18, 22));

        // XPath text & attributes
        final String xpathText = "//td[text()='table']";
        assertTrue(SelectorSyntaxHelper.isAutoParameterizableRegion(xpathText, 13, 18));
        final String xpathContains = "//div[contains(text(), 'table')]";
        assertTrue(SelectorSyntaxHelper.isAutoParameterizableRegion(xpathContains, 24, 29));
        final String xpathAttr = "//div[@data-sku='table']";
        assertFalse(SelectorSyntaxHelper.isAutoParameterizableRegion(xpathAttr, 17, 22));
        assertFalse(SelectorSyntaxHelper.isIllegalPlaceholderPosition(xpathAttr, 17, 22));
        final String xpathEnum = "//input[@type='text']";
        assertTrue(SelectorSyntaxHelper.isIllegalPlaceholderPosition(xpathEnum, 15, 19));

        // Frame & shadow chains
        final String frameChain = "iframe[name='tenant-1'] >>> div:has-text('table')";
        assertTrue(SelectorSyntaxHelper.isAutoParameterizableRegion(frameChain, 13, 21));
        assertTrue(SelectorSyntaxHelper.isAutoParameterizableRegion(frameChain, 42, 47));

        final String shadowChain = ".wrapper >> input[type='search']::shadow button:has-text('table')";
        assertTrue(SelectorSyntaxHelper.isIllegalPlaceholderPosition(shadowChain, 24, 30));
        assertTrue(SelectorSyntaxHelper.isAutoParameterizableRegion(shadowChain, 58, 63));
    }

    @Test
    public void testLiteralSentinelsBlockedAcrossArgsWithAndWithoutPlaceholdersAndVerbatimExemption()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("basicAuth.protectedUrl", "http://localhost:8542/basic-auth/protected", false);
        sessionData.putDynamic("basicAuth.user", "neodymium", false);
        sessionData.putDynamic("basicAuth.password", "s3cr3tPass!", true);

        final PlaybookStep basicAuthStep = new PlaybookStep(
            "Open ${basicAuth.protectedUrl} using HTTP Basic Auth with username '${basicAuth.user}' and password '${basicAuth.password}'");
        final SanitizationContext basicAuthCtx = SanitizationContext.forStep(basicAuthStep, sessionData);

        // 1. [SENSITIVE_VALUE] when ${...} is completely absent in all args
        final ToolCall literalNoVars = new ToolCall(
            "c-sent-1",
            "navigate",
            MAPPER.createObjectNode()
                .put("url", "http://localhost:8542/basic-auth/protected")
                .put("username", "neodymium")
                .put("password", "[SENSITIVE_VALUE]")
        );
        final GuardResult res1 = ToolCallPlaceholderGuard.validateAndSanitize(literalNoVars, basicAuthCtx, sessionData, Set.of());
        assertFalse(res1.allowed());
        assertNotNull(res1.rejectionResult());
        assertTrue(res1.rejectionResult().content().contains("${basicAuth.password}"),
            "Sentinel rejection must guide LLM to exact sensitive placeholder");
        assertFalse(res1.rejectionResult().content().contains("s3cr3tPass!"));

        // 2. [REDACTED] in password when ${...} IS present in url
        final ToolCall redactedWithUrlVar = new ToolCall(
            "c-sent-2",
            "navigate",
            MAPPER.createObjectNode()
                .put("url", "${basicAuth.protectedUrl}")
                .put("username", "${basicAuth.user}")
                .put("password", "[REDACTED]")
        );
        final GuardResult res2 = ToolCallPlaceholderGuard.validateAndSanitize(redactedWithUrlVar, basicAuthCtx, sessionData, Set.of());
        assertFalse(res2.allowed());
        assertTrue(res2.rejectionResult().content().contains("${basicAuth.password}"));

        // 3. URL-encoded %5BSENSITIVE_VALUE%5D and %5BREDACTED%5D in url authority
        final ToolCall encodedUrlSentinel = new ToolCall(
            "c-sent-3",
            "navigate",
            MAPPER.createObjectNode()
                .put("url", "http://neodymium:%5BSENSITIVE_VALUE%5D@localhost:8542/basic-auth/protected")
        );
        final GuardResult res3 = ToolCallPlaceholderGuard.validateAndSanitize(encodedUrlSentinel, basicAuthCtx, sessionData, Set.of());
        assertFalse(res3.allowed());
        assertTrue(res3.rejectionResult().content().contains("${basicAuth.password}"));
        assertTrue(res3.rejectionResult().content().contains("dedicated credential argument"),
            "URL sentinel feedback should tell LLM to use dedicated credential field instead of embedding in url");

        final ToolCall encodedRedacted = new ToolCall(
            "c-sent-3b",
            "navigate",
            MAPPER.createObjectNode()
                .put("url", "http://neodymium:%5BREDACTED%5D@localhost:8542/basic-auth/protected")
        );
        assertFalse(ToolCallPlaceholderGuard.validateAndSanitize(encodedRedacted, basicAuthCtx, sessionData, Set.of()).allowed());

        // 4. Unmapped [MASKED_VAR_*] / [MASKED_URL_PASSWORD_*] in fill and fill_form
        final ToolCall maskedFill = new ToolCall(
            "c-sent-4",
            "fill",
            MAPPER.createObjectNode().put("selector", "#pw").put("text", "[MASKED_VAR_basicAuth.password]")
        );
        assertFalse(ToolCallPlaceholderGuard.validateAndSanitize(maskedFill, basicAuthCtx, sessionData, Set.of()).allowed());

        final ArrayNode ffFields = MAPPER.createArrayNode();
        ffFields.add(MAPPER.createObjectNode().put("selector", "#pw").put("value", "[SENSITIVE_VALUE]"));
        final ObjectNode ffArgs = MAPPER.createObjectNode();
        ffArgs.set("fields", ffFields);
        final ToolCall maskedFillForm = new ToolCall("c-sent-5", "fill_form", ffArgs);
        assertFalse(ToolCallPlaceholderGuard.validateAndSanitize(maskedFillForm, basicAuthCtx, sessionData, Set.of()).allowed());

        // 5. Verbatim exemption: literal "[REDACTED]" authored in step instruction must pass
        final PlaybookStep verbatimStep = new PlaybookStep("Verify #log displays \"[REDACTED]\"");
        final SanitizationContext verbatimCtx = SanitizationContext.forStep(verbatimStep, sessionData);
        final ToolCall verbatimAssert = new ToolCall(
            "c-verbatim",
            "assert_text",
            MAPPER.createObjectNode().put("selector", "#log").put("expectedText", "[REDACTED]")
        );
        assertTrue(ToolCallPlaceholderGuard.validateAndSanitize(verbatimAssert, verbatimCtx, sessionData, Set.of()).allowed());
    }

    @Test
    public void testBareSensitiveVarNamesAndQuotedCredentialPlaceholdersBlocked()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("basicAuth.protectedUrl", "http://localhost:8542/basic-auth/protected", false);
        sessionData.putDynamic("basicAuth.user", "neodymium", false);
        sessionData.putDynamic("basicAuth.password", "s3cr3tPass!", true);
        sessionData.putDynamic("label", "Welcome", false);

        final PlaybookStep basicAuthStep = new PlaybookStep(
            "Open ${basicAuth.protectedUrl} using HTTP Basic Auth with username '${basicAuth.user}' and password '${basicAuth.password}'");
        final SanitizationContext basicAuthCtx = SanitizationContext.forStep(basicAuthStep, sessionData);

        // 1. Bare sensitive variable name (unquoted and quoted) without ${...}
        final ToolCall bareVarCall = new ToolCall(
            "c-bare-1",
            "navigate",
            MAPPER.createObjectNode()
                .put("url", "${basicAuth.protectedUrl}")
                .put("username", "${basicAuth.user}")
                .put("password", "basicAuth.password")
        );
        final GuardResult bareRes1 = ToolCallPlaceholderGuard.validateAndSanitize(bareVarCall, basicAuthCtx, sessionData, Set.of());
        assertFalse(bareRes1.allowed());
        assertTrue(bareRes1.rejectionResult().content().contains("${basicAuth.password}"));

        final ToolCall quotedBareVarCall = new ToolCall(
            "c-bare-2",
            "navigate",
            MAPPER.createObjectNode()
                .put("url", "${basicAuth.protectedUrl}")
                .put("username", "${basicAuth.user}")
                .put("password", "'basicAuth.password'")
        );
        assertFalse(ToolCallPlaceholderGuard.validateAndSanitize(quotedBareVarCall, basicAuthCtx, sessionData, Set.of()).allowed());

        // 2. Quoted sensitive placeholder in password ('${...}' and "${...}")
        final ToolCall singleQuotedPass = new ToolCall(
            "c-q-pass-1",
            "navigate",
            MAPPER.createObjectNode()
                .put("url", "${basicAuth.protectedUrl}")
                .put("username", "${basicAuth.user}")
                .put("password", "'${basicAuth.password}'")
        );
        final GuardResult qPassRes1 = ToolCallPlaceholderGuard.validateAndSanitize(singleQuotedPass, basicAuthCtx, sessionData, Set.of());
        assertFalse(qPassRes1.allowed());
        assertTrue(qPassRes1.rejectionResult().content().contains("without surrounding quotes"));
        assertTrue(qPassRes1.rejectionResult().content().contains("${basicAuth.password}"));

        final ToolCall doubleQuotedPass = new ToolCall(
            "c-q-pass-2",
            "navigate",
            MAPPER.createObjectNode()
                .put("url", "${basicAuth.protectedUrl}")
                .put("username", "${basicAuth.user}")
                .put("password", "\"${basicAuth.password}\"")
        );
        assertFalse(ToolCallPlaceholderGuard.validateAndSanitize(doubleQuotedPass, basicAuthCtx, sessionData, Set.of()).allowed());

        // 3. Quoted non-sensitive navigate username credential placeholder
        final ToolCall quotedUser = new ToolCall(
            "c-q-user",
            "navigate",
            MAPPER.createObjectNode()
                .put("url", "${basicAuth.protectedUrl}")
                .put("username", "'${basicAuth.user}'")
                .put("password", "${basicAuth.password}")
        );
        final GuardResult qUserRes = ToolCallPlaceholderGuard.validateAndSanitize(quotedUser, basicAuthCtx, sessionData, Set.of());
        assertFalse(qUserRes.allowed());
        assertTrue(qUserRes.rejectionResult().content().contains("${basicAuth.user}"));

        // 4. Clean unquoted placeholders pass
        final ToolCall validNav = new ToolCall(
            "c-valid-nav",
            "navigate",
            MAPPER.createObjectNode()
                .put("url", "${basicAuth.protectedUrl}")
                .put("username", "${basicAuth.user}")
                .put("password", "${basicAuth.password}")
        );
        assertTrue(ToolCallPlaceholderGuard.validateAndSanitize(validNav, basicAuthCtx, sessionData, Set.of()).allowed());

        // 5. Quoted non-sensitive placeholder in assert_text remains allowed (literal quotes in UI text)
        final PlaybookStep quoteAssertStep = new PlaybookStep("Verify #banner shows \"${label}\"");
        final ToolCall quoteAssertCall = new ToolCall(
            "c-q-assert",
            "assert_text",
            MAPPER.createObjectNode().put("selector", "#banner").put("expectedText", "\"${label}\"")
        );
        assertTrue(ToolCallPlaceholderGuard.validateAndSanitize(
            quoteAssertCall, SanitizationContext.forStep(quoteAssertStep, sessionData), sessionData, Set.of()).allowed());
    }

    @Test
    public void testSameVariableAllowedInTextMatcherSelectorAndExpectedText()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("productName", "Running Shoes", false);
        final PlaybookStep step = new PlaybookStep("Verify \"${productName}\" is listed in the cart");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);

        final ToolCall call = new ToolCall(
            "c-same-var",
            "assert_text",
            MAPPER.createObjectNode()
                .put("selector", ".cart-item:has-text('${productName}')")
                .put("expectedText", "${productName}")
        );
        final GuardResult result = ToolCallPlaceholderGuard.validateAndSanitize(call, ctx, sessionData, Set.of());
        assertTrue(result.allowed());
        assertEquals(".cart-item:has-text('${productName}')", result.effectiveCall().arguments().path("selector").asText());
        assertEquals("${productName}", result.effectiveCall().arguments().path("expectedText").asText());
    }

    @Test
    public void testBranchNestedCallsValidatedWithPerToolFieldKinds()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "table", false);
        sessionData.putDynamic("targetState", "visible", false);
        sessionData.putDynamic("secretToken", "Tok-Secret99", true);

        final PlaybookStep step = new PlaybookStep("If ${searchTerm} state ${targetState} enter ${secretToken}");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);

        // 1. Nested non-sensitive structural selector & enum state must be unwound per nested tool kind, while valid expectedText stays
        final ObjectNode condOk = MAPPER.createObjectNode();
        condOk.put("tool", "assert_element_state");
        condOk.set("arguments", MAPPER.createObjectNode()
            .put("selector", ".grid ${searchTerm}")
            .put("state", "${targetState}"));
        final ObjectNode thenOk = MAPPER.createObjectNode();
        thenOk.put("tool", "assert_text");
        thenOk.set("arguments", MAPPER.createObjectNode()
            .put("selector", "#echo:has-text('${searchTerm}')")
            .put("expectedText", "${searchTerm}"));
        final ObjectNode branchArgs = MAPPER.createObjectNode();
        branchArgs.set("condition", MAPPER.createArrayNode().add(condOk));
        branchArgs.set("then", MAPPER.createArrayNode().add(thenOk));
        branchArgs.set("else", MAPPER.createArrayNode());

        final GuardResult okRes = ToolCallPlaceholderGuard.validateAndSanitize(
            new ToolCall("c-br-ok", "branch", branchArgs), ctx, sessionData, Set.of());
        assertTrue(okRes.allowed());
        final JsonNode resCondArgs = okRes.effectiveCall().arguments().path("condition").get(0).path("arguments");
        assertEquals(".grid table", resCondArgs.path("selector").asText());
        assertEquals("visible", resCondArgs.path("state").asText());
        final JsonNode resThenArgs = okRes.effectiveCall().arguments().path("then").get(0).path("arguments");
        assertEquals("#echo:has-text('${searchTerm}')", resThenArgs.path("selector").asText());
        assertEquals("${searchTerm}", resThenArgs.path("expectedText").asText());

        // 2. Nested sensitive placeholder inside selector or prose-unallowlisted field must be rejected without leaking secret
        final ObjectNode badThen = MAPPER.createObjectNode();
        badThen.put("tool", "click");
        badThen.set("arguments", MAPPER.createObjectNode().put("selector", "#btn-${secretToken}"));
        final ObjectNode badBranchArgs = MAPPER.createObjectNode();
        badBranchArgs.set("condition", MAPPER.createArrayNode());
        badBranchArgs.set("then", MAPPER.createArrayNode().add(badThen));
        final GuardResult badRes = ToolCallPlaceholderGuard.validateAndSanitize(
            new ToolCall("c-br-bad", "branch", badBranchArgs), ctx, sessionData, Set.of());
        assertFalse(badRes.allowed());
        assertFalse(badRes.feedbackMessage().contains("Tok-Secret99"));
    }

    @Test
    public void testRelativeXpathNthMatchAndFrameNameSelectorsPermitted()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "table", false);
        sessionData.putDynamic("frameName", "checkout-frame", false);

        final PlaybookStep step = new PlaybookStep("Interact with ${searchTerm} inside frame ${frameName}");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);

        final String relXpath1 = ".//td[text()='${searchTerm}']";
        final String relXpath2 = "./span[contains(., '${searchTerm}')]";
        final String nthMatch = ":nth-match(button:has-text('${searchTerm}'), 1)";
        final String frameSel = "frame[name='${frameName}']";

        assertEquals(RegionKind.TEXT_MATCHER, SelectorSyntaxHelper.classifySpan(
            relXpath1, relXpath1.indexOf("${"), relXpath1.indexOf('}') + 1));
        assertEquals(RegionKind.TEXT_MATCHER, SelectorSyntaxHelper.classifySpan(
            relXpath2, relXpath2.indexOf("${"), relXpath2.indexOf('}') + 1));
        assertEquals(RegionKind.TEXT_MATCHER, SelectorSyntaxHelper.classifySpan(
            nthMatch, nthMatch.indexOf("${"), nthMatch.indexOf('}') + 1));
        assertEquals(RegionKind.IFRAME_NAME_ATTR, SelectorSyntaxHelper.classifySpan(
            frameSel, frameSel.indexOf("${"), frameSel.indexOf('}') + 1));

        for (final String sel : Set.of(relXpath1, relXpath2, nthMatch))
        {
            final ToolCall call = new ToolCall("c-sel", "click", MAPPER.createObjectNode().put("selector", sel));
            final GuardResult res = ToolCallPlaceholderGuard.validateAndSanitize(call, ctx, sessionData, Set.of());
            assertTrue(res.allowed());
            assertEquals(sel, res.effectiveCall().arguments().path("selector").asText());
        }

        final ToolCall frameCall = new ToolCall(
            "c-fr",
            "click",
            MAPPER.createObjectNode().put("frame", frameSel).put("selector", "#ok")
        );
        final GuardResult frameRes = ToolCallPlaceholderGuard.validateAndSanitize(frameCall, ctx, sessionData, Set.of());
        assertTrue(frameRes.allowed());
        assertEquals(frameSel, frameRes.effectiveCall().arguments().path("frame").asText());
    }

    @Test
    public void testFlatBranchStoreAssertAttributeAndRoleNameAndParentXpath()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("searchTerm", "table", false);
        sessionData.putDynamic("productName", "Running Shoes", false);
        sessionData.putDynamic("savedPrice", "99.00", false);

        final PlaybookStep step = new PlaybookStep(
            "Verify \"${productName}\" and ${searchTerm} in flat branch");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);

        // 1. Flat branch store with "name" + flat branch with placeholder in "tool" metadata
        final ObjectNode flatStore = MAPPER.createObjectNode()
            .put("tool", "store")
            .put("name", "savedPrice")
            .put("selector", ".grid ${searchTerm}");
        final ObjectNode flatBadTool = MAPPER.createObjectNode()
            .put("tool", "${searchTerm}")
            .put("selector", "#ok");
        final ObjectNode branchArgs = MAPPER.createObjectNode();
        branchArgs.set("condition", MAPPER.createArrayNode().add(flatStore));
        branchArgs.set("then", MAPPER.createArrayNode().add(flatBadTool));
        branchArgs.set("else", MAPPER.createArrayNode());

        final GuardResult branchRes = ToolCallPlaceholderGuard.validateAndSanitize(
            new ToolCall("c-br-flat", "branch", branchArgs), ctx, sessionData, Set.of());
        assertTrue(branchRes.allowed());
        final JsonNode outStore = branchRes.effectiveCall().arguments().path("condition").get(0);
        assertEquals("savedPrice", outStore.path("name").asText(), "store 'name' must stay intact");
        assertEquals(".grid table", outStore.path("selector").asText(), "Illegal structural selector inside flat branch store must unwind");
        final JsonNode outBadTool = branchRes.effectiveCall().arguments().path("then").get(0);
        assertEquals("table", outBadTool.path("tool").asText(), "Placeholder inside 'tool' metadata must unwind as SKIP");

        // 2. Playwright role=link[name='${productName}'] + expectedText='${productName}' under budget=1
        final ToolCall roleCall = new ToolCall(
            "c-role",
            "assert_text",
            MAPPER.createObjectNode()
                .put("selector", "role=link[name='${productName}']")
                .put("expectedText", "${productName}")
        );
        final GuardResult roleRes = ToolCallPlaceholderGuard.validateAndSanitize(roleCall, ctx, sessionData, Set.of());
        assertTrue(roleRes.allowed());
        assertEquals("role=link[name='${productName}']", roleRes.effectiveCall().arguments().path("selector").asText());
        assertEquals("${productName}", roleRes.effectiveCall().arguments().path("expectedText").asText());

        // 3. Parent relative XPath ../td[text()='${searchTerm}']
        final String parentXpath = "../td[text()='${searchTerm}']";
        assertEquals(RegionKind.TEXT_MATCHER, SelectorSyntaxHelper.classifySpan(
            parentXpath, parentXpath.indexOf("${"), parentXpath.indexOf('}') + 1));
        final ToolCall xpathCall = new ToolCall(
            "c-pxpath",
            "click",
            MAPPER.createObjectNode().put("selector", parentXpath)
        );
        final GuardResult xpathRes = ToolCallPlaceholderGuard.validateAndSanitize(xpathCall, ctx, sessionData, Set.of());
        assertTrue(xpathRes.allowed());
        assertEquals(parentXpath, xpathRes.effectiveCall().arguments().path("selector").asText());

        // 4. frameId validated under FieldKind.SELECTOR (unwinds bare structural class, keeps iframe[name=...])
        final ToolCall bareFrameId = new ToolCall(
            "c-fid-bare",
            "click",
            MAPPER.createObjectNode().put("frameId", "iframe.${searchTerm}").put("selector", "#ok")
        );
        final GuardResult bareFrameRes = ToolCallPlaceholderGuard.validateAndSanitize(bareFrameId, ctx, sessionData, Set.of());
        assertTrue(bareFrameRes.allowed());
        assertEquals("iframe.table", bareFrameRes.effectiveCall().arguments().path("frameId").asText());

        final ToolCall namedFrameId = new ToolCall(
            "c-fid-name",
            "click",
            MAPPER.createObjectNode().put("frameId", "iframe[name='${searchTerm}']").put("selector", "#ok")
        );
        final GuardResult namedFrameRes = ToolCallPlaceholderGuard.validateAndSanitize(namedFrameId, ctx, sessionData, Set.of());
        assertTrue(namedFrameRes.allowed());
        assertEquals("iframe[name='${searchTerm}']", namedFrameRes.effectiveCall().arguments().path("frameId").asText());
    }

    @Test
    public void testTransitivelySensitivePlaceholdersBlockedOnIllegalPlacementBareNameAndQuotes()
    {
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("secret.pin", "9017", true);
        sessionData.putDynamic("pinCode", "PIN${secret.pin}", false);

        final PlaybookStep step = new PlaybookStep("Enter \"${pinCode}\" into #pin");
        final SanitizationContext ctx = SanitizationContext.forStep(step, sessionData);

        // 1. Misplaced in bare CSS selector must reject with feedback instead of unwinding plaintext "PIN9017"
        final ToolCall illegalSelectorCall = new ToolCall(
            "c-trans-sel",
            "click",
            MAPPER.createObjectNode().put("selector", "#${pinCode}")
        );
        final GuardResult selRes = ToolCallPlaceholderGuard.validateAndSanitize(illegalSelectorCall, ctx, sessionData, Set.of());
        assertFalse(selRes.allowed(), "Transitively sensitive placeholder in bare selector must be rejected");
        assertFalse(selRes.rejectionResult().content().contains("PIN9017"));
        assertFalse(selRes.rejectionResult().content().contains("9017"));

        // 2. Bare variable name without ${...} must be rejected
        final ToolCall bareVarCall = new ToolCall(
            "c-trans-bare",
            "fill",
            MAPPER.createObjectNode().put("selector", "#pin").put("text", "pinCode")
        );
        final GuardResult bareRes = ToolCallPlaceholderGuard.validateAndSanitize(bareVarCall, ctx, sessionData, Set.of());
        assertFalse(bareRes.allowed(), "Bare transitively sensitive variable name must be rejected");
        assertTrue(bareRes.rejectionResult().content().contains("${pinCode}"));

        // 3. Quoted placeholder wrapping '${pinCode}' must be rejected
        final ToolCall quotedVarCall = new ToolCall(
            "c-trans-quoted",
            "fill",
            MAPPER.createObjectNode().put("selector", "#pin").put("text", "'${pinCode}'")
        );
        final GuardResult quotedRes = ToolCallPlaceholderGuard.validateAndSanitize(quotedVarCall, ctx, sessionData, Set.of());
        assertFalse(quotedRes.allowed(), "Quoted transitively sensitive placeholder must be rejected");

        // 4. Valid unquoted placeholder in data field is allowed
        final ToolCall validCall = new ToolCall(
            "c-trans-ok",
            "fill",
            MAPPER.createObjectNode().put("selector", "#pin").put("text", "${pinCode}")
        );
        final GuardResult okRes = ToolCallPlaceholderGuard.validateAndSanitize(validCall, ctx, sessionData, Set.of());
        assertTrue(okRes.allowed());
    }
}
