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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.junit.AiJudge;
import org.neodymium.ai.junit.AiLinter;
import org.neodymium.ai.junit.AiMode;
import org.neodymium.ai.junit.AiPlaybook;
import org.neodymium.ai.junit.NeodymiumAiTest;
import org.neodymium.ai.pipeline.ConclusiveFailureException;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.testing.BaseAiTest;
import org.neodymium.common.browser.Browser;

/**
 * Live integration test suite verifying natural language ordinal and content-row selection
 * across generic lists, first/last indexing, legacy cards, CSS grids, autocomplete suggestions,
 * cart drawers, exact-match negative boundaries, and intent-based lookups.
 *
 * @author AI-generated: Gemini
 * @author Xceptance GmbH 2026
 */
@Browser("Chrome_headless")
@Tag("AuraIntegration")
@Tag("LiveAPI")
@NeodymiumAiTest
@AiPlaybook("programmatic")
@AiLinter(false)
@AiJudge({false, true})
public class OrdinalComponentIntegrationTest extends BaseAiTest
{
    /**
     * Sets up test fixture URLs before each test execution.
     *
     * @param session the thread-isolated AiSession
     */
    @BeforeEach
    public void setupProperties(final AiSession session)
    {
        final String semanticUrl = String.format("http://localhost:%d/OrdinalChallengesTest/testOrdinalSemantic.html", server.getPort());
        final String legacyUrl = String.format("http://localhost:%d/OrdinalChallengesTest/testOrdinalLegacyBad.html", server.getPort());
        final String nonTableUrl = String.format("http://localhost:%d/OrdinalChallengesTest/testOrdinalModernNonTable.html", server.getPort());
        final String componentsUrl = String.format("http://localhost:%d/OrdinalChallengesTest/testOrdinalComponents.html", server.getPort());

        session.data().putDynamic("ordinal.test.semantic.url", semanticUrl, false);
        session.data().putDynamic("ordinal.test.legacy.url", legacyUrl, false);
        session.data().putDynamic("ordinal.test.nontable.url", nonTableUrl, false);
        session.data().putDynamic("ordinal.test.components.url", componentsUrl, false);
    }

