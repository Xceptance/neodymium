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
package com.xceptance.aura.test.ui;

import static com.codeborne.selenide.Selenide.$;
import static com.codeborne.selenide.Selenide.$$;
import static com.codeborne.selenide.Selenide.open;

import com.codeborne.selenide.CollectionCondition;
import com.codeborne.selenide.Condition;
import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.ElementsCollection;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.SelenideElement;
import com.xceptance.aura.AuraManagerApplication;
import com.xceptance.neodymium.aura.AuraFileService;
import java.io.File;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * UI tests verifying the visual editor toolbar layout and separation
 * between local "Validate File" and on-demand "AI Review" buttons.
 *
 * @author AI-generated: Antigravity
 * @author Xceptance GmbH 2026
 */
@Tag("ui")
@Tag("aura-manager")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = AuraManagerApplication.class)
public final class AuraManagerEditorAiReviewToolbarTest
{
    private static final String TEST_PLAYBOOK = "AiReviewToolbarTest.yaml";

    @LocalServerPort
    private int port;

    @Autowired
    private AuraFileService fileService;

    @BeforeEach
    public final void setup()
    {
        Configuration.browser = "chrome";
        Configuration.headless = true;
        Configuration.screenshots = false;
        Configuration.savePageSource = false;
        if (new File("/usr/local/bin/google-chrome").exists())
        {
            Configuration.browserBinary = "/usr/local/bin/google-chrome";
        }

        cleanupTestFiles();
    }

    @AfterEach
    public final void teardown()
    {
        Selenide.closeWebDriver();
        cleanupTestFiles();
    }

    private void cleanupTestFiles()
    {
        if (fileService != null)
        {
            fileService.setActiveEditingFile("");
        }

        final String[] dirPaths = new String[] { "src/test/resources", "target/test-classes" };
        for (final String dirPath : dirPaths)
        {
            final File dir = new File(dirPath).getAbsoluteFile();
            final File file = new File(dir, TEST_PLAYBOOK);
            if (file.exists())
            {
                file.delete();
            }
        }
    }

    @Test
    public final void testAiReviewToolbarButtonPresentAndDistinctFromValidateFile() throws Exception
    {
        final String initialPlaybook = "steps: |\n"
                                     + "  Open https://example.com/test\n"
                                     + "  Validate headline is visible\n";

        this.fileService.saveYamlFileContent(TEST_PLAYBOOK, initialPlaybook);

        open("http://localhost:" + this.port + "/?file=" + TEST_PLAYBOOK);
        $("#editorPanel").shouldBe(Condition.visible);

        // Verify Validate File button exists and has btn-validate styling
        final SelenideElement validateBtn = $("#reviewStepsBtn");
        validateBtn.shouldBe(Condition.visible);
        validateBtn.shouldHave(Condition.cssClass("btn-validate"));
        Assertions.assertTrue(validateBtn.text().contains("Validate File"),
            "Expected 'Validate File' text, but got: " + validateBtn.text());

        // Verify AI Review button exists, has distinct btn-ai-review styling and auto_awesome icon
        final SelenideElement aiReviewBtn = $("#aiReviewBtn");
        aiReviewBtn.shouldBe(Condition.visible);
        aiReviewBtn.shouldHave(Condition.cssClass("btn-ai-review"));
        Assertions.assertTrue(aiReviewBtn.text().contains("AI Review"),
            "Expected 'AI Review' text, but got: " + aiReviewBtn.text());

        // Verify toolbar container is visible and aligned
        final SelenideElement editorActions = $(".editor-actions");
        editorActions.shouldBe(Condition.visible);
        Assertions.assertTrue(editorActions.isDisplayed());

        // Click Validate File - should trigger local validation successfully
        validateBtn.click();
        $(".var-prompt-card[data-type='validation-report']").shouldBe(Condition.visible);
        $(".btn-prompt-confirm").shouldBe(Condition.visible).click();
        $(".var-prompt-card[data-type='validation-report']").shouldNotBe(Condition.exist);
    }

