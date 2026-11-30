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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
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
import org.neodymium.util.Neodymium;

/**
 * Live integration test verifying negative ASSERT failure scenarios throw {@link AssertionError}.
 *
 * @author AI-generated: Gemini
 * @author Xceptance GmbH 2026
 */
@Browser("Chrome_headless")
@NeodymiumAiTest
@AiLinter(false)
@AiJudge({false, true})
@Tag("LiveAPI")
public class AssertFailureIntegrationTest extends BaseAiTest
{
    /**
     * Set up test page URL and disable Visual RCA for intentional assertion failures before each test.
     *
     * @param session the thread-isolated AiSession
     */
    @BeforeEach
    public void setupProperties(final AiSession session) throws Exception
    {
        final String pageUrl = String.format("http://localhost:%d/AssertActionTest/testAssertHappyPath.html", server.getPort());
        session.data().putDynamic("assert.test.url", pageUrl, false);
        Neodymium.getData().put("neodymium.ai.visualRca.enabled", "false");
    }

    /**
     * Cleans up thread-local Visual RCA override after each test execution.
     */
    @AfterEach
    public void tearDownVisualRca()
    {
        Neodymium.getData().remove("neodymium.ai.visualRca.enabled");
    }

    /**
     * Verifies that incorrect page title assertion throws AssertionError in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertTitleFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertTitleFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the page title is 'Incorrect Title'
                """);
        });
    }

    /**
     * Verifies that incorrect URL assertion throws AssertionError in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertUrlFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertUrlFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that currentUrl contains 'nonexistent-page.html'
                """);
        });
    }

    /**
     * Verifies that incorrect element text assertion throws error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertTextFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertTextFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the welcome text 'Goodbye!' is visible
                """);
        });
    }

    /**
     * Verifies that visible hidden element assertion throws error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertVisibilityFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertVisibilityFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the hidden 'Secret Button' is visible
                """);
        });
    }

    /**
     * Verifies that hidden visible element assertion throws error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertInvisibilityFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertInvisibilityFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the 'Clickable Button' button is hidden
                """);
        });
    }

    /**
     * Verifies that existing non-existent element assertion throws error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertExistenceFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertExistenceFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the non-existent button exists
                """);
        });
    }

    /**
     * Verifies that focused unfocused element assertion throws error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertFocusFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertFocusFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the 'Clickable Button' button is focused
                """);
        });
    }

    /**
     * Verifies that incorrect element attribute assertion throws error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertAttributeFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertAttributeFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the 'Username Input' placeholder is 'Invalid Placeholder'
                """);
        });
    }

    /**
     * Verifies that asserting an unchecked checkbox is checked throws an error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertCheckboxFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertCheckboxFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the 'terms-opt' checkbox is checked
                """);
        });
    }

    /**
     * Verifies that asserting a disabled input is enabled throws an error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertDisabledFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertDisabledFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the 'disabled-input' field is enabled
                """);
        });
    }

    /**
     * Verifies that asserting a readonly input is editable throws an error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertReadonlyFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertReadonlyFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the 'readonly-input' field is editable
                """);
        });
    }

    /**
     * Verifies that asserting an unselected option is selected throws an error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertSelectedFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertSelectedFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the 'opt-admin' option is selected
                """);
        });
    }

    /**
     * Verifies that non-matching regex assertion throws an error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertRegexMismatchFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertRegexMismatchFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the welcome text matches '/^Goodbye.*/'
                """);
        });
    }

    /**
     * Verifies that asserting an unchecked radio button is checked throws an error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertRadioButtonFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertRadioButtonFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the 'plan-yearly' radio button is checked
                """);
        });
    }

    /**
     * Verifies that incorrect element value assertion throws error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertValueFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertValueFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the 'Username Input' value is 'WrongUser'
                """);
        });
    }

    /**
     * Verifies that asserting a visible element is absent throws an error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertAbsenceFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertAbsenceFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the 'Clickable Button' button is absent
                """);
        });
    }

    /**
     * Verifies that incorrect element count assertion throws error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertCountFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertCountFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that there are 5 radio buttons
                """);
        });
    }

    /**
     * Verifies that asserting a selected option is unselected throws an error in live replay.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertUnselectedFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertUnselectedFailure(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the 'opt-user' option is unselected
                """);
        });
    }

    /**
     * Verifies that asserting a selected option is unselected throws an error in live replay.
     * Use a not.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/AssertIntegrationTest_testAssertUnselectedFailure.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING})
    public void testAssertUnselectedFailureWithNot(final AiSession session) throws Exception
    {
        Assertions.assertThrows(AssertionError.class, () ->
        {
            session.execute("""
                steps: |
                  Open ${assert.test.url} in the browser
                  Assert that the 'opt-user' option is not selected
                """);
        });
    }
}