    /**
     * Verifies clicking an element targeted with digit ordinal '3rd element' phrasing.
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClick3rdElementGenericList.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClick3rdElementGenericList(final AiSession session) throws Exception
    {
        session.execute("""
            steps: |
              Open ${ordinal.test.semantic.url} in the browser
              Click the 3rd element in catalog-list
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#status-message").shouldHave(exactText("Item 3 clicked: Audit Logs"));
    }

    /**
     * Verifies clicking the 'last' row directly in a semantic HTML5 table.
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickLastRowInSemanticTable.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClickLastRowInSemanticTable(final AiSession session) throws Exception
    {
        session.execute("""
            steps: |
              Open ${ordinal.test.semantic.url} in the browser
              Click the last row in table users-table
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#status-message").shouldHave(exactText("Row 5 clicked: #105 Evan Wright"));
    }

    /**
     * Verifies clicking the 'last' item in an unordered list collection.
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickLastItemInCatalogList.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClickLastItemInCatalogList(final AiSession session) throws Exception
    {
        session.execute("""
            steps: |
              Open ${ordinal.test.semantic.url} in the browser
              Click the last item in catalog-list
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#status-message").shouldHave(exactText("Item 6 clicked: Security Settings"));
    }

    /**
     * Verifies clicking the 'first' row in a table.
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickFirstRowInTable.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClickFirstRowInTable(final AiSession session) throws Exception
    {
        session.execute("""
            steps: |
              Open ${ordinal.test.semantic.url} in the browser
              Click the first row in table users-table
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#status-message").shouldHave(exactText("Row 1 clicked: #101 Alice Smith"));
    }

    /**
     * Verifies clicking the '3rd element' in legacy cards with duplicate IDs.
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClick3rdElementInLegacyCards.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClick3rdElementInLegacyCards(final AiSession session) throws Exception
    {
        session.execute("""
            steps: |
              Open ${ordinal.test.legacy.url} in the browser
              Click the 3rd element in legacy-cards
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#status-message").shouldHave(exactText("Item 3 selected"));
    }

    /**
     * Verifies clicking the 'last' row in a legacy bad table where row 0 is a header th.
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickLastRowInLegacyTable.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClickLastRowInLegacyTable(final AiSession session) throws Exception
    {
        session.execute("""
            steps: |
              Open ${ordinal.test.legacy.url} in the browser
              Click the last row in table legacy-orders
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#status-message").shouldHave(exactText("Order #1005 selected"));
    }

    /**
     * Verifies clicking the '3rd card' directly in a modern wrapped CSS grid.
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClick3rdCardInModernGrid.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClick3rdCardInModernGrid(final AiSession session) throws Exception
    {
        session.execute("""
            steps: |
              Open ${ordinal.test.nontable.url} in the browser
              Click the 3rd card in catalog-grid
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#status-message").shouldHave(exactText("Card 3 clicked: Wool Sweater"));
    }

    /**
     * Verifies clicking the 'last card' in a modern wrapped CSS grid.
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickLastCardInModernGrid.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClickLastCardInModernGrid(final AiSession session) throws Exception
    {
        session.execute("""
            steps: |
              Open ${ordinal.test.nontable.url} in the browser
              Click the last card in catalog-grid
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#status-message").shouldHave(exactText("Card 6 clicked: Leather Jacket"));
    }

    /**
     * Verifies clicking the 'last row' in a pure Tailwind CSS Grid div-table.
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickLastRowInTailwindTable.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClickLastRowInTailwindTable(final AiSession session) throws Exception
    {
        session.execute("""
            steps: |
              Open ${ordinal.test.nontable.url} in the browser
              Click the last row in tailwind-order-table
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#status-message").shouldHave(exactText("Row 4 clicked: REF-104"));
    }

    /**
     * Verifies clicking the '2nd element' in an autocomplete suggestions dropdown.
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClick2ndElementInSearchSuggestions.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClick2ndElementInSearchSuggestions(final AiSession session) throws Exception
    {
        session.execute("""
            steps: |
              Open ${ordinal.test.components.url} in the browser
              Click the 2nd element in search-suggestions
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#status-message").shouldHave(exactText("Navigated to Minimalist Terracotta Sweater"));
    }

    /**
     * Verifies directly clicking the 'last item' in a slide-out cart drawer.
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickLastCartItemDirectly.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClickLastCartItemDirectly(final AiSession session) throws Exception
    {
        session.execute("""
            steps: |
              Open ${ordinal.test.components.url} in the browser
              Click the last item in the cart drawer
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#status-message").shouldHave(exactText("Cart item clicked: Wool Socks"));
    }

    /**
     * Verifies that requesting an exact match for a misspelled row name ('Alica') fails fast
     * with {@link ConclusiveFailureException} instead of guessing a nearby user name.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickEditButtonInRowWithExactTypoNameFails.yaml")
    @AiMode(ExecutionMode.FORCE_RECORDING)
    @AiJudge(false)
    public void testClickEditButtonInRowWithExactTypoNameFails(final AiSession session)
    {
        assertSemanticStepFails(session, "Click the edit button in the row with the exact name 'Alica'");
    }

    /**
     * Verifies that the agent interprets role and action synonyms ('modify button', 'administrator user')
     * to click the 'Edit' button in the 'Admin' row.
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickModifyButtonForAdministratorUser.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClickModifyButtonForAdministratorUser(final AiSession session) throws Exception
    {
        executeAndVerifySemanticIntentStep(
            session,
            "Click the modify button for the administrator user",
            "Alice Smith edited");
    }

    /**
     * Verifies that the agent resolves a conceptual intent description ('payments and invoices')
     * to the matching catalog entry ('Billing and Subscriptions').
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickCatalogFeatureByIntent.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClickCatalogFeatureByIntent(final AiSession session) throws Exception
    {
        executeAndVerifySemanticIntentStep(
            session,
            "Click the feature related to payments and invoices in catalog-list",
            "Item 5 clicked: Billing and Subscriptions");
    }

    /**
     * Verifies that explicitly approximate phrasing ('similar to \'Alica\'') allows resolving the
     * intended 'Alice Smith' row while strict exact-match phrasing rejects the typo.
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickEditButtonInRowWithApproximateName.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClickEditButtonInRowWithApproximateName(final AiSession session) throws Exception
    {
        executeAndVerifySemanticIntentStep(
            session,
            "Click the edit button in the row for the user whose name is similar to 'Alica'",
            "Alice Smith edited");
    }

    /**
     * Verifies that an intent description unrelated to any catalog item fails fast instead of
     * clicking an arbitrary entry.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickCatalogFeatureWithUnmatchedIntentFails.yaml")
    @AiMode(ExecutionMode.FORCE_RECORDING)
    @AiJudge(false)
    public void testClickCatalogFeatureWithUnmatchedIntentFails(final AiSession session)
    {
        assertSemanticStepFails(
            session,
            "Click the feature related to shipping and warehouse logistics in catalog-list");
    }

    /**
     * Verifies that requesting an absent action ('delete button') on a valid user row ('administrator user')
     * fails fast rather than clicking the unrelated 'Edit' button.
     *
     * @param session the thread-isolated AiSession
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickDeleteButtonForAdministratorUserFails.yaml")
    @AiMode(ExecutionMode.FORCE_RECORDING)
    @AiJudge(false)
    public void testClickDeleteButtonForAdministratorUserFails(final AiSession session)
    {
        assertSemanticStepFails(session, "Click the delete button for the administrator user");
    }

    /**
     * Executes a two-step semantic page action and asserts full live/replay metrics and status text.
     *
     * @param session the thread-isolated AiSession
     * @param actionInstruction second step instruction targeting {@code testOrdinalSemantic.html}
     * @param expectedStatus expected {@code #status-message} text after execution
     * @throws Exception if execution fails
     */
    private void executeAndVerifySemanticIntentStep(
        final AiSession session,
        final String actionInstruction,
        final String expectedStatus) throws Exception
    {
        final String playbook = """
            steps: |
              Open ${ordinal.test.semantic.url} in the browser
              %s
            """.formatted(actionInstruction);

        session.execute(playbook)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#status-message").shouldHave(exactText(expectedStatus));
    }