    @Test
    public final void testMoveStepRetainsAdjacentSuggestionCards() throws Exception
    {
        final String initialPlaybook = "steps: |\n"
                                     + "  Open https://example.com/test\n"
                                     + "  Validate headline is visible\n";

        this.fileService.saveYamlFileContent(TEST_PLAYBOOK, initialPlaybook);

        open("http://localhost:" + this.port + "/?file=" + TEST_PLAYBOOK);
        $("#editorPanel").shouldBe(Condition.visible);

        // Render a suggestion card for step 1
        Selenide.executeJavaScript(
            "renderStepSuggestionCards([{"
            + "  stepIndex: 1,"
            + "  rawInstruction: 'Open https://example.com/test',"
            + "  category: 'VAGUE_TARGET',"
            + "  severity: 'WARNING',"
            + "  message: 'Ambiguous URL target',"
            + "  suggestedRewrite: 'Open https://example.com/login'"
            + "}]);"
        );

        $(".review-suggestion-card").shouldBe(Condition.visible);

        // Move step 1 down (now becomes step 2)
        $$("#stepsList .step-row").get(0).hover().$(".btn-move-down").shouldBe(Condition.visible).click();

        // Verify the suggestion card moved with the row and is now after the moved step
        final SelenideElement secondRow = $$("#stepsList .step-row").get(1);
        secondRow.$(".step-content").shouldHave(Condition.text("Open https://example.com/test"));

        // Click Apply Rewrite on the suggestion card
        $(".btn-apply-suggestion").shouldBe(Condition.visible).click();

        // Verify that step 2 was rewritten to login, while step 1 remains 'Validate headline is visible'
        secondRow.$(".step-content").shouldHave(Condition.text("Open https://example.com/login"));
        $$("#stepsList .step-row").get(0).$(".step-content").shouldHave(Condition.text("Validate headline is visible"));
        $(".review-suggestion-card").shouldNotBe(Condition.exist);
    }

    @Test
    public final void testInsertStepAfterRetainsSuggestionCardsOnOriginatingStep() throws Exception
    {
        final String initialPlaybook = "steps: |\n"
                                     + "  Open https://example.com/test\n"
                                     + "  Validate headline is visible\n";

        this.fileService.saveYamlFileContent(TEST_PLAYBOOK, initialPlaybook);

        open("http://localhost:" + this.port + "/?file=" + TEST_PLAYBOOK);
        $("#editorPanel").shouldBe(Condition.visible);

        // Render suggestion card for step 1
        Selenide.executeJavaScript(
            "renderStepSuggestionCards([{"
            + "  stepIndex: 1,"
            + "  rawInstruction: 'Open https://example.com/test',"
            + "  category: 'VAGUE_TARGET',"
            + "  severity: 'WARNING',"
            + "  message: 'Ambiguous URL target'"
            + "}]);"
        );

        $(".review-suggestion-card").shouldBe(Condition.visible);

        // Insert step after step 1
        Selenide.executeJavaScript("insertStepBelow(document.querySelectorAll('#stepsList .step-row')[0]);");

        // Verify total step rows is 3
        $$("#stepsList .step-row").shouldHave(CollectionCondition.size(3));

        // Verify the suggestion card is immediately after step 1, NOT after the newly inserted step
        final Boolean cardIsDirectSibling = Selenide.executeJavaScript(
            "const firstRow = document.querySelectorAll('#stepsList .step-row')[0];"
            + "return firstRow.nextElementSibling && firstRow.nextElementSibling.classList.contains('review-suggestion-card');"
        );
        Assertions.assertTrue(Boolean.TRUE.equals(cardIsDirectSibling),
            "Expected suggestion card to remain the immediate sibling following the originating step");
    }

