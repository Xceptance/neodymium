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
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.junit.AiLinter;
import org.neodymium.ai.junit.AiMode;
import org.neodymium.ai.junit.AiPlaybook;
import org.neodymium.ai.junit.NeodymiumAiTest;
import org.neodymium.ai.pipeline.ExpectedBugNotReproducedException;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.testing.BaseAiTest;
import org.neodymium.common.browser.Browser;
import org.neodymium.util.Neodymium;

/**
 * Live integration test verifying that the (bug) tag
 * stops execution gracefully for expected failures without failing the test.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
@Browser("Chrome_headless")
@Tag("AuraIntegration")
@Tag("LiveAPI")
@NeodymiumAiTest
@AiPlaybook("programmatic")
@AiLinter(false)
public class BugIntegrationTest extends BaseAiTest
{
    /**
     * Disables Visual RCA for expected-bug failure scenarios before each test execution.
     */
    @BeforeEach
    public void setupProperties()
    {
        Neodymium.getData().put("neodymium.ai.visualRca.enabled", "false");
    }

    /**
     * Cleans up thread-local Visual RCA override after each test execution.
     */
    @AfterEach
    public void tearDownProperties()
    {
        Neodymium.getData().remove("neodymium.ai.visualRca.enabled");
    }

    /**
     * Executes Bug integration test in live, strict replay, and healing replay modes.
     * Verifies that a failing step tagged with (bug) halts execution gracefully without failing the test.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/BugIntegrationTest_testBug.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testBug(final AiSession session) throws Exception
    {
        final String pageUrl = String.format("http://localhost:%d/AllActionsTest/test.html", server.getPort());
        session.data().putDynamic("bug.test.url", pageUrl, false);

        session.execute( """
            steps: |
              Open ${bug.test.url} in the browser
              Verify that the title contains "Wrong Title" (bug: APP-123)
            """);
    }

    /**
     * Verifies that a succeeding step tagged with (bug) unexpectedly fails the test with ExpectedBugNotReproducedException.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/BugIntegrationTest_testBugUnexpectedSuccessFailsTest.yaml")
    @AiMode(ExecutionMode.FORCE_RECORDING)
    public void testBugUnexpectedSuccessFailsTest(final AiSession session) throws Exception
    {
        final String pageUrl = String.format("http://localhost:%d/AllActionsTest/test.html", server.getPort());
        session.data().putDynamic("bug.test.url", pageUrl, false);

        assertThrows(ExpectedBugNotReproducedException.class, () -> {
            session.execute( """
                steps: |
                  Open ${bug.test.url} in the browser
                  Verify that page title is 'All Actions Integration Test Page' (bug: expected_bug)
                """);
        });
    }

    /**
     * Verifies that a failing step tagged with (bug) (continue-on-error) logs the bug and continues execution.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/BugIntegrationTest_testBugContinueOnError.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testBugContinueOnError(final AiSession session) throws Exception
    {
        final String pageUrl = String.format("http://localhost:%d/AllActionsTest/test.html", server.getPort());
        session.data().putDynamic("bug.test.url", pageUrl, false);

        session.execute( """
            steps: |
              Open ${bug.test.url} in the browser
              Verify that the title contains "Wrong Title" (bug: APP-123) (continue-on-error) (no-healing)
              Click the button #btn-click
            """);

        $("#click-status").shouldHave(exactText("Clicked"));
    }
}
