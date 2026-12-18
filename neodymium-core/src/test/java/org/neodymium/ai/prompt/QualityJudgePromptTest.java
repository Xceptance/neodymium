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
package org.neodymium.ai.prompt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.action.LocatorCandidate;
import org.neodymium.ai.client.LlmRequest;
import org.neodymium.ai.client.ReasoningEffort;
import org.neodymium.ai.client.ResponseSchema;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.executor.probe.LocatorProbeResult;
import org.neodymium.ai.executor.probe.ProbeElementSummary;
import org.neodymium.ai.executor.rest.RestTargetExecutor;
import org.neodymium.ai.executor.selenide.SelenideTargetExecutor;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.prompt.QualityJudgePrompt.QualityJudgeResult;

/**
 * Unit tests for {@link QualityJudgePrompt}.
 *
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
public class QualityJudgePromptTest
{
    @Test
    public void testCompileRequest()
    {
        final QualityJudgePrompt prompt = new QualityJudgePrompt();
        final Action action = new Action("CLICK", "#btn-submit", List.of(), "Click submit", "Submit form");
        action.setCandidateLocators(List.of(
                new LocatorCandidate("#btn-submit", "ID", 0.95, "Primary ID"),
                new LocatorCandidate("button.btn-primary", "CLASS", 0.85, "Class fallback")
        ));

        final LlmRequest req = prompt.compileRequest("Click the submit button", "=== DOM Context ===", action, AiConfiguration.getInstance());
        assertNotNull(req);
        assertEquals(ResponseSchema.JUDGE, req.responseSchema());
        assertTrue(req.userMessage().contains("Click the submit button"));
        assertTrue(req.userMessage().contains("Candidate 1: locator='#btn-submit', strategy='ID', score=0.95, reasoning='Primary ID'"));
        assertTrue(req.userMessage().contains("Candidate 2: locator='button.btn-primary', strategy='CLASS', score=0.85, reasoning='Class fallback'"));
    }

    @Test
    public void testCompileRequestCandidateLocatorsWithoutReasoning()
    {
        final QualityJudgePrompt prompt = new QualityJudgePrompt();
        final Action action = new Action("CLICK", ".cart-sidebar form button[type='submit']", List.of(), "Submit order", "Submit cart");
        action.setCandidateLocators(List.of(
                new LocatorCandidate(".cart-sidebar form button[type='submit']", "CLASS_ATTRIBUTE", 0.95, ""),
                new LocatorCandidate("#couponCode + button", "CSS_SELECTOR", 0.85, "   "),
                new LocatorCandidate("[data-ai='xcbnt56b']", "AUTOMATION_ID", 0.70, null)
        ));

        final LlmRequest req = prompt.compileRequest("Submit order", "=== DOM Context ===", action, AiConfiguration.getInstance());
        assertNotNull(req);
        final String userMsg = req.userMessage();
        assertTrue(userMsg.contains("Candidate 1: locator='.cart-sidebar form button[type='submit']', strategy='CLASS_ATTRIBUTE', score=0.95\n"));
        assertTrue(userMsg.contains("Candidate 2: locator='#couponCode + button', strategy='CSS_SELECTOR', score=0.85\n"));
        assertTrue(userMsg.contains("Candidate 3: locator='[data-ai='xcbnt56b']', strategy='AUTOMATION_ID', score=0.70\n"));
        assertFalse(userMsg.contains("reasoning=''"), "User prompt must not contain empty reasoning=''.");
        assertFalse(userMsg.contains("reasoning="), "User prompt must not contain reasoning attribute when candidates have no reasoning.");
    }

    @Test
    public void testParseResponse()
    {
        final QualityJudgePrompt prompt = new QualityJudgePrompt();
        final String json = """
                ```json
                {
                  "judgment": "REFINED",
                  "chosenLocator": "button.btn-primary",
                  "isRegex": false,
                  "confidence": 0.98,
                  "reasoning": "Class fallback is cleaner than dynamic ID"
                }
                ```
                """;

        final QualityJudgeResult result = prompt.parseResponse(json);
        assertEquals("REFINED", result.getJudgment());
        assertEquals("button.btn-primary", result.getChosenLocator());
        assertFalse(result.isRegex());
        assertEquals(0.98, result.getConfidence(), 0.001);
        assertEquals("Class fallback is cleaner than dynamic ID", result.getReasoning());
    }

    @Test
    public void testCompileRequestSelenideModeLocatorRule()
    {
        final QualityJudgePrompt prompt = new QualityJudgePrompt();
        final Action action = new Action("CLICK", "#btn-submit", List.of(), "Click submit", "Submit form");

        try
        {
            // 1. Selenide mode context -> includes Selenide locator rule
            final ExecutionContext selenideContext = new ExecutionContext(null);
            selenideContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, new SelenideTargetExecutor());
            ExecutionContext.setActiveContext(selenideContext);

            final LlmRequest selenideReq = prompt.compileRequest("Click the submit button", "=== DOM Context ===", action, AiConfiguration.getInstance());
            assertNotNull(selenideReq);
            assertTrue(selenideReq.systemMessage().contains("## Selenide/Selenium Engine Locators"), "Judge system prompt must include Selenide engine locator rule in Selenide mode.");
            assertTrue(selenideReq.systemMessage().contains("Playwright Text Matchers & Pseudo-Classes"), "Judge system prompt must describe Playwright text matchers and pseudo-classes.");

            // 2. REST mode context -> excludes Selenide locator rule
            final ExecutionContext restContext = new ExecutionContext(null);
            restContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, new RestTargetExecutor());
            ExecutionContext.setActiveContext(restContext);

            final LlmRequest restReq = prompt.compileRequest("Click the submit button", "=== DOM Context ===", action, AiConfiguration.getInstance());
            assertNotNull(restReq);
            assertFalse(restReq.systemMessage().contains("## Selenide/Selenium Engine Locators"), "Judge system prompt must not include Selenide engine locator rule in REST mode.");
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testCompileDiscussionRequestAndParseStatus()
    {
        final QualityJudgePrompt prompt = new QualityJudgePrompt();
        final LocatorProbeResult p1 = LocatorProbeResult.supported(
                ".size-btn", 5, List.of(new ProbeElementSummary(0, "button", "S", Map.of("class", "size-btn"), true, true, false, null, ""))
        );

        final LlmRequest req = prompt.compileDiscussionRequest(
                "Click size S",
                List.of(p1),
                List.of("Turn 1 Critique: Ambiguous"),
                2,
                3,
                "=== DOM Context ===",
                AiConfiguration.getInstance());

        assertNotNull(req);
        assertEquals(ResponseSchema.JUDGE, req.responseSchema());
        assertTrue(req.userMessage().contains("## Live SUT Probe Telemetry (Turn 2 of 3)"));
        assertTrue(req.userMessage().contains("Candidate 1: `.size-btn`"));
        assertTrue(req.userMessage().contains("Status: AMBIGUOUS (5 matches in live DOM)"));
        assertTrue(req.userMessage().contains("Turn 1 Critique: Ambiguous"));

        final String jsonResponse = """
                ```json
                {
                  "status": "NEED_REFINEMENT",
                  "judgment": "REFINED",
                  "chosenLocator": "",
                  "refinedProposal": ".quick-add-dropdown.active button:text-is('S')",
                  "isRegex": false,
                  "confidence": 0.92,
                  "reasoning": "Need text-based scoping"
                }
                ```
                """;

        final QualityJudgeResult result = prompt.parseResponse(jsonResponse);
        assertEquals("NEED_REFINEMENT", result.getStatus());
        assertEquals(".quick-add-dropdown.active button:text-is('S')", result.getRefinedProposal());
        assertEquals("Need text-based scoping", result.getReasoning());
    }

    @Test
    public void testCompileDiscussionRequestWithActionAndMilestones()
    {
        final QualityJudgePrompt prompt = new QualityJudgePrompt();
        final LocatorProbeResult p1 = LocatorProbeResult.supported(
                "#prod-info [data-ai=\"xcffyzll\"]", 1,
                List.of(new ProbeElementSummary(0, "button", "Add to Cart", Map.of("data-ai", "xcffyzll"), true, true, false, null, ""))
        );

        final LlmRequest req = prompt.compileDiscussionRequest(
                "Locate the first product card: - Hover over it - Click its 'Add to Cart' button",
                "click",
                "#prod-info [data-ai=\"xcffyzll\"]",
                "",
                List.of("Hover over product card", "Click its 'Add to Cart' button"),
                List.of(p1),
                List.of(),
                1,
                3,
                "=== DOM Context ===",
                AiConfiguration.getInstance());

        assertNotNull(req);
        final String userMsg = req.userMessage();
        assertTrue(userMsg.contains("## Proposed Action"), "User message should contain Proposed Action section");
        assertTrue(userMsg.contains("Tool: click"), "User message should contain tool name");
        assertTrue(userMsg.contains("Target Locator: `#prod-info [data-ai=\"xcffyzll\"]`"), "User message should contain target selector");
        assertTrue(userMsg.contains("## Compound Step Milestones"), "User message should contain Compound Step Milestones");
        assertTrue(userMsg.contains("Click its 'Add to Cart' button"), "User message should contain milestone text");
    }

    @Test
    public void testDiscussionPromptAndSelenideRuleDocumentCssTextTransformCasing()
    {
        final QualityJudgePrompt prompt = new QualityJudgePrompt();
        final ExecutionContext selenideContext = new ExecutionContext(null);
        selenideContext.getTransientData().put(ExecutionContext.KEY_TARGET_EXECUTOR, new SelenideTargetExecutor());
        ExecutionContext.setActiveContext(selenideContext);
        try
        {
            final LocatorProbeResult p1 = LocatorProbeResult.supported(
                    "button:text-is(\"CHECKOUT\")", 0, List.of());

            final LlmRequest req = prompt.compileDiscussionRequest(
                    "Click checkout button.",
                    "click",
                    "button:text-is(\"CHECKOUT\")",
                    "",
                    List.of(),
                    List.of(p1),
                    List.of(),
                    1,
                    3,
                    "=== DOM Context ===",
                    AiConfiguration.getInstance());

            final String systemMsg = req.systemMessage();
            assertTrue(systemMsg.contains("text-transform"), "System prompt should explain CSS text-transform effects");
            assertTrue(systemMsg.contains("textContent"), "System prompt should distinguish innerText from DOM textContent");
            assertTrue(systemMsg.contains(":has-text"), "System prompt should recommend case-insensitive :has-text recovery");
            assertTrue(systemMsg.contains("quoted `text=\"exact text\"`") || systemMsg.contains("text=\"exact text\"` (case-sensitive"),
                    "System prompt must clarify quoted text= is case-sensitive exact matching");
            assertFalse(systemMsg.contains("case-insensitive :has-text(...) / text=\"...\""),
                    "System prompt must not misclassify quoted text=\"...\" as case-insensitive");
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testCompileDiscussionRequestDefaultsToLowReasoningEffort()
    {
        final QualityJudgePrompt prompt = new QualityJudgePrompt();
        final LocatorProbeResult p1 = LocatorProbeResult.supported(
                "text=\"×\"", 6,
                List.of(new ProbeElementSummary(0, "button", "×", Map.of("class", "modal-close-btn"), true, true, false, null, ""))
        );

        final LlmRequest reqWithAction = prompt.compileDiscussionRequest(
                "Close the region modal.",
                "click",
                "text=\"×\"",
                "",
                List.of(),
                List.of(p1),
                List.of(),
                1,
                3,
                "=== DOM Context ===",
                AiConfiguration.getInstance());
        assertNotNull(reqWithAction);
        assertEquals(ReasoningEffort.LOW, reqWithAction.reasoningEffort(),
                "Discussion requests with action metadata should default to LOW reasoning effort");

        final LlmRequest reqLegacy = prompt.compileDiscussionRequest(
                "Close the region modal.",
                List.of(p1),
                List.of("Turn 1 Critique: Ambiguous"),
                2,
                3,
                "=== DOM Context ===",
                AiConfiguration.getInstance());
        assertNotNull(reqLegacy);
        assertEquals(ReasoningEffort.LOW, reqLegacy.reasoningEffort(),
                "Legacy discussion request overload should also default to LOW reasoning effort");
    }

    @Test
    public void testCompileDiscussionRequestHonorsJudgeReasoningEffortOverride()
    {
        final QualityJudgePrompt prompt = new QualityJudgePrompt();
        final LocatorProbeResult p1 = LocatorProbeResult.supported("button.close", 2, List.of());

        System.setProperty("neodymium.ai.judge.reasoningEffort", "MEDIUM");
        try
        {
            final LlmRequest overridden = prompt.compileDiscussionRequest(
                    "Close modal.",
                    "click",
                    "button.close",
                    "",
                    List.of(),
                    List.of(p1),
                    List.of(),
                    1,
                    3,
                    "=== DOM Context ===",
                    AiConfiguration.getInstance());
            assertEquals(ReasoningEffort.MEDIUM, overridden.reasoningEffort(),
                    "Explicit neodymium.ai.judge.reasoningEffort=MEDIUM override must be honored");
        }
        finally
        {
            System.clearProperty("neodymium.ai.judge.reasoningEffort");
        }

        final LlmRequest restoredDefault = prompt.compileDiscussionRequest(
                "Close modal.",
                "click",
                "button.close",
                "",
                List.of(),
                List.of(p1),
                List.of(),
                1,
                3,
                "=== DOM Context ===",
                AiConfiguration.getInstance());
        assertEquals(ReasoningEffort.LOW, restoredDefault.reasoningEffort(),
                "Clearing override must restore LOW default reasoning effort for discussion requests");
    }
}