    @Test
    public final void testMoveStepWithIncludeTreeCardRetainsSuggestionCard() throws Exception
    {
        final String initialPlaybook = "steps: |\n"
                                     + "  include: login.steps\n"
                                     + "  Validate headline is visible\n";

        this.fileService.saveYamlFileContent(TEST_PLAYBOOK, initialPlaybook);

        open("http://localhost:" + this.port + "/?file=" + TEST_PLAYBOOK);
        $("#editorPanel").shouldBe(Condition.visible);

        // Simulate expanded include tree card after step 1
        Selenide.executeJavaScript(
            "const firstRow = document.querySelectorAll('#stepsList .step-row')[0];"
            + "const treeCard = document.createElement('div');"
            + "treeCard.id = 'includeTreeCard_1';"
            + "treeCard.className = 'include-tree-card';"
            + "treeCard.innerText = 'Mock Include Tree';"
            + "firstRow.after(treeCard);"
        );

        // Render suggestion card for step 1
        Selenide.executeJavaScript(
            "renderStepSuggestionCards([{"
            + "  stepIndex: 1,"
            + "  rawInstruction: 'include: login.steps',"
            + "  category: 'INCOMPLETE_STEP',"
            + "  severity: 'WARNING',"
            + "  message: 'Missing include parameters'"
            + "}]);"
        );

        $(".review-suggestion-card").shouldBe(Condition.visible);

        // Move step 1 down past step 2
        $$("#stepsList .step-row").get(0).hover().$(".btn-move-down").shouldBe(Condition.visible).click();

        // Verify the suggestion card and treeCard moved with the row below step 2
        final Boolean correctSequencing = Selenide.executeJavaScript(
            "const rows = document.querySelectorAll('#stepsList .step-row');"
            + "const movedRow = rows[1];"
            + "const next1 = movedRow.nextElementSibling;"
            + "const next2 = next1 ? next1.nextElementSibling : null;"
            + "return next1 && next1.classList.contains('include-tree-card') "
            + "    && next2 && next2.classList.contains('review-suggestion-card');"
        );
        Assertions.assertTrue(Boolean.TRUE.equals(correctSequencing),
            "Expected [step-row] -> [includeTreeCard] -> [review-suggestion-card] sequence after move");
    }

    @Test
    public final void testAiReviewFindingsFromIncludedFragmentRouteToUnanchoredPromptDialogWithoutCorruptingCallerSteps() throws Exception
    {
        final String initialPlaybook = "steps: |\n"
                                     + "  Open https://example.com/test\n"
                                     + "  include: login.steps\n"
                                     + "  Click checkout button\n";

        this.fileService.saveYamlFileContent(TEST_PLAYBOOK, initialPlaybook);

        open("http://localhost:" + this.port + "/?file=" + TEST_PLAYBOOK);
        $("#editorPanel").shouldBe(Condition.visible);

        // Simulate AI review returning a finding for a step that originated inside login.steps (stepIndex = 2 in flattened list)
        // Since 'Type username' is NOT a row in the caller DOM, it must NOT latch onto caller step 2 (include: login.steps)
        Selenide.executeJavaScript(
            "renderStepSuggestionCards([{\n"
            + "  stepIndex: 2,\n"
            + "  sourceFile: 'login.steps',\n"
            + "  rawInstruction: 'Type username into email field',\n"
            + "  category: 'VAGUE_TARGET',\n"
            + "  severity: 'WARNING',\n"
            + "  message: 'Username target locator is ambiguous',\n"
            + "  suggestedRewrite: 'Type username into #email-input'\n"
            + "}]);\n"
        );

        // Verify NO suggestion card was attached inside #stepsList (which would risk overwriting the caller step or include)
        $("#stepsList .review-suggestion-card").shouldNotBe(Condition.exist);

        // Verify finding was routed to the unanchored prompt card modal
        final SelenideElement promptCard = $(".var-prompt-card[data-type='ai-review-report']");
        promptCard.shouldBe(Condition.visible);
        promptCard.shouldHave(Condition.text("AI Review Findings (1)"));
        promptCard.shouldHave(Condition.text("login.steps"));
        promptCard.shouldHave(Condition.text("Username target locator is ambiguous"));
        promptCard.shouldHave(Condition.text("Type username into #email-input"));

        // Verify caller steps in #stepsList remain completely pristine
        final SelenideElement firstRow = $$("#stepsList .step-row").get(0);
        final SelenideElement secondRow = $$("#stepsList .step-row").get(1);
        final SelenideElement thirdRow = $$("#stepsList .step-row").get(2);
        firstRow.$(".step-content").shouldHave(Condition.text("Open https://example.com/test"));
        secondRow.$(".step-content").shouldHave(Condition.text("include: login.steps"));
        thirdRow.$(".step-content").shouldHave(Condition.text("Click checkout button"));

        // Dismiss the prompt card
        promptCard.$(".btn-prompt-confirm").shouldBe(Condition.visible).click();
        promptCard.shouldNotBe(Condition.exist);
    }