    /**
     * Executes a two-step negative semantic boundary case with Visual RCA disabled and asserts
     * fail-fast {@link ConclusiveFailureException} with an untouched page status.
     *
     * @param session the thread-isolated AiSession
     * @param failingInstruction second step instruction expected to fail
     */
    private void assertSemanticStepFails(final AiSession session, final String failingInstruction)
    {
        // Disable Visual RCA on intentional negative tests to avoid extra diagnostic LLM calls.
        session.data().putDynamic("neodymium.ai.visualRca.enabled", false, false);
        final String playbook = """
            steps: |
              Open ${ordinal.test.semantic.url} in the browser
              %s
            """.formatted(failingInstruction);

        assertThrows(ConclusiveFailureException.class, () ->
        {
            session.execute(playbook);
        });

        $("#status-message").shouldHave(exactText("Ready"));
    }

    /**
     * Verifies clicking an action button in a row identified by content ('Alice').
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickEditButtonInRowWithAlice.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClickEditButtonInRowWithAlice(final AiSession session) throws Exception
    {
        session.execute("""
            steps: |
              Open ${ordinal.test.semantic.url} in the browser
              Click the edit button in the row with Alice as name
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#status-message").shouldHave(exactText("Alice Smith edited"));
    }

    /**
     * Verifies clicking an action button in a pure CSS grid row identified by content ('REF-102').
     *
     * @param session the thread-isolated AiSession
     * @throws Exception if execution fails
     */
    @AiPlaybook("/playbooks/integration/programmatic/OrdinalIntegrationTest_testClickInspectButtonInTailwindRowByCode.yaml")
    @AiMode({ExecutionMode.FORCE_RECORDING, ExecutionMode.REPLAY_STRICT, ExecutionMode.REPLAY_WITH_HEALING})
    public void testClickInspectButtonInTailwindRowByCode(final AiSession session) throws Exception
    {
        session.execute("""
            steps: |
              Open ${ordinal.test.nontable.url} in the browser
              Click the 'Inspect' button in the row with 'REF-102'
            """)
            .verifyMetrics()
            .hasStepCount(2)
            .hasNoSoftFailures()
            .onLive(m -> m.hasLlmCalls())
            .onReplay(m -> m.hasNoLlmCalls().wasNotHealed().hasAllStepsReplayed());

        $("#status-message").shouldHave(exactText("Viewing REF-102"));
    }
}
