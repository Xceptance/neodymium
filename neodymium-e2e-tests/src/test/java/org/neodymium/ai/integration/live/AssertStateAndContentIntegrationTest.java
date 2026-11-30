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

import static com.codeborne.selenide.Condition.editable;
import static com.codeborne.selenide.Condition.focused;
import static com.codeborne.selenide.Condition.hidden;
import static com.codeborne.selenide.Condition.readonly;
import static com.codeborne.selenide.Condition.selected;
import static com.codeborne.selenide.Condition.text;
import static com.codeborne.selenide.Selenide.$;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.junit.AiJudge;
import org.neodymium.ai.junit.AiLinter;
import org.neodymium.ai.junit.AiMode;
import org.neodymium.ai.junit.AiPlaybook;
import org.neodymium.ai.junit.NeodymiumAiTest;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.testing.BaseAiTest;
import org.neodymium.common.browser.Browser;

/**
 * Live integration test for the ASSERT action plugin covering selected, readonly, editable,
 * absence, hidden, text, count, unselected, and unfocused positive assertions.
 *
 * @author AI-generated: Gemini
 * @author Xceptance GmbH 2026
 */
@Browser("Chrome_headless")
@NeodymiumAiTest
@AiLinter(false)
@AiJudge({false, true})
@Tag("LiveAPI")
public class AssertStateAndContentIntegrationTest extends BaseAiTest
{
    /**
     * Set up test page URL before each test.
     *
     * @param session the thread-isolated AiSession
     */
    @BeforeEach
    public void setupProperties(final AiSession session) throws Exception
    {
        final String pageUrl = String.format("http://localhost:%d/AssertActionTest/testAssertHappyPath.html", server.getPort());
        session.data().putDynamic("assert.test.url", pageUrl, false);
    }

    /**
     * Sliced test case verifying select option state assertion.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertSelectedState.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testAssertSelectedState(final AiSession session) throws Exception
    {
        session.execute("""
            data:
              - testId: assertData
            steps: |
              Open ${assert.test.url} in the browser
              Assert that the 'opt-user' option is selected
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#opt-user").shouldBe(selected);
    }

    /**
     * Sliced test case verifying input readonly state assertion.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertReadonlyState.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testAssertReadonlyState(final AiSession session) throws Exception
    {
        session.execute("""
            data:
              - testId: assertData
            steps: |
              Open ${assert.test.url} in the browser
              Assert that the 'readonly-input' field is readonly
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#readonly-input").shouldBe(readonly);
    }

    /**
     * Sliced test case verifying input editable state assertion.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertEditableState.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testAssertEditableState(final AiSession session) throws Exception
    {
        session.execute("""
            data:
              - testId: assertData
            steps: |
              Open ${assert.test.url} in the browser
              Assert that the 'enabled-input' field is editable
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#enabled-input").shouldBe(editable);
    }

    /**
     * Sliced test case verifying absence assertion on non-existent element.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertNonExistentAbsence.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testAssertNonExistentAbsence(final AiSession session) throws Exception
    {
        session.execute("""
            data:
              - testId: assertData
            steps: |
              Open ${assert.test.url} in the browser
              Assert that the non-existent 'Ghost Element' is absent
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());
    }

    /**
     * Sliced test case verifying hidden element state assertion.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertHiddenState.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testAssertHiddenState(final AiSession session) throws Exception
    {
        session.execute("""
            data:
              - testId: assertData
            steps: |
              Open ${assert.test.url} in the browser
              Assert that the 'Secret Button' button is hidden
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#hidden-btn").shouldBe(hidden);
    }

    /**
     * Sliced test case verifying element text assertions.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertText.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testAssertText(final AiSession session) throws Exception
    {
        session.execute("""
            data:
              - testId: assertData
            steps: |
              Open ${assert.test.url} in the browser
              Assert that the welcome text is 'Welcome to our web store!'
              Assert that the total price contains 'CAD $ 120.00'
            """)
            .verifyMetrics()
            .hasStepCount(3)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#welcome-message").shouldHave(text("Welcome to our web store!"));
        $("#total-price").shouldHave(text("CAD $ 120.00"));
    }

    /**
     * Sliced test case verifying element count assertion.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertCount.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testAssertCount(final AiSession session) throws Exception
    {
        session.execute("""
            data:
              - testId: assertData
            steps: |
              Open ${assert.test.url} in the browser
              Assert that there are 2 radio buttons
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());
    }

    /**
     * Sliced test case verifying unselected option state assertion.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertUnselectedState.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testAssertUnselectedState(final AiSession session) throws Exception
    {
        session.execute("""
            data:
              - testId: assertData
            steps: |
              Open ${assert.test.url} in the browser
              Assert that the 'opt-admin' option is unselected
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#opt-admin").shouldNotBe(selected);
    }

    /**
     * Sliced test case verifying unfocused element state assertion.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertUnfocusedState.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testAssertUnfocusedState(final AiSession session) throws Exception
    {
        session.execute("""
            data:
              - testId: assertData
            steps: |
              Open ${assert.test.url} in the browser
              Assert that the 'disabled-input' field is unfocused
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#disabled-input").shouldNotBe(focused);
    }
}