    @Test
    public final void testSubstepCollapseWithSuggestionCardsRetainsSingleGroupAndCollapsesContiguously() throws Exception
    {
        final String initialPlaybook = "steps: |\n"
                                     + "  # Authentication Flow\n"
                                     + "  - >-\n"
                                     + "    Enter username\n"
                                     + "    Enter password\n"
                                     + "    Click login\n";

        this.fileService.saveYamlFileContent(TEST_PLAYBOOK, initialPlaybook);

        open("http://localhost:" + this.port + "/?file=" + TEST_PLAYBOOK);
        $("#editorPanel").shouldBe(Condition.visible);

        // Render suggestion card specifically attached to Sub-step 1 ('Enter username')
        Selenide.executeJavaScript(
            "renderStepSuggestionCards([{\n"
            + "  stepIndex: 1,\n"
            + "  rawInstruction: 'Enter username',\n"
            + "  category: 'VAGUE_TARGET',\n"
            + "  severity: 'WARNING',\n"
            + "  message: 'Username input is ambiguous'\n"
            + "}]);\n"
        );

        // Force a toggle bar refresh to simulate step movement or line reindex
        Selenide.executeJavaScript("refreshAllSubstepToggleBars();");

        // Verify there is strictly ONE toggle bar and it still correctly counts all 3 sub-steps
        $$("#stepsList .substeps-toggle-bar").shouldHave(CollectionCondition.size(1));
        final SelenideElement toggleBar = $("#stepsList .substeps-toggle-bar");
        toggleBar.$(".substeps-count-badge").shouldHave(Condition.text("3 sub-steps"));

        // Click the toggle bar chevron to collapse the sub-steps group
        toggleBar.$(".toggle-chevron").shouldBe(Condition.visible).click();

        // Verify all 3 sub-step rows AND the suggestion card are hidden (display: none)
        final ElementsCollection substepRows = $$("#stepsList .step-row-substep");
        substepRows.shouldHave(CollectionCondition.size(3));
        for (int i = 0; i < 3; i++)
        {
            substepRows.get(i).shouldNotBe(Condition.visible);
        }
        $("#stepsList .review-suggestion-card").shouldNotBe(Condition.visible);

        // Click again to expand
        toggleBar.$(".toggle-chevron").shouldBe(Condition.visible).click();
        for (int i = 0; i < 3; i++)
        {
            substepRows.get(i).shouldBe(Condition.visible);
        }
        $("#stepsList .review-suggestion-card").shouldBe(Condition.visible);
    }

