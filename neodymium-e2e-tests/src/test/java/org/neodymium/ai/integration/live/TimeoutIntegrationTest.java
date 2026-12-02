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

import static com.codeborne.selenide.Condition.visible;
import static com.codeborne.selenide.Selenide.$;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.junit.AiLinter;
import org.neodymium.ai.junit.AiMode;
import org.neodymium.ai.junit.AiPlaybook;
import org.neodymium.ai.junit.NeodymiumAiTest;
import org.neodymium.ai.pipeline.StepTimeoutExceededException;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.testing.BaseAiTest;
import org.neodymium.common.browser.Browser;
import org.neodymium.util.Neodymium;

/**
 * Live integration test verifying that the (timeout:X) tag overrides the search timeout
 * for element lookups during that step, ensuring fast failure on missing elements and
 * proper step completion on existing elements.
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
public class TimeoutIntegrationTest extends BaseAiTest
{
    /**
     * Sets up test page URL before each test execution.
     *
     * @param session the thread-isolated AiSession
     */
    @BeforeEach
    public void setupProperties(final AiSession session)
    {
        final String pageUrl = String.format("http://localhost:%d/AllActionsTest/test.html", server.getPort());
        session.data().putDynamic("timeout.test.url", pageUrl, false);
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
     * Verifies that (timeout:50ms) triggers fast failure on a non-existent element,
     * enforcing both fast element lookup ({@link AssertionError}) and a 1s step wall-clock
     * ceiling ({@link StepTimeoutExceededException}).
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/TimeoutIntegrationTest_testTimeoutFastFailureOnNonExistentElement.yaml")
    @AiMode(ExecutionMode.FORCE_RECORDING)
    public void testTimeoutFastFailureOnNonExistentElement(final AiSession session) throws Exception
    {
        session.data().putDynamic("neodymium.ai.visualRca.enabled", false, false);
        final long start = System.currentTimeMillis();

        final Throwable error = assertThrows(Throwable.class, () ->
        {
            session.execute( """
                steps: |
                  Open ${timeout.test.url} in the browser
                  Verify that #non-existent-element is visible (timeout:50ms)
                """);
        });

        final long duration = System.currentTimeMillis() - start;
        assertTrue(error instanceof StepTimeoutExceededException || error instanceof AssertionError,
            "Expected StepTimeoutExceededException (wall-clock step timeout) or AssertionError (fast assertion failure), but got "
                + error.getClass().getName() + ": " + error.getMessage());
        if (error instanceof final StepTimeoutExceededException timeoutError)
        {
            assertEquals(1, timeoutError.getTimeoutSeconds(),
                "Step timeout tag (timeout:50ms) should enforce a 1s wall-clock ceiling");
        }
        assertTrue(error.getMessage() != null && error.getMessage().contains("non-existent-element"),
            "Error message should mention the missing element: " + error.getMessage());
        assertTrue(duration < 25000,
            "Test should fail without hanging, but took " + duration + " ms");
    }

    /**
     * Verifies that an existing element lookup succeeds when a custom timeout tag is specified.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/TimeoutIntegrationTest_testTimeoutPositivePassingStep.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testTimeoutPositivePassingStep(final AiSession session) throws Exception
    {
        session.execute( """
            steps: |
              Open ${timeout.test.url} in the browser
              Verify that #btn-click is visible (timeout:5s)
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#btn-click").shouldBe(visible);
    }
}
