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
package org.neodymium.ai.tool.browser;

import static com.codeborne.selenide.Condition.exactText;
import static com.codeborne.selenide.Selenide.$;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.WebDriverRunner;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.neodymium.ai.server.actionfixtures.ActionFixturesController;
import org.neodymium.ai.testing.BaseAiTest;
import org.neodymium.ai.tool.AiTool;
import org.neodymium.ai.tool.SimpleToolContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;
import org.neodymium.common.browser.Browser;
import org.neodymium.junit5.NeodymiumTest;

/**
 * Deterministic non-LLM browser integration tests for {@link BasicAuthHelper} and
 * {@link BrowserToolProvider}'s {@code navigate} tool across Chrome CDP, Firefox BiDi,
 * and Selenide Proxy transports.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
@Tag("AuraIntegration")
public class BasicAuthNavigateBrowserTest extends BaseAiTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @NeodymiumTest
    @Browser("Chrome_headless")
    @ResourceLock(value = "selenide-global-config", mode = ResourceAccessMode.READ_WRITE)
    public void testChromeCdpBasicAuthWithMultiSubresourcesAndProxyFallback() throws Exception
    {
        final String protectedAssetsUrl =
                String.format("http://localhost:%d/basic-auth/protected-with-assets", server.getPort());
        final JsonNode json = executeNavigateTool(
                protectedAssetsUrl,
                ActionFixturesController.BASIC_AUTH_EXPECTED_USER,
                ActionFixturesController.BASIC_AUTH_EXPECTED_PASSWORD);

        assertEquals("SUCCESS", json.path("status").asText());
        assertEquals("CDP", json.path("basicAuthTransport").asText());
        $("h1").shouldHave(exactText("Basic Auth Success"));
        $("#auth-user").shouldHave(exactText("Authenticated as: " + ActionFixturesController.BASIC_AUTH_EXPECTED_USER));
        $("#asset-status").shouldHave(exactText("ASSETS_LOADED"));

        // Verify Configuration.proxyEnabled=true on an already-started non-proxy driver falls back to CDP cleanly
        final boolean prevProxyEnabled = Configuration.proxyEnabled;
        try
        {
            Configuration.proxyEnabled = true;
            final BasicAuthHelper.BasicAuthResult fallbackResult = BasicAuthHelper.openWithBasicAuth(
                    String.format("http://localhost:%d/basic-auth/protected", server.getPort()),
                    ActionFixturesController.BASIC_AUTH_EXPECTED_USER,
                    ActionFixturesController.BASIC_AUTH_EXPECTED_PASSWORD);
            assertEquals(BasicAuthHelper.AuthTransport.CDP, fallbackResult.transport());
            $("h1").shouldHave(exactText("Basic Auth Success"));
        }
        finally
        {
            Configuration.proxyEnabled = prevProxyEnabled;
        }
    }

    @NeodymiumTest
    @Browser("Chrome_headless")
    @ResourceLock(value = "selenide-global-config", mode = ResourceAccessMode.READ)
    public void testChromeCdpWrongCredentialsFailFast() throws Exception
    {
        final String protectedUrl =
                String.format("http://localhost:%d/basic-auth/protected", server.getPort());
        final JsonNode json = executeNavigateTool(
                protectedUrl,
                ActionFixturesController.BASIC_AUTH_EXPECTED_USER,
                "definitelyWrongPass!");

        assertEquals("SUCCESS", json.path("status").asText());
        assertEquals("CDP", json.path("basicAuthTransport").asText());
        $("h1").shouldHave(exactText("401 Unauthorized"));
    }

    @NeodymiumTest
    @Browser("FF_headless")
    @ResourceLock(value = "selenide-global-config", mode = ResourceAccessMode.READ)
    public void testFirefoxBiDiBasicAuthMultiSubresourcesAndClearForDriver() throws Exception
    {
        final String protectedAssetsUrl =
                String.format("http://localhost:%d/basic-auth/protected-with-assets", server.getPort());
        final JsonNode json = executeNavigateTool(
                protectedAssetsUrl,
                ActionFixturesController.BASIC_AUTH_EXPECTED_USER,
                ActionFixturesController.BASIC_AUTH_EXPECTED_PASSWORD);

        assertEquals("SUCCESS", json.path("status").asText());
        assertEquals("BIDI", json.path("basicAuthTransport").asText());
        $("h1").shouldHave(exactText("Basic Auth Success"));
        $("#auth-user").shouldHave(exactText("Authenticated as: " + ActionFixturesController.BASIC_AUTH_EXPECTED_USER));
        $("#asset-status").shouldHave(exactText("ASSETS_LOADED"));

        BasicAuthHelper.clearForDriver(WebDriverRunner.getWebDriver());
    }

    @NeodymiumTest
    @Browser("FF_headless")
    @ResourceLock(value = "selenide-global-config", mode = ResourceAccessMode.READ)
    public void testFirefoxBiDiWrongCredentialsFailFast() throws Exception
    {
        final String protectedUrl =
                String.format("http://localhost:%d/basic-auth/protected", server.getPort());
        final JsonNode json = executeNavigateTool(
                protectedUrl,
                ActionFixturesController.BASIC_AUTH_EXPECTED_USER,
                "definitelyWrongPass!");

        assertEquals("SUCCESS", json.path("status").asText());
        assertEquals("BIDI", json.path("basicAuthTransport").asText());
        $("h1").shouldHave(exactText("401 Unauthorized"));
    }

    @NeodymiumTest
    @Browser("Chrome_headless")
    @ResourceLock(value = "selenide-global-config", mode = ResourceAccessMode.READ_WRITE)
    public void testSelenideProxyBasicAuth() throws Exception
    {
        final boolean prevProxyEnabled = Configuration.proxyEnabled;
        final String prevBrowser = Configuration.browser;
        final boolean prevHeadless = Configuration.headless;
        try
        {
            Selenide.closeWebDriver();
            Configuration.proxyEnabled = true;
            Configuration.browser = "chrome";
            Configuration.headless = true;

            final String protectedUrl =
                    String.format("http://localhost:%d/basic-auth/protected", server.getPort());
            final JsonNode json = executeNavigateTool(
                    protectedUrl,
                    ActionFixturesController.BASIC_AUTH_EXPECTED_USER,
                    ActionFixturesController.BASIC_AUTH_EXPECTED_PASSWORD);

            assertEquals("SUCCESS", json.path("status").asText());
            assertEquals("SELENIDE_PROXY", json.path("basicAuthTransport").asText());
            assertNotNull(WebDriverRunner.getSelenideProxy());
            assertTrue(BasicAuthHelper.hasAuthenticatedDriver(WebDriverRunner.getWebDriver()));
            $("h1").shouldHave(exactText("Basic Auth Success"));
            $("#auth-user").shouldHave(exactText("Authenticated as: " + ActionFixturesController.BASIC_AUTH_EXPECTED_USER));
        }
        finally
        {
            if (WebDriverRunner.hasWebDriverStarted())
            {
                BasicAuthHelper.clearForDriver(WebDriverRunner.getWebDriver());
            }
            Selenide.closeWebDriver();
            Configuration.proxyEnabled = prevProxyEnabled;
            Configuration.browser = prevBrowser;
            Configuration.headless = prevHeadless;
        }
    }

    private static JsonNode executeNavigateTool(
            final String url,
            final String username,
            final String password) throws Exception
    {
        final ToolRegistry registry = new ToolRegistry();
        BrowserToolProvider.registerBrowserTools(registry);
        final AiTool navigateTool = registry.getTool("navigate").orElseThrow();

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("url", url);
        args.put("username", username);
        args.put("password", password);

        final ToolResult result = navigateTool.execute(
                new ToolCall("nav-auth-browser", "navigate", args),
                new SimpleToolContext(registry));
        assertEquals(ToolResult.Status.SUCCESS, result.status(),
                "Expected navigate tool to succeed, got: " + result.content());
        return MAPPER.readTree(result.content());
    }
}