    @Test
    public final void testApplySuggestionRewriteTriggersUnsavedChangesBadge() throws Exception
    {
        final String initialPlaybook = "steps: |\n"
                                     + "  Open https://example.com/test\n";

        this.fileService.saveYamlFileContent(TEST_PLAYBOOK, initialPlaybook);

        open("http://localhost:" + this.port + "/?file=" + TEST_PLAYBOOK);
        $("#editorPanel").shouldBe(Condition.visible);

        // Initially unsaved badge should be hidden
        $("#editorUnsavedBadge").shouldNotBe(Condition.visible);

        // Render suggestion card for step 1
        Selenide.executeJavaScript(
            "renderStepSuggestionCards([{\n"
            + "  stepIndex: 1,\n"
            + "  rawInstruction: 'Open https://example.com/test',\n"
            + "  category: 'VAGUE_TARGET',\n"
            + "  severity: 'WARNING',\n"
            + "  message: 'Ambiguous target URL',\n"
            + "  suggestedRewrite: 'Open https://example.com/login'\n"
            + "}]);\n"
        );

        // Click Apply Rewrite
        $(".btn-apply-suggestion").shouldBe(Condition.visible).click();

        // Verify #editorUnsavedBadge becomes visible immediately
        $("#editorUnsavedBadge").shouldBe(Condition.visible);
    }

    @Test
    public final void testSuggestionCardAutoExpandsCollapsedSubstepsAndClearsStaleDialog() throws Exception
    {
        final String playbookWithSubsteps = "steps: |\n"
                                          + "  Open https://example.com\n"
                                          + "  - >-\n"
                                          + "    First child action\n"
                                          + "    Second child action\n";

        this.fileService.saveYamlFileContent(TEST_PLAYBOOK, playbookWithSubsteps);

        open("http://localhost:" + this.port + "/?file=" + TEST_PLAYBOOK);
        $("#editorPanel").shouldBe(Condition.visible);

        final SelenideElement toggleBar = $(".substeps-toggle-bar");
        toggleBar.shouldBe(Condition.visible);
        final ElementsCollection substepRows = $$("#stepsList .step-row-substep");
        substepRows.shouldHave(CollectionCondition.size(2));
        substepRows.get(0).shouldBe(Condition.visible);

        // Collapse the substep group
        toggleBar.$(".toggle-chevron").click();
        toggleBar.shouldHave(Condition.cssClass("collapsed"));
        substepRows.get(0).shouldNotBe(Condition.visible);

        // Render suggestion targeting the collapsed sub-step
        Selenide.executeJavaScript(
            "renderStepSuggestionCards([{\n"
            + "  stepIndex: 3,\n"
            + "  rawInstruction: 'Second child action',\n"
            + "  category: 'ADVISORY',\n"
            + "  severity: 'WARNING',\n"
            + "  message: 'Child action needs explicit target',\n"
            + "  suggestedRewrite: 'Second child action #explicit'\n"
            + "}]);\n"
        );

        // Verify toggleBar auto-expanded
        toggleBar.shouldNotHave(Condition.cssClass("collapsed"));
        substepRows.get(0).shouldBe(Condition.visible);
        substepRows.get(1).shouldBe(Condition.visible);
        $(".review-suggestion-card").shouldBe(Condition.visible);

        // Verify stale findings dialog is cleaned up on new results / zero findings
        Selenide.executeJavaScript(
            "showRawModeFindingsDialog([{\n"
            + "  severity: 'WARNING',\n"
            + "  message: 'Stale fragment finding',\n"
            + "  sourceFile: 'fragments/stale.steps'\n"
            + "}]);\n"
        );
        $(".var-prompt-card[data-type='ai-review-report']").shouldBe(Condition.visible);

        // Simulate successful zero-finding review response
        Selenide.executeJavaScript(
            "window.fetch = function() {\n"
            + "  return Promise.resolve({\n"
            + "    json: function() { return Promise.resolve({ status: 'OK', findings: [] }); }\n"
            + "  });\n"
            + "};\n"
            + "runAiReview();\n"
        );

        // Verify prompt card was removed
        $(".var-prompt-card[data-type='ai-review-report']").shouldNot(Condition.exist);
    }

