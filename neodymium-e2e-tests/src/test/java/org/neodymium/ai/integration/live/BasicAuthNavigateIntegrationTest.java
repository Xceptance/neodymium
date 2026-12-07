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
package org.neodymium.ai.integration.live;

import static com.codeborne.selenide.Condition.exactText;
import static com.codeborne.selenide.Selenide.$;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.WebDriverRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.junit.AiMode;
import org.neodymium.ai.junit.AiPlaybook;
import org.neodymium.ai.junit.NeodymiumAiTest;
import org.neodymium.ai.model.PlaybookRecording;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.server.actionfixtures.ActionFixturesController;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.testing.BaseAiTest;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.common.browser.Browser;

/**
 * Live AI integration tests for built-in HTTP Basic Authentication in {@code navigate}:
 * <ul>
 *   <li>Unauthenticated navigation (including tricky URLs like {@code /forgot-password}) never sends auth.</li>
 *   <li>Layer 3 (CDP {@code HasAuthentication}) in Chrome headless with recording + strict replay + secret masking.</li>
 *   <li>Layer 2 (W3C WebDriver BiDi {@code Network}) in Firefox headless with recording + strict replay.</li>
 *   <li>Layer 1 (Selenide Proxy) when {@code Configuration.proxyEnabled} is enabled.</li>
 *   <li>Wrong credentials fail fast with 401 instead of hanging in an infinite retry loop.</li>
 * </ul>
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
@Tag("AuraIntegration")
@Tag("LiveAPI")
@NeodymiumAiTest
@AiPlaybook("programmatic")
public class BasicAuthNavigateIntegrationTest extends BaseAiTest
{
    @BeforeEach
    public void setupBasicAuthFixtures(final AiSession session)
    {
        final int port = server.getPort();
        session.data().putDynamic("basicAuth.protectedUrl",
                String.format("http://localhost:%d/basic-auth/protected", port), false);
        session.data().putDynamic("basicAuth.publicUrl",
                String.format("http://localhost:%d/basic-auth/public", port), false);
        session.data().putDynamic("basicAuth.forgotPasswordUrl",
                String.format("http://localhost:%d/basic-auth/forgot-password", port), false);
        session.data().putDynamic("basicAuth.user",
                ActionFixturesController.BASIC_AUTH_EXPECTED_USER, false);
        session.data().putDynamic("basicAuth.password",
                ActionFixturesController.BASIC_AUTH_EXPECTED_PASSWORD, true);
        session.data().putDynamic("basicAuth.wrongPassword", "definitelyWrongPass!", true);
    }

    /**
     * Verifies that navigating to unauthenticated pages (including a URL containing {@code forgot-password})
     * never activates Basic Auth and sends no {@code Authorization} header.
     *
     * @param session the thread-isolated AiSession
     */
    @Browser("Chrome_headless")
    @AiPlaybook("/playbooks/integration/programmatic/BasicAuthNavigateIntegrationTest_noAuth.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT})
    @ResourceLock(value = "selenide-global-config", mode = ResourceAccessMode.READ)
    public void testNavigateWithoutBasicAuthDoesNotSendCredentials(final AiSession session) throws Exception
    {
        final PlaybookRecording recording = session.execute("""
            steps: |
              Open ${basicAuth.publicUrl} in the browser
              Verify the page shows "NO_AUTH_HEADER"
              Open ${basicAuth.forgotPasswordUrl} in the browser
              Verify the page shows "NO_AUTH_HEADER"
            """);
        recording.verifyMetrics()
            .hasStepCount(4)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#auth-header-status").shouldHave(exactText("NO_AUTH_HEADER"));

        // Verify recorded navigate calls never included username or password
        for (final PlaybookStep step : recording.getRecordedSteps())
        {
            if (step.getToolCalls() == null)
            {
                continue;
            }
            for (final ToolCall call : step.getToolCalls())
            {
                if ("navigate".equals(call.toolName()) && call.arguments() != null)
                {
                    assertFalse(call.arguments().hasNonNull("username")
                            && !call.arguments().path("username").asText().isBlank(),
                            "Unauthenticated navigate call must not record a username");
                    assertFalse(call.arguments().hasNonNull("password")
                            && !call.arguments().path("password").asText().isBlank(),
                            "Unauthenticated navigate call must not record a password");
                }
            }
        }
    }

    /**
     * Verifies Layer 3 (CDP {@code HasAuthentication}) in Chrome headless, including recording
     * with secret sanitization and deterministic strict replay.
     *
     * @param session the thread-isolated AiSession
     */
    @Browser("Chrome_headless")
    @AiPlaybook("/playbooks/integration/programmatic/BasicAuthNavigateIntegrationTest_cdpChrome.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT})
    @ResourceLock(value = "selenide-global-config", mode = ResourceAccessMode.READ)
    public void testNavigateWithBasicAuthViaCdp(final AiSession session) throws Exception
    {
        final PlaybookRecording recording = session.execute("""
            steps: |
              Open ${basicAuth.protectedUrl} using HTTP Basic Auth with username '${basicAuth.user}' and password '${basicAuth.password}'
              Verify the page displays "Basic Auth Success"
            """);
        recording.verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("h1").shouldHave(exactText("Basic Auth Success"));
        $("#auth-user").shouldHave(exactText("Authenticated as: " + ActionFixturesController.BASIC_AUTH_EXPECTED_USER));
        assertNoPlaintextPasswordRecorded(recording, ActionFixturesController.BASIC_AUTH_EXPECTED_PASSWORD);
    }

    /**
     * Verifies Layer 2 (W3C WebDriver BiDi {@code Network}) in Firefox headless, where Neodymium
     * enables {@code webSocketUrl=true} by default.
     *
     * @param session the thread-isolated AiSession
     */
    @Browser("FF_headless")
    @AiPlaybook("/playbooks/integration/programmatic/BasicAuthNavigateIntegrationTest_bidiFirefox.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT})
    @ResourceLock(value = "selenide-global-config", mode = ResourceAccessMode.READ)
    public void testNavigateWithBasicAuthViaBiDi(final AiSession session) throws Exception
    {
        final PlaybookRecording recording = session.execute("""
            steps: |
              Open ${basicAuth.protectedUrl} using HTTP Basic Auth with username '${basicAuth.user}' and password '${basicAuth.password}'
              Verify the page displays "Basic Auth Success"
            """);
        recording.verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("h1").shouldHave(exactText("Basic Auth Success"));
        $("#auth-user").shouldHave(exactText("Authenticated as: " + ActionFixturesController.BASIC_AUTH_EXPECTED_USER));
        assertNoPlaintextPasswordRecorded(recording, ActionFixturesController.BASIC_AUTH_EXPECTED_PASSWORD);
    }

    /**
     * Verifies Layer 1 (Selenide Proxy) when {@code Configuration.proxyEnabled} is already enabled
     * before the browser starts.
     *
     * @param session the thread-isolated AiSession
     */
    @Browser("Chrome_headless")
    @AiPlaybook("/playbooks/integration/programmatic/BasicAuthNavigateIntegrationTest_selenideProxy.yaml")
    @AiMode(ExecutionMode.FORCE_RECORDING)
    @ResourceLock(value = "selenide-global-config", mode = ResourceAccessMode.READ_WRITE)
    public void testNavigateWithBasicAuthViaSelenideProxy(final AiSession session) throws Exception
    {
        final boolean prevProxyEnabled = Configuration.proxyEnabled;
        final String prevBrowser = Configuration.browser;
        final boolean prevHeadless = Configuration.headless;
        try
        {
            // Close the default non-proxy driver so Selenide starts a proxy-enabled Chrome session
            Selenide.closeWebDriver();
            Configuration.proxyEnabled = true;
            Configuration.browser = "chrome";
            Configuration.headless = true;

            final PlaybookRecording recording = session.execute("""
                steps: |
                  Open ${basicAuth.protectedUrl} using HTTP Basic Auth with username '${basicAuth.user}' and password '${basicAuth.password}'
                  Verify the page displays "Basic Auth Success"
                """);
            recording.verifyMetrics()
                .hasStepCount(2)
                .hasNoSoftFailures()
                .onLive(m -> m.hasLlmCalls());

            assertNotNull(WebDriverRunner.getSelenideProxy(),
                    "Expected Selenide proxy to be active for Layer 1 test");
            $("h1").shouldHave(exactText("Basic Auth Success"));
            $("#auth-user").shouldHave(exactText("Authenticated as: " + ActionFixturesController.BASIC_AUTH_EXPECTED_USER));
            assertNoPlaintextPasswordRecorded(recording, ActionFixturesController.BASIC_AUTH_EXPECTED_PASSWORD);
        }
        finally
        {
            Selenide.closeWebDriver();
            Configuration.proxyEnabled = prevProxyEnabled;
            Configuration.browser = prevBrowser;
            Configuration.headless = prevHeadless;
        }
    }

    /**
     * Verifies that invalid Basic Auth credentials fail fast with the 401 page instead of hanging
     * in an infinite authentication retry loop.
     *
     * @param session the thread-isolated AiSession
     */
    @Browser("Chrome_headless")
    @AiPlaybook("/playbooks/integration/programmatic/BasicAuthNavigateIntegrationTest_wrongCredentials.yaml")
    @AiMode(ExecutionMode.FORCE_RECORDING)
    @ResourceLock(value = "selenide-global-config", mode = ResourceAccessMode.READ)
    public void testNavigateWithWrongBasicAuthFailsFast(final AiSession session) throws Exception
    {
        final PlaybookRecording recording = session.execute("""
            steps: |
              Open ${basicAuth.protectedUrl} using HTTP Basic Auth with username '${basicAuth.user}' and password '${basicAuth.wrongPassword}'
              Verify the page displays "401 Unauthorized"
            """);
        recording.verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls());

        $("h1").shouldHave(exactText("401 Unauthorized"));
        assertNoPlaintextPasswordRecorded(recording, "definitelyWrongPass!");
    }

    private static void assertNoPlaintextPasswordRecorded(final PlaybookRecording recording, final String plaintextPassword)
    {
        if (recording == null || recording.getRecordedSteps() == null)
        {
            return;
        }
        for (final PlaybookStep step : recording.getRecordedSteps())
        {
            if (step.getToolCalls() == null)
            {
                continue;
            }
            for (final ToolCall call : step.getToolCalls())
            {
                if (call.arguments() != null)
                {
                    assertFalse(call.arguments().toString().contains(plaintextPassword),
                            "Recorded tool call must never contain plaintext password");
                }
            }
        }
    }
}
