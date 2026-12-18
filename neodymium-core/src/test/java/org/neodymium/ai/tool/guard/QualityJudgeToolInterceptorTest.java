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

import com.codeborne.selenide.WebDriverRunner;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.action.LocatorCandidate;
import org.neodymium.ai.client.LlmCapability;
import org.neodymium.ai.client.LlmProvider;
import org.neodymium.ai.client.LlmRegistry;
import org.neodymium.ai.client.LlmRequest;
import org.neodymium.ai.client.LlmResponse;
import org.neodymium.ai.client.MockLlmProvider;
import org.neodymium.ai.client.ReasoningEffort;
import org.neodymium.ai.client.TokenUsage;
import org.neodymium.ai.event.ExecutionEventBus;
import org.neodymium.ai.executor.MockTargetExecutor;
import org.neodymium.ai.executor.probe.LocatorProbeResult;
import org.neodymium.ai.executor.probe.ProbeBoundingRect;
import org.neodymium.ai.executor.probe.ProbeElementSummary;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.tool.SimpleToolContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolContext;
import org.neodymium.ai.tool.ToolRegistry;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

/**
 * Unit tests verifying {@link QualityJudgeToolInterceptor} candidate locator
 * confidence scoring and deliberation.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public class QualityJudgeToolInterceptorTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private QualityJudgeToolInterceptor interceptor;

    private ToolContext context;

    @BeforeEach
    public void setUp()
    {
        this.interceptor = new QualityJudgeToolInterceptor();
        this.context = new SimpleToolContext(new ToolRegistry());
    }

    @Test
    public void testHighConfidenceCandidatePassesImmediately()
    {
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "#submit-button");
        final ArrayNode candidates = args.putArray("candidates");

        final ObjectNode c1 = candidates.addObject();
        c1.put("locator", "#submit-button");
        c1.put("strategy", "ID");
        c1.put("score", 0.98);

        final ToolCall call = new ToolCall("call-5", "browser_click", args);
        final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

        Assertions.assertTrue(verdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, verdict.decision());
        Assertions.assertTrue(verdict.reason().contains("0.98"));
    }

    @Test
    public void testLowConfidenceCandidateTriggersDeliberation()
    {
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "div.btn > span");
        final ArrayNode candidates = args.putArray("candidates");

        final ObjectNode c1 = candidates.addObject();
        c1.put("locator", "div.btn > span");
        c1.put("strategy", "CLASS");
        c1.put("score", 0.72);

        final ObjectNode c2 = candidates.addObject();
        c2.put("locator", "[data-ai='submit-btn']");
        c2.put("strategy", "DATA_AI");
        c2.put("score", 0.80);

        final ToolCall call = new ToolCall("call-6", "browser_click", args);
        final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

        Assertions.assertTrue(verdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
        Assertions.assertNotNull(verdict.adjustedCall());
        Assertions.assertEquals("[data-ai='submit-btn']", verdict.adjustedCall().arguments().path("selector").asText());
    }

    @Test
    public void testAmbiguousCandidatesCloseScoresTriggerDeliberation()
    {
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", ".primary-button");
        final ArrayNode candidates = args.putArray("candidates");

        final ObjectNode c1 = candidates.addObject();
        c1.put("locator", ".primary-button");
        c1.put("strategy", "CLASS");
        c1.put("score", 0.88);

        final ObjectNode c2 = candidates.addObject();
        c2.put("locator", "#btn-checkout");
        c2.put("strategy", "ID");
        c2.put("score", 0.86); // diff is 0.02 < 0.15

        final ToolCall call = new ToolCall("call-7", "browser_click", args);
        final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

        Assertions.assertTrue(verdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
        Assertions.assertNotNull(verdict.adjustedCall());
        // ID strategy takes precedence over CLASS during deliberation
        Assertions.assertEquals("#btn-checkout", verdict.adjustedCall().arguments().path("selector").asText());
    }

    @Test
    public void testContextCandidateLocatorsScored()
    {
        final List<LocatorCandidate> candidates = List.of(
                new LocatorCandidate("#quick-add", "ID", 0.96, "Unique ID")
        );
        this.context.setVariable("candidateLocators", candidates);

        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "#quick-add");
        final ToolCall call = new ToolCall("call-8", "browser_click", args);

        final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

        Assertions.assertTrue(verdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, verdict.decision());
    }

    @Test
    public void testLlmJudgeDeliberationRewritesSelector()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "ON_AMBIGUITY");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            final String judgeResponse = """
                {
                  "judgment": "REFINED",
                  "chosenLocator": "#refined-button",
                  "confidence": 0.96,
                  "reasoning": "Unique stable ID attribute"
                }
                """;
            mockLlm.addResponse(new LlmResponse(judgeResponse, new TokenUsage(25, 15, 40), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final SessionData sessionData = new SessionData(new HashMap<>());
            final ExecutionEventBus eventBus = new ExecutionEventBus();
            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            final AiSession session = AiSession.mock(sessionData, registry, eventBus, targetExecutor);

            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click submit button");

            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", ".brittle-button");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", ".brittle-button");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.60);

            final ToolCall call = new ToolCall("call-9", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
            Assertions.assertNotNull(verdict.adjustedCall());
            Assertions.assertEquals("#refined-button", verdict.adjustedCall().arguments().path("selector").asText());

            final Integer judgeCalls = (Integer) execContext.getTransientData().get(ExecutionContext.KEY_JUDGE_CALL_COUNT);
            Assertions.assertEquals(1, judgeCalls);
            final TokenUsage tokenUsage = (TokenUsage) execContext.getTransientData().get(ExecutionContext.KEY_JUDGE_TOKEN_USAGE);
            Assertions.assertNotNull(tokenUsage);
            Assertions.assertEquals(40, tokenUsage.totalTokenCount());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
        }
    }

    @Test
    public void testDiscussionModeFastPathPassesUniqueVisibleCandidateWithoutLlmCalls()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.fastPath", "true");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final SessionData sessionData = new SessionData(new HashMap<>());
            final ExecutionEventBus eventBus = new ExecutionEventBus();
            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            final ProbeElementSummary summary = new ProbeElementSummary(
                    0,
                    "button",
                    "Submit",
                    true,
                    true,
                    new ProbeBoundingRect(10.0, 20.0, 100.0, 40.0)
            );
            targetExecutor.registerProbeResult("#btn-checkout",
                    LocatorProbeResult.supported("#btn-checkout", 1, List.of(summary)));

            final AiSession session = AiSession.mock(sessionData, registry, eventBus, targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click checkout");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#btn-checkout");
            final ArrayNode candidates = args.putArray("candidates");

            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "#btn-checkout");
            c1.put("strategy", "ID");
            c1.put("score", 0.88);

            final ObjectNode c2 = candidates.addObject();
            c2.put("locator", ".btn-primary");
            c2.put("strategy", "CLASS");
            c2.put("score", 0.86);

            final ToolCall call = new ToolCall("call-fastpath", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, verdict.decision());
            Assertions.assertTrue(verdict.reason().contains("Fast-path auto-approved unique locator: #btn-checkout"));
            Assertions.assertNull(execContext.getTransientData().get(ExecutionContext.KEY_JUDGE_CALL_COUNT));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.fastPath");
        }
    }

    @Test
    public void testDiscussionModeMultiTurnDeliberationReachesConsensus()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", "3");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            final String turn1Response = """
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "button.size-btn[data-ai='s']",
                  "reasoning": "Candidate is ambiguous; refine to semantic size button"
                }
                """;
            final String turn2Response = """
                {
                  "status": "APPROVED",
                  "chosenLocator": "button.size-btn[data-ai='s']",
                  "confidence": 0.98,
                  "reasoning": "Probe confirmed unique visible match for size S"
                }
                """;
            mockLlm.addResponse(new LlmResponse(turn1Response, new TokenUsage(30, 20, 50), "mock-judge"));
            mockLlm.addResponse(new LlmResponse(turn2Response, new TokenUsage(35, 15, 50), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final SessionData sessionData = new SessionData(new HashMap<>());
            final ExecutionEventBus eventBus = new ExecutionEventBus();
            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            final ProbeElementSummary summary = new ProbeElementSummary(
                    0,
                    "button",
                    "S",
                    true,
                    true,
                    new ProbeBoundingRect(50.0, 100.0, 30.0, 30.0)
            );
            targetExecutor.registerProbeResult("button.size-btn[data-ai='s']",
                    LocatorProbeResult.supported("button.size-btn[data-ai='s']", 1, List.of(summary)));

            final AiSession session = AiSession.mock(sessionData, registry, eventBus, targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click size S");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", ".size-option");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", ".size-option");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.60);

            final ToolCall call = new ToolCall("call-multiturn", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
            Assertions.assertNotNull(verdict.adjustedCall());
            Assertions.assertEquals("button.size-btn[data-ai='s']", verdict.adjustedCall().arguments().path("selector").asText());

            final Integer judgeCalls = (Integer) execContext.getTransientData().get(ExecutionContext.KEY_JUDGE_CALL_COUNT);
            Assertions.assertEquals(2, judgeCalls);
            final TokenUsage tokenUsage = (TokenUsage) execContext.getTransientData().get(ExecutionContext.KEY_JUDGE_TOKEN_USAGE);
            Assertions.assertNotNull(tokenUsage);
            Assertions.assertEquals(100, tokenUsage.totalTokenCount());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
        }
    }

    @Test
    public void testDiscussionModeRefinedToExistingVerifiedCandidate()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            final String judgeResponse = """
                {
                  "status": "REFINED",
                  "chosenLocator": "[data-ai='submit-btn']",
                  "confidence": 0.95,
                  "reasoning": "Unique data-ai attribute candidate verified"
                }
                """;
            mockLlm.addResponse(new LlmResponse(judgeResponse, new TokenUsage(25, 15, 40), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final SessionData sessionData = new SessionData(new HashMap<>());
            final ExecutionEventBus eventBus = new ExecutionEventBus();
            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            final ProbeElementSummary summary = new ProbeElementSummary(
                    0,
                    "button",
                    "Submit",
                    true,
                    true,
                    new ProbeBoundingRect(10.0, 10.0, 80.0, 30.0)
            );
            targetExecutor.registerProbeResult("[data-ai='submit-btn']",
                    LocatorProbeResult.supported("[data-ai='submit-btn']", 1, List.of(summary)));

            final AiSession session = AiSession.mock(sessionData, registry, eventBus, targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Submit form");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "div.btn > span");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "div.btn > span");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.70);

            final ObjectNode c2 = candidates.addObject();
            c2.put("locator", "[data-ai='submit-btn']");
            c2.put("strategy", "DATA_AI");
            c2.put("score", 0.80);

            final ToolCall call = new ToolCall("call-refined", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
            Assertions.assertNotNull(verdict.adjustedCall());
            Assertions.assertEquals("[data-ai='submit-btn']", verdict.adjustedCall().arguments().path("selector").asText());
            Assertions.assertEquals(1, (Integer) execContext.getTransientData().get(ExecutionContext.KEY_JUDGE_CALL_COUNT));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
        }
    }

    @Test
    public void testDiscussionModeTurnExhaustionFallsBackToLastProposal()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", "2");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            final String turn1Response = """
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "div.attempt-one",
                  "reasoning": "Try attempt one"
                }
                """;
            final String turn2Response = """
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "div.attempt-two",
                  "reasoning": "Try attempt two"
                }
                """;
            mockLlm.addResponse(new LlmResponse(turn1Response, new TokenUsage(20, 10, 30), "mock-judge"));
            mockLlm.addResponse(new LlmResponse(turn2Response, new TokenUsage(25, 10, 35), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final SessionData sessionData = new SessionData(new HashMap<>());
            final ExecutionEventBus eventBus = new ExecutionEventBus();
            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            targetExecutor.registerProbeResult("div.attempt-two", LocatorProbeResult.supported(
                    "div.attempt-two", 1, List.of(new ProbeElementSummary(
                            0, "div", "Attempt Two", true, true, new ProbeBoundingRect(10.0, 20.0, 100.0, 40.0)))));
            final AiSession session = AiSession.mock(sessionData, registry, eventBus, targetExecutor);

            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click something");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", ".initial-selector");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", ".initial-selector");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.50);

            final ToolCall call = new ToolCall("call-exhaust", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
            Assertions.assertNotNull(verdict.adjustedCall());
            Assertions.assertEquals("div.attempt-two", verdict.adjustedCall().arguments().path("selector").asText());
            Assertions.assertTrue(verdict.reason().contains("Max discussion turns (2) reached; proceeded with last proposal: div.attempt-two"));

            final Integer judgeCalls = (Integer) execContext.getTransientData().get(ExecutionContext.KEY_JUDGE_CALL_COUNT);
            Assertions.assertEquals(2, judgeCalls);
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
        }
    }

    @Test
    public void testMultiElementToolsExemptFromJudging()
    {
        final ObjectNode countArgs = MAPPER.createObjectNode();
        countArgs.put("selector", "form input");
        countArgs.put("expectedCount", 3);
        final ToolCall countCall = new ToolCall("call-count", "browser_assert_count", countArgs);
        final InterceptionVerdict countVerdict = this.interceptor.intercept(countCall, this.context);

        Assertions.assertTrue(countVerdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, countVerdict.decision());
        Assertions.assertTrue(countVerdict.reason().contains("exempt from locator quality judging"));

        final ObjectNode queryArgs = MAPPER.createObjectNode();
        queryArgs.put("selector", "div.item");
        final ToolCall queryCall = new ToolCall("call-query", "browser_query_dom", queryArgs);
        final InterceptionVerdict queryVerdict = this.interceptor.intercept(queryCall, this.context);

        Assertions.assertTrue(queryVerdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, queryVerdict.decision());
        Assertions.assertTrue(queryVerdict.reason().contains("exempt from locator quality judging"));
    }

    @Test
    public void testIsContainerHijackDirectDetection()
    {
        // 1. Syntactic parent container detection for interactive click tool
        Assertions.assertTrue(this.interceptor.isContainerHijack("article[data-ai='xcboo7um'] button", "article[data-ai='xcboo7um']", "click"));
        Assertions.assertTrue(this.interceptor.isContainerHijack("div.card > button.btn-add", "div.card", "browser_click"));
        Assertions.assertTrue(this.interceptor.isContainerHijack("#prod-info [data-ai='xcffyzll']", "#prod-info", "click"));

        // 2. Non-interactive tools should not trigger container hijack rejection
        Assertions.assertFalse(this.interceptor.isContainerHijack("article[data-ai='xcboo7um'] button", "article[data-ai='xcboo7um']", "browser_assert_count"));
        Assertions.assertFalse(this.interceptor.isContainerHijack("article[data-ai='xcboo7um'] button", "article[data-ai='xcboo7um']", "browser_query_dom"));

        // 3. Same locator should return false
        Assertions.assertFalse(this.interceptor.isContainerHijack("#btn", "#btn", "click"));

        // 4. Null or empty locators should return false
        Assertions.assertFalse(this.interceptor.isContainerHijack(null, "div.card", "click"));
        Assertions.assertFalse(this.interceptor.isContainerHijack("button", "", "click"));

        // 5. Unrelated locators without active WebDriver return false
        Assertions.assertFalse(this.interceptor.isContainerHijack("[data-ai='btn']", "div.unrelated", "click"));
    }

    @Test
    public void testDiscussionRejectsContainerHijackInConsensus()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", "2");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            final String hijackResponse = """
                {
                  "status": "APPROVED",
                  "chosenLocator": "article[data-ai='card']",
                  "reasoning": "Product card container is cleaner than child button"
                }
                """;
            mockLlm.addResponse(new LlmResponse(hijackResponse, new TokenUsage(30, 15, 45), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final SessionData sessionData = new SessionData(new HashMap<>());
            final ExecutionEventBus eventBus = new ExecutionEventBus();
            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            final AiSession session = AiSession.mock(sessionData, registry, eventBus, targetExecutor);

            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Locate first product: Click Add to Cart");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "article[data-ai='card'] button[data-ai='btn-add']");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "article[data-ai='card'] button[data-ai='btn-add']");
            c1.put("strategy", "DATA_AI");
            c1.put("score", 0.70);

            final ToolCall call = new ToolCall("call-hijack", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            // The container hijack must be rejected and the original selector retained
            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals("Container hijack rejected; retaining original locator: article[data-ai='card'] button[data-ai='btn-add']", verdict.reason());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
        }
    }

    @Test
    public void testBypassWhenJudgeAndLocatorImproverDisabled()
    {
        try
        {
            System.setProperty("neodymium.ai.judge.enabled", "false");
            System.setProperty("neodymium.ai.locatorImprover.enabled", "false");

            final QualityJudgeToolInterceptor disabledInterceptor = new QualityJudgeToolInterceptor();
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "button.submit");

            final ToolCall call = new ToolCall("call-bypass", "click", args);
            final InterceptionVerdict verdict = disabledInterceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, verdict.decision());
            Assertions.assertTrue(verdict.reason().contains("Quality Judge and Locator Improver disabled"));
        }
        finally
        {
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.locatorImprover.enabled");
        }
    }

    @Test
    public void testFragileSelectorWithAllLowCandidatesReturnsRetryWithFeedbackRecommendingMarker()
    {
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "div:nth-child(3) > span:nth-of-type(2)");
        final ArrayNode candidates = args.putArray("candidates");

        final ObjectNode c1 = candidates.addObject();
        c1.put("locator", "div:nth-child(3) > span:nth-of-type(2)");
        c1.put("strategy", "SYNTHETIC");
        c1.put("score", 0.20);

        final ToolCall call = new ToolCall("call-fragile", "click", args);
        final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

        Assertions.assertFalse(verdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, verdict.decision());
        Assertions.assertNotNull(verdict.rejectionResult());
        Assertions.assertTrue(verdict.rejectionResult().content().contains("mark_elements"));
        Assertions.assertTrue(verdict.rejectionResult().content().contains("marker:N"));
        Assertions.assertTrue(verdict.reason().contains("fragile"));
    }

    @Test
    public void testFragileSelectorWithMultipleCandidatesAllLowScoresReturnsRetryWithFeedback()
    {
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", ".css-soup-1");
        final ArrayNode candidates = args.putArray("candidates");

        final ObjectNode c1 = candidates.addObject();
        c1.put("locator", ".css-soup-1");
        c1.put("strategy", "CLASS");
        c1.put("score", 0.25);

        final ObjectNode c2 = candidates.addObject();
        c2.put("locator", "div > .css-soup-1");
        c2.put("strategy", "COMBINED");
        c2.put("score", 0.30);

        final ToolCall call = new ToolCall("call-soup", "click", args);
        final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

        Assertions.assertFalse(verdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, verdict.decision());
        Assertions.assertNotNull(verdict.rejectionResult());
        Assertions.assertTrue(verdict.rejectionResult().content().contains("mark_elements"));
    }

    @Test
    public void testFragileSelectorWithGoodAlternativeDeliberatesToBetterCandidate()
    {
        final ObjectNode args = MAPPER.createObjectNode();
        args.put("selector", "div:nth-child(3) > span");
        final ArrayNode candidates = args.putArray("candidates");

        final ObjectNode c1 = candidates.addObject();
        c1.put("locator", "div:nth-child(3) > span");
        c1.put("strategy", "SYNTHETIC");
        c1.put("score", 0.20);

        final ObjectNode c2 = candidates.addObject();
        c2.put("locator", "#good-id");
        c2.put("strategy", "ID");
        c2.put("score", 0.90);

        final ToolCall call = new ToolCall("call-mixed", "click", args);
        final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

        Assertions.assertTrue(verdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
        Assertions.assertNotNull(verdict.adjustedCall());
        Assertions.assertEquals("#good-id", verdict.adjustedCall().arguments().path("selector").asText());
    }

    @Test
    public void testRecommendMarkerDisabledBypassesFeedback()
    {
        try
        {
            System.setProperty("neodymium.ai.judge.recommendMarker", "false");
            final QualityJudgeToolInterceptor customInterceptor = new QualityJudgeToolInterceptor();

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "div:nth-child(3) > span");
            final ArrayNode candidates = args.putArray("candidates");

            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "div:nth-child(3) > span");
            c1.put("strategy", "SYNTHETIC");
            c1.put("score", 0.20);

            final ToolCall call = new ToolCall("call-no-rec", "click", args);
            final InterceptionVerdict verdict = customInterceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
        }
        finally
        {
            System.clearProperty("neodymium.ai.judge.recommendMarker");
        }
    }

    @Test
    public void testVisualMarkerAndCoordinateLocatorsExemptFromJudging()
    {
        final ObjectNode markerArgs = MAPPER.createObjectNode();
        markerArgs.put("target", "marker:3");
        final ToolCall markerCall = new ToolCall("call-marker", "click", markerArgs);
        final InterceptionVerdict markerVerdict = this.interceptor.intercept(markerCall, this.context);

        Assertions.assertTrue(markerVerdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, markerVerdict.decision());
        Assertions.assertTrue(markerVerdict.reason().contains("exempt"));

        final ObjectNode coordArgs = MAPPER.createObjectNode();
        coordArgs.put("target", "coord:100,200");
        final ToolCall coordCall = new ToolCall("call-coord", "click", coordArgs);
        final InterceptionVerdict coordVerdict = this.interceptor.intercept(coordCall, this.context);

        Assertions.assertTrue(coordVerdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, coordVerdict.decision());
        Assertions.assertTrue(coordVerdict.reason().contains("exempt"));
    }

    @Test
    public void testMarkElementsToolExemptFromJudging()
    {
        final ObjectNode args = MAPPER.createObjectNode();
        final ToolCall markCall = new ToolCall("call-mark", "mark_elements", args);
        final InterceptionVerdict markVerdict = this.interceptor.intercept(markCall, this.context);

        Assertions.assertTrue(markVerdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, markVerdict.decision());
        Assertions.assertTrue(markVerdict.reason().contains("exempt"));

        final ToolCall unmarkCall = new ToolCall("call-unmark", "unmark_elements", args);
        final InterceptionVerdict unmarkVerdict = this.interceptor.intercept(unmarkCall, this.context);

        Assertions.assertTrue(unmarkVerdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, unmarkVerdict.decision());
        Assertions.assertTrue(unmarkVerdict.reason().contains("exempt"));
    }

    @Test
    public void testFragileSelectorWithoutCandidatesWhenLocatorImproverDisabledRecommendsMarker()
    {
        final WebElement mockElement = (WebElement) Proxy.newProxyInstance(
                WebElement.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (final Object proxy, final Method method, final Object[] args) ->
                {
                    if ("getTagName".equals(method.getName()))
                    {
                        return "button";
                    }
                    if ("getAttribute".equals(method.getName()) && args != null && args.length > 0)
                    {
                        if ("data-ai".equals(args[0]))
                        {
                            return "xc_anon_btn";
                        }
                        return null;
                    }
                    return null;
                }
        );

        final WebDriver mockDriver = (WebDriver) Proxy.newProxyInstance(
                WebDriver.class.getClassLoader(),
                new Class<?>[]{WebDriver.class},
                (final Object proxy, final Method method, final Object[] args) ->
                {
                    if ("findElements".equals(method.getName()))
                    {
                        return List.of(mockElement);
                    }
                    return List.of();
                }
        );

        WebDriverRunner.setWebDriver(mockDriver);
        try
        {
            System.setProperty("neodymium.ai.locatorImprover.enabled", "false");
            System.setProperty("neodymium.ai.judge.enabled", "true");
            System.setProperty("neodymium.ai.judge.recommendMarker", "true");

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "div._wrap_anon_2 button:nth-child(2)");

            final ToolCall call = new ToolCall("call-deck-anon", "click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertFalse(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, verdict.decision());
            Assertions.assertNotNull(verdict.rejectionResult());
            Assertions.assertTrue(verdict.rejectionResult().content().contains("mark_elements"));
            Assertions.assertTrue(verdict.rejectionResult().content().contains("marker:N"));
        }
        finally
        {
            System.clearProperty("neodymium.ai.locatorImprover.enabled");
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.recommendMarker");
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testTextPseudoSelector_allowedWhenUniqueWithJudgeEnabled()
    {
        final WebElement mockElement = (WebElement) Proxy.newProxyInstance(
                WebElement.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (final Object proxy, final Method method, final Object[] args) ->
                {
                    if ("getTagName".equals(method.getName()))
                    {
                        return "a";
                    }
                    if ("getText".equals(method.getName()))
                    {
                        return "Tops";
                    }
                    return null;
                }
        );

        final WebDriver mockDriver = (WebDriver) Proxy.newProxyInstance(
                WebDriver.class.getClassLoader(),
                new Class<?>[]{WebDriver.class},
                (final Object proxy, final Method method, final Object[] args) ->
                {
                    if ("findElements".equals(method.getName()))
                    {
                        return List.of(mockElement);
                    }
                    return List.of();
                }
        );

        WebDriverRunner.setWebDriver(mockDriver);
        try
        {
            System.setProperty("neodymium.ai.locatorImprover.enabled", "false");
            System.setProperty("neodymium.ai.judge.enabled", "true");
            System.setProperty("neodymium.ai.judge.recommendMarker", "true");

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", ".plp-sidebar a:text-is(\"Tops\")");

            final ToolCall call = new ToolCall("call-text-exact", "click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed(), "Exact text pseudo-selector with unique match must be allowed without marker recommendation");
            Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, verdict.decision());
        }
        finally
        {
            System.clearProperty("neodymium.ai.locatorImprover.enabled");
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.recommendMarker");
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testDiscussionModeJudgeApprovalUpdatesBothSelectorAndExpectedText()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            final String judgeResponse = """
                {
                  "status": "APPROVED",
                  "chosenLocator": "#country-trigger-btn",
                  "chosenValue": "🇺🇸",
                  "isRegex": false,
                  "confidence": 0.95,
                  "reasoning": "The navbar trigger button is visible and displays the country flag"
                }
                """;
            mockLlm.addResponse(new LlmResponse(judgeResponse, new TokenUsage(30, 20, 50), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final SessionData sessionData = new SessionData(new HashMap<>());
            final ExecutionEventBus eventBus = new ExecutionEventBus();
            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            final ProbeElementSummary summary = new ProbeElementSummary(
                    0,
                    "button",
                    "🇺🇸",
                    true,
                    true,
                    new ProbeBoundingRect(100.0, 10.0, 50.0, 30.0)
            );
            targetExecutor.registerProbeResult("#country-trigger-btn",
                    LocatorProbeResult.supported("#country-trigger-btn", 1, List.of(summary)));

            final AiSession session = AiSession.mock(sessionData, registry, eventBus, targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Validate that United States is selected");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "li.country-item.selected");
            args.put("expectedText", "United States ($)");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "li.country-item.selected");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.60);

            final ObjectNode c2 = candidates.addObject();
            c2.put("locator", "#country-trigger-btn");
            c2.put("strategy", "ID");
            c2.put("score", 0.70);

            final ToolCall call = new ToolCall("call-assert-text", "assert_text", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
            Assertions.assertNotNull(verdict.adjustedCall());
            Assertions.assertEquals("#country-trigger-btn", verdict.adjustedCall().arguments().path("selector").asText());
            Assertions.assertEquals("🇺🇸", verdict.adjustedCall().arguments().path("expectedText").asText());
            Assertions.assertFalse(verdict.adjustedCall().arguments().path("regex").asBoolean(false));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
        }
    }

    @Test
    public void testDiscussionModeJudgeApprovalPropagatesRegexFlag()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            final String judgeResponse = """
                {
                  "status": "APPROVED",
                  "chosenLocator": "#country-trigger-btn",
                  "chosenValue": ".*United States.*",
                  "isRegex": true,
                  "confidence": 0.95,
                  "reasoning": "Pattern matching for country trigger"
                }
                """;
            mockLlm.addResponse(new LlmResponse(judgeResponse, new TokenUsage(30, 20, 50), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final SessionData sessionData = new SessionData(new HashMap<>());
            final ExecutionEventBus eventBus = new ExecutionEventBus();
            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            final ProbeElementSummary summary = new ProbeElementSummary(
                    0,
                    "button",
                    "United States ($)",
                    true,
                    true,
                    new ProbeBoundingRect(100.0, 10.0, 50.0, 30.0)
            );
            targetExecutor.registerProbeResult("#country-trigger-btn",
                    LocatorProbeResult.supported("#country-trigger-btn", 1, List.of(summary)));

            final AiSession session = AiSession.mock(sessionData, registry, eventBus, targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Validate that United States is selected");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "li.country-item.selected");
            args.put("expectedText", "United States ($)");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "li.country-item.selected");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.60);

            final ToolCall call = new ToolCall("call-regex-assert", "assert_text", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
            Assertions.assertNotNull(verdict.adjustedCall());
            Assertions.assertEquals("#country-trigger-btn", verdict.adjustedCall().arguments().path("selector").asText());
            Assertions.assertEquals(".*United States.*", verdict.adjustedCall().arguments().path("expectedText").asText());
            Assertions.assertTrue(verdict.adjustedCall().arguments().path("regex").asBoolean(false));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
        }
    }

    @Test
    public void testDiscussionModeJudgeApprovalUpdatesExpectedTextWhenSelectorUnchanged()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            final String judgeResponse = """
                {
                  "status": "APPROVED",
                  "chosenLocator": "#country-trigger-btn",
                  "chosenValue": "🇺🇸",
                  "isRegex": false,
                  "confidence": 0.95,
                  "reasoning": "Element selector is valid, updating expectedText to actual visible flag"
                }
                """;
            mockLlm.addResponse(new LlmResponse(judgeResponse, new TokenUsage(30, 20, 50), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final SessionData sessionData = new SessionData(new HashMap<>());
            final ExecutionEventBus eventBus = new ExecutionEventBus();
            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            final ProbeElementSummary summary = new ProbeElementSummary(
                    0,
                    "button",
                    "🇺🇸",
                    true,
                    true,
                    new ProbeBoundingRect(100.0, 10.0, 50.0, 30.0)
            );
            targetExecutor.registerProbeResult("#country-trigger-btn",
                    LocatorProbeResult.supported("#country-trigger-btn", 1, List.of(summary)));

            final AiSession session = AiSession.mock(sessionData, registry, eventBus, targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Validate country trigger");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#country-trigger-btn");
            args.put("expectedText", "United States ($)");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "#country-trigger-btn");
            c1.put("strategy", "ID");
            c1.put("score", 0.70); // low score to trigger deliberation

            final ToolCall call = new ToolCall("call-same-selector", "assert_text", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
            Assertions.assertNotNull(verdict.adjustedCall());
            Assertions.assertEquals("#country-trigger-btn", verdict.adjustedCall().arguments().path("selector").asText());
            Assertions.assertEquals("🇺🇸", verdict.adjustedCall().arguments().path("expectedText").asText());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
        }
    }

    @Test
    public void testSingleShotJudgeRefinementUpdatesBothSelectorAndExpectedValue()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "ON_AMBIGUITY");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            final String judgeResponse = """
                {
                  "judgment": "REFINED",
                  "chosenLocator": "#search-input",
                  "chosenValue": "Search...",
                  "confidence": 0.96,
                  "reasoning": "Unique search input with placeholder Search..."
                }
                """;
            mockLlm.addResponse(new LlmResponse(judgeResponse, new TokenUsage(25, 15, 40), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final SessionData sessionData = new SessionData(new HashMap<>());
            final ExecutionEventBus eventBus = new ExecutionEventBus();
            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            final AiSession session = AiSession.mock(sessionData, registry, eventBus, targetExecutor);

            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify placeholder");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", ".brittle-input");
            args.put("attribute", "placeholder");
            args.put("expectedValue", "Type here");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", ".brittle-input");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.60);

            final ToolCall call = new ToolCall("call-attr", "assert_attribute", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
            Assertions.assertNotNull(verdict.adjustedCall());
            Assertions.assertEquals("#search-input", verdict.adjustedCall().arguments().path("selector").asText());
            Assertions.assertEquals("Search...", verdict.adjustedCall().arguments().path("expectedValue").asText());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
        }
    }

    @Test
    public void testOrdinalInstructionPreservesUniquePositionalSelectorInDom()
    {
        final WebElement mockCherry = (WebElement) Proxy.newProxyInstance(
                WebElement.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (final Object proxy, final Method method, final Object[] args) ->
                {
                    if ("getTagName".equals(method.getName()))
                    {
                        return "div";
                    }
                    if ("getAttribute".equals(method.getName()) && args != null && args.length > 0)
                    {
                        if ("id".equals(args[0]))
                        {
                            return "cherry";
                        }
                        if ("class".equals(args[0]))
                        {
                            return "lastItem";
                        }
                        return null;
                    }
                    return null;
                }
        );

        final WebDriver mockDriver = (WebDriver) Proxy.newProxyInstance(
                WebDriver.class.getClassLoader(),
                new Class<?>[]{WebDriver.class},
                (final Object proxy, final Method method, final Object[] args) ->
                {
                    if ("findElements".equals(method.getName()))
                    {
                        return List.of(mockCherry);
                    }
                    return List.of();
                }
        );

        WebDriverRunner.setWebDriver(mockDriver);
        System.setProperty("neodymium.ai.locatorImprover.enabled", "true");
        try
        {
            final SessionData sessionData = new SessionData(new HashMap<>());
            final ExecutionContext execContext = new ExecutionContext(sessionData);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify the third item in the list has text \"Cherry\".");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", ".myList div:nth-of-type(3)");

            final ToolCall call = new ToolCall("call-ordinal", "click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, verdict.decision());
            Assertions.assertTrue(verdict.reason().contains("unique positional selector for ordinal instruction"));
        }
        finally
        {
            System.clearProperty("neodymium.ai.locatorImprover.enabled");
            ExecutionContext.setActiveContext(null);
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testPositionalHijackRejectedWhenOrdinalCommanded()
    {
        final SessionData sessionData = new SessionData(new HashMap<>());
        final ExecutionContext execContext = new ExecutionContext(sessionData);
        execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Verify the second item in the list has text \"Banana\".");
        ExecutionContext.setActiveContext(execContext);

        try
        {
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "div:nth-of-type(2)");
            final ArrayNode candidates = args.putArray("candidates");

            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "div:nth-of-type(2)");
            c1.put("strategy", "ATTRIBUTE");
            c1.put("score", 0.20);

            final ObjectNode c2 = candidates.addObject();
            c2.put("locator", "#banana");
            c2.put("strategy", "ID");
            c2.put("score", 0.98);

            final ToolCall call = new ToolCall("call-hijack-test", "click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            // Rejection of positional hijack means original selector div:nth-of-type(2) is retained
            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, verdict.decision());
            Assertions.assertTrue(verdict.reason().contains("Positional hijack rejected"));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
        }
    }

    @Test
    public void testContainerScopedLocatorWithTitleAllowedImmediately()
    {
        final WebElement mockCell = (WebElement) Proxy.newProxyInstance(
                WebElement.class.getClassLoader(),
                new Class<?>[]{WebElement.class},
                (final Object proxy, final Method method, final Object[] args) ->
                {
                    if ("getTagName".equals(method.getName()))
                    {
                        return "td";
                    }
                    if ("getAttribute".equals(method.getName()) && args != null && args.length > 0)
                    {
                        if ("class".equals(args[0]))
                        {
                            return "price";
                        }
                        return null;
                    }
                    return null;
                }
        );

        final WebDriver mockDriver = (WebDriver) Proxy.newProxyInstance(
                WebDriver.class.getClassLoader(),
                new Class<?>[]{WebDriver.class},
                (final Object proxy, final Method method, final Object[] args) ->
                {
                    if ("findElements".equals(method.getName()))
                    {
                        return List.of(mockCell);
                    }
                    return List.of();
                }
        );

        WebDriverRunner.setWebDriver(mockDriver);
        System.setProperty("neodymium.ai.locatorImprover.enabled", "true");
        try
        {
            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "tr[title='Item 18491'] td.price");

            final ToolCall call = new ToolCall("call-price", "has_text", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, verdict.decision());
            Assertions.assertTrue(verdict.reason().contains("score: 8 >= 8"));
        }
        finally
        {
            System.clearProperty("neodymium.ai.locatorImprover.enabled");
            WebDriverRunner.closeWebDriver();
        }
    }

    @Test
    public void testDiscussionModeTurnExhaustionRejectsZeroMatchLastProposalAndRetainsOriginal()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", "3");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "button:text-is(\\"CHECKOUT\\")",
                  "reasoning": "Try exact uppercase text"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "//button[normalize-space()='CHECKOUT']",
                  "reasoning": "Try XPath normalize-space"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "REFINED",
                  "chosenLocator": "button:text-is(\\"CHECKOUT\\")",
                  "reasoning": "Retry exact uppercase text"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            targetExecutor.registerProbeResult("button.emotion-168g49t", LocatorProbeResult.supported(
                    "button.emotion-168g49t", 1, List.of(new ProbeElementSummary(
                            0, "button", "CHECKOUT", true, true, new ProbeBoundingRect(10.0, 20.0, 120.0, 40.0)))));

            final AiSession session = AiSession.mock(new SessionData(new HashMap<>()), registry, new ExecutionEventBus(), targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click checkout button.");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "button.emotion-168g49t");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "button.emotion-168g49t");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.50);

            final ToolCall call = new ToolCall("call-zero-exhaust", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, verdict.decision());
            Assertions.assertNull(verdict.adjustedCall());
            Assertions.assertTrue(verdict.reason().contains("retaining original locator: button.emotion-168g49t"));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
        }
    }

    @Test
    public void testDiscussionModeTurnExhaustionFallsBackToHighestScoringEarlierVerifiedCandidate()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", "2");
        System.setProperty("neodymium.ai.judge.discussion.fastPath", "false");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "button.dead-one",
                  "reasoning": "Try another class"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "button.dead-two",
                  "reasoning": "Try second class"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            targetExecutor.registerProbeResult("button.brittle", LocatorProbeResult.supported(
                    "button.brittle", 1, List.of(new ProbeElementSummary(
                            0, "button", "Checkout", true, true, new ProbeBoundingRect(10.0, 20.0, 100.0, 40.0)))));
            targetExecutor.registerProbeResult("button[aria-label='Checkout']", LocatorProbeResult.supported(
                    "button[aria-label='Checkout']", 1, List.of(new ProbeElementSummary(
                            0, "button", "Checkout", true, true, new ProbeBoundingRect(10.0, 20.0, 100.0, 40.0)))));

            final AiSession session = AiSession.mock(new SessionData(new HashMap<>()), registry, new ExecutionEventBus(), targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click checkout button.");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "button.brittle");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "button.brittle");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.50);
            final ObjectNode c2 = candidates.addObject();
            c2.put("locator", "button[aria-label='Checkout']");
            c2.put("strategy", "ARIA");
            c2.put("score", 0.80);

            final ToolCall call = new ToolCall("call-best-fallback", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
            Assertions.assertNotNull(verdict.adjustedCall());
            Assertions.assertEquals("button[aria-label='Checkout']", verdict.adjustedCall().arguments().path("selector").asText());
            Assertions.assertTrue(verdict.reason().contains("fell back to verified candidate: button[aria-label='Checkout']"));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
            System.clearProperty("neodymium.ai.judge.discussion.fastPath");
        }
    }

    @Test
    public void testDiscussionModeTurnExhaustionPrefersUniqueOriginalOverAmbiguousLastProposal()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", "1");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "button",
                  "reasoning": "Broaden to button tag"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            targetExecutor.registerProbeResult("button.unique-btn", LocatorProbeResult.supported(
                    "button.unique-btn", 1, List.of(new ProbeElementSummary(
                            0, "button", "Checkout", true, true, new ProbeBoundingRect(10.0, 20.0, 100.0, 40.0)))));
            targetExecutor.registerProbeResult("button", LocatorProbeResult.supported(
                    "button", 4, List.of(
                            new ProbeElementSummary(0, "button", "Menu", true, true, new ProbeBoundingRect(0.0, 0.0, 40.0, 40.0)),
                            new ProbeElementSummary(1, "button", "Checkout", true, true, new ProbeBoundingRect(10.0, 20.0, 100.0, 40.0)))));

            final AiSession session = AiSession.mock(new SessionData(new HashMap<>()), registry, new ExecutionEventBus(), targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click checkout button.");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "button.unique-btn");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "button.unique-btn");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.50);

            final ToolCall call = new ToolCall("call-ambiguous-exhaust", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, verdict.decision());
            Assertions.assertTrue(verdict.reason().contains("retaining original locator: button.unique-btn"));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
        }
    }

    @Test
    public void testDiscussionModeTurnExhaustionPrefersVisibleOriginalOverHiddenLastProposal()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", "1");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "button.hidden-duplicate",
                  "reasoning": "Try hidden duplicate"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            targetExecutor.registerProbeResult("button.visible-btn", LocatorProbeResult.supported(
                    "button.visible-btn", 1, List.of(new ProbeElementSummary(
                            0, "button", "Checkout", true, true, new ProbeBoundingRect(10.0, 20.0, 100.0, 40.0)))));
            targetExecutor.registerProbeResult("button.hidden-duplicate", LocatorProbeResult.supported(
                    "button.hidden-duplicate", 1, List.of(new ProbeElementSummary(
                            0, "button", "Checkout", false, true, new ProbeBoundingRect(0.0, 0.0, 0.0, 0.0)))));

            final AiSession session = AiSession.mock(new SessionData(new HashMap<>()), registry, new ExecutionEventBus(), targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click checkout button.");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "button.visible-btn");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "button.visible-btn");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.50);

            final ToolCall call = new ToolCall("call-hidden-exhaust", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, verdict.decision());
            Assertions.assertTrue(verdict.reason().contains("retaining original locator: button.visible-btn"));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
        }
    }

    @Test
    public void testDiscussionModeTurnExhaustionWhenProbingUnsupportedFallsBackToLastProposal()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", "1");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "button.unprobed-proposal",
                  "reasoning": "Propose refined locator"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            targetExecutor.setProbingSupported(false);

            final AiSession session = AiSession.mock(new SessionData(new HashMap<>()), registry, new ExecutionEventBus(), targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click checkout button.");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", ".initial");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", ".initial");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.50);

            final ToolCall call = new ToolCall("call-unsupported-exhaust", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
            Assertions.assertNotNull(verdict.adjustedCall());
            Assertions.assertEquals("button.unprobed-proposal", verdict.adjustedCall().arguments().path("selector").asText());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
        }
    }

    @Test
    public void testDiscussionModeApprovedZeroMatchLocatorIsRejectedWhenProbingSupported()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", "1");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "APPROVED",
                  "chosenLocator": "button:text-is(\\"CHECKOUT\\")",
                  "reasoning": "Approved exact uppercase locator"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            targetExecutor.registerProbeResult("button.emotion-168g49t", LocatorProbeResult.supported(
                    "button.emotion-168g49t", 1, List.of(new ProbeElementSummary(
                            0, "button", "CHECKOUT", true, true, new ProbeBoundingRect(10.0, 20.0, 120.0, 40.0)))));

            final AiSession session = AiSession.mock(new SessionData(new HashMap<>()), registry, new ExecutionEventBus(), targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click checkout button.");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "button.emotion-168g49t");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "button.emotion-168g49t");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.50);

            final ToolCall call = new ToolCall("call-dead-approved", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, verdict.decision());
            Assertions.assertNull(verdict.adjustedCall());
            Assertions.assertTrue(verdict.reason().contains("retaining original locator: button.emotion-168g49t"));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
        }
    }

    @Test
    public void testJudgeDeliberationDurationRecordedInExecutionContext()
    {
        for (final String mode : new String[] { "DISCUSSION", "ON_AMBIGUITY" })
        {
            System.setProperty("neodymium.ai.judge.enabled", "true");
            System.setProperty("neodymium.ai.judge.mode", mode);
            try
            {
                final MockLlmProvider delegate = new MockLlmProvider();
                delegate.addResponse(new LlmResponse("""
                    {
                      "status": "APPROVED",
                      "judgment": "APPROVED",
                      "chosenLocator": "#submit-btn",
                      "reasoning": "Verified unique ID"
                    }
                    """, new TokenUsage(20, 10, 30), "mock-judge"));

                final LlmProvider slowJudge = new LlmProvider()
                {
                    @Override
                    public LlmResponse chat(final LlmRequest request) throws IOException
                    {
                        try
                        {
                            Thread.sleep(50L);
                        }
                        catch (final InterruptedException e)
                        {
                            Thread.currentThread().interrupt();
                        }
                        return delegate.chat(request);
                    }

                    @Override
                    public Set<LlmCapability> getCapabilities()
                    {
                        return delegate.getCapabilities();
                    }
                };

                final LlmRegistry registry = new LlmRegistry();
                registry.setDefaultProvider(slowJudge);
                registry.registerProvider(slowJudge);

                final MockTargetExecutor targetExecutor = new MockTargetExecutor();
                targetExecutor.registerProbeResult("#submit-btn", LocatorProbeResult.supported(
                        "#submit-btn", 1, List.of(new ProbeElementSummary(
                                0, "button", "Submit", true, true, new ProbeBoundingRect(10.0, 10.0, 80.0, 30.0)))));

                final AiSession session = AiSession.mock(new SessionData(new HashMap<>()), registry, new ExecutionEventBus(), targetExecutor);
                final ExecutionContext execContext = session.getExecutionContext();
                execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
                execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click submit");
                ExecutionContext.setActiveContext(execContext);

                final ObjectNode args = MAPPER.createObjectNode();
                args.put("selector", ".brittle-btn");
                final ArrayNode candidates = args.putArray("candidates");
                final ObjectNode c1 = candidates.addObject();
                c1.put("locator", ".brittle-btn");
                c1.put("strategy", "CLASS");
                c1.put("score", 0.60);

                final InterceptionVerdict verdict = this.interceptor.intercept(new ToolCall("call-dur-" + mode, "browser_click", args), this.context);
                Assertions.assertTrue(verdict.isAllowed());

                final long stepDuration = execContext.getStepJudgeDurationMs();
                final long totalDuration = execContext.getTotalJudgeDurationMs();
                Assertions.assertTrue(stepDuration >= 40L, "Expected step Judge duration >= 40ms in mode " + mode + ", got " + stepDuration);
                Assertions.assertTrue(totalDuration >= stepDuration, "Total Judge duration must be >= step Judge duration");

                execContext.resetStepJudgeDuration();
                Assertions.assertEquals(0L, execContext.getStepJudgeDurationMs());
                Assertions.assertEquals(totalDuration, execContext.getTotalJudgeDurationMs());
            }
            finally
            {
                ExecutionContext.setActiveContext(null);
                System.clearProperty("neodymium.ai.judge.enabled");
                System.clearProperty("neodymium.ai.judge.mode");
            }
        }
    }

    @Test
    public void testDiscussionModeTurnExhaustionDoesNotResurrectRejectedIntermediateProposal()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", "3");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "#newsletter-btn",
                  "reasoning": "Try ID selector from context"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "button:text-is(\\"CHECKOUT\\")",
                  "reasoning": "Newsletter button is wrong element; try exact checkout text"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "REFINED",
                  "chosenLocator": "button:text-is(\\"CHECKOUT\\")",
                  "reasoning": "Retry checkout text"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            targetExecutor.registerProbeResult("button.emotion-168g49t", LocatorProbeResult.supported(
                    "button.emotion-168g49t", 1, List.of(new ProbeElementSummary(
                            0, "button", "CHECKOUT", true, true, new ProbeBoundingRect(10.0, 20.0, 120.0, 40.0)))));
            targetExecutor.registerProbeResult("#newsletter-btn", LocatorProbeResult.supported(
                    "#newsletter-btn", 1, List.of(new ProbeElementSummary(
                            0, "button", "Subscribe", true, true, new ProbeBoundingRect(10.0, 200.0, 120.0, 40.0)))));

            final AiSession session = AiSession.mock(new SessionData(new HashMap<>()), registry, new ExecutionEventBus(), targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click checkout button.");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "button.emotion-168g49t");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "button.emotion-168g49t");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.50);

            final ToolCall call = new ToolCall("call-no-resurrect", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, verdict.decision());
            Assertions.assertNull(verdict.adjustedCall());
            Assertions.assertTrue(verdict.reason().contains("retaining original locator: button.emotion-168g49t"));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
        }
    }

    @Test
    public void testDiscussionModeApprovedAmbiguousAndHiddenLocatorsAreRejectedWhenProbingSupported()
    {
        final MockTargetExecutor sharedExecutor = new MockTargetExecutor();
        sharedExecutor.registerProbeResult("button.unique-btn", LocatorProbeResult.supported(
                "button.unique-btn", 1, List.of(new ProbeElementSummary(
                        0, "button", "Checkout", true, true, new ProbeBoundingRect(10.0, 20.0, 120.0, 40.0)))));
        sharedExecutor.registerProbeResult("button", LocatorProbeResult.supported(
                "button", 4, List.of(
                        new ProbeElementSummary(0, "button", "Menu", true, true, new ProbeBoundingRect(0.0, 0.0, 40.0, 40.0)),
                        new ProbeElementSummary(1, "button", "Checkout", true, true, new ProbeBoundingRect(10.0, 20.0, 120.0, 40.0)))));
        sharedExecutor.registerProbeResult("button.hidden-only", LocatorProbeResult.supported(
                "button.hidden-only", 1, List.of(new ProbeElementSummary(
                        0, "button", "Checkout", false, true, new ProbeBoundingRect(0.0, 0.0, 0.0, 0.0)))));
        sharedExecutor.registerProbeResult("button[data-testid='checkout']", LocatorProbeResult.supported(
                "button[data-testid='checkout']", 1, List.of(new ProbeElementSummary(
                        0, "button", "Checkout", true, true, new ProbeBoundingRect(10.0, 20.0, 120.0, 40.0)))));

        // Scenario 1: maxTurns=1, APPROVED ambiguous (Tier 2) -> retains unique original
        final InterceptionVerdict ambiguousVerdict = runDiscussionScenario(
                1,
                sharedExecutor,
                "button.unique-btn",
                List.of("""
                    {
                      "status": "APPROVED",
                      "chosenLocator": "button",
                      "reasoning": "Broad button selector"
                    }
                    """));
        Assertions.assertTrue(ambiguousVerdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, ambiguousVerdict.decision());
        Assertions.assertNull(ambiguousVerdict.adjustedCall());
        Assertions.assertTrue(ambiguousVerdict.reason().contains("retaining original locator: button.unique-btn"));

        // Scenario 2: maxTurns=1, APPROVED hidden (Tier 1) -> retains unique original
        final InterceptionVerdict hiddenVerdict = runDiscussionScenario(
                1,
                sharedExecutor,
                "button.unique-btn",
                List.of("""
                    {
                      "status": "APPROVED",
                      "chosenLocator": "button.hidden-only",
                      "reasoning": "Hidden duplicate selector"
                    }
                    """));
        Assertions.assertTrue(hiddenVerdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, hiddenVerdict.decision());
        Assertions.assertNull(hiddenVerdict.adjustedCall());
        Assertions.assertTrue(hiddenVerdict.reason().contains("retaining original locator: button.unique-btn"));

        // Scenario 3: maxTurns=2, Turn 1 APPROVED ambiguous -> rejected & fed back; Turn 2 APPROVED Tier 3 -> DELIBERATED
        final ExecutionContext multiTurnContext = runDiscussionScenarioCapturingContext(
                2,
                sharedExecutor,
                "button.unique-btn",
                List.of(
                        """
                        {
                          "status": "APPROVED",
                          "chosenLocator": "button",
                          "reasoning": "Broad button selector"
                        }
                        """,
                        """
                        {
                          "status": "APPROVED",
                          "chosenLocator": "button[data-testid='checkout']",
                          "reasoning": "Scoped unique testid selector"
                        }
                        """));
        final InterceptionVerdict recoveredVerdict = (InterceptionVerdict) multiTurnContext.getTransientData().get("testVerdict");
        Assertions.assertTrue(recoveredVerdict.isAllowed());
        Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, recoveredVerdict.decision());
        Assertions.assertNotNull(recoveredVerdict.adjustedCall());
        Assertions.assertEquals("button[data-testid='checkout']", recoveredVerdict.adjustedCall().arguments().path("selector").asText());
        Assertions.assertEquals(2, multiTurnContext.getTransientData().get(ExecutionContext.KEY_JUDGE_CALL_COUNT));
    }

    @Test
    public void testDiscussionModeFinalTurnRefinedTier3PreservesChosenValueAndRegex()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", "1");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "REFINED",
                  "chosenLocator": "#verified-label",
                  "chosenValue": ".*Updated.*",
                  "isRegex": true,
                  "reasoning": "Unique ID with regex expectation"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            targetExecutor.registerProbeResult("#verified-label", LocatorProbeResult.supported(
                    "#verified-label", 1, List.of(new ProbeElementSummary(
                            0, "span", "Updated Status", true, true, new ProbeBoundingRect(10.0, 20.0, 120.0, 30.0)))));

            final AiSession session = AiSession.mock(new SessionData(new HashMap<>()), registry, new ExecutionEventBus(), targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Assert label shows Updated");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", ".brittle-label");
            args.put("expectedText", "Old");
            args.put("regex", false);
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", ".brittle-label");
            c1.put("strategy", "CLASS");
            c1.put("score", 0.50);

            final ToolCall call = new ToolCall("call-final-refined-regex", "browser_assert_text", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertEquals(InterceptionVerdict.Decision.DELIBERATED, verdict.decision());
            Assertions.assertNotNull(verdict.adjustedCall());
            Assertions.assertEquals("#verified-label", verdict.adjustedCall().arguments().path("selector").asText());
            Assertions.assertEquals(".*Updated.*", verdict.adjustedCall().arguments().path("expectedText").asText());
            Assertions.assertTrue(verdict.adjustedCall().arguments().path("regex").asBoolean(false));
            Assertions.assertTrue(verdict.reason().contains("LLM Quality Judge selected verified"));
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
        }
    }

    @Test
    public void testDiscussionModeDispatchesLowReasoningEffortRequest()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", "1");
        System.setProperty("neodymium.ai.judge.discussion.fastPath", "false");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "APPROVED",
                  "chosenLocator": "#country-modal-close",
                  "reasoning": "Unique visible modal close button"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            targetExecutor.registerProbeResult("#country-modal-close", LocatorProbeResult.supported(
                    "#country-modal-close", 1, List.of(new ProbeElementSummary(
                            0, "button", "×", true, true, new ProbeBoundingRect(400.0, 20.0, 24.0, 24.0)))));

            final AiSession session = AiSession.mock(new SessionData(new HashMap<>()), registry, new ExecutionEventBus(), targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Close the region modal.");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "#country-modal-close");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "#country-modal-close");
            c1.put("strategy", "ID");
            c1.put("score", 0.70);

            final ToolCall call = new ToolCall("call-low-effort", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertTrue(verdict.isAllowed());
            Assertions.assertNotNull(mockLlm.getLastRequest());
            Assertions.assertEquals(ReasoningEffort.LOW, mockLlm.getLastRequest().reasoningEffort(),
                    "Quality Judge discussion turns must dispatch with LOW reasoning effort");
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
            System.clearProperty("neodymium.ai.judge.discussion.fastPath");
        }
    }

    @Test
    public void testDiscussionModeTurnExhaustionReturnsRetryWithFeedbackWhenOriginalAndProposalsAreAmbiguousOrError()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", "3");
        System.setProperty("neodymium.ai.judge.discussion.fastPath", "false");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "button:has-text(\\"×\\"):visible",
                  "reasoning": "Narrow to visible close button"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "button[aria-label*=\\"Close\\" i]:visible",
                  "reasoning": "Match aria-label close case-insensitively"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "button.modal-close-btn",
                  "reasoning": "Fallback to modal close button class"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            targetExecutor.registerProbeResult("text=\"×\"", LocatorProbeResult.supported(
                    "text=\"×\"", 6, List.of(
                            new ProbeElementSummary(0, "button", "×", false, true, new ProbeBoundingRect(0.0, 0.0, 0.0, 0.0)),
                            new ProbeElementSummary(1, "button", "×", true, true, new ProbeBoundingRect(400.0, 20.0, 24.0, 24.0)))));
            targetExecutor.registerProbeResult("button:has-text(\"×\"):visible", LocatorProbeResult.supported(
                    "button:has-text(\"×\"):visible", 6, List.of(
                            new ProbeElementSummary(0, "button", "×", false, true, new ProbeBoundingRect(0.0, 0.0, 0.0, 0.0)),
                            new ProbeElementSummary(1, "button", "×", true, true, new ProbeBoundingRect(400.0, 20.0, 24.0, 24.0)))));
            targetExecutor.registerProbeResult("button[aria-label*=\"Close\" i]:visible",
                    LocatorProbeResult.error("button[aria-label*=\"Close\" i]:visible", "Unclosed attribute bracket"));
            targetExecutor.registerProbeResult("button.modal-close-btn", LocatorProbeResult.supported(
                    "button.modal-close-btn", 3, List.of(
                            new ProbeElementSummary(0, "button", "×", false, true, new ProbeBoundingRect(0.0, 0.0, 0.0, 0.0)),
                            new ProbeElementSummary(1, "button", "×", true, true, new ProbeBoundingRect(400.0, 20.0, 24.0, 24.0)))));

            final AiSession session = AiSession.mock(new SessionData(new HashMap<>()), registry, new ExecutionEventBus(), targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Close the region modal.");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", "text=\"×\"");
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", "text=\"×\"");
            c1.put("strategy", "TEXT");
            c1.put("score", 0.50);

            final ToolCall call = new ToolCall("call-exhaust-ambiguous", "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);

            Assertions.assertFalse(verdict.isAllowed(),
                    "Exhausted judge with only Tier < 3 candidates must NOT allow/execute failing locator");
            Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, verdict.decision());
            Assertions.assertNull(verdict.adjustedCall());
            Assertions.assertNotNull(verdict.rejectionResult());

            final String feedback = verdict.rejectionResult().content();
            Assertions.assertFalse(feedback.isBlank());
            Assertions.assertTrue(
                    feedback.contains("text=") || feedback.contains("button.modal-close-btn"),
                    "RETRY_WITH_FEEDBACK payload must include probed locator telemetry: " + feedback);
            Assertions.assertTrue(
                    feedback.contains("6") || feedback.contains("3") || feedback.contains("Unclosed attribute bracket"),
                    "RETRY_WITH_FEEDBACK payload must include live match count or error telemetry: " + feedback);
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
            System.clearProperty("neodymium.ai.judge.discussion.fastPath");
        }
    }

    @Test
    public void testDiscussionModeTurnExhaustionReturnsRetryWithFeedbackWhenOriginalAndProposalsAreDeadOrHidden()
    {
        // Scenario A: Tier 0 (original 0 matches + proposal 0 matches)
        final MockTargetExecutor deadExecutor = new MockTargetExecutor();
        deadExecutor.registerProbeResult("button.missing-original", LocatorProbeResult.supported("button.missing-original", 0, List.of()));
        deadExecutor.registerProbeResult("button.missing-refined", LocatorProbeResult.supported("button.missing-refined", 0, List.of()));

        final InterceptionVerdict deadVerdict = runDiscussionScenario(
                1,
                deadExecutor,
                "button.missing-original",
                List.of("""
                    {
                      "status": "NEED_REFINEMENT",
                      "refinedProposal": "button.missing-refined",
                      "reasoning": "Try alternative missing class"
                    }
                    """));
        Assertions.assertFalse(deadVerdict.isAllowed(),
                "Exhausted judge with all Tier 0 locators must return RETRY_WITH_FEEDBACK instead of ALLOW");
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, deadVerdict.decision());
        Assertions.assertNull(deadVerdict.adjustedCall());
        Assertions.assertNotNull(deadVerdict.rejectionResult());
        final String deadFeedback = deadVerdict.rejectionResult().content();
        Assertions.assertTrue(
                deadFeedback.contains("button.missing-original") || deadFeedback.contains("button.missing-refined"),
                "Dead exhaustion feedback must reference probed locator(s): " + deadFeedback);
        Assertions.assertTrue(
                deadFeedback.contains("0") || deadFeedback.toLowerCase(Locale.ROOT).contains("dead")
                        || deadFeedback.toLowerCase(Locale.ROOT).contains("no match"),
                "Dead exhaustion feedback must include 0-match telemetry: " + deadFeedback);

        // Scenario B: Tier 1 (original hidden + proposal hidden)
        final MockTargetExecutor hiddenExecutor = new MockTargetExecutor();
        hiddenExecutor.registerProbeResult("button.hidden-original", LocatorProbeResult.supported(
                "button.hidden-original", 1, List.of(new ProbeElementSummary(
                        0, "button", "Close", false, true, new ProbeBoundingRect(0.0, 0.0, 0.0, 0.0)))));
        hiddenExecutor.registerProbeResult("button.hidden-refined", LocatorProbeResult.supported(
                "button.hidden-refined", 1, List.of(new ProbeElementSummary(
                        0, "button", "Close", false, true, new ProbeBoundingRect(0.0, 0.0, 0.0, 0.0)))));

        final InterceptionVerdict hiddenVerdict = runDiscussionScenario(
                1,
                hiddenExecutor,
                "button.hidden-original",
                List.of("""
                    {
                      "status": "NEED_REFINEMENT",
                      "refinedProposal": "button.hidden-refined",
                      "reasoning": "Try alternative hidden class"
                    }
                    """));
        Assertions.assertFalse(hiddenVerdict.isAllowed(),
                "Exhausted judge with all Tier 1 (hidden) locators must return RETRY_WITH_FEEDBACK instead of ALLOW");
        Assertions.assertEquals(InterceptionVerdict.Decision.RETRY_WITH_FEEDBACK, hiddenVerdict.decision());
        Assertions.assertNull(hiddenVerdict.adjustedCall());
        Assertions.assertNotNull(hiddenVerdict.rejectionResult());
        final String hiddenFeedback = hiddenVerdict.rejectionResult().content();
        Assertions.assertTrue(
                hiddenFeedback.contains("button.hidden-original") || hiddenFeedback.contains("button.hidden-refined"),
                "Hidden exhaustion feedback must reference probed locator(s): " + hiddenFeedback);
        Assertions.assertTrue(
                hiddenFeedback.toLowerCase(Locale.ROOT).contains("hidden"),
                "Hidden exhaustion feedback must report hidden-match telemetry: " + hiddenFeedback);
    }

    @Test
    public void testDiscussionModeTurnExhaustionAllowsNegativeStateAssertionOnHiddenOrAbsentElement()
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", "1");
        System.setProperty("neodymium.ai.judge.discussion.fastPath", "false");
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "#country-modal-overlay.closed",
                  "reasoning": "Try explicit closed class"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));
            mockLlm.addResponse(new LlmResponse("""
                {
                  "status": "NEED_REFINEMENT",
                  "refinedProposal": "#toast-banner-absent",
                  "reasoning": "Try specific banner id"
                }
                """, new TokenUsage(20, 10, 30), "mock-judge"));

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final MockTargetExecutor targetExecutor = new MockTargetExecutor();
            targetExecutor.registerProbeResult(".modal-overlay", LocatorProbeResult.supported(
                    ".modal-overlay", 1, List.of(new ProbeElementSummary(
                            0, "div", "", false, true, new ProbeBoundingRect(0.0, 0.0, 0.0, 0.0)))));
            targetExecutor.registerProbeResult("#country-modal-overlay.closed", LocatorProbeResult.supported(
                    "#country-modal-overlay.closed", 1, List.of(new ProbeElementSummary(
                            0, "div", "", false, true, new ProbeBoundingRect(0.0, 0.0, 0.0, 0.0)))));
            targetExecutor.registerProbeResult(".toast-banner", LocatorProbeResult.supported(".toast-banner", 0, List.of()));
            targetExecutor.registerProbeResult("#toast-banner-absent", LocatorProbeResult.supported("#toast-banner-absent", 0, List.of()));

            final AiSession session = AiSession.mock(new SessionData(new HashMap<>()), registry, new ExecutionEventBus(), targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Assert modal is hidden and toast is absent.");
            ExecutionContext.setActiveContext(execContext);

            // Case 1: browser_assert_element_state with state="hidden" (Tier 1)
            final ObjectNode hiddenArgs = MAPPER.createObjectNode();
            hiddenArgs.put("selector", ".modal-overlay");
            hiddenArgs.put("state", "hidden");
            final ArrayNode hiddenCandidates = hiddenArgs.putArray("candidates");
            final ObjectNode hc1 = hiddenCandidates.addObject();
            hc1.put("locator", ".modal-overlay");
            hc1.put("strategy", "CLASS");
            hc1.put("score", 0.50);

            final InterceptionVerdict hiddenAssertVerdict = this.interceptor.intercept(
                    new ToolCall("call-neg-hidden", "browser_assert_element_state", hiddenArgs), this.context);
            Assertions.assertTrue(hiddenAssertVerdict.isAllowed(),
                    "Negative state assertion (hidden) must not be blocked by RETRY_WITH_FEEDBACK on exhaustion");
            Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, hiddenAssertVerdict.decision());

            // Case 2: assert_element_state with expectedState="absent" (Tier 0)
            final ObjectNode absentArgs = MAPPER.createObjectNode();
            absentArgs.put("selector", ".toast-banner");
            absentArgs.put("expectedState", "absent");
            final ArrayNode absentCandidates = absentArgs.putArray("candidates");
            final ObjectNode ac1 = absentCandidates.addObject();
            ac1.put("locator", ".toast-banner");
            ac1.put("strategy", "CLASS");
            ac1.put("score", 0.50);

            final InterceptionVerdict absentAssertVerdict = this.interceptor.intercept(
                    new ToolCall("call-neg-absent", "assert_element_state", absentArgs), this.context);
            Assertions.assertTrue(absentAssertVerdict.isAllowed(),
                    "Negative state assertion (absent) must not be blocked by RETRY_WITH_FEEDBACK on exhaustion");
            Assertions.assertEquals(InterceptionVerdict.Decision.ALLOW, absentAssertVerdict.decision());
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
            System.clearProperty("neodymium.ai.judge.discussion.fastPath");
        }
    }

    private InterceptionVerdict runDiscussionScenario(
            final int maxTurns,
            final MockTargetExecutor targetExecutor,
            final String selector,
            final List<String> judgeResponses)
    {
        final ExecutionContext execContext = runDiscussionScenarioCapturingContext(maxTurns, targetExecutor, selector, judgeResponses);
        return (InterceptionVerdict) execContext.getTransientData().get("testVerdict");
    }

    private ExecutionContext runDiscussionScenarioCapturingContext(
            final int maxTurns,
            final MockTargetExecutor targetExecutor,
            final String selector,
            final List<String> judgeResponses)
    {
        System.setProperty("neodymium.ai.judge.enabled", "true");
        System.setProperty("neodymium.ai.judge.mode", "DISCUSSION");
        System.setProperty("neodymium.ai.judge.discussion.maxTurns", String.valueOf(maxTurns));
        try
        {
            final MockLlmProvider mockLlm = new MockLlmProvider();
            for (final String responseJson : judgeResponses)
            {
                mockLlm.addResponse(new LlmResponse(responseJson, new TokenUsage(20, 10, 30), "mock-judge"));
            }

            final LlmRegistry registry = new LlmRegistry();
            registry.setDefaultProvider(mockLlm);
            registry.registerProvider(mockLlm);

            final AiSession session = AiSession.mock(new SessionData(new HashMap<>()), registry, new ExecutionEventBus(), targetExecutor);
            final ExecutionContext execContext = session.getExecutionContext();
            execContext.getTransientData().put(ExecutionContext.KEY_SESSION, session);
            execContext.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click checkout button.");
            ExecutionContext.setActiveContext(execContext);

            final ObjectNode args = MAPPER.createObjectNode();
            args.put("selector", selector);
            final ArrayNode candidates = args.putArray("candidates");
            final ObjectNode c1 = candidates.addObject();
            c1.put("locator", selector);
            c1.put("strategy", "CLASS");
            c1.put("score", 0.50);

            final ToolCall call = new ToolCall("call-scenario-" + maxTurns, "browser_click", args);
            final InterceptionVerdict verdict = this.interceptor.intercept(call, this.context);
            execContext.getTransientData().put("testVerdict", verdict);
            return execContext;
        }
        finally
        {
            ExecutionContext.setActiveContext(null);
            System.clearProperty("neodymium.ai.judge.enabled");
            System.clearProperty("neodymium.ai.judge.mode");
            System.clearProperty("neodymium.ai.judge.discussion.maxTurns");
        }
    }
}