    @Test
    public final void testRawModeDisablesAiReviewAndEnablesValidateFile() throws Exception
    {
        final String initialPlaybook = "steps: |\n"
                                     + "  Open https://example.com/test\n"
                                     + "  Validate headline is visible\n";

        this.fileService.saveYamlFileContent(TEST_PLAYBOOK, initialPlaybook);

        open("http://localhost:" + this.port + "/?file=" + TEST_PLAYBOOK);
        $("#editorPanel").shouldBe(Condition.visible);

        final SelenideElement aiReviewBtn = $("#aiReviewBtn");
        final SelenideElement validateBtn = $("#reviewStepsBtn");
        final SelenideElement editorPanel = $("#editorPanel");

        // Initially in Visual mode: both buttons enabled
        aiReviewBtn.shouldBe(Condition.enabled);
        validateBtn.shouldBe(Condition.enabled);
        editorPanel.shouldHave(Condition.attribute("data-mode", "visual"));

        // Switch to Raw mode
        $("#btnModeRaw").shouldBe(Condition.visible).click();

        // In Raw mode: data-mode is "raw", AI Review disabled with tooltip, Validate File enabled
        editorPanel.shouldHave(Condition.attribute("data-mode", "raw"));
        aiReviewBtn.shouldBe(Condition.disabled);
        aiReviewBtn.shouldHave(Condition.attributeMatching("title", ".*Switch to Visual Editor.*"));
        validateBtn.shouldBe(Condition.enabled);

        // Click Validate File in Raw mode - verifies file validation works in Raw mode
        validateBtn.click();
        $(".var-prompt-card[data-type='validation-report']").shouldBe(Condition.visible);
        $(".btn-prompt-confirm").shouldBe(Condition.visible).click();
        $(".var-prompt-card[data-type='validation-report']").shouldNotBe(Condition.exist);

        // Switch back to Visual mode
        $("#btnModeVisual").shouldBe(Condition.visible).click();

        // Both re-enabled in Visual mode
        editorPanel.shouldHave(Condition.attribute("data-mode", "visual"));
        aiReviewBtn.shouldBe(Condition.enabled);
        validateBtn.shouldBe(Condition.enabled);
    }

    @Test
    public final void testDataOnlyYamlOpensInRawModeWithAiReviewInitiallyDisabled() throws Exception
    {
        final String dataOnlyYaml = "data:\n  - testId: first\n    username: alice\n";
        this.fileService.saveYamlFileContent(TEST_PLAYBOOK, dataOnlyYaml);

        open("http://localhost:" + this.port + "/?file=" + TEST_PLAYBOOK);
        $("#editorPanel").shouldBe(Condition.visible);
        $("#editorPanel").shouldHave(Condition.attribute("data-mode", "raw"));
        $("#aiReviewBtn").shouldBe(Condition.disabled);
        $("#aiReviewBtn").shouldHave(Condition.attributeMatching("title", ".*Switch to Visual Editor.*"));
    }

    @Test
    public final void testAiReviewApiKeyMissingRendersConfigureSettingsButton() throws Exception
    {
        final String initialPlaybook = "steps: |\n"
                                     + "  Open https://example.com/test\n"
                                     + "  Validate headline is visible\n";
        this.fileService.saveYamlFileContent(TEST_PLAYBOOK, initialPlaybook);

        open("http://localhost:" + this.port + "/?file=" + TEST_PLAYBOOK);
        $("#editorPanel").shouldBe(Condition.visible);

        Selenide.executeJavaScript(
            "window.fetch = function() {\n"
            + "  return Promise.resolve({\n"
            + "    json: function() {\n"
            + "      return Promise.resolve({\n"
            + "        status: 'ERROR',\n"
            + "        errorCode: 'API_KEY_MISSING',\n"
            + "        error: 'AI Review unavailable: Gemini API key is missing.'\n"
            + "      });\n"
            + "    }\n"
            + "  });\n"
            + "};\n"
            + "runAiReview();\n"
        );

        final SelenideElement card = $(".var-prompt-card[data-type='ai-review-report']");
        card.shouldBe(Condition.visible);
        $("#aiReviewConfigureApiKeyBtn").shouldBe(Condition.visible);
    }
}
