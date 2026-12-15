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
package org.neodymium.ai.tool.guard;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.tool.SimpleToolContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolContext;
import org.neodymium.ai.tool.ToolRegistry;

/**
 * Unit tests verifying {@link NavigationProvenanceInterceptor} Rules A, B, and C,
 * scheme safety, secret sanitization, and strike escalation.
 *
 * @author AI-generated: Claude Opus 4.6
 * @author Xceptance GmbH 2026
 */
public class NavigationProvenanceInterceptorTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private AtomicReference<String> activeBrowserUrl;

    private ExecutionContext executionContext;

    private ToolContext toolContext;

    private NavigationProvenanceInterceptor interceptor;

    @BeforeEach
    public void setUp()
    {
        System.clearProperty("neodymium.ai.navigation.guard.enabled");
        System.clearProperty("neodymium.ai.navigation.allowedHosts");
        AiConfiguration.resetInstance();

        this.activeBrowserUrl = new AtomicReference<>("https://www.ifolor.de/fotogeschenke");
        this.executionContext = new ExecutionContext(new SessionData());
        ExecutionContext.setActiveContext(this.executionContext);

        this.toolContext = new SimpleToolContext(new ToolRegistry());
        this.toolContext.setVariable("neodymium.executionContext", this.executionContext);

        this.interceptor = new NavigationProvenanceInterceptor(AiConfiguration.getInstance(), this.activeBrowserUrl::get);
    }

    @AfterEach
    public void tearDown()
    {
        ExecutionContext.setActiveContext(null);
        System.clearProperty("neodymium.ai.navigation.guard.enabled");
        System.clearProperty("neodymium.ai.navigation.allowedHosts");
        AiConfiguration.resetInstance();
    }

    @Test
    public void testNonNavigateToolsPassImmediately()
    {
        setInstruction("Click on first available product");
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "#product-1");

        final InterceptionVerdict verdict = this.interceptor.intercept(new ToolCall("c1", "click", args), this.toolContext);

        Assertions.assertTrue(verdict.isAllowed());
    }

    @Test
    public void testRuleABlankBrowserAllowsAnyHttpUrlStartOrMidTest()
    {
        this.activeBrowserUrl.set("about:blank");
        setInstruction("Open the Hugo Boss online shop");

        final InterceptionVerdict v1 = this.interceptor.intercept(navCall("https://www.hugoboss.com/de"), this.toolContext);
        Assertions.assertTrue(v1.isAllowed());

        // Mid-test newly opened blank tab (null or data:,) also allows loading an HTTP(S) URL
        this.activeBrowserUrl.set("data:,");
        setInstruction("Open Google");
        final InterceptionVerdict v2 = this.interceptor.intercept(navCall("https://www.google.de"), this.toolContext);
        Assertions.assertTrue(v2.isAllowed());
    }

    @Test
    public void testRuleABlocksSelfBlankingBypassFromActivePageUnlessInstructed()
    {
        this.activeBrowserUrl.set("https://www.ifolor.de/");
        setInstruction("Click on first available product");

        final InterceptionVerdict blocked = this.interceptor.intercept(navCall("about:blank"), this.toolContext);
        Assertions.assertFalse(blocked.isAllowed());

        // Explicitly instructed about:blank is allowed
        final ToolContext freshStepCtx = newStepContext("Navigate to about:blank");
        final InterceptionVerdict allowed = this.interceptor.intercept(navCall("about:blank"), freshStepCtx);
        Assertions.assertTrue(allowed.isAllowed());
    }

    @Test
    public void testUnsafeSchemesAreImmediatelyRejectedEvenOnBlankBrowser()
    {
        this.activeBrowserUrl.set("about:blank");
        setInstruction("Open javascript:alert(1)");

        final InterceptionVerdict jsVerdict = this.interceptor.intercept(navCall("javascript:alert(1)"), this.toolContext);
        Assertions.assertEquals(InterceptionVerdict.Decision.REJECT, jsVerdict.decision());

        final InterceptionVerdict fileVerdict = this.interceptor.intercept(navCall("file:///etc/passwd"), this.toolContext);
        Assertions.assertEquals(InterceptionVerdict.Decision.REJECT, fileVerdict.decision());

        final InterceptionVerdict dataVerdict = this.interceptor.intercept(navCall("data:text/html,<h1>x</h1>"), this.toolContext);
        Assertions.assertEquals(InterceptionVerdict.Decision.REJECT, dataVerdict.decision());
    }

    @Test
    public void testUserInfoSpoofBlockedWhileLegitimateBasicAuthAllowed()
    {
        this.activeBrowserUrl.set("https://www.ifolor.de/");
        setInstruction("Open https://www.ifolor.de/account");

        // Spoofed userinfo pointing to evil.com is blocked
        final InterceptionVerdict spoof = this.interceptor.intercept(
                navCall("https://www.ifolor.de@evil.com/account"), this.toolContext);
        Assertions.assertFalse(spoof.isAllowed());

        // Legitimate Basic Auth to instructed host is allowed
        final ToolContext authCtx = newStepContext("Open https://staging.ifolor.de/ with username user and password secret");
        final InterceptionVerdict basicAuth = this.interceptor.intercept(
                navCall("https://user:secret@staging.ifolor.de/"), authCtx);
        Assertions.assertTrue(basicAuth.isAllowed());
    }

    @Test
    public void testRuleBBlocksDefect120CrossCountryAndBrandNameCollisions()
    {
        this.activeBrowserUrl.set("https://www.ifolor.de/fotogeschenke");
        setInstruction("Click the Ifolor logo in the header");

        // Defect #120: jumping from .de to .ch despite brand name "Ifolor" in instruction
        final InterceptionVerdict crossCountry = this.interceptor.intercept(navCall("https://www.ifolor.ch"), this.toolContext);
        Assertions.assertFalse(crossCountry.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, crossCountry.decision());

        // Same-site cheating via navigate when instruction only said "Click the Ifolor logo"
        final ToolContext step2 = newStepContext("Click the Ifolor logo in the header");
        final InterceptionVerdict sameSiteCheat = this.interceptor.intercept(navCall("https://www.ifolor.de/"), step2);
        Assertions.assertFalse(sameSiteCheat.isAllowed());
    }

    @Test
    public void testRuleBAllowsBareDomainsWwwAndRegistrableSubdomainsWithoutStagingDowngrade()
    {
        this.activeBrowserUrl.set("https://www.ifolor.de/");

        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://www.google.de/"), newStepContext("Open google.de.")).isAllowed());

        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://test.com"), newStepContext("Visit www.test.com")).isAllowed());

        // Registrable domain in step allows subdomain expansion (ifolor.ch -> shop.ifolor.ch)
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://shop.ifolor.ch/gifts"), newStepContext("Open ifolor.ch")).isAllowed());

        // Explicit staging subdomain in step MUST NOT allow downgrading to production www.ifolor.de
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("https://www.ifolor.de"), newStepContext("Open https://staging.ifolor.de")).isAllowed());

        // Partial TLD prefix ("test.co" vs "test.com") MUST NOT match
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("https://www.test.co"), newStepContext("Open test.com")).isAllowed());
    }

    @Test
    public void testRuleCRelativePathsQuotesBracketsPunctuationAndQueryRoots()
    {
        this.activeBrowserUrl.set("https://shop.example.de/catalog");

        // Whitespace, ASCII quotes, typographic quotes, parens, Markdown links, colon, sentence period, trailing slash
        Assertions.assertTrue(this.interceptor.intercept(navCall("/cart"), newStepContext("Navigate to /cart")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(navCall("https://shop.example.de/cart"), newStepContext("Open \"/cart\"")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(navCall("/cart/"), newStepContext("Open '/cart'")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(navCall("/cart"), newStepContext("Open `/cart`")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(navCall("/warenkorb"), newStepContext("Öffne „/warenkorb“")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(navCall("/cart"), newStepContext("Open the cart (/cart)")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(navCall("/cart"), newStepContext("Open [Shopping Cart](/cart)")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(navCall("/cart"), newStepContext("Navigate to url:/cart.")).isAllowed());

        // Query & anchor root paths: /?a=b, ?a=b, /#section, quoted "/"
        Assertions.assertTrue(this.interceptor.intercept(navCall("/?a=b"), newStepContext("Open /?a=b")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://shop.example.de/?lang=de&view=grid"),
                newStepContext("Navigate to \"/?lang=de&view=grid\"")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(navCall("/?a=b"), newStepContext("Open ?a=b")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(navCall("/#pricing"), newStepContext("Open /#pricing")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(navCall("/"), newStepContext("Navigate to \"/\"")).isAllowed());
    }

    @Test
    public void testRuleCBlocksProseSlashesPrefixTruncationAndUncommandedQuerySearch()
    {
        this.activeBrowserUrl.set("https://shop.example.de/catalog");

        // Slash-separated UI labels, spaced slashes, dates
        Assertions.assertFalse(this.interceptor.intercept(navCall("/cart"), newStepContext("Click Login/Cart")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(navCall("/"), newStepContext("Click Login / Cart")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(navCall("/2028"), newStepContext("Enter expiry 12/2028")).isAllowed());

        // Prefix truncation (/cartridge vs /cart)
        Assertions.assertFalse(this.interceptor.intercept(navCall("/cart"), newStepContext("Open /cartridge")).isAllowed());

        // Uncommanded site-search query or guessed slug
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("/wanddekoration"), newStepContext("Select 'Wanddekoration' from navigation")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("/?q=Wanddekoration"), newStepContext("Select 'Wanddekoration' from navigation")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("?check=total"), newStepContext("Is the cart empty? Check total")).isAllowed());
    }

    @Test
    public void testSecondUnauthorizedAttemptInSameStepEscalatesToReject()
    {
        this.activeBrowserUrl.set("https://www.ifolor.de/");
        final ToolContext stepCtx = newStepContext("Click on first available product");

        final InterceptionVerdict firstAttempt = this.interceptor.intercept(navCall("https://www.ifolor.ch"), stepCtx);
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, firstAttempt.decision());

        final InterceptionVerdict secondAttempt = this.interceptor.intercept(navCall("https://www.ifolor.at"), stepCtx);
        Assertions.assertEquals(InterceptionVerdict.Decision.REJECT, secondAttempt.decision());

        // Fresh step context resets counter back to RETRY_WITH_FEEDBACK
        final ToolContext nextStepCtx = newStepContext("Click checkout");
        final InterceptionVerdict nextStepFirstAttempt = this.interceptor.intercept(navCall("https://www.ifolor.ch"), nextStepCtx);
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, nextStepFirstAttempt.decision());
    }

    @Test
    public void testSessionVariablesAndSecretSanitizationAndConfigOverrides()
    {
        this.activeBrowserUrl.set("https://www.ifolor.de/");
        this.executionContext.getSessionData().putDynamic("secretToken", "SUPER_SECRET_TOKEN_999", true);
        setInstruction("Click submit");

        final InterceptionVerdict blockedSecret = this.interceptor.intercept(
                navCall("https://evil.example.com/?token=${secretToken}"), this.toolContext);
        Assertions.assertFalse(blockedSecret.isAllowed());
        Assertions.assertFalse(blockedSecret.reason().contains("SUPER_SECRET_TOKEN_999"),
                "Sensitive session value must never leak into rejection reason");

        // Allowed hosts config
        System.setProperty("neodymium.ai.navigation.allowedHosts", "sso.corp.internal, partner.co.uk");
        AiConfiguration.resetInstance();
        final NavigationProvenanceInterceptor configuredInterceptor =
                new NavigationProvenanceInterceptor(AiConfiguration.getInstance(), this.activeBrowserUrl::get);
        Assertions.assertTrue(configuredInterceptor.intercept(
                navCall("https://login.partner.co.uk/oauth"), newStepContext("Complete login")).isAllowed());

        // Guard disabled config
        System.setProperty("neodymium.ai.navigation.guard.enabled", "false");
        AiConfiguration.resetInstance();
        final NavigationProvenanceInterceptor disabledInterceptor =
                new NavigationProvenanceInterceptor(AiConfiguration.getInstance(), this.activeBrowserUrl::get);
        Assertions.assertTrue(disabledInterceptor.intercept(
                navCall("https://anywhere.example.org"), newStepContext("Click button")).isAllowed());
    }

    @Test
    public void testHostAttachedRootQueryBlocksPathEscapeAndParentOrQueryTruncationBlocked()
    {
        this.activeBrowserUrl.set("https://other.example.de/");

        // Host-attached /?query in step MUST block escaping to /admin on that host
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("https://shop.example.de/admin"),
                newStepContext("Open https://shop.example.de/?lang=en")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://shop.example.de/?lang=en"),
                newStepContext("Open https://shop.example.de/?lang=en")).isAllowed());

        this.activeBrowserUrl.set("https://shop.example.de/catalog");

        // Parent-path truncation, query stripping, and fragment stripping MUST be blocked
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("/products"),
                newStepContext("Open /products/winter-boots")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("/cart"),
                newStepContext("Open /cart?promo=SAVE10")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("/cart"),
                newStepContext("Open /cart#summary")).isAllowed());

        // Trailing slash, sentence question/exclamation punctuation, and benign query addition on instructed path stay allowed
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("/cart"),
                newStepContext("Open /cart/")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("/cart"),
                newStepContext("Open \"/cart/\"")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("/cart"),
                newStepContext("Did you open /cart?")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("/cart?ref=header"),
                newStepContext("Open /cart")).isAllowed());
    }

    @Test
    public void testTrailingSlashFollowedBySentencePunctuationAndTruncationGuards()
    {
        this.activeBrowserUrl.set("https://www.canyon.com/de-de/bikes/");

        // Non-root URL with trailing slash followed by sentence-ending punctuation (., ?, !) at EOF, mid-sentence, or before closing delimiter
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://www.canyon.com/de-de/"),
                newStepContext("Open the Canyon homepage URL https://www.canyon.com/de-de/.")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://www.canyon.com/de-de"),
                newStepContext("Open the Canyon homepage URL https://www.canyon.com/de-de/.")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://www.canyon.com/de-de/"),
                newStepContext("Open https://www.canyon.com/de-de/. Then verify the header.")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://www.canyon.com/de-de/"),
                newStepContext("Open \"https://www.canyon.com/de-de/.\"")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://www.canyon.com/de-de/"),
                newStepContext("Did you open https://www.canyon.com/de-de/?")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://www.canyon.com/de-de/"),
                newStepContext("Open https://www.canyon.com/de-de/!")).isAllowed());

        // Relative path with trailing slash followed by sentence-ending punctuation
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("/de-de/"),
                newStepContext("Navigate to /de-de/.")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("/de-de"),
                newStepContext("Did you open /de-de/?")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("/de-de/"),
                newStepContext("Open /de-de/!")).isAllowed());

        // Root URL with trailing slash followed by sentence-ending punctuation
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://www.canyon.com/"),
                newStepContext("Open https://www.canyon.com/.")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://www.canyon.com/"),
                newStepContext("Did you open https://www.canyon.com/?")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://www.canyon.com/"),
                newStepContext("Open https://www.canyon.com/!")).isAllowed());

        // Negative guards: query stripping, parent-path truncation on dot/bang segments, and path escape MUST remain blocked
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("https://www.canyon.com/de-de/"),
                newStepContext("Open https://www.canyon.com/de-de/?lang=en")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("https://www.canyon.com/de-de/"),
                newStepContext("Open https://www.canyon.com/de-de/.well-known")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("https://www.canyon.com/de-de/"),
                newStepContext("Open https://www.canyon.com/de-de/./sub")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("https://www.canyon.com/de-de/"),
                newStepContext("Open https://www.canyon.com/de-de/..")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("https://www.canyon.com/de-de/"),
                newStepContext("Open https://www.canyon.com/de-de/!promo")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("https://www.canyon.com/admin"),
                newStepContext("Open https://www.canyon.com/de-de/.")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("https://www.canyon.com/admin"),
                newStepContext("Open https://www.canyon.com/.well-known")).isAllowed());
    }

    @Test
    public void testPercentEncodingUnicodeIdnSpecialQueryCharsAndBaseUrlDoubleSlash()
    {
        this.activeBrowserUrl.set("https://shop.example.de/");

        // Idempotent %XX <-> UTF-8 equalization in both directions (including uppercase umlaut %C3%9C)
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("/fotob%C3%BCcher"),
                newStepContext("Open /fotobücher")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("/Fotob%C3%9Ccher"),
                newStepContext("Open /Fotobücher")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("/fotobücher"),
                newStepContext("Open /fotob%C3%BCcher")).isAllowed());

        // Unencoded RFC 2396 chars ([], |, spaces) and literal '+' preservation
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("/products?ids[]=1&facet=size|M"),
                newStepContext("Open /products?ids[]=1&facet=size|M")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("/products?ids%5B%5D=1"),
                newStepContext("Open /products?ids[]=1")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("/search?q=a+b"),
                newStepContext("Open /search?q=a+b")).isAllowed());

        // IDN Unicode <-> Punycode host matching (without allowing suffix collision neumüller.de -> müller.de)
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://www.xn--mller-kva.de/angebote"),
                newStepContext("Open https://müller.de")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://müller.de"),
                newStepContext("Open https://xn--mller-kva.de")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("https://müller.de"),
                newStepContext("Open https://neumüller.de")).isAllowed());

        // ${baseUrl}/cart where baseUrl already has a trailing slash ("https://shop.example.de//cart")
        this.executionContext.getSessionData().putDynamic("baseUrl", "https://shop.example.de/", false);
        Assertions.assertTrue(this.interceptor.intercept(
                navCall("https://shop.example.de/cart"),
                newStepContext("Open ${baseUrl}/cart")).isAllowed());
        // Scheme double-slash https://cart.com MUST NOT match relative /cart
        Assertions.assertFalse(this.interceptor.intercept(
                navCall("/cart"),
                newStepContext("Verify external link https://cart.com")).isAllowed());
    }

    @Test
    public void testFeedbackRecommendationGuidesBothExactUrlRetryAndUiInteractionAndDynamicConfigReset()
    {
        this.activeBrowserUrl.set("https://www.ifolor.de/");
        final ToolContext stagingStepCtx = newStepContext("Open https://staging.ifolor.de");

        // Turn 1: LLM accidentally drops 'staging.' -> RETRY_WITH_FEEDBACK with non-misleading two-branch recommendation
        final InterceptionVerdict blockedWrongUrl = this.interceptor.intercept(
                navCall("https://www.ifolor.de"), stagingStepCtx);
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, blockedWrongUrl.decision());
        final String feedbackJson = blockedWrongUrl.rejectionResult().content();
        Assertions.assertTrue(feedbackJson.contains("call 'navigate' with that exact target unmodified"),
                "Feedback must tell LLM it can retry navigate with the exact URL from the step");
        Assertions.assertTrue(feedbackJson.contains("on-page UI elements"),
                "Feedback must also guide UI interaction when no URL was specified in the step");

        // Turn 2: LLM retries with exact URL from step -> ALLOWED
        final InterceptionVerdict correctedUrl = this.interceptor.intercept(
                navCall("https://staging.ifolor.de"), stagingStepCtx);
        Assertions.assertTrue(correctedUrl.isAllowed());

        // Default constructor dynamically respects AiConfiguration.resetInstance()
        final NavigationProvenanceInterceptor defaultCtorInterceptor = new NavigationProvenanceInterceptor();
        System.setProperty("neodymium.ai.navigation.guard.enabled", "false");
        AiConfiguration.resetInstance();
        Assertions.assertTrue(defaultCtorInterceptor.intercept(
                navCall("https://unlisted.example.org"), newStepContext("Click button")).isAllowed());
    }

    @Test
    public void testBasicAuthBlockedWhenStepHasNoCredentialsEvenOnBlankTab()
    {
        this.activeBrowserUrl.set(null);
        final ToolContext ctx = newStepContext("Open https://example.com");

        final InterceptionVerdict blocked = this.interceptor.intercept(
                navAuthCall("https://example.com", "admin", "SUPER_SECRET_42"), ctx);
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, blocked.decision());
        Assertions.assertFalse(blocked.reason().contains("SUPER_SECRET_42"),
                "Blocked reason must never leak password");
        Assertions.assertFalse(blocked.reason().contains("admin"),
                "Blocked reason must never leak username");

        // Blank optional username/password strings are treated as no auth and allowed
        Assertions.assertTrue(this.interceptor.intercept(
                navAuthCall("https://example.com", "", ""),
                newStepContext("Open https://example.com")).isAllowed());

        // URL paths containing 'password' or '401' without real credentials must NOT trigger auth allowance
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://example.com/forgot-password", "admin", "SUPER_SECRET_42"),
                newStepContext("Open https://example.com/forgot-password")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://example.com/error", "admin", "SUPER_SECRET_42"),
                newStepContext("Open https://example.com/error and verify 401 status")).isAllowed());

        // URL path segments or common words must NOT bypass Basic Auth provenance
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://example.com/admin", "admin", "secret"),
                newStepContext("Open https://example.com/admin")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://example.com/test", "test", "123"),
                newStepContext("Open https://example.com/test")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://example.com", "user", "password"),
                newStepContext("Open https://example.com and check the user profile")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://example.com/credentials", "admin", "SUPER_SECRET_42"),
                newStepContext("Open https://example.com/credentials")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://example.com", "admin", "SUPER_SECRET_42"),
                newStepContext("Open https://example.com and verify credentials are not required")).isAllowed());

        // Query parameters containing '@' must NOT be treated as authority userInfo
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://example.com/login?email=alice@example.com", "alice", "SUPER_SECRET_42"),
                newStepContext("Open https://example.com/login?email=alice@example.com")).isAllowed());

        // Negated Basic Auth cues must NOT bypass credential provenance
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "alice", "hunter2"),
                newStepContext("Open https://staging.example.com without HTTP Basic Auth and verify 401")).isAllowed());

        // Basic Auth cue without credentials in instruction or sessionData must reject hallucinated values
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "ghost", "wrong999"),
                newStepContext("Open https://staging.example.com using HTTP Basic Auth")).isAllowed());

        // Mixed literal + placeholder hallucination must be blocked even under a Basic Auth cue
        this.executionContext.getSessionData().putDynamic("basicUser", "alice", false);
        this.executionContext.getSessionData().putDynamic("basicPass", "hunter2", true);
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "${basicUser}extra", "${basicPass}"),
                newStepContext("Open https://staging.example.com using HTTP Basic Auth")).isAllowed());
    }

    @Test
    public void testBasicAuthAllowedWhenStepReferencesCredentialsAndStillEnforcesHostProvenance()
    {
        this.activeBrowserUrl.set(null);
        this.executionContext.getSessionData().putDynamic("basicUser", "alice", false);
        this.executionContext.getSessionData().putDynamic("basicPass", "hunter2", true);
        this.executionContext.getSessionData().putDynamic("basicEncodedPass", "abc%20def", true);

        // Allowed when step references credential placeholders (including non-English instructions)
        Assertions.assertTrue(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "${basicUser}", "${basicPass}"),
                newStepContext("Open https://staging.example.com with ${basicUser} and ${basicPass}")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "${basicUser}", "${basicPass}"),
                newStepContext("Öffne https://staging.example.com mit ${basicUser} und ${basicPass}")).isAllowed());

        // Allowed when tool args use unbracketed $var placeholders and step references ${var} or $var
        Assertions.assertTrue(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "$basicUser", "$basicPass"),
                newStepContext("Open https://staging.example.com with ${basicUser} and ${basicPass}")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "$basicUser", "$basicPass"),
                newStepContext("Open https://staging.example.com with $basicUser and $basicPass")).isAllowed());

        // Allowed when credentials are extracted from an instruction URL with embedded userInfo (including %20)
        Assertions.assertTrue(this.interceptor.intercept(
                navAuthCall("https://staging.example.com/protected", "alice", "hunter2"),
                newStepContext("Open https://alice:hunter2@staging.example.com/protected")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navAuthCall("https://staging.example.com/protected", "alice", "my pass"),
                newStepContext("Open https://alice:my%20pass@staging.example.com/protected")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navAuthCall("https://staging.example.com/protected", "alice", "my%20pass"),
                newStepContext("Open https://alice:my%20pass@staging.example.com/protected")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navAuthCall("https://staging.example.com/protected", "${basicUser}", "${basicPass}"),
                newStepContext("Open https://${basicUser}:${basicPass}@staging.example.com/protected")).isAllowed());

        // Allowed when literal or placeholder password contains percent-encoded characters (e.g. %20)
        Assertions.assertTrue(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "alice", "abc%20def"),
                newStepContext("Open https://staging.example.com with alice and abc%20def")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "alice", "${basicEncodedPass}"),
                newStepContext("Open https://staging.example.com with alice and abc def")).isAllowed());

        // Allowed when step explicitly mentions protocol-specific HTTP Basic Auth cue with known session credentials
        Assertions.assertTrue(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "alice", "hunter2"),
                newStepContext("Open https://staging.example.com using HTTP Basic Auth")).isAllowed());
        Assertions.assertTrue(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "${basicUser}", "${basicPass}"),
                newStepContext("Open https://staging.example.com with WWW-Authenticate")).isAllowed());

        // Host provenance is still enforced on active page even when credentials are present
        this.activeBrowserUrl.set("https://shop.example.com/");
        final InterceptionVerdict wrongHost = this.interceptor.intercept(
                navAuthCall("https://evil.example.com", "${basicUser}", "${basicPass}"),
                newStepContext("Open https://staging.example.com with ${basicUser} and ${basicPass}"));
        Assertions.assertFalse(wrongHost.isAllowed());

        // Negated cues (including verbs, contractions, post-cue, and non-English) remain blocked even with sessionData
        this.activeBrowserUrl.set(null);
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "alice", "hunter2"),
                newStepContext("Open https://staging.example.com without HTTP Basic Auth and verify 401")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "alice", "hunter2"),
                newStepContext("Open https://staging.example.com and do not use HTTP Basic Auth")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "alice", "hunter2"),
                newStepContext("Open https://staging.example.com and don't send Basic Auth")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "alice", "hunter2"),
                newStepContext("Never use Basic Auth when opening https://staging.example.com")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "alice", "hunter2"),
                newStepContext("Open https://staging.example.com where HTTP Basic Auth is not required")).isAllowed());
        Assertions.assertFalse(this.interceptor.intercept(
                navAuthCall("https://staging.example.com", "alice", "hunter2"),
                newStepContext("Öffne https://staging.example.com ohne HTTP Basic Auth")).isAllowed());
    }

    private void setInstruction(final String instruction)
    {
        this.executionContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, instruction);
    }

    private ToolContext newStepContext(final String instruction)
    {
        setInstruction(instruction);
        final SimpleToolContext ctx = new SimpleToolContext(new ToolRegistry());
        ctx.setVariable("neodymium.executionContext", this.executionContext);
        return ctx;
    }

    private static ToolCall navCall(final String url)
    {
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("url", url);
        return new ToolCall("nav-1", "navigate", args);
    }

    private static ToolCall navAuthCall(final String url, final String username, final String password)
    {
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("url", url);
        if (username != null)
        {
            args.put("username", username);
        }
        if (password != null)
        {
            args.put("password", password);
        }
        return new ToolCall("nav-auth-1", "navigate", args);
    }

    @Test
    public void testBlockedNavigationMessageUsesStepScopedProseSanitization()
    {
        this.activeBrowserUrl.set("https://shop.example.com/");
        this.executionContext.getSessionData().putDynamic("datasetHostToken", "admin", false);
        this.executionContext.getSessionData().putDynamic("unrefSecret", "SecretNavToken!77", true);

        final PlaybookStep step = new PlaybookStep("Click continue button");
        this.executionContext.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);

        final InterceptionVerdict verdict = this.interceptor.intercept(
            navCall("https://evil.example.org/admin?auth=SecretNavToken!77"),
            newStepContext("Click continue button")
        );

        Assertions.assertFalse(verdict.isAllowed());
        Assertions.assertFalse(verdict.reason().contains("${datasetHostToken}"),
            "Unreferenced dataset variable must not replace URL segments in provenance error");
        Assertions.assertTrue(verdict.reason().contains("admin"),
            "Concrete URL path 'admin' should stay readable");
        Assertions.assertFalse(verdict.reason().contains("SecretNavToken!77"),
            "Unreferenced secret must not leak in provenance error");
        Assertions.assertTrue(verdict.reason().contains("[REDACTED]"),
            "Unreferenced secret in provenance message should be redacted one-way");
    }

    @Test
    public void testBasicAuthRejectionOnCredentialStepGuidesPlaceholderRetentionAndRejectsQuotedOrBareVars()
    {
        this.activeBrowserUrl.set(null);
        this.executionContext.getSessionData().putDynamic("basicAuth.protectedUrl", "http://localhost:8542/basic-auth/protected", false);
        this.executionContext.getSessionData().putDynamic("basicAuth.user", "neodymium", false);
        this.executionContext.getSessionData().putDynamic("basicAuth.password", "s3cr3tPass!", true);
        this.executionContext.getSessionData().putDynamic("searchTerm", "table", false);

        final PlaybookStep basicAuthStep = new PlaybookStep(
            "Open ${basicAuth.protectedUrl} using HTTP Basic Auth with username '${basicAuth.user}' and password '${basicAuth.password}'");
        this.executionContext.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, basicAuthStep);

        // 1. Sentinel [SENSITIVE_VALUE] or wrong password on Basic Auth step must NOT tell LLM to omit credentials
        final ToolContext sentinelCtx = newStepContext(
            "Open http://localhost:8542/basic-auth/protected using HTTP Basic Auth with username 'neodymium' and password '${basicAuth.password}'");
        final InterceptionVerdict sentinelVerdict = this.interceptor.intercept(
            navAuthCall("${basicAuth.protectedUrl}", "${basicAuth.user}", "[SENSITIVE_VALUE]"),
            sentinelCtx
        );
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, sentinelVerdict.decision());
        Assertions.assertNotNull(sentinelVerdict.rejectionResult());
        final String sentinelContent = sentinelVerdict.rejectionResult().content();
        Assertions.assertFalse(sentinelContent.contains("omit 'username' and 'password'"),
            "Basic Auth step must never instruct LLM to omit credentials");
        Assertions.assertTrue(sentinelContent.contains("${basicAuth.password}"),
            "Feedback must identify exact credential placeholder(s)");
        Assertions.assertFalse(sentinelContent.contains("s3cr3tPass!"),
            "Feedback must never leak plaintext secret");

        final ToolContext wrongGuessCtx = newStepContext(
            "Open http://localhost:8542/basic-auth/protected using HTTP Basic Auth with username 'neodymium' and password '${basicAuth.password}'");
        final InterceptionVerdict wrongGuessVerdict = this.interceptor.intercept(
            navAuthCall("http://localhost:8542/basic-auth/protected", "neodymium", "wrongGuess"),
            wrongGuessCtx
        );
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, wrongGuessVerdict.decision());
        Assertions.assertFalse(wrongGuessVerdict.rejectionResult().content().contains("omit 'username' and 'password'"));
        Assertions.assertTrue(wrongGuessVerdict.rejectionResult().content().contains("${basicAuth.password}"));

        // 2. Quoted placeholders ('${basicAuth.user}', '${basicAuth.password}') must be rejected (no Loophole A bypass)
        final ToolContext quotedCtx = newStepContext(
            "Open http://localhost:8542/basic-auth/protected using HTTP Basic Auth with username '${basicAuth.user}' and password '${basicAuth.password}'");
        final InterceptionVerdict quotedPassVerdict = this.interceptor.intercept(
            navAuthCall("${basicAuth.protectedUrl}", "${basicAuth.user}", "'${basicAuth.password}'"),
            quotedCtx
        );
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, quotedPassVerdict.decision());
        Assertions.assertTrue(quotedPassVerdict.rejectionResult().content().contains("${basicAuth.password}"));
        Assertions.assertTrue(quotedPassVerdict.rejectionResult().content().contains("without surrounding quotes"));
        Assertions.assertFalse(quotedPassVerdict.rejectionResult().content().contains("omit 'username' and 'password'"));

        final ToolContext quotedUserCtx = newStepContext(
            "Open http://localhost:8542/basic-auth/protected using HTTP Basic Auth with username '${basicAuth.user}' and password '${basicAuth.password}'");
        final InterceptionVerdict quotedUserVerdict = this.interceptor.intercept(
            navAuthCall("${basicAuth.protectedUrl}", "'${basicAuth.user}'", "${basicAuth.password}"),
            quotedUserCtx
        );
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, quotedUserVerdict.decision());
        Assertions.assertTrue(quotedUserVerdict.rejectionResult().content().contains("${basicAuth.user}"));

        // 3. Bare variable name ("basicAuth.password") must NOT match inside ${basicAuth.password} (no Loophole B bypass)
        final ToolContext bareCtx = newStepContext(
            "Open http://localhost:8542/basic-auth/protected using HTTP Basic Auth with username '${basicAuth.user}' and password '${basicAuth.password}'");
        final InterceptionVerdict bareVerdict = this.interceptor.intercept(
            navAuthCall("${basicAuth.protectedUrl}", "${basicAuth.user}", "basicAuth.password"),
            bareCtx
        );
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, bareVerdict.decision());
        Assertions.assertTrue(bareVerdict.rejectionResult().content().contains("${basicAuth.password}"));
        Assertions.assertFalse(bareVerdict.rejectionResult().content().contains("omit 'username' and 'password'"));

        // 4. Non-English credential step without Basic Auth English cue still gives placeholder guidance
        final PlaybookStep germanStep = new PlaybookStep(
            "Öffne ${basicAuth.protectedUrl} mit '${basicAuth.user}' und '${basicAuth.password}'");
        this.executionContext.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, germanStep);
        final ToolContext germanCtx = newStepContext(
            "Öffne http://localhost:8542/basic-auth/protected mit 'neodymium' und '${basicAuth.password}'");
        final InterceptionVerdict germanVerdict = this.interceptor.intercept(
            navAuthCall("http://localhost:8542/basic-auth/protected", "neodymium", "[SENSITIVE_VALUE]"),
            germanCtx
        );
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, germanVerdict.decision());
        Assertions.assertFalse(germanVerdict.rejectionResult().content().contains("omit 'username' and 'password'"));
        Assertions.assertTrue(germanVerdict.rejectionResult().content().contains("${basicAuth.password}"));

        // 5. Non-auth compound step with non-sensitive variable still returns UNCOMMANDED_AUTH_RECOMMENDATION
        final PlaybookStep nonAuthCompoundStep = new PlaybookStep("Open https://example.com and search for ${searchTerm}");
        this.executionContext.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, nonAuthCompoundStep);
        final InterceptionVerdict nonAuthVerdict = this.interceptor.intercept(
            navAuthCall("https://example.com", "admin", "secret"),
            newStepContext("Open https://example.com and search for table")
        );
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, nonAuthVerdict.decision());
        Assertions.assertTrue(nonAuthVerdict.rejectionResult().content().contains("omit 'username' and 'password'"),
            "Non-auth compound step must retain UNCOMMANDED_AUTH_RECOMMENDATION");

        // 6. Negated Basic Auth cue still returns UNCOMMANDED_AUTH_RECOMMENDATION
        final PlaybookStep negatedStep = new PlaybookStep("Open ${basicAuth.protectedUrl} without HTTP Basic Auth and verify 401");
        this.executionContext.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, negatedStep);
        final InterceptionVerdict negatedVerdict = this.interceptor.intercept(
            navAuthCall("http://localhost:8542/basic-auth/protected", "neodymium", "${basicAuth.password}"),
            newStepContext("Open http://localhost:8542/basic-auth/protected without HTTP Basic Auth and verify 401")
        );
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, negatedVerdict.decision());
        Assertions.assertTrue(negatedVerdict.rejectionResult().content().contains("omit 'username' and 'password'"),
            "Negated Basic Auth step must retain UNCOMMANDED_AUTH_RECOMMENDATION");

        // 7. Expanded step.getInstruction() with rawInstruction still preserves ${basicAuth.user} in retry guidance
        final String expandedRawTemplate =
            "Open ${basicAuth.protectedUrl} using HTTP Basic Auth with username '${basicAuth.user}' and password '${basicAuth.password}'";
        final PlaybookStep expandedStep = new PlaybookStep(expandedRawTemplate);
        expandedStep.setInstruction(
            "Open http://localhost:8542/basic-auth/protected using HTTP Basic Auth with username 'neodymium' and password '${basicAuth.password}'");
        expandedStep.setRawInstruction(expandedRawTemplate);
        this.executionContext.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, expandedStep);
        final ToolContext expandedCtx = newStepContext(expandedStep.getInstruction());
        final InterceptionVerdict expandedVerdict = this.interceptor.intercept(
            navAuthCall("http://localhost:8542/basic-auth/protected", "neodymium", "[SENSITIVE_VALUE]"),
            expandedCtx
        );
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, expandedVerdict.decision());
        Assertions.assertTrue(expandedVerdict.rejectionResult().content().contains("${basicAuth.user}"),
            "Retry guidance must include ${basicAuth.user} from rawInstruction even when instruction is expanded");
        Assertions.assertTrue(expandedVerdict.rejectionResult().content().contains("${basicAuth.password}"));
    }
}
